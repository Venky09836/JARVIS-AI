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

public class MainActivity extends Activity implements OfflineSpeechEngine.EngineListener, VoskOfflineService.UiStateListener {

    public static boolean isForeground = false;
    private OfflineSpeechEngine engine;
    private ArcReactorView reactorView;
    private JarvisHudDashboard hudDashboard;
    private TextView statusText;
    private TextView logText;
    private ScrollView logScroll;
    private SharedPreferences prefs;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences("jarvis_prefs", MODE_PRIVATE);
        getWindow().setStatusBarColor(Color.parseColor("#020408"));
        getWindow().setNavigationBarColor(Color.parseColor("#020408"));

        buildCyberHudUi();
        engine = OfflineSpeechEngine.getInstance(this);
        engine.setListener(this);
        requestNeededPermissions();
    }

    @Override
    protected void onResume() {
        super.onResume();
        isForeground = true;
        ContinuousAudioSentinel.pauseSentinel();
        WakeWordSentinelService.pauseSentinel();
        JarvisBackgroundService.pauseListening();
        VoskOfflineService.setUiListener(this);
        if (reactorView != null) reactorView.resumeAnim();
        if (hudDashboard != null) hudDashboard.startUpdates();
        if (engine != null) engine.setListener(this);
    }

    @Override
    protected void onPause() {
        super.onPause();
        isForeground = false;
        VoskOfflineService.setUiListener(null);
        if (reactorView != null) reactorView.pauseAnim();
        if (hudDashboard != null) hudDashboard.stopUpdates();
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

    @Override
    public void onVoskActiveChanged(boolean active) {
        reactorView.setActive(active);
        if (hudDashboard != null) hudDashboard.setLive(active);
        statusText.setText(active ? "LIVE • SPEAK COMMAND NOW, SIR" : "OFFLINE NEURAL CORE READY • SAY 'JARVIS'");
    }

    @Override
    public void onVoskPartial(String text) {
        statusText.setText("HEARING: " + text.toUpperCase());
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private void buildCyberHudUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundResource(R.drawable.jarvis_hud_bg);
        root.setPadding(dp(20), dp(30), dp(20), dp(20));
        root.setGravity(Gravity.CENTER_HORIZONTAL);

        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);

        TextView title = new TextView(this);
        title.setText("J.A.R.V.I.S. // 2.0");
        title.setTextColor(Color.parseColor("#00E5FF"));
        title.setTextSize(19);
        title.setLetterSpacing(0.20f);
        title.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        topBar.addView(title, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView settingsBtn = new TextView(this);
        settingsBtn.setText("⚙ SETUP");
        settingsBtn.setTextColor(Color.parseColor("#00E5FF"));
        settingsBtn.setTextSize(13);
        settingsBtn.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        settingsBtn.setPadding(dp(14), dp(8), dp(14), dp(8));
        settingsBtn.setBackground(hudBox("#1800E5FF", "#8800E5FF", dp(16)));
        settingsBtn.setOnClickListener(v -> showSetupDialog());
        topBar.addView(settingsBtn);

        root.addView(topBar, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        hudDashboard = new JarvisHudDashboard(this);
        LinearLayout.LayoutParams hLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        hLp.setMargins(0, dp(12), 0, dp(4));
        root.addView(hudDashboard, hLp);

        reactorView = new ArcReactorView(this);
        reactorView.setOnClickListener(v -> triggerOfflineVoice());
        LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(dp(200), dp(200));
        rLp.setMargins(0, dp(10), 0, dp(8));
        root.addView(reactorView, rLp);

        statusText = new TextView(this);
        statusText.setText("OFFLINE NEURAL CORE READY • TAP TO SPEAK");
        statusText.setTextColor(Color.parseColor("#80DEEA"));
        statusText.setTextSize(11);
        statusText.setLetterSpacing(0.12f);
        statusText.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        statusText.setGravity(Gravity.CENTER);
        root.addView(statusText);

        logScroll = new ScrollView(this);
        logScroll.setBackgroundResource(R.drawable.hud_panel_frame);
        logScroll.setPadding(dp(16), dp(12), dp(16), dp(12));

        logText = new TextView(this);
        logText.setText("J.A.R.V.I.S.: 2.0 Kotlin Neural Core & Offline Engine online, Sir.\n");
        logText.setTextColor(Color.parseColor("#E0F7FA"));
        logText.setTextSize(14);
        logText.setTypeface(Typeface.SANS_SERIF);
        logText.setLineSpacing(dp(4), 1f);
        logScroll.addView(logText);

        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f);
        sLp.setMargins(0, dp(14), 0, dp(14));
        root.addView(logScroll, sLp);

        TextView micBtn = new TextView(this);
        micBtn.setText("ACTIVATE VOICE COMMAND");
        micBtn.setTextColor(Color.parseColor("#020408"));
        micBtn.setTextSize(15);
        micBtn.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        micBtn.setGravity(Gravity.CENTER);
        micBtn.setPadding(dp(20), dp(16), dp(20), dp(16));
        micBtn.setBackgroundResource(R.drawable.jarvis_btn_cyber);
        micBtn.setOnClickListener(v -> triggerOfflineVoice());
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

    private void triggerOfflineVoice() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestNeededPermissions();
            return;
        }
        if (!VoskOfflineService.isRunning) {
            if (!Settings.canDrawOverlays(this)) {
                Toast.makeText(this, "Allow 'Display over other apps' first", Toast.LENGTH_LONG).show();
                startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName())));
                return;
            }
            stopService(new Intent(this, ContinuousAudioSentinel.class));
            stopService(new Intent(this, WakeWordSentinelService.class));
            startForegroundService(new Intent(this, VoskOfflineService.class));
            statusText.setText("STARTING OFFLINE ENGINE... WAIT 2 SEC");
        } else {
            VoskOfflineService.activateFromUi();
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
        enrollBtn.setText("🎙️ ENROLL MY VOICE (VOICE LOCK ON)");
        enrollBtn.setTextColor(Color.parseColor("#00E676"));
        enrollBtn.setTextSize(13);
        enrollBtn.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        enrollBtn.setPadding(dp(12), dp(14), dp(12), dp(14));
        enrollBtn.setOnClickListener(v -> {
            if (VoskOfflineService.isRunning) {
                stopService(new Intent(this, VoskOfflineService.class));
            }
            Toast.makeText(this, "Recording 3 sec... Say 'Hey Jarvis' now!", Toast.LENGTH_SHORT).show();
            JarvisVoiceEnroller.INSTANCE.enrollOwnerVoice(this, (ok, msg) -> {
                Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
                return kotlin.Unit.INSTANCE;
            });
        });
        layout.addView(enrollBtn);

        TextView clearLockBtn = new TextView(this);
        clearLockBtn.setText("🔓 REMOVE VOICE LOCK");
        clearLockBtn.setTextColor(Color.parseColor("#FF5252"));
        clearLockBtn.setTextSize(12);
        clearLockBtn.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        clearLockBtn.setPadding(dp(12), dp(8), dp(12), dp(8));
        clearLockBtn.setOnClickListener(v -> {
            JarvisVoicePrint.INSTANCE.clearVoiceLock(this);
            Toast.makeText(this, "Voice Lock Removed (Open Mode)", Toast.LENGTH_SHORT).show();
        });
        layout.addView(clearLockBtn);

        boolean voskActive = VoskOfflineService.isRunning;

        new AlertDialog.Builder(this)
                .setTitle("J.A.R.V.I.S. 2.0 Setup")
                .setView(layout)
                .setPositiveButton("Save Key", (d, w) -> {
                    prefs.edit().putString("gemini_api_key", keyInput.getText().toString().trim()).apply();
                    Toast.makeText(this, "API Key Saved", Toast.LENGTH_SHORT).show();
                })
                .setNeutralButton("Enable Accessibility", (d, w) -> {
                    startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
                })
                .setNegativeButton(voskActive ? "Stop Offline AI" : "Start Offline AI", (d, w) -> {
                    if (voskActive) {
                        stopService(new Intent(this, VoskOfflineService.class));
                    } else {
                        triggerOfflineVoice();
                    }
                })
                .show();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        isForeground = false;
        VoskOfflineService.setUiListener(null);
        if (engine != null) engine.setListener(null);
    }

    private class ArcReactorView extends View {
        private final Paint ringPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint dashPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint corePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final ValueAnimator anim;
        private float angle = 0f;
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
            anim.setDuration(5000);
            anim.setRepeatCount(ValueAnimator.INFINITE);
            anim.setInterpolator(new LinearInterpolator());
            anim.addUpdateListener(a -> {
                angle = (float) a.getAnimatedValue();
                invalidate();
            });
            anim.start();
        }

        void pauseAnim() { if (anim.isRunning()) anim.pause(); }
        void resumeAnim() { if (anim.isPaused()) anim.resume(); }
        void setActive(boolean isActive) {
            this.active = isActive;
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
            c.rotate(-angle * 1.6f, cx, cy);
            RectF inner = new RectF(cx - r * 0.72f, cy - r * 0.72f, cx + r * 0.72f, cy + r * 0.72f);
            ringPaint.setColor(active ? Color.parseColor("#FF1744") : Color.parseColor("#00E5FF"));
            c.drawArc(inner, 0, 110, false, ringPaint);
            c.drawArc(inner, 140, 110, false, ringPaint);
            c.drawArc(inner, 270, 70, false, ringPaint);
            c.restore();

            float coreR = r * 0.35f;
            corePaint.setColor(active ? Color.parseColor("#55FF1744") : Color.parseColor("#4400E5FF"));
            c.drawCircle(cx, cy, coreR + dp(14), corePaint);

            corePaint.setColor(active ? Color.parseColor("#FF1744") : Color.parseColor("#00E5FF"));
            c.drawCircle(cx, cy, coreR, corePaint);

            corePaint.setColor(Color.WHITE);
            c.drawCircle(cx, cy, coreR * 0.45f, corePaint);
        }
    }
}
