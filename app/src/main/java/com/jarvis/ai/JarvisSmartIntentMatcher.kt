package com.jarvis.ai

import android.content.Context
import android.content.Intent
import java.util.Locale

object JarvisSmartIntentMatcher {

    private val quickApps = linkedMapOf(
        "instagram" to "com.instagram.android",
        "insta" to "com.instagram.android",
        "whatsapp" to "com.whatsapp",
        "youtube" to "com.google.android.youtube",
        "chrome" to "com.android.chrome",
        "spotify" to "com.spotify.music",
        "phonepe" to "com.phonepe.app",
        "gpay" to "com.google.android.apps.nbu.paisa.user",
        "snapchat" to "com.snapchat.android",
        "telegram" to "org.telegram.messenger"
    )

    fun trySmartAction(context: Context, rawText: String): String? {
        val clean = JarvisAccentCorrector.normalize(rawText)
        if (clean.isEmpty()) return null

        // Direct app launch even if "open" was misheard
        for ((keyword, pkg) in quickApps) {
            if (clean.contains(keyword)) {
                val launchIntent = context.packageManager.getLaunchIntentForPackage(pkg)
                if (launchIntent != null) {
                    launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(launchIntent)
                    val label = keyword.replaceFirstChar { it.titlecase(Locale.ROOT) }
                    return "Opening $label, mama."
                }
            }
        }

        // Catch "good night" / "good morning" after accent correction
        if (clean.contains("good night")) {
            return JarvisKotlinMacros.runQuickMacro(context, "good night")
        }
        if (clean.contains("good morning")) {
            return JarvisKotlinMacros.runQuickMacro(context, "good morning")
        }

        return null
    }
}
