package com.jarvis.ai

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView

class JarvisHudDashboard(context: Context) : LinearLayout(context) {

    private val telemetryText: TextView
    val waveformView: JarvisWaveformView
    private val modeBadge: TextView
    private val handler = Handler(Looper.getMainLooper())
    private var running = false

    private val refreshTask = object : Runnable {
        override fun run() {
            if (!running) return
            telemetryText.text = JarvisSystemTelemetry.formatHudLine(context)
            val locked = JarvisVoicePrint.isVoiceLockEnabled(context)
            modeBadge.text = if (locked) "VOICE LOCK: ON" else "VOICE LOCK: OPEN"
            modeBadge.setTextColor(Color.parseColor(if (locked) "#00E676" else "#80DEEA"))
            handler.postDelayed(this, 3000L)
        }
    }

    init {
        orientation = VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        setPadding(dp(12), dp(8), dp(12), dp(8))
        background = GradientDrawable().apply {
            setColor(Color.parseColor("#1400E5FF"))
            setStroke(dp(1), Color.parseColor("#5500E5FF"))
            cornerRadius = dp(14).toFloat()
        }

        telemetryText = TextView(context).apply {
            text = JarvisSystemTelemetry.formatHudLine(context)
            setTextColor(Color.parseColor("#00E5FF"))
            textSize = 10f
            typeface = Typeface.MONOSPACE
            gravity = Gravity.CENTER
            letterSpacing = 0.08f
        }
        addView(telemetryText, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))

        waveformView = JarvisWaveformView(context)
        val waveLp = LayoutParams(LayoutParams.MATCH_PARENT, dp(34)).apply {
            topMargin = dp(6)
            bottomMargin = dp(4)
        }
        addView(waveformView, waveLp)

        modeBadge = TextView(context).apply {
            text = "VOICE LOCK: OPEN"
            setTextColor(Color.parseColor("#80DEEA"))
            textSize = 10f
            typeface = Typeface.MONOSPACE
            gravity = Gravity.CENTER
            letterSpacing = 0.12f
        }
        addView(modeBadge, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
    }

    fun setLive(active: Boolean) {
        waveformView.setLiveActive(active)
    }

    fun startUpdates() {
        running = true
        waveformView.resumeWave()
        handler.removeCallbacks(refreshTask)
        handler.post(refreshTask)
    }

    fun stopUpdates() {
        running = false
        waveformView.pauseWave()
        handler.removeCallbacks(refreshTask)
    }

    private fun dp(v: Int): Int = Math.round(v * resources.displayMetrics.density)
}
