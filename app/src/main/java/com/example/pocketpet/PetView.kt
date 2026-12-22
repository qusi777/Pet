package com.example.pocketpet

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.*
import android.view.View
import android.view.animation.LinearInterpolator
import kotlin.math.abs
import kotlin.math.sin

enum class Mood { HAPPY, SAD, SLEEPY, SURPRISED, LOVE, EAT, WORK }

class PetView(c: Context) : View(c) {
    private val body = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(255, 183, 77) }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(50, 40, 30); strokeWidth = 6f; style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(50, 40, 30) }
    private val heart = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(233, 30, 99); textSize = 40f }
    private val zz = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.GRAY; textSize = 36f; isFakeBoldText = true }
    private val cheek = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(90, 255, 80, 80) }

    var mood = Mood.HAPPY
        set(v) { field = v; invalidate() }
    var tint = Color.rgb(255, 183, 77)
        set(v) { field = v; body.color = v; invalidate() }
    var facing = 1
    var jarvis = false
        set(v) { field = v; invalidate() }
    var jState = 0
        set(v) { field = v; invalidate() }
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = RadialGradient(110f, 110f, 105f, intArrayOf(Color.argb(150, 0, 229, 255), Color.argb(0, 0, 229, 255)), floatArrayOf(0.3f, 1f), Shader.TileMode.CLAMP)
    }
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = Color.rgb(0, 229, 255); strokeWidth = 5f; strokeCap = Paint.Cap.ROUND }
    private val core = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(190, 250, 255) }
    var accessory = 0
        set(v) { field = v; invalidate() }
    var sizeF = 1f
        set(v) { field = v; requestLayout() }
    private val acc = Paint(Paint.ANTI_ALIAS_FLAG)
    var walking = false
    private var phase = 0f
    private var jump = 0f
    private var jumpAnimator: ValueAnimator? = null
    private val floatAnimator = ValueAnimator.ofFloat(0f, (Math.PI * 2).toFloat()).apply {
        duration = 1400
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener { phase = it.animatedValue as Float; invalidate() }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (!floatAnimator.isStarted) floatAnimator.start()
    }

    override fun onDetachedFromWindow() {
        floatAnimator.cancel()
        jumpAnimator?.cancel()
        jumpAnimator = null
        jump = 0f
        super.onDetachedFromWindow()
    }

    fun hop() {
        if (!isAttachedToWindow) return
        jumpAnimator?.cancel()
        val animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 420
            addUpdateListener { jump = sin(it.animatedFraction * Math.PI).toFloat() * 28f; invalidate() }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    if (jumpAnimator === animation) jumpAnimator = null
                }
            })
        }
        jumpAnimator = animator
        animator.start()
    }

    fun poke() {
        mood = Mood.LOVE; hop()
        postDelayed({ if (mood == Mood.LOVE) mood = Mood.HAPPY }, 1500)
    }

    private fun drawOrb(c: Canvas) {
        val cx = 110f; val cy = 110f + 4f * sin(phase)
        val speed = when (jState) { 1 -> 3f; 2 -> 6f; 3 -> 2f; else -> 1f }
        val talk = if (jState == 3) abs(sin(phase * 6)) else 0f
        val pulse = 1f + (if (jState == 3) 0.08f * talk else 0.05f * sin(phase * (if (jState == 1) 3f else 1f)))
        c.drawCircle(cx, cy, 105f * pulse, glowPaint)
        ring.strokeWidth = 5f; ring.alpha = 255
        c.drawCircle(cx, cy, 82f * pulse, ring)
        ring.alpha = 140; c.drawCircle(cx, cy, 62f, ring)
        ring.alpha = 255; ring.strokeWidth = 8f
        val deg = phase * 57.2958f * speed
        for (i in 0..2) c.drawArc(RectF(cx - 72, cy - 72, cx + 72, cy + 72), deg + i * 120f, 60f, false, ring)
        ring.strokeWidth = 5f
        c.drawCircle(cx, cy, (26f + 8f * talk) * pulse, core)
    }

    override fun onMeasure(w: Int, h: Int) { val z = (100 * resources.displayMetrics.density * sizeF).toInt(); setMeasuredDimension(z, z) }

    override fun onDraw(c: Canvas) {
        val s = width / 220f
        c.scale(s, s)
        if (jarvis) { drawOrb(c); return }
        val cx = 110f
        val cy = 140f - jump + (if (mood == Mood.SLEEPY) 3f else 6f) * sin(phase)
        val sq = 1f + 0.04f * sin(phase)
        val f = facing.toFloat()
        // feet
        val step = if (walking) (System.currentTimeMillis() / 130 % 2).toInt() else -1
        c.drawOval(cx - 55, 192f - (if (step == 0) 10f else 0f) - jump, cx - 20, 212f - jump, body)
        c.drawOval(cx + 20, 192f - (if (step == 1) 10f else 0f) - jump, cx + 55, 212f - jump, body)
        c.save(); c.scale(sq, 2f - sq, cx, 200f)
        // tail
        c.drawOval(cx - f * 95 - 14, cy + 10 + 10 * sin(phase * 2), cx - f * 70 + 14, cy + 38, body)
        // body + ears
        c.drawOval(cx - 80, cy - 70, cx + 80, cy + 62, body)
        c.drawCircle(cx - 55, cy - 62, 22f, body); c.drawCircle(cx + 55, cy - 62, 22f, body)
        val ey = cy - 15; val ex = f * 6
        val blink = System.currentTimeMillis() % 3600 < 160
        when {
            mood == Mood.SLEEPY || blink -> { c.drawLine(cx - 40 + ex, ey, cx - 20 + ex, ey, line); c.drawLine(cx + 20 + ex, ey, cx + 40 + ex, ey, line) }
            mood == Mood.SURPRISED -> { c.drawCircle(cx - 30 + ex, ey, 12f, ink); c.drawCircle(cx + 30 + ex, ey, 12f, ink) }
            else -> { c.drawCircle(cx - 30 + ex, ey, 8f, ink); c.drawCircle(cx + 30 + ex, ey, 8f, ink) }
        }
        c.drawCircle(cx - 52, ey + 22, 11f, cheek); c.drawCircle(cx + 52, ey + 22, 11f, cheek)
        val mx = cx + ex
        when (mood) {
            Mood.SAD -> c.drawArc(RectF(mx - 18, cy + 22, mx + 18, cy + 50), 200f, 140f, false, line)
            Mood.SURPRISED -> c.drawOval(RectF(mx - 8, cy + 8, mx + 8, cy + 30), ink)
            Mood.SLEEPY, Mood.WORK -> c.drawLine(mx - 10, cy + 18, mx + 10, cy + 18, line)
            Mood.EAT -> { val o = 4f + 10f * abs(sin(phase * 4)); c.drawOval(RectF(mx - 14, cy + 8, mx + 14, cy + 8 + o * 1.6f), ink) }
            else -> c.drawArc(RectF(mx - 18, cy - 2, mx + 18, cy + 26), 20f, 140f, false, line)
        }
        // accessories
        when (accessory) {
            1 -> { acc.color = Color.rgb(233, 30, 99)
                c.drawOval(RectF(cx - 32, cy - 84, cx - 4, cy - 62), acc); c.drawOval(RectF(cx + 4, cy - 84, cx + 32, cy - 62), acc)
                acc.color = Color.rgb(173, 20, 87); c.drawCircle(cx, cy - 73, 7f, acc) }
            2 -> { acc.color = Color.rgb(126, 87, 194)
                val p = Path(); p.moveTo(cx - 28, cy - 64); p.lineTo(cx, cy - 118); p.lineTo(cx + 28, cy - 64); p.close(); c.drawPath(p, acc)
                acc.color = Color.rgb(255, 235, 59); c.drawCircle(cx, cy - 118, 8f, acc) }
            3 -> { c.drawCircle(cx - 30 + ex, ey, 17f, line); c.drawCircle(cx + 30 + ex, ey, 17f, line); c.drawLine(cx - 13 + ex, ey, cx + 13 + ex, ey, line) }
            4 -> { acc.color = Color.rgb(255, 193, 7)
                val p = Path(); p.moveTo(cx - 32, cy - 64); p.lineTo(cx - 32, cy - 100); p.lineTo(cx - 16, cy - 82); p.lineTo(cx, cy - 104)
                p.lineTo(cx + 16, cy - 82); p.lineTo(cx + 32, cy - 100); p.lineTo(cx + 32, cy - 64); p.close(); c.drawPath(p, acc) }
        }
        c.restore()
        if (mood == Mood.LOVE) c.drawText("♥", cx + 45, cy - 75 - jump / 2, heart)
        if (mood == Mood.SLEEPY) c.drawText("z", cx + 50, cy - 70, zz)
        if (mood == Mood.WORK) c.drawText("📖", cx + 40, cy - 70, zz)
    }
}
