package com.jarvis.ai;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

public class ContinuousAudioSentinel extends Service {

    public static boolean isRunning = false;
    private static ContinuousAudioSentinel instance;

    private final AtomicBoolean monitoring = new AtomicBoolean(false);
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private Thread audioThread;
    private AudioRecord audioRecord;
    private SpeechRecognizer commandRecognizer;
    private OfflineSpeechEngine engine;
    private SharedPreferences prefs;

    private WindowManager windowManager;
    private View hudBubble;
    private long activeUntil = 0L;
    private long lastTriggerMs = 0L;

    public static void pauseSentinel() {
        if (instance != null) {
            instance.monitoring.set(false);
            instance.stopRawRecorder();
            instance.mainHandler.post(() -> instance.destroyCommandRecognizer());
        }
    }

    public static void resumeSentinel() {
        if (instance != null && !MainActivity.isForeground) {
            instance.startMonitoringLoop();
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
        isRunning = true;
        prefs = getSharedPreferences("jarvis_prefs", MODE_PRIVATE);
        engine = OfflineSpeechEngine.getInstance(this);
        startSentinelNotification();
        createHudBubble();
        if (!MainActivity.isForeground) {
            startMonitoringLoop();
        }
    }

    private void startSentinelNotification() {
        String chId = "jarvis_raw_sentinel";
        NotificationChannel ch = new NotificationChannel(
                chId, "J.A.R.V.I.S. Raw Audio Sentinel", NotificationManager.IMPORTANCE_LOW);
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (nm != null) nm.createNotificationChannel(ch);

        Notification notif = new Notification.Builder(this, chId)
                .setContentTitle("J.A.R.V.I.S. Sentinel Running")
                .setContentText("Continuous mic guard active outside app")
                .setSmallIcon(R.drawable.ic_jarvis_icon)
                .setOngoing(true)
                .build();

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            startForeground(2001, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE);
        } else {
            startForeground(2001, notif);
        }
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private void createHudBubble() {
        windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
        TextView tv = new TextView(this);
        tv.setText("J.A.");
        tv.setTextColor(Color.parseColor("#00E5FF"));
        tv.setTextSize(13);
        tv.setGravity(Gravity.CENTER);
        tv.setBackgroundResource(R.drawable.jarvis_bubble_bg);

        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                dp(58), dp(58),
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        lp.x = dp(14);
        lp.y = dp(240);

        tv.setOnTouchListener(new View.OnTouchListener() {
            private int ix, iy;
            private float sx, sy;
            private long downTime;

            @Override
            public boolean onTouch(View v, MotionEvent e) {
                switch (e.getAction()) {
                    case MotionEvent.ACTION_DOWN:
                        ix = lp.x;
                        iy = lp.y;
                        sx = e.getRawX();
                        sy = e.getRawY();
                        downTime = System.currentTimeMillis();
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        lp.x = ix + (int) (e.getRawX() - sx);
                        lp.y = iy + (int) (e.getRawY() - sy);
                        windowManager.updateViewLayout(tv, lp);
                        return true;
                    case MotionEvent.ACTION_UP:
                        float dx = Math.abs(e.getRawX() - sx);
                        float dy = Math.abs(e.getRawY() - sy);
                        long dur = System.currentTimeMillis() - downTime;
                        if (dx < dp(10) && dy < dp(10)) {
                            if (dur >= 500) {
                                Intent i = new Intent(ContinuousAudioSentinel.this, MainActivity.class);
                                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                                startActivity(i);
                            } else {
                                triggerCommandCapture();
                            }
                        }
                        return true;
                }
                return false;
            }
        });

        hudBubble = tv;
        windowManager.addView(hudBubble, lp);
    }

    public synchronized void startMonitoringLoop() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            return;
        }
        if (monitoring.getAndSet(true)) return;

        audioThread = new Thread(() -> {
            int sampleRate = 16000;
            int minBuf = AudioRecord.getMinBufferSize(
                    sampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
            int bufSize = Math.max(minBuf * 2, 4096);

            try {
                audioRecord = new AudioRecord(
                        MediaRecorder.AudioSource.MIC,
                        sampleRate,
                        AudioFormat.CHANNEL_IN_MONO,
                        AudioFormat.ENCODING_PCM_16BIT,
                        bufSize);
                if (audioRecord.getState() != AudioRecord.STATE_INITIALIZED) {
                    monitoring.set(false);
                    return;
                }
                audioRecord.startRecording();
                short[] pcm = new short[bufSize / 2];

                while (monitoring.get() && !MainActivity.isForeground) {
                    int read = audioRecord.read(pcm, 0, pcm.length);
                    if (read > 0 && !engine.isSpeaking()) {
                        double sumSq = 0;
                        int zcr = 0;
                        for (int i = 0; i < read; i++) {
                            double s = pcm[i] / 32768.0;
                            sumSq += s * s;
                            if (i > 0 && ((pcm[i - 1] >= 0 && pcm[i] < 0) || (pcm[i - 1] < 0 && pcm[i] >= 0))) {
                                zcr++;
                            }
                        }
                        double rms = Math.sqrt(sumSq / read);
                        double zcrRatio = (double) zcr / read;

                        if (rms > 0.045 && zcrRatio > 0.03 && matchesSavedVoiceProfile(rms)) {
                            long now = System.currentTimeMillis();
                            if (now - lastTriggerMs > 1800) {
                                lastTriggerMs = now;
                                activeUntil = now + 12000L;
                                mainHandler.post(this::triggerCommandCapture);
                                Thread.sleep(1500);
                            }
                        }
                    }
                }
            } catch (Exception ignored) {
            } finally {
                stopRawRecorder();
                monitoring.set(false);
                if (!MainActivity.isForeground && isRunning) {
                    mainHandler.postDelayed(this::startMonitoringLoop, 700);
                }
            }
        }, "JarvisRawAudioSentinel");

        audioThread.start();
    }

    private boolean matchesSavedVoiceProfile(double rms) {
        if (!prefs.getBoolean("voice_lock_enabled", false)) return true;
        float savedRms = prefs.getFloat("voice_profile_rms", -1f);
        if (savedRms <= 0f) return true;
        double diffRatio = Math.abs(rms - savedRms) / savedRms;
        return diffRatio <= 0.65;
    }

    private void stopRawRecorder() {
        try {
            if (audioRecord != null) {
                if (audioRecord.getRecordingState() == AudioRecord.RECORDSTATE_RECORDING) {
                    audioRecord.stop();
                }
                audioRecord.release();
                audioRecord = null;
            }
        } catch (Exception ignored) {}
    }

    private void destroyCommandRecognizer() {
        if (commandRecognizer != null) {
            try {
                commandRecognizer.cancel();
                commandRecognizer.destroy();
            } catch (Exception ignored) {}
            commandRecognizer = null;
        }
    }

    private void triggerCommandCapture() {
        stopRawRecorder();
        destroyCommandRecognizer();
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            startMonitoringLoop();
            return;
        }

        commandRecognizer = SpeechRecognizer.createSpeechRecognizer(this);
        commandRecognizer.setRecognitionListener(new RecognitionListener() {
            @Override public void onReadyForSpeech(Bundle params) {}
            @Override public void onBeginningOfSpeech() {}
            @Override public void onRmsChanged(float rmsdB) {}
            @Override public void onBufferReceived(byte[] buffer) {}
            @Override public void onEndOfSpeech() {}
            @Override public void onPartialResults(Bundle partialResults) {}
            @Override public void onEvent(int eventType, Bundle params) {}

            @Override
            public void onError(int error) {
                destroyCommandRecognizer();
                monitoring.set(false);
                if (!MainActivity.isForeground) startMonitoringLoop();
            }

            @Override
            public void onResults(Bundle results) {
                ArrayList<String> list = results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                if (list != null && !list.isEmpty()) {
                    String heard = list.get(0).trim();
                    String low = heard.toLowerCase(Locale.ROOT);
                    if (low.contains("jarvis") || System.currentTimeMillis() < activeUntil) {
                        engine.processCommand(heard);
                    }
                }
                destroyCommandRecognizer();
                monitoring.set(false);
                if (!MainActivity.isForeground) startMonitoringLoop();
            }
        });

        try {
            Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-US");
            intent.putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true);
            commandRecognizer.startListening(intent);
        } catch (Exception e) {
            destroyCommandRecognizer();
            monitoring.set(false);
            startMonitoringLoop();
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (!MainActivity.isForeground) {
            startMonitoringLoop();
        }
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        isRunning = false;
        instance = null;
        monitoring.set(false);
        stopRawRecorder();
        destroyCommandRecognizer();
        if (windowManager != null && hudBubble != null) {
            windowManager.removeView(hudBubble);
        }
        Toast.makeText(this, "J.A.R.V.I.S. Raw Sentinel Stopped", Toast.LENGTH_SHORT).show();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
