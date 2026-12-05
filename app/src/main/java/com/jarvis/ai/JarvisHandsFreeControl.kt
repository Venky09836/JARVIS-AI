package com.jarvis.ai

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.SystemClock
import android.provider.MediaStore
import android.provider.Settings
import android.view.KeyEvent
import java.util.Locale

object JarvisHandsFreeControl {

    var accessibilityBridge: ((String) -> Boolean)? = null

    fun execute(context: Context, rawCommand: String): String? {
        val cmd = rawCommand.lowercase(Locale.ROOT).trim()
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

        return when {
            cmd.contains("volume up") || cmd.contains("sound penchu") || cmd.contains("increase volume") -> {
                audio?.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI)
                "Volume penchanu mama."
            }
            cmd.contains("volume down") || cmd.contains("sound thagginchu") || cmd.contains("decrease volume") -> {
                audio?.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
                "Volume thagginchanu mama."
            }
            cmd.contains("full volume") || cmd.contains("max volume") -> {
                audio?.let {
                    val max = it.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                    it.setStreamVolume(AudioManager.STREAM_MUSIC, max, AudioManager.FLAG_SHOW_UI)
                }
                "Full volume pettanu mama."
            }
            cmd.contains("mute") || cmd.contains("silent") -> {
                audio?.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_MUTE, AudioManager.FLAG_SHOW_UI)
                "Phone mute chesanu mama."
            }
            cmd.contains("pause") || cmd.contains("play music") || cmd.contains("resume") -> {
                sendMediaKey(audio, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
                "Done mama."
            }
            cmd.contains("next song") || cmd.contains("next track") -> {
                sendMediaKey(audio, KeyEvent.KEYCODE_MEDIA_NEXT)
                "Next song play chestunna mama."
            }
            cmd.contains("previous song") || cmd.contains("last song") -> {
                sendMediaKey(audio, KeyEvent.KEYCODE_MEDIA_PREVIOUS)
                "Previous song play chestunna mama."
            }
            cmd.contains("go home") || cmd.contains("home screen") -> {
                val home = Intent(Intent.ACTION_MAIN).apply {
                    addCategory(Intent.CATEGORY_HOME)
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                }
                context.startActivity(home)
                "Home screen ki vacham mama."
            }
            cmd.contains("open camera") || cmd.contains("take photo") -> {
                val cam = Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                }
                context.startActivity(cam)
                "Camera open chesanu mama."
            }
            cmd.contains("open settings") -> {
                val s = Intent(Settings.ACTION_SETTINGS).apply { flags = Intent.FLAG_ACTIVITY_NEW_TASK }
                context.startActivity(s)
                "Settings open chesanu mama."
            }
            cmd.contains("wifi settings") || cmd.contains("open wifi") -> {
                val w = Intent(Settings.ACTION_WIFI_SETTINGS).apply { flags = Intent.FLAG_ACTIVITY_NEW_TASK }
                context.startActivity(w)
                "Wi-Fi settings open chesanu mama."
            }
            cmd.contains("bluetooth settings") || cmd.contains("open bluetooth") -> {
                val b = Intent(Settings.ACTION_BLUETOOTH_SETTINGS).apply { flags = Intent.FLAG_ACTIVITY_NEW_TASK }
                context.startActivity(b)
                "Bluetooth settings open chesanu mama."
            }
            cmd.contains("go back") || cmd == "back" -> {
                if (accessibilityBridge?.invoke("BACK") == true) "Back vacham mama." else null
            }
            cmd.contains("recent apps") || cmd.contains("recents") -> {
                if (accessibilityBridge?.invoke("RECENTS") == true) "Recent apps open chesanu mama." else null
            }
            cmd.contains("notifications") || cmd.contains("notification bar") -> {
                if (accessibilityBridge?.invoke("NOTIFICATIONS") == true) "Notifications open chesanu mama." else null
            }
            cmd.contains("lock screen") || cmd.contains("lock phone") -> {
                if (accessibilityBridge?.invoke("LOCK") == true) "Phone lock chestunna mama." else null
            }
            else -> null
        }
    }

    private fun sendMediaKey(audio: AudioManager?, keyCode: Int) {
        if (audio == null) return
        val now = SystemClock.uptimeMillis()
        audio.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0))
        audio.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, keyCode, 0))
    }
}
