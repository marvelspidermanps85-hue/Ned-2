package com.portbay.prototype

import kotlin.math.*

/** Speed-sensitive third-person chase camera with lagged heading (shows drift), dynamic FOV and impact kick. */
class ChaseCamera {
    val eye = FloatArray(3); val look = FloatArray(3)
    var fov = 58f
    private var camHeading = 0f
    private var dist = 6.8f
    private var height = 2.1f
    private var init = false

    private fun angDiff(a: Float, b: Float): Float {
        var d = a - b
        while (d > PI) d -= 2f * PI.toFloat()
        while (d < -PI) d += 2f * PI.toFloat()
        return d
    }

    fun snap(c: CarPhysics) { camHeading = c.heading; init = true }

    fun update(dt: Float, c: CarPhysics, brake: Float, time: Float) {
        if (!init) snap(c)
        val spd = hypot(c.vx, c.vz)
        val velAngle = if (spd > 6f && c.speed > 0f) atan2(c.vx, c.vz) else c.heading
        val target = c.heading + angDiff(velAngle, c.heading) * 0.35f
        camHeading += angDiff(target, camHeading) * (1f - exp(-4.5f * dt))

        val k = (abs(c.speed) / 80f).coerceIn(0f, 1f)
        val wantDist = 6.6f + 2.2f * k - 0.5f * brake * k + 0.35f * c.hit
        val wantH = 2.0f + 0.5f * k
        dist += (wantDist - dist) * (1f - exp(-3f * dt))
        height += (wantH - height) * (1f - exp(-3f * dt))
        val wantFov = 56f + 22f * Track.smooth(0f, 1f, k) + (if (c.speed > 20f) 0f else 0f)
        fov += (wantFov - fov) * (1f - exp(-2.5f * dt))

        val fx = sin(camHeading); val fz = cos(camHeading)
        val shake = c.hit * 0.10f
        val sx = sin(time * 53f) * shake; val sy = cos(time * 47f) * shake
        eye[0] = c.x - fx * dist + sx
        eye[1] = height + sy
        eye[2] = c.z - fz * dist
        look[0] = c.x + fx * 4.5f; look[1] = 1.0f; look[2] = c.z + fz * 4.5f
    }
}
