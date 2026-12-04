package com.jarvis.ai;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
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

public class JarvisBackgroundService extends Service {

    public static boolean isRunning = false;
    private WindowManager windowManager;
    private View bubbleView;
    private GradientDrawable bubbleBg;
    private SpeechRecognizer wakeRecognizer;
    private JarvisEngine engine;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean isDestroyed = false;
    private boolean awaitingCommand = false;

    private final Runnable watchdogRunnable = () -> {
        if (!isDestroyed && !MainActivity.isMainListening) {
            awaitingCommand = false;
            setBubbleActive(false);
            recreateAndListen(250);
        } else {
            scheduleWatchdog();
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        isRunning = true;
        engine = JarvisEngine.getInstance(this);
        startForegroundNotif();
        showFloatingBubble();
        recreateAndListen(400);
    }

    private void startForegroundNotif() {
        String channelId = "jarvis_bg_channel";
        NotificationChannel channel = new NotificationChannel(
                channelId, "J.A.R.V.I.S. Background", NotificationManager.IMPORTANCE_LOW);
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (nm != null) nm.createNotificationChannel(channel);

        Notification notif = new Notification.Builder(this, channelId)
                .setContentTitle("J.A.R.V.I.S. Active")
                .setContentText("Say 'Jarvis [command]' or tap bubble")
                .setSmallIcon(R.drawable.ic_jarvis_icon)
                .setOngoing(true)
                .build();

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            startForeground(1001, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE);
        } else {
            startForeground(1001, notif);
        }
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private void setBubbleActive(boolean active) {
        handler.post(() -> {
            if (bubbleBg != null) {
                bubbleBg.setStroke(dp(3), Color.parseColor(active ? "#FF4081" : "#00E5FF"));
                bubbleBg.setColor(Color.parseColor(active ? "#DD2A0818" : "#CC040810"));
            }
        });
    }

    private void showFloatingBubble() {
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
                                // Long-press opens main HUD
                                Intent i = new Intent(JarvisBackgroundService.this, MainActivity.class);
                                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                                startActivity(i);
                            } else {
                                // Quick tap listens directly in background!
                                awaitingCommand = true;
                                setBubbleActive(true);
                                recreateAndListen(100);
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

    private void destroyRecognizer() {
        if (wakeRecognizer != null) {
            try {
                wakeRecognizer.cancel();
                wakeRecognizer.destroy();
            } catch (Exception ignored) {}
            wakeRecognizer = null;
        }
    }

    private void scheduleWatchdog() {
        handler.removeCallbacks(watchdogRunnable);
        if (!isDestroyed) {
            handler.postDelayed(watchdogRunnable, 10000);
        }
    }

    private void recreateAndListen(long delayMs) {
        if (isDestroyed) return;
        handler.removeCallbacksAndMessages(null);
        handler.postDelayed(() -> {
            if (isDestroyed) return;
            if (MainActivity.isMainListening || engine.isSpeaking()) {
                recreateAndListen(700);
                return;
            }
            destroyRecognizer();
            if (!SpeechRecognizer.isRecognitionAvailable(this)) return;

            wakeRecognizer = SpeechRecognizer.createSpeechRecognizer(this);
            wakeRecognizer.setRecognitionListener(new RecognitionListener() {
                @Override public void onReadyForSpeech(Bundle params) { scheduleWatchdog(); }
                @Override public void onBeginningOfSpeech() { scheduleWatchdog(); }
                @Override public void onRmsChanged(float rmsdB) {}
                @Override public void onBufferReceived(byte[] buffer) {}
                @Override public void onEndOfSpeech() {}
                @Override public void onPartialResults(Bundle partialResults) {}
                @Override public void onEvent(int eventType, Bundle params) {}

                @Override
                public void onError(int error) {
                    if (awaitingCommand) {
                        awaitingCommand = false;
                        setBubbleActive(false);
                    }
                    recreateAndListen(600);
                }

                @Override
                public void onResults(Bundle results) {
                    ArrayList<String> matches = results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                    if (matches != null && !matches.isEmpty()) {
                        String raw = matches.get(0).trim();
                        String lower = raw.toLowerCase(Locale.ROOT);

                        if (awaitingCommand) {
                            awaitingCommand = false;
                            setBubbleActive(false);
                            engine.processCommand(raw);
                            recreateAndListen(1200);
                            return;
                        }

                        if (lower.contains("jarvis")) {
                            int idx = lower.indexOf("jarvis") + 6;
                            String after = raw.length() > idx ? raw.substring(idx).trim() : "";
                            if (!after.isEmpty()) {
                                // Direct execution without opening app!
                                setBubbleActive(true);
                                engine.processCommand(after);
                                handler.postDelayed(() -> setBubbleActive(false), 600);
                                recreateAndListen(1200);
                            } else {
                                // Just said "Hello Jarvis" -> listen for command directly
                                awaitingCommand = true;
                                setBubbleActive(true);
                                recreateAndListen(150);
                            }
                            return;
                        }
                    }
                    if (awaitingCommand) {
                        awaitingCommand = false;
                        setBubbleActive(false);
                    }
                    recreateAndListen(350);
                }
            });

            try {
                Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
                i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
                i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-IN");
                i.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 700L);
                i.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 700L);
                wakeRecognizer.startListening(i);
                scheduleWatchdog();
            } catch (Exception e) {
                recreateAndListen(1500);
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
        handler.removeCallbacksAndMessages(null);
        destroyRecognizer();
        if (windowManager != null && bubbleView != null) {
            windowManager.removeView(bubbleView);
        }
        Toast.makeText(this, "J.A.R.V.I.S. Background Stopped", Toast.LENGTH_SHORT).show();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
