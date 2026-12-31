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
        Palette("Мята и нефрит", 0xFF09231D.toInt(), 0xFF1E5B57.toInt(), 0xFF5CB9A8.toInt(), 0xFF1B3B38.toInt()),
        Palette("Глубокий океан", 0xFF06282D.toInt(), 0xFF000000.toInt(), 0xFF13858B.toInt(), 0xFF10282A.toInt()),
        Palette("Уголь и графит", 0xFF000000.toInt(), 0xFF404040.toInt(), 0xFF8B959E.toInt(), 0xFF292D32.toInt()),
        Palette("Платиновый монохром", 0xFF05070B.toInt(), 0xFF242A32.toInt(), 0xFFD7E0EA.toInt(), 0xFF151B23.toInt()),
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
        val prefs = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
        val customAccent = prefs.getInt(CUSTOM_ACCENT, 0)
        val legacyPalette = if (customAccent != 0) palette.copy(accent = customAccent) else palette
        val accentOverride = prefs.getInt("t7_accent_color", 0)
        return if (accentOverride != 0) legacyPalette.copy(accent = accentOverride) else legacyPalette
    }

    // Semantic colors are derived from the active palette, including custom HEX accents.
    private fun isLightPalette(palette: Palette): Boolean = isLight(palette.start)
    fun accentColor(context: Context): Int = selectedPalette(context).accent
    fun onAccentColor(context: Context): Int = if (isLight(accentColor(context))) 0xFF17131A.toInt() else 0xFFFFFFFF.toInt()
    fun accentPressedColor(context: Context): Int = withAlpha(accentColor(context), 0x45)
    fun glassTintColor(context: Context): Int = withAlpha(selectedPalette(context).surface, if (isLightPalette(selectedPalette(context))) 0x8C else 0x80)
    fun rimColor(context: Context): Int = withAlpha(accentColor(context), 0x72)
    fun highlightColor(context: Context): Int = withAlpha(if (isLightPalette(selectedPalette(context))) 0xFFFFFFFF.toInt() else mix(accentColor(context), 0xFFFFFFFF.toInt(), 0.55f), 0x55)
    private fun defaultBackgroundGradientColors(palette: Palette): IntArray =
        if (isLightPalette(palette)) intArrayOf(
            mix(palette.start, palette.end, 0.12f),
            mix(palette.end, 0xFFFFFFFF.toInt(), 0.78f),
            0xFFF4F8F7.toInt()
        ) else intArrayOf(
            mix(palette.start, 0xFF000000.toInt(), 0.68f),
            mix(palette.end, 0xFF000000.toInt(), 0.78f),
            0xFF050507.toInt()
        )

    fun backgroundGradientColors(context: Context): IntArray {
        val prefs = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
        val categoryBackground = prefs.getInt("t7_palette_app_bg", 0)
        val backgroundOverride = if (categoryBackground != 0) categoryBackground else prefs.getInt("t7_bg_color", 0)
        if (backgroundOverride != 0) return intArrayOf(backgroundOverride, backgroundOverride, backgroundOverride)
        return defaultBackgroundGradientColors(selectedPalette(context))
    }
    fun backgroundColor(context: Context): Int = backgroundGradientColors(context)[1]
    private fun defaultChatBackgroundColor(context: Context): Int {
        val palette = selectedPalette(context)
        return if (isLightPalette(palette)) mix(palette.start, palette.end, 0.12f)
        else mix(palette.start, 0xFF000000.toInt(), 0.68f)
    }

    /**
     * Resolve Auto from the active T7 theme (including global accent/background choices).
     * This is the single source used by both palette previews and Telegram's color table.
     */
    fun autoColorForCategory(context: Context, key: String): Int {
        val palette = selectedPalette(context)
        val accent = palette.accent
        val surface = surfaceColor(context)
        return when (key) {
            "t7_palette_my_msg",
            "t7_palette_links",
            "t7_palette_send_buttons",
            "t7_palette_unread" -> accent
            "t7_palette_peer_msg" -> mix(surface, 0xFFFFFFFF.toInt(), 0.075f)
            "t7_palette_text_my" -> if (isLight(accent)) 0xFF17131A.toInt() else 0xFFFFFFFF.toInt()
            "t7_palette_text_peer",
            "t7_palette_chat_names" -> primaryTextColor(context)
            "t7_palette_chat_text" -> secondaryTextColor(context)
            "t7_palette_chat_bg" -> defaultChatBackgroundColor(context)
            "t7_palette_app_bg" -> {
                val globalBackground = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
                    .getInt("t7_bg_color", 0)
                if (globalBackground != 0) globalBackground
                else defaultBackgroundGradientColors(palette)[0]
            }
            else -> accent
        }
    }
    fun surfaceColor(context: Context): Int {
        val palette = selectedPalette(context)
        return if (isLightPalette(palette)) mix(palette.surface, 0xFFFFFFFF.toInt(), 0.88f) else palette.surface
    }
    fun strokeColor(context: Context): Int = withAlpha(accentColor(context), 0x48)
    fun primaryTextColor(context: Context): Int = if (isLightPalette(selectedPalette(context))) 0xFF172321.toInt() else 0xFFF4F1F5.toInt()
    fun secondaryTextColor(context: Context): Int = if (isLightPalette(selectedPalette(context))) 0xFF52625F.toInt() else 0xFFAAA4AE.toInt()
    fun dangerColor(context: Context): Int = 0xFFE35D5B.toInt()

    @JvmStatic
    @JvmOverloads
    fun apply(context: Context, refreshBackground: Boolean = false) {
        // Publish the new immutable palette snapshot before Telegram rebuilds its color table.
        activeOverrides = buildOverrides(context)
        // Theme.refreshThemeColors publishes the table, updates shared paints/drawables,
        // and posts didSetNewTheme so every live fragment refreshes its ThemeBind bindings.
        // Pass the background-change flag through to Telegram's chat-theme refresh as well
        // as enabling wallpaper reload. This recalculates wallpaper-dependent service colors
        // in an already-open chat instead of leaving the old palette until navigation.
        Theme.refreshThemeColors(refreshBackground, !refreshBackground)
    }

    private fun buildOverrides(context: Context): SparseIntArray {
        val overrides = SparseIntArray()
        val palette = selectedPalette(context)
        val accent = palette.accent
        val surface = surfaceColor(context)
        val backgroundGradient = backgroundGradientColors(context)
        val background = backgroundGradient[0]
        val primaryText = primaryTextColor(context)
        val secondaryText = secondaryTextColor(context)
        val t7Prefs = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
        fun paletteOverride(key: String): Int {
            val value = if (t7Prefs.contains(key)) t7Prefs.getInt(key, 0) else 0
            return if (value != 0) value else autoColorForCategory(context, key)
        }
        val myBubble = paletteOverride("t7_palette_my_msg")
        val peerBubble = paletteOverride("t7_palette_peer_msg")
        val myMessageText = paletteOverride("t7_palette_text_my")
        val peerMessageText = paletteOverride("t7_palette_text_peer")
        val messageLinks = paletteOverride("t7_palette_links")
        val sendButtons = paletteOverride("t7_palette_send_buttons")
        val unreadBadges = paletteOverride("t7_palette_unread")
        val chatNames = paletteOverride("t7_palette_chat_names")
        val chatListText = paletteOverride("t7_palette_chat_text")
        val chatBackground = paletteOverride("t7_palette_chat_bg")
        val appBackground = paletteOverride("t7_palette_app_bg")
        val elevatedSurface = mix(surface, 0xFFFFFFFF.toInt(), 0.075f)
        val outgoingText = if (isLight(myBubble)) 0xFF17131A.toInt() else 0xFFFFFFFF.toInt()
        val outgoingSecondary = if (isLight(myBubble)) 0xFF49434A.toInt() else 0xFFE9E2EA.toInt()
        val pressed = withAlpha(accent, 0x35)
        val selector = withAlpha(accent, 0x2E)

        // One coordinated surface system: chat, composer, emoji panel, tabs and top bars
        // use the same selected palette instead of retaining unrelated Telegram defaults.
        overrides.put(Theme.key_windowBackgroundGray, appBackground)
        overrides.put(Theme.key_windowBackgroundWhite, surface)
        // Keep checked controls in the selected T7 accent instead of Telegram's stock blue.
        overrides.put(Theme.key_windowBackgroundChecked, mix(surface, accent, 0.26f))
        overrides.put(Theme.key_windowBackgroundUnchecked, surface)
        overrides.put(Theme.key_actionBarDefault, appBackground)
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
        overrides.put(Theme.key_chats_name, chatNames)
        overrides.put(Theme.key_chats_message, chatListText)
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
        overrides.put(Theme.key_chat_wallpaper, chatBackground)
        overrides.put(Theme.key_chat_wallpaper_gradient_to1, chatBackground)
        overrides.put(Theme.key_chat_wallpaper_gradient_to2, chatBackground)
        overrides.put(Theme.key_chat_wallpaper_gradient_to3, chatBackground)
        overrides.put(Theme.key_chat_inBubble, peerBubble)
        overrides.put(Theme.key_chat_inBubbleSelected, mix(peerBubble, accent, 0.16f))
        overrides.put(Theme.key_chat_outBubble, myBubble)
        overrides.put(Theme.key_chat_outBubbleGradient1, myBubble)
        overrides.put(Theme.key_chat_outBubbleGradient2, mix(myBubble, 0xFFFFFFFF.toInt(), 0.13f))
        overrides.put(Theme.key_chat_outBubbleGradient3, myBubble)
        overrides.put(Theme.key_chat_messageTextIn, peerMessageText)
        overrides.put(Theme.key_chat_messageTextOut, myMessageText)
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
        overrides.put(Theme.key_chat_compact_inputGlassOutline, withAlpha(accent, 0xA0))
        overrides.put(Theme.key_chat_compact_buttonGlassOutline, withAlpha(accent, 0x78))
        overrides.put(Theme.key_chat_messagePanelShadow, background)
        overrides.put(Theme.key_chat_messagePanelText, primaryText)
        overrides.put(Theme.key_chat_messagePanelHint, secondaryText)
        overrides.put(Theme.key_chat_messagePanelIcons, sendButtons)
        overrides.put(Theme.key_chat_messagePanelCursor, accent)
        overrides.put(Theme.key_chat_messagePanelSend, sendButtons)
        overrides.put(Theme.key_chat_messagePanelVoiceLock, accent)
        overrides.put(Theme.key_chat_messagePanelVoiceLockBackground, elevatedSurface)
        overrides.put(Theme.key_chat_messagePanelVoicePressed, sendButtons)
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
        overrides.put(Theme.key_glass_targetMainTabs, if (liquidGlass) withAlpha(mix(surface, accent, 0.24f), 0x68) else surface)
        overrides.put(Theme.key_glass_targetMainTopPanel, if (liquidGlass) withAlpha(mix(background, accent, 0.18f), 0x68) else background)
        overrides.put(Theme.key_glass_tabSelected, withAlpha(accent, if (minimal) 0x20 else 0x55))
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

        // Complete the remaining Telegram color families used by provider-backed screens.
        val onAccent = onAccentColor(context)
        val disabled = withAlpha(secondaryText, 0x66)
        overrides.put(Theme.key_windowBackgroundWhiteBlueText3, accent)
        overrides.put(Theme.key_windowBackgroundWhiteBlueText5, accent)
        overrides.put(Theme.key_windowBackgroundWhiteBlueText6, accent)
        overrides.put(Theme.key_windowBackgroundWhiteBlueText7, accent)
        overrides.put(Theme.key_windowBackgroundWhiteGreenText, accent)
        overrides.put(Theme.key_windowBackgroundWhiteGrayText5, secondaryText)
        overrides.put(Theme.key_windowBackgroundWhiteGrayText6, secondaryText)
        overrides.put(Theme.key_windowBackgroundWhiteGrayText7, secondaryText)
        overrides.put(Theme.key_windowBackgroundWhiteGrayText8, secondaryText)
        overrides.put(Theme.key_windowBackgroundWhiteHintText, secondaryText)

        // Native Telegram dialogs, sheets and form controls.
        overrides.put(Theme.key_dialogBackground, surface)
        overrides.put(Theme.key_dialogBackgroundGray, elevatedSurface)
        overrides.put(Theme.key_dialogTextBlack, primaryText)
        overrides.put(Theme.key_dialogTextLink, accent)
        overrides.put(Theme.key_dialogTextBlue, accent)
        overrides.put(Theme.key_dialogTextBlue2, accent)
        overrides.put(Theme.key_dialogTextBlue4, accent)
        overrides.put(Theme.key_dialogTextGray, secondaryText)
        overrides.put(Theme.key_dialogTextGray2, secondaryText)
        overrides.put(Theme.key_dialogTextGray3, secondaryText)
        overrides.put(Theme.key_dialogTextGray4, disabled)
        overrides.put(Theme.key_dialogTextHint, secondaryText)
        overrides.put(Theme.key_dialogInputField, withAlpha(primaryText, 0x16))
        overrides.put(Theme.key_dialogInputFieldActivated, accent)
        overrides.put(Theme.key_dialogCheckboxSquareBackground, accent)
        overrides.put(Theme.key_dialogCheckboxSquareCheck, onAccent)
        overrides.put(Theme.key_dialogCheckboxSquareUnchecked, withAlpha(secondaryText, 0x60))
        overrides.put(Theme.key_dialogCheckboxSquareDisabled, disabled)
        overrides.put(Theme.key_dialogRoundCheckBox, accent)
        overrides.put(Theme.key_dialogRoundCheckBoxCheck, onAccent)
        overrides.put(Theme.key_dialogRadioBackground, withAlpha(secondaryText, 0x70))
        overrides.put(Theme.key_dialogRadioBackgroundChecked, accent)
        overrides.put(Theme.key_dialogLineProgress, accent)
        overrides.put(Theme.key_dialogLineProgressBackground, withAlpha(accent, 0x28))
        overrides.put(Theme.key_dialogButton, accent)
        overrides.put(Theme.key_dialogButtonSelector, selector)
        overrides.put(Theme.key_dialogIcon, accent)
        overrides.put(Theme.key_dialogTopBackground, background)
        overrides.put(Theme.key_dialogSearchBackground, elevatedSurface)
        overrides.put(Theme.key_dialogSearchHint, secondaryText)
        overrides.put(Theme.key_dialogSearchIcon, accent)
        overrides.put(Theme.key_dialogSearchText, primaryText)
        overrides.put(Theme.key_dialogFloatingButton, accent)
        overrides.put(Theme.key_dialogFloatingButtonPressed, pressed)
        overrides.put(Theme.key_dialogFloatingIcon, onAccent)
        overrides.put(Theme.key_dialogShadowLine, withAlpha(primaryText, 0x20))
        overrides.put(Theme.key_dialogGiftsBackground, elevatedSurface)
        overrides.put(Theme.key_dialogGiftsTabText, accent)

        // All Telegram switch, checkbox and radio variants share the T7 accent.
        overrides.put(Theme.key_switchTrack, withAlpha(secondaryText, 0x60))
        overrides.put(Theme.key_switchTrackChecked, accent)
        overrides.put(Theme.key_switchTrackBlue, withAlpha(secondaryText, 0x60))
        overrides.put(Theme.key_switchTrackBlueChecked, accent)
        overrides.put(Theme.key_switchTrackBlueThumb, primaryText)
        overrides.put(Theme.key_switchTrackBlueThumbChecked, onAccent)
        overrides.put(Theme.key_switchTrackBlueSelector, selector)
        overrides.put(Theme.key_switchTrackBlueSelectorChecked, selector)
        overrides.put(Theme.key_switch2Track, withAlpha(secondaryText, 0x60))
        overrides.put(Theme.key_switch2TrackChecked, accent)
        overrides.put(Theme.key_checkboxSquareBackground, accent)
        overrides.put(Theme.key_checkboxSquareCheck, onAccent)
        overrides.put(Theme.key_checkboxSquareUnchecked, withAlpha(secondaryText, 0x70))
        overrides.put(Theme.key_checkboxSquareDisabled, disabled)
        overrides.put(Theme.key_checkbox, accent)
        overrides.put(Theme.key_checkboxDisabled, disabled)
        overrides.put(Theme.key_checkboxCheck, onAccent)
        overrides.put(Theme.key_radioBackground, withAlpha(secondaryText, 0x70))
        overrides.put(Theme.key_radioBackgroundChecked, accent)

        // Archive, pull-to-archive, unread counters and Telegram settings icons.
        overrides.put(Theme.key_avatar_backgroundArchived, accent)
        overrides.put(Theme.key_avatar_backgroundArchivedHidden, withAlpha(accent, 0x80))
        overrides.put(Theme.key_actionBarDefaultArchived, surface)
        overrides.put(Theme.key_actionBarDefaultArchivedSelector, selector)
        overrides.put(Theme.key_actionBarDefaultArchivedIcon, accent)
        overrides.put(Theme.key_actionBarDefaultArchivedTitle, primaryText)
        overrides.put(Theme.key_actionBarDefaultArchivedSearch, primaryText)
        overrides.put(Theme.key_actionBarDefaultArchivedSearchPlaceholder, secondaryText)
        overrides.put(Theme.key_chats_unreadCounter, unreadBadges)
        overrides.put(Theme.key_chats_unreadCounterMuted, withAlpha(unreadBadges, 0x80))
        overrides.put(Theme.key_chats_unreadCounterText, onAccent)
        overrides.put(Theme.key_chats_nameArchived, primaryText)
        overrides.put(Theme.key_chats_archiveBackground, withAlpha(accent, 0x30))
        overrides.put(Theme.key_chats_archivePinBackground, withAlpha(accent, 0x48))
        overrides.put(Theme.key_chats_archiveIcon, accent)
        overrides.put(Theme.key_chats_archiveText, primaryText)
        overrides.put(Theme.key_chats_messageArchived, secondaryText)
        overrides.put(Theme.key_chats_nameMessageArchived, secondaryText)
        overrides.put(Theme.key_chats_nameMessageArchived_threeLines, secondaryText)
        overrides.put(Theme.key_chats_archivePullDownBackground, withAlpha(accent, 0x32))
        overrides.put(Theme.key_chats_archivePullDownBackgroundActive, withAlpha(accent, 0x58))
        overrides.put(Theme.key_chats_tabUnreadActiveBackground, accent)
        overrides.put(Theme.key_chats_tabUnreadUnactiveBackground, withAlpha(accent, 0x55))
        overrides.put(Theme.key_chats_secretIcon, accent)
        overrides.put(Theme.key_chats_pinnedIcon, accent)
        overrides.put(Theme.key_chats_muteIcon, secondaryText)
        overrides.put(Theme.key_chats_mentionIcon, accent)
        overrides.put(Theme.key_chats_menuItemText, primaryText)
        overrides.put(Theme.key_chats_menuItemIcon, accent)
        overrides.put(Theme.key_chats_sentCheck, outgoingSecondary)
        overrides.put(Theme.key_chats_actionMessage, primaryText)
        overrides.put(Theme.key_topics_unreadCounter, accent)
        overrides.put(Theme.key_topics_unreadCounterMuted, withAlpha(accent, 0x80))
        overrides.put(Theme.key_picker_badge, accent)
        overrides.put(Theme.key_picker_badgeText, onAccent)

        // Read receipts, links and service actions.
        overrides.put(Theme.key_chat_outSentCheckSelected, outgoingSecondary)
        overrides.put(Theme.key_chat_outSentCheckReadSelected, outgoingSecondary)
        overrides.put(Theme.key_chat_outSentClock, outgoingSecondary)
        overrides.put(Theme.key_chat_outSentClockSelected, outgoingSecondary)
        overrides.put(Theme.key_chat_messageLinkIn, messageLinks)
        overrides.put(Theme.key_chat_messageLinkOut, messageLinks)
        overrides.put(Theme.key_chat_serviceLink, messageLinks)
        overrides.put(Theme.key_chat_attachPermissionText, accent)
        overrides.put(Theme.key_chat_attachContactText, accent)
        overrides.put(Theme.key_chat_inGreenCall, accent)
        overrides.put(Theme.key_chat_outGreenCall, outgoingSecondary)
        overrides.put(Theme.key_chat_outMediaIconSelected, outgoingSecondary)
        overrides.put(Theme.key_chat_outPreviewInstantText, outgoingSecondary)
        overrides.put(Theme.key_chat_outForwardedNameText, outgoingText)
        overrides.put(Theme.key_chat_outViaBotNameText, outgoingText)
        overrides.put(Theme.key_chat_outReplyMediaMessageText, outgoingSecondary)
        overrides.put(Theme.key_chat_outReplyMediaMessageSelectedText, outgoingSecondary)
        overrides.put(Theme.key_chat_outSiteNameText, outgoingText)
        overrides.put(Theme.key_chat_outContactNameText, outgoingText)
        overrides.put(Theme.key_chat_outContactPhoneText, outgoingSecondary)
        overrides.put(Theme.key_chat_outContactPhoneSelectedText, outgoingSecondary)
        overrides.put(Theme.key_chat_outAudioPerformerText, outgoingSecondary)
        overrides.put(Theme.key_chat_outAudioPerformerSelectedText, outgoingSecondary)
        overrides.put(Theme.key_chat_outTimeSelectedText, outgoingSecondary)
        overrides.put(Theme.key_chat_outAdminText, outgoingSecondary)
        overrides.put(Theme.key_chat_outAdminSelectedText, outgoingSecondary)
        overrides.put(Theme.key_chat_inMediaIcon, accent)
        overrides.put(Theme.key_chat_inMediaIconSelected, accent)
        overrides.put(Theme.key_chat_serviceText, primaryText)
        overrides.put(Theme.key_chat_serviceIcon, accent)
        overrides.put(Theme.key_chat_sentErrorIcon, dangerColor(context))
        overrides.put(Theme.key_chat_previewGameText, accent)
        overrides.put(Theme.key_chat_inPreviewInstantText, accent)
        overrides.put(Theme.key_chat_secretTimeText, secondaryText)
        overrides.put(Theme.key_chat_inForwardedNameText, accent)
        overrides.put(Theme.key_chat_inPsaNameText, accent)
        overrides.put(Theme.key_chat_inViaBotNameText, accent)
        overrides.put(Theme.key_chat_stickerViaBotNameText, accent)
        overrides.put(Theme.key_chat_inReplyNameText, accent)
        overrides.put(Theme.key_chat_stickerReplyNameText, accent)
        overrides.put(Theme.key_chat_inReplyMessageText, secondaryText)
        overrides.put(Theme.key_chat_stickerReplyMessageText, secondaryText)
        overrides.put(Theme.key_chat_inSiteNameText, accent)
        overrides.put(Theme.key_chat_inContactNameText, primaryText)
        overrides.put(Theme.key_chat_inContactPhoneText, accent)
        overrides.put(Theme.key_chat_inContactPhoneSelectedText, accent)
        overrides.put(Theme.key_chat_mediaProgress, accent)
        overrides.put(Theme.key_chat_inAudioProgress, accent)
        overrides.put(Theme.key_chat_inAudioSelectedProgress, accent)
        overrides.put(Theme.key_chat_inAdminText, accent)
        overrides.put(Theme.key_chat_inAdminSelectedText, accent)
        overrides.put(Theme.key_chat_inTimeText, secondaryText)
        overrides.put(Theme.key_chat_inTimeSelectedText, secondaryText)
        overrides.put(Theme.key_chat_inAudioPerformerText, secondaryText)
        overrides.put(Theme.key_chat_inAudioPerformerSelectedText, secondaryText)
        overrides.put(Theme.key_chat_inAudioTitleText, primaryText)
        overrides.put(Theme.key_chat_inAudioDurationText, secondaryText)
        overrides.put(Theme.key_chat_inAudioDurationSelectedText, secondaryText)
        overrides.put(Theme.key_chat_inFileProgress, accent)
        overrides.put(Theme.key_chat_inFileProgressSelected, accent)
        overrides.put(Theme.key_chat_inFileNameText, primaryText)
        overrides.put(Theme.key_chat_inFileInfoText, secondaryText)
        overrides.put(Theme.key_chat_inFileInfoSelectedText, secondaryText)
        overrides.put(Theme.key_chat_inVenueInfoText, secondaryText)
        overrides.put(Theme.key_chat_inVenueInfoSelectedText, secondaryText)
        overrides.put(Theme.key_chat_mediaInfoText, secondaryText)
        overrides.put(Theme.key_chat_unreadMessagesStartArrowIcon, accent)
        overrides.put(Theme.key_chat_unreadMessagesStartText, primaryText)
        overrides.put(Theme.key_chat_unreadMessagesStartBackground, withAlpha(accent, 0x28))
        overrides.put(Theme.key_chat_inlineResultIcon, accent)
        overrides.put(Theme.key_chat_emojiPanelStickerSetNameIcon, accent)
        overrides.put(Theme.key_chat_goDownButton, accent)
        overrides.put(Theme.key_chat_goDownButtonCounter, onAccent)
        overrides.put(Theme.key_chat_goDownButtonCounterBackground, accent)
        overrides.put(Theme.key_chat_editMediaButton, accent)
        overrides.put(Theme.key_chat_msgIvButtonSuccessIn, accent)
        overrides.put(Theme.key_chat_msgIvButtonSuccessInPressed, pressed)
        overrides.put(Theme.key_chat_msgIvButtonSuccessInText, onAccent)
        overrides.put(Theme.key_chat_msgIvButtonSuccessOut, accent)
        overrides.put(Theme.key_chat_msgIvButtonSuccessOutPressed, pressed)
        overrides.put(Theme.key_chat_msgIvButtonSuccessOutText, onAccent)
        overrides.put(Theme.key_chat_botSwitchToInlineText, accent)

        // Premium, Business and Stars use the T7 palette instead of Telegram's blue/violet.
        val accentSoft = mix(accent, 0xFFFFFFFF.toInt(), 0.18f)
        val accentDeep = mix(accent, 0xFF000000.toInt(), 0.18f)
        val premiumBackground = mix(surface, accent, 0.16f)
        overrides.put(Theme.key_premiumGradient0, accent)
        overrides.put(Theme.key_premiumGradient1, accentSoft)
        overrides.put(Theme.key_premiumGradient2, accent)
        overrides.put(Theme.key_premiumGradient3, accentDeep)
        overrides.put(Theme.key_premiumGradient4, accent)
        overrides.put(Theme.key_premiumGradientBackground1, premiumBackground)
        overrides.put(Theme.key_premiumGradientBackground2, mix(surface, accent, 0.10f))
        overrides.put(Theme.key_premiumGradientBackground3, mix(surface, accent, 0.22f))
        overrides.put(Theme.key_premiumGradientBackground4, mix(surface, accent, 0.08f))
        overrides.put(Theme.key_premiumGradientBackgroundOverlay, withAlpha(accent, 0x24))
        overrides.put(Theme.key_premiumStartSmallStarsColor, accentSoft)
        overrides.put(Theme.key_premiumStarGradient1, accent)
        overrides.put(Theme.key_premiumStarGradient2, accentSoft)
        overrides.put(Theme.key_premiumCoinGradient1, accent)
        overrides.put(Theme.key_premiumCoinGradient2, accentSoft)
        overrides.put(Theme.key_premiumGradientBottomSheet1, accentDeep)
        overrides.put(Theme.key_premiumGradientBottomSheet2, accent)
        overrides.put(Theme.key_premiumGradientBottomSheet3, accentSoft)
        overrides.put(Theme.key_starsGradient1, accent)
        overrides.put(Theme.key_starsGradient2, accentSoft)
        overrides.put(Theme.key_gift_ribbon, accent)
        overrides.put(Theme.key_gift_ribbon_soldout, secondaryText)
        overrides.put(Theme.key_featuredStickers_addedIcon, accent)
        overrides.put(Theme.key_featuredStickers_buttonText, onAccent)
        overrides.put(Theme.key_featuredStickers_unread, accent)
        overrides.put(Theme.key_telegram_color, accent)
        overrides.put(Theme.key_telegram_color_text, onAccent)
        overrides.put(Theme.key_share_linkText, accent)
        overrides.put(Theme.key_share_linkBackground, withAlpha(accent, 0x22))
        overrides.put(Theme.key_reactionStarSelector, withAlpha(accent, 0x35))
        overrides.put(Theme.key_stories_circle_dialog1, accent)
        overrides.put(Theme.key_stories_circle_dialog2, accentSoft)
        overrides.put(Theme.key_premiumStartSmallStarsColor2, accentSoft)
        overrides.put(Theme.key_telegram_color_dialogsLogo, accent)

        // Profile headers and verified/status markers use the same palette family.
        overrides.put(Theme.key_avatar_backgroundInProfileBlue, accent)
        overrides.put(Theme.key_avatar_subtitleInProfileBlue, accent)
        overrides.put(Theme.key_profile_creatorIcon, accent)
        overrides.put(Theme.key_profile_title, primaryText)
        overrides.put(Theme.key_profile_verifiedBackground, accent)
        overrides.put(Theme.key_profile_verifiedCheck, onAccent)
        overrides.put(Theme.key_profile_status, accent)
        overrides.put(Theme.key_profile_tabText, secondaryText)
        overrides.put(Theme.key_profile_tabSelectedText, accent)
        overrides.put(Theme.key_profile_tabSelectedLine, accent)
        overrides.put(Theme.key_profile_tabSelector, withAlpha(accent, 0x28))

        // Voice/video call screens contain their own blue/green gradients and controls.
        overrides.put(Theme.key_returnToCallBackground, accent)
        overrides.put(Theme.key_returnToCallMutedBackground, withAlpha(accent, 0x80))
        overrides.put(Theme.key_returnToCallText, onAccent)
        overrides.put(Theme.key_voipgroup_listSelector, selector)
        overrides.put(Theme.key_voipgroup_inviteMembersBackground, accent)
        overrides.put(Theme.key_voipgroup_actionBar, surface)
        overrides.put(Theme.key_voipgroup_actionBarItems, accent)
        overrides.put(Theme.key_voipgroup_actionBarItemsSelector, selector)
        overrides.put(Theme.key_voipgroup_actionBarUnscrolled, surface)
        overrides.put(Theme.key_voipgroup_listViewBackgroundUnscrolled, background)
        overrides.put(Theme.key_voipgroup_lastSeenTextUnscrolled, secondaryText)
        overrides.put(Theme.key_voipgroup_mutedIconUnscrolled, secondaryText)
        overrides.put(Theme.key_voipgroup_nameText, primaryText)
        overrides.put(Theme.key_voipgroup_lastSeenText, secondaryText)
        overrides.put(Theme.key_voipgroup_listeningText, accent)
        overrides.put(Theme.key_voipgroup_speakingText, accentSoft)
        overrides.put(Theme.key_voipgroup_mutedIcon, secondaryText)
        overrides.put(Theme.key_voipgroup_mutedByAdminIcon, dangerColor(context))
        overrides.put(Theme.key_voipgroup_listViewBackground, background)
        overrides.put(Theme.key_voipgroup_dialogBackground, elevatedSurface)
        overrides.put(Theme.key_voipgroup_leaveCallMenu, dangerColor(context))
        overrides.put(Theme.key_voipgroup_checkMenu, accent)
        overrides.put(Theme.key_voipgroup_soundButton, elevatedSurface)
        overrides.put(Theme.key_voipgroup_soundButtonActive, accent)
        overrides.put(Theme.key_voipgroup_soundButtonActiveScrolled, accent)
        overrides.put(Theme.key_voipgroup_soundButton2, elevatedSurface)
        overrides.put(Theme.key_voipgroup_soundButtonActive2, accent)
        overrides.put(Theme.key_voipgroup_soundButtonActive2Scrolled, accent)
        overrides.put(Theme.key_voipgroup_leaveButton, dangerColor(context))
        overrides.put(Theme.key_voipgroup_leaveButtonScrolled, dangerColor(context))
        overrides.put(Theme.key_voipgroup_muteButton, elevatedSurface)
        overrides.put(Theme.key_voipgroup_muteButton2, elevatedSurface)
        overrides.put(Theme.key_voipgroup_muteButton3, elevatedSurface)
        overrides.put(Theme.key_voipgroup_unmuteButton, accent)
        overrides.put(Theme.key_voipgroup_unmuteButton2, accent)
        overrides.put(Theme.key_voipgroup_disabledButton, disabled)
        overrides.put(Theme.key_voipgroup_rtmpButton, accent)
        overrides.put(Theme.key_voipgroup_disabledButtonActive, withAlpha(accent, 0x55))
        overrides.put(Theme.key_voipgroup_disabledButtonActiveScrolled, withAlpha(accent, 0x55))
        overrides.put(Theme.key_voipgroup_connectingProgress, accent)
        overrides.put(Theme.key_voipgroup_scrollUp, accent)
        overrides.put(Theme.key_voipgroup_searchPlaceholder, secondaryText)
        overrides.put(Theme.key_voipgroup_searchBackground, elevatedSurface)
        overrides.put(Theme.key_voipgroup_searchText, primaryText)
        overrides.put(Theme.key_voipgroup_overlayGreen1, accent)
        overrides.put(Theme.key_voipgroup_overlayGreen2, accentSoft)
        overrides.put(Theme.key_voipgroup_overlayBlue1, accent)
        overrides.put(Theme.key_voipgroup_overlayBlue2, accentSoft)
        overrides.put(Theme.key_voipgroup_topPanelGreen1, accent)
        overrides.put(Theme.key_voipgroup_topPanelGreen2, accentSoft)
        overrides.put(Theme.key_voipgroup_topPanelBlue1, accent)
        overrides.put(Theme.key_voipgroup_topPanelBlue2, accentSoft)
        overrides.put(Theme.key_voipgroup_topPanelGray, elevatedSurface)
        overrides.put(Theme.key_voipgroup_overlayAlertGradientMuted, elevatedSurface)
        overrides.put(Theme.key_voipgroup_overlayAlertGradientMuted2, surface)
        overrides.put(Theme.key_voipgroup_overlayAlertGradientUnmuted, accent)
        overrides.put(Theme.key_voipgroup_overlayAlertGradientUnmuted2, accentSoft)
        overrides.put(Theme.key_voipgroup_overlayAlertMutedByAdmin, dangerColor(context))
        overrides.put(Theme.key_voipgroup_overlayAlertMutedByAdmin2, accentDeep)
        overrides.put(Theme.key_voipgroup_mutedByAdminGradient, dangerColor(context))
        overrides.put(Theme.key_voipgroup_mutedByAdminGradient2, accentDeep)
        overrides.put(Theme.key_voipgroup_mutedByAdminGradient3, accent)
        overrides.put(Theme.key_voipgroup_mutedByAdminMuteButton, dangerColor(context))
        overrides.put(Theme.key_voipgroup_mutedByAdminMuteButtonDisabled, disabled)
        overrides.put(Theme.key_voipgroup_windowBackgroundWhiteInputField, elevatedSurface)
        overrides.put(Theme.key_voipgroup_windowBackgroundWhiteInputFieldActivated, accent)
        overrides.put(Theme.key_calls_callReceivedGreenIcon, accent)
        overrides.put(Theme.key_calls_callReceivedRedIcon, dangerColor(context))

        // T7 palette also owns outgoing message gradient accents and call-to-action chips.
        overrides.put(Theme.key_chat_outBubbleGradient1, myBubble)
        overrides.put(Theme.key_chat_outBubbleGradient2, mix(myBubble, 0xFFFFFFFF.toInt(), 0.13f))
        overrides.put(Theme.key_chat_outBubbleGradient3, myBubble)
        overrides.put(Theme.key_chat_outBubbleGradientAnimated, myBubble)
        overrides.put(Theme.key_chat_outBubbleGradientSelectedOverlay, withAlpha(onAccent, 0x20))
        overrides.put(Theme.key_chat_outMediaIcon, outgoingText)
        overrides.put(Theme.key_chat_outLocationIcon, outgoingText)
        overrides.put(Theme.key_chat_outContactIcon, outgoingText)
        overrides.put(Theme.key_chat_inLocationIcon, accent)
        overrides.put(Theme.key_chat_inContactIcon, accent)
        overrides.put(Theme.key_chat_mediaLoaderPhotoIcon, accent)
        overrides.put(Theme.key_chat_mediaLoaderPhotoIconSelected, onAccent)
        overrides.put(Theme.key_chat_recordedVoiceProgress, accent)
        overrides.put(Theme.key_chat_recordedVoiceProgressInner, withAlpha(accent, 0x55))
        overrides.put(Theme.key_chat_outReactionButtonBackground, withAlpha(accent, 0x22))
        overrides.put(Theme.key_chat_emojiSearchBackground, elevatedSurface)
        overrides.put(Theme.key_chat_emojiSearchIcon, accent)
        overrides.put(Theme.key_actionBarDefaultSearch, primaryText)
        overrides.put(Theme.key_actionBarDefaultSearchPlaceholder, secondaryText)
        overrides.put(Theme.key_picker_enabledButton, accent)
        overrides.put(Theme.key_picker_disabledButton, disabled)
        overrides.put(Theme.key_files_folderIcon, accent)
        overrides.put(Theme.key_files_folderIconBackground, withAlpha(accent, 0x24))
        overrides.put(Theme.key_sharedMedia_linkPlaceholder, accent)
        overrides.put(Theme.key_sharedMedia_linkPlaceholderText, secondaryText)
        overrides.put(Theme.key_sharedMedia_photoPlaceholder, elevatedSurface)
        overrides.put(Theme.key_statisticChartInactivePickerChart, secondaryText)
        overrides.put(Theme.key_statisticChartActivePickerChart, accent)
        overrides.put(Theme.key_share_icon, accent)
        overrides.put(Theme.key_color_lightblue, accentSoft)
        overrides.put(Theme.key_color_blue, accent)
        overrides.put(Theme.key_color_green, accent)
        overrides.put(Theme.key_color_lightgreen, accentSoft)
        overrides.put(Theme.key_color_red, dangerColor(context))
        overrides.put(Theme.key_color_orange, accent)
        overrides.put(Theme.key_color_yellow, accentSoft)
        overrides.put(Theme.key_color_purple, accent)
        overrides.put(Theme.key_color_cyan, accentSoft)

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
