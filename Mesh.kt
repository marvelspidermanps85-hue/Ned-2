package com.portbay.prototype

import android.opengl.GLES20
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.*

const val FLOATS_PER_VERT = 11 // pos3 nrm3 uv2 col3

class Col(val r: Float, val g: Float, val b: Float) {
    fun scale(k: Float) = Col(r * k, g * k, b * k)
    fun mix(o: Col, t: Float) = Col(r + (o.r - r) * t, g + (o.g - g) * t, b + (o.b - b) * t)
}

class MeshBuilder(initialVerts: Int = 1 shl 14) {
    var data = FloatArray(initialVerts * FLOATS_PER_VERT); private set
    var count = 0; private set

    fun vert(x: Float, y: Float, z: Float, nx: Float, ny: Float, nz: Float, u: Float, v: Float, c: Col) {
        val o = count * FLOATS_PER_VERT
        if (o + FLOATS_PER_VERT > data.size) data = data.copyOf(data.size * 2)
        data[o] = x; data[o + 1] = y; data[o + 2] = z
        data[o + 3] = nx; data[o + 4] = ny; data[o + 5] = nz
        data[o + 6] = u; data[o + 7] = v
        data[o + 8] = c.r; data[o + 9] = c.g; data[o + 10] = c.b
        count++
    }

    /** Raw append of an interleaved block (used for the car model). */
    fun append(block: FloatArray, verts: Int) {
        val need = (count + verts) * FLOATS_PER_VERT
        if (need > data.size) data = data.copyOf(max(need, data.size * 2))
        System.arraycopy(block, 0, data, count * FLOATS_PER_VERT, verts * FLOATS_PER_VERT)
        count += verts
    }

    fun tri(ax: Float, ay: Float, az: Float, bx: Float, by: Float, bz: Float, cx: Float, cy: Float, cz: Float,
            nx: Float, ny: Float, nz: Float, c: Col) {
        vert(ax, ay, az, nx, ny, nz, 0f, 0f, c)
        vert(bx, by, bz, nx, ny, nz, 1f, 0f, c)
        vert(cx, cy, cz, nx, ny, nz, 0.5f, 1f, c)
    }

    /** Quad a,b,c,d (in order) with computed normal; if [ox,oy,oz] given the normal is flipped to face away from it. */
    fun quad(a: FloatArray, b: FloatArray, c: FloatArray, d: FloatArray,
             u0: Float, v0: Float, u1: Float, v1: Float, col: Col,
             ox: Float = Float.NaN, oy: Float = 0f, oz: Float = 0f) {
        var nx = (b[1] - a[1]) * (c[2] - a[2]) - (b[2] - a[2]) * (c[1] - a[1])
        var ny = (b[2] - a[2]) * (c[0] - a[0]) - (b[0] - a[0]) * (c[2] - a[2])
        var nz = (b[0] - a[0]) * (c[1] - a[1]) - (b[1] - a[1]) * (c[0] - a[0])
        val l = sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-6f)
        nx /= l; ny /= l; nz /= l
        if (!ox.isNaN()) {
            val cx = (a[0] + b[0] + c[0] + d[0]) * 0.25f - ox
            val cy = (a[1] + b[1] + c[1] + d[1]) * 0.25f - oy
            val cz = (a[2] + b[2] + c[2] + d[2]) * 0.25f - oz
            if (nx * cx + ny * cy + nz * cz < 0f) { nx = -nx; ny = -ny; nz = -nz }
        }
        vert(a[0], a[1], a[2], nx, ny, nz, u0, v0, col)
        vert(b[0], b[1], b[2], nx, ny, nz, u1, v0, col)
        vert(c[0], c[1], c[2], nx, ny, nz, u1, v1, col)
        vert(a[0], a[1], a[2], nx, ny, nz, u0, v0, col)
        vert(c[0], c[1], c[2], nx, ny, nz, u1, v1, col)
        vert(d[0], d[1], d[2], nx, ny, nz, u0, v1, col)
    }

    private fun p(x: Float, y: Float, z: Float) = floatArrayOf(x, y, z)

    /** Oriented box. forward (fx,fz) unit; half extents hx across(right), hy up, hz along. y0 = bottom. */
    fun box(cx: Float, y0: Float, cz: Float, hx: Float, hy2: Float, hz: Float, fx: Float, fz: Float, col: Col,
            topCol: Col = col) {
        val rx = -fz; val rz = fx
        fun pt(sx: Float, sz: Float, y: Float) =
            p(cx + rx * hx * sx + fx * hz * sz, y, cz + rz * hx * sx + fz * hz * sz)
        val y1 = y0 + hy2
        val oy = y0 + hy2 * 0.5f
        val b00 = pt(-1f, -1f, y0); val b10 = pt(1f, -1f, y0); val b11 = pt(1f, 1f, y0); val b01 = pt(-1f, 1f, y0)
        val t00 = pt(-1f, -1f, y1); val t10 = pt(1f, -1f, y1); val t11 = pt(1f, 1f, y1); val t01 = pt(-1f, 1f, y1)
        quad(b00, b10, t10, t00, 0f, 0f, 1f, 1f, col, cx, oy, cz)
        quad(b10, b11, t11, t10, 0f, 0f, 1f, 1f, col, cx, oy, cz)
        quad(b11, b01, t01, t11, 0f, 0f, 1f, 1f, col, cx, oy, cz)
        quad(b01, b00, t00, t01, 0f, 0f, 1f, 1f, col, cx, oy, cz)
        quad(t00, t10, t11, t01, 0f, 0f, 1f, 1f, topCol, cx, oy, cz)
    }

    /** Cone / frustum with [sides] facets. */
    fun cone(cx: Float, y0: Float, cz: Float, r0: Float, r1: Float, h: Float, sides: Int, col: Col, topCol: Col = col) {
        for (i in 0 until sides) {
            val a0 = (i.toFloat() / sides) * 2f * PI.toFloat(); val a1 = ((i + 1).toFloat() / sides) * 2f * PI.toFloat()
            val b0 = p(cx + cos(a0) * r0, y0, cz + sin(a0) * r0)
            val b1 = p(cx + cos(a1) * r0, y0, cz + sin(a1) * r0)
            val t1 = p(cx + cos(a1) * r1, y0 + h, cz + sin(a1) * r1)
            val t0 = p(cx + cos(a0) * r1, y0 + h, cz + sin(a0) * r1)
            quad(b0, b1, t1, t0, 0f, 0f, 1f, 1f, col, cx, y0 + h * 0.4f, cz)
        }
        if (r1 > 0.01f) {
            for (i in 0 until sides) {
                val a0 = (i.toFloat() / sides) * 2f * PI.toFloat(); val a1 = ((i + 1).toFloat() / sides) * 2f * PI.toFloat()
                tri(cx, y0 + h, cz, cx + cos(a0) * r1, y0 + h, cz + sin(a0) * r1, cx + cos(a1) * r1, y0 + h, cz + sin(a1) * r1,
                    0f, 1f, 0f, topCol)
            }
        }
    }
}

class GpuMesh(val vbo: Int, val count: Int) {
    companion object {
        fun upload(b: MeshBuilder): GpuMesh = upload(b.data, b.count)
        fun upload(data: FloatArray, count: Int): GpuMesh {
            val bb = ByteBuffer.allocateDirect(count * FLOATS_PER_VERT * 4).order(ByteOrder.nativeOrder())
            bb.asFloatBuffer().put(data, 0, count * FLOATS_PER_VERT)
            val ids = IntArray(1)
            GLES20.glGenBuffers(1, ids, 0)
            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, ids[0])
            GLES20.glBufferData(GLES20.GL_ARRAY_BUFFER, count * FLOATS_PER_VERT * 4, bb, GLES20.GL_STATIC_DRAW)
            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)
            return GpuMesh(ids[0], count)
        }
    }
}
