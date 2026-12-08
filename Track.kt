package com.portbay.prototype

import kotlin.math.*

/** Closed driving loop through four regions. Road centre-line samples, evenly spaced by arc length. */
class Track {
    val n = 900
    val px = FloatArray(n); val pz = FloatArray(n)
    val tx = FloatArray(n); val tz = FloatArray(n)   // forward unit vector
    val rx = FloatArray(n); val rz = FloatArray(n)   // right unit vector (right = forward x up)
    val arc = FloatArray(n)
    var length = 0f; private set

    val halfRoad = 8f
    val shoulderEdge = 11f
    /** Max distance of car centre from the centre-line (rail / kerb wall). */
    val limit = 10.0f

    companion object {
        val ZONE_NAMES = arrayOf("DOWNTOWN", "HIGHWAY", "MOUNTAINS", "WINTER")
        private val B = floatArrayOf(0f, 0.28f, 0.50f, 0.74f, 1f)
        private const val BLEND = 0.035f
        fun smooth(a: Float, b: Float, x: Float): Float {
            val t = ((x - a) / (b - a)).coerceIn(0f, 1f); return t * t * (3f - 2f * t)
        }
    }

    init {
        val m = 8000
        val fx = DoubleArray(m + 1); val fz = DoubleArray(m + 1); val cum = DoubleArray(m + 1)
        for (i in 0..m) {
            val t = 2.0 * PI * i / m
            fx[i] = 520.0 * cos(t) + 40.0 * cos(3 * t)
            fz[i] = 330.0 * sin(t) + 30.0 * sin(2 * t)
            if (i > 0) cum[i] = cum[i - 1] + hypot(fx[i] - fx[i - 1], fz[i] - fz[i - 1])
        }
        val total = cum[m]
        length = total.toFloat()
        var j = 0
        for (k in 0 until n) {
            val target = total * k / n
            while (j < m - 1 && cum[j + 1] < target) j++
            val f = ((target - cum[j]) / (cum[j + 1] - cum[j])).coerceIn(0.0, 1.0)
            px[k] = (fx[j] + (fx[j + 1] - fx[j]) * f).toFloat()
            pz[k] = (fz[j] + (fz[j + 1] - fz[j]) * f).toFloat()
            arc[k] = (total * k / n).toFloat()
        }
        for (k in 0 until n) {
            val a = (k + 1) % n; val b = (k - 1 + n) % n
            var dx = px[a] - px[b]; var dz = pz[a] - pz[b]
            val l = hypot(dx, dz); dx /= l; dz /= l
            tx[k] = dx; tz[k] = dz
            rx[k] = -dz; rz[k] = dx
        }
    }

    fun nearest(x: Float, z: Float, hint: Int, window: Int = 40): Int {
        var best = hint; var bd = Float.MAX_VALUE
        for (k in -window..window) {
            val i = ((hint + k) % n + n) % n
            val dx = x - px[i]; val dz = z - pz[i]
            val d = dx * dx + dz * dz
            if (d < bd) { bd = d; best = i }
        }
        return best
    }

    fun nearestGlobal(x: Float, z: Float): Int {
        var best = 0; var bd = Float.MAX_VALUE
        for (i in 0 until n) {
            val dx = x - px[i]; val dz = z - pz[i]
            val d = dx * dx + dz * dz
            if (d < bd) { bd = d; best = i }
        }
        return best
    }

    fun zoneIndex(u: Float): Int = when {
        u < B[1] -> 0; u < B[2] -> 1; u < B[3] -> 2; else -> 3
    }

    /** Smooth region weights (sum to 1) for blending terrain colours/heights across region borders. */
    fun zoneWeights(u: Float, out: FloatArray = FloatArray(4)): FloatArray {
        val w1 = smooth(B[1] - BLEND, B[1] + BLEND, u) - smooth(B[2] - BLEND, B[2] + BLEND, u)
        val w2 = smooth(B[2] - BLEND, B[2] + BLEND, u) - smooth(B[3] - BLEND, B[3] + BLEND, u)
        val w3 = smooth(B[3] - BLEND, B[3] + BLEND, u) - smooth(1f - BLEND, 1f, u)
        out[1] = w1.coerceAtLeast(0f); out[2] = w2.coerceAtLeast(0f); out[3] = w3.coerceAtLeast(0f)
        out[0] = (1f - out[1] - out[2] - out[3]).coerceAtLeast(0f)
        return out
    }
}
