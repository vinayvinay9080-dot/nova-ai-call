package com.vinay.novaaicall;

import android.Manifest;
import android.app.Activity;
import android.app.AlarmManager;
import android.app.PendingIntent;
import android.app.role.RoleManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.speech.tts.Voice;
import android.util.Base64;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * NOVA AI CALL - multilingual AI phone call assistant. Built by Vinay.
 *
 * Free phone-only MVP, honest about Android limits:
 *  - Real call screening (identify known/unknown, silence suspected spam,
 *    notify) and reject/missed handling with an honest AI-assistant SMS.
 *  - In-app AI message/practice conversation with Gemini + natural voices.
 *  - It does NOT talk inside a normal SIM call: Android does not allow
 *    third-party apps to inject audio into cellular calls. That needs a
 *    telephony provider (backend/ code is included, not deployed).
 *
 * The Gemini API key is entered by the user inside app Settings, stored only
 * in this app's private storage, sent only to Google's Gemini API over
 * HTTPS, and never logged or returned to the web UI.
 */
public class MainActivity extends Activity {

    private static final String DEFAULT_MODEL = "gemini-flash-latest";
    private static final String[] FALLBACK_MODELS = {
            "gemini-flash-latest", "gemini-3.5-flash-lite", "gemini-4-hydrogen",
            "gemini-3.8-flash", "gemini-3.1-flash-lite"
    };
    private static final String[] RETIRED_MODELS = {
            "gemini-2.5-flash", "gemini-2.0-flash", "gemini-1.5-flash"
    };
    private static final String[] TTS_MODELS = {
            "gemini-3.8-flash-lite-tts", "gemini-3.8-flash-tts",
            "gemini-3.1-flash-tts-preview"
    };

    /**
     * 10 genuinely different Gemini TTS voice profiles:
     * {id, Gemini prebuilt voice name, gender, style prompt}.
     * Distinct voice names - not pitch tricks.
     */
    private static final String[][] VOICE_PROFILES = {
            {"f_natural", "Leda", "female",
                    "Speak as a natural young Indian woman from Karnataka, warm and clear, with a gentle Kannada accent."},
            {"f_friendly", "Aoede", "female",
                    "Speak as a friendly, breezy young Indian woman, smiling and welcoming."},
            {"f_professional", "Kore", "female",
                    "Speak as a professional Indian business woman, firm, clear and confident."},
            {"f_soft", "Achernar", "female",
                    "Speak as a soft, calm Indian woman, gentle and soothing."},
            {"f_energetic", "Erinome", "female",
                    "Speak as an energetic, bright Indian woman, lively and upbeat."},
            {"m_natural", "Charon", "male",
                    "Speak as a natural young Indian man from Karnataka, warm and clear, with a gentle Kannada accent."},
            {"m_friendly", "Achird", "male",
                    "Speak as a friendly Indian man, relaxed and welcoming."},
            {"m_professional", "Orus", "male",
                    "Speak as a professional Indian business man, firm, clear and confident."},
            {"m_calm", "Umbriel", "male",
                    "Speak as a calm, easy-going Indian man, steady and reassuring."},
            {"m_energetic", "Puck", "male",
                    "Speak as an energetic, upbeat young Indian man, lively and cheerful."},
    };

    private static final int REQ_PERMISSION = 3001;
    private static final int REQ_ROLE = 3002;
    private static final int REQ_MIC = 3003;

    private WebView webView;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final ExecutorService ttsIo = Executors.newSingleThreadExecutor();

    private SpeechRecognizer recognizer;
    private boolean listening = false;
    private String pendingLang = "auto";

    private TextToSpeech tts;
    private boolean ttsReady = false;
    private volatile int speakGen = 0;
    private volatile AudioTrack audioTrack;
    private String pendingTab = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        NovaNotifier.ensureChannel(this);
        if (getIntent() != null) {
            String tab = getIntent().getStringExtra("open_tab");
            if (tab != null) pendingTab = tab;
        }
        webView = new WebView(this);
        setContentView(webView);
        WebSettings s = webView.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(true);
        s.setAllowContentAccess(false);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setSupportZoom(false);
        webView.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView view, String url) {
                if (!pendingTab.isEmpty()) {
                    js("window.__nova && window.__nova.showTab(" + q(pendingTab) + ")");
                    pendingTab = "";
                }
            }
        });
        webView.addJavascriptInterface(new Bridge(), "NovaNative");
        initTts();
        webView.loadUrl("file:///android_asset/index.html");
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        String tab = intent == null ? null : intent.getStringExtra("open_tab");
        if (tab != null && !tab.isEmpty()) {
            js("window.__nova && window.__nova.showTab(" + q(tab) + ")");
            js("window.__nova && window.__nova.refresh()");
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        js("window.__nova && window.__nova.refresh()");
    }

    @Override
    public void onBackPressed() {
        webView.evaluateJavascript(
                "(window.__nova && window.__nova.onBack && window.__nova.onBack()) ? 'handled' : 'exit'",
                value -> {
                    if (value == null || !value.contains("handled")) finish();
                });
    }

    @Override
    protected void onDestroy() {
        stopSpeakingInternal(false);
        if (recognizer != null) {
            try { recognizer.destroy(); } catch (Exception ignored) { }
            recognizer = null;
        }
        if (tts != null) {
            try { tts.stop(); tts.shutdown(); } catch (Exception ignored) { }
            tts = null;
        }
        io.shutdownNow();
        ttsIo.shutdownNow();
        super.onDestroy();
    }

    // ------------------------------------------------------------------ JS

    private void js(String script) {
        mainHandler.post(() -> {
            if (webView != null) webView.evaluateJavascript(script, null);
        });
    }

    private static String q(String value) {
        return JSONObject.quote(value == null ? "" : value);
    }

    private void event(String type, String message) {
        try {
            JSONObject o = new JSONObject();
            o.put("type", type);
            o.put("message", message == null ? "" : message);
            js("window.__nova && window.__nova.onEvent(" + q(o.toString()) + ")");
        } catch (Exception ignored) { }
    }

    private boolean hasNetwork() {
        try {
            ConnectivityManager cm = (ConnectivityManager)
                    getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return true;
            NetworkInfo ni = cm.getActiveNetworkInfo();
            return ni != null && ni.isConnected();
        } catch (Exception e) {
            return true;
        }
    }

    private boolean granted(String permission) {
        return checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED;
    }

    private boolean screeningRoleHeld() {
        if (Build.VERSION.SDK_INT < 29) return false;
        try {
            RoleManager rm = (RoleManager) getSystemService(Context.ROLE_SERVICE);
            return rm != null && rm.isRoleAvailable(RoleManager.ROLE_CALL_SCREENING)
                    && rm.isRoleHeld(RoleManager.ROLE_CALL_SCREENING);
        } catch (Exception e) {
            return false;
        }
    }

    private String stateJson() {
        try {
            JSONObject root = new JSONObject();
            root.put("settings", NovaStore.settingsJson(this));
            JSONObject perms = new JSONObject();
            perms.put("contacts", granted(Manifest.permission.READ_CONTACTS));
            perms.put("phoneState", granted(Manifest.permission.READ_PHONE_STATE));
            perms.put("callLog", granted(Manifest.permission.READ_CALL_LOG));
            perms.put("sms", granted(Manifest.permission.SEND_SMS));
            perms.put("microphone", granted(Manifest.permission.RECORD_AUDIO));
            perms.put("notifications", Build.VERSION.SDK_INT < 33
                    || granted(Manifest.permission.POST_NOTIFICATIONS));
            root.put("permissions", perms);
            root.put("screeningRoleHeld", screeningRoleHeld());
            root.put("screeningRoleAvailable", Build.VERSION.SDK_INT >= 29);
            root.put("calls", NovaStore.calls(this));
            root.put("summaries", NovaStore.summaries(this));
            root.put("reminders", NovaStore.reminders(this));
            root.put("version", "1.0");
            return root.toString();
        } catch (Exception e) {
            return "{}";
        }
    }

    // ------------------------------------------------- permissions / role

    private void requestPermissionByName(String name) {
        String permission;
        switch (name == null ? "" : name) {
            case "contacts": permission = Manifest.permission.READ_CONTACTS; break;
            case "phoneState": permission = Manifest.permission.READ_PHONE_STATE; break;
            case "callLog": permission = Manifest.permission.READ_CALL_LOG; break;
            case "sms": permission = Manifest.permission.SEND_SMS; break;
            case "microphone": permission = Manifest.permission.RECORD_AUDIO; break;
            case "notifications":
                if (Build.VERSION.SDK_INT < 33) {
                    event("info", "Notifications are already allowed on this Android version.");
                    js("window.__nova && window.__nova.refresh()");
                    return;
                }
                permission = Manifest.permission.POST_NOTIFICATIONS;
                break;
            default:
                event("error", "Unknown permission.");
                return;
        }
        if (granted(permission)) {
            event("info", "Already allowed.");
            js("window.__nova && window.__nova.refresh()");
            return;
        }
        requestPermissions(new String[]{permission}, REQ_PERMISSION);
    }

    private void requestScreeningRole() {
        if (Build.VERSION.SDK_INT < 29) {
            event("error", "Call screening role needs Android 10 or newer.");
            return;
        }
        try {
            RoleManager rm = (RoleManager) getSystemService(Context.ROLE_SERVICE);
            if (rm == null || !rm.isRoleAvailable(RoleManager.ROLE_CALL_SCREENING)) {
                event("error", "Call screening is not available on this phone.");
                return;
            }
            if (rm.isRoleHeld(RoleManager.ROLE_CALL_SCREENING)) {
                event("info", "NOVA AI CALL is already the call screening app.");
                js("window.__nova && window.__nova.refresh()");
                return;
            }
            startActivityForResult(
                    rm.createRequestRoleIntent(RoleManager.ROLE_CALL_SCREENING),
                    REQ_ROLE);
        } catch (Exception e) {
            event("error", "Could not open call screening setup. Try phone "
                    + "Settings > Apps > Default apps > Caller ID & spam app.");
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_ROLE) {
            if (screeningRoleHeld()) {
                event("info", "Call screening is ON. Unknown callers will be identified.");
            } else {
                event("info", "Call screening was not enabled. You can enable "
                        + "it any time from Home setup.");
            }
            js("window.__nova && window.__nova.refresh()");
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions,
                                           int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        boolean ok = grantResults.length > 0
                && grantResults[0] == PackageManager.PERMISSION_GRANTED;
        if (requestCode == REQ_MIC) {
            if (ok) {
                startListeningInternal(pendingLang);
            } else {
                js("window.__nova && window.__nova.onSpeechError('permission',"
                        + q("Microphone permission is off. Allow microphone for "
                        + "NOVA AI CALL in phone Settings > Apps > NOVA AI CALL "
                        + "> Permissions, then tap the mic again.") + ")");
            }
            return;
        }
        if (requestCode == REQ_PERMISSION) {
            event(ok ? "info" : "error", ok
                    ? "Permission allowed."
                    : "Permission denied. The related feature stays off; "
                    + "nothing breaks. You can allow it later in phone Settings.");
            js("window.__nova && window.__nova.refresh()");
        }
    }

    // ----------------------------------------------------------------- TTS

    private void initTts() {
        tts = new TextToSpeech(this, status -> {
            ttsReady = (status == TextToSpeech.SUCCESS);
            if (ttsReady) {
                tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                    @Override public void onStart(String id) { }
                    @Override public void onDone(String id) {
                        js("window.__nova && window.__nova.onSpeakingState(false)");
                    }
                    @Override public void onError(String id) {
                        js("window.__nova && window.__nova.onSpeakingState(false)");
                    }
                });
            }
        });
    }

    private static String[] voiceProfile(String voiceId) {
        for (String[] p : VOICE_PROFILES) {
            if (p[0].equals(voiceId)) return p;
        }
        return VOICE_PROFILES[0];
    }

    private AudioAttributes speechAttributes() {
        return new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build();
    }

    private void stopSpeakingInternal(boolean notify) {
        speakGen++;
        AudioTrack track = audioTrack;
        if (track != null) {
            try { track.pause(); track.flush(); } catch (Exception ignored) { }
        }
        if (tts != null) {
            try { tts.stop(); } catch (Exception ignored) { }
        }
        if (notify) js("window.__nova && window.__nova.onSpeakingState(false)");
    }

    /**
     * Speak with the selected voice pack. With a Gemini key this uses the
     * profile's genuine Gemini prebuilt voice; without a key / offline it
     * falls back to the phone voice and says so (labelled fallback).
     */
    private void speakInternal(String text, String voiceId, float rate, String langCode) {
        final String clean = text == null ? "" : text.trim();
        if (clean.isEmpty()) return;
        stopSpeakingInternal(false);
        final int gen = speakGen;
        js("window.__nova && window.__nova.onSpeakingState(true)");
        String[] profile = voiceProfile(voiceId);
        String key = NovaStore.apiKey(this);
        if (!key.isEmpty() && hasNetwork()) {
            ttsIo.execute(() -> naturalSpeak(clean, profile, rate,
                    langCode == null || langCode.isEmpty() ? "en-IN" : langCode,
                    key, gen));
        } else {
            if (key.isEmpty()) {
                event("info", "Phone voice fallback: add your Gemini key in "
                        + "Settings for natural voice packs.");
            } else {
                event("info", "Phone voice fallback: no internet right now.");
            }
            phoneSpeakInternal(clean, profile[2], rate, langCode);
        }
    }

    private void phoneSpeakInternal(String text, String gender, float rate,
                                    String langCode) {
        mainHandler.post(() -> {
            if (!ttsReady || tts == null) {
                event("error", "Phone text-to-speech is not ready on this phone.");
                js("window.__nova && window.__nova.onSpeakingState(false)");
                return;
            }
            try {
                Locale locale = Locale.forLanguageTag(
                        langCode == null || langCode.isEmpty() ? "en-IN" : langCode);
                Voice chosen = null;
                Set<Voice> all = tts.getVoices();
                if (all != null) {
                    for (Voice v : all) {
                        if (v.getLocale() == null) continue;
                        String name = v.getName().toLowerCase(Locale.ROOT);
                        boolean langMatch = v.getLocale().getLanguage()
                                .equals(locale.getLanguage());
                        boolean genderMatch = "female".equals(gender)
                                ? name.contains("female") || name.contains("-f-")
                                        || name.endsWith("-f")
                                : name.contains("male") || name.contains("-m-")
                                        || name.endsWith("-m");
                        if (langMatch && genderMatch) { chosen = v; break; }
                        if (langMatch && chosen == null) chosen = v;
                    }
                }
                if (chosen != null) tts.setVoice(chosen);
                int r = tts.setLanguage(locale);
                if (r == TextToSpeech.LANG_MISSING_DATA
                        || r == TextToSpeech.LANG_NOT_SUPPORTED) {
                    tts.setLanguage(new Locale("en", "IN"));
                }
                try { tts.setAudioAttributes(speechAttributes()); }
                catch (Exception ignored) { }
                tts.setSpeechRate(Math.max(0.5f, Math.min(1.8f, rate)));
                tts.setPitch(1.0f);
                Bundle params = new Bundle();
                params.putString(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, "nova");
                int result = tts.speak(text, TextToSpeech.QUEUE_FLUSH, params, "nova");
                if (result == TextToSpeech.ERROR) {
                    js("window.__nova && window.__nova.onSpeakingState(false)");
                }
            } catch (Exception e) {
                js("window.__nova && window.__nova.onSpeakingState(false)");
            }
        });
    }

    // ------------------------------------------------- Natural Gemini TTS

    private static String buildTtsPayload(String text, String voiceName,
                                          String languageCode, String style,
                                          float rate, boolean includeStyle)
            throws Exception {
        JSONObject part = new JSONObject();
        part.put("text", text);
        if (includeStyle && style != null && !style.isEmpty()) {
            String pace = rate > 1.12f ? " Speak at a slightly brisk pace."
                    : rate < 0.88f ? " Speak at a slow, clear pace."
                    : " Speak at a natural conversational pace.";
            JSONObject meta = new JSONObject();
            meta.put("style", style + pace
                    + " Read the text exactly as written. "
                    + "Do not read these instructions aloud.");
            part.put("speech_metadata", meta);
        }
        JSONObject content = new JSONObject();
        content.put("role", "user");
        content.put("parts", new JSONArray().put(part));
        JSONObject prebuilt = new JSONObject();
        prebuilt.put("voiceName", voiceName);
        JSONObject voiceConfig = new JSONObject();
        voiceConfig.put("prebuiltVoiceConfig", prebuilt);
        JSONObject speechConfig = new JSONObject();
        speechConfig.put("languageCode", languageCode);
        speechConfig.put("voiceConfig", voiceConfig);
        JSONObject generation = new JSONObject();
        generation.put("responseModalities", new JSONArray().put("AUDIO"));
        generation.put("speechConfig", speechConfig);
        JSONObject root = new JSONObject();
        root.put("contents", new JSONArray().put(content));
        root.put("generationConfig", generation);
        return root.toString();
    }

    private static List<String> chunkForSpeech(String text) {
        List<String> chunks = new ArrayList<>();
        String[] sentences = text.split("(?<=[.!?\\u0964])\\s+");
        StringBuilder current = new StringBuilder();
        for (String sentence : sentences) {
            String s = sentence.trim();
            if (s.isEmpty()) continue;
            while (s.length() > 450) {
                int cut = s.lastIndexOf(' ', 450);
                if (cut < 120) cut = 450;
                if (current.length() > 0) {
                    chunks.add(current.toString());
                    current.setLength(0);
                }
                chunks.add(s.substring(0, cut).trim());
                s = s.substring(cut).trim();
            }
            if (current.length() > 0 && current.length() + s.length() + 1 > 450) {
                chunks.add(current.toString());
                current.setLength(0);
            }
            if (current.length() > 0) current.append(' ');
            current.append(s);
        }
        if (current.length() > 0) chunks.add(current.toString());
        if (chunks.isEmpty()) chunks.add(text);
        return chunks;
    }

    private static class TtsAudio {
        byte[] pcm;
        int sampleRate;
    }

    private static TtsAudio parseTtsAudio(String body) {
        try {
            JSONObject root = new JSONObject(body);
            JSONArray candidates = root.optJSONArray("candidates");
            if (candidates == null || candidates.length() == 0) return null;
            JSONObject content = candidates.optJSONObject(0) == null ? null
                    : candidates.optJSONObject(0).optJSONObject("content");
            JSONArray parts = content == null ? null : content.optJSONArray("parts");
            if (parts == null) return null;
            for (int i = 0; i < parts.length(); i++) {
                JSONObject part = parts.optJSONObject(i);
                if (part == null) continue;
                JSONObject inline = part.optJSONObject("inlineData");
                if (inline == null) inline = part.optJSONObject("inline_data");
                if (inline == null) continue;
                String data = inline.optString("data", "");
                if (data.isEmpty()) continue;
                String mime = inline.optString("mimeType",
                        inline.optString("mime_type", ""));
                int rate = 24000;
                int at = mime.toLowerCase(Locale.ROOT).indexOf("rate=");
                if (at >= 0) {
                    String digits = mime.substring(at + 5).replaceAll("[^0-9].*$", "");
                    try {
                        int parsed = Integer.parseInt(digits);
                        if (parsed >= 8000 && parsed <= 96000) rate = parsed;
                    } catch (Exception ignored) { }
                }
                TtsAudio audio = new TtsAudio();
                audio.pcm = Base64.decode(data, Base64.DEFAULT);
                audio.sampleRate = rate;
                if (audio.pcm != null && audio.pcm.length > 1) return audio;
            }
        } catch (Exception ignored) { }
        return null;
    }

    private List<String> ttsModelCandidates() {
        List<String> models = new ArrayList<>();
        String stored = NovaStore.prefs(this).getString(NovaStore.KEY_TTS_MODEL, "");
        if (stored != null && !stored.trim().isEmpty()) models.add(stored.trim());
        for (String m : TTS_MODELS) {
            if (!models.contains(m)) models.add(m);
        }
        return models;
    }

    private TtsAudio synthesizeChunk(String chunk, String[] profile, float rate,
                                     String languageCode, String apiKey, int gen) {
        // Preferred genuine voice first, then same-gender profiles if rejected.
        List<String[]> voices = new ArrayList<>();
        voices.add(profile);
        for (String[] p : VOICE_PROFILES) {
            if (p[2].equals(profile[2]) && !p[0].equals(profile[0])) voices.add(p);
        }
        for (String model : ttsModelCandidates()) {
            for (String[] voice : voices) {
                boolean includeStyle = true;
                while (true) {
                    if (gen != speakGen) return null;
                    try {
                        String payload = buildTtsPayload(chunk, voice[1],
                                languageCode, voice[3], rate, includeStyle);
                        String url = "https://generativelanguage.googleapis.com"
                                + "/v1beta/models/" + model + ":generateContent";
                        HttpResult r = http("POST", url, apiKey, payload);
                        if (r.code >= 200 && r.code < 300) {
                            TtsAudio audio = parseTtsAudio(r.body);
                            if (audio != null) {
                                NovaStore.prefs(this).edit()
                                        .putString(NovaStore.KEY_TTS_MODEL, model)
                                        .apply();
                                return audio;
                            }
                            return null;
                        }
                        if (r.code == 400 && includeStyle) {
                            includeStyle = false;
                            continue;
                        }
                        if (isVoiceProblem(r)) break;
                        if (isModelProblem(r)) {
                            voice = null;
                            break;
                        }
                        return null; // key/quota/server: phone fallback
                    } catch (Exception e) {
                        return null;
                    }
                }
                if (voice == null) break;
            }
        }
        return null;
    }

    private boolean playPcm(byte[] pcm, int sampleRate, int gen) {
        AudioTrack track = null;
        try {
            int minBuffer = AudioTrack.getMinBufferSize(sampleRate,
                    AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT);
            int bufferSize = Math.max(minBuffer, sampleRate);
            track = new AudioTrack.Builder()
                    .setAudioAttributes(speechAttributes())
                    .setAudioFormat(new AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(sampleRate)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build())
                    .setBufferSizeInBytes(bufferSize)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build();
            audioTrack = track;
            track.play();
            int offset = 0;
            while (offset < pcm.length) {
                if (gen != speakGen) return false;
                int len = Math.min(8192, pcm.length - offset);
                int written = track.write(pcm, offset, len);
                if (written < 0) return false;
                offset += written;
            }
            int totalFrames = pcm.length / 2;
            long deadline = System.currentTimeMillis()
                    + (long) ((totalFrames * 1000L / Math.max(1, sampleRate)) + 1500);
            while (gen == speakGen
                    && track.getPlaybackHeadPosition() < totalFrames
                    && System.currentTimeMillis() < deadline) {
                Thread.sleep(40);
            }
            return gen == speakGen;
        } catch (Exception e) {
            return false;
        } finally {
            if (audioTrack == track) audioTrack = null;
            if (track != null) {
                try { track.stop(); } catch (Exception ignored) { }
                try { track.release(); } catch (Exception ignored) { }
            }
        }
    }

    private void naturalSpeak(String text, String[] profile, float rate,
                              String languageCode, String apiKey, int gen) {
        List<String> chunks = chunkForSpeech(text);
        for (int i = 0; i < chunks.size(); i++) {
            if (gen != speakGen) return;
            TtsAudio audio = synthesizeChunk(chunks.get(i), profile, rate,
                    languageCode, apiKey, gen);
            if (gen != speakGen) return;
            if (audio == null) {
                event("info", "Natural voice is not available right now. "
                        + "Using phone voice fallback.");
                StringBuilder rest = new StringBuilder();
                for (int j = i; j < chunks.size(); j++) {
                    if (rest.length() > 0) rest.append(' ');
                    rest.append(chunks.get(j));
                }
                phoneSpeakInternal(rest.toString(), profile[2], rate, languageCode);
                return;
            }
            if (!playPcm(audio.pcm, audio.sampleRate, gen)) return;
        }
        if (gen == speakGen) {
            js("window.__nova && window.__nova.onSpeakingState(false)");
        }
    }

    // ------------------------------------------------------ speech input

    private static String recogLocale(String lang) {
        if (lang == null) return "kn-IN";
        switch (lang) {
            case "kn": case "kannada": return "kn-IN";
            case "en": case "english": return "en-IN";
            case "hi": case "hindi": return "hi-IN";
            case "te": case "telugu": return "te-IN";
            case "ta": case "tamil": return "ta-IN";
            case "ml": case "malayalam": return "ml-IN";
            default: return "kn-IN";
        }
    }

    private void startListeningInternal(String lang) {
        mainHandler.post(() -> {
            if (!granted(Manifest.permission.RECORD_AUDIO)) {
                pendingLang = lang;
                requestPermissions(
                        new String[]{Manifest.permission.RECORD_AUDIO}, REQ_MIC);
                return;
            }
            if (!SpeechRecognizer.isRecognitionAvailable(this)) {
                js("window.__nova && window.__nova.onSpeechError('unavailable',"
                        + q("Speech recognition is not available on this phone. "
                        + "Type the caller's words instead.") + ")");
                return;
            }
            stopSpeakingInternal(false);
            if (recognizer == null) {
                recognizer = SpeechRecognizer.createSpeechRecognizer(this);
                recognizer.setRecognitionListener(new RecognitionListener() {
                    @Override public void onReadyForSpeech(Bundle params) {
                        listening = true;
                        js("window.__nova && window.__nova.onListeningState(true)");
                    }
                    @Override public void onBeginningOfSpeech() { }
                    @Override public void onRmsChanged(float rmsdB) {
                        js("window.__nova && window.__nova.onSpeechLevel(" + rmsdB + ")");
                    }
                    @Override public void onBufferReceived(byte[] buffer) { }
                    @Override public void onEndOfSpeech() {
                        listening = false;
                        js("window.__nova && window.__nova.onListeningState(false)");
                    }
                    @Override public void onError(int error) {
                        listening = false;
                        String code;
                        String message;
                        switch (error) {
                            case SpeechRecognizer.ERROR_NO_MATCH:
                            case SpeechRecognizer.ERROR_SPEECH_TIMEOUT:
                                code = "nomatch";
                                message = "Could not hear clearly. Tap mic and speak again.";
                                break;
                            case SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS:
                                code = "permission";
                                message = "Microphone permission is off. Allow it in phone Settings.";
                                break;
                            case SpeechRecognizer.ERROR_NETWORK:
                            case SpeechRecognizer.ERROR_NETWORK_TIMEOUT:
                                code = "network";
                                message = "Voice recognition needs internet. Type instead.";
                                break;
                            case SpeechRecognizer.ERROR_RECOGNIZER_BUSY:
                                code = "busy";
                                message = "Mic is busy. Wait a second and tap again.";
                                break;
                            default:
                                code = "error";
                                message = "Voice input stopped. Tap mic to try again.";
                                break;
                        }
                        js("window.__nova && window.__nova.onListeningState(false)");
                        js("window.__nova && window.__nova.onSpeechError("
                                + q(code) + "," + q(message) + ")");
                    }
                    @Override public void onResults(Bundle results) {
                        listening = false;
                        ArrayList<String> matches = results.getStringArrayList(
                                SpeechRecognizer.RESULTS_RECOGNITION);
                        String text = matches != null && !matches.isEmpty()
                                ? matches.get(0) : "";
                        js("window.__nova && window.__nova.onListeningState(false)");
                        if (text == null || text.trim().isEmpty()) {
                            js("window.__nova && window.__nova.onSpeechError('nomatch',"
                                    + q("Could not hear clearly. Tap mic and speak again.")
                                    + ")");
                        } else {
                            js("window.__nova && window.__nova.onSpeechFinal("
                                    + q(text.trim()) + ")");
                        }
                    }
                    @Override public void onPartialResults(Bundle partialResults) {
                        ArrayList<String> matches = partialResults.getStringArrayList(
                                SpeechRecognizer.RESULTS_RECOGNITION);
                        if (matches != null && !matches.isEmpty()
                                && matches.get(0) != null) {
                            js("window.__nova && window.__nova.onSpeechPartial("
                                    + q(matches.get(0)) + ")");
                        }
                    }
                    @Override public void onEvent(int eventType, Bundle params) { }
                });
            }
            Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                    RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            intent.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
            intent.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3);
            intent.putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, getPackageName());
            String locale = recogLocale(lang);
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, locale);
            if (lang == null || "auto".equals(lang)) {
                ArrayList<String> extra = new ArrayList<>();
                extra.add("en-IN");
                extra.add("hi-IN");
                intent.putExtra(
                        "android.speech.extra.EXTRA_ADDITIONAL_LANGUAGES", extra);
                intent.putExtra(RecognizerIntent.EXTRA_ENABLE_LANGUAGE_DETECTION, true);
                intent.putExtra(RecognizerIntent.EXTRA_ENABLE_LANGUAGE_SWITCH, true);
                ArrayList<String> allowed = new ArrayList<>();
                allowed.add("kn-IN");
                allowed.add("en-IN");
                allowed.add("hi-IN");
                intent.putExtra(
                        RecognizerIntent.EXTRA_LANGUAGE_DETECTION_ALLOWED_LANGUAGES,
                        allowed);
                intent.putExtra(
                        RecognizerIntent.EXTRA_LANGUAGE_SWITCH_ALLOWED_LANGUAGES,
                        allowed);
            }
            try {
                recognizer.cancel();
                recognizer.startListening(intent);
                listening = true;
                js("window.__nova && window.__nova.onListeningState(true)");
            } catch (Exception e) {
                listening = false;
                js("window.__nova && window.__nova.onListeningState(false)");
                js("window.__nova && window.__nova.onSpeechError('error',"
                        + q("Voice input could not start. Tap mic to try again.") + ")");
            }
        });
    }

    // ------------------------------------------------------------- Gemini

    private static class HttpResult {
        int code;
        String body;
        HttpResult(int code, String body) { this.code = code; this.body = body; }
    }

    private HttpResult http(String method, String url, String apiKey, String jsonBody)
            throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        conn.setRequestMethod(method);
        conn.setConnectTimeout(20000);
        conn.setReadTimeout(45000);
        conn.setRequestProperty("x-goog-api-key", apiKey);
        conn.setRequestProperty("Accept", "application/json");
        if (jsonBody != null) {
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            try (OutputStream os = conn.getOutputStream()) {
                os.write(jsonBody.getBytes(StandardCharsets.UTF_8));
            }
        }
        int code = conn.getResponseCode();
        InputStream in = code >= 200 && code < 300
                ? conn.getInputStream() : conn.getErrorStream();
        StringBuilder sb = new StringBuilder();
        if (in != null) {
            try (BufferedReader br = new BufferedReader(
                    new InputStreamReader(in, StandardCharsets.UTF_8))) {
                String line;
                while ((line = br.readLine()) != null) sb.append(line);
            }
        }
        conn.disconnect();
        return new HttpResult(code, sb.toString());
    }

    private static String normalizeModel(String model) {
        if (model == null) return DEFAULT_MODEL;
        String m = model.trim();
        if (m.startsWith("models/")) m = m.substring("models/".length()).trim();
        if (m.isEmpty()) return DEFAULT_MODEL;
        for (String retired : RETIRED_MODELS) {
            if (retired.equalsIgnoreCase(m)) return DEFAULT_MODEL;
        }
        return m;
    }

    private String storedModel() {
        String raw = NovaStore.prefs(this)
                .getString(NovaStore.KEY_MODEL, DEFAULT_MODEL);
        String m = normalizeModel(raw);
        if (!m.equals(raw)) {
            NovaStore.prefs(this).edit().putString(NovaStore.KEY_MODEL, m).apply();
        }
        return m;
    }

    private List<String> modelCandidates() {
        List<String> models = new ArrayList<>();
        models.add(storedModel());
        for (String f : FALLBACK_MODELS) {
            if (!models.contains(f)) models.add(f);
        }
        return models;
    }

    private static boolean isModelProblem(HttpResult r) {
        if (r == null) return false;
        if (r.code == 404) return true;
        if (r.code != 400 && r.code != 403) return false;
        String body = r.body == null ? "" : r.body.toLowerCase(Locale.ROOT);
        if (!body.contains("model")) return false;
        return body.contains("not found") || body.contains("not available")
                || body.contains("not supported") || body.contains("unsupported")
                || body.contains("deprecated") || body.contains("shut down")
                || body.contains("retired") || body.contains("no longer available");
    }

    private static boolean isVoiceProblem(HttpResult r) {
        if (r == null || r.code != 400) return false;
        String body = r.body == null ? "" : r.body.toLowerCase(Locale.ROOT);
        return body.contains("voicename") || body.contains("voice name")
                || body.contains("prebuiltvoice") || body.contains("unknown voice")
                || body.contains("invalid voice");
    }

    private String discoverBestModel(String apiKey, List<String> alreadyTried) {
        try {
            HttpResult r = http("GET",
                    "https://generativelanguage.googleapis.com/v1beta/models?pageSize=100",
                    apiKey, null);
            if (r.code < 200 || r.code >= 300 || r.body == null) return null;
            JSONArray models = new JSONObject(r.body).optJSONArray("models");
            if (models == null) return null;
            String best = null;
            int bestScore = -1;
            for (int i = 0; i < models.length(); i++) {
                JSONObject entry = models.optJSONObject(i);
                if (entry == null) continue;
                String name = normalizeModel(entry.optString("name", ""));
                if (alreadyTried.contains(name)) continue;
                boolean retired = false;
                for (String old : RETIRED_MODELS) {
                    if (old.equalsIgnoreCase(name)) retired = true;
                }
                if (retired) continue;
                JSONArray methods = entry.optJSONArray("supportedGenerationMethods");
                boolean canGenerate = false;
                if (methods != null) {
                    for (int j = 0; j < methods.length(); j++) {
                        if ("generateContent".equals(methods.optString(j))) {
                            canGenerate = true;
                        }
                    }
                }
                if (!canGenerate) continue;
                String n = name.toLowerCase(Locale.ROOT);
                if (n.contains("image") || n.contains("tts") || n.contains("live")
                        || n.contains("embedding") || n.contains("embed")
                        || n.contains("preview") || n.contains("experimental")
                        || n.contains("audio") || n.contains("-exp")) {
                    continue;
                }
                int score;
                if (n.contains("flash-latest")) score = 100;
                else if (n.contains("flash-lite")) score = 80;
                else if (n.contains("hydrogen")) score = 70;
                else if (n.contains("flash")) score = 60;
                else if (n.contains("pro")) score = 20;
                else score = 10;
                if (score > bestScore) {
                    bestScore = score;
                    best = name;
                }
            }
            return best;
        } catch (Exception e) {
            return null;
        }
    }

    private void askGeminiInternal(String payloadJson) {
        final String apiKey = NovaStore.apiKey(this);
        if (apiKey.isEmpty()) {
            js("window.__nova && window.__nova.onGeminiResult(false,"
                    + q("No API key saved yet. Paste your Gemini key in "
                    + "Settings and tap Save first.") + ",401)");
            return;
        }
        if (!hasNetwork()) {
            js("window.__nova && window.__nova.onGeminiResult(false,"
                    + q("No internet connection. Check Wi-Fi / mobile data.")
                    + ",0)");
            return;
        }
        io.execute(() -> {
            List<String> tried = new ArrayList<>();
            int lastCode = 0;
            for (String model : modelCandidates()) {
                tried.add(model);
                try {
                    String url = "https://generativelanguage.googleapis.com"
                            + "/v1beta/models/" + model + ":generateContent";
                    HttpResult r = http("POST", url, apiKey, payloadJson);
                    lastCode = r.code;
                    if (r.code >= 200 && r.code < 300) {
                        NovaStore.prefs(this).edit()
                                .putString(NovaStore.KEY_MODEL, model).apply();
                        js("window.__nova && window.__nova.onGeminiResult(true,"
                                + q(r.body) + "," + r.code + ")");
                        return;
                    }
                    if (!isModelProblem(r)) break;
                } catch (SocketTimeoutException e) {
                    js("window.__nova && window.__nova.onGeminiResult(false,'timeout',0)");
                    return;
                } catch (Exception e) {
                    js("window.__nova && window.__nova.onGeminiResult(false,'network',0)");
                    return;
                }
            }
            String discovered = discoverBestModel(apiKey, tried);
            if (discovered != null) {
                try {
                    String url = "https://generativelanguage.googleapis.com"
                            + "/v1beta/models/" + discovered + ":generateContent";
                    HttpResult r = http("POST", url, apiKey, payloadJson);
                    if (r.code >= 200 && r.code < 300) {
                        NovaStore.prefs(this).edit()
                                .putString(NovaStore.KEY_MODEL, discovered).apply();
                        js("window.__nova && window.__nova.onGeminiResult(true,"
                                + q(r.body) + "," + r.code + ")");
                        return;
                    }
                    lastCode = r.code;
                } catch (Exception ignored) { }
            }
            js("window.__nova && window.__nova.onGeminiResult(false,"
                    + q("Gemini request failed (code " + lastCode + "). "
                    + "Check your key and quota in Settings.") + ","
                    + lastCode + ")");
        });
    }

    private void testKeyInternal() {
        final String apiKey = NovaStore.apiKey(this);
        if (apiKey.isEmpty()) {
            event("error", "No key saved yet. Paste your Gemini key and tap Save.");
            return;
        }
        if (!hasNetwork()) {
            event("error", "No internet connection.");
            return;
        }
        event("info", "Testing key...");
        io.execute(() -> {
            List<String> tried = new ArrayList<>();
            int lastCode = 0;
            String payload = "{\"contents\":[{\"role\":\"user\",\"parts\":"
                    + "[{\"text\":\"Reply with OK\"}]}],\"generationConfig\":"
                    + "{\"maxOutputTokens\":8}}";
            for (String model : modelCandidates()) {
                tried.add(model);
                try {
                    String url = "https://generativelanguage.googleapis.com"
                            + "/v1beta/models/" + model + ":generateContent";
                    HttpResult r = http("POST", url, apiKey, payload);
                    lastCode = r.code;
                    if (r.code >= 200 && r.code < 300) {
                        NovaStore.prefs(this).edit()
                                .putString(NovaStore.KEY_MODEL, model).apply();
                        event("info", "Key is working. Model: " + model);
                        js("window.__nova && window.__nova.refresh()");
                        return;
                    }
                    if (!isModelProblem(r)) break;
                } catch (Exception e) {
                    event("error", "Network error while testing key.");
                    return;
                }
            }
            String discovered = discoverBestModel(apiKey, tried);
            if (discovered != null) {
                NovaStore.prefs(this).edit()
                        .putString(NovaStore.KEY_MODEL, discovered).apply();
                event("info", "Key is working. Model set to " + discovered
                        + " - tap Test key again to confirm.");
                js("window.__nova && window.__nova.refresh()");
                return;
            }
            event("error", "This key was not accepted (code " + lastCode
                    + "). Check you pasted the full Gemini API key.");
        });
    }

    // ------------------------------------------------------ dial / remind

    private void openDialer(String number) {
        if (number == null || NovaLogic.digitsOnly(number).length() < 3) {
            event("error", "Enter a valid phone number first.");
            return;
        }
        try {
            Intent dial = new Intent(Intent.ACTION_DIAL,
                    Uri.parse("tel:" + Uri.encode(number.trim())));
            startActivity(dial);
        } catch (Exception e) {
            event("error", "Dialer could not be opened on this phone.");
        }
    }

    private void addReminderInternal(String title, String number, int delayMinutes) {
        try {
            long id = System.currentTimeMillis();
            long at = id + Math.max(1, delayMinutes) * 60 * 1000L;
            JSONObject entry = new JSONObject();
            entry.put("id", id);
            entry.put("title", title == null ? "Callback" : title);
            entry.put("number", number == null ? "" : number);
            entry.put("time", at);
            NovaStore.addReminder(this, entry);
            Intent intent = new Intent(this, NotificationActionReceiver.class);
            intent.setAction(NovaNotifier.ACTION_REMINDER);
            intent.putExtra("title", entry.optString("title")
                    + (number == null || number.isEmpty() ? "" : " - " + number));
            PendingIntent pi = PendingIntent.getBroadcast(this,
                    (int) (id % 100000), intent,
                    PendingIntent.FLAG_UPDATE_CURRENT
                            | PendingIntent.FLAG_IMMUTABLE);
            AlarmManager am = (AlarmManager) getSystemService(Context.ALARM_SERVICE);
            if (am != null) am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
            event("info", "Callback reminder set.");
            js("window.__nova && window.__nova.refresh()");
        } catch (Exception e) {
            event("error", "Reminder could not be set.");
        }
    }

    // ------------------------------------------------------------- bridge

    public class Bridge {

        @JavascriptInterface
        public String getState() {
            return stateJson();
        }

        @JavascriptInterface
        public void saveSettings(String json) {
            try {
                NovaStore.saveSettingsJson(MainActivity.this, new JSONObject(json));
            } catch (Exception ignored) { }
        }

        @JavascriptInterface
        public void saveKey(String key) {
            String clean = key == null ? "" : key.trim();
            NovaStore.prefs(MainActivity.this).edit()
                    .putString(NovaStore.KEY_API, clean).apply();
            event("info", clean.isEmpty() ? "Key cleared."
                    : "Key saved on this phone only.");
            js("window.__nova && window.__nova.refresh()");
        }

        @JavascriptInterface
        public void clearKey() {
            NovaStore.prefs(MainActivity.this).edit()
                    .remove(NovaStore.KEY_API).apply();
            event("info", "Gemini key removed from this phone.");
            js("window.__nova && window.__nova.refresh()");
        }

        @JavascriptInterface
        public void testKey() {
            testKeyInternal();
        }

        @JavascriptInterface
        public void askGemini(String payloadJson) {
            askGeminiInternal(payloadJson);
        }

        @JavascriptInterface
        public void speak(String text, String voiceId, float rate, String langCode) {
            speakInternal(text, voiceId, rate, langCode);
        }

        @JavascriptInterface
        public void stopSpeaking() {
            stopSpeakingInternal(true);
        }

        @JavascriptInterface
        public void startListening(String lang) {
            startListeningInternal(lang == null ? "auto" : lang);
        }

        @JavascriptInterface
        public void stopListening() {
            mainHandler.post(() -> {
                if (recognizer != null) {
                    try { recognizer.stopListening(); } catch (Exception ignored) { }
                }
                listening = false;
                js("window.__nova && window.__nova.onListeningState(false)");
            });
        }

        @JavascriptInterface
        public void requestPermission(String name) {
            mainHandler.post(() -> requestPermissionByName(name));
        }

        @JavascriptInterface
        public void requestScreeningRole() {
            mainHandler.post(() -> MainActivity.this.requestScreeningRole());
        }

        @JavascriptInterface
        public void openAppSettings() {
            try {
                Intent intent = new Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:" + getPackageName()));
                startActivity(intent);
            } catch (Exception ignored) { }
        }

        @JavascriptInterface
        public void openDialer(String number) {
            mainHandler.post(() -> MainActivity.this.openDialer(number));
        }

        @JavascriptInterface
        public void sendAiMessage(String number) {
            io.execute(() -> {
                String error = NovaSms.sendAiMessage(MainActivity.this, number);
                if (error == null) {
                    NovaStore.markAutoSmsSent(MainActivity.this, number);
                    try {
                        JSONObject entry = new JSONObject();
                        entry.put("number", number);
                        entry.put("name",
                                NovaContacts.lookupName(MainActivity.this, number));
                        entry.put("known", false);
                        entry.put("category", "unknown");
                        entry.put("reason", "AI message sent from app.");
                        entry.put("source", "ai_message");
                        entry.put("status", "AI message sent");
                        NovaStore.addCall(MainActivity.this, entry);
                    } catch (Exception ignored) { }
                    event("info", "AI message sent to " + number);
                } else {
                    event("error", error);
                }
                js("window.__nova && window.__nova.refresh()");
            });
        }

        @JavascriptInterface
        public void saveSummary(String json) {
            try {
                JSONObject entry = new JSONObject(json);
                if (!entry.has("id")) entry.put("id", System.currentTimeMillis());
                if (!entry.has("time")) entry.put("time", System.currentTimeMillis());
                NovaStore.addSummary(MainActivity.this, entry);
                NovaNotifier.notifySimple(MainActivity.this,
                        "NOVA call summary ready",
                        entry.optString("caller", "Caller") + " - "
                                + entry.optString("type", "Call") + ". "
                                + entry.optString("summary", ""),
                        "history");
            } catch (Exception ignored) { }
            js("window.__nova && window.__nova.refresh()");
        }

        @JavascriptInterface
        public void deleteSummary(String id) {
            try {
                NovaStore.deleteSummary(MainActivity.this, Long.parseLong(id));
            } catch (Exception ignored) { }
            js("window.__nova && window.__nova.refresh()");
        }

        @JavascriptInterface
        public void addReminder(String title, String number, int delayMinutes) {
            addReminderInternal(title, number, delayMinutes);
        }

        @JavascriptInterface
        public void deleteReminder(String id) {
            try {
                NovaStore.deleteReminder(MainActivity.this, Long.parseLong(id));
            } catch (Exception ignored) { }
            js("window.__nova && window.__nova.refresh()");
        }

        @JavascriptInterface
        public void clearCalls() {
            NovaStore.clearCalls(MainActivity.this);
            event("info", "Call list cleared from this phone.");
            js("window.__nova && window.__nova.refresh()");
        }

        @JavascriptInterface
        public void deleteAllData() {
            NovaStore.deleteAll(MainActivity.this);
            event("info", "All NOVA AI CALL data deleted from this phone, "
                    + "including the saved Gemini key.");
            js("window.__nova && window.__nova.refresh()");
        }
    }
}
