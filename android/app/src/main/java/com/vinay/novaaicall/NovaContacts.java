package com.vinay.novaaicall;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.provider.ContactsContract;

/** Saved-contact lookup for NOVA AI CALL (Built by Vinay). */
public final class NovaContacts {

    private NovaContacts() { }

    public static boolean hasPermission(Context ctx) {
        return ctx.checkSelfPermission(Manifest.permission.READ_CONTACTS)
                == PackageManager.PERMISSION_GRANTED;
    }

    /** Saved contact display name for a number, or "" when unknown/no permission. */
    public static String lookupName(Context ctx, String number) {
        if (number == null || number.trim().isEmpty() || !hasPermission(ctx)) {
            return "";
        }
        Cursor cursor = null;
        try {
            Uri uri = Uri.withAppendedPath(
                    ContactsContract.PhoneLookup.CONTENT_FILTER_URI,
                    Uri.encode(number));
            cursor = ctx.getContentResolver().query(uri,
                    new String[]{ContactsContract.PhoneLookup.DISPLAY_NAME},
                    null, null, null);
            if (cursor != null && cursor.moveToFirst()) {
                String name = cursor.getString(0);
                return name == null ? "" : name.trim();
            }
        } catch (Exception ignored) {
            // Permission revoked mid-call etc: treat as unknown, never crash.
        } finally {
            if (cursor != null) cursor.close();
        }
        return "";
    }
}
