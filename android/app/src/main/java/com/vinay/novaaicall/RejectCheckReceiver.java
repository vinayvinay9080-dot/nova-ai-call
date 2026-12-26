package com.vinay.novaaicall;

import android.Manifest;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.provider.CallLog;

import org.json.JSONObject;

/**
 * Runs a few seconds after an unanswered incoming call ends, for
 * NOVA AI CALL (Built by Vinay). Checks the call log to tell "rejected"
 * apart from "missed" where permitted, logs the call, and then either:
 *  - sends the AI message SMS automatically (only if Vinay enabled
 *    auto-message AND granted SMS permission, with a 10-minute dedupe), or
 *  - posts a notification offering "Send AI message" / "Call back".
 */
public class RejectCheckReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        try {
            if (!NovaStore.assistantOn(context)
                    || !NovaStore.handleOnReject(context)) {
                return;
            }
            String number = intent == null ? ""
                    : intent.getStringExtra("number");
            if (number == null) number = "";
            long ringTime = intent == null ? 0
                    : intent.getLongExtra("ring_time", 0);

            String status = callLogStatus(context, number, ringTime);
            String contactName = NovaContacts.lookupName(context, number);
            boolean known = !contactName.isEmpty();

            if ("unknown".equals(NovaStore.rejectScope(context)) && known) {
                return; // user chose: unknown callers only
            }

            int recent = NovaStore.recentCallCount(
                    context, number, 60 * 60 * 1000L);
            NovaLogic.Classification c =
                    NovaLogic.classify(number, contactName, recent);

            String who = known ? contactName
                    : (number.isEmpty() ? "Withheld number" : number);
            String verb = "rejected".equals(status) ? "You rejected"
                    : "missed".equals(status) ? "Missed call from"
                    : "Unanswered call from";

            boolean autoSent = false;
            String autoError = null;
            if (NovaStore.autoMessageOnReject(context)
                    && !number.isEmpty()
                    && !NovaStore.autoSmsRecentlySent(context, number)) {
                autoError = NovaSms.sendAiMessage(context, number);
                if (autoError == null) {
                    autoSent = true;
                    NovaStore.markAutoSmsSent(context, number);
                }
            }

            try {
                JSONObject entry = new JSONObject();
                entry.put("number", number);
                entry.put("name", contactName);
                entry.put("known", known);
                entry.put("category", c.category);
                entry.put("suspectedSpam", c.suspectedSpam);
                entry.put("urgent", c.urgentSuspected);
                entry.put("reason", c.reason);
                entry.put("source", "reject");
                entry.put("status", autoSent
                        ? status + " - AI message sent" : status);
                NovaStore.addCall(context, entry);
            } catch (Exception ignored) { }

            if (autoSent) {
                NovaNotifier.notifySimple(context,
                        "NOVA sent AI message to " + who,
                        verb + " " + who + ". The AI assistant message was "
                                + "sent by SMS asking name, reason and urgency.",
                        "calls");
            } else {
                String body = verb + " " + who + " (" + c.category + "). "
                        + (autoError != null
                                ? "Auto AI message could not be sent: " + autoError + " "
                                : "")
                        + "Send the AI message or call back?";
                NovaNotifier.notifyCall(context,
                        "NOVA: " + verb.toLowerCase() + " " + who,
                        body, number, "calls");
            }
        } catch (Exception ignored) {
            // Never crash on a background broadcast.
        }
    }

    /** "rejected" / "missed" / "unanswered" from the call log, if permitted. */
    private String callLogStatus(Context context, String number, long ringTime) {
        if (context.checkSelfPermission(Manifest.permission.READ_CALL_LOG)
                != PackageManager.PERMISSION_GRANTED) {
            return "unanswered";
        }
        Cursor cursor = null;
        try {
            cursor = context.getContentResolver().query(
                    CallLog.Calls.CONTENT_URI,
                    new String[]{CallLog.Calls.NUMBER, CallLog.Calls.TYPE,
                            CallLog.Calls.DATE},
                    null, null, CallLog.Calls.DATE + " DESC");
            if (cursor != null) {
                int checked = 0;
                while (cursor.moveToNext() && checked < 10) {
                    checked++;
                    String n = cursor.getString(0);
                    int type = cursor.getInt(1);
                    long date = cursor.getLong(2);
                    if (ringTime > 0 && Math.abs(date - ringTime) > 3 * 60 * 1000L) {
                        continue;
                    }
                    if (!number.isEmpty() && !NovaLogic.sameNumber(number, n)) {
                        continue;
                    }
                    if (type == CallLog.Calls.REJECTED_TYPE) return "rejected";
                    if (type == CallLog.Calls.MISSED_TYPE) return "missed";
                    if (type == CallLog.Calls.INCOMING_TYPE) return "unanswered";
                }
            }
        } catch (Exception ignored) { }
        finally {
            if (cursor != null) cursor.close();
        }
        return "unanswered";
    }
}
