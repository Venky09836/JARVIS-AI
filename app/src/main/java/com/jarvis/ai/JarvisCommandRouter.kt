package com.jarvis.ai

import android.content.Context

object JarvisCommandRouter {

    fun handleFastCommand(context: Context, rawCommand: String): String? {
        val cmd = rawCommand.trim()
        if (cmd.isEmpty()) return null

        // 1. Instant call-style conversational replies (<10ms)
        JarvisFastBrain.getInstantReply(cmd)?.let { return it }

        // 2. 100% Hands-Free phone controls (Volume, Media, Camera, Settings, Nav)
        JarvisHandsFreeControl.execute(context, cmd)?.let { return it }

        // 3. Quick Kotlin Macros (Sleep/Normal/Vibrate/System Check)
        JarvisKotlinMacros.runQuickMacro(context, cmd)?.let { return it }

        return null
    }
}
