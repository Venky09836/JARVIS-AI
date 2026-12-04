package com.jarvis.ai;

import android.Manifest;
import android.accessibilityservice.AccessibilityService;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.hardware.camera2.CameraManager;
import android.media.AudioManager;
import android.net.Uri;
import android.os.BatteryManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.ContactsContract;
import android.provider.Settings;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.speech.tts.TextToSpeech;
import android.view.Gravity;
import android.view.View;
import android.view.animation.LinearInterpolator;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity implements TextToSpeech.OnInitListener {

    public static boolean isMainListening = false;
    private SpeechRecognizer speechRecognizer;
    private TextToSpeech tts;
    private ArcReactorView reactorView;
    private TextView statusText;
    private TextView logText;
    private ScrollView logScroll;
    private boolean isListening = false;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private SharedPreferences prefs;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences("jarvis_prefs", MODE_PRIVATE);
        getWindow().setStatusBarColor(Color.parseColor("#040810"));
        getWindow().setNavigationBarColor(Color.parseColor("#040810"));

        buildHudUi();
        tts = new TextToSpeech(this, this);
        initSpeechRecognizer();
        requestNeededPermissions();
        handleWakeIntent(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        handleWakeIntent(intent);
    }

    private void handleWakeIntent(Intent intent) {
        if (intent == null) return;
        String directCmd = intent.getStringExtra("direct_command");
        boolean autoListen = intent.getBooleanExtra("auto_listen", false);
        if (directCmd != null && !directCmd.isEmpty()) {
            appendLog("YOU", directCmd);
            processCommand(directCmd);
        } else if (autoListen) {
            mainHandler.postDelayed(() -> {
                if (!isListening) toggleListening();
            }, 350);
        }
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
        logScroll.setBackground(hudBox("#1000E5FF", "#3300E5FF", dp(18)));
        logScroll.setPadding(dp(16), dp(14), dp(16), dp(14));

        logText = new TextView(this);
        logText.setText("J.A.R.V.I.S.: Anni systems ready ga unnai, Sir.\nTry: \"WhatsApp Ravi hello ra\", \"Call Ravi\", \"Torch on\", \"Battery\"\n");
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

    private void initSpeechRecognizer() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            appendLog("SYSTEM", "Speech recognition not available on this device.");
            return;
        }
        speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this);
        speechRecognizer.setRecognitionListener(new RecognitionListener() {
            @Override public void onReadyForSpeech(Bundle params) {
                isListening = true;
                isMainListening = true;
                reactorView.setActive(true);
                statusText.setText("VINTUNNA, SIR...");
            }
            @Override public void onBeginningOfSpeech() {}
            @Override public void onRmsChanged(float rmsdB) {
                reactorView.setPulse(Math.max(0f, rmsdB / 10f));
            }
            @Override public void onBufferReceived(byte[] buffer) {}
            @Override public void onEndOfSpeech() {
                isListening = false;
                isMainListening = false;
                reactorView.setActive(false);
                statusText.setText("PROCESSING...");
            }
            @Override public void onError(int error) {
                isListening = false;
                isMainListening = false;
                reactorView.setActive(false);
                statusText.setText("STANDBY • TAP CORE TO SPEAK");
            }
            @Override public void onResults(Bundle results) {
                isListening = false;
                isMainListening = false;
                ArrayList<String> matches = results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                if (matches != null && !matches.isEmpty()) {
                    String cmd = matches.get(0);
                    appendLog("YOU", cmd);
                    processCommand(cmd);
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
        if (isListening) {
            speechRecognizer.stopListening();
            isListening = false;
            isMainListening = false;
            reactorView.setActive(false);
            statusText.setText("SYSTEM ONLINE • TAP CORE TO SPEAK");
        } else {
            isMainListening = true;
            Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-IN");
            speechRecognizer.startListening(intent);
        }
    }

    private void processCommand(String raw) {
        String cmd = raw.toLowerCase(Locale.ROOT).trim();

        // WhatsApp Auto-Send: "whatsapp <name> <message>" or "message <name> <message>"
        if (cmd.startsWith("whatsapp ") || cmd.startsWith("send whatsapp to ") || cmd.startsWith("message ")) {
            String rest = raw.trim();
            if (cmd.startsWith("send whatsapp to ")) rest = rest.substring(17).trim();
            else if (cmd.startsWith("whatsapp ")) rest = rest.substring(9).trim();
            else if (cmd.startsWith("message ")) rest = rest.substring(8).trim();

            String[] parts = rest.split(" ", 2);
            if (parts.length == 2) {
                sendWhatsAppMessage(parts[0].trim(), parts[1].trim());
                return;
            } else if (parts.length == 1 && !parts[0].isEmpty()) {
                sendWhatsAppMessage(parts[0].trim(), "");
                return;
            }
        }

        if (cmd.contains("torch on") || cmd.contains("flashlight on") || cmd.contains("light on")) {
            setTorch(true);
            speak("Flashlight on chesa Sir.");
            return;
        }
        if (cmd.contains("torch off") || cmd.contains("flashlight off") || cmd.contains("light off")) {
            setTorch(false);
            speak("Flashlight off chesa Sir.");
            return;
        }

        if (cmd.contains("battery") || cmd.contains("charge")) {
            BatteryManager bm = (BatteryManager) getSystemService(BATTERY_SERVICE);
            int level = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY);
            speak("Battery ippudu " + level + " percent undi Sir.");
            return;
        }

        if (cmd.contains("time")) {
            String time = new SimpleDateFormat("h:mm a", Locale.getDefault()).format(new Date());
            speak("Ippudu time " + time + " ayyindi Sir.");
            return;
        }

        AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
        if (cmd.contains("volume up") || cmd.contains("increase volume")) {
            am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI);
            speak("Volume pencha Sir.");
            return;
        }
        if (cmd.contains("volume down") || cmd.contains("decrease volume")) {
            am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI);
            speak("Volume thaggincha Sir.");
            return;
        }
        if (cmd.contains("mute") || cmd.contains("silent")) {
            am.setRingerMode(AudioManager.RINGER_MODE_VIBRATE);
            speak("Phone vibrate lo petta Sir.");
            return;
        }

        if (cmd.contains("youtube") && (cmd.contains("play") || cmd.contains("search"))) {
            String query = cmd.replace("on youtube", "").replace("youtube", "")
                    .replace("play", "").replace("search", "").trim();
            Intent i = new Intent(Intent.ACTION_SEARCH);
            i.setPackage("com.google.android.youtube");
            i.putExtra("query", query);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            try {
                startActivity(i);
                speak("YouTube lo " + query + " search chesthunna Sir.");
            } catch (Exception e) {
                startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=" + Uri.encode(query))));
                speak("YouTube open chesthunna Sir.");
            }
            return;
        }

        if (cmd.contains("go home") || cmd.equals("home")) {
            runAccessibility(AccessibilityService.GLOBAL_ACTION_HOME, "Home screen ki velthunna Sir.");
            return;
        }
        if (cmd.contains("go back") || cmd.equals("back")) {
            runAccessibility(AccessibilityService.GLOBAL_ACTION_BACK, "Back velthunna Sir.");
            return;
        }
        if (cmd.contains("recent")) {
            runAccessibility(AccessibilityService.GLOBAL_ACTION_RECENTS, "Recent apps open chesthunna Sir.");
            return;
        }
        if (cmd.contains("notification")) {
            runAccessibility(AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS, "Notifications open chesthunna Sir.");
            return;
        }
        if (cmd.contains("lock screen") || cmd.contains("lock phone")) {
            if (JarvisAccessibilityService.instance != null) {
                JarvisAccessibilityService.instance.lockDevice();
                speak("Phone lock chesthunna Sir.");
            } else {
                speak("Mundhu Setup lo Jarvis Accessibility on cheyandi Sir.");
            }
            return;
        }

        if (cmd.startsWith("call ")) {
            String target = raw.substring(5).trim();
            String digits = target.replaceAll("[^0-9+]", "");
            String numberToCall = digits.length() >= 3 ? digits : getContactNumber(target);
            if (numberToCall != null) {
                Intent callIntent = new Intent(Intent.ACTION_CALL, Uri.parse("tel:" + numberToCall));
                if (checkSelfPermission(Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED) {
                    startActivity(callIntent);
                    speak(target + " ki call chesthunna Sir.");
                } else {
                    startActivity(new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + numberToCall)));
                    speak(target + " dialer open chesa Sir.");
                }
                return;
            } else {
                speak(target + " contact dorakaledhu Sir.");
                return;
            }
        }

        if (cmd.startsWith("open ")) {
            String appName = cmd.replace("open ", "").trim();
            if (launchAppByName(appName)) {
                speak(appName + " open chesthunna Sir.");
                return;
            }
        }

        String apiKey = prefs.getString("gemini_api_key", "").trim();
        if (!apiKey.isEmpty()) {
            askGeminiBrain(raw, apiKey);
        } else {
            speak("Setup lo Gemini API key add cheyandi Sir.");
        }
    }

    private String getContactNumber(String nameQuery) {
        if (checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            requestNeededPermissions();
            return null;
        }
        Cursor cursor = null;
        try {
            cursor = getContentResolver().query(
                    ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                    new String[]{ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER},
                    null, null, null);
            if (cursor != null) {
                String q = nameQuery.toLowerCase(Locale.ROOT);
                while (cursor.moveToNext()) {
                    String name = cursor.getString(0);
                    String num = cursor.getString(1);
                    if (name != null && name.toLowerCase(Locale.ROOT).contains(q)) {
                        return num;
                    }
                }
            }
        } catch (Exception ignored) {
        } finally {
            if (cursor != null) cursor.close();
        }
        return null;
    }

    private void sendWhatsAppMessage(String contactName, String message) {
        String rawNum = getContactNumber(contactName);
        if (rawNum == null) {
            speak(contactName + " contact phone lo dorakaledhu Sir.");
            return;
        }
        String cleanNum = rawNum.replaceAll("[^0-9]", "");
        if (cleanNum.length() == 10) {
            cleanNum = "91" + cleanNum;
        }

        if (!message.isEmpty()) {
            JarvisAccessibilityService.autoSendWhatsApp = true;
            JarvisAccessibilityService.autoSendTriggerTime = System.currentTimeMillis();
        }

        try {
            String url = "https://api.whatsapp.com/send?phone=" + cleanNum + "&text=" + Uri.encode(message);
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            i.setPackage("com.whatsapp");
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
            speak(contactName + " ki WhatsApp message pampisthunna Sir.");
        } catch (Exception e) {
            JarvisAccessibilityService.autoSendWhatsApp = false;
            speak("WhatsApp open avvaledhu Sir.");
        }
    }

    private void runAccessibility(int action, String response) {
        if (JarvisAccessibilityService.instance != null) {
            JarvisAccessibilityService.instance.runAction(action);
            speak(response);
        } else {
            speak("Mundhu Setup lo Jarvis Accessibility on cheyandi Sir.");
        }
    }

    private boolean launchAppByName(String target) {
        PackageManager pm = getPackageManager();
        List<ApplicationInfo> apps = pm.getInstalledApplications(PackageManager.GET_META_DATA);
        for (ApplicationInfo app : apps) {
            String label = pm.getApplicationLabel(app).toString().toLowerCase(Locale.ROOT);
            if (label.contains(target)) {
                Intent launch = pm.getLaunchIntentForPackage(app.packageName);
                if (launch != null) {
                    launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(launch);
                    return true;
                }
            }
        }
        return false;
    }

    private void setTorch(boolean on) {
        try {
            CameraManager cm = (CameraManager) getSystemService(Context.CAMERA_SERVICE);
            cm.setTorchMode(cm.getCameraIdList()[0], on);
        } catch (Exception ignored) {}
    }

    private void askGeminiBrain(String prompt, String apiKey) {
        statusText.setText("CONNECTING TO AI CORE...");
        executor.execute(() -> {
            try {
                URL url = new URL("https://generativelanguage.googleapis.com/v1beta/models/gemini-3.5-flash-lite:generateContent");
                HttpURLConnection conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod("POST");
                conn.setRequestProperty("Content-Type", "application/json");
                conn.setRequestProperty("x-goog-api-key", apiKey);
                conn.setDoOutput(true);

                JSONObject body = new JSONObject();
                JSONArray contents = new JSONArray();
                JSONObject userMsg = new JSONObject();
                JSONArray parts = new JSONArray();
                JSONObject textPart = new JSONObject();
                textPart.put("text", "You are J.A.R.V.I.S., Iron Man's AI assistant. Always reply in natural Tenglish (Telugu language written in English letters, never use Telugu script). Answer concisely in 1 or 2 sentences, addressing the user as Sir. User said: " + prompt);
                parts.put(textPart);
                userMsg.put("parts", parts);
                contents.put(userMsg);
                body.put("contents", contents);

                try (OutputStream os = conn.getOutputStream()) {
                    os.write(body.toString().getBytes("UTF-8"));
                }

                int code = conn.getResponseCode();
                BufferedReader br = new BufferedReader(new InputStreamReader(
                        code >= 200 && code < 300 ? conn.getInputStream() : conn.getErrorStream()));
                StringBuilder sb = new StringBuilder();
                String line;
                while ((line = br.readLine()) != null) sb.append(line);
                br.close();

                if (code < 200 || code >= 300) {
                    String err = "HTTP " + code + ": " + sb.toString();
                    mainHandler.post(() -> {
                        statusText.setText("SYSTEM ONLINE • TAP CORE TO SPEAK");
                        appendLog("ERROR", err);
                        speak("Server error " + code + " vachindi Sir.");
                    });
                    return;
                }

                JSONObject res = new JSONObject(sb.toString());
                String reply = res.getJSONArray("candidates")
                        .getJSONObject(0)
                        .getJSONObject("content")
                        .getJSONArray("parts")
                        .getJSONObject(0)
                        .getString("text")
                        .replace("*", "").trim();

                mainHandler.post(() -> {
                    statusText.setText("SYSTEM ONLINE • TAP CORE TO SPEAK");
                    speak(reply);
                });
            } catch (Exception e) {
                mainHandler.post(() -> {
                    statusText.setText("SYSTEM ONLINE • TAP CORE TO SPEAK");
                    speak("AI server connect avvaledhu Sir, internet check cheyandi.");
                });
            }
        });
    }

    private void showSetupDialog() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(dp(20), dp(16), dp(20), dp(8));

        EditText keyInput = new EditText(this);
        keyInput.setHint("Paste Gemini API Key (optional)");
        keyInput.setText(prefs.getString("gemini_api_key", ""));
        layout.addView(keyInput);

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
                .setNegativeButton(JarvisBackgroundService.isRunning ? "Stop Floating" : "Start Floating", (d, w) -> {
                    if (JarvisBackgroundService.isRunning) {
                        stopService(new Intent(this, JarvisBackgroundService.class));
                    } else if (!Settings.canDrawOverlays(this)) {
                        Toast.makeText(this, "Allow 'Display over other apps' for J.A.R.V.I.S.", Toast.LENGTH_LONG).show();
                        startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName())));
                    } else {
                        startForegroundService(new Intent(this, JarvisBackgroundService.class));
                        Toast.makeText(this, "Floating J.A.R.V.I.S. Activated!", Toast.LENGTH_SHORT).show();
                    }
                })
                .show();
    }

    private void speak(String text) {
        appendLog("J.A.R.V.I.S.", text);
        if (tts != null) {
            tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "jarvis_utt");
        }
    }

    private void appendLog(String sender, String msg) {
        logText.append("\n" + sender + ": " + msg + "\n");
        logScroll.post(() -> logScroll.fullScroll(View.FOCUS_DOWN));
    }

    @Override
    public void onInit(int status) {
        if (status == TextToSpeech.SUCCESS) {
            tts.setLanguage(new Locale("en", "IN"));
            tts.setPitch(0.95f);
            tts.setSpeechRate(1.05f);
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        isMainListening = false;
        if (speechRecognizer != null) speechRecognizer.destroy();
        if (tts != null) {
            tts.stop();
            tts.shutdown();
        }
    }

    private class ArcReactorView extends View {
        private final Paint ringPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint dashPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint corePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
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

            ValueAnimator anim = ValueAnimator.ofFloat(0f, 360f);
            anim.setDuration(6000);
            anim.setRepeatCount(ValueAnimator.INFINITE);
            anim.setInterpolator(new LinearInterpolator());
            anim.addUpdateListener(a -> {
                angle = (float) a.getAnimatedValue();
                invalidate();
            });
            anim.start();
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
