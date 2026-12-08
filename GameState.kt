package com.portbay.prototype

/** Shared between the touch HUD (UI thread) and renderer (GL thread). */
class GameState {
    val track = Track()
    val car = CarPhysics(track)
    val cam = ChaseCamera()

    @Volatile var steer = 0f
    @Volatile var gas = 0f
    @Volatile var brake = 0f
    @Volatile var status = "Loading…"
    @Volatile var modelOk = false
    @Volatile var stats = ""

    var lapTime = 0f; var lastLap = 0f; var bestLap = 0f; var laps = 0
    private var prevIdx = 0

    init { car.reset(12); prevIdx = car.idx }

    val zoneName: String get() = Track.ZONE_NAMES[track.zoneIndex(car.idx.toFloat() / track.n)]
    val speedKmh: Float get() = kotlin.math.abs(car.speed) * 3.6f

    fun update(dt: Float) {
        car.update(dt, steer, gas, brake)
        lapTime += dt
        if (prevIdx > track.n * 3 / 4 && car.idx < track.n / 4) {
            lastLap = lapTime; if (bestLap == 0f || lapTime < bestLap) bestLap = lapTime
            lapTime = 0f; laps++
        }
        prevIdx = car.idx
    }
}
