package com.vinay.novaaicall;

import android.net.Uri;
import android.telecom.Call;
import android.telecom.CallScreeningService;

import org.json.JSONObject;

/**
 * Real Android call screening for NOVA AI CALL (Built by Vinay).
 *
 * Honest limits: a CallScreeningService can identify a caller, silence a
 * suspected-spam ring and notify the user. It CANNOT answer the call or
 * speak to the caller inside a normal SIM/cellular call - Android does not
 * allow third-party apps to inject audio into cellular calls. Real AI
 * talking calls need a telephony provider (see backend/).
 *
 * Safety: this service never rejects/disallows a call. At most it silences
 * the ring for suspected spam when the user enabled that setting.
 */
public class NovaCallScreeningService extends CallScreeningService {

    @Override
    public void onScreenCall(Call.Details details) {
        String number = "";
        try {
            Uri handle = details.getHandle();
            if (handle != null) {
                number = handle.getSchemeSpecificPart();
                if (number == null) number = "";
            }
        } catch (Exception ignored) { }

        boolean incoming = details.getCallDirection()
                == Call.Details.DIRECTION_INCOMING;

        String contactName = NovaContacts.lookupName(this, number);
        int recent = NovaStore.recentCallCount(this, number, 60 * 60 * 1000L);
        NovaLogic.Classification c =
                NovaLogic.classify(number, contactName, recent);

        boolean assistantOn = NovaStore.assistantOn(this);
        boolean silence = incoming && assistantOn && NovaStore.silenceSpam(this)
                && c.suspectedSpam && !c.known;

        CallResponse response = new CallResponse.Builder()
                .setDisallowCall(false)      // never auto-reject
                .setRejectCall(false)
                .setSilenceCall(silence)
                .setSkipCallLog(false)
                .setSkipNotification(false)
                .build();
        respondToCall(details, response);

        if (!incoming) return;

        try {
            JSONObject entry = new JSONObject();
            entry.put("number", number);
            entry.put("name", contactName);
            entry.put("known", c.known);
            entry.put("category", c.category);
            entry.put("suspectedSpam", c.suspectedSpam);
            entry.put("urgent", c.urgentSuspected);
            entry.put("reason", c.reason);
            entry.put("source", "screening");
            entry.put("status", silence ? "silenced suspected spam" : "screened");
            NovaStore.addCall(this, entry);
        } catch (Exception ignored) { }

        if (!assistantOn) return;
        // Saved personal contacts ring normally with no extra alert.
        if (c.known && !c.urgentSuspected) return;

        String who = c.known ? contactName
                : (number.isEmpty() ? "Withheld number" : number);
        String title = c.urgentSuspected
                ? "NOVA: may be urgent - " + who
                : c.suspectedSpam
                        ? "NOVA: suspected " + c.category + " - " + who
                        : "NOVA: unknown caller " + who;
        String body = c.reason
                + " Tap to open, call back, or send the AI message.";
        NovaNotifier.notifyCall(this, title, body, number, "calls");
    }
}
