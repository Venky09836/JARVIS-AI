package com.jarvis.ai

import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraManager
import android.net.Uri
import android.provider.AlarmClock
import java.util.Locale

object JarvisMegaCore {

    fun execute(context: Context, rawCommand: String): String? {
        val cmd = rawCommand.lowercase(Locale.ROOT).trim()
        if (cmd.isEmpty()) return null

        // 1. FLASHLIGHT / TORCH CONTROL
        if (cmd.contains("torch on") || cmd.contains("flash on") || cmd.contains("flashlight on") || cmd.contains("light on")) {
            return if (setTorch(context, true)) "Flashlight ON chesanu mama." else "Flashlight support ledhu mama."
        }
        if (cmd.contains("torch off") || cmd.contains("flash off") || cmd.contains("flashlight off") || cmd.contains("light off")) {
            return if (setTorch(context, false)) "Flashlight OFF chesanu mama." else "Flashlight off cheyalekapoyanu mama."
        }

        // 2. BATTERY & SYSTEM TELEMETRY REPORT
        if (cmd.contains("battery") || cmd.contains("charge")) {
            val s = JarvisSystemTelemetry.readStats(context)
            val chg = if (s.isCharging) "charging lo undi" else "charging lo ledhu"
            return "Battery ${s.batteryPercent} percent undi mama, currently $chg."
        }
        if (cmd.contains("ram") || cmd.contains("memory") || cmd.contains("system report")) {
            val s = JarvisSystemTelemetry.readStats(context)
            return "Free RAM ${s.availRamMb} MB undi out of ${s.totalRamMb} MB. Battery ${s.batteryPercent} percent. All systems normal mama."
        }

        // 3. YOUTUBE DIRECT PLAY / SEARCH
        if (cmd.startsWith("play ")) {
            val query = cmd.removePrefix("play ")
                .replace("on youtube", "")
                .replace("in youtube", "")
                .trim()
            if (query.isNotEmpty()) {
                val url = "https://www.youtube.com/results?search_query=${Uri.encode(query)}"
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                })
                return "YouTube lo $query search chestunna mama."
            }
        }

        // 4. GOOGLE DIRECT SEARCH
        if (cmd.startsWith("search ") || cmd.startsWith("google ")) {
            val query = cmd.removePrefix("search ")
                .removePrefix("google ")
                .replace("on google", "")
                .trim()
            if (query.isNotEmpty()) {
                val url = "https://www.google.com/search?q=${Uri.encode(query)}"
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                })
                return "Google lo $query search chestunna mama."
            }
        }

        // 5. QUICK TIMER (e.g., "set timer 5 minutes")
        if (cmd.contains("timer")) {
            val mins = Regex("\\d+").find(cmd)?.value?.toIntOrNull() ?: 1
            val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
                putExtra(AlarmClock.EXTRA_LENGTH, mins * 60)
                putExtra(AlarmClock.EXTRA_SKIP_UI, false)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            return try {
                context.startActivity(intent)
                "$mins minute timer set chestunna mama."
            } catch (e: Exception) {
                "Timer app open avvaledhu mama."
            }
        }

        // 6. QUICK ALARM (e.g., "open alarm" or "set alarm")
        if (cmd.contains("alarm")) {
            val intent = Intent(AlarmClock.ACTION_SHOW_ALARMS).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            return try {
                context.startActivity(intent)
                "Alarms open chesanu mama."
            } catch (e: Exception) {
                "Alarm app open avvaledhu mama."
            }
        }

        return null
    }

    private fun setTorch(context: Context, turnOn: Boolean): Boolean {
        return try {
            val cm = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val cameraId = cm.cameraIdList.firstOrNull() ?: return false
            cm.setTorchMode(cameraId, turnOn)
            true
        } catch (e: Exception) {
            false
        }
    }
}
