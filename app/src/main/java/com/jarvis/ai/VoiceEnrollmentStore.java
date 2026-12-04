package com.jarvis.ai;

import android.content.Context;
import android.content.SharedPreferences;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class VoiceEnrollmentStore {

    public interface EnrollCallback {
        void onComplete(boolean success, double avgRms, String message);
    }

    private static final ExecutorService pool = Executors.newSingleThreadExecutor();

    public static void captureAndSaveVoice(Context ctx, EnrollCallback cb) {
        pool.execute(() -> {
            int rate = 16000;
            int minBuf = AudioRecord.getMinBufferSize(
                    rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
            int bufSize = Math.max(minBuf * 2, 4096);
            AudioRecord rec = null;
            try {
                rec = new AudioRecord(
                        MediaRecorder.AudioSource.MIC,
                        rate,
                        AudioFormat.CHANNEL_IN_MONO,
                        AudioFormat.ENCODING_PCM_16BIT,
                        bufSize);
                if (rec.getState() != AudioRecord.STATE_INITIALIZED) {
                    cb.onComplete(false, 0, "Microphone initialization failed.");
                    return;
                }
                rec.startRecording();
                short[] buf = new short[bufSize / 2];
                long endAt = System.currentTimeMillis() + 2500L;
                double activeSum = 0;
                int activeCount = 0;

                while (System.currentTimeMillis() < endAt) {
                    int n = rec.read(buf, 0, buf.length);
                    if (n > 0) {
                        double sq = 0;
                        for (int i = 0; i < n; i++) {
                            double v = buf[i] / 32768.0;
                            sq += v * v;
                        }
                        double rms = Math.sqrt(sq / n);
                        if (rms > 0.025) {
                            activeSum += rms;
                            activeCount++;
                        }
                    }
                }

                if (activeCount < 3) {
                    cb.onComplete(false, 0, "No clear voice detected. Speak 'Jarvis' clearly.");
                    return;
                }

                double avg = activeSum / activeCount;
                SharedPreferences prefs = ctx.getSharedPreferences("jarvis_prefs", Context.MODE_PRIVATE);
                prefs.edit()
                        .putBoolean("voice_lock_enabled", true)
                        .putFloat("voice_profile_rms", (float) avg)
                        .apply();
                cb.onComplete(true, avg, "Voice signature saved.");
            } catch (Exception e) {
                cb.onComplete(false, 0, "Error capturing voice: " + e.getMessage());
            } finally {
                try {
                    if (rec != null) {
                        if (rec.getRecordingState() == AudioRecord.RECORDSTATE_RECORDING) rec.stop();
                        rec.release();
                    }
                } catch (Exception ignored) {}
            }
        });
    }

    public static void clearVoiceLock(Context ctx) {
        ctx.getSharedPreferences("jarvis_prefs", Context.MODE_PRIVATE)
                .edit()
                .putBoolean("voice_lock_enabled", false)
                .remove("voice_profile_rms")
                .apply();
    }
}
