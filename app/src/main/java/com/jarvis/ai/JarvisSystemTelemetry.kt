package com.jarvis.ai

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build

object JarvisSystemTelemetry {

    data class HudStats(
        val batteryPercent: Int,
        val isCharging: Boolean,
        val availRamMb: Long,
        val totalRamMb: Long,
        val deviceModel: String
    )

    fun readStats(context: Context): HudStats {
        val batteryIntent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        val pct = if (level >= 0 && scale > 0) (level * 100) / scale else 0

        val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                status == BatteryManager.BATTERY_STATUS_FULL

        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        am.getMemoryInfo(memInfo)

        val availMb = memInfo.availMem / (1024L * 1024L)
        val totalMb = memInfo.totalMem / (1024L * 1024L)

        return HudStats(
            batteryPercent = pct,
            isCharging = charging,
            availRamMb = availMb,
            totalRamMb = totalMb,
            deviceModel = Build.MODEL ?: "ANDROID"
        )
    }

    fun formatHudLine(context: Context): String {
        val s = readStats(context)
        val chg = if (s.isCharging) "⚡" else ""
        return "BAT ${s.batteryPercent}%$chg  |  RAM ${s.availRamMb}/${s.totalRamMb}MB  |  CORE: ONLINE"
    }
}
