package com.example.pocketpet

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.*
import android.view.View
import android.view.animation.LinearInterpolator
import kotlin.math.abs
import kotlin.math.sin

enum class Mood { HAPPY, SAD, SLEEPY, SURPRISED, LOVE }

class PetView(c: Context) : View(c) {
    var mood = Mood.HAPPY
        set(v) { field = v; invalidate() }
    private var phase = 0f
    private var jump = 0f
    private val body = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(255, 183, 77) }
    private val dark = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(50, 40, 30); strokeWidth = 6f; style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(50, 40, 30) }
    private val heart = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(233, 30, 99); textSize = 40f }

    init {
        ValueAnimator.ofFloat(0f, (Math.PI * 2).toFloat()).apply {
            duration = 1400; repeatCount = ValueAnimator.INFINITE; interpolator = LinearInterpolator()
            addUpdateListener { phase = it.animatedValue as Float; invalidate() }
        }.start()
    }

    fun poke() {
        mood = Mood.LOVE
        ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 450
            addUpdateListener { jump = sin(it.animatedFraction * Math.PI).toFloat() * 50f; invalidate() }
        }.start()
        postDelayed({ if (mood == Mood.LOVE) mood = Mood.HAPPY }, 1500)
    }

    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(220, 220)

    override fun onDraw(c: Canvas) {
        val bob = if (mood == Mood.SLEEPY) 3f else 8f
        val sq = 1f + 0.05f * sin(phase)
        val cx = width / 2f
        val cy = height - 90f - jump + bob * sin(phase)
        c.save(); c.scale(sq, 2f - sq, cx, height - 20f)
        c.drawOval(cx - 80, cy - 70, cx + 80, cy + 70, body)
        c.drawCircle(cx - 55, cy - 62, 22f, body); c.drawCircle(cx + 55, cy - 62, 22f, body) // ears
        val ey = cy - 12
        when (mood) {
            Mood.SLEEPY -> { c.drawLine(cx - 40, ey, cx - 20, ey, dark); c.drawLine(cx + 20, ey, cx + 40, ey, dark) }
            Mood.SURPRISED -> { c.drawCircle(cx - 30, ey, 12f, fill); c.drawCircle(cx + 30, ey, 12f, fill) }
            Mood.SAD -> { c.drawCircle(cx - 30, ey, 7f, fill); c.drawCircle(cx + 30, ey, 7f, fill) }
            else -> { c.drawCircle(cx - 30, ey, 8f, fill); c.drawCircle(cx + 30, ey, 8f, fill) }
        }
        val m = RectF(cx - 20, cy + 10, cx + 20, cy + 40)
        when (mood) {
            Mood.SAD -> c.drawArc(RectF(cx - 20, cy + 25, cx + 20, cy + 55), 200f, 140f, false, dark)
            Mood.SURPRISED -> c.drawOval(RectF(cx - 8, cy + 18, cx + 8, cy + 38), fill)
            Mood.SLEEPY -> c.drawLine(cx - 10, cy + 25, cx + 10, cy + 25, dark)
            else -> c.drawArc(m, 20f, 140f, false, dark)
        }
        c.restore()
        if (mood == Mood.LOVE) c.drawText("♥", cx + 40, cy - 80 - jump / 2, heart)
        if (mood == Mood.SLEEPY) c.drawText("z", cx + 50, cy - 70, dark.apply { style = Paint.Style.FILL; textSize = 36f }.also { it.style = Paint.Style.STROKE })
    }
}
