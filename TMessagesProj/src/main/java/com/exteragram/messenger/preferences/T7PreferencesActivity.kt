/*
 * T7 settings entry point.
 * The underlying exteraGram code and its notices remain intact.
 * Licensed under GPL-3.0-or-later; see repository ADDITIONAL_TERMS.md.
 */
package com.exteragram.messenger.preferences

import android.content.Context
import android.view.View
import com.exteragram.messenger.T7GhostMode
import org.telegram.messenger.MessagesStorage
import org.telegram.messenger.R
import org.telegram.tgnet.TLRPC
import org.telegram.ui.ActionBar.AlertDialog
import org.telegram.ui.Components.UItem
import org.telegram.ui.Components.UniversalAdapter
import java.util.ArrayList

class T7PreferencesActivity : BasePreferencesActivity() {

    private enum class PreferenceItem {
        GHOST_MODE,
        GHOST_READ_RECEIPTS,
        GHOST_ONLINE_STATUS,
        GHOST_TYPING,
        SAVE_DELETED_MESSAGES,
        OPEN_MESSAGE_HISTORY,
        CLEAR_MESSAGE_HISTORY,
        GRADIENT_1, GRADIENT_2, GRADIENT_3, GRADIENT_4, GRADIENT_5, GRADIENT_6,
        GRADIENT_7, GRADIENT_8, GRADIENT_9, GRADIENT_10, GRADIENT_11, GRADIENT_12
    }

    private val preferences by lazy {
        context.getSharedPreferences("t7_settings", Context.MODE_PRIVATE)
    }

    private val historyPreferences by lazy {
        context.getSharedPreferences("t7_history", Context.MODE_PRIVATE)
    }

    override fun getTitle(): String = context.getString(R.string.T7SettingsTitle)

    override fun fillItems(items: ArrayList<UItem>, adapter: UniversalAdapter) {
        val selected = preferences.getInt(KEY_SELECTED_GRADIENT, 0)
        val ghostEnabled = T7GhostMode.isEnabled()

        items.add(UItem.asHeader(context.getString(R.string.T7SettingsHeader)))
        items.add(UItem.asShadow())

        items.add(UItem.asHeader(context.getString(R.string.T7PrivacyHeader)))
        items.add(uCheck(
            PreferenceItem.GHOST_MODE,
            context.getString(R.string.T7GhostMode),
            ghostEnabled,
            subtext = context.getString(R.string.T7GhostModeInfo),
            linkAlias = "ghostMode"
        ))

        if (ghostEnabled) {
            items.add(uCheck(
                PreferenceItem.GHOST_READ_RECEIPTS,
                context.getString(R.string.T7GhostReadReceipts),
                T7GhostMode.shouldHideReadReceipts(),
                subtext = context.getString(R.string.T7GhostReadReceiptsInfo)
            ))
            items.add(uCheck(
                PreferenceItem.GHOST_ONLINE_STATUS,
                context.getString(R.string.T7GhostOnlineStatus),
                T7GhostMode.shouldHideOnlineStatus(),
                subtext = context.getString(R.string.T7GhostOnlineStatusInfo)
            ))
            items.add(uCheck(
                PreferenceItem.GHOST_TYPING,
                context.getString(R.string.T7GhostTyping),
                T7GhostMode.shouldHideTyping(),
                subtext = context.getString(R.string.T7GhostTypingInfo)
            ))
        }
        items.add(UItem.asShadow())

        items.add(UItem.asHeader(context.getString(R.string.T7MessagesHeader)))
        items.add(uCheck(
            PreferenceItem.SAVE_DELETED_MESSAGES,
            context.getString(R.string.T7SaveDeletedMessages),
            historyPreferences.getBoolean("save_deleted_messages", false),
            subtext = context.getString(R.string.T7SaveDeletedMessagesInfo)
        ))
        items.add(UItem.asButton(PreferenceItem.OPEN_MESSAGE_HISTORY.ordinal + 1, context.getString(R.string.T7OpenMessageHistory)))
        items.add(UItem.asButton(PreferenceItem.CLEAR_MESSAGE_HISTORY.ordinal + 1, context.getString(R.string.T7ClearMessageHistory)))
        items.add(UItem.asShadow())

        items.add(UItem.asHeader(context.getString(R.string.T7AppearanceHeader)))
        items.add(uCheck(PreferenceItem.GRADIENT_1, context.getString(R.string.T7Gradient1), selected == 0,
            subtext = "#0d080f → #2a0f1f"))
        items.add(uCheck(PreferenceItem.GRADIENT_2, context.getString(R.string.T7Gradient2), selected == 1,
            subtext = "#ffffff → #1e5b57"))
        items.add(uCheck(PreferenceItem.GRADIENT_3, context.getString(R.string.T7Gradient3), selected == 2,
            subtext = "#06282d → #000000 → #000000 → #06282d"))
        items.add(uCheck(PreferenceItem.GRADIENT_4, context.getString(R.string.T7Gradient4), selected == 3,
            subtext = "#000000 → #242424 → #404040"))
        items.add(uCheck(PreferenceItem.GRADIENT_5, context.getString(R.string.T7Gradient5), selected == 4,
            subtext = "#000000 → #383838 → #858585 → #ffffff"))
        items.add(uCheck(PreferenceItem.GRADIENT_6, context.getString(R.string.T7Gradient6), selected == 5,
            subtext = "#322838 → #000000"))
        items.add(uCheck(PreferenceItem.GRADIENT_7, context.getString(R.string.T7Gradient7), selected == 6,
            subtext = "#070d18 → #122b46 → #00d6e8"))
        items.add(uCheck(PreferenceItem.GRADIENT_8, context.getString(R.string.T7Gradient8), selected == 7,
            subtext = "#110a07 → #472718 → #d89a47"))
        items.add(uCheck(PreferenceItem.GRADIENT_9, context.getString(R.string.T7Gradient9), selected == 8,
            subtext = "#06131b → #1c4752 → #85d6e5"))
        items.add(uCheck(PreferenceItem.GRADIENT_10, context.getString(R.string.T7Gradient10), selected == 9,
            subtext = "#10060b → #481323 → #d93f61"))
        items.add(uCheck(PreferenceItem.GRADIENT_11, context.getString(R.string.T7Gradient11), selected == 10,
            subtext = "#06120b → #173a27 → #5aae7f"))
        items.add(uCheck(PreferenceItem.GRADIENT_12, context.getString(R.string.T7Gradient12), selected == 11,
            subtext = "#080d20 → #1b2854 → #6d8af5"))
    }

    override fun onClick(item: UItem, view: View, position: Int, x: Float, y: Float) {
        when (item.id) {
            PreferenceItem.GHOST_MODE.ordinal + 1 -> {
                T7GhostMode.setEnabled(context, !T7GhostMode.isEnabled())
                listView.adapter?.update(true)
            }
            PreferenceItem.GHOST_READ_RECEIPTS.ordinal + 1 -> {
                T7GhostMode.setHideReadReceipts(context, !T7GhostMode.shouldHideReadReceipts())
                listView.adapter?.update(true)
            }
            PreferenceItem.GHOST_ONLINE_STATUS.ordinal + 1 -> {
                T7GhostMode.setHideOnlineStatus(context, !T7GhostMode.shouldHideOnlineStatus())
                listView.adapter?.update(true)
            }
            PreferenceItem.GHOST_TYPING.ordinal + 1 -> {
                T7GhostMode.setHideTyping(context, !T7GhostMode.shouldHideTyping())
                listView.adapter?.update(true)
            }
            PreferenceItem.SAVE_DELETED_MESSAGES.ordinal + 1 -> {
                val enabled = historyPreferences.getBoolean("save_deleted_messages", false)
                historyPreferences.edit().putBoolean("save_deleted_messages", !enabled).apply()
                listView.adapter?.update(true)
            }
            PreferenceItem.OPEN_MESSAGE_HISTORY.ordinal + 1 -> showT7MessageHistory()
            PreferenceItem.CLEAR_MESSAGE_HISTORY.ordinal + 1 -> {
                val builder = AlertDialog.Builder(context, resourceProvider)
                    .setTitle(context.getString(R.string.T7ClearMessageHistory))
                    .setMessage(context.getString(R.string.T7ClearMessageHistoryConfirm))
                    .setNegativeButton(context.getString(R.string.Cancel), null)
                    .setPositiveButton(context.getString(R.string.Delete)) { _, _ ->
                        MessagesStorage.getInstance(currentAccount).clearT7MessageHistory {
                            listView.adapter?.update(true)
                        }
                    }
                showDialog(builder.create())
            }
            in (PreferenceItem.GRADIENT_1.ordinal + 1)..(PreferenceItem.GRADIENT_12.ordinal + 1) -> {
                val selected = item.id - (PreferenceItem.GRADIENT_1.ordinal + 1)
                preferences.edit().putInt(KEY_SELECTED_GRADIENT, selected).apply()
                T7Theme.apply(context)
                listView.adapter?.update(true)
            }
        }
    }


    private fun getT7HistoryPreview(message: TLRPC.Message): String {
        val text = message.message?.trim().orEmpty()
        val attachment = when (message.media) {
            is TLRPC.TL_messageMediaPhoto -> "Фото"
            is TLRPC.TL_messageMediaDocument -> "Файл"
            else -> null
        }
        return when {
            text.isNotEmpty() && attachment != null -> "$text\n$attachment"
            text.isNotEmpty() -> text
            attachment != null -> attachment
            else -> "Вложение"
        }
    }

    private fun showT7MessageHistory() {
        MessagesStorage.getInstance(currentAccount).getT7MessageHistory { entries ->
            if (entries.isEmpty()) {
                val rows = listOf(
                    com.exteragram.messenger.T7DarkMenu.Row(
                        "empty", "empty", context.getString(R.string.T7MessageHistoryEmpty)
                    )
                )
                showDialog(
                    com.exteragram.messenger.T7DarkMenu.create(
                        context,
                        AlertDialog.Builder(context, resourceProvider),
                        context.getString(R.string.T7MessageHistoryTitle),
                        rows,
                        onAction = { }
                    )
                )
                return@getT7MessageHistory
            }

            val rows = entries.mapIndexed { index, entry ->
                val edited = entry.eventType == 1
                val type = context.getString(
                    if (edited) R.string.T7HistoryEdited else R.string.T7HistoryDeleted
                )
                val preview = getT7HistoryPreview(entry.message)
                com.exteragram.messenger.T7DarkMenu.Row(
                    "entry:$index",
                    if (edited) "edited" else "deleted",
                    type,
                    preview,
                    alertIcon = !edited
                )
            }

            showDialog(
                com.exteragram.messenger.T7DarkMenu.create(
                    context,
                    AlertDialog.Builder(context, resourceProvider),
                    context.getString(R.string.T7MessageHistoryTitle),
                    rows,
                    onAction = { action ->
                    if (action.startsWith("entry:")) {
                        val index = action.substringAfter(':').toIntOrNull() ?: return@create
                        val entry = entries.getOrNull(index) ?: return@create
                        val edited = entry.eventType == 1
                        val type = context.getString(
                            if (edited) R.string.T7HistoryEdited else R.string.T7HistoryDeleted
                        )
                        val body = getT7HistoryPreview(entry.message)
                        val detailRows = listOf(
                            com.exteragram.messenger.T7DarkMenu.Row(
                                "close", if (edited) "edited" else "deleted", body,
                                alertIcon = !edited
                            )
                        )
                        showDialog(
                            com.exteragram.messenger.T7DarkMenu.create(
                                context,
                                AlertDialog.Builder(context, resourceProvider),
                                type,
                                detailRows,
                                onAction = { }
                            )
                        )
                    }
                }
                )
            )
        }
    }

    companion object {
        private const val KEY_SELECTED_GRADIENT = "selected_gradient"
    }
}
