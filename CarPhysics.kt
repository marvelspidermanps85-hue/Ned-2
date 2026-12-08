package com.portbay.prototype

import kotlin.math.*

/**
 * Arcade car model. Forward = (sin h, cos h); right = (-cos h, sin h). Steering input: +1 = right.
 * Speed/steering dependent yaw, tyre grip that fades into drifts, kerb/rail collision, visual roll+pitch.
 */
class CarPhysics(private val track: Track) {
    var x = 0f; var z = 0f; var heading = 0f
    var vx = 0f; var vz = 0f; var yawRate = 0f
    var steerSm = 0f
    var idx = 0; var lat = 0f
    var speed = 0f            // signed forward speed, m/s
    var roll = 0f; var pitch = 0f   // degrees, visual only
    var hit = 0f              // 0..1 recent impact strength (decays; read by camera)
    var drifting = false; var offRoad = false
    var gear = 1
    var brakeLight = false
    var lastImpact = 0f
    private var accelLong = 0f

    companion object {
        const val VMAX = 80f // m/s ~ 288 km/h
        val SHIFT_KMH = floatArrayOf(0f, 62f, 110f, 160f, 205f, 250f)
    }

    fun reset(index: Int) {
        idx = index.coerceIn(0, track.n - 1)
        x = track.px[idx]; z = track.pz[idx]
        heading = atan2(track.tx[idx], track.tz[idx])
        vx = 0f; vz = 0f; yawRate = 0f; steerSm = 0f; speed = 0f; roll = 0f; pitch = 0f; hit = 0f
    }

    fun update(dt: Float, steerIn: Float, gas: Float, brake: Float) {
        var left = dt
        val before = speed
        while (left > 1e-5f) {
            val h = min(left, 1f / 120f)
            step(h, steerIn, gas, brake)
            left -= h
        }
        // visual-only body motion
        val aLong = if (dt > 0f) (speed - before) / dt else 0f
        accelLong += (aLong - accelLong) * min(1f, 6f * dt)
        val rollT = (0.11f * yawRate * speed).coerceIn(-4.5f, 4.5f)
        val pitchT = (-0.16f * accelLong).coerceIn(-3.0f, 3.0f)
        roll += (rollT - roll) * min(1f, 7f * dt)
        pitch += (pitchT - pitch) * min(1f, 7f * dt)
        hit = max(0f, hit - 2.2f * dt)
        brakeLight = brake > 0.1f
        val kmh = abs(speed) * 3.6f
        var g = 1
        for (i in 1 until SHIFT_KMH.size) if (kmh >= SHIFT_KMH[i]) g = i + 1
        gear = if (speed < -0.5f) 0 else g
    }

    private fun step(dt: Float, steerIn: Float, gas: Float, brake: Float) {
        val rate = when {
            steerIn == 0f -> 7f
            steerIn * steerSm < 0f -> 10f
            else -> 5f
        }
        steerSm += (steerIn - steerSm).coerceIn(-rate * dt, rate * dt)

        var vF = vx * sin(heading) + vz * cos(heading)
        val av = abs(vF)
        val dirSign = if (vF >= -0.3f) 1f else -1f

        // yaw
        val speedFactor = min(av / 6f, 1f)
        val lock = 1f - 0.40f * min(av / 70f, 1f)
        val yawMax = 2.3f / (1f + av / 20f)
        val boost = if (drifting) 1.25f else 1f
        val target = -steerSm * lock * yawMax * speedFactor * boost * dirSign
        yawRate += (target - yawRate) * min(1f, 9f * dt)
        heading += yawRate * dt
        if (heading > PI.toFloat()) heading -= 2f * PI.toFloat() else if (heading < -PI.toFloat()) heading += 2f * PI.toFloat()

        val fx = sin(heading); val fz = cos(heading)
        val rx = -cos(heading); val rz = sin(heading)
        vF = vx * fx + vz * fz
        var vR = vx * rx + vz * rz

        // longitudinal
        if (gas > 0f) {
            if (vF > -0.5f) {
                val k = (vF / VMAX).coerceIn(0f, 1f)
                vF += 20f * (1f - k * k) * gas * dt
            } else vF += 30f * gas * dt
        }
        if (brake > 0f) {
            if (vF > 0.5f) vF = max(0f, vF - 42f * brake * dt)
            else if (gas == 0f) vF = max(vF - 14f * brake * dt, -14f)
        }
        if (gas == 0f && brake == 0f) {
            val d = (1.2f + 0.0012f * vF * vF) * dt
            vF -= sign(vF) * min(abs(vF), d)
        }
        if (offRoad) vF -= sign(vF) * min(abs(vF), 6f * dt)

        // lateral grip, fading into drifts
        var grip = 10f * (if (offRoad) 0.7f else 1f)
        val av2 = abs(vF)
        val sliding = brake > 0.3f && abs(steerSm) > 0.35f && vF > 18f
        grip *= if (sliding) 0.30f else 1f - 0.30f * min(abs(steerSm) * av2 / 55f, 1f)
        val slip = abs(vR) / (av2 + 3f)
        drifting = slip > 0.22f && av2 > 12f
        if (drifting) grip *= 0.8f
        val vR2 = vR * exp(-grip * dt)
        val scrub = abs(vR - vR2) * 0.18f
        vF -= sign(vF) * min(scrub, abs(vF))
        vR = vR2

        vx = fx * vF + rx * vR; vz = fz * vF + rz * vR
        speed = vF
        x += vx * dt; z += vz * dt
        collide(dt)
    }

    private fun collide(dt: Float) {
        val i = track.nearest(x, z, idx)
        idx = i
        val rxT = track.rx[i]; val rzT = track.rz[i]
        val l = (x - track.px[i]) * rxT + (z - track.pz[i]) * rzT
        lat = l
        offRoad = abs(l) > track.halfRoad
        if (abs(l) > track.limit) {
            val side = sign(l)
            val over = abs(l) - track.limit
            x -= rxT * side * over; z -= rzT * side * over
            val vOut = (vx * rxT + vz * rzT) * side
            if (vOut > 0f) {
                vx -= rxT * side * vOut * 1.3f; vz -= rzT * side * vOut * 1.3f
                val s = 1f - min(0.30f, vOut * 0.015f)
                vx *= s; vz *= s
                val strength = min(1f, vOut / 18f)
                hit = max(hit, strength); lastImpact = max(lastImpact, strength)
            }
            vx *= 1f - 0.5f * dt; vz *= 1f - 0.5f * dt
            // glance off: align with road direction
            var th = atan2(track.tx[i], track.tz[i])
            if (speed < 0f) th += PI.toFloat()
            var d = th - heading
            while (d > PI) d -= 2f * PI.toFloat()
            while (d < -PI) d += 2f * PI.toFloat()
            heading += d * min(1f, 3f * dt)
            speed = vx * sin(heading) + vz * cos(heading)
        }
    }
}
