package com.jarvis.ai

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper
import kotlin.math.sqrt

object JarvisVoiceEnroller {

    fun enrollOwnerVoice(context: Context, onResult: (Boolean, String) -> Unit) {
        val main = Handler(Looper.getMainLooper())
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            main.post { onResult(false, "Mic permission ledhu mama.") }
            return
        }

        Thread {
            val sampleRate = 16000
            val minBuf = AudioRecord.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )
            val bufSize = (minBuf * 2).coerceAtLeast(4096)
            var recorder: AudioRecord? = null

            try {
                recorder = AudioRecord(
                    MediaRecorder.AudioSource.MIC,
                    sampleRate,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    bufSize
                )
                if (recorder.state != AudioRecord.STATE_INITIALIZED) {
                    main.post { onResult(false, "Mic busy ga undi. Offline AI stop chesi malli try cheyi.") }
                    return@Thread
                }

                val buffer = ShortArray(1024)
                recorder.startRecording()

                var totalZcr = 0.0
                var totalRms = 0.0
                var frames = 0
                val endTime = System.currentTimeMillis() + 2500L

                while (System.currentTimeMillis() < endTime) {
                    val read = recorder.read(buffer, 0, buffer.size)
                    if (read > 1) {
                        var sumSq = 0.0
                        var crossings = 0
                        for (i in 0 until read) {
                            val s = buffer[i].toDouble()
                            sumSq += s * s
                            if (i > 0 && ((buffer[i] >= 0 && buffer[i - 1] < 0) || (buffer[i] < 0 && buffer[i - 1] >= 0))) {
                                crossings++
                            }
                        }
                        val rms = sqrt(sumSq / read)
                        if (rms > 300.0) { // ignore silence
                            totalRms += rms
                            totalZcr += crossings.toDouble() / read
                            frames++
                        }
                    }
                }

                recorder.stop()
                recorder.release()
                recorder = null

                if (frames < 3) {
                    main.post { onResult(false, "Voice sarigga vinapadaledhu mama. Koncham gattiga 'Hey Jarvis' ani cheppu.") }
                    return@Thread
                }

                val avgZcr = (totalZcr / frames).toFloat()
                val avgRms = (totalRms / frames).toFloat()
                JarvisVoicePrint.saveOwnerSignature(context, avgZcr, avgRms)

                main.post { onResult(true, "Voice Lock ON ayyindi mama! Only nee voice saved.") }
            } catch (e: Exception) {
                try { recorder?.release() } catch (_: Exception) {}
                main.post { onResult(false, "Enroll error: ${e.message}") }
            }
        }.start()
    }
}
