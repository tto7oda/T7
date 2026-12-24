/*
 * T7 privacy controls. Original T7 integration.
 * exteraGram and Telegram source notices remain intact.
 */
package com.exteragram.messenger

import android.content.Context
import android.content.SharedPreferences
import org.telegram.messenger.ApplicationLoader

/**
 * Ghost Mode controls for the privacy features currently intercepted by T7.
 * Each feature can be enabled independently while the master switch is active.
 */
public final class T7GhostMode {
    private static final String PREFS = "t7_privacy";
    private static final String KEY_ENABLED = "ghost_mode_enabled";
    private static final String KEY_READ_RECEIPTS = "ghost_hide_read_receipts";
    private static final String KEY_ONLINE_STATUS = "ghost_hide_online_status";
    private static final String KEY_TYPING = "ghost_hide_typing";

    private T7GhostMode() {
    }

    private static SharedPreferences preferences() {
        Context context = ApplicationLoader.applicationContext;
        return context == null ? null : context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static boolean isFeatureEnabled(String key) {
        SharedPreferences preferences = preferences();
        return preferences != null
                && preferences.getBoolean(KEY_ENABLED, false)
                && preferences.getBoolean(key, true);
    }

    public static boolean isEnabled() {
        SharedPreferences preferences = preferences();
        return preferences != null && preferences.getBoolean(KEY_ENABLED, false);
    }

    public static void setEnabled(Context context, boolean enabled) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_ENABLED, enabled)
                .apply();
    }

    public static boolean shouldHideReadReceipts() {
        return isFeatureEnabled(KEY_READ_RECEIPTS);
    }

    public static boolean shouldHideOnlineStatus() {
        return isFeatureEnabled(KEY_ONLINE_STATUS);
    }

    public static boolean shouldHideTyping() {
        return isFeatureEnabled(KEY_TYPING);
    }

    public static void setHideReadReceipts(Context context, boolean enabled) {
        setFeature(context, KEY_READ_RECEIPTS, enabled);
    }

    public static void setHideOnlineStatus(Context context, boolean enabled) {
        setFeature(context, KEY_ONLINE_STATUS, enabled);
    }

    public static void setHideTyping(Context context, boolean enabled) {
        setFeature(context, KEY_TYPING, enabled);
    }

    private static void setFeature(Context context, String key, boolean enabled) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(key, enabled)
                .apply();
    }
}
