package com.portbay.prototype

import android.content.Context
import android.graphics.*
import android.view.MotionEvent
import android.view.View
import kotlin.math.*

/** Racing HUD + multi-touch controls drawn over the GL surface. Everything shown here is wired to real state. */
class HudView(context: Context, private val game: GameState) : View(context) {
    private val d = resources.displayMetrics.density
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val accent = Color.rgb(255, 150, 20)
    private val panel = Color.argb(150, 8, 12, 20)

    private val steerL = RectF(); private val steerR = RectF(); private val brakeR = RectF(); private val gasR = RectF()
    private var pL = false; private var pR = false; private var pB = false; private var pG = false
    private val mapPath = Path()
    private var mapBuilt = false

    init { isClickable = true; setWillNotDraw(false) }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        val m = 22 * d; val gap = 14 * d
        val bw = 104 * d; val bh = 100 * d
        steerL.set(m, h - m - bh, m + bw, h - m)
        steerR.set(m + bw + gap, h - m - bh, m + 2 * bw + gap, h - m)
        gasR.set(w - m - 118 * d, h - m - 150 * d, w - m, h - m)
        brakeR.set(gasR.left - gap - 104 * d, h - m - 100 * d, gasR.left - gap, h - m)
        mapBuilt = false
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        var l = false; var r = false; var b = false; var g = false
        val up = e.actionMasked == MotionEvent.ACTION_UP || e.actionMasked == MotionEvent.ACTION_CANCEL
        if (!up) {
            for (i in 0 until e.pointerCount) {
                if (e.actionMasked == MotionEvent.ACTION_POINTER_UP && i == e.actionIndex) continue
                val x = e.getX(i); val y = e.getY(i)
                if (steerL.contains(x, y)) l = true
                if (steerR.contains(x, y)) r = true
                if (brakeR.contains(x, y)) b = true
                if (gasR.contains(x, y)) g = true
            }
        }
        pL = l; pR = r; pB = b; pG = g
        game.steer = (if (r) 1f else 0f) - (if (l) 1f else 0f)
        game.gas = if (g) 1f else 0f
        game.brake = if (b) 1f else 0f
        return true
    }

    private fun button(rc: RectF, label: String, on: Boolean, col: Int) {
        p.style = Paint.Style.FILL
        p.color = if (on) Color.argb(200, Color.red(col), Color.green(col), Color.blue(col)) else panel
        canvas?.drawRoundRect(rc, 20 * d, 20 * d, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = 2 * d
        p.color = if (on) Color.WHITE else Color.argb(140, 255, 255, 255)
        canvas?.drawRoundRect(rc, 20 * d, 20 * d, p)
        p.style = Paint.Style.FILL; p.color = Color.WHITE
        p.textAlign = Paint.Align.CENTER; p.textSize = 20 * d; p.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        canvas?.drawText(label, rc.centerX(), rc.centerY() + 7 * d, p)
    }

    private var canvas: Canvas? = null

    private fun fmt(t: Float): String {
        val m = (t / 60).toInt(); val s = t - m * 60
        return String.format("%d:%05.2f", m, s)
    }

    override fun onDraw(c: Canvas) {
        canvas = c
        val w = width.toFloat(); val h = height.toFloat()
        val tr = game.track; val car = game.car

        // controls
        button(steerL, "◀", pL, accent); button(steerR, "▶", pR, accent)
        button(brakeR, "BRAKE", pB, Color.rgb(220, 40, 40)); button(gasR, "GAS", pG, Color.rgb(40, 190, 90))

        // top-left: region + status
        p.textAlign = Paint.Align.LEFT; p.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        p.style = Paint.Style.FILL; p.color = panel
        c.drawRoundRect(12 * d, 10 * d, 250 * d, 62 * d, 12 * d, 12 * d, p)
        p.color = accent; p.textSize = 11 * d; c.drawText("PORT BAY  •  BUILD 0.3 DRIVING SLICE", 22 * d, 28 * d, p)
        p.color = Color.WHITE; p.textSize = 19 * d; c.drawText(game.zoneName, 22 * d, 52 * d, p)

        // lap timer
        p.color = panel; c.drawRoundRect(w / 2 - 110 * d, 10 * d, w / 2 + 110 * d, 62 * d, 12 * d, 12 * d, p)
        p.textAlign = Paint.Align.CENTER; p.color = Color.WHITE; p.textSize = 24 * d
        c.drawText("LAP ${game.laps + 1}  " + fmt(game.lapTime), w / 2, 40 * d, p)
        p.textSize = 11 * d; p.color = Color.argb(200, 255, 255, 255)
        c.drawText("BEST " + (if (game.bestLap > 0f) fmt(game.bestLap) else "--:--.--"), w / 2, 56 * d, p)

        // minimap (top right)
        val ms = 130 * d; val mx = w - 14 * d - ms; val my = 12 * d
        p.style = Paint.Style.FILL; p.color = panel; c.drawRoundRect(mx, my, mx + ms, my + ms, 14 * d, 14 * d, p)
        var minX = Float.MAX_VALUE; var maxX = -Float.MAX_VALUE; var minZ = Float.MAX_VALUE; var maxZ = -Float.MAX_VALUE
        for (i in 0 until tr.n) { minX = min(minX, tr.px[i]); maxX = max(maxX, tr.px[i]); minZ = min(minZ, tr.pz[i]); maxZ = max(maxZ, tr.pz[i]) }
        val sc = (ms - 20 * d) / max(maxX - minX, maxZ - minZ)
        val ox = mx + ms / 2 - (minX + maxX) / 2 * sc; val oy = my + ms / 2 + (minZ + maxZ) / 2 * sc
        // map: +x right, +z up
        val zoneCols = intArrayOf(Color.rgb(200, 200, 210), Color.rgb(230, 200, 90), Color.rgb(90, 170, 90), Color.rgb(170, 220, 255))
        p.style = Paint.Style.STROKE; p.strokeWidth = 3.5f * d; p.strokeCap = Paint.Cap.ROUND
        for (i in 0 until tr.n step 6) {
            val j = (i + 6) % tr.n
            p.color = zoneCols[tr.zoneIndex(i.toFloat() / tr.n)]
            c.drawLine(ox + tr.px[i] * sc, oy - tr.pz[i] * sc, ox + tr.px[j] * sc, oy - tr.pz[j] * sc, p)
        }
        p.style = Paint.Style.FILL; p.color = accent
        val cx = ox + car.x * sc; val cy = oy - car.z * sc
        c.drawCircle(cx, cy, 5 * d, p)
        p.color = Color.WHITE
        c.drawLine(cx, cy, cx + sin(car.heading) * 11 * d, cy - cos(car.heading) * 11 * d, p.apply { style = Paint.Style.STROKE; strokeWidth = 2 * d })

        // speedometer (above pedals)
        val sx = brakeR.left - 150 * d; val sy = h - 22 * d
        p.style = Paint.Style.FILL; p.color = panel; c.drawRoundRect(sx - 118 * d, sy - 116 * d, sx + 118 * d, sy, 18 * d, 18 * d, p)
        val kmh = game.speedKmh
        p.textAlign = Paint.Align.CENTER; p.color = Color.WHITE; p.textSize = 54 * d
        p.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD_ITALIC)
        c.drawText(kmh.roundToInt().toString(), sx - 22 * d, sy - 48 * d, p)
        p.textSize = 13 * d; p.color = accent; c.drawText("KM/H", sx - 22 * d, sy - 28 * d, p)
        p.textSize = 40 * d; p.color = Color.WHITE
        c.drawText(if (car.gear == 0) "R" else car.gear.toString(), sx + 75 * d, sy - 44 * d, p)
        p.textSize = 11 * d; p.color = accent; c.drawText("GEAR", sx + 75 * d, sy - 28 * d, p)
        // bar
        val bx0 = sx - 100 * d; val bx1 = sx + 100 * d; val by = sy - 14 * d
        p.style = Paint.Style.FILL; p.color = Color.argb(90, 255, 255, 255); c.drawRect(bx0, by - 5 * d, bx1, by, p)
        val frac = (kmh / (CarPhysics.VMAX * 3.6f)).coerceIn(0f, 1f)
        p.color = if (frac > 0.85f) Color.rgb(230, 50, 40) else accent
        c.drawRect(bx0, by - 5 * d, bx0 + (bx1 - bx0) * frac, by, p)

        // drift / impact flashes
        if (car.drifting) {
            p.textAlign = Paint.Align.CENTER; p.color = accent; p.textSize = 22 * d
            p.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD_ITALIC)
            c.drawText("DRIFT", w / 2, 100 * d, p)
        }
        // honest status line
        p.textAlign = Paint.Align.LEFT; p.textSize = 10 * d; p.typeface = Typeface.DEFAULT
        p.color = if (game.modelOk) Color.argb(190, 255, 255, 255) else Color.rgb(255, 90, 90)
        c.drawText(game.status + "  |  " + game.stats, 14 * d, h - 4 * d, p)
        postInvalidateOnAnimation()
    }
}
