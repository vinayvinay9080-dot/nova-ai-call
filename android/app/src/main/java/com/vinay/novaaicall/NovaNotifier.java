package com.vinay.novaaicall;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

/** Notifications for NOVA AI CALL (Built by Vinay). */
public final class NovaNotifier {

    public static final String CHANNEL = "nova_calls";
    public static final String ACTION_CALLBACK = "com.vinay.novaaicall.CALLBACK";
    public static final String ACTION_SEND_AI = "com.vinay.novaaicall.SEND_AI";
    public static final String ACTION_DISMISS = "com.vinay.novaaicall.DISMISS";
    public static final String ACTION_REMINDER = "com.vinay.novaaicall.REMINDER";

    private NovaNotifier() { }

    public static void ensureChannel(Context ctx) {
        NotificationManager nm = (NotificationManager)
                ctx.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        if (Build.VERSION.SDK_INT >= 26
                && nm.getNotificationChannel(CHANNEL) == null) {
            NotificationChannel ch = new NotificationChannel(
                    CHANNEL, "NOVA AI CALL",
                    NotificationManager.IMPORTANCE_HIGH);
            ch.setDescription("Call screening, AI message and summary alerts");
            nm.createNotificationChannel(ch);
        }
    }

    private static PendingIntent actionIntent(Context ctx, String action,
                                              String number, int id) {
        Intent intent = new Intent(ctx, NotificationActionReceiver.class);
        intent.setAction(action);
        intent.putExtra("number", number == null ? "" : number);
        intent.putExtra("notif_id", id);
        return PendingIntent.getBroadcast(ctx,
                id * 10 + Math.abs(action.hashCode() % 10), intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private static PendingIntent openAppIntent(Context ctx, String tab, int id) {
        Intent intent = new Intent(ctx, MainActivity.class);
        intent.putExtra("open_tab", tab == null ? "calls" : tab);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        return PendingIntent.getActivity(ctx, id * 10 + 9, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    /** Call alert with Call back / Send AI message / Dismiss actions. */
    public static void notifyCall(Context ctx, String title, String body,
                                  String number, String openTab) {
        ensureChannel(ctx);
        NotificationManager nm = (NotificationManager)
                ctx.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        int id = (int) (System.currentTimeMillis() % 100000) + 1000;
        Notification.Builder b = new Notification.Builder(ctx, CHANNEL)
                .setSmallIcon(android.R.drawable.sym_call_incoming)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(new Notification.BigTextStyle().bigText(body))
                .setAutoCancel(true)
                .setContentIntent(openAppIntent(ctx, openTab, id));
        if (number != null && NovaLogic.digitsOnly(number).length() >= 7) {
            b.addAction(new Notification.Action.Builder(null, "Call back",
                    actionIntent(ctx, ACTION_CALLBACK, number, id)).build());
            b.addAction(new Notification.Action.Builder(null, "Send AI message",
                    actionIntent(ctx, ACTION_SEND_AI, number, id)).build());
        }
        b.addAction(new Notification.Action.Builder(null, "Dismiss",
                actionIntent(ctx, ACTION_DISMISS, number, id)).build());
        try {
            nm.notify(id, b.build());
        } catch (SecurityException ignored) {
            // Notification permission denied: never crash.
        }
    }

    public static void notifySimple(Context ctx, String title, String body,
                                    String openTab) {
        ensureChannel(ctx);
        NotificationManager nm = (NotificationManager)
                ctx.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        int id = (int) (System.currentTimeMillis() % 100000) + 5000;
        Notification n = new Notification.Builder(ctx, CHANNEL)
                .setSmallIcon(android.R.drawable.sym_call_incoming)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(new Notification.BigTextStyle().bigText(body))
                .setAutoCancel(true)
                .setContentIntent(openAppIntent(ctx, openTab, id))
                .build();
        try {
            nm.notify(id, n);
        } catch (SecurityException ignored) { }
    }

    public static void cancel(Context ctx, int id) {
        NotificationManager nm = (NotificationManager)
                ctx.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null && id > 0) nm.cancel(id);
    }
}
