package com.jarvis.ai;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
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

public class WakeWordSentinelService extends Service {

    public static boolean isRunning = false;
    private static WakeWordSentinelService instance;

    private WindowManager windowManager;
    private View bubbleView;
    private GradientDrawable bubbleBg;
    private SpeechRecognizer sentinelRecognizer;
    private OfflineSpeechEngine engine;
    private SharedPreferences prefs;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean isDestroyed = false;
    private long activeSessionUntil = 0L;

    private float sumRms = 0f;
    private float maxRms = 0f;
    private int rmsSamples = 0;

    private final Runnable sentinelHeartbeat = () -> {
        if (!isDestroyed && !MainActivity.isForeground) {
            updateBubbleState();
            startSentinelLoop(220);
        }
    };

    public static void pauseSentinel() {
        if (instance != null) {
            instance.handler.post(() -> {
                instance.handler.removeCallbacksAndMessages(null);
                instance.activeSessionUntil = 0L;
                instance.updateBubbleState();
                instance.releaseRecognizer();
            });
        }
    }

    public static void resumeSentinel() {
        if (instance != null && !instance.isDestroyed) {
            instance.startSentinelLoop(300);
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
        isRunning = true;
        prefs = getSharedPreferences("jarvis_prefs", MODE_PRIVATE);
        engine = OfflineSpeechEngine.getInstance(this);
        startSentinelForeground();
        attachFloatingBubble();
        if (!MainActivity.isForeground) {
            startSentinelLoop(300);
        }
    }

    private boolean isInActiveWindow() {
        return System.currentTimeMillis() < activeSessionUntil;
    }

    private void openActiveWindow() {
        activeSessionUntil = System.currentTimeMillis() + 15000L;
        updateBubbleState();
    }

    private void resetMetrics() {
        sumRms = 0f;
        maxRms = 0f;
        rmsSamples = 0;
    }

    private void recordSample(float rmsdB) {
        if (rmsdB > -1f) {
            float norm = Math.max(0f, rmsdB + 2f);
            sumRms += norm;
            if (norm > maxRms) maxRms = norm;
            rmsSamples++;
        }
    }

    private boolean isAuthorizedSpeaker() {
        if (!prefs.getBoolean("voice_lock_enabled", false)) return true;
        float refAvg = prefs.getFloat("voice_ref_avg", -1f);
        float refMax = prefs.getFloat("voice_ref_max", -1f);
        if (refAvg <= 0f || refMax <= 0f || rmsSamples < 2) return true;

        float curAvg = sumRms / rmsSamples;
        float avgDiff = Math.abs(curAvg - refAvg) / refAvg;
        float maxDiff = Math.abs(maxRms - refMax) / refMax;
        return avgDiff <= 0.45f && maxDiff <= 0.50f;
    }

    private void updateBubbleState() {
        boolean active = isInActiveWindow();
        handler.post(() -> {
            if (bubbleBg != null) {
                bubbleBg.setStroke(dp(3), Color.parseColor(active ? "#FF4081" : "#00E5FF"));
                bubbleBg.setColor(Color.parseColor(active ? "#DD2A0818" : "#CC040810"));
            }
        });
    }

    private void startSentinelForeground() {
        String channelId = "jarvis_sentinel_channel";
        NotificationChannel channel = new NotificationChannel(
                channelId, "J.A.R.V.I.S. Sentinel", NotificationManager.IMPORTANCE_LOW);
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (nm != null) nm.createNotificationChannel(channel);

        Notification notif = new Notification.Builder(this, channelId)
                .setContentTitle("J.A.R.V.I.S. Sentinel Active")
                .setContentText("Say 'Jarvis' in any app or tap bubble")
                .setSmallIcon(R.drawable.ic_jarvis_icon)
                .setOngoing(true)
                .build();

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            startForeground(1002, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE);
        } else {
            startForeground(1002, notif);
        }
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private void attachFloatingBubble() {
        windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);

        TextView bubble = new TextView(this);
        bubble.setText("J");
        bubble.setTextColor(Color.WHITE);
        bubble.setTextSize(18);
        bubble.setGravity(Gravity.CENTER);

        bubbleBg = new GradientDrawable();
        bubbleBg.setShape(GradientDrawable.OVAL);
        bubbleBg.setColor(Color.parseColor("#CC040810"));
        bubbleBg.setStroke(dp(3), Color.parseColor("#00E5FF"));
        bubble.setBackground(bubbleBg);

        WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                dp(54), dp(54),
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP | Gravity.START;
        params.x = dp(16);
        params.y = dp(260);

        bubble.setOnTouchListener(new View.OnTouchListener() {
            private int initialX, initialY;
            private float initialTouchX, initialTouchY;
            private long touchStartTime;

            @Override
            public boolean onTouch(View v, MotionEvent event) {
                switch (event.getAction()) {
                    case MotionEvent.ACTION_DOWN:
                        initialX = params.x;
                        initialY = params.y;
                        initialTouchX = event.getRawX();
                        initialTouchY = event.getRawY();
                        touchStartTime = System.currentTimeMillis();
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        params.x = initialX + (int) (event.getRawX() - initialTouchX);
                        params.y = initialY + (int) (event.getRawY() - initialTouchY);
                        windowManager.updateViewLayout(bubble, params);
                        return true;
                    case MotionEvent.ACTION_UP:
                        float dx = Math.abs(event.getRawX() - initialTouchX);
                        float dy = Math.abs(event.getRawY() - initialTouchY);
                        long dur = System.currentTimeMillis() - touchStartTime;
                        if (dx < dp(10) && dy < dp(10)) {
                            if (dur >= 550) {
                                Intent i = new Intent(WakeWordSentinelService.this, MainActivity.class);
                                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                                startActivity(i);
                            } else {
                                openActiveWindow();
                                startSentinelLoop(100);
                            }
                        }
                        return true;
                }
                return false;
            }
        });

        bubbleView = bubble;
        windowManager.addView(bubbleView, params);
    }

    private void releaseRecognizer() {
        if (sentinelRecognizer != null) {
            try {
                sentinelRecognizer.cancel();
                sentinelRecognizer.destroy();
            } catch (Exception ignored) {}
            sentinelRecognizer = null;
        }
    }

    private void scheduleHeartbeat() {
        handler.removeCallbacks(sentinelHeartbeat);
        if (!isDestroyed && !MainActivity.isForeground) {
            handler.postDelayed(sentinelHeartbeat, 5000);
        }
    }

    private void handleUtterance(String raw) {
        if (raw == null || raw.trim().isEmpty()) return;
        if (!isAuthorizedSpeaker()) return;

        String trimmed = raw.trim();
        String lower = trimmed.toLowerCase(Locale.ROOT);

        if (lower.contains("jarvis")) {
            openActiveWindow();
            int idx = lower.indexOf("jarvis");
            String after = idx >= 0 && trimmed.length() > idx + 6 ? trimmed.substring(idx + 6).trim() : "";
            if (!after.isEmpty()) {
                engine.processCommand(after);
            }
            startSentinelLoop(120);
            return;
        }

        if (isInActiveWindow()) {
            openActiveWindow();
            engine.processCommand(trimmed);
            startSentinelLoop(120);
        }
    }

    private void startSentinelLoop(long delayMs) {
        if (isDestroyed) return;
        handler.removeCallbacksAndMessages(null);
        handler.postDelayed(() -> {
            if (isDestroyed || MainActivity.isForeground) {
                releaseRecognizer();
                return;
            }
            updateBubbleState();
            if (engine.isSpeaking()) {
                startSentinelLoop(450);
                return;
            }
            releaseRecognizer();
            resetMetrics();
            if (!SpeechRecognizer.isRecognitionAvailable(this)) return;

            sentinelRecognizer = SpeechRecognizer.createSpeechRecognizer(this);
            sentinelRecognizer.setRecognitionListener(new RecognitionListener() {
                private boolean triggeredPartial = false;

                @Override public void onReadyForSpeech(Bundle params) { scheduleHeartbeat(); }
                @Override public void onBeginningOfSpeech() {
                    resetMetrics();
                    scheduleHeartbeat();
                }
                @Override public void onRmsChanged(float rmsdB) { recordSample(rmsdB); }
                @Override public void onBufferReceived(byte[] buffer) {}
                @Override public void onEndOfSpeech() {}
                @Override public void onEvent(int eventType, Bundle params) {}

                @Override
                public void onPartialResults(Bundle partialResults) {
                    if (triggeredPartial) return;
                    ArrayList<String> matches = partialResults.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                    if (matches != null && !matches.isEmpty()) {
                        String p = matches.get(0).toLowerCase(Locale.ROOT);
                        if (p.contains("jarvis") && isAuthorizedSpeaker()) {
                            triggeredPartial = true;
                            openActiveWindow();
                            releaseRecognizer();
                            startSentinelLoop(100);
                        }
                    }
                }

                @Override
                public void onError(int error) {
                    updateBubbleState();
                    if (!MainActivity.isForeground) {
                        startSentinelLoop(220);
                    }
                }

                @Override
                public void onResults(Bundle results) {
                    if (triggeredPartial) {
                        startSentinelLoop(120);
                        return;
                    }
                    ArrayList<String> matches = results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                    if (matches != null && !matches.isEmpty()) {
                        handleUtterance(matches.get(0));
                    }
                    updateBubbleState();
                    if (!MainActivity.isForeground) {
                        startSentinelLoop(180);
                    }
                }
            });

            try {
                Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
                i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
                i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-US");
                i.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
                i.putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true);
                sentinelRecognizer.startListening(i);
                scheduleHeartbeat();
            } catch (Exception e) {
                startSentinelLoop(650);
            }
        }, delayMs);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        isDestroyed = true;
        isRunning = false;
        instance = null;
        handler.removeCallbacksAndMessages(null);
        releaseRecognizer();
        if (windowManager != null && bubbleView != null) {
            windowManager.removeView(bubbleView);
        }
        Toast.makeText(this, "J.A.R.V.I.S. Sentinel Stopped", Toast.LENGTH_SHORT).show();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
