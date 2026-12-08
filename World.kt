package com.portbay.prototype

import java.util.Random
import kotlin.math.*

private fun hash2(ix: Int, iz: Int): Float {
    var h = ix * 374761393 + iz * 668265263
    h = (h xor (h ushr 13)) * 1274126177
    h = h xor (h ushr 16)
    return (h and 0xffff) / 65535f
}

fun vnoise(x: Float, z: Float): Float {
    val ix = floor(x).toInt(); val iz = floor(z).toInt()
    val fx = x - ix; val fz = z - iz
    val sx = fx * fx * (3f - 2f * fx); val sz = fz * fz * (3f - 2f * fz)
    val a = hash2(ix, iz); val b = hash2(ix + 1, iz); val c = hash2(ix, iz + 1); val d = hash2(ix + 1, iz + 1)
    return (a + (b - a) * sx) + ((c + (d - c) * sx) - (a + (b - a) * sx)) * sz
}

fun fbm(x: Float, z: Float): Float {
    var s = 0f; var a = 0.5f; var f = 0.0022f
    for (o in 0 until 5) { s += a * vnoise(x * f, z * f); a *= 0.5f; f *= 2.1f }
    return s / 0.97f
}

/** Height-field terrain: flat near the road, rising into mountains/winter peaks away from it. */
class Terrain(private val track: Track) {
    val cell = 36f
    val x0: Float; val z0: Float
    val nx: Int; val nz: Int
    val h: FloatArray
    val col: FloatArray
    val nrm: FloatArray

    init {
        var minX = Float.MAX_VALUE; var maxX = -Float.MAX_VALUE; var minZ = Float.MAX_VALUE; var maxZ = -Float.MAX_VALUE
        for (i in 0 until track.n) {
            minX = min(minX, track.px[i]); maxX = max(maxX, track.px[i]); minZ = min(minZ, track.pz[i]); maxZ = max(maxZ, track.pz[i])
        }
        val margin = 760f
        x0 = minX - margin; z0 = minZ - margin
        nx = ((maxX - minX + 2 * margin) / cell).toInt() + 1
        nz = ((maxZ - minZ + 2 * margin) / cell).toInt() + 1
        h = FloatArray(nx * nz); col = FloatArray(nx * nz * 3); nrm = FloatArray(nx * nz * 3)
        val dist = FloatArray(nx * nz); val uu = FloatArray(nx * nz)
        val w = FloatArray(4)
        val amps = floatArrayOf(3f, 14f, 100f, 85f)
        for (iz in 0 until nz) for (ix in 0 until nx) {
            val x = x0 + ix * cell; val z = z0 + iz * cell
            var bi = 0; var bd = Float.MAX_VALUE
            for (i in 0 until track.n) {
                val dx = x - track.px[i]; val dz = z - track.pz[i]
                val d = dx * dx + dz * dz
                if (d < bd) { bd = d; bi = i }
            }
            val d = sqrt(bd); val u = bi.toFloat() / track.n
            track.zoneWeights(u, w)
            val amp = w[0] * amps[0] + w[1] * amps[1] + w[2] * amps[2] + w[3] * amps[3]
            val f = fbm(x, z)
            val k = Track.smooth(55f, 320f, d)
            val ridge = 1f - abs(2f * fbm(x + 913f, z - 411f) - 1f)
            h[iz * nx + ix] = amp * k * (0.15f + 1.15f * f.pow(1.4f) + 0.55f * ridge * ridge * k)
            dist[iz * nx + ix] = d; uu[iz * nx + ix] = u
        }
        val city = Col(0.34f, 0.35f, 0.34f); val dry = Col(0.50f, 0.53f, 0.29f)
        val grass = Col(0.27f, 0.39f, 0.19f); val rock = Col(0.46f, 0.43f, 0.40f); val snow = Col(0.93f, 0.95f, 0.98f)
        for (iz in 0 until nz) for (ix in 0 until nx) {
            val i = iz * nx + ix
            track.zoneWeights(uu[i], w)
            val hh = h[i]
            val mtn = grass.mix(rock, Track.smooth(28f, 58f, hh)).mix(snow, Track.smooth(80f, 98f, hh))
            val win = snow.mix(rock, 0.65f * Track.smooth(55f, 85f, hh))
            val n = 0.90f + 0.20f * vnoise((x0 + ix * cell) * 0.02f, (z0 + iz * cell) * 0.02f)
            col[i * 3] = (w[0] * city.r + w[1] * dry.r + w[2] * mtn.r + w[3] * win.r) * n
            col[i * 3 + 1] = (w[0] * city.g + w[1] * dry.g + w[2] * mtn.g + w[3] * win.g) * n
            col[i * 3 + 2] = (w[0] * city.b + w[1] * dry.b + w[2] * mtn.b + w[3] * win.b) * n
        }
        for (iz in 0 until nz) for (ix in 0 until nx) {
            val hl = h[iz * nx + max(ix - 1, 0)]; val hr = h[iz * nx + min(ix + 1, nx - 1)]
            val hd = h[max(iz - 1, 0) * nx + ix]; val hu = h[min(iz + 1, nz - 1) * nx + ix]
            var gx = (hl - hr) / (2f * cell); var gz = (hd - hu) / (2f * cell)
            val l = sqrt(gx * gx + 1f + gz * gz)
            val o = (iz * nx + ix) * 3
            nrm[o] = gx / l; nrm[o + 1] = 1f / l; nrm[o + 2] = gz / l
        }
    }

    fun heightAt(x: Float, z: Float): Float {
        val fx = ((x - x0) / cell).coerceIn(0f, nx - 1.001f); val fz = ((z - z0) / cell).coerceIn(0f, nz - 1.001f)
        val ix = fx.toInt(); val iz = fz.toInt(); val tx = fx - ix; val tz = fz - iz
        val a = h[iz * nx + ix]; val b = h[iz * nx + ix + 1]; val c = h[(iz + 1) * nx + ix]; val d = h[(iz + 1) * nx + ix + 1]
        return (a + (b - a) * tx) + ((c + (d - c) * tx) - (a + (b - a) * tx)) * tz
    }
}

/** All static scenery meshes (CPU side). Uploaded to GPU by the renderer. */
class World(val track: Track) {
    val terrain = Terrain(track)
    val ground = MeshBuilder(1 shl 15)
    val road = MeshBuilder(1 shl 15)
    val side = MeshBuilder(1 shl 15)
    val facades = MeshBuilder(1 shl 14)
    val props = MeshBuilder(1 shl 16)
    var buildingCount = 0; var treeCount = 0

    private val rnd = Random(11)
    private val w = FloatArray(4)

    private fun p(x: Float, y: Float, z: Float) = floatArrayOf(x, y, z)

    init {
        buildGround(); buildRoad(); buildBuildings(); buildProps()
    }

    private fun buildGround() {
        val t = terrain
        fun v(ix: Int, iz: Int) {
            val i = iz * t.nx + ix
            val x = t.x0 + ix * t.cell; val z = t.z0 + iz * t.cell
            ground.vert(x, t.h[i] - 0.06f, z, t.nrm[i * 3], t.nrm[i * 3 + 1], t.nrm[i * 3 + 2], x * 0.05f, z * 0.05f,
                Col(t.col[i * 3], t.col[i * 3 + 1], t.col[i * 3 + 2]))
        }
        for (iz in 0 until t.nz - 1) for (ix in 0 until t.nx - 1) {
            v(ix, iz); v(ix + 1, iz); v(ix + 1, iz + 1)
            v(ix, iz); v(ix + 1, iz + 1); v(ix, iz + 1)
        }
    }

    private fun buildRoad() {
        val tr = track
        val half = tr.halfRoad; val edge = tr.shoulderEdge
        val curb = 0.16f
        for (i in 0 until tr.n) {
            val j = (i + 1) % tr.n
            tr.zoneWeights(i.toFloat() / tr.n, w)
            val cold = w[3]
            val roadTint = Col(1f, 1f, 1f).mix(Col(0.80f, 0.86f, 0.96f), cold)
            val v0 = tr.arc[i] / 16f
            val v1 = if (j == 0) tr.length / 16f else tr.arc[j] / 16f
            val ax = tr.px[i] - tr.rx[i] * half; val az = tr.pz[i] - tr.rz[i] * half
            val bx = tr.px[i] + tr.rx[i] * half; val bz = tr.pz[i] + tr.rz[i] * half
            val cx = tr.px[j] + tr.rx[j] * half; val cz = tr.pz[j] + tr.rz[j] * half
            val dx = tr.px[j] - tr.rx[j] * half; val dz = tr.pz[j] - tr.rz[j] * half
            road.quad(p(ax, 0.03f, az), p(bx, 0.03f, bz), p(cx, 0.03f, cz), p(dx, 0.03f, dz), 0f, v0, 1f, v1, roadTint)
            // shoulders / sidewalks on both sides
            val city = w[0]
            val shCol = Col(0.42f, 0.40f, 0.36f).mix(Col(0.55f, 0.55f, 0.53f), city).mix(Col(0.86f, 0.89f, 0.94f), cold)
            val y = 0.03f + curb * city
            for (s in intArrayOf(-1, 1)) {
                val i0x = tr.px[i] + tr.rx[i] * half * s; val i0z = tr.pz[i] + tr.rz[i] * half * s
                val i1x = tr.px[i] + tr.rx[i] * edge * s; val i1z = tr.pz[i] + tr.rz[i] * edge * s
                val j1x = tr.px[j] + tr.rx[j] * edge * s; val j1z = tr.pz[j] + tr.rz[j] * edge * s
                val j0x = tr.px[j] + tr.rx[j] * half * s; val j0z = tr.pz[j] + tr.rz[j] * half * s
                side.quad(p(i0x, y, i0z), p(i1x, y, i1z), p(j1x, y, j1z), p(j0x, y, j0z), 0f, 0f, 1f, 1f, shCol)
                if (city > 0.05f) // kerb face
                    side.quad(p(i0x, 0.03f, i0z), p(i0x, y, i0z), p(j0x, y, j0z), p(j0x, 0.03f, j0z), 0f, 0f, 1f, 1f,
                        Col(0.66f, 0.66f, 0.64f))
            }
        }
    }

    private fun buildBuildings() {
        val tr = track
        val nextFree = FloatArray(6)
        for (i in 0 until tr.n step 2) {
            val u = i.toFloat() / tr.n
            if (u >= 0.28f) break
            val fx = tr.tx[i]; val fz = tr.tz[i]
            for (sIdx in 0..1) {
                val s = if (sIdx == 0) -1f else 1f
                // three rows: front, second, far skyline
                val rows = if (u in 0.07f..0.21f) 3 else 2
                for (row in 0 until rows) {
                    val slot = sIdx * 3 + row
                    if (tr.arc[i] < nextFree[slot]) continue
                    val zoneKind = when { u < 0.07f -> 0; u < 0.21f -> 1; else -> 2 }
                    val wA = 12f + rnd.nextFloat() * 8f
                    val dA = 14f + rnd.nextFloat() * 12f
                    val off = 15.5f + dA * 0.5f + row * 46f + rnd.nextFloat() * 6f
                    val hgt = when (zoneKind) {
                        0 -> 8f + rnd.nextFloat() * 8f + row * 4f
                        1 -> 22f + rnd.nextFloat() * 58f + row * 18f
                        else -> 7f + rnd.nextFloat() * 5f
                    }
                    val wide = if (zoneKind == 2) 1.9f else 1f
                    nextFree[slot] = tr.arc[i] + wA * (if (u in 0.21f..0.28f) 1.9f else 1f) + 3f + rnd.nextFloat() * 9f
                    val cx = tr.px[i] + tr.rx[i] * s * off
                    val cz = tr.pz[i] + tr.rz[i] * s * off
                    if (hypot(cx - tr.px[tr.nearestGlobal(cx, cz)], cz - tr.pz[tr.nearestGlobal(cx, cz)]) < 15f + dA * 0.5f) continue
                    val tint = when (zoneKind) {
                        0 -> Col(0.95f, 0.90f, 0.82f).mix(Col(0.85f, 0.78f, 0.70f), rnd.nextFloat())
                        1 -> Col(0.80f, 0.86f, 0.93f).mix(Col(0.96f, 0.94f, 0.90f), rnd.nextFloat())
                        else -> Col(0.78f, 0.60f, 0.48f).mix(Col(0.62f, 0.66f, 0.70f), rnd.nextFloat())
                    }
                    addBuilding(cx, cz, dA * 0.5f, wA * wide * 0.5f, hgt, fx, fz, tint)
                    if (zoneKind == 2 && rnd.nextFloat() < 0.3f && row == 0) {
                        val tx = cx + fx * 30f * s; val tz = cz + fz * 30f * s
                        props.cone(tx, 0f, tz, 5.5f, 5.5f, 11f, 12, Col(0.72f, 0.74f, 0.76f), Col(0.6f, 0.6f, 0.62f))
                    }
                }
            }
        }
    }

    private fun addBuilding(cx: Float, cz: Float, hx: Float, hz: Float, h: Float, fx: Float, fz: Float, tint: Col) {
        val rx = -fz; val rz = fx
        fun pt(sx: Float, sz: Float, y: Float) = p(cx + rx * hx * sx + fx * hz * sz, y, cz + rz * hx * sx + fz * hz * sz)
        val b00 = pt(-1f, -1f, 0f); val b10 = pt(1f, -1f, 0f); val b11 = pt(1f, 1f, 0f); val b01 = pt(-1f, 1f, 0f)
        val t00 = pt(-1f, -1f, h); val t10 = pt(1f, -1f, h); val t11 = pt(1f, 1f, h); val t01 = pt(-1f, 1f, h)
        val vv = h / 7f
        facades.quad(b00, b10, t10, t00, 0f, 0f, hx * 2f / 12f, vv, tint, cx, h * 0.5f, cz)
        facades.quad(b10, b11, t11, t10, 0f, 0f, hz * 2f / 12f, vv, tint.scale(0.88f), cx, h * 0.5f, cz)
        facades.quad(b11, b01, t01, t11, 0f, 0f, hx * 2f / 12f, vv, tint.scale(0.95f), cx, h * 0.5f, cz)
        facades.quad(b01, b00, t00, t01, 0f, 0f, hz * 2f / 12f, vv, tint.scale(0.82f), cx, h * 0.5f, cz)
        props.quad(t00, t10, t11, t01, 0f, 0f, 1f, 1f, Col(0.34f, 0.34f, 0.35f), cx, h * 0.5f, cz)
        if (h > 30f) props.box(cx, h, cz, hx * 0.35f, 3f, hz * 0.35f, fx, fz, Col(0.5f, 0.5f, 0.52f))
        buildingCount++
    }

    private fun tree(x: Float, z: Float, zone: Int, sc: Float) {
        val y = terrain.heightAt(x, z)
        val trunk = Col(0.30f, 0.21f, 0.13f)
        props.cone(x, y, z, 0.35f * sc, 0.28f * sc, 2.4f * sc, 6, trunk)
        val v = 0.85f + rnd.nextFloat() * 0.3f
        when (zone) {
            3 -> { // snow-covered conifer
                props.cone(x, y + 1.6f * sc, z, 2.7f * sc, 0.5f * sc, 3.6f * sc, 8, Col(0.16f, 0.30f, 0.20f).scale(v), Col(0.92f, 0.95f, 0.98f))
                props.cone(x, y + 3.6f * sc, z, 2.1f * sc, 0.3f * sc, 3.2f * sc, 8, Col(0.88f, 0.92f, 0.96f), Col(0.95f, 0.97f, 1f))
                props.cone(x, y + 5.4f * sc, z, 1.4f * sc, 0.0f, 2.8f * sc, 8, Col(0.93f, 0.96f, 0.99f))
            }
            2 -> { // pine forest
                props.cone(x, y + 1.6f * sc, z, 2.8f * sc, 0.5f * sc, 3.8f * sc, 8, Col(0.10f, 0.26f, 0.12f).scale(v))
                props.cone(x, y + 3.7f * sc, z, 2.2f * sc, 0.3f * sc, 3.4f * sc, 8, Col(0.12f, 0.30f, 0.14f).scale(v))
                props.cone(x, y + 5.6f * sc, z, 1.5f * sc, 0.0f, 3.0f * sc, 8, Col(0.14f, 0.34f, 0.16f).scale(v))
            }
            else -> { // broadleaf
                props.cone(x, y + 2.0f * sc, z, 2.6f * sc, 0.1f * sc, 2.6f * sc, 7, Col(0.28f, 0.40f, 0.14f).scale(v))
                props.cone(x, y + 2.0f * sc, z, 2.6f * sc, 0.1f * sc, -2.0f * sc, 7, Col(0.22f, 0.34f, 0.12f).scale(v))
            }
        }
        treeCount++
    }

    private fun buildProps() {
        val tr = track
        // guard rails + posts (non-city), kerb-side street lights (city), signs
        for (i in 0 until tr.n) {
            val j = (i + 1) % tr.n
            val u = i.toFloat() / tr.n
            tr.zoneWeights(u, w)
            if (w[0] < 0.5f) {
                for (s in intArrayOf(-1, 1)) {
                    val o = 10.9f * s
                    val a = p(tr.px[i] + tr.rx[i] * o, 0.40f, tr.pz[i] + tr.rz[i] * o)
                    val b = p(tr.px[j] + tr.rx[j] * o, 0.40f, tr.pz[j] + tr.rz[j] * o)
                    val c = p(tr.px[j] + tr.rx[j] * o, 0.98f, tr.pz[j] + tr.rz[j] * o)
                    val d = p(tr.px[i] + tr.rx[i] * o, 0.98f, tr.pz[i] + tr.rz[i] * o)
                    props.quad(a, b, c, d, 0f, 0f, 1f, 1f, Col(0.72f, 0.74f, 0.77f))
                    if (i % 3 == 0) props.box(tr.px[i] + tr.rx[i] * (o + s * 0.15f), 0f, tr.pz[i] + tr.rz[i] * (o + s * 0.15f),
                        0.07f, 1.0f, 0.07f, tr.tx[i], tr.tz[i], Col(0.30f, 0.30f, 0.32f))
                }
                if (i % 75 == 40) { // overhead-style roadside sign
                    val o = 13.5f
                    val cx = tr.px[i] + tr.rx[i] * o; val cz = tr.pz[i] + tr.rz[i] * o
                    props.box(cx, 0f, cz, 0.12f, 4.2f, 0.12f, tr.tx[i], tr.tz[i], Col(0.35f, 0.36f, 0.38f))
                    props.box(cx, 3.2f, cz, 1.9f, 1.4f, 0.08f, tr.tx[i], tr.tz[i], Col(0.04f, 0.36f, 0.20f))
                    props.box(cx, 3.6f, cz, 1.5f, 0.12f, 0.1f, tr.tx[i], tr.tz[i], Col(0.9f, 0.9f, 0.9f))
                }
            } else if (i % 12 == 0) {
                for (s in intArrayOf(-1, 1)) {
                    if ((i / 12 + (if (s > 0) 1 else 0)) % 2 != 0) continue
                    val o = 11.6f * s
                    val cx = tr.px[i] + tr.rx[i] * o; val cz = tr.pz[i] + tr.rz[i] * o
                    props.box(cx, 0f, cz, 0.10f, 7.2f, 0.10f, tr.tx[i], tr.tz[i], Col(0.32f, 0.33f, 0.35f))
                    val ax = cx - tr.rx[i] * s * 1.3f; val az = cz - tr.rz[i] * s * 1.3f
                    props.box(ax, 7.0f, az, 1.4f, 0.14f, 0.12f, tr.tx[i], tr.tz[i], Col(0.32f, 0.33f, 0.35f))
                    props.box(cx - tr.rx[i] * s * 2.4f, 6.85f, cz - tr.rz[i] * s * 2.4f, 0.35f, 0.18f, 0.18f,
                        tr.tx[i], tr.tz[i], Col(1.7f, 1.55f, 1.1f))
                }
            }
        }
        // trees
        for (i in 0 until tr.n step 2) {
            val u = i.toFloat() / tr.n
            tr.zoneWeights(u, w)
            val dense = w[1] * 0.35f + w[2] * 1.5f + w[3] * 1.2f + w[0] * 0.05f
            for (s in intArrayOf(-1, 1)) {
                var cnt = dense
                while (cnt > 0f) {
                    if (rnd.nextFloat() < min(cnt, 1f)) {
                        val off = 16f + rnd.nextFloat().pow(1.6f) * 160f
                        val x = tr.px[i] + tr.rx[i] * s * off + (rnd.nextFloat() - 0.5f) * 8f
                        val z = tr.pz[i] + tr.rz[i] * s * off + (rnd.nextFloat() - 0.5f) * 8f
                        val near = tr.nearestGlobal(x, z)
                        if (hypot(x - tr.px[near], z - tr.pz[near]) > 14f && terrain.heightAt(x, z) < 82f) {
                            val zone = if (w[3] > 0.5f) 3 else if (w[2] > 0.4f) 2 else 1
                            tree(x, z, zone, 0.8f + rnd.nextFloat() * 0.7f)
                        }
                    }
                    cnt -= 1f
                }
            }
        }
    }
}
