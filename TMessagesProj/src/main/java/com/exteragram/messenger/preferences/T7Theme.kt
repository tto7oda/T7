/*
 * T7 client-wide appearance palette.
 * Theme colors are owned by T7; the Telegram/ExteraGram base remains the rendering engine.
 */
package com.exteragram.messenger.preferences

import android.content.Context
import android.util.SparseIntArray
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

    private fun selectedPalette(context: Context): Palette {
        val selected = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
            .getInt(SELECTED_GRADIENT, 0)
        return palettes.getOrNull(selected) ?: palettes[0]
    }

    // Shared colors for T7-owned screens. Keeping these here prevents settings
    // pages from retaining a hard-coded purple/grey palette after a theme change.
    fun backgroundColor(context: Context): Int = 0xFF0B0B0D.toInt()
    fun surfaceColor(context: Context): Int = selectedPalette(context).surface
    fun strokeColor(context: Context): Int = mix(selectedPalette(context).surface, 0xFFFFFFFF.toInt(), 0.13f)
    fun primaryTextColor(context: Context): Int = 0xFFF4F1F5.toInt()
    fun secondaryTextColor(context: Context): Int = 0xFFAAA4AE.toInt()
    fun dangerColor(context: Context): Int = 0xFFE35D5B.toInt()

    @JvmStatic
    fun apply(context: Context) {
        // Rebuild from the canonical Telegram table; applyTo() injects T7 colors
        // before the new table is published, so theme refreshes cannot erase them.
        Theme.refreshThemeColors()
        LaunchActivity.instance?.notifyThemeColorsChanged()
    }

    @JvmStatic
    fun applyTo(colors: SparseIntArray, context: Context) {
        if (context == null) return
        val selected = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
            .getInt(SELECTED_GRADIENT, 0)
        val palette = palettes.getOrNull(selected) ?: palettes[0]
        val accent = palette.accent
        val surface = palette.surface
        val background = 0xFF0B0B0D.toInt()
        val elevatedSurface = mix(surface, 0xFFFFFFFF.toInt(), 0.075f)
        val primaryText = 0xFFF4F1F5.toInt()
        val secondaryText = 0xFFAAA4AE.toInt()
        val outgoingText = if (isLight(accent)) 0xFF17131A.toInt() else 0xFFFFFFFF.toInt()
        val outgoingSecondary = if (isLight(accent)) 0xFF49434A.toInt() else 0xFFE9E2EA.toInt()
        val pressed = withAlpha(accent, 0x35)
        val selector = withAlpha(accent, 0x2E)

        // One coordinated surface system: chat, composer, emoji panel, tabs and top bars
        // use the same selected palette instead of retaining unrelated Telegram defaults.
        colors.put(Theme.key_windowBackgroundGray, background)
        colors.put(Theme.key_windowBackgroundWhite, surface)
        colors.put(Theme.key_actionBarDefault, background)
        colors.put(Theme.key_actionBarDefaultTitle, primaryText)
        colors.put(Theme.key_actionBarDefaultIcon, accent)
        colors.put(Theme.key_actionBarDefaultSelector, selector)
        colors.put(Theme.key_windowBackgroundWhiteBlackText, primaryText)
        colors.put(Theme.key_windowBackgroundWhiteGrayText, secondaryText)
        colors.put(Theme.key_windowBackgroundWhiteBlueText, accent)
        colors.put(Theme.key_windowBackgroundWhiteBlueText2, accent)
        colors.put(Theme.key_windowBackgroundWhiteBlueIcon, accent)
        colors.put(Theme.key_windowBackgroundWhiteLinkText, accent)
        colors.put(Theme.key_windowBackgroundWhiteBlueButton, accent)
        colors.put(Theme.key_chats_name, primaryText)
        colors.put(Theme.key_chats_message, secondaryText)
        colors.put(Theme.key_telegram_color_dialogsLogo, accent)

        // Chat canvas and message bubbles. The drawable renderer reads the gradient keys,
        // not only key_chat_outBubble, so all of them must be updated together.
        colors.put(Theme.key_chat_wallpaper, background)
        colors.put(Theme.key_chat_wallpaper_gradient_to1, surface)
        colors.put(Theme.key_chat_wallpaper_gradient_to2, background)
        colors.put(Theme.key_chat_wallpaper_gradient_to3, background)
        colors.put(Theme.key_chat_inBubble, elevatedSurface)
        colors.put(Theme.key_chat_inBubbleSelected, mix(elevatedSurface, accent, 0.16f))
        colors.put(Theme.key_chat_outBubble, accent)
        colors.put(Theme.key_chat_outBubbleGradient1, accent)
        colors.put(Theme.key_chat_outBubbleGradient2, mix(accent, 0xFFFFFFFF.toInt(), 0.13f))
        colors.put(Theme.key_chat_outBubbleGradient3, accent)
        colors.put(Theme.key_chat_messageTextIn, primaryText)
        colors.put(Theme.key_chat_messageTextOut, outgoingText)
        colors.put(Theme.key_chat_outTimeText, outgoingSecondary)
        colors.put(Theme.key_chat_outSentCheck, outgoingSecondary)
        colors.put(Theme.key_chat_outSentCheckRead, outgoingSecondary)
        colors.put(Theme.key_chat_outMediaIcon, outgoingSecondary)
        colors.put(Theme.key_chat_outMenu, outgoingSecondary)
        colors.put(Theme.key_chat_outViews, outgoingSecondary)
        colors.put(Theme.key_chat_outInstant, outgoingSecondary)
        colors.put(Theme.key_chat_outLoader, outgoingSecondary)
        colors.put(Theme.key_chat_outReplyLine, outgoingSecondary)
        colors.put(Theme.key_chat_outReplyNameText, outgoingText)
        colors.put(Theme.key_chat_outReplyMessageText, outgoingSecondary)
        colors.put(Theme.key_chat_outAudioProgress, outgoingSecondary)
        colors.put(Theme.key_chat_outAudioSeekbar, outgoingSecondary)
        colors.put(Theme.key_chat_outVoiceSeekbar, outgoingSecondary)
        colors.put(Theme.key_chat_outTextSelectionHighlight, withAlpha(outgoingText, 0x35))
        colors.put(Theme.key_chat_outTextSelectionCursor, outgoingText)

        // Composer, attachment controls, voice recording and emoji keyboard.
        colors.put(Theme.key_chat_messagePanelBackground, surface)
        colors.put(Theme.key_chat_messagePanelShadow, background)
        colors.put(Theme.key_chat_messagePanelText, primaryText)
        colors.put(Theme.key_chat_messagePanelHint, secondaryText)
        colors.put(Theme.key_chat_messagePanelIcons, accent)
        colors.put(Theme.key_chat_messagePanelCursor, accent)
        colors.put(Theme.key_chat_messagePanelSend, accent)
        colors.put(Theme.key_chat_messagePanelVoiceLock, accent)
        colors.put(Theme.key_chat_messagePanelVoiceLockBackground, elevatedSurface)
        colors.put(Theme.key_chat_messagePanelVoicePressed, accent)
        colors.put(Theme.key_chat_messagePanelVoiceBackground, elevatedSurface)
        colors.put(Theme.key_chat_messagePanelVoiceDelete, 0xFFE35D5B.toInt())
        colors.put(Theme.key_chat_messagePanelVoiceDuration, primaryText)
        colors.put(Theme.key_chat_recordedVoicePlayPause, accent)
        colors.put(Theme.key_chat_recordedVoiceProgress, accent)
        colors.put(Theme.key_chat_recordedVoiceProgressInner, secondaryText)
        colors.put(Theme.key_chat_recordedVoiceBackground, elevatedSurface)
        colors.put(Theme.key_chat_recordedVoiceDarkerBackground, surface)
        colors.put(Theme.key_chat_recordVoiceCancel, accent)
        colors.put(Theme.key_chat_recordTime, primaryText)
        colors.put(Theme.key_chat_attachIcon, accent)
        colors.put(Theme.key_chat_attachActiveTab, accent)
        colors.put(Theme.key_chat_attachUnactiveTab, secondaryText)
        colors.put(Theme.key_chat_emojiPanelBackground, surface)
        colors.put(Theme.key_chat_emojiSearchBackground, elevatedSurface)
        colors.put(Theme.key_chat_emojiSearchIcon, accent)
        colors.put(Theme.key_chat_emojiPanelIcon, secondaryText)
        colors.put(Theme.key_chat_emojiBottomPanelIcon, secondaryText)
        colors.put(Theme.key_chat_emojiPanelIconSelected, accent)
        colors.put(Theme.key_chat_emojiPanelStickerPackSelector, accent)
        colors.put(Theme.key_chat_emojiPanelStickerPackSelectorLine, accent)
        colors.put(Theme.key_chat_emojiPanelBackspace, accent)
        colors.put(Theme.key_chat_emojiPanelNewTrending, accent)

        // Reply/search panels and chat overlays follow the same surface/accent pair.
        colors.put(Theme.key_chat_topPanelBackground, surface)
        colors.put(Theme.key_chat_topPanelClose, accent)
        colors.put(Theme.key_chat_topPanelLine, accent)
        colors.put(Theme.key_chat_topPanelTitle, primaryText)
        colors.put(Theme.key_chat_topPanelMessage, secondaryText)
        colors.put(Theme.key_chat_replyPanelIcons, accent)
        colors.put(Theme.key_chat_replyPanelClose, accent)
        colors.put(Theme.key_chat_replyPanelName, primaryText)
        colors.put(Theme.key_chat_replyPanelLine, accent)
        colors.put(Theme.key_chat_searchPanelIcons, accent)
        colors.put(Theme.key_chat_searchPanelText, primaryText)
        colors.put(Theme.key_chat_botKeyboardButtonText, primaryText)
        colors.put(Theme.key_chat_botKeyboardButtonBackground, elevatedSurface)
        colors.put(Theme.key_chat_botKeyboardButtonBackgroundPressed, pressed)

        // Main tabs and glass-backed bars were using separate fallback colors.
        colors.put(Theme.key_glass_targetMainTabs, surface)
        colors.put(Theme.key_glass_targetMainTopPanel, background)
        colors.put(Theme.key_glass_tabSelected, withAlpha(accent, 0x35))
        colors.put(Theme.key_glass_tabSelectedText, accent)
        colors.put(Theme.key_glass_tabUnselected, secondaryText)
        colors.put(Theme.key_glass_defaultIcon, accent)
        colors.put(Theme.key_glass_defaultText, primaryText)

        colors.put(Theme.key_switchTrackBlueChecked, accent)
        colors.put(Theme.key_switchTrackBlueThumb, accent)
        colors.put(Theme.key_featuredStickers_addButton, accent)
        colors.put(Theme.key_featuredStickers_addButton2, accent)
        colors.put(Theme.key_featuredStickers_addButtonPressed, pressed)
        colors.put(Theme.key_chats_actionIcon, accent)
        colors.put(Theme.key_chats_actionBackground, surface)
        colors.put(Theme.key_chats_actionPressedBackground, pressed)
        colors.put(Theme.key_profile_actionIcon, accent)
        colors.put(Theme.key_profile_actionBackground, surface)
        colors.put(Theme.key_profile_actionPressedBackground, pressed)

    }

    private fun isLight(color: Int): Boolean {
        val red = (color shr 16) and 0xFF
        val green = (color shr 8) and 0xFF
        val blue = color and 0xFF
        return (red * 299 + green * 587 + blue * 114) / 1000 >= 160
    }

    private fun mix(from: Int, to: Int, amount: Float): Int {
        val a = amount.coerceIn(0f, 1f)
        val inverse = 1f - a
        val alpha = ((from ushr 24) * inverse + (to ushr 24) * a).toInt()
        val red = (((from shr 16) and 0xFF) * inverse + ((to shr 16) and 0xFF) * a).toInt()
        val green = (((from shr 8) and 0xFF) * inverse + ((to shr 8) and 0xFF) * a).toInt()
        val blue = ((from and 0xFF) * inverse + (to and 0xFF) * a).toInt()
        return (alpha shl 24) or (red shl 16) or (green shl 8) or blue
    }

    private fun withAlpha(color: Int, alpha: Int): Int =
        (color and 0x00FFFFFF) or ((alpha and 0xFF) shl 24)
}
