/*
 * T7 accent palette integration.
 * This file is original T7 glue code; exteraGram and Telegram notices remain in place.
 */
package com.exteragram.messenger.preferences

import android.content.Context
import org.telegram.ui.ActionBar.Theme
import org.telegram.ui.LaunchActivity

internal object T7Theme {
    private const val PREFERENCES = "t7_settings"
    private const val SELECTED_GRADIENT = "selected_gradient"

    // The final stop of each user-provided gradient is used as the app accent.
    // The complete gradient definitions remain available to the T7 appearance UI.
    private val accentColors = intArrayOf(
        0xFF2A0F1F.toInt(),
        0xFF1E5B57.toInt(),
        0xFF06282D.toInt(),
        0xFF404040.toInt(),
        0xFF858585.toInt(),
        0xFF322838.toInt()
    )

    @JvmStatic
    fun apply(context: Context) {
        val selected = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
            .getInt(SELECTED_GRADIENT, 0)
        if (selected !in accentColors.indices) return

        val accent = accentColors[selected]
        Theme.setColor(Theme.key_actionBarDefault, accent, false)
        Theme.setColor(Theme.key_windowBackgroundWhiteBlueText, accent, false)
        Theme.setColor(Theme.key_windowBackgroundWhiteBlueText2, accent, false)
        Theme.setColor(Theme.key_windowBackgroundWhiteLinkText, accent, false)
        Theme.setColor(Theme.key_windowBackgroundWhiteBlueButton, accent, false)
        Theme.setColor(Theme.key_switchTrackBlueChecked, accent, false)
        Theme.setColor(Theme.key_switchTrackBlueThumb, accent, false)
        Theme.setColor(Theme.key_featuredStickers_addButton, accent, false)
        Theme.setColor(Theme.key_featuredStickers_addButton2, accent, false)
        Theme.setColor(Theme.key_featuredStickers_addButtonPressed, accent, false)

        LaunchActivity.instance?.notifyThemeColorsChanged()
    }
}
