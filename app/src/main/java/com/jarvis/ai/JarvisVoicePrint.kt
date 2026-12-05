package com.jarvis.ai

import android.content.Context
import kotlin.math.abs

object JarvisVoicePrint {

    private const val PREFS = "jarvis_voiceprint_prefs"
    private const val KEY_ENABLED = "vp_enabled"
    private const val KEY_PITCH = "vp_pitch_zcr"
    private const val KEY_ENERGY = "vp_energy_rms"

    fun saveOwnerSignature(context: Context, avgPitchZcr: Float, avgEnergyRms: Float) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_ENABLED, true)
            .putFloat(KEY_PITCH, avgPitchZcr)
            .putFloat(KEY_ENERGY, avgEnergyRms)
            .apply()
    }

    fun isVoiceLockEnabled(context: Context): Boolean {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_ENABLED, false)
    }

    fun clearVoiceLock(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_ENABLED, false)
            .apply()
    }

    fun matchesOwner(context: Context, currentPitchZcr: Float, currentEnergyRms: Float): Boolean {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (!prefs.getBoolean(KEY_ENABLED, false)) return true

        val savedPitch = prefs.getFloat(KEY_PITCH, -1f)
        val savedEnergy = prefs.getFloat(KEY_ENERGY, -1f)
        if (savedPitch <= 0f || savedEnergy <= 0f) return true

        val pitchDiff = abs(currentPitchZcr - savedPitch) / savedPitch
        val energyDiff = abs(currentEnergyRms - savedEnergy) / savedEnergy

        return pitchDiff <= 0.35f && energyDiff <= 0.60f
    }
}
