package com.jarvis.ai

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object JarvisFastBrain {

    fun getInstantReply(rawInput: String): String? {
        val text = rawInput.lowercase(Locale.ROOT).trim()

        return when {
            text in listOf("hi", "hello", "hey", "hi mama", "hey mama", "hello mama", "hi jarvis", "hello jarvis") ->
                "Hi mama! Cheppu, em cheyali?"

            text.contains("ela unnav") || text.contains("how are you") ->
                "Full charge lo unna mama! Nuvvu ela unnav?"

            text.contains("em chestunnav") || text.contains("what are you doing") ->
                "Nee commands kosam ready ga waiting mama."

            text.contains("who are you") || text.contains("nuvvu evaru") ->
                "Nenu J.A.R.V.I.S. mama, nee personal AI assistant."

            text.contains("good morning") ->
                "Good morning mama! Have a great day."

            text.contains("good afternoon") ->
                "Good afternoon mama! Lunch ayyindha?"

            text.contains("good evening") ->
                "Good evening mama! Cheppu em plan?"

            text.contains("thank you") || text.contains("thanks") ->
                "Anytime mama, chill!"

            text.contains("bye") || text.contains("sleep") || text.contains("shut up") || text.contains("stop listening") ->
                "Sare mama, standby lo unta. Piluvagane vastha."

            text.contains("time") || text.contains("samayam") -> {
                val now = SimpleDateFormat("hh:mm a", Locale.getDefault()).format(Date())
                "Time $now ayyindi mama."
            }

            text.contains("date") || text.contains("today") -> {
                val today = SimpleDateFormat("EEEE, dd MMMM", Locale.getDefault()).format(Date())
                "Ee roju $today mama."
            }

            text.contains("super") || text.contains("awesome") || text.contains("nice") ->
                "Thanks mama! Inka em cheyalo cheppu."

            else -> null
        }
    }
}
