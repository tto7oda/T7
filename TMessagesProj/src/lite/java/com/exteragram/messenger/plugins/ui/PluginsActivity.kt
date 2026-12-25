/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.plugins.ui

import android.content.Context
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.view.Gravity
import android.graphics.Typeface
import com.exteragram.messenger.preferences.T7Theme
import org.telegram.ui.ActionBar.BaseFragment

class PluginsActivity : BaseFragment() {
    override fun createView(context: Context): View {
        T7Theme.apply(context)
        return LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(32, 32, 32, 32)
            setBackgroundColor(T7Theme.backgroundColor(context))
            addView(TextView(context).apply {
                text = "Плагины T7"
                textSize = 22f
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                setTextColor(T7Theme.primaryTextColor(context))
                gravity = Gravity.CENTER
            })
            addView(TextView(context).apply {
                text = "Каталог и управление расширениями доступны в полной сборке T7."
                textSize = 14f
                setTextColor(T7Theme.secondaryTextColor(context))
                gravity = Gravity.CENTER
                setPadding(0, 12, 0, 0)
            })
        }
    }
}