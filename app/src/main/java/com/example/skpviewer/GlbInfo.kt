package com.example.skpviewer

import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale

/** Statistik model yang dibaca langsung dari JSON chunk file GLB. */
data class ModelStats(
    val nodes: Int,
    val meshes: Int,
    val materials: Int,
    val vertices: Long,
    val triangles: Long,
)

/** Dimensi bounding box dalam meter (satuan standar glTF). */
data class Dimensions(val x: Float, val y: Float, val z: Float)

object GlbInfo {

    fun parse(bytes: ByteArray): ModelStats? {
        if (bytes.size < 20) return null
        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        if (bb.getInt(0) != 0x46546C67) return null // "glTF"
        val jsonLen = bb.getInt(12)
        if (bb.getInt(16) != 0x4E4F534A) return null // "JSON"
        if (20 + jsonLen > bytes.size) return null

        val json = JSONObject(String(bytes, 20, jsonLen, Charsets.UTF_8))
        val accessors = json.optJSONArray("accessors")
        val meshes = json.optJSONArray("meshes")

        var vertices = 0L
        var triangles = 0L
        if (meshes != null && accessors != null) {
            for (i in 0 until meshes.length()) {
                val prims = meshes.getJSONObject(i).optJSONArray("primitives") ?: continue
                for (p in 0 until prims.length()) {
                    val prim = prims.getJSONObject(p)
                    val mode = prim.optInt("mode", 4)
                    val pos = prim.optJSONObject("attributes")?.optInt("POSITION", -1) ?: -1
                    val vCount = if (pos >= 0) accessors.getJSONObject(pos).optLong("count") else 0L
                    vertices += vCount
                    if (mode == 4) {
                        val idx = prim.optInt("indices", -1)
                        val n = if (idx >= 0) accessors.getJSONObject(idx).optLong("count") else vCount
                        triangles += n / 3
                    }
                }
            }
        }
        return ModelStats(
            nodes = json.optJSONArray("nodes")?.length() ?: 0,
            meshes = meshes?.length() ?: 0,
            materials = json.optJSONArray("materials")?.length() ?: 0,
            vertices = vertices,
            triangles = triangles,
        )
    }

    fun formatSize(bytes: Long): String = when {
        bytes >= 1024L * 1024 -> String.format(Locale.US, "%.2f MB", bytes / 1048576.0)
        bytes >= 1024 -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
        else -> "$bytes B"
    }

    fun formatLength(meters: Float): String = when {
        meters >= 1f -> String.format(Locale.US, "%.2f m", meters)
        meters >= 0.01f -> String.format(Locale.US, "%.1f cm", meters * 100)
        else -> String.format(Locale.US, "%.0f mm", meters * 1000)
    }
}
