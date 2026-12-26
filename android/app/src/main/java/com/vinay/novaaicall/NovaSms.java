package com.vinay.novaaicall;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.telephony.SmsManager;

import java.util.ArrayList;

/**
 * Sends the honest AI-assistant SMS for NOVA AI CALL (Built by Vinay).
 * Only ever called after the user taps "Send AI message", or when the user
 * has explicitly enabled auto-message-on-reject AND granted SMS permission.
 * Never sends OTPs, passwords or banking details.
 */
public final class NovaSms {

    private NovaSms() { }

    public static boolean hasPermission(Context ctx) {
        return ctx.checkSelfPermission(Manifest.permission.SEND_SMS)
                == PackageManager.PERMISSION_GRANTED;
    }

    /** Returns null on success, or a plain-English error message. */
    public static String sendAiMessage(Context ctx, String number) {
        if (number == null || NovaLogic.digitsOnly(number).length() < 7) {
            return "This number cannot receive an SMS.";
        }
        if (!hasPermission(ctx)) {
            return "SMS permission is off. Allow SMS for NOVA AI CALL in "
                    + "phone Settings > Apps > NOVA AI CALL > Permissions.";
        }
        String text = NovaLogic.buildAiMessage(
                NovaStore.messageTemplate(ctx), NovaStore.ownerName(ctx));
        try {
            SmsManager sms = ctx.getSystemService(SmsManager.class);
            if (sms == null) sms = SmsManager.getDefault();
            ArrayList<String> parts = sms.divideMessage(text);
            if (parts.size() > 1) {
                sms.sendMultipartTextMessage(number, null, parts, null, null);
            } else {
                sms.sendTextMessage(number, null, text, null, null);
            }
            return null;
        } catch (SecurityException e) {
            return "SMS permission was denied by the phone.";
        } catch (Exception e) {
            return "SMS could not be sent. Check SIM / balance and try again.";
        }
    }
}
