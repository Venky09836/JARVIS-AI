package com.jarvis.ai;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;
import org.vosk.Model;
import org.vosk.Recognizer;
import org.vosk.android.RecognitionListener;
import org.vosk.android.SpeechService;
import org.vosk.android.StorageService;

import java.util.Locale;

public class VoskOfflineService extends Service implements RecognitionListener {

    public interface UiStateListener {
        void onVoskActiveChanged(boolean active);
        void onVoskPartial(String text);
    }

    public static boolean isRunning = false;
    private static VoskOfflineService instance;
    private static UiStateListener uiListener;

    private Model voskModel;
    private SpeechService speechService;
    private OfflineSpeechEngine engine;
    private WindowManager windowManager;
    private TextView hudBubble;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private long activeUntil = 0L;
    private long ignoreUntil = 0L;
    private String lastHandledCmd = "";
    private long lastCmdTime = 0L;

    public static void setUiListener(UiStateListener listener) {
        uiListener = listener;
    }

    public static void activateFromUi() {
        if (instance != null) {
            instance.activateWindow();
        }
    }

    public static void pauseForTts() {
        if (instance != null) {
            instance.ignoreUntil = System.currentTimeMillis() + 30000L;
            if (instance.speechService != null) {
                instance.speechService.setPause(true);
            }
        }
    }

    public static void resumeAfterTts() {
        if (instance != null) {
            instance.mainHandler.postDelayed(() -> {
                if (instance != null && instance.speechService != null) {
                    instance.speechService.reset();
                    instance.ignoreUntil = System.currentTimeMillis() + 500L;
                    instance.speechService.setPause(false);
                }
            }, 700);
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
        isRunning = true;
        engine = OfflineSpeechEngine.getInstance(this);
        startForegroundNotif("Loading Offline AI Model...");
        createCyberBubble();
        initVoskOfflineModel();
    }

    private void startForegroundNotif(String status) {
        String chId = "jarvis_vosk_offline";
        NotificationChannel ch = new NotificationChannel(
                chId, "J.A.R.V.I.S. Offline Neural Engine", NotificationManager.IMPORTANCE_LOW);
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (nm != null) nm.createNotificationChannel(ch);

        Notification notif = new Notification.Builder(this, chId)
                .setContentTitle("J.A.R.V.I.S. 2.0 Offline AI")
                .setContentText(status)
                .setSmallIcon(R.drawable.ic_jarvis_icon)
                .setOngoing(true)
                .build();

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            startForeground(3001, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE);
        } else {
            startForeground(3001, notif);
        }
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private void setBubbleActive(boolean active) {
        mainHandler.post(() -> {
            if (hudBubble != null) {
                hudBubble.setText(active ? "LIVE" : "J.A.");
                hudBubble.setTextColor(Color.parseColor(active ? "#FFFFFF" : "#00E5FF"));
                hudBubble.setBackgroundResource(active ? R.drawable.jarvis_bubble_active : R.drawable.jarvis_bubble_bg);
            }
            if (uiListener != null) {
                uiListener.onVoskActiveChanged(active);
            }
        });
    }

    private void activateWindow() {
        activeUntil = System.currentTimeMillis() + 15000L;
        setBubbleActive(true);
        mainHandler.removeCallbacks(deactivateRunnable);
        mainHandler.postDelayed(deactivateRunnable, 15000L);
    }

    private final Runnable deactivateRunnable = () -> {
        if (System.currentTimeMillis() >= activeUntil) {
            setBubbleActive(false);
        }
    };

    private void createCyberBubble() {
        windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
        TextView tv = new TextView(this);
        tv.setText("J.A.");
        tv.setTextColor(Color.parseColor("#00E5FF"));
        tv.setTextSize(13);
        tv.setGravity(Gravity.CENTER);
        tv.setBackgroundResource(R.drawable.jarvis_bubble_bg);

        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                dp(60), dp(60),
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        lp.x = dp(16);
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
                                Intent i = new Intent(VoskOfflineService.this, MainActivity.class);
                                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                                startActivity(i);
                            } else {
                                activateWindow();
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

    private void initVoskOfflineModel() {
        StorageService.unpack(this, "model-en-us", "vosk-model",
                model -> {
                    voskModel = model;
                    startVoskListening();
                    startForegroundNotif("100% Offline • Say 'Jarvis' anywhere");
                    mainHandler.post(() -> Toast.makeText(this, "J.A.R.V.I.S. 2.0 Ready!", Toast.LENGTH_SHORT).show());
                },
                exception -> {
                    startForegroundNotif("Offline Model Missing");
                    mainHandler.post(() -> Toast.makeText(this, "Model error: " + exception.getMessage(), Toast.LENGTH_LONG).show());
                });
    }

    private void startVoskListening() {
        try {
            if (speechService != null) {
                speechService.stop();
                speechService.shutdown();
            }
            Recognizer rec = new Recognizer(voskModel, 16000.0f);
            speechService = new SpeechService(rec, 16000.0f);
            speechService.startListening(this);
        } catch (Exception e) {
            mainHandler.post(() -> Toast.makeText(this, "Mic start error: " + e.getMessage(), Toast.LENGTH_SHORT).show());
        }
    }

    private boolean isWakeWord(String s) {
        return s.contains("jarvis") || s.contains("jervis") || s.contains("jarvish") || s.contains("travis");
    }

    private String stripWakeWord(String text) {
        String lower = text.toLowerCase(Locale.ROOT);
        String[] wakes = {"jarvish", "jarvis", "jervis", "travis"};
        for (String w : wakes) {
            int idx = lower.indexOf(w);
            if (idx >= 0) {
                return text.substring(idx + w.length()).trim();
            }
        }
        return text.trim();
    }

    @Override
    public void onPartialResult(String hypothesis) {
        if (engine.isSpeaking() || System.currentTimeMillis() < ignoreUntil) return;
        try {
            String partial = new JSONObject(hypothesis).optString("partial", "").toLowerCase(Locale.ROOT).trim();
            if (!partial.isEmpty()) {
                if (uiListener != null) {
                    mainHandler.post(() -> {
                        if (uiListener != null) uiListener.onVoskPartial(partial);
                    });
                }
                if (isWakeWord(partial)) {
                    activateWindow();
                }
            }
        } catch (Exception ignored) {}
    }

    @Override
    public void onResult(String hypothesis) {
        if (engine.isSpeaking() || System.currentTimeMillis() < ignoreUntil) return;
        try {
            String text = new JSONObject(hypothesis).optString("text", "").trim();
            if (text.isEmpty()) return;

            String lower = text.toLowerCase(Locale.ROOT);
            boolean hasWake = isWakeWord(lower);
            boolean active = System.currentTimeMillis() < activeUntil;

            if (hasWake) {
                activateWindow();
                String cmd = stripWakeWord(text);
                if (!cmd.isEmpty()) {
                    dispatchCommand(cmd);
                }
            } else if (active) {
                activateWindow();
                dispatchCommand(text);
            }
        } catch (Exception ignored) {}
    }

    private void dispatchCommand(String cmd) {
        long now = System.currentTimeMillis();
        if (cmd.equalsIgnoreCase(lastHandledCmd) && (now - lastCmdTime) < 1500) return;
        lastHandledCmd = cmd;
        lastCmdTime = now;

        // Instant Kotlin FastBrain + HandsFree + Macros (<10ms)
        String fastReply = JarvisCommandRouter.INSTANCE.handleFastCommand(this, cmd);
        if (fastReply != null) {
            engine.speak(fastReply);
            return;
        }

        // Fallback to full engine (Apps, Calls, Torch, Gemini AI)
        engine.processCommand(cmd);
    }

    @Override public void onFinalResult(String hypothesis) {}
    @Override public void onError(Exception e) {}
    @Override public void onTimeout() {}

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        isRunning = false;
        instance = null;
        mainHandler.removeCallbacksAndMessages(null);
        if (speechService != null) {
            speechService.stop();
            speechService.shutdown();
            speechService = null;
        }
        if (voskModel != null) {
            voskModel.close();
            voskModel = null;
        }
        if (windowManager != null && hudBubble != null) {
            windowManager.removeView(hudBubble);
        }
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
