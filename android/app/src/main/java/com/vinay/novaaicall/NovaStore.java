package com.vinay.novaaicall;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Local-only storage for NOVA AI CALL (Built by Vinay).
 * Everything stays in this app's private SharedPreferences on the phone.
 * The Gemini API key is stored here too and is never returned to the web UI,
 * never logged and never included in any export.
 */
public final class NovaStore {

    public static final String PREFS = "nova_ai_call_private";

    public static final String KEY_API = "gemini_api_key";
    public static final String KEY_MODEL = "gemini_model";
    public static final String KEY_TTS_MODEL = "gemini_tts_model";

    private NovaStore() { }

    public static SharedPreferences prefs(Context ctx) {
        return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    // ------------------------------------------------------------ settings

    public static boolean assistantOn(Context ctx) {
        return prefs(ctx).getBoolean("assistant_on", true);
    }

    public static boolean silenceSpam(Context ctx) {
        return prefs(ctx).getBoolean("silence_spam", true);
    }

    public static boolean handleOnReject(Context ctx) {
        return prefs(ctx).getBoolean("handle_on_reject", true);
    }

    /** "any" (default: unknown + rejected) or "unknown" only. */
    public static String rejectScope(Context ctx) {
        return prefs(ctx).getString("reject_scope", "any");
    }

    public static boolean autoMessageOnReject(Context ctx) {
        // Default OFF: SMS is only sent automatically after Vinay enables it
        // AND grants the SMS permission.
        return prefs(ctx).getBoolean("auto_message_on_reject", false);
    }

    public static String ownerName(Context ctx) {
        return prefs(ctx).getString("owner_name", "Vinay");
    }

    public static String messageTemplate(Context ctx) {
        String t = prefs(ctx).getString("message_template", "");
        return t == null || t.trim().isEmpty() ? NovaLogic.defaultTemplate() : t;
    }

    public static String apiKey(Context ctx) {
        String k = prefs(ctx).getString(KEY_API, "");
        return k == null ? "" : k.trim();
    }

    public static boolean hasApiKey(Context ctx) {
        return !apiKey(ctx).isEmpty();
    }

    /** Settings for the web UI. The API key value is deliberately excluded. */
    public static JSONObject settingsJson(Context ctx) {
        SharedPreferences p = prefs(ctx);
        JSONObject o = new JSONObject();
        try {
            o.put("assistantOn", p.getBoolean("assistant_on", true));
            o.put("silenceSpam", p.getBoolean("silence_spam", true));
            o.put("handleOnReject", p.getBoolean("handle_on_reject", true));
            o.put("rejectScope", p.getString("reject_scope", "any"));
            o.put("autoMessageOnReject", p.getBoolean("auto_message_on_reject", false));
            o.put("ownerName", p.getString("owner_name", "Vinay"));
            o.put("messageTemplate", messageTemplate(ctx));
            o.put("deliveryInstructions", p.getString("delivery_instructions", ""));
            o.put("personality", p.getString("personality", "Friendly"));
            o.put("customInstructions", p.getString("custom_instructions", ""));
            o.put("language", p.getString("language", "auto"));
            o.put("voiceId", p.getString("voice_id", "f_natural"));
            o.put("voiceSpeed", (double) p.getFloat("voice_speed", 1.0f));
            o.put("theme", p.getString("theme", "dark"));
            o.put("model", p.getString(KEY_MODEL, "gemini-flash-latest"));
            o.put("hasKey", hasApiKey(ctx));
        } catch (Exception ignored) { }
        return o;
    }

    public static void saveSettingsJson(Context ctx, JSONObject o) {
        if (o == null) return;
        SharedPreferences.Editor e = prefs(ctx).edit();
        if (o.has("assistantOn")) e.putBoolean("assistant_on", o.optBoolean("assistantOn", true));
        if (o.has("silenceSpam")) e.putBoolean("silence_spam", o.optBoolean("silenceSpam", true));
        if (o.has("handleOnReject")) e.putBoolean("handle_on_reject", o.optBoolean("handleOnReject", true));
        if (o.has("rejectScope")) e.putString("reject_scope", o.optString("rejectScope", "any"));
        if (o.has("autoMessageOnReject")) {
            e.putBoolean("auto_message_on_reject", o.optBoolean("autoMessageOnReject", false));
        }
        if (o.has("ownerName")) e.putString("owner_name", o.optString("ownerName", "Vinay"));
        if (o.has("messageTemplate")) e.putString("message_template", o.optString("messageTemplate", ""));
        if (o.has("deliveryInstructions")) {
            e.putString("delivery_instructions", o.optString("deliveryInstructions", ""));
        }
        if (o.has("personality")) e.putString("personality", o.optString("personality", "Friendly"));
        if (o.has("customInstructions")) {
            e.putString("custom_instructions", o.optString("customInstructions", ""));
        }
        if (o.has("language")) e.putString("language", o.optString("language", "auto"));
        if (o.has("voiceId")) e.putString("voice_id", o.optString("voiceId", "f_natural"));
        if (o.has("voiceSpeed")) e.putFloat("voice_speed", (float) o.optDouble("voiceSpeed", 1.0));
        if (o.has("theme")) e.putString("theme", o.optString("theme", "dark"));
        if (o.has("model")) e.putString(KEY_MODEL, o.optString("model", "gemini-flash-latest"));
        e.apply();
    }

    // --------------------------------------------------------- collections

    private static JSONArray readArray(Context ctx, String key) {
        try {
            String raw = prefs(ctx).getString(key, "[]");
            return new JSONArray(raw == null ? "[]" : raw);
        } catch (Exception e) {
            return new JSONArray();
        }
    }

    private static void writeArray(Context ctx, String key, JSONArray arr) {
        prefs(ctx).edit().putString(key, arr.toString()).apply();
    }

    public static JSONArray calls(Context ctx) {
        return readArray(ctx, "calls");
    }

    public static synchronized JSONObject addCall(Context ctx, JSONObject entry) {
        JSONArray arr = calls(ctx);
        try {
            if (!entry.has("id")) entry.put("id", System.currentTimeMillis());
            if (!entry.has("time")) entry.put("time", System.currentTimeMillis());
        } catch (Exception ignored) { }
        JSONArray out = new JSONArray();
        out.put(entry);
        for (int i = 0; i < arr.length() && out.length() < 200; i++) {
            out.put(arr.optJSONObject(i));
        }
        writeArray(ctx, "calls", out);
        return entry;
    }

    public static int recentCallCount(Context ctx, String number, long windowMs) {
        JSONArray arr = calls(ctx);
        long now = System.currentTimeMillis();
        int count = 0;
        for (int i = 0; i < arr.length(); i++) {
            JSONObject c = arr.optJSONObject(i);
            if (c == null) continue;
            if (now - c.optLong("time", 0) <= windowMs
                    && NovaLogic.sameNumber(number, c.optString("number", ""))) {
                count++;
            }
        }
        return count;
    }

    public static JSONArray summaries(Context ctx) {
        return readArray(ctx, "summaries");
    }

    public static synchronized void addSummary(Context ctx, JSONObject entry) {
        JSONArray arr = summaries(ctx);
        JSONArray out = new JSONArray();
        out.put(entry);
        for (int i = 0; i < arr.length() && out.length() < 200; i++) {
            out.put(arr.optJSONObject(i));
        }
        writeArray(ctx, "summaries", out);
    }

    public static synchronized void deleteSummary(Context ctx, long id) {
        JSONArray arr = summaries(ctx);
        JSONArray out = new JSONArray();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject s = arr.optJSONObject(i);
            if (s != null && s.optLong("id", -1) != id) out.put(s);
        }
        writeArray(ctx, "summaries", out);
    }

    public static JSONArray reminders(Context ctx) {
        return readArray(ctx, "reminders");
    }

    public static synchronized JSONObject addReminder(Context ctx, JSONObject entry) {
        JSONArray arr = reminders(ctx);
        JSONArray out = new JSONArray();
        out.put(entry);
        for (int i = 0; i < arr.length(); i++) out.put(arr.optJSONObject(i));
        writeArray(ctx, "reminders", out);
        return entry;
    }

    public static synchronized void deleteReminder(Context ctx, long id) {
        JSONArray arr = reminders(ctx);
        JSONArray out = new JSONArray();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject r = arr.optJSONObject(i);
            if (r != null && r.optLong("id", -1) != id) out.put(r);
        }
        writeArray(ctx, "reminders", out);
    }

    public static void clearCalls(Context ctx) {
        writeArray(ctx, "calls", new JSONArray());
    }

    public static void deleteAll(Context ctx) {
        prefs(ctx).edit().clear().apply();
    }

    // ---------------------------------------------------- ringing / dedupe

    public static void setRinging(Context ctx, String number, long time) {
        prefs(ctx).edit()
                .putString("ringing_number", number == null ? "" : number)
                .putLong("ringing_time", time)
                .putBoolean("ringing_answered", false)
                .apply();
    }

    public static void markAnswered(Context ctx) {
        prefs(ctx).edit().putBoolean("ringing_answered", true).apply();
    }

    public static String ringingNumber(Context ctx) {
        return prefs(ctx).getString("ringing_number", "");
    }

    public static long ringingTime(Context ctx) {
        return prefs(ctx).getLong("ringing_time", 0);
    }

    public static boolean ringingAnswered(Context ctx) {
        return prefs(ctx).getBoolean("ringing_answered", false);
    }

    public static void clearRinging(Context ctx) {
        prefs(ctx).edit()
                .remove("ringing_number")
                .remove("ringing_time")
                .remove("ringing_answered")
                .apply();
    }

    /** True if an auto AI message was already sent to this number recently. */
    public static boolean autoSmsRecentlySent(Context ctx, String number) {
        String key = "auto_sms_" + NovaLogic.last10(number);
        long last = prefs(ctx).getLong(key, 0);
        return System.currentTimeMillis() - last < 10 * 60 * 1000L;
    }

    public static void markAutoSmsSent(Context ctx, String number) {
        String key = "auto_sms_" + NovaLogic.last10(number);
        prefs(ctx).edit().putLong(key, System.currentTimeMillis()).apply();
    }
}
