package com.jarvis.ai;

import android.Manifest;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.view.Gravity;
import android.view.View;
import android.view.animation.LinearInterpolator;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

public class MainActivity extends Activity implements OfflineSpeechEngine.EngineListener {

    public static boolean isForeground = false;
    private SpeechRecognizer speechRecognizer;
    private OfflineSpeechEngine engine;
    private ArcReactorView reactorView;
    private TextView statusText;
    private TextView logText;
    private ScrollView logScroll;
    private boolean isListening = false;
    private SharedPreferences prefs;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences("jarvis_prefs", MODE_PRIVATE);
        getWindow().setStatusBarColor(Color.parseColor("#040810"));
        getWindow().setNavigationBarColor(Color.parseColor("#040810"));

        buildHudUi();
        engine = OfflineSpeechEngine.getInstance(this);
        engine.setListener(this);
        initSpeechRecognizer();
        requestNeededPermissions();
    }

    @Override
    protected void onResume() {
        super.onResume();
        isForeground = true;
        ContinuousAudioSentinel.pauseSentinel();
        WakeWordSentinelService.pauseSentinel();
        JarvisBackgroundService.pauseListening();
        if (reactorView != null) reactorView.resumeAnim();
        if (engine != null) engine.setListener(this);
    }

    @Override
    protected void onPause() {
        super.onPause();
        isForeground = false;
        if (isListening && speechRecognizer != null) {
            speechRecognizer.cancel();
            isListening = false;
            reactorView.setActive(false);
        }
        if (reactorView != null) reactorView.pauseAnim();
        ContinuousAudioSentinel.resumeSentinel();
        WakeWordSentinelService.resumeSentinel();
        JarvisBackgroundService.resumeListening();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (engine != null) engine.refreshCaches();
    }

    @Override
    public void onLog(String sender, String message) {
        logText.append("\n" + sender + ": " + message + "\n");
        logScroll.post(() -> logScroll.fullScroll(View.FOCUS_DOWN));
    }

    @Override
    public void onStatus(String status) {
        statusText.setText(status);
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private void buildHudUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.parseColor("#040810"));
        root.setPadding(dp(20), dp(36), dp(20), dp(24));
        root.setGravity(Gravity.CENTER_HORIZONTAL);

        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);

        TextView title = new TextView(this);
        title.setText("J.A.R.V.I.S.");
        title.setTextColor(Color.parseColor("#00E5FF"));
        title.setTextSize(22);
        title.setLetterSpacing(0.25f);
        title.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        topBar.addView(title, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView settingsBtn = new TextView(this);
        settingsBtn.setText("⚙ SETUP");
        settingsBtn.setTextColor(Color.parseColor("#00E5FF"));
        settingsBtn.setTextSize(13);
        settingsBtn.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        settingsBtn.setPadding(dp(14), dp(8), dp(14), dp(8));
        settingsBtn.setBackground(hudBox("#1500E5FF", "#6600E5FF", dp(16)));
        settingsBtn.setOnClickListener(v -> showSetupDialog());
        topBar.addView(settingsBtn);

        root.addView(topBar, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        reactorView = new ArcReactorView(this);
        reactorView.setOnClickListener(v -> toggleListening());
        LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(dp(230), dp(230));
        rLp.setMargins(0, dp(24), 0, dp(16));
        root.addView(reactorView, rLp);

        statusText = new TextView(this);
        statusText.setText("SYSTEM ONLINE • TAP CORE TO SPEAK");
        statusText.setTextColor(Color.parseColor("#80DEEA"));
        statusText.setTextSize(12);
        statusText.setLetterSpacing(0.12f);
        statusText.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        statusText.setGravity(Gravity.CENTER);
        root.addView(statusText);

        logScroll = new ScrollView(this);
        logScroll.setBackgroundResource(R.drawable.hud_panel_frame);
        logScroll.setPadding(dp(16), dp(14), dp(16), dp(14));

        logText = new TextView(this);
        logText.setText("J.A.R.V.I.S.: Raw Audio Sentinel & Voice Lock ready, Sir.\n");
        logText.setTextColor(Color.parseColor("#E0F7FA"));
        logText.setTextSize(14);
        logText.setTypeface(Typeface.SANS_SERIF);
        logText.setLineSpacing(dp(4), 1f);
        logScroll.addView(logText);

        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f);
        sLp.setMargins(0, dp(20), 0, dp(18));
        root.addView(logScroll, sLp);

        TextView micBtn = new TextView(this);
        micBtn.setText("ACTIVATE VOICE COMMAND");
        micBtn.setTextColor(Color.parseColor("#040810"));
        micBtn.setTextSize(15);
        micBtn.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        micBtn.setGravity(Gravity.CENTER);
        micBtn.setPadding(dp(20), dp(16), dp(20), dp(16));
        micBtn.setBackground(hudBox("#00E5FF", "#80FFFFFF", dp(26)));
        micBtn.setOnClickListener(v -> toggleListening());
        root.addView(micBtn, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        setContentView(root);
    }

    private GradientDrawable hudBox(String fillHex, String strokeHex, int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(Color.parseColor(fillHex));
        d.setStroke(dp(1), Color.parseColor(strokeHex));
        d.setCornerRadius(radius);
        return d;
    }

    private void requestNeededPermissions() {
        List<String> needed = new ArrayList<>();
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            needed.add(Manifest.permission.RECORD_AUDIO);
        }
        if (checkSelfPermission(Manifest.permission.CALL_PHONE) != PackageManager.PERMISSION_GRANTED) {
            needed.add(Manifest.permission.CALL_PHONE);
        }
        if (checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            needed.add(Manifest.permission.READ_CONTACTS);
        }
        if (!needed.isEmpty()) {
            requestPermissions(needed.toArray(new String[0]), 101);
        }
    }

    private void startVoiceCaptureEnrollment() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestNeededPermissions();
            return;
        }
        ContinuousAudioSentinel.pauseSentinel();
        statusText.setText("SPEAK 'JARVIS' FOR 2.5s TO SAVE VOICE...");
        Toast.makeText(this, "Say 'Jarvis' clearly now...", Toast.LENGTH_SHORT).show();

        VoiceEnrollmentStore.captureAndSaveVoice(this, (success, avgRms, msg) -> runOnUiThread(() -> {
            if (success) {
                statusText.setText("VOICE LOCK ACTIVE • SYSTEM ONLINE");
                engine.speak("Voice signature saved, Sir.");
            } else {
                statusText.setText("VOICE ENROLL FAILED • TRY AGAIN");
                Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
            }
        }));
    }

    private void initSpeechRecognizer() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) return;
        speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this);
        speechRecognizer.setRecognitionListener(new RecognitionListener() {
            @Override public void onReadyForSpeech(Bundle params) {
                isListening = true;
                reactorView.setActive(true);
                statusText.setText("LISTENING, SIR...");
            }
            @Override public void onBeginningOfSpeech() {}
            @Override public void onRmsChanged(float rmsdB) {
                reactorView.setPulse(Math.max(0f, rmsdB / 10f));
            }
            @Override public void onBufferReceived(byte[] buffer) {}
            @Override public void onEndOfSpeech() {
                isListening = false;
                reactorView.setActive(false);
                statusText.setText("PROCESSING...");
            }
            @Override public void onError(int error) {
                isListening = false;
                reactorView.setActive(false);
                statusText.setText("STANDBY (ERR " + error + ") • TAP TO SPEAK");
            }
            @Override public void onResults(Bundle results) {
                isListening = false;
                reactorView.setActive(false);
                ArrayList<String> matches = results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                if (matches != null && !matches.isEmpty()) {
                    engine.processCommand(matches.get(0));
                }
                statusText.setText("SYSTEM ONLINE • TAP CORE TO SPEAK");
            }
            @Override public void onPartialResults(Bundle partialResults) {}
            @Override public void onEvent(int eventType, Bundle params) {}
        });
    }

    private void toggleListening() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestNeededPermissions();
            return;
        }
        ContinuousAudioSentinel.pauseSentinel();
        WakeWordSentinelService.pauseSentinel();
        JarvisBackgroundService.pauseListening();
        if (isListening) {
            speechRecognizer.stopListening();
            isListening = false;
            reactorView.setActive(false);
            statusText.setText("SYSTEM ONLINE • TAP CORE TO SPEAK");
        } else {
            Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-US");
            speechRecognizer.startListening(intent);
        }
    }

    private void showSetupDialog() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(dp(20), dp(16), dp(20), dp(8));

        EditText keyInput = new EditText(this);
        keyInput.setHint("Paste Gemini API Key (optional)");
        keyInput.setText(prefs.getString("gemini_api_key", ""));
        layout.addView(keyInput);

        TextView enrollBtn = new TextView(this);
        boolean locked = prefs.getBoolean("voice_lock_enabled", false);
        enrollBtn.setText(locked ? "Voice Lock: ON (Tap to Re-Save Voice)" : "Save My Voice (Voice Lock)");
        enrollBtn.setTextColor(Color.parseColor("#00838F"));
        enrollBtn.setPadding(0, dp(14), 0, dp(6));
        enrollBtn.setOnClickListener(v -> startVoiceCaptureEnrollment());
        layout.addView(enrollBtn);

        if (locked) {
            TextView clearBtn = new TextView(this);
            clearBtn.setText("Clear Saved Voice Lock");
            clearBtn.setTextColor(Color.parseColor("#C62828"));
            clearBtn.setPadding(0, dp(6), 0, dp(6));
            clearBtn.setOnClickListener(v -> {
                VoiceEnrollmentStore.clearVoiceLock(this);
                Toast.makeText(this, "Voice Lock Cleared", Toast.LENGTH_SHORT).show();
            });
            layout.addView(clearBtn);
        }

        boolean sentinelActive = ContinuousAudioSentinel.isRunning;

        new AlertDialog.Builder(this)
                .setTitle("J.A.R.V.I.S. Setup")
                .setView(layout)
                .setPositiveButton("Save Key", (d, w) -> {
                    prefs.edit().putString("gemini_api_key", keyInput.getText().toString().trim()).apply();
                    Toast.makeText(this, "API Key Saved", Toast.LENGTH_SHORT).show();
                })
                .setNeutralButton("Enable Accessibility", (d, w) -> {
                    startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
                })
                .setNegativeButton(sentinelActive ? "Stop Sentinel" : "Start Sentinel", (d, w) -> {
                    if (sentinelActive) {
                        stopService(new Intent(this, ContinuousAudioSentinel.class));
                    } else if (!Settings.canDrawOverlays(this)) {
                        Toast.makeText(this, "Allow 'Display over other apps' for J.A.R.V.I.S.", Toast.LENGTH_LONG).show();
                        startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName())));
                    } else {
                        startForegroundService(new Intent(this, ContinuousAudioSentinel.class));
                        Toast.makeText(this, "J.A.R.V.I.S. Raw Audio Sentinel Started!", Toast.LENGTH_SHORT).show();
                    }
                })
                .show();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        isForeground = false;
        if (engine != null) engine.setListener(null);
        if (speechRecognizer != null) speechRecognizer.destroy();
    }

    private class ArcReactorView extends View {
        private final Paint ringPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint dashPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint corePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final ValueAnimator anim;
        private float angle = 0f;
        private float pulse = 0f;
        private boolean active = false;

        ArcReactorView(Context ctx) {
            super(ctx);
            ringPaint.setStyle(Paint.Style.STROKE);
            ringPaint.setStrokeWidth(dp(4));
            ringPaint.setColor(Color.parseColor("#00E5FF"));

            dashPaint.setStyle(Paint.Style.STROKE);
            dashPaint.setStrokeWidth(dp(6));
            dashPaint.setColor(Color.parseColor("#8000E5FF"));
            dashPaint.setPathEffect(new DashPathEffect(new float[]{dp(14), dp(10)}, 0));

            corePaint.setStyle(Paint.Style.FILL);
            corePaint.setColor(Color.parseColor("#00E5FF"));

            anim = ValueAnimator.ofFloat(0f, 360f);
            anim.setDuration(6000);
            anim.setRepeatCount(ValueAnimator.INFINITE);
            anim.setInterpolator(new LinearInterpolator());
            anim.addUpdateListener(a -> {
                angle = (float) a.getAnimatedValue();
                invalidate();
            });
            anim.start();
        }

        void pauseAnim() {
            if (anim.isRunning()) anim.pause();
        }

        void resumeAnim() {
            if (anim.isPaused()) anim.resume();
        }

        void setActive(boolean isActive) {
            this.active = isActive;
            if (!isActive) this.pulse = 0f;
            invalidate();
        }

        void setPulse(float p) {
            this.pulse = Math.min(1.5f, p);
            invalidate();
        }

        @Override
        protected void onDraw(Canvas c) {
            float cx = getWidth() / 2f, cy = getHeight() / 2f;
            float r = Math.min(cx, cy) - dp(12);

            c.save();
            c.rotate(angle, cx, cy);
            c.drawCircle(cx, cy, r, dashPaint);
            c.restore();

            c.save();
            c.rotate(-angle * 1.5f, cx, cy);
            RectF inner = new RectF(cx - r * 0.72f, cy - r * 0.72f, cx + r * 0.72f, cy + r * 0.72f);
            ringPaint.setColor(active ? Color.parseColor("#FF4081") : Color.parseColor("#00E5FF"));
            c.drawArc(inner, 0, 110, false, ringPaint);
            c.drawArc(inner, 140, 110, false, ringPaint);
            c.drawArc(inner, 270, 70, false, ringPaint);
            c.restore();

            float coreR = r * 0.35f + (active ? dp(6) * pulse : 0);
            corePaint.setColor(active ? Color.parseColor("#55FF4081") : Color.parseColor("#4400E5FF"));
            c.drawCircle(cx, cy, coreR + dp(12), corePaint);

            corePaint.setColor(active ? Color.parseColor("#FF4081") : Color.parseColor("#00E5FF"));
            c.drawCircle(cx, cy, coreR, corePaint);

            corePaint.setColor(Color.WHITE);
            c.drawCircle(cx, cy, coreR * 0.45f, corePaint);
        }
    }
}
