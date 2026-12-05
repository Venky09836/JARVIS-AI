package com.jarvis.ai;

import android.Manifest;
import android.accessibilityservice.AccessibilityService;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.hardware.camera2.CameraManager;
import android.media.AudioManager;
import android.net.Uri;
import android.os.BatteryManager;
import android.os.Handler;
import android.os.Looper;
import android.provider.ContactsContract;
import android.provider.MediaStore;
import android.provider.Settings;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class OfflineSpeechEngine implements TextToSpeech.OnInitListener {

    public interface EngineListener {
        void onLog(String sender, String message);
        void onStatus(String status);
    }

    private static OfflineSpeechEngine instance;
    private final Context appCtx;
    private final SharedPreferences prefs;
    private final ExecutorService executor = Executors.newCachedThreadPool();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private TextToSpeech tts;
    private EngineListener listener;

    private final ConcurrentHashMap<String, String> appCache = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, String> contactCache = new ConcurrentHashMap<>();

    private OfflineSpeechEngine(Context ctx) {
        this.appCtx = ctx.getApplicationContext();
        this.prefs = appCtx.getSharedPreferences("jarvis_prefs", Context.MODE_PRIVATE);
        this.tts = new TextToSpeech(appCtx, this);
        refreshCaches();
    }

    public static synchronized OfflineSpeechEngine getInstance(Context ctx) {
        if (instance == null) {
            instance = new OfflineSpeechEngine(ctx);
        }
        return instance;
    }

    public void setListener(EngineListener listener) {
        this.listener = listener;
    }

    public boolean isSpeaking() {
        return tts != null && tts.isSpeaking();
    }

    public void refreshCaches() {
        executor.execute(() -> {
            PackageManager pm = appCtx.getPackageManager();
            List<ApplicationInfo> apps = pm.getInstalledApplications(PackageManager.GET_META_DATA);
            appCache.clear();
            for (ApplicationInfo app : apps) {
                if (pm.getLaunchIntentForPackage(app.packageName) != null) {
                    String label = pm.getApplicationLabel(app).toString().toLowerCase(Locale.ROOT).trim();
                    appCache.put(label, app.packageName);
                }
            }

            if (appCtx.checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED) {
                Cursor cursor = null;
                try {
                    cursor = appCtx.getContentResolver().query(
                            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                            new String[]{ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER},
                            null, null, null);
                    if (cursor != null) {
                        contactCache.clear();
                        while (cursor.moveToNext()) {
                            String name = cursor.getString(0);
                            String num = cursor.getString(1);
                            if (name != null && num != null) {
                                contactCache.put(name.toLowerCase(Locale.ROOT).trim(), num);
                            }
                        }
                    }
                } catch (Exception ignored) {
                } finally {
                    if (cursor != null) cursor.close();
                }
            }
        });
    }

    public void processCommand(String raw) {
        if (raw == null || raw.trim().isEmpty()) return;
        String cleanRaw = raw.trim();
        if (cleanRaw.toLowerCase(Locale.ROOT).startsWith("jarvis ")) {
            cleanRaw = cleanRaw.substring(7).trim();
        }
        notifyLog("YOU", cleanRaw);
        String cmd = cleanRaw.toLowerCase(Locale.ROOT).trim();

        if (cmd.equals("open jarvis") || cmd.equals("show jarvis")) {
            Intent i = new Intent(appCtx, MainActivity.class);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            appCtx.startActivity(i);
            speak("Opening Jarvis screen, Sir.");
            return;
        }

        if (cmd.contains("scroll down") || cmd.equals("next") || cmd.contains("swipe up")) {
            performScroll(true);
            return;
        }
        if (cmd.contains("scroll up") || cmd.equals("previous") || cmd.contains("swipe down")) {
            performScroll(false);
            return;
        }
        if (cmd.startsWith("click ") || cmd.startsWith("tap ")) {
            String target = cleanRaw.substring(cmd.startsWith("click ") ? 6 : 4).trim();
            if (JarvisAccessibilityService.instance != null) {
                boolean ok = JarvisAccessibilityService.instance.clickByText(target);
                if (!ok) speak("Could not find " + target + " on screen, Sir.");
            } else {
                speak("Please enable Jarvis Accessibility in Setup first, Sir.");
            }
            return;
        }
        if (cmd.contains("screenshot")) {
            takeScreenshot();
            return;
        }

        if (cmd.startsWith("whatsapp ") || cmd.startsWith("send whatsapp to ") || cmd.startsWith("message ") || cmd.startsWith("send message to ")) {
            String rest = cleanRaw;
            if (cmd.startsWith("send whatsapp to ")) rest = rest.substring(17).trim();
            else if (cmd.startsWith("send message to ")) rest = rest.substring(16).trim();
            else if (cmd.startsWith("whatsapp ")) rest = rest.substring(9).trim();
            else if (cmd.startsWith("message ")) rest = rest.substring(8).trim();

            String lowerRest = rest.toLowerCase(Locale.ROOT);
            String contact = rest;
            String msg = "";
            if (lowerRest.contains(" say ")) {
                int idx = lowerRest.indexOf(" say ");
                contact = rest.substring(0, idx).trim();
                msg = rest.substring(idx + 5).trim();
            } else {
                String[] parts = rest.split(" ", 2);
                contact = parts[0].trim();
                msg = parts.length > 1 ? parts[1].trim() : "";
            }
            sendWhatsAppMessage(contact, msg);
            return;
        }

        if (cmd.contains("torch on") || cmd.contains("flashlight on") || cmd.contains("light on")) {
            setTorch(true);
            speak("Flashlight turned on, Sir.");
            return;
        }
        if (cmd.contains("torch off") || cmd.contains("flashlight off") || cmd.contains("light off")) {
            setTorch(false);
            speak("Flashlight turned off, Sir.");
            return;
        }
        if (cmd.contains("battery") || cmd.contains("charge")) {
            BatteryManager bm = (BatteryManager) appCtx.getSystemService(Context.BATTERY_SERVICE);
            int level = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY);
            speak("Battery is at " + level + " percent, Sir.");
            return;
        }
        if (cmd.equals("time") || cmd.contains("what is the time")) {
            String time = new SimpleDateFormat("h:mm a", Locale.getDefault()).format(new Date());
            speak("It is " + time + ", Sir.");
            return;
        }

        AudioManager am = (AudioManager) appCtx.getSystemService(Context.AUDIO_SERVICE);
        if (cmd.contains("volume full") || cmd.contains("max volume")) {
            int max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
            am.setStreamVolume(AudioManager.STREAM_MUSIC, max, AudioManager.FLAG_SHOW_UI);
            speak("Volume set to maximum, Sir.");
            return;
        }
        if (cmd.contains("volume up") || cmd.contains("increase volume")) {
            am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI);
            speak("Volume increased, Sir.");
            return;
        }
        if (cmd.contains("volume down") || cmd.contains("decrease volume")) {
            am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI);
            speak("Volume decreased, Sir.");
            return;
        }
        if (cmd.contains("mute") || cmd.contains("silent")) {
            am.setRingerMode(AudioManager.RINGER_MODE_VIBRATE);
            speak("Phone set to vibrate, Sir.");
            return;
        }

        if (cmd.contains("wi-fi") || cmd.contains("wifi")) {
            Intent i = new Intent(Settings.ACTION_WIFI_SETTINGS);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            appCtx.startActivity(i);
            speak("Opening Wi-Fi settings, Sir.");
            return;
        }
        if (cmd.contains("bluetooth")) {
            Intent i = new Intent(Settings.ACTION_BLUETOOTH_SETTINGS);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            appCtx.startActivity(i);
            speak("Opening Bluetooth settings, Sir.");
            return;
        }
        if (cmd.contains("open camera") || cmd.equals("camera")) {
            Intent i = new Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            appCtx.startActivity(i);
            speak("Opening camera, Sir.");
            return;
        }

        if (cmd.contains("youtube") && (cmd.contains("play") || cmd.contains("search"))) {
            String query = cmd.replace("on youtube", "").replace("youtube", "")
                    .replace("play", "").replace("search", "").trim();
            openYouTubeSearch(query);
            return;
        }

        if (cmd.contains("go home") || cmd.equals("home")) {
            runAccessibility(AccessibilityService.GLOBAL_ACTION_HOME, "Going home, Sir.");
            return;
        }
        if (cmd.contains("go back") || cmd.equals("back")) {
            runAccessibility(AccessibilityService.GLOBAL_ACTION_BACK, "Going back, Sir.");
            return;
        }
        if (cmd.contains("recent")) {
            runAccessibility(AccessibilityService.GLOBAL_ACTION_RECENTS, "Opening recent apps, Sir.");
            return;
        }
        if (cmd.contains("notification")) {
            runAccessibility(AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS, "Opening notifications, Sir.");
            return;
        }
        if (cmd.contains("lock screen") || cmd.contains("lock phone")) {
            lockPhone();
            return;
        }

        if (cmd.startsWith("call ")) {
            makeCall(cleanRaw.substring(5).trim());
            return;
        }

        if (cmd.startsWith("open ")) {
            String appName = cmd.replace("open ", "").trim();
            if (launchCachedApp(appName)) {
                speak("Opening " + appName + ", Sir.");
                return;
            }
        }

        String apiKey = prefs.getString("gemini_api_key", "").trim();
        if (!apiKey.isEmpty()) {
            askGeminiBrain(cleanRaw, apiKey);
        } else {
            speak("Offline mode active or API key not set, Sir.");
        }
    }

    private void performScroll(boolean down) {
        if (JarvisAccessibilityService.instance != null) {
            JarvisAccessibilityService.instance.performScroll(down);
        } else {
            speak("Please enable Jarvis Accessibility in Setup first, Sir.");
        }
    }

    private void takeScreenshot() {
        if (JarvisAccessibilityService.instance != null) {
            JarvisAccessibilityService.instance.takeScreenshotAction();
            speak("Screenshot captured, Sir.");
        } else {
            speak("Please enable Jarvis Accessibility in Setup first, Sir.");
        }
    }

    private void lockPhone() {
        if (JarvisAccessibilityService.instance != null) {
            JarvisAccessibilityService.instance.lockDevice();
            speak("Locking screen, Sir.");
        } else {
            speak("Please enable Jarvis Accessibility in Setup first, Sir.");
        }
    }

    private void openYouTubeSearch(String query) {
        Intent i = new Intent(Intent.ACTION_SEARCH);
        i.setPackage("com.google.android.youtube");
        i.putExtra("query", query);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            appCtx.startActivity(i);
            speak("Searching " + query + " on YouTube, Sir.");
        } catch (Exception e) {
            Intent web = new Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=" + Uri.encode(query)));
            web.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            appCtx.startActivity(web);
            speak("Opening YouTube, Sir.");
        }
    }

    private void makeCall(String target) {
        String digits = target.replaceAll("[^0-9+]", "");
        String numberToCall = digits.length() >= 3 ? digits : findContactNumber(target);
        if (numberToCall != null) {
            if (appCtx.checkSelfPermission(Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED) {
                Intent callIntent = new Intent(Intent.ACTION_CALL, Uri.parse("tel:" + numberToCall));
                callIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                appCtx.startActivity(callIntent);
                speak("Calling " + target + ", Sir.");
            } else {
                Intent dialIntent = new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + numberToCall));
                dialIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                appCtx.startActivity(dialIntent);
                speak("Opening dialer for " + target + ", Sir.");
            }
        } else {
            speak("Could not find contact " + target + ", Sir.");
        }
    }

    private String findContactNumber(String nameQuery) {
        String q = nameQuery.toLowerCase(Locale.ROOT).trim();
        if (contactCache.containsKey(q)) return contactCache.get(q);
        for (Map.Entry<String, String> entry : contactCache.entrySet()) {
            if (entry.getKey().contains(q)) {
                return entry.getValue();
            }
        }
        if (appCtx.checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED) {
            Cursor cursor = null;
            try {
                cursor = appCtx.getContentResolver().query(
                        ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                        new String[]{ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER},
                        null, null, null);
                if (cursor != null) {
                    while (cursor.moveToNext()) {
                        String name = cursor.getString(0);
                        String num = cursor.getString(1);
                        if (name != null && num != null) {
                            String lower = name.toLowerCase(Locale.ROOT).trim();
                            contactCache.put(lower, num);
                            if (lower.contains(q)) return num;
                        }
                    }
                }
            } catch (Exception ignored) {
            } finally {
                if (cursor != null) cursor.close();
            }
        }
        return null;
    }

    private boolean launchCachedApp(String target) {
        String q = target.toLowerCase(Locale.ROOT).trim();
        String pkg = appCache.get(q);
        if (pkg == null) {
            for (Map.Entry<String, String> entry : appCache.entrySet()) {
                if (entry.getKey().contains(q)) {
                    pkg = entry.getValue();
                    break;
                }
            }
        }
        if (pkg != null) {
            Intent launch = appCtx.getPackageManager().getLaunchIntentForPackage(pkg);
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                appCtx.startActivity(launch);
                return true;
            }
        }
        return false;
    }

    private void sendWhatsAppMessage(String contactName, String message) {
        String rawNum = findContactNumber(contactName);
        if (rawNum == null) {
            speak("Could not find " + contactName + " in contacts, Sir.");
            return;
        }
        String cleanNum = rawNum.replaceAll("[^0-9]", "");
        if (cleanNum.length() == 10) cleanNum = "91" + cleanNum;

        if (!message.isEmpty()) {
            JarvisAccessibilityService.autoSendWhatsApp = true;
            JarvisAccessibilityService.autoSendTriggerTime = System.currentTimeMillis();
        }

        try {
            String url = "https://api.whatsapp.com/send?phone=" + cleanNum + "&text=" + Uri.encode(message);
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            i.setPackage("com.whatsapp");
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            appCtx.startActivity(i);
            speak("Sending WhatsApp message to " + contactName + ", Sir.");
        } catch (Exception e) {
            JarvisAccessibilityService.autoSendWhatsApp = false;
            speak("Unable to open WhatsApp, Sir.");
        }
    }

    private void runAccessibility(int action, String response) {
        if (JarvisAccessibilityService.instance != null) {
            JarvisAccessibilityService.instance.runAction(action);
            speak(response);
        } else {
            speak("Please enable Jarvis Accessibility in Setup first, Sir.");
        }
    }

    private void setTorch(boolean on) {
        try {
            CameraManager cm = (CameraManager) appCtx.getSystemService(Context.CAMERA_SERVICE);
            for (String id : cm.getCameraIdList()) {
                try {
                    cm.setTorchMode(id, on);
                    return;
                } catch (Exception ignored) {}
            }
        } catch (Exception ignored) {}
    }

    private void executeAiActionOrSpeak(String reply) {
        String r = reply.trim();
        if (r.startsWith("[WHATSAPP:") && r.endsWith("]")) {
            String inner = r.substring(10, r.length() - 1);
            String[] parts = inner.split("\\|", 2);
            String contact = parts[0].trim();
            String msg = parts.length > 1 ? parts[1].trim() : "";
            sendWhatsAppMessage(contact, msg);
            return;
        }
        if (r.startsWith("[CALL:") && r.endsWith("]")) {
            makeCall(r.substring(6, r.length() - 1).trim());
            return;
        }
        if (r.startsWith("[OPEN:") && r.endsWith("]")) {
            String app = r.substring(6, r.length() - 1).trim();
            if (launchCachedApp(app)) {
                speak("Opening " + app + ", Sir.");
            } else {
                speak("App " + app + " not found, Sir.");
            }
            return;
        }
        if (r.startsWith("[YOUTUBE:") && r.endsWith("]")) {
            openYouTubeSearch(r.substring(9, r.length() - 1).trim());
            return;
        }
        if (r.equals("[TORCH:ON]")) {
            setTorch(true);
            speak("Flashlight turned on, Sir.");
            return;
        }
        if (r.equals("[TORCH:OFF]")) {
            setTorch(false);
            speak("Flashlight turned off, Sir.");
            return;
        }
        if (r.equals("[SCROLL:DOWN]")) {
            performScroll(true);
            return;
        }
        if (r.equals("[SCROLL:UP]")) {
            performScroll(false);
            return;
        }
        if (r.equals("[SCREENSHOT]")) {
            takeScreenshot();
            return;
        }
        if (r.equals("[HOME]")) {
            runAccessibility(AccessibilityService.GLOBAL_ACTION_HOME, "Going home, Sir.");
            return;
        }
        if (r.equals("[BACK]")) {
            runAccessibility(AccessibilityService.GLOBAL_ACTION_BACK, "Going back, Sir.");
            return;
        }
        if (r.equals("[LOCK]")) {
            lockPhone();
            return;
        }

        speak(r);
    }

    private String callGeminiModel(String modelName, String sysPrompt, String apiKey) throws Exception {
        URL url = new URL("https://generativelanguage.googleapis.com/v1beta/models/" + modelName + ":generateContent");
        HttpURLConnection conn = (HttpURLConnection) url.openConnection();
        conn.setConnectTimeout(6000);
        conn.setReadTimeout(8000);
        conn.setRequestMethod("POST");
        conn.setRequestProperty("Content-Type", "application/json");
        conn.setRequestProperty("x-goog-api-key", apiKey);
        conn.setDoOutput(true);

        JSONObject body = new JSONObject();
        JSONArray contents = new JSONArray();
        JSONObject userMsg = new JSONObject();
        JSONArray parts = new JSONArray();
        JSONObject textPart = new JSONObject();
        textPart.put("text", sysPrompt);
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

        if (code == 503 || code == 429) {
            throw new RetryableModelException("HTTP_" + code);
        }
        if (code < 200 || code >= 300) {
            throw new Exception("HTTP " + code + ": " + sb.toString());
        }

        JSONObject res = new JSONObject(sb.toString());
        return res.getJSONArray("candidates")
                .getJSONObject(0)
                .getJSONObject("content")
                .getJSONArray("parts")
                .getJSONObject(0)
                .getString("text")
                .replace("*", "").trim();
    }

    private static class RetryableModelException extends Exception {
        RetryableModelException(String m) { super(m); }
    }

    private void askGeminiBrain(String prompt, String apiKey) {
        notifyStatus("CONNECTING TO AI CORE...");
        executor.execute(() -> {
            String sysPrompt = "You are J.A.R.V.I.S., Iron Man's AI assistant on Android. "
                    + "If the user wants to perform a phone action, reply ONLY with the exact action tag and NO other text:\n"
                    + "- Send WhatsApp/message: [WHATSAPP:contact_name|message]\n"
                    + "- Call someone: [CALL:contact_name]\n"
                    + "- Open app: [OPEN:app_name]\n"
                    + "- Play/search YouTube: [YOUTUBE:query]\n"
                    + "- Torch on/off: [TORCH:ON] or [TORCH:OFF]\n"
                    + "- Scroll: [SCROLL:DOWN] or [SCROLL:UP]\n"
                    + "- Screenshot: [SCREENSHOT]\n"
                    + "- Navigation: [HOME] or [BACK] or [LOCK]\n"
                    + "If it is NOT a phone action, reply concisely in 1 or 2 short sentences in natural English, addressing the user as Sir.\n"
                    + "User said: " + prompt;

            String[] models = {"gemini-3.5-flash-lite", "gemini-2.5-flash", "gemini-2.0-flash"};
            for (String m : models) {
                try {
                    String reply = callGeminiModel(m, sysPrompt, apiKey);
                    notifyStatus("SYSTEM ONLINE • TAP CORE TO SPEAK");
                    mainHandler.post(() -> executeAiActionOrSpeak(reply));
                    return;
                } catch (RetryableModelException ignored) {
                } catch (Exception e) {
                    notifyStatus("SYSTEM ONLINE • TAP CORE TO SPEAK");
                    notifyLog("ERROR", e.getMessage());
                    speak("Could not connect to AI server, Sir.");
                    return;
                }
            }
            notifyStatus("SYSTEM ONLINE • TAP CORE TO SPEAK");
            speak("AI servers are busy right now, Sir. Please try again shortly.");
        });
    }

        public void speak(String text) {
        notifyLog("J.A.R.V.I.S.", text);
        mainHandler.post(() -> {
            if (tts != null) {
                VoskOfflineService.pauseForTts();
                tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "jarvis_utt");
            }
        });
    }

    private void notifyLog(String sender, String msg) {
        if (listener != null) {
            mainHandler.post(() -> {
                if (listener != null) listener.onLog(sender, msg);
            });
        }
    }

    private void notifyStatus(String status) {
        if (listener != null) {
            mainHandler.post(() -> {
                if (listener != null) listener.onStatus(status);
            });
        }
    }

    @Override
    public void onInit(int status) {
        if (status == TextToSpeech.SUCCESS) {
            tts.setLanguage(new Locale("en", "IN"));
            tts.setPitch(0.95f);
            tts.setSpeechRate(1.12f);
            tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                @Override public void onStart(String utteranceId) { VoskOfflineService.pauseForTts(); }
                @Override public void onDone(String utteranceId) { VoskOfflineService.resumeAfterTts(); }
                @Override public void onError(String utteranceId) { VoskOfflineService.resumeAfterTts(); }
            });
        }
    }
}
