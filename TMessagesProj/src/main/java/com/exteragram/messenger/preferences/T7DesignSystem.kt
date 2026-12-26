/*
 * T7 Design System
 *
 * Shared visual tokens and primitives for the T7 shell. This layer is deliberately
 * independent from Telegram networking, storage, and ExteraGram runtime behavior.
 * Licensed under GPL-3.0-or-later; see repository ADDITIONAL_TERMS.md.
 */
package com.exteragram.messenger.preferences

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.view.View
import android.widget.TextView
import org.telegram.messenger.AndroidUtilities

/**
 * Semantic design tokens for the T7 interface.
 *
 * Screens should consume semantic roles rather than hard-coding individual colors,
 * radii, and motion timings. The selected T7 palette remains the source of accent color.
 */
object T7DesignSystem {
    object Space {
        const val xxs = 4f
        const val xs = 8f
        const val sm = 12f
        const val md = 16f
        const val lg = 20f
        const val xl = 24f
        const val xxl = 32f
    }

    object Shape {
        const val control = 12f
        const val card = 18f
        const val panel = 24f
        const val pill = 999f
    }

    object Motion {
        const val fast = 120L
        const val standard = 220L
        const val emphasized = 360L
    }

    object Type {
        val regular: Typeface = Typeface.create("sans-serif", Typeface.NORMAL)
        val medium: Typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        val bold: Typeface = Typeface.create("sans-serif", Typeface.BOLD)
    }

    fun page(context: Context): Int = T7Theme.backgroundColor(context)
    fun surface(context: Context): Int = T7Theme.surfaceColor(context)
    fun elevatedSurface(context: Context): Int = blend(surface(context), Color.WHITE, 0.055f)
    fun accent(context: Context): Int {
        val index = context.getSharedPreferences("t7_settings", Context.MODE_PRIVATE)
            .getInt("selected_gradient", 0)
        return T7Theme.accentAt(index)
    }
    fun textPrimary(context: Context): Int = T7Theme.primaryTextColor(context)
    fun textSecondary(context: Context): Int = T7Theme.secondaryTextColor(context)
    fun outline(context: Context): Int = T7Theme.strokeColor(context)

    fun rounded(
        context: Context,
        color: Int,
        radiusDp: Float = Shape.card,
        strokeColor: Int = Color.TRANSPARENT
    ): GradientDrawable = GradientDrawable().apply {
        setColor(color)
        cornerRadius = AndroidUtilities.dp(radiusDp).toFloat()
        if (strokeColor != Color.TRANSPARENT) {
            setStroke(AndroidUtilities.dp(1f), strokeColor)
        }
    }

    fun card(context: Context, elevated: Boolean = false): GradientDrawable =
        rounded(
            context,
            if (elevated) elevatedSurface(context) else surface(context),
            Shape.card,
            outline(context)
        )

    /** A translucent, softly highlighted surface for the T7 Glass visual language. */
    fun glassCard(context: Context, elevated: Boolean = false): GradientDrawable {
        val base = if (elevated) elevatedSurface(context) else surface(context)
        val top = blend(base, Color.WHITE, if (elevated) 0.16f else 0.11f)
        val bottom = blend(base, Color.WHITE, 0.035f)
        return GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(withAlpha(top, 0xF2), withAlpha(bottom, 0xE2))
        ).apply {
            cornerRadius = AndroidUtilities.dp(if (elevated) Shape.panel else Shape.card).toFloat()
            setStroke(AndroidUtilities.dp(1f), withAlpha(Color.WHITE, 0x32))
        }
    }

    /** Consistent tactile press: compress, release, then perform the action. */
    fun animatePress(view: View, action: () -> Unit) {
        view.animate().cancel()
        view.animate()
            .scaleX(0.975f).scaleY(0.975f).alpha(0.94f)
            .setDuration(Motion.fast)
            .withEndAction {
                view.animate().scaleX(1f).scaleY(1f).alpha(1f)
                    .setDuration(Motion.standard)
                    .withEndAction(action)
                    .start()
            }
            .start()
    }

    fun interactive(
        context: Context,
        content: Drawable,
        rippleColor: Int = accent(context)
    ): Drawable {
        val ripple = ColorStateList.valueOf(withAlpha(rippleColor, 0x35))
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            RippleDrawable(ripple, content, rounded(context, Color.WHITE, Shape.card))
        } else {
            content
        }
    }

    fun applyCard(view: View, context: Context, elevated: Boolean = false) {
        view.background = interactive(context, card(context, elevated))
    }

    fun applyText(
        view: TextView,
        sizeSp: Float,
        color: Int,
        emphasis: Emphasis = Emphasis.REGULAR
    ) {
        view.textSize = sizeSp
        view.setTextColor(color)
        view.typeface = when (emphasis) {
            Emphasis.REGULAR -> Type.regular
            Emphasis.MEDIUM -> Type.medium
            Emphasis.BOLD -> Type.bold
        }
        view.includeFontPadding = false
        view.setLineSpacing(AndroidUtilities.dp(2f).toFloat(), 1f)
    }

    enum class Emphasis { REGULAR, MEDIUM, BOLD }

    private fun blend(from: Int, to: Int, amount: Float): Int {
        val t = amount.coerceIn(0f, 1f)
        return Color.rgb(
            (Color.red(from) * (1f - t) + Color.red(to) * t).toInt(),
            (Color.green(from) * (1f - t) + Color.green(to) * t).toInt(),
            (Color.blue(from) * (1f - t) + Color.blue(to) * t).toInt()
        )
    }

    private fun withAlpha(color: Int, alpha: Int): Int =
        (color and 0x00FFFFFF) or ((alpha.coerceIn(0, 255)) shl 24)
}
