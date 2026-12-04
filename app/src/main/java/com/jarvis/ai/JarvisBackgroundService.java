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
    private SpeechRecognizer wakeRecognizer;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean isDestroyed = false;
    private boolean triggered = false;

    private final Runnable watchdogRunnable = () -> {
        if (!isDestroyed && !MainActivity.isMainListening) {
            recreateAndListen(300);
        } else {
            scheduleWatchdog();
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        isRunning = true;
        startForegroundNotif();
        showFloatingBubble();
        recreateAndListen(500);
    }

    private void startForegroundNotif() {
        String channelId = "jarvis_bg_channel";
        NotificationChannel channel = new NotificationChannel(
                channelId, "J.A.R.V.I.S. Background", NotificationManager.IMPORTANCE_LOW);
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (nm != null) nm.createNotificationChannel(channel);

        Notification notif = new Notification.Builder(this, channelId)
                .setContentTitle("J.A.R.V.I.S. Active")
                .setContentText("Say 'Hello Jarvis' or tap the Arc Reactor")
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

    private void showFloatingBubble() {
        windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);

        TextView bubble = new TextView(this);
        bubble.setText("J");
        bubble.setTextColor(Color.WHITE);
        bubble.setTextSize(18);
        bubble.setGravity(Gravity.CENTER);

        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.OVAL);
        bg.setColor(Color.parseColor("#CC040810"));
        bg.setStroke(dp(3), Color.parseColor("#00E5FF"));
        bubble.setBackground(bg);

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
                        if (dx < dp(10) && dy < dp(10) && (System.currentTimeMillis() - touchStartTime) < 400) {
                            destroyRecognizer();
                            launchJarvis(null);
                            recreateAndListen(4500);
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
            handler.postDelayed(watchdogRunnable, 12000);
        }
    }

    private void recreateAndListen(long delayMs) {
        if (isDestroyed) return;
        handler.removeCallbacksAndMessages(null);
        handler.postDelayed(() -> {
            if (isDestroyed) return;
            if (MainActivity.isMainListening) {
                recreateAndListen(2000);
                return;
            }
            destroyRecognizer();
            if (!SpeechRecognizer.isRecognitionAvailable(this)) return;

            triggered = false;
            wakeRecognizer = SpeechRecognizer.createSpeechRecognizer(this);
            wakeRecognizer.setRecognitionListener(new RecognitionListener() {
                @Override public void onReadyForSpeech(Bundle params) { scheduleWatchdog(); }
                @Override public void onBeginningOfSpeech() { scheduleWatchdog(); }
                @Override public void onRmsChanged(float rmsdB) {}
                @Override public void onBufferReceived(byte[] buffer) {}
                @Override public void onEndOfSpeech() {}
                @Override public void onEvent(int eventType, Bundle params) {}

                @Override
                public void onError(int error) {
                    if (!triggered) {
                        recreateAndListen(1000);
                    }
                }

                @Override
                public void onPartialResults(Bundle partialResults) {
                    if (triggered) return;
                    ArrayList<String> matches = partialResults.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                    if (matches != null && !matches.isEmpty()) {
                        String heard = matches.get(0).toLowerCase(Locale.ROOT);
                        if (heard.contains("jarvis")) {
                            triggered = true;
                            destroyRecognizer();
                            launchJarvis(null);
                            recreateAndListen(4500);
                        }
                    }
                }

                @Override
                public void onResults(Bundle results) {
                    if (triggered) return;
                    ArrayList<String> matches = results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                    if (matches != null && !matches.isEmpty()) {
                        String heard = matches.get(0).toLowerCase(Locale.ROOT);
                        if (heard.contains("jarvis")) {
                            triggered = true;
                            String afterJarvis = heard.substring(heard.indexOf("jarvis") + 6).trim();
                            destroyRecognizer();
                            launchJarvis(afterJarvis.isEmpty() ? null : afterJarvis);
                            recreateAndListen(4500);
                            return;
                        }
                    }
                    recreateAndListen(500);
                }
            });

            try {
                Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
                i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
                i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault());
                i.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
                wakeRecognizer.startListening(i);
                scheduleWatchdog();
            } catch (Exception e) {
                recreateAndListen(2000);
            }
        }, delayMs);
    }

    private void launchJarvis(String directCommand) {
        Intent i = new Intent(this, MainActivity.class);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        if (directCommand != null && !directCommand.isEmpty()) {
            i.putExtra("direct_command", directCommand);
        } else {
            i.putExtra("auto_listen", true);
        }
        startActivity(i);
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
