/*
 * T7 settings entry point.
 * The underlying exteraGram code and its notices remain intact.
 * Licensed under GPL-3.0-or-later; see repository ADDITIONAL_TERMS.md.
 */
package com.exteragram.messenger.preferences

import android.content.Context
import android.view.View
import com.exteragram.messenger.T7GhostMode
import com.exteragram.messenger.T7GhostMode
import org.telegram.messenger.R
import org.telegram.ui.Components.UItem
import org.telegram.ui.Components.UniversalAdapter
import java.util.ArrayList

class T7PreferencesActivity : BasePreferencesActivity() {

    private enum class PreferenceItem {
        GHOST_MODE,
        GRADIENT_1, GRADIENT_2, GRADIENT_3, GRADIENT_4, GRADIENT_5, GRADIENT_6
    }

    private val preferences by lazy {
        context.getSharedPreferences("t7_settings", Context.MODE_PRIVATE)
    }

    override fun getTitle(): String = context.getString(R.string.T7SettingsTitle)

    override fun fillItems(items: ArrayList<UItem>, adapter: UniversalAdapter) {
        val selected = preferences.getInt(KEY_SELECTED_GRADIENT, 0)
        items.add(UItem.asHeader(context.getString(R.string.T7SettingsHeader)))
        items.add(UItem.asShadow())

        items.add(UItem.asHeader(context.getString(R.string.T7PrivacyHeader)))
        items.add(uCheck(
            PreferenceItem.GHOST_MODE,
            context.getString(R.string.T7GhostMode),
            T7GhostMode.isEnabled(),
            subtext = context.getString(R.string.T7GhostModeInfo),
            linkAlias = "ghostMode"
        ))
        items.add(UItem.asShadow())

        items.add(UItem.asHeader(context.getString(R.string.T7PrivacyHeader)))
        items.add(uCheck(PreferenceItem.READ_RECEIPTS, context.getString(R.string.T7GhostReadReceipts), T7GhostMode.isEnabled(),
            subtext = context.getString(R.string.T7GhostReadReceiptsInfo)))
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
    }

    override fun onClick(item: UItem, view: View, position: Int, x: Float, y: Float) {
        when (item.id) {
            PreferenceItem.GHOST_MODE.ordinal + 1 -> {
                T7GhostMode.setEnabled(context, !T7GhostMode.isEnabled())
                listView.adapter?.update(true)
            }
            in (PreferenceItem.GRADIENT_1.ordinal + 1)..(PreferenceItem.GRADIENT_6.ordinal + 1) -> {
                val selected = item.id - (PreferenceItem.GRADIENT_1.ordinal + 1)
                preferences.edit().putInt(KEY_SELECTED_GRADIENT, selected).apply()
                T7Theme.apply(context)
                listView.adapter?.update(true)
            }
        }
    }

    companion object {
        private const val KEY_SELECTED_GRADIENT = "selected_gradient"
    }
}
