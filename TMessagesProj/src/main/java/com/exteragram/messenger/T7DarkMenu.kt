/*
 * T7 dark menu surfaces for chat tools and local message history.
 * Kept independent from exteraGram preference screens.
 */
package com.exteragram.messenger

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.ColorDrawable
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import org.telegram.ui.ActionBar.AlertDialog

object T7DarkMenu {
    data class Row(
        val key: String,
        val icon: String,
        val title: String,
        val subtitle: String? = null,
        val trailing: String? = null,
        val arrow: Boolean = false,
        val destructive: Boolean = false
    )

    private fun dp(context: Context, value: Int): Int =
        (value * context.resources.displayMetrics.density + 0.5f).toInt()

    private fun shape(color: Int, stroke: Int = Color.TRANSPARENT, radius: Int = 12, context: Context) =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(context, radius).toFloat()
            if (stroke != Color.TRANSPARENT) setStroke(dp(context, 1), stroke)
        }

    @JvmStatic
    fun create(
        context: Context,
        builder: AlertDialog.Builder,
        title: String,
        rows: List<Row>,
        onAction: (String) -> Unit
    ): AlertDialog {
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(context, 8), dp(context, 8), dp(context, 8), dp(context, 8))
            background = shape(Color.rgb(25, 25, 25), Color.rgb(55, 55, 55), 18, context)
            clipToOutline = true
        }

        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(context, 8), dp(context, 2), dp(context, 8), dp(context, 8))
        }
        val back = TextView(context).apply {
            text = "← Назад"
            textSize = 13f
            setTextColor(Color.rgb(205, 205, 205))
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            gravity = Gravity.CENTER_VERTICAL
            isClickable = true
            isFocusable = true
            setPadding(dp(context, 4), dp(context, 8), dp(context, 14), dp(context, 8))
        }
        val heading = TextView(context).apply {
            text = title
            textSize = 15f
            setTextColor(Color.rgb(245, 245, 245))
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
            maxLines = 1
        }
        header.addView(back, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, dp(context, 40)
        ))
        header.addView(heading, LinearLayout.LayoutParams(
            0, dp(context, 40), 1f
        ))
        root.addView(header)

        val dialog = builder.setView(root).create()
        back.setOnClickListener { dialog.dismiss() }

        rows.forEachIndexed { index, row ->
            if (row.destructive && index > 0) {
                val divider = View(context).apply {
                    setBackgroundColor(Color.rgb(61, 48, 48))
                }
                val dividerParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, dp(context, 1)
                ).apply {
                    topMargin = dp(context, 8)
                    bottomMargin = dp(context, 8)
                    leftMargin = dp(context, 8)
                    rightMargin = dp(context, 8)
                }
                root.addView(divider, dividerParams)
            }
            val item = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = dp(context, 52)
                setPadding(dp(context, 10), dp(context, 7), dp(context, 10), dp(context, 7))
                background = shape(
                    if (row.destructive) Color.rgb(58, 32, 32) else Color.TRANSPARENT,
                    radius = 10,
                    context = context
                )
                isClickable = true
                isFocusable = true
            }
            val icon = TextView(context).apply {
                text = row.icon
                textSize = 18f
                gravity = Gravity.CENTER
                setTextColor(if (row.destructive) Color.rgb(238, 92, 92) else Color.rgb(196, 196, 196))
            }
            item.addView(icon, LinearLayout.LayoutParams(dp(context, 30), dp(context, 34)))
            val labels = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(context, 10), 0, dp(context, 8), 0)
            }
            val label = TextView(context).apply {
                text = row.title
                textSize = 14f
                setTextColor(if (row.destructive) Color.rgb(244, 112, 112) else Color.rgb(240, 240, 240))
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                maxLines = 1
            }
            labels.addView(label)
            row.subtitle?.takeIf { it.isNotBlank() }?.let { subtitle ->
                val detail = TextView(context).apply {
                    text = subtitle
                    textSize = 12f
                    setTextColor(Color.rgb(166, 166, 166))
                    setPadding(0, dp(context, 3), 0, 0)
                }
                labels.addView(detail)
            }
            item.addView(labels, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            val accessory = row.trailing ?: if (row.arrow) "›" else ""
            if (accessory.isNotEmpty()) {
                val end = TextView(context).apply {
                    text = accessory
                    textSize = if (row.arrow) 22f else 14f
                    gravity = Gravity.CENTER
                    setTextColor(if (row.destructive) Color.rgb(238, 92, 92) else Color.rgb(150, 150, 150))
                }
                item.addView(end, LinearLayout.LayoutParams(dp(context, 26), dp(context, 34)))
            }
            item.setOnClickListener { onAction(row.key) }
            val params = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                if (index > 0 && !row.destructive) topMargin = dp(context, 2)
            }
            root.addView(item, params)
        }
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        return dialog
    }
}
