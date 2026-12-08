package com.portbay.prototype

import android.content.Context
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** One material batch of the converted USDZ car model (see tools/convert_usdz.py). */
class ModelGroup(val name: String, val texture: String, val r: Float, val g: Float, val b: Float,
                 val vertexCount: Int, val data: FloatArray)

object ModelLoader {
    /** Reads assets/models/<name>.bin: [groupCount] then per group: name, texture, rgb, vertCount, pos[], nrm[], uv[]. */
    fun load(ctx: Context, name: String): List<ModelGroup> {
        val bytes = ctx.assets.open("models/$name.bin").use { it.readBytes() }
        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val groups = ArrayList<ModelGroup>()
        val count = bb.int
        for (g in 0 until count) {
            val nl = bb.int; val nb = ByteArray(nl); bb.get(nb)
            val tl = bb.int; val tb = ByteArray(tl); bb.get(tb)
            val r = bb.float; val gg = bb.float; val b = bb.float
            val vc = bb.int
            val pos = FloatArray(vc * 3); val nrm = FloatArray(vc * 3); val uv = FloatArray(vc * 2)
            for (i in pos.indices) pos[i] = bb.float
            for (i in nrm.indices) nrm[i] = bb.float
            for (i in uv.indices) uv[i] = bb.float
            val data = FloatArray(vc * FLOATS_PER_VERT)
            for (v in 0 until vc) {
                val o = v * FLOATS_PER_VERT
                data[o] = pos[v * 3]; data[o + 1] = pos[v * 3 + 1]; data[o + 2] = pos[v * 3 + 2]
                data[o + 3] = nrm[v * 3]; data[o + 4] = nrm[v * 3 + 1]; data[o + 5] = nrm[v * 3 + 2]
                data[o + 6] = uv[v * 2]; data[o + 7] = uv[v * 2 + 1]
                data[o + 8] = 1f; data[o + 9] = 1f; data[o + 10] = 1f
            }
            val texName = String(tb)
            val tex = if (texName.isEmpty()) "" else texName
            groups.add(ModelGroup(String(nb), tex, r, gg, b, vc, data))
        }
        return groups
    }
}
