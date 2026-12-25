/*
 * T7 dark menu surfaces for chat tools and local message history.
 * Visual tokens are intentionally local to T7 and do not alter ExteraGram screens.
 */
package com.exteragram.messenger

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import org.telegram.ui.ActionBar.AlertDialog

object T7DarkMenu {
    // Neutral graphite palette: no blue-grey surface tint.
    private const val SURFACE = 0xFF171717.toInt()
    private const val SURFACE_STROKE = 0xFF303030.toInt()
    private const val TEXT_PRIMARY = 0xFFF2F2F2.toInt()
    private const val TEXT_SECONDARY = 0xFFA6A6A6.toInt()
    private const val ICON = 0xFFC7C7C7.toInt()
    private const val DANGER = 0xFFFF6868.toInt()
    private const val DANGER_SURFACE = 0xFF2B1B1B.toInt()
    private const val DIVIDER = 0xFF382727.toInt()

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
        onAction: (String) -> Unit,
        onBack: (() -> Unit)? = null
    ): AlertDialog {
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(context, 8), dp(context, 7), dp(context, 8), dp(context, 8))
            background = shape(SURFACE, SURFACE_STROKE, 18, context)
            clipToOutline = true
        }

        // Compact navigation bar. The title is allowed to wrap instead of being clipped.
        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(context, 7), 0, dp(context, 8), dp(context, 7))
        }
        val back = TextView(context).apply {
            text = "←  Назад"
            textSize = 13f
            setTextColor(TEXT_SECONDARY)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            gravity = Gravity.CENTER_VERTICAL
            isClickable = true
            isFocusable = true
            setPadding(dp(context, 5), dp(context, 9), dp(context, 14), dp(context, 9))
            contentDescription = "Назад"
        }
        val heading = TextView(context).apply {
            text = title
            textSize = 14f
            setTextColor(TEXT_PRIMARY)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
            maxLines = 2
            includeFontPadding = false
        }
        header.addView(back, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, dp(context, 42)
        ))
        header.addView(heading, LinearLayout.LayoutParams(
            0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f
        ))
        root.addView(header)

        val dialog = builder.setView(root).create()
        back.setOnClickListener {
            dialog.dismiss()
            onBack?.invoke()
        }

        rows.forEachIndexed { index, row ->
            if (row.destructive && index > 0) {
                val divider = View(context).apply { setBackgroundColor(DIVIDER) }
                val dividerParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, dp(context, 1)
                ).apply {
                    topMargin = dp(context, 9)
                    bottomMargin = dp(context, 9)
                    leftMargin = dp(context, 7)
                    rightMargin = dp(context, 7)
                }
                root.addView(divider, dividerParams)
            }

            val item = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = dp(context, 50)
                setPadding(dp(context, 10), dp(context, 8), dp(context, 10), dp(context, 8))
                background = shape(
                    if (row.destructive) DANGER_SURFACE else Color.TRANSPARENT,
                    radius = 11,
                    context = context
                )
                isClickable = true
                isFocusable = true
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
            }

            // Fixed icon column keeps every row on the same visual grid.
            val icon = TextView(context).apply {
                text = row.icon
                textSize = 18f
                gravity = Gravity.CENTER
                setTextColor(if (row.destructive) DANGER else ICON)
                includeFontPadding = false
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
                setTextColor(if (row.destructive) DANGER else TEXT_PRIMARY)
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                maxLines = 2
                includeFontPadding = false
            }
            labels.addView(label)
            row.subtitle?.takeIf { it.isNotBlank() }?.let { subtitle ->
                val detail = TextView(context).apply {
                    text = subtitle
                    textSize = 12f
                    setTextColor(TEXT_SECONDARY)
                    setPadding(0, dp(context, 4), 0, 0)
                    maxLines = 2
                    includeFontPadding = false
                }
                labels.addView(detail)
            }
            item.addView(labels, LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f
            ))

            val accessory = row.trailing ?: if (row.arrow) "›" else ""
            if (accessory.isNotEmpty()) {
                val end = TextView(context).apply {
                    text = accessory
                    textSize = if (row.arrow) 23f else 14f
                    gravity = Gravity.CENTER
                    setTextColor(if (row.destructive) DANGER else TEXT_SECONDARY)
                    includeFontPadding = false
                }
                item.addView(end, LinearLayout.LayoutParams(dp(context, 26), dp(context, 34)))
            }

            item.setOnClickListener {
                // Close the current surface before opening a nested screen or rebuilding toggles.
                dialog.dismiss()
                onAction(row.key)
            }
            val params = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                if (index > 0 && !row.destructive) topMargin = dp(context, 3)
            }
            root.addView(item, params)
        }

        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        return dialog
    }
}
