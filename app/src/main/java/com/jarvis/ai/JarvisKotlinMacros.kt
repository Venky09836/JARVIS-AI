package com.jarvis.ai

import android.content.Context
import android.media.AudioManager
import android.widget.Toast

object JarvisKotlinMacros {

    fun runQuickMacro(context: Context, command: String): String? {
        val cmd = command.lowercase().trim()
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

        return when {
            cmd.contains("good night") || cmd.contains("sleep mode") -> {
                audio?.ringerMode = AudioManager.RINGER_MODE_SILENT
                "Good night Sir. Silent mode activated."
            }
            cmd.contains("good morning") || cmd.contains("normal mode") -> {
                audio?.ringerMode = AudioManager.RINGER_MODE_NORMAL
                "Good morning Sir. Phone is back to normal mode."
            }
            cmd.contains("vibrate mode") -> {
                audio?.ringerMode = AudioManager.RINGER_MODE_VIBRATE
                "Vibrate mode activated, Sir."
            }
            cmd.contains("kotlin status") || cmd.contains("system check") -> {
                Toast.makeText(context, "Kotlin Engine Active!", Toast.LENGTH_SHORT).show()
                "Kotlin neural module is online and running smoothly, Sir."
            }
            else -> null
        }
    }
}
