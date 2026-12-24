/*
 * T7 privacy controls. Original T7 integration.
 * exteraGram and Telegram source notices remain intact.
 */
package com.exteragram.messenger

import android.content.Context
import org.telegram.messenger.ApplicationLoader

/**
 * T7 privacy preference shared by the settings UI and message controller.
 * Current scope: suppress read-history requests. Online status and typing indicators
 * are handled separately and are not disabled by this preference.
 */
public final class T7GhostMode {
    private static final String PREFS = "t7_privacy";
    private static final String KEY_ENABLED = "ghost_mode_enabled";

    private T7GhostMode() {
    }

    public static boolean isEnabled() {
        Context context = ApplicationLoader.applicationContext;
        return context != null && context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getBoolean(KEY_ENABLED, false);
    }

    public static void setEnabled(Context context, boolean enabled) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_ENABLED, enabled)
                .apply();
    }
}
