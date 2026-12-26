package com.vinay.novaaicall;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.telephony.TelephonyManager;

/**
 * Watches phone state for NOVA AI CALL (Built by Vinay) so the assistant can
 * help when Vinay rejects (or misses) a call.
 *
 * Flow: RINGING records the caller -> OFFHOOK marks answered -> IDLE without
 * answering schedules RejectCheckReceiver a few seconds later, which checks
 * the call log (rejected vs missed) and then notifies / optionally sends the
 * AI message. Needs READ_PHONE_STATE (+ READ_CALL_LOG for the number).
 */
public class NovaPhoneStateReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null) return;
        String state = intent.getStringExtra(TelephonyManager.EXTRA_STATE);
        if (state == null) return;
        try {
            if (TelephonyManager.EXTRA_STATE_RINGING.equals(state)) {
                String number = intent.getStringExtra(
                        TelephonyManager.EXTRA_INCOMING_NUMBER);
                NovaStore.setRinging(context, number == null ? "" : number,
                        System.currentTimeMillis());
            } else if (TelephonyManager.EXTRA_STATE_OFFHOOK.equals(state)) {
                if (NovaStore.ringingTime(context) > 0) {
                    NovaStore.markAnswered(context);
                }
            } else if (TelephonyManager.EXTRA_STATE_IDLE.equals(state)) {
                long ringTime = NovaStore.ringingTime(context);
                boolean answered = NovaStore.ringingAnswered(context);
                String number = NovaStore.ringingNumber(context);
                NovaStore.clearRinging(context);
                if (ringTime <= 0 || answered) return;
                if (!NovaStore.assistantOn(context)
                        || !NovaStore.handleOnReject(context)) {
                    return;
                }
                scheduleRejectCheck(context, number, ringTime);
            }
        } catch (Exception ignored) {
            // Never crash on a phone-state broadcast.
        }
    }

    private void scheduleRejectCheck(Context context, String number, long ringTime) {
        try {
            Intent check = new Intent(context, RejectCheckReceiver.class);
            check.putExtra("number", number == null ? "" : number);
            check.putExtra("ring_time", ringTime);
            int code = (int) (ringTime % 100000);
            PendingIntent pi = PendingIntent.getBroadcast(context, code, check,
                    PendingIntent.FLAG_UPDATE_CURRENT
                            | PendingIntent.FLAG_IMMUTABLE);
            AlarmManager am = (AlarmManager)
                    context.getSystemService(Context.ALARM_SERVICE);
            long at = System.currentTimeMillis() + 4000;
            if (am != null) {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
            } else {
                context.sendBroadcast(check);
            }
        } catch (Exception ignored) { }
    }
}
