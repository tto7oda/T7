/*
 * T7 Design System
 *
 * Shared visual tokens and primitives for the T7 shell. This layer is deliberately
 * independent from Telegram networking, storage, and ExteraGram runtime behavior.
 * Licensed under GPL-3.0-or-later; see repository ADDITIONAL_TERMS.md.
 */
package com.exteragram.messenger.preferences

import android.content.Context
import android.app.ActivityManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.provider.Settings
import android.view.View
import android.view.ViewGroup
import android.view.animation.OvershootInterpolator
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
        const val fast = 130L
        const val standard = 150L
        const val emphasized = 240L
    }

    const val STYLE_KEY = "interface_style"
    const val STYLE_LIQUID_GLASS = "liquid_glass"
    const val STYLE_MATERIAL = "material"
    const val STYLE_MINIMAL = "minimal"

    fun selectedStyle(context: Context): String =
        context.getSharedPreferences("t7_settings", Context.MODE_PRIVATE)
            .getString(STYLE_KEY, STYLE_LIQUID_GLASS) ?: STYLE_LIQUID_GLASS

    object Type {
        val regular: Typeface = Typeface.create("sans-serif", Typeface.NORMAL)
        val medium: Typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        val bold: Typeface = Typeface.create("sans-serif", Typeface.BOLD)
    }

    fun page(context: Context): Int = T7Theme.backgroundColor(context)
    fun surface(context: Context): Int = T7Theme.surfaceColor(context)
    fun elevatedSurface(context: Context): Int = blend(surface(context), Color.WHITE, 0.055f)
    fun accent(context: Context): Int {
        return T7Theme.accentColor(context)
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

    fun pageBackground(context: Context): Drawable {
        val colors = T7Theme.backgroundGradientColors(context)
        val base = page(context)
        return when (selectedStyle(context)) {
            STYLE_MATERIAL -> rounded(context, base, 0f)
            STYLE_MINIMAL -> rounded(context, blend(colors[0], Color.BLACK, 0.08f), 0f)
            else -> {
                val palette = T7Theme.selectedPalette(context)
                val base = GradientDrawable(
                    GradientDrawable.Orientation.TL_BR,
                    intArrayOf(colors[0], colors[1], colors[2])
                ).apply {
                    setStroke(AndroidUtilities.dp(1f), withAlpha(T7Theme.rimColor(context), 0x22))
                }
                // Static multi-source Aurora. It stays allocation-free while drawing and
                // remains the API 24 / low-RAM fallback when animated parallax is unavailable.
                fun glow(color: Int, alpha: Int, x: Float, y: Float, radiusDp: Float): GradientDrawable =
                    GradientDrawable().apply {
                        shape = GradientDrawable.RECTANGLE
                        setGradientType(GradientDrawable.RADIAL_GRADIENT)
                        setGradientRadius(AndroidUtilities.dp(radiusDp).toFloat())
                        setGradientCenter(x, y)
                        setColors(intArrayOf(withAlpha(color, alpha), Color.TRANSPARENT))
                    }
                LayerDrawable(arrayOf(
                    base,
                    glow(palette.accent, 0x7C, 0.12f, 0.10f, 270f),
                    glow(blend(palette.end, palette.accent, 0.65f), 0x76, 0.90f, 0.38f, 260f),
                    glow(blend(blend(palette.start, palette.accent, 0.55f), T7Theme.palettes[0].accent, 0.28f), 0x70, 0.32f, 0.94f, 300f)
                ))
            }
        }
    }

    /** Transparent Aurora layer for screens that already draw their own wallpaper/content background. */
    @JvmStatic
    fun auroraOverlay(context: Context): Drawable {
        val palette = T7Theme.selectedPalette(context)
        fun glow(color: Int, alpha: Int, x: Float, y: Float, radiusDp: Float): GradientDrawable =
            GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                setGradientType(GradientDrawable.RADIAL_GRADIENT)
                setGradientRadius(AndroidUtilities.dp(radiusDp).toFloat())
                setGradientCenter(x, y)
                setColors(intArrayOf(withAlpha(color, alpha), Color.TRANSPARENT))
            }
        return LayerDrawable(arrayOf(
            glow(palette.accent, 0x7C, 0.12f, 0.10f, 270f),
            glow(blend(palette.end, palette.accent, 0.65f), 0x76, 0.90f, 0.38f, 260f),
            glow(blend(blend(palette.start, palette.accent, 0.55f), T7Theme.palettes[0].accent, 0.28f), 0x70, 0.32f, 0.94f, 300f)
        ))
    }

    @JvmStatic
    fun isLiquidGlass(context: Context): Boolean =
        selectedStyle(context) == STYLE_LIQUID_GLASS &&
            context.getSharedPreferences("t7_settings", Context.MODE_PRIVATE).getBoolean("style_glass_cards", true)

    /** A selectable T7 surface: Liquid Glass, Material 3, or restrained minimal. */
    fun glassCard(
        context: Context,
        elevated: Boolean = false,
        styleOverride: String? = null
    ): GradientDrawable {
        val base = if (elevated) elevatedSurface(context) else surface(context)
        if (styleOverride == null &&
            !context.getSharedPreferences("t7_settings", Context.MODE_PRIVATE).getBoolean("style_glass_cards", true)) {
            return rounded(context, base, if (elevated) Shape.panel else Shape.card, outline(context))
        }
        return when (styleOverride ?: selectedStyle(context)) {
            STYLE_MATERIAL -> rounded(
                context,
                if (elevated) elevatedSurface(context) else base,
                if (elevated) Shape.panel else Shape.card,
                outline(context)
            )
            STYLE_MINIMAL -> rounded(
                context,
                blend(base, Color.BLACK, 0.12f),
                14f
            )
            else -> {
                // A restrained palette-tinted glass fallback. The real backdrop blur
                // remains owned by blur3; this drawable supplies only tint, highlight and rim.
                val top = blend(base, Color.WHITE, if (elevated) 0.40f else 0.32f)
                val bottom = blend(base, accent(context), if (elevated) 0.13f else 0.085f)
                GradientDrawable(
                    GradientDrawable.Orientation.TOP_BOTTOM,
                    intArrayOf(withAlpha(top, 0xA8), withAlpha(bottom, 0x90))
                ).apply {
                    cornerRadius = AndroidUtilities.dp(if (elevated) Shape.panel else Shape.card).toFloat()
                    setStroke(
                        AndroidUtilities.dp(1.25f),
                        withAlpha(T7Theme.rimColor(context), if (elevated) 0x82 else 0x68)
                    )
                }
            }
        }
    }

    fun animationsEnabled(context: Context): Boolean {
        return try {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            ) > 0f
        } catch (_: Exception) {
            true
        }
    }

    fun isLowRam(context: Context): Boolean {
        val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        return manager?.isLowRamDevice == true
    }

    /** T7 motion follows Android's animator scale and the app-level motion preference. */
    fun motionEnabled(context: Context): Boolean {
        return animationsEnabled(context) &&
            context.getSharedPreferences("t7_settings", Context.MODE_PRIVATE)
                .getBoolean("t7_motion_enabled", true)
    }

    /** Animate feedback without making navigation wait for the animation to finish. */
    fun animatePress(view: View, action: () -> Unit) {
        val context = view.context
        if (!animationsEnabled(context)) {
            action()
            return
        }
        val lowRam = isLowRam(context)
        view.animate().cancel()
        val detachListener = object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) = Unit
            override fun onViewDetachedFromWindow(v: View) {
                v.animate().cancel()
                v.scaleX = 1f
                v.scaleY = 1f
                v.alpha = 1f
                v.removeOnAttachStateChangeListener(this)
            }
        }
        view.addOnAttachStateChangeListener(detachListener)
        view.animate()
            .scaleX(0.96f).scaleY(0.96f).alpha(if (lowRam) 1f else 0.94f)
            .setDuration(if (lowRam) 45L else 60L)
            .withEndAction {
                if (view.isAttachedToWindow) {
                    view.animate().scaleX(1f).scaleY(1f).alpha(1f)
                        .setDuration(if (lowRam) 45L else 80L)
                        .withEndAction {
                            view.removeOnAttachStateChangeListener(detachListener)
                            action()
                        }
                        .start()
                } else {
                    view.removeOnAttachStateChangeListener(detachListener)
                }
            }
            .start()
    }

    /** Shared sliding indicator motion for tabs and segmented controls. */
    fun animateIndicator(view: View, targetX: Float, duration: Long = Motion.emphasized) {
        view.animate().cancel()
        if (!animationsEnabled(view.context)) {
            view.translationX = targetX
            return
        }
        view.animate().translationX(targetX)
            .setDuration(if (isLowRam(view.context)) 160L else duration)
            .setInterpolator(if (isLowRam(view.context)) {
                android.view.animation.DecelerateInterpolator()
            } else {
                OvershootInterpolator(1.05f)
            })
            .start()
    }

    /** Stagger only visible, direct settings rows; never walks large cosmetic grids. */
    fun animateVisibleChildren(container: ViewGroup) {
        val context = container.context
        if (!animationsEnabled(context) || isLowRam(context)) return
        container.post {
            val scroll = container.parent as? android.widget.ScrollView
            val visibleTop = scroll?.scrollY ?: 0
            val visibleBottom = visibleTop + (scroll?.height ?: container.height)
            for (index in 0 until container.childCount) {
                val child = container.getChildAt(index)
                if (child.visibility != View.VISIBLE) continue
                if (scroll != null && (child.bottom < visibleTop || child.top > visibleBottom)) continue
                child.animate().cancel()
                child.alpha = 0f
                child.translationY = AndroidUtilities.dp(14f).toFloat()
                child.scaleX = 0.98f
                child.scaleY = 0.98f
                val detachListener = object : View.OnAttachStateChangeListener {
                    override fun onViewAttachedToWindow(v: View) = Unit
                    override fun onViewDetachedFromWindow(v: View) {
                        v.animate().cancel()
                        v.alpha = 1f
                        v.translationY = 0f
                        v.scaleX = 1f
                        v.scaleY = 1f
                        v.removeOnAttachStateChangeListener(this)
                    }
                }
                child.addOnAttachStateChangeListener(detachListener)
                child.animate()
                    .alpha(1f).translationY(0f).scaleX(1f).scaleY(1f)
                    .setStartDelay((index * 18L).coerceAtMost(180L))
                    .setDuration(210L)
                    .withEndAction { child.removeOnAttachStateChangeListener(detachListener) }
                    .start()
            }
        }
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
        view.background = interactive(context, glassCard(context, elevated))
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
