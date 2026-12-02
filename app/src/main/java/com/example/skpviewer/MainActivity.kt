package com.example.skpviewer

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.view.Choreographer
import android.view.PixelCopy
import android.view.SurfaceView
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.google.android.filament.utils.ModelViewer
import com.google.android.filament.utils.Utils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.nio.ByteBuffer
import java.nio.ByteOrder

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Utils.init() // memuat library native Filament
        val initialUri: Uri? = intent?.data
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                ViewerScreen(initialUri)
            }
        }
    }
}

/** Menyimpan referensi viewer agar bisa dipakai tombol (screenshot, load). */
private class ViewerHolder {
    var surfaceView: SurfaceView? = null
    var viewer: ModelViewer? = null
}

private data class FileInfo(val name: String, val sizeBytes: Long)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ViewerScreen(initialUri: Uri?) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val holder = remember { ViewerHolder() }
    val snackbar = remember { SnackbarHostState() }

    var fileInfo by remember { mutableStateOf<FileInfo?>(null) }
    var stats by remember { mutableStateOf<ModelStats?>(null) }
    var dims by remember { mutableStateOf<Dimensions?>(null) }
    var loading by remember { mutableStateOf(false) }
    var showInfo by remember { mutableStateOf(true) }
    var skpPreview by remember { mutableStateOf<SkpPreview?>(null) }

    fun openUri(uri: Uri) {
        scope.launch {
            val info = queryFileInfo(context, uri)
            loading = true
            try {
                val bytes = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)!!.use { it.readBytes() }
                }
                if (info.name.endsWith(".skp", ignoreCase = true)) {
                    val sp = withContext(Dispatchers.Default) { SkpInfo.read(bytes) }
                    if (sp == null) {
                        snackbar.showSnackbar("Format SKP ini tidak dikenali.")
                    } else {
                        holder.viewer?.destroyModel()
                        stats = null; dims = null
                        fileInfo = info
                        skpPreview = sp
                    }
                    return@launch
                }
                val parsed = withContext(Dispatchers.Default) { GlbInfo.parse(bytes) }
                if (parsed == null) {
                    snackbar.showSnackbar("File bukan GLB yang valid.")
                } else {
                    val mv = holder.viewer ?: return@launch
                    val buf = ByteBuffer.allocateDirect(bytes.size).order(ByteOrder.nativeOrder())
                    buf.put(bytes); buf.rewind()
                    mv.destroyModel()
                    mv.loadModelGlb(buf)
                    // Ukur bounding box SEBELUM dinormalisasi ke unit cube
                    mv.asset?.boundingBox?.halfExtent?.let { h ->
                        dims = Dimensions(h[0] * 2, h[1] * 2, h[2] * 2)
                    }
                    mv.transformToUnitCube()
                    fileInfo = info
                    skpPreview = null
                    stats = parsed
                }
            } catch (e: Exception) {
                snackbar.showSnackbar("Gagal membuka file: ${e.message}")
            } finally {
                loading = false
            }
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) openUri(uri)
    }

    // Loop render Filament, sinkron dengan Choreographer
    DisposableEffect(Unit) {
        val choreographer = Choreographer.getInstance()
        val cb = object : Choreographer.FrameCallback {
            override fun doFrame(frameTimeNanos: Long) {
                choreographer.postFrameCallback(this)
                holder.viewer?.render(frameTimeNanos)
            }
        }
        choreographer.postFrameCallback(cb)
        onDispose { choreographer.removeFrameCallback(cb) }
    }

    LaunchedEffect(initialUri) {
        // tunggu viewer siap lalu buka file dari intent (jika ada)
        if (initialUri != null) { kotlinx.coroutines.yield(); openUri(initialUri) }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text("SKP Viewer") },
                actions = {
                    IconButton(onClick = { picker.launch(arrayOf("*/*")) }) {
                        Icon(Icons.Default.FolderOpen, contentDescription = "Buka file")
                    }
                    IconButton(onClick = { showInfo = !showInfo }) {
                        Icon(Icons.Default.Info, contentDescription = "Info")
                    }
                    IconButton(onClick = {
                        val sv = holder.surfaceView
                        if (sv == null || stats == null) {
                            scope.launch { snackbar.showSnackbar("Buka model dulu.") }
                        } else {
                            takeScreenshot(context, sv) { ok ->
                                scope.launch {
                                    snackbar.showSnackbar(
                                        if (ok) "Screenshot disimpan ke Pictures/SKPViewer"
                                        else "Gagal menyimpan screenshot"
                                    )
                                }
                            }
                        }
                    }) {
                        Icon(Icons.Default.CameraAlt, contentDescription = "Screenshot")
                    }
                },
            )
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    SurfaceView(ctx).also { sv ->
                        val mv = ModelViewer(sv)
                        // Satu jari: orbit. Dua jari: pinch zoom + pan.
                        sv.setOnTouchListener(mv)
                        holder.surfaceView = sv
                        holder.viewer = mv
                    }
                },
            )

            if (stats == null && skpPreview == null && !loading) {
                Text(
                    "Ketuk ikon folder untuk membuka file .glb",
                    modifier = Modifier.align(Alignment.Center),
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
            if (loading) CircularProgressIndicator(Modifier.align(Alignment.Center))

            skpPreview?.let { sp ->
                SkpCard(fileInfo!!, sp, Modifier.align(Alignment.Center).padding(16.dp))
            }

            if (showInfo && stats != null) {
                InfoCard(
                    fileInfo!!, stats!!, dims,
                    Modifier.align(Alignment.BottomStart).padding(12.dp),
                )
            }
        }
    }
}

@Composable
private fun InfoCard(file: FileInfo, s: ModelStats, d: Dimensions?, modifier: Modifier) {
    Card(modifier) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(file.name, style = MaterialTheme.typography.titleSmall)
            Text("Ukuran file: ${GlbInfo.formatSize(file.sizeBytes)}")
            if (d != null) {
                Text(
                    "Dimensi (P×L×T): ${GlbInfo.formatLength(d.x)} × " +
                        "${GlbInfo.formatLength(d.z)} × ${GlbInfo.formatLength(d.y)}"
                )
            }
            Text("Node: ${s.nodes}  •  Mesh: ${s.meshes}  •  Material: ${s.materials}")
            Text("Vertex: ${s.vertices}  •  Segitiga: ${s.triangles}")
        }
    }
}

private fun queryFileInfo(context: Context, uri: Uri): FileInfo {
    var name = "model"
    var size = 0L
    context.contentResolver.query(uri, null, null, null, null)?.use { c ->
        if (c.moveToFirst()) {
            c.getColumnIndex(OpenableColumns.DISPLAY_NAME).takeIf { it >= 0 }?.let { name = c.getString(it) }
            c.getColumnIndex(OpenableColumns.SIZE).takeIf { it >= 0 }?.let { size = c.getLong(it) }
        }
    }
    return FileInfo(name, size)
}

private fun takeScreenshot(context: Context, sv: SurfaceView, onDone: (Boolean) -> Unit) {
    if (sv.width == 0 || sv.height == 0) { onDone(false); return }
    val bmp = Bitmap.createBitmap(sv.width, sv.height, Bitmap.Config.ARGB_8888)
    PixelCopy.request(sv, bmp, { result ->
        if (result != PixelCopy.SUCCESS) { onDone(false); return@request }
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "skp_${System.currentTimeMillis()}.png")
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/SKPViewer")
        }
        val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
        val ok = uri != null && runCatching {
            context.contentResolver.openOutputStream(uri)!!.use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }.getOrDefault(false)
        onDone(ok)
    }, Handler(Looper.getMainLooper()))
}

@Composable
private fun SkpCard(file: FileInfo, sp: SkpPreview, modifier: Modifier) {
    Card(modifier) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(file.name, style = MaterialTheme.typography.titleMedium)
            sp.thumbnail?.let {
                Image(
                    it.asImageBitmap(), contentDescription = "Pratinjau SKP",
                    modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp),
                    contentScale = ContentScale.Fit,
                )
            }
            Text("Ukuran file: ${GlbInfo.formatSize(file.sizeBytes)}")
            sp.version?.let { Text("Versi SketchUp: $it") }
            Text("Material: ${sp.materials}")
            Text(
                "Mode pratinjau: gambar diambil dari thumbnail di dalam file SKP. " +
                    "Untuk 3D interaktif, ekspor ke .glb dari SketchUp atau gunakan konversi server (tahap 4).",
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}
