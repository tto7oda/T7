/*
 * T7 client-wide appearance palette.
 * Theme colors are owned by T7; the Telegram/ExteraGram base remains the rendering engine.
 */
package com.exteragram.messenger.preferences

import android.content.Context
import android.util.SparseIntArray
import org.telegram.ui.ActionBar.Theme

internal object T7Theme {
    private const val PREFERENCES = "t7_settings"
    private const val SELECTED_GRADIENT = "selected_gradient"
    private const val CUSTOM_ACCENT = "custom_accent_color"

    // A single source of truth for both the chooser preview and the live Telegram palette.
    // The preview gradient must never drift away from the colors actually applied to screens.
    data class Palette(
        val title: String,
        val start: Int,
        val end: Int,
        val accent: Int,
        val surface: Int
    )

    @Volatile private var activeOverrides: SparseIntArray? = null

    val palettes = arrayOf(
        Palette("Обсидиан и винный", 0xFF0D080F.toInt(), 0xFF2A0F1F.toInt(), 0xFFB56AA3.toInt(), 0xFF281923.toInt()),
        Palette("Мята и нефрит", 0xFFFFFFFF.toInt(), 0xFF1E5B57.toInt(), 0xFF5CB9A8.toInt(), 0xFF1B3B38.toInt()),
        Palette("Глубокий океан", 0xFF06282D.toInt(), 0xFF000000.toInt(), 0xFF13858B.toInt(), 0xFF10282A.toInt()),
        Palette("Уголь и графит", 0xFF000000.toInt(), 0xFF404040.toInt(), 0xFF8B959E.toInt(), 0xFF292D32.toInt()),
        Palette("Платиновый монохром", 0xFF000000.toInt(), 0xFFFFFFFF.toInt(), 0xFFC1C6CF.toInt(), 0xFF34373D.toInt()),
        Palette("Полуночная фиалка", 0xFF322838.toInt(), 0xFF080609.toInt(), 0xFF8F70AC.toInt(), 0xFF28202F.toInt()),
        Palette("Неоновый циан", 0xFF06232B.toInt(), 0xFF11CCDE.toInt(), 0xFF11CCDE.toInt(), 0xFF112A3A.toInt()),
        Palette("Янтарный закат", 0xFF21150D.toInt(), 0xFFD99A47.toInt(), 0xFFD99A47.toInt(), 0xFF392819.toInt()),
        Palette("Ледяное сияние", 0xFF10252D.toInt(), 0xFF81CDD9.toInt(), 0xFF81CDD9.toInt(), 0xFF1B3840.toInt()),
        Palette("Алый оникс", 0xFF220B13.toInt(), 0xFFD93F61.toInt(), 0xFFD93F61.toInt(), 0xFF3B1A28.toInt()),
        Palette("Изумрудный лес", 0xFF0B1C13.toInt(), 0xFF56A777.toInt(), 0xFF56A777.toInt(), 0xFF1A3525.toInt()),
        Palette("Космический индиго", 0xFF10152B.toInt(), 0xFF708AF0.toInt(), 0xFF708AF0.toInt(), 0xFF1C2850.toInt())
    )

    fun accentAt(index: Int): Int = palettes.getOrNull(index)?.accent ?: palettes[0].accent

    fun selectedPalette(context: Context): Palette {
        val selected = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
            .getInt(SELECTED_GRADIENT, 0)
        val palette = palettes.getOrNull(selected) ?: palettes[0]
        val customAccent = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE).getInt(CUSTOM_ACCENT, 0)
        return if (customAccent != 0) palette.copy(accent = customAccent) else palette
    }

    // Semantic colors are derived from the active palette, including custom HEX accents.
    private fun isLightPalette(palette: Palette): Boolean = isLight(palette.start)
    fun accentColor(context: Context): Int = selectedPalette(context).accent
    fun onAccentColor(context: Context): Int = if (isLight(accentColor(context))) 0xFF17131A.toInt() else 0xFFFFFFFF.toInt()
    fun accentPressedColor(context: Context): Int = withAlpha(accentColor(context), 0x45)
    fun glassTintColor(context: Context): Int = withAlpha(selectedPalette(context).surface, if (isLightPalette(selectedPalette(context))) 0x8C else 0x80)
    fun rimColor(context: Context): Int = withAlpha(accentColor(context), 0x72)
    fun highlightColor(context: Context): Int = withAlpha(if (isLightPalette(selectedPalette(context))) 0xFFFFFFFF.toInt() else mix(accentColor(context), 0xFFFFFFFF.toInt(), 0.55f), 0x55)
    fun backgroundGradientColors(context: Context): IntArray {
        val palette = selectedPalette(context)
        return if (isLightPalette(palette)) intArrayOf(
            mix(palette.start, palette.end, 0.12f),
            mix(palette.end, 0xFFFFFFFF.toInt(), 0.78f),
            0xFFF4F8F7.toInt()
        ) else intArrayOf(
            mix(palette.start, 0xFF000000.toInt(), 0.68f),
            mix(palette.end, 0xFF000000.toInt(), 0.78f),
            0xFF050507.toInt()
        )
    }
    fun backgroundColor(context: Context): Int = backgroundGradientColors(context)[1]
    fun surfaceColor(context: Context): Int {
        val palette = selectedPalette(context)
        return if (isLightPalette(palette)) mix(palette.surface, 0xFFFFFFFF.toInt(), 0.88f) else palette.surface
    }
    fun strokeColor(context: Context): Int = withAlpha(accentColor(context), 0x48)
    fun primaryTextColor(context: Context): Int = if (isLightPalette(selectedPalette(context))) 0xFF172321.toInt() else 0xFFF4F1F5.toInt()
    fun secondaryTextColor(context: Context): Int = if (isLightPalette(selectedPalette(context))) 0xFF52625F.toInt() else 0xFFAAA4AE.toInt()
    fun dangerColor(context: Context): Int = 0xFFE35D5B.toInt()

    @JvmStatic
    fun apply(context: Context) {
        // Publish the immutable palette snapshot before Telegram rebuilds its table.
        activeOverrides = buildOverrides(context)
        // Palette changes do not replace the user's wallpaper. Skip the expensive
        // wallpaper reload here; refreshThemeColors posts didSetNewTheme itself,
        // which already notifies every fragment once on the UI thread.
        Theme.refreshThemeColors(false, true)
    }

    private fun buildOverrides(context: Context): SparseIntArray {
        val overrides = SparseIntArray()
        val palette = selectedPalette(context)
        val accent = palette.accent
        val surface = surfaceColor(context)
        val backgroundGradient = backgroundGradientColors(context)
        val background = backgroundGradient[0]
        val elevatedSurface = mix(surface, 0xFFFFFFFF.toInt(), 0.075f)
        val primaryText = primaryTextColor(context)
        val secondaryText = secondaryTextColor(context)
        val outgoingText = if (isLight(accent)) 0xFF17131A.toInt() else 0xFFFFFFFF.toInt()
        val outgoingSecondary = if (isLight(accent)) 0xFF49434A.toInt() else 0xFFE9E2EA.toInt()
        val pressed = withAlpha(accent, 0x35)
        val selector = withAlpha(accent, 0x2E)

        // One coordinated surface system: chat, composer, emoji panel, tabs and top bars
        // use the same selected palette instead of retaining unrelated Telegram defaults.
        overrides.put(Theme.key_windowBackgroundGray, background)
        overrides.put(Theme.key_windowBackgroundWhite, surface)
        overrides.put(Theme.key_actionBarDefault, background)
        overrides.put(Theme.key_actionBarDefaultTitle, primaryText)
        overrides.put(Theme.key_actionBarDefaultIcon, accent)
        overrides.put(Theme.key_actionBarDefaultSelector, selector)

        overrides.put(Theme.key_windowBackgroundWhiteBlackText, primaryText)
        overrides.put(Theme.key_windowBackgroundWhiteGrayText, secondaryText)
        overrides.put(Theme.key_windowBackgroundWhiteBlueText, accent)
        overrides.put(Theme.key_windowBackgroundWhiteBlueText2, accent)
        overrides.put(Theme.key_windowBackgroundWhiteBlueIcon, accent)
        overrides.put(Theme.key_windowBackgroundWhiteLinkText, accent)
        overrides.put(Theme.key_windowBackgroundWhiteBlueButton, accent)
        overrides.put(Theme.key_chats_name, primaryText)
        overrides.put(Theme.key_chats_message, secondaryText)
        overrides.put(Theme.key_chats_tabletSelectedOverlay, withAlpha(accent, 0x28))
        overrides.put(Theme.key_telegram_color_dialogsLogo, accent)

        // Profile headers and profile action controls use a separate color family in Telegram.
        // Without these overrides the profile can keep its stock blue/grey accents while chats
        // already use the selected T7 palette.
        overrides.put(Theme.key_profile_title, primaryText)
        overrides.put(Theme.key_profile_status, accent)
        overrides.put(Theme.key_profile_verifiedBackground, accent)
        overrides.put(Theme.key_profile_verifiedCheck, if (isLight(accent)) 0xFF17131A.toInt() else 0xFFFFFFFF.toInt())
        overrides.put(Theme.key_profile_creatorIcon, accent)
        overrides.put(Theme.key_actionBarDefaultSubtitle, secondaryText)
        overrides.put(Theme.key_player_actionBarTitle, primaryText)
        overrides.put(Theme.key_player_actionBarSubtitle, secondaryText)

        // Shared settings/list surfaces used by profile subpages and Telegram cells.
        overrides.put(Theme.key_windowBackgroundWhiteBlueHeader, accent)
        overrides.put(Theme.key_windowBackgroundWhiteBlueText4, accent)
        overrides.put(Theme.key_windowBackgroundWhiteGrayIcon, secondaryText)
        overrides.put(Theme.key_windowBackgroundWhiteGrayText2, secondaryText)
        overrides.put(Theme.key_windowBackgroundWhiteGrayText3, secondaryText)
        overrides.put(Theme.key_windowBackgroundWhiteGrayText4, secondaryText)
        overrides.put(Theme.key_windowBackgroundWhiteValueText, accent)
        overrides.put(Theme.key_windowBackgroundWhiteGreenText2, accent)
        overrides.put(Theme.key_windowBackgroundWhiteLinkSelection, selector)
        overrides.put(Theme.key_graySection, elevatedSurface)
        overrides.put(Theme.key_graySectionText, secondaryText)
        overrides.put(Theme.key_divider, withAlpha(primaryText, 0x18))
        overrides.put(Theme.key_listSelector, selector)
        overrides.put(Theme.key_dialogButtonSelector, selector)
        overrides.put(Theme.key_actionBarDefaultSubmenuBackground, elevatedSurface)
        overrides.put(Theme.key_actionBarDefaultSubmenuItem, primaryText)
        overrides.put(Theme.key_actionBarDefaultSubmenuItemIcon, accent)
        overrides.put(Theme.key_actionBarDefaultSubmenuSeparator, withAlpha(primaryText, 0x18))
        overrides.put(Theme.key_actionBarActionModeDefault, surface)
        overrides.put(Theme.key_actionBarActionModeDefaultIcon, accent)
        overrides.put(Theme.key_actionBarActionModeDefaultSelector, selector)

        // Chat canvas and message bubbles. The drawable renderer reads the gradient keys,
        // not only key_chat_outBubble, so all of them must be updated together.
        overrides.put(Theme.key_chat_wallpaper, background)
        overrides.put(Theme.key_chat_wallpaper_gradient_to1, backgroundGradient[1])
        overrides.put(Theme.key_chat_wallpaper_gradient_to2, backgroundGradient[2])
        overrides.put(Theme.key_chat_wallpaper_gradient_to3, backgroundGradient[0])
        overrides.put(Theme.key_chat_inBubble, elevatedSurface)
        overrides.put(Theme.key_chat_inBubbleSelected, mix(elevatedSurface, accent, 0.16f))
        overrides.put(Theme.key_chat_outBubble, accent)
        overrides.put(Theme.key_chat_outBubbleGradient1, accent)
        overrides.put(Theme.key_chat_outBubbleGradient2, mix(accent, 0xFFFFFFFF.toInt(), 0.13f))
        overrides.put(Theme.key_chat_outBubbleGradient3, accent)
        overrides.put(Theme.key_chat_messageTextIn, primaryText)
        overrides.put(Theme.key_chat_messageTextOut, outgoingText)
        overrides.put(Theme.key_chat_outTimeText, outgoingSecondary)
        overrides.put(Theme.key_chat_outSentCheck, outgoingSecondary)
        overrides.put(Theme.key_chat_outSentCheckRead, outgoingSecondary)
        overrides.put(Theme.key_chat_outMediaIcon, outgoingSecondary)
        overrides.put(Theme.key_chat_outMenu, outgoingSecondary)
        overrides.put(Theme.key_chat_outViews, outgoingSecondary)
        overrides.put(Theme.key_chat_outInstant, outgoingSecondary)
        overrides.put(Theme.key_chat_outLoader, outgoingSecondary)
        overrides.put(Theme.key_chat_outReplyLine, outgoingSecondary)
        overrides.put(Theme.key_chat_outReplyNameText, outgoingText)
        overrides.put(Theme.key_chat_outReplyMessageText, outgoingSecondary)
        overrides.put(Theme.key_chat_outAudioProgress, outgoingSecondary)
        overrides.put(Theme.key_chat_outAudioSeekbar, outgoingSecondary)
        overrides.put(Theme.key_chat_outVoiceSeekbar, outgoingSecondary)
        overrides.put(Theme.key_chat_outTextSelectionHighlight, withAlpha(outgoingText, 0x35))
        overrides.put(Theme.key_chat_outTextSelectionCursor, outgoingText)

        // Composer, attachment controls, voice recording and emoji keyboard.
        overrides.put(Theme.key_chat_messagePanelBackground, surface)
        overrides.put(Theme.key_chat_messagePanelShadow, background)
        overrides.put(Theme.key_chat_messagePanelText, primaryText)
        overrides.put(Theme.key_chat_messagePanelHint, secondaryText)
        overrides.put(Theme.key_chat_messagePanelIcons, accent)
        overrides.put(Theme.key_chat_messagePanelCursor, accent)
        overrides.put(Theme.key_chat_messagePanelSend, accent)
        overrides.put(Theme.key_chat_messagePanelVoiceLock, accent)
        overrides.put(Theme.key_chat_messagePanelVoiceLockBackground, elevatedSurface)
        overrides.put(Theme.key_chat_messagePanelVoicePressed, accent)
        overrides.put(Theme.key_chat_messagePanelVoiceBackground, elevatedSurface)
        overrides.put(Theme.key_chat_messagePanelVoiceDelete, 0xFFE35D5B.toInt())
        overrides.put(Theme.key_chat_messagePanelVoiceDuration, primaryText)
        overrides.put(Theme.key_chat_recordedVoicePlayPause, accent)
        overrides.put(Theme.key_chat_recordedVoiceProgress, accent)
        overrides.put(Theme.key_chat_recordedVoiceProgressInner, secondaryText)
        overrides.put(Theme.key_chat_recordedVoiceBackground, elevatedSurface)
        overrides.put(Theme.key_chat_recordedVoiceDarkerBackground, surface)
        overrides.put(Theme.key_chat_recordVoiceCancel, accent)
        overrides.put(Theme.key_chat_recordTime, primaryText)
        overrides.put(Theme.key_chat_attachIcon, accent)
        overrides.put(Theme.key_chat_attachActiveTab, accent)
        overrides.put(Theme.key_chat_attachUnactiveTab, secondaryText)
        overrides.put(Theme.key_chat_emojiPanelBackground, surface)
        overrides.put(Theme.key_chat_emojiSearchBackground, elevatedSurface)
        overrides.put(Theme.key_chat_emojiSearchIcon, accent)
        overrides.put(Theme.key_chat_emojiPanelIcon, secondaryText)
        overrides.put(Theme.key_chat_emojiBottomPanelIcon, secondaryText)
        overrides.put(Theme.key_chat_emojiPanelIconSelected, accent)
        overrides.put(Theme.key_chat_emojiPanelStickerPackSelector, accent)
        overrides.put(Theme.key_chat_emojiPanelStickerPackSelectorLine, accent)
        overrides.put(Theme.key_chat_emojiPanelBackspace, accent)
        overrides.put(Theme.key_chat_emojiPanelNewTrending, accent)

        // Reply/search panels and chat overlays follow the same surface/accent pair.
        overrides.put(Theme.key_chat_topPanelBackground, surface)
        overrides.put(Theme.key_chat_topPanelClose, accent)
        overrides.put(Theme.key_chat_topPanelLine, accent)
        overrides.put(Theme.key_chat_topPanelTitle, primaryText)
        overrides.put(Theme.key_chat_topPanelMessage, secondaryText)
        overrides.put(Theme.key_chat_replyPanelIcons, accent)
        overrides.put(Theme.key_chat_replyPanelClose, accent)
        overrides.put(Theme.key_chat_replyPanelName, primaryText)
        overrides.put(Theme.key_chat_replyPanelLine, accent)
        overrides.put(Theme.key_chat_searchPanelIcons, accent)
        overrides.put(Theme.key_chat_searchPanelText, primaryText)
        overrides.put(Theme.key_chat_botKeyboardButtonText, primaryText)
        overrides.put(Theme.key_chat_botKeyboardButtonBackground, elevatedSurface)
        overrides.put(Theme.key_chat_botKeyboardButtonBackgroundPressed, pressed)

        // The selected T7 interface style also drives Telegram's native glass surfaces.
        // Liquid Glass keeps the real blur-backed panels translucent; Material and Minimal
        // use more solid surfaces while preserving the same semantic palette.
        val interfaceStyle = T7DesignSystem.selectedStyle(context)
        val liquidGlass = interfaceStyle == T7DesignSystem.STYLE_LIQUID_GLASS
        val minimal = interfaceStyle == T7DesignSystem.STYLE_MINIMAL
        overrides.put(Theme.key_glass_targetMainTabs, if (liquidGlass) withAlpha(surface, 0x8C) else surface)
        overrides.put(Theme.key_glass_targetMainTopPanel, if (liquidGlass) withAlpha(background, 0x80) else background)
        overrides.put(Theme.key_glass_tabSelected, withAlpha(accent, if (minimal) 0x20 else 0x3D))
        overrides.put(Theme.key_glass_tabSelectedText, accent)
        overrides.put(Theme.key_glass_tabUnselected, secondaryText)
        overrides.put(Theme.key_glass_defaultIcon, accent)
        overrides.put(Theme.key_glass_defaultText, primaryText)

        overrides.put(Theme.key_switchTrackBlueChecked, accent)
        overrides.put(Theme.key_switchTrackBlueThumb, accent)
        overrides.put(Theme.key_featuredStickers_addButton, accent)
        overrides.put(Theme.key_featuredStickers_addButton2, accent)
        overrides.put(Theme.key_featuredStickers_addButtonPressed, pressed)
        overrides.put(Theme.key_chats_actionIcon, accent)
        overrides.put(Theme.key_chats_actionBackground, surface)
        overrides.put(Theme.key_chats_actionPressedBackground, pressed)
        overrides.put(Theme.key_profile_actionIcon, accent)
        overrides.put(Theme.key_profile_actionBackground, surface)
        overrides.put(Theme.key_profile_actionPressedBackground, pressed)

        return overrides
    }

    @JvmStatic
    fun applyTo(colors: SparseIntArray, context: Context?) {
        val overrides = activeOverrides ?: context?.let { buildOverrides(it).also { snapshot -> activeOverrides = snapshot } } ?: return
        for (i in 0 until overrides.size()) {
            colors.put(overrides.keyAt(i), overrides.valueAt(i))
        }
    }

    @JvmStatic
    fun overrideColor(key: Int): Int? {
        val overrides = activeOverrides ?: return null
        val index = overrides.indexOfKey(key)
        return if (index >= 0) overrides.valueAt(index) else null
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
