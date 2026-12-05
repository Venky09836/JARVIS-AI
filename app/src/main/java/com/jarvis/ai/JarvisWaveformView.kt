package com.jarvis.ai

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import android.view.animation.LinearInterpolator
import kotlin.math.sin

class JarvisWaveformView(context: Context) : View(context) {

    private val barCount = 24
    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#00E5FF")
    }
    private val rect = RectF()
    private var phase = 0f
    private var active = false
    private var animator: ValueAnimator? = null

    init {
        animator = ValueAnimator.ofFloat(0f, (Math.PI * 2).toFloat()).apply {
            duration = 1200L
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener {
                phase = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    fun setLiveActive(isLive: Boolean) {
        active = isLive
        barPaint.color = Color.parseColor(if (isLive) "#FF1744" else "#00E5FF")
        invalidate()
    }

    fun pauseWave() { animator?.pause() }
    fun resumeWave() { animator?.resume() }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        val cy = h / 2f
        val step = w / barCount
        val barWidth = step * 0.55f

        for (i in 0 until barCount) {
            val wave = sin(phase + i * 0.45f).toFloat()
            val amp = if (active) (0.35f + 0.60f * kotlin.math.abs(wave)) else (0.12f + 0.18f * kotlin.math.abs(wave))
            val barH = (h * amp).coerceAtLeast(8f)
            val left = i * step + (step - barWidth) / 2f
            rect.set(left, cy - barH / 2f, left + barWidth, cy + barH / 2f)
            canvas.drawRoundRect(rect, barWidth / 2f, barWidth / 2f, barPaint)
        }
    }

    override fun onDetachedFromWindow() {
        animator?.cancel()
        super.onDetachedFromWindow()
    }
}
