package com.exteragram.messenger.preferences

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.provider.Settings
import android.view.Choreographer
import android.view.View
import android.view.ViewGroup
import java.util.Random
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.math.sin

object T7SeasonalEffects {
    private const val TAG_KEY = 0x74370021
    private val active = CopyOnWriteArrayList<SeasonalOverlay>()
    @JvmStatic fun attach(parent: ViewGroup, chat: Boolean) {
        if (parent.getTag(TAG_KEY) == true) return
        val overlay = SeasonalOverlay(parent.context, chat)
        parent.setTag(TAG_KEY, true)
        parent.addView(overlay, ViewGroup.LayoutParams(-1, -1))
        overlay.bringToFront()
        active.add(overlay)
    }
    @JvmStatic fun refresh(context: Context) {
        active.removeAll { !it.isAttachedToWindow }
        active.forEach { it.refreshState() }
    }
    internal fun detach(view: SeasonalOverlay) { active.remove(view) }
}

internal class SeasonalOverlay(context: Context, private val chat: Boolean) : View(context), Choreographer.FrameCallback {
    private val prefs = context.getSharedPreferences("t7_settings", Context.MODE_PRIVATE)
    private val random = Random(74129L)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val count = 140
    private val px = FloatArray(count) { random.nextFloat() }
    private val py = FloatArray(count) { random.nextFloat() }
    private val velocity = FloatArray(count) { 0.25f + random.nextFloat() * 0.75f }
    private val radius = FloatArray(count) { 0.6f + random.nextFloat() * 1.6f }
    private val wire = Path()
    private var running = false
    private var lastFrameNs = 0L
    private var phase = 0f
    init { setWillNotDraw(false); isClickable = false; isFocusable = false; importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }

    private fun allowed(): Boolean {
        if (!isAttachedToWindow || !isShown || windowVisibility != VISIBLE) return false
        if (!T7DesignSystem.animationsEnabled(context) || T7DesignSystem.isLowRam(context)) return false
        return try { Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f } catch (_: Exception) { true }
    }
    private fun hasEffects(): Boolean =
        (prefs.getBoolean("fx_snow_enabled", false) && (!chat || prefs.getBoolean("fx_snow_chats", true))) || prefs.getBoolean("fx_garland_enabled", false)
    fun refreshState() { if (allowed() && hasEffects()) start() else stop(); invalidate() }
    private fun start() { if (!running) { running = true; lastFrameNs = 0L; Choreographer.getInstance().postFrameCallback(this) } }
    private fun stop() { if (running) { running = false; Choreographer.getInstance().removeFrameCallback(this); lastFrameNs = 0L } }

    override fun doFrame(frameTimeNanos: Long) {
        if (!allowed() || !hasEffects()) { stop(); invalidate(); return }
        val fps = prefs.getInt("fx_snow_fps", 60).coerceIn(30, 144)
        val interval = 1_000_000_000L / fps
        if (lastFrameNs == 0L || frameTimeNanos - lastFrameNs >= interval) {
            val dt = if (lastFrameNs == 0L) 0f else (frameTimeNanos - lastFrameNs).coerceAtMost(60_000_000L) / 1_000_000_000f
            lastFrameNs = frameTimeNanos
            phase += dt
            if (prefs.getBoolean("fx_snow_enabled", false) && (!chat || prefs.getBoolean("fx_snow_chats", true))) updateSnow(dt)
            invalidate()
        }
        if (running) Choreographer.getInstance().postFrameCallback(this)
    }
    private fun updateSnow(dt: Float) {
        val multiplier = prefs.getInt("fx_snow_speed", 100).coerceIn(50, 200) / 100f
        for (i in px.indices) {
            py[i] += dt * multiplier * (0.10f + velocity[i] * 0.23f)
            px[i] += dt * sin((phase + i) * 0.7).toFloat() * 0.012f
            if (py[i] > 1.02f) { py[i] = -0.02f; px[i] = random.nextFloat() }
            if (px[i] < -0.02f) px[i] = 1.02f
            if (px[i] > 1.02f) px[i] = -0.02f
        }
    }
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (!allowed()) return
        if (prefs.getBoolean("fx_snow_enabled", false) && (!chat || prefs.getBoolean("fx_snow_chats", true))) {
            val intensity = prefs.getInt("fx_snow_intensity", 55).coerceIn(0, 100)
            val size = prefs.getInt("fx_snow_size", 100).coerceIn(50, 200) / 100f
            paint.style = Paint.Style.FILL
            paint.color = 0xDDEFFFFF.toInt()
            for (i in 0 until count * intensity / 100) canvas.drawCircle(px[i] * width, py[i] * height, radius[i] * size * resources.displayMetrics.density, paint)
        }
        if (prefs.getBoolean("fx_garland_enabled", false)) drawGarland(canvas)
    }
    private fun drawGarland(canvas: Canvas) {
        val d = resources.displayMetrics.density
        paint.style = Paint.Style.STROKE; paint.strokeWidth = 1.4f * d; paint.color = 0xFF315746.toInt()
        wire.reset(); wire.moveTo(0f, 0f); wire.quadTo(width * 0.5f, 30f * d, width.toFloat(), 0f); canvas.drawPath(wire, paint)
        val colors = when (prefs.getInt("fx_garland_colors", 0)) {
            1 -> intArrayOf(0xFFFF7043.toInt(),0xFFFFD180.toInt(),0xFFFFAB91.toInt(),0xFFFFF59D.toInt())
            2 -> intArrayOf(0xFF40C4FF.toInt(),0xFFB388FF.toInt(),0xFF80D8FF.toInt(),0xFFFFFFFF.toInt())
            else -> intArrayOf(0xFF00E676.toInt(),0xFFFFD740.toInt(),0xFF40C4FF.toInt(),0xFFFF4081.toInt())
        }
        paint.style = Paint.Style.FILL
        for (i in 0 until 12) {
            val t = i / 11f; val x = width * t; val y = d * (8f + 96f * t * (1f - t))
            val pulse = when (prefs.getInt("fx_garland_animation", 0)) {
                1 -> if ((phase * 2.8f + i * 0.73f) % 1f < 0.5f) 1f else 0.35f
                2 -> (0.45f + 0.55f * (0.5f + 0.5f * sin(phase * 2f - i * 0.55f))).toFloat()
                3 -> 1f
                else -> (0.62f + 0.38f * sin(phase * 1.5f + i * 0.5f)).toFloat()
            }
            paint.color = colors[i % colors.size]; paint.alpha = (255f * pulse).toInt()
            canvas.drawCircle(x, y, 3.2f * d, paint)
        }
    }
    override fun onAttachedToWindow() { super.onAttachedToWindow(); refreshState() }
    override fun onDetachedFromWindow() { stop(); T7SeasonalEffects.detach(this); super.onDetachedFromWindow() }
    override fun onWindowVisibilityChanged(visibility: Int) { super.onWindowVisibilityChanged(visibility); if (visibility == VISIBLE) refreshState() else stop() }
    override fun onVisibilityChanged(changedView: View, visibility: Int) { super.onVisibilityChanged(changedView, visibility); if (visibility == VISIBLE) refreshState() else stop() }
}
