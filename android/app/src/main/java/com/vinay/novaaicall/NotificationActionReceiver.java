package com.vinay.novaaicall;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.widget.Toast;

import org.json.JSONObject;

/** Notification button actions + reminder alarms for NOVA AI CALL. */
public class NotificationActionReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || intent.getAction() == null) return;
        String action = intent.getAction();
        String number = intent.getStringExtra("number");
        if (number == null) number = "";
        int notifId = intent.getIntExtra("notif_id", 0);
        try {
            if (NovaNotifier.ACTION_DISMISS.equals(action)) {
                NovaNotifier.cancel(context, notifId);
            } else if (NovaNotifier.ACTION_CALLBACK.equals(action)) {
                NovaNotifier.cancel(context, notifId);
                if (NovaLogic.digitsOnly(number).length() >= 7) {
                    Intent dial = new Intent(Intent.ACTION_DIAL,
                            Uri.parse("tel:" + Uri.encode(number)));
                    dial.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    context.startActivity(dial);
                }
            } else if (NovaNotifier.ACTION_SEND_AI.equals(action)) {
                String error = NovaSms.sendAiMessage(context, number);
                NovaNotifier.cancel(context, notifId);
                if (error == null) {
                    NovaStore.markAutoSmsSent(context, number);
                    try {
                        JSONObject entry = new JSONObject();
                        entry.put("number", number);
                        entry.put("name", NovaContacts.lookupName(context, number));
                        entry.put("known", false);
                        entry.put("category", "unknown");
                        entry.put("reason", "AI message sent from notification.");
                        entry.put("source", "ai_message");
                        entry.put("status", "AI message sent");
                        NovaStore.addCall(context, entry);
                    } catch (Exception ignored) { }
                    Toast.makeText(context,
                            "NOVA AI message sent to " + number,
                            Toast.LENGTH_LONG).show();
                    NovaNotifier.notifySimple(context,
                            "NOVA AI message sent",
                            "Sent to " + number + ". It honestly says an AI "
                                    + "assistant is helping and asks name, "
                                    + "reason and urgency.",
                            "calls");
                } else {
                    Toast.makeText(context, error, Toast.LENGTH_LONG).show();
                    NovaNotifier.notifySimple(context,
                            "NOVA could not send AI message", error, "settings");
                }
            } else if (NovaNotifier.ACTION_REMINDER.equals(action)) {
                String title = intent.getStringExtra("title");
                NovaNotifier.notifySimple(context, "NOVA callback reminder",
                        title == null || title.isEmpty()
                                ? "Time for your callback." : title,
                        "calls");
            }
        } catch (Exception ignored) {
            // Never crash on a notification action.
        }
    }
}
