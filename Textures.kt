package com.portbay.prototype

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.opengl.GLES20
import android.opengl.GLUtils
import java.util.Random

/** Procedural textures (road, facade, ground grain, blob shadow) + uploader. */
object Textures {
    fun upload(bmp: Bitmap, repeat: Boolean = true, mips: Boolean = true): Int {
        val ids = IntArray(1); GLES20.glGenTextures(1, ids, 0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, ids[0])
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER,
            if (mips) GLES20.GL_LINEAR_MIPMAP_LINEAR else GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        val w = if (repeat) GLES20.GL_REPEAT else GLES20.GL_CLAMP_TO_EDGE
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, w)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, w)
        GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bmp, 0)
        if (mips) GLES20.glGenerateMipmap(GLES20.GL_TEXTURE_2D)
        return ids[0]
    }

    fun fromAsset(ctx: android.content.Context, path: String): Int {
        val bmp = ctx.assets.open(path).use { BitmapFactory.decodeStream(it) }
        val npot = (bmp.width and (bmp.width - 1)) != 0 || (bmp.height and (bmp.height - 1)) != 0
        val id = upload(bmp, repeat = true, mips = !npot)
        bmp.recycle()
        return id
    }

    /** Across-road texture (u = left..right edge), tiles along the road every 16 m. */
    fun asphalt(): Bitmap {
        val s = 256; val px = IntArray(s * s); val r = Random(3)
        for (y in 0 until s) for (x in 0 until s) {
            var v = 58 + r.nextInt(14)
            val u = x / s.toFloat(); val t = y / s.toFloat()
            // worn tyre lanes
            if (u in 0.12f..0.22f || u in 0.28f..0.40f || u in 0.60f..0.72f || u in 0.78f..0.88f) v -= 5
            var rr = v; var gg = v; var bb = v + 2
            fun line(c0: Float, c1: Float, cr: Int, cg: Int, cb: Int) { if (u in c0..c1) { rr = cr; gg = cg; bb = cb } }
            line(0.030f, 0.046f, 225, 225, 220)
            line(0.954f, 0.970f, 225, 225, 220)
            line(0.485f, 0.497f, 215, 175, 40)
            line(0.503f, 0.515f, 215, 175, 40)
            if (t in 0.08f..0.50f) { line(0.245f, 0.255f, 220, 220, 215); line(0.745f, 0.755f, 220, 220, 215) }
            px[y * s + x] = Color.rgb(rr.coerceIn(0, 255), gg.coerceIn(0, 255), bb.coerceIn(0, 255))
        }
        return Bitmap.createBitmap(px, s, s, Bitmap.Config.ARGB_8888)
    }

    /** One tile = 12 m wide x 7 m tall (two floors, three windows). */
    fun facade(): Bitmap {
        val w = 128; val h = 128
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp); val p = Paint()
        p.color = Color.rgb(176, 172, 164); c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
        val r = Random(5)
        for (i in 0 until 1200) {
            val g = 150 + r.nextInt(40); p.color = Color.rgb(g, g - 3, g - 8)
            c.drawRect(r.nextInt(w).toFloat(), r.nextInt(h).toFloat(), 0f + r.nextInt(w), 0f + r.nextInt(h), p)
        }
        p.color = Color.rgb(150, 146, 138)
        c.drawRect(0f, h * 0.48f, w.toFloat(), h * 0.52f, p); c.drawRect(0f, h - 3f, w.toFloat(), h.toFloat(), p)
        for (row in 0 until 2) for (col in 0 until 3) {
            val x0 = col * w / 3f + 7f; val y0 = row * h / 2f + 9f
            p.color = Color.rgb(34, 44, 58); c.drawRect(x0, y0, x0 + w / 3f - 14f, y0 + h / 2f - 26f, p)
            p.color = Color.rgb(96, 120, 142); c.drawRect(x0, y0, x0 + w / 3f - 14f, y0 + (h / 2f - 26f) * 0.35f, p)
            p.color = Color.rgb(120, 116, 108); c.drawRect(x0 - 1f, y0 + h / 2f - 26f, x0 + w / 3f - 13f, y0 + h / 2f - 22f, p)
        }
        return bmp
    }

    fun grain(): Bitmap {
        val s = 128; val px = IntArray(s * s); val r = Random(9)
        for (i in px.indices) { val v = 190 + r.nextInt(50); px[i] = Color.rgb(v, v, v) }
        return Bitmap.createBitmap(px, s, s, Bitmap.Config.ARGB_8888)
    }

    fun blob(): Bitmap {
        val s = 64; val px = IntArray(s * s)
        for (y in 0 until s) for (x in 0 until s) {
            val dx = (x - 31.5f) / 32f; val dy = (y - 31.5f) / 32f
            val d = Math.sqrt((dx * dx + dy * dy).toDouble()).toFloat()
            val a = (1f - d).coerceIn(0f, 1f); px[y * s + x] = Color.argb((a * a * 200f).toInt(), 0, 0, 0)
        }
        return Bitmap.createBitmap(px, s, s, Bitmap.Config.ARGB_8888)
    }
}
