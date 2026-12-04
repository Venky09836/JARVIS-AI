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

public class JarvisEngine implements TextToSpeech.OnInitListener {

    public interface EngineListener {
        void onLog(String sender, String message);
        void onStatus(String status);
    }

    private static JarvisEngine instance;
    private final Context appCtx;
    private final SharedPreferences prefs;
    private final ExecutorService executor = Executors.newCachedThreadPool();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private TextToSpeech tts;
    private EngineListener listener;

    private final ConcurrentHashMap<String, String> appCache = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, String> contactCache = new ConcurrentHashMap<>();

    private JarvisEngine(Context ctx) {
        this.appCtx = ctx.getApplicationContext();
        this.prefs = appCtx.getSharedPreferences("jarvis_prefs", Context.MODE_PRIVATE);
        this.tts = new TextToSpeech(appCtx, this);
        refreshCaches();
    }

    public static synchronized JarvisEngine getInstance(Context ctx) {
        if (instance == null) {
            instance = new JarvisEngine(ctx);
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
        notifyLog("YOU", raw);
        String cmd = raw.toLowerCase(Locale.ROOT).trim();

        if (cmd.equals("open jarvis") || cmd.equals("show jarvis")) {
            Intent i = new Intent(appCtx, MainActivity.class);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            appCtx.startActivity(i);
            speak("Jarvis screen open chesa Sir.");
            return;
        }

        // Offline Scroll & Click controls
        if (cmd.contains("scroll down") || cmd.equals("next") || cmd.contains("swipe up") || cmd.contains("kindhaki")) {
            performScroll(true);
            return;
        }
        if (cmd.contains("scroll up") || cmd.equals("previous") || cmd.contains("swipe down") || cmd.contains("paiki")) {
            performScroll(false);
            return;
        }
        if (cmd.startsWith("click ") || cmd.startsWith("tap ")) {
            String target = raw.substring(cmd.startsWith("click ") ? 6 : 4).trim();
            if (JarvisAccessibilityService.instance != null) {
                boolean ok = JarvisAccessibilityService.instance.clickByText(target);
                if (!ok) speak(target + " screen meeda kanipinchaledhu Sir.");
            } else {
                speak("Mundhu Setup lo Accessibility on cheyandi Sir.");
            }
            return;
        }
        if (cmd.contains("screenshot")) {
            takeScreenshot();
            return;
        }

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

        // Offline Hardware & System controls
        if (cmd.contains("torch on") || cmd.contains("flashlight on") || cmd.contains("light on") || cmd.contains("torch vey") || cmd.contains("light vey")) {
            setTorch(true);
            speak("Flashlight on chesa Sir.");
            return;
        }
        if (cmd.contains("torch off") || cmd.contains("flashlight off") || cmd.contains("light off") || cmd.contains("torch aapu") || cmd.contains("light aapu")) {
            setTorch(false);
            speak("Flashlight off chesa Sir.");
            return;
        }
        if (cmd.contains("battery") || cmd.contains("charge")) {
            BatteryManager bm = (BatteryManager) appCtx.getSystemService(Context.BATTERY_SERVICE);
            int level = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY);
            speak("Battery ippudu " + level + " percent undi Sir.");
            return;
        }
        if (cmd.equals("time") || cmd.contains("what is the time") || cmd.contains("time entha")) {
            String time = new SimpleDateFormat("h:mm a", Locale.getDefault()).format(new Date());
            speak("Ippudu time " + time + " ayyindi Sir.");
            return;
        }

        AudioManager am = (AudioManager) appCtx.getSystemService(Context.AUDIO_SERVICE);
        if (cmd.contains("volume full") || cmd.contains("max volume")) {
            int max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
            am.setStreamVolume(AudioManager.STREAM_MUSIC, max, AudioManager.FLAG_SHOW_UI);
            speak("Volume full chesa Sir.");
            return;
        }
        if (cmd.contains("volume up") || cmd.contains("increase volume") || cmd.contains("volume penchu")) {
            am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI);
            speak("Volume pencha Sir.");
            return;
        }
        if (cmd.contains("volume down") || cmd.contains("decrease volume") || cmd.contains("volume tagginchu")) {
            am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI);
            speak("Volume thaggincha Sir.");
            return;
        }
        if (cmd.contains("mute") || cmd.contains("silent")) {
            am.setRingerMode(AudioManager.RINGER_MODE_VIBRATE);
            speak("Phone vibrate lo petta Sir.");
            return;
        }

        if (cmd.contains("wi-fi") || cmd.contains("wifi")) {
            Intent i = new Intent(Settings.ACTION_WIFI_SETTINGS);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            appCtx.startActivity(i);
            speak("Wi-Fi settings open chesa Sir.");
            return;
        }
        if (cmd.contains("bluetooth")) {
            Intent i = new Intent(Settings.ACTION_BLUETOOTH_SETTINGS);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            appCtx.startActivity(i);
            speak("Bluetooth settings open chesa Sir.");
            return;
        }
        if (cmd.contains("open camera") || cmd.equals("camera")) {
            Intent i = new Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            appCtx.startActivity(i);
            speak("Camera open chesthunna Sir.");
            return;
        }

        if (cmd.contains("youtube") && (cmd.contains("play") || cmd.contains("search"))) {
            String query = cmd.replace("on youtube", "").replace("youtube", "")
                    .replace("play", "").replace("search", "").trim();
            openYouTubeSearch(query);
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
            lockPhone();
            return;
        }

        if (cmd.startsWith("call ")) {
            makeCall(raw.substring(5).trim());
            return;
        }

        if (cmd.startsWith("open ")) {
            String appName = cmd.replace("open ", "").trim();
            if (launchCachedApp(appName)) {
                speak(appName + " open chesthunna Sir.");
                return;
            }
        }

        // Online Gemini Brain fallback
        String apiKey = prefs.getString("gemini_api_key", "").trim();
        if (!apiKey.isEmpty()) {
            askGeminiBrain(raw, apiKey);
        } else {
            speak("Data off lo undi or API key set cheyaledhu Sir.");
        }
    }

    private void performScroll(boolean down) {
        if (JarvisAccessibilityService.instance != null) {
            JarvisAccessibilityService.instance.performScroll(down);
        } else {
            speak("Mundhu Setup lo Accessibility on cheyandi Sir.");
        }
    }

    private void takeScreenshot() {
        if (JarvisAccessibilityService.instance != null) {
            JarvisAccessibilityService.instance.takeScreenshotAction();
            speak("Screenshot theesa Sir.");
        } else {
            speak("Mundhu Setup lo Accessibility on cheyandi Sir.");
        }
    }

    private void lockPhone() {
        if (JarvisAccessibilityService.instance != null) {
            JarvisAccessibilityService.instance.lockDevice();
            speak("Phone lock chesthunna Sir.");
        } else {
            speak("Mundhu Setup lo Jarvis Accessibility on cheyandi Sir.");
        }
    }

    private void openYouTubeSearch(String query) {
        Intent i = new Intent(Intent.ACTION_SEARCH);
        i.setPackage("com.google.android.youtube");
        i.putExtra("query", query);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            appCtx.startActivity(i);
            speak("YouTube lo " + query + " search chesthunna Sir.");
        } catch (Exception e) {
            Intent web = new Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=" + Uri.encode(query)));
            web.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            appCtx.startActivity(web);
            speak("YouTube open chesthunna Sir.");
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
                speak(target + " ki call chesthunna Sir.");
            } else {
                Intent dialIntent = new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + numberToCall));
                dialIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                appCtx.startActivity(dialIntent);
                speak(target + " dialer open chesa Sir.");
            }
        } else {
            speak(target + " contact dorakaledhu Sir.");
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
            speak(contactName + " contact phone lo dorakaledhu Sir.");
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
                speak(app + " open chesthunna Sir.");
            } else {
                speak(app + " app phone lo dorakaledhu Sir.");
            }
            return;
        }
        if (r.startsWith("[YOUTUBE:") && r.endsWith("]")) {
            openYouTubeSearch(r.substring(9, r.length() - 1).trim());
            return;
        }
        if (r.equals("[TORCH:ON]")) {
            setTorch(true);
            speak("Flashlight on chesa Sir.");
            return;
        }
        if (r.equals("[TORCH:OFF]")) {
            setTorch(false);
            speak("Flashlight off chesa Sir.");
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
            runAccessibility(AccessibilityService.GLOBAL_ACTION_HOME, "Home screen ki velthunna Sir.");
            return;
        }
        if (r.equals("[BACK]")) {
            runAccessibility(AccessibilityService.GLOBAL_ACTION_BACK, "Back velthunna Sir.");
            return;
        }
        if (r.equals("[LOCK]")) {
            lockPhone();
            return;
        }

        speak(r);
    }

    private void askGeminiBrain(String prompt, String apiKey) {
        notifyStatus("CONNECTING TO AI CORE...");
        executor.execute(() -> {
            try {
                URL url = new URL("https://generativelanguage.googleapis.com/v1beta/models/gemini-3.5-flash-lite:generateContent");
                HttpURLConnection conn = (HttpURLConnection) url.openConnection();
                conn.setConnectTimeout(6000);
                conn.setReadTimeout(8000);
                conn.setRequestMethod("POST");
                conn.setRequestProperty("Content-Type", "application/json");
                conn.setRequestProperty("x-goog-api-key", apiKey);
                conn.setDoOutput(true);

                String sysPrompt = "You are J.A.R.V.I.S., an Android phone assistant. "
                        + "If the user wants to perform a phone action (even in Telugu/Tenglish), reply ONLY with the exact action tag and NO other text:\n"
                        + "- Send WhatsApp/message: [WHATSAPP:contact_name|message_in_tenglish]\n"
                        + "- Call someone: [CALL:contact_name]\n"
                        + "- Open app: [OPEN:app_name]\n"
                        + "- Play/search YouTube: [YOUTUBE:query]\n"
                        + "- Torch on/off: [TORCH:ON] or [TORCH:OFF]\n"
                        + "- Scroll: [SCROLL:DOWN] or [SCROLL:UP]\n"
                        + "- Screenshot: [SCREENSHOT]\n"
                        + "- Navigation: [HOME] or [BACK] or [LOCK]\n"
                        + "If it is NOT a phone action, reply concisely in 1 or 2 sentences in natural Tenglish (Telugu in English letters, no Telugu script), addressing user as Sir.\n"
                        + "User said: " + prompt;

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

                if (code < 200 || code >= 300) {
                    notifyStatus("SYSTEM ONLINE • TAP CORE TO SPEAK");
                    notifyLog("ERROR", "HTTP " + code + ": " + sb.toString());
                    speak("Server error " + code + " vachindi Sir.");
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

                notifyStatus("SYSTEM ONLINE • TAP CORE TO SPEAK");
                mainHandler.post(() -> executeAiActionOrSpeak(reply));
            } catch (Exception e) {
                notifyStatus("SYSTEM ONLINE • TAP CORE TO SPEAK");
                speak("Internet off lo undi Sir, offline commands matrame work avuthayi.");
            }
        });
    }

    public void speak(String text) {
        notifyLog("J.A.R.V.I.S.", text);
        mainHandler.post(() -> {
            if (tts != null) {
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
            tts.setSpeechRate(1.08f);
        }
    }
}
