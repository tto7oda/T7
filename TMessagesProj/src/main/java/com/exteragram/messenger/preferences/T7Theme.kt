/*
 * T7 client-wide appearance palette.
 * Theme colors are owned by T7; the Telegram/ExteraGram base remains the rendering engine.
 */
package com.exteragram.messenger.preferences

import android.content.Context
import org.telegram.ui.ActionBar.Theme
import org.telegram.ui.LaunchActivity

internal object T7Theme {
    private const val PREFERENCES = "t7_settings"
    private const val SELECTED_GRADIENT = "selected_gradient"

    private data class Palette(val accent: Int, val surface: Int)

    private val palettes = arrayOf(
        Palette(0xFFB56AA3.toInt(), 0xFF281923.toInt()),
        Palette(0xFF5CB9A8.toInt(), 0xFF1B3B38.toInt()),
        Palette(0xFF13858B.toInt(), 0xFF10282A.toInt()),
        Palette(0xFF8B959E.toInt(), 0xFF292D32.toInt()),
        Palette(0xFFC1C6CF.toInt(), 0xFF34373D.toInt()),
        Palette(0xFF8F70AC.toInt(), 0xFF28202F.toInt()),
        Palette(0xFF11CCDE.toInt(), 0xFF112A3A.toInt()),
        Palette(0xFFD99A47.toInt(), 0xFF392819.toInt()),
        Palette(0xFF81CDD9.toInt(), 0xFF1B3840.toInt()),
        Palette(0xFFD93F61.toInt(), 0xFF3B1A28.toInt()),
        Palette(0xFF56A777.toInt(), 0xFF1A3525.toInt()),
        Palette(0xFF708AF0.toInt(), 0xFF1C2850.toInt())
    )

    fun accentAt(index: Int): Int = palettes.getOrNull(index)?.accent ?: palettes[0].accent

    @JvmStatic
    fun apply(context: Context) {
        val selected = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
            .getInt(SELECTED_GRADIENT, 0)
        val palette = palettes.getOrNull(selected) ?: palettes[0]
        val accent = palette.accent
        val surface = palette.surface
        val background = 0xFF0B0B0D.toInt()
        val primaryText = 0xFFF4F1F5.toInt()
        val secondaryText = 0xFF9A969F.toInt()
        val pressed = withAlpha(accent, 0x35)
        val selector = withAlpha(accent, 0x2E)

        // T7 owns the client palette: base surfaces, typography and action colors all move together.
        Theme.setColor(Theme.key_windowBackgroundGray, background, false)
        Theme.setColor(Theme.key_windowBackgroundWhite, surface, false)
        Theme.setColor(Theme.key_actionBarDefault, background, false)
        Theme.setColor(Theme.key_windowBackgroundWhiteBlackText, primaryText, false)
        Theme.setColor(Theme.key_windowBackgroundWhiteGrayText, secondaryText, false)
        Theme.setColor(Theme.key_chats_name, primaryText, false)
        Theme.setColor(Theme.key_chats_message, secondaryText, false)
        Theme.setColor(Theme.key_chat_messagePanelBackground, surface, false)
        Theme.setColor(Theme.key_chat_messagePanelText, primaryText, false)
        Theme.setColor(Theme.key_chat_messagePanelHint, secondaryText, false)
        Theme.setColor(Theme.key_chat_messagePanelIcons, accent, false)
        Theme.setColor(Theme.key_chat_messagePanelCursor, accent, false)
        Theme.setColor(Theme.key_chat_messagePanelSend, accent, false)
        // Apply the selected T7 accent to outgoing bubbles while keeping readable text.
        Theme.setColor(Theme.key_chat_inBubble, surface, false)
        Theme.setColor(Theme.key_chat_outBubble, accent, false)
        Theme.setColor(Theme.key_chat_messageTextIn, primaryText, false)
        Theme.setColor(Theme.key_chat_messageTextOut, if (isLight(accent)) 0xFF17131A.toInt() else 0xFFFFFFFF.toInt(), false)
        Theme.setColor(Theme.key_chat_outTimeText, if (isLight(accent)) 0xFF49434A.toInt() else 0xFFE9E2EA.toInt(), false)

        // Keep T7's main tabs readable in both selected and idle states.
        Theme.setColor(Theme.key_glass_targetMainTabs, surface, false)
        Theme.setColor(Theme.key_glass_tabSelected, withAlpha(accent, 0x35), false)
        Theme.setColor(Theme.key_glass_tabSelectedText, accent, false)
        Theme.setColor(Theme.key_glass_tabUnselected, secondaryText, false)
        Theme.setColor(Theme.key_glass_defaultIcon, accent, false)
        Theme.setColor(Theme.key_glass_defaultText, primaryText, false)

        Theme.setColor(Theme.key_actionBarDefaultIcon, accent, false)
        Theme.setColor(Theme.key_actionBarDefaultSelector, selector, false)
        Theme.setColor(Theme.key_windowBackgroundWhiteBlueText, accent, false)
        Theme.setColor(Theme.key_windowBackgroundWhiteBlueText2, accent, false)
        Theme.setColor(Theme.key_windowBackgroundWhiteBlueIcon, accent, false)
        Theme.setColor(Theme.key_windowBackgroundWhiteLinkText, accent, false)
        Theme.setColor(Theme.key_windowBackgroundWhiteBlueButton, accent, false)
        Theme.setColor(Theme.key_switchTrackBlueChecked, accent, false)
        Theme.setColor(Theme.key_switchTrackBlueThumb, accent, false)
        Theme.setColor(Theme.key_featuredStickers_addButton, accent, false)
        Theme.setColor(Theme.key_featuredStickers_addButton2, accent, false)
        Theme.setColor(Theme.key_featuredStickers_addButtonPressed, pressed, false)

        Theme.setColor(Theme.key_chats_actionIcon, accent, false)
        Theme.setColor(Theme.key_chats_actionBackground, surface, false)
        Theme.setColor(Theme.key_chats_actionPressedBackground, pressed, false)
        Theme.setColor(Theme.key_profile_actionIcon, accent, false)
        Theme.setColor(Theme.key_profile_actionBackground, surface, false)
        Theme.setColor(Theme.key_profile_actionPressedBackground, pressed, false)

        LaunchActivity.instance?.notifyThemeColorsChanged()
    }

    private fun isLight(color: Int): Boolean {
        val red = (color shr 16) and 0xFF
        val green = (color shr 8) and 0xFF
        val blue = color and 0xFF
        return (red * 299 + green * 587 + blue * 114) / 1000 >= 160
    }

    private fun withAlpha(color: Int, alpha: Int): Int =
        (color and 0x00FFFFFF) or ((alpha and 0xFF) shl 24)
}
