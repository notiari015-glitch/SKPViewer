package com.example.skpviewer

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream

/** Info yang bisa dibaca dari kontainer ZIP file SKP (SketchUp 2021+) tanpa SDK. */
data class SkpPreview(val version: String?, val materials: Int, val thumbnail: Bitmap?)

object SkpInfo {
    fun read(bytes: ByteArray): SkpPreview? {
        var off = -1
        val limit = minOf(bytes.size - 4, 4096)
        for (i in 0 until limit) {
            if (bytes[i] == 0x50.toByte() && bytes[i + 1] == 0x4B.toByte() &&
                bytes[i + 2] == 3.toByte() && bytes[i + 3] == 4.toByte()
            ) { off = i; break }
        }
        if (off < 0) return null // SKP lama (bukan ZIP)

        var preview: Bitmap? = null
        var model: Bitmap? = null
        var version: String? = null
        val materials = HashSet<String>()

        ZipInputStream(ByteArrayInputStream(bytes, off, bytes.size - off)).use { zin ->
            var e = zin.nextEntry
            while (e != null) {
                val n = e.name
                when {
                    n == "meta/preview_thumbnail.png" -> preview = decode(zin.readBytes())
                    n == "meta/model_thumbnail.png" -> model = decode(zin.readBytes())
                    n == "meta/meta.dat" -> {
                        val s = String(zin.readBytes(), Charsets.ISO_8859_1)
                        version = Regex("\\d+\\.\\d+\\.\\d+").find(s)?.value
                    }
                    n.startsWith("materials/") -> materials.add(n.split('/').getOrElse(1) { "" })
                }
                e = zin.nextEntry
            }
        }
        return SkpPreview(version, materials.count { it.isNotEmpty() }, preview ?: model)
    }

    private fun decode(b: ByteArray): Bitmap? = BitmapFactory.decodeByteArray(b, 0, b.size)
}
