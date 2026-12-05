package com.jarvis.ai

import java.util.Locale

object JarvisAccentCorrector {

    private val wakeAliases = listOf(
        "jerry's", "jerrys", "jerry", "doris", "travis", "jervis",
        "jarvish", "charvis", "javis", "service", "garvis", "darvis"
    )

    private val phraseFixes = linkedMapOf(
        "good ned" to "good night",
        "good net" to "good night",
        "good knight" to "good night",
        "good mourning" to "good morning",
        "what's up" to "whatsapp",
        "what app" to "whatsapp",
        "watsapp" to "whatsapp",
        "you tube" to "youtube",
        "u tube" to "youtube",
        "insta gram" to "instagram",
        "open the " to "open ",
        "you have any instagram" to "open instagram",
        "you have any whatsapp" to "open whatsapp",
        "you have any youtube" to "open youtube",
        "sound bench" to "volume up",
        "volume of" to "volume up",
        "volume don" to "volume down",
        "go backed" to "go back",
        "cam era" to "camera"
    )

    fun normalize(raw: String): String {
        var text = raw.lowercase(Locale.ROOT).trim()
        if (text.isEmpty()) return ""

        for (alias in wakeAliases) {
            if (text.contains(alias)) {
                text = text.replace(alias, "jarvis")
            }
        }

        for ((wrong, right) in phraseFixes) {
            if (text.contains(wrong)) {
                text = text.replace(wrong, right)
            }
        }

        return text.replace(Regex("\\s+"), " ").trim()
    }

    fun isFuzzyWakeWord(raw: String): Boolean {
        val t = normalize(raw)
        return t.contains("jarvis")
    }
}
