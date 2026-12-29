package com.exteragram.messenger.preferences

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.FrameLayout
import android.widget.GridView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import org.telegram.messenger.AndroidUtilities

/**
 * Virtualized T7 cosmetic catalogue. GridView only creates cells near the viewport;
 * previews are served by T7AssetsApi's disk/LRU cache and shared in-flight requests.
 */
class T7CosmeticGridView(
    context: Context,
    private val category: String,
    private val assets: List<T7RemoteAsset>,
    selectedPath: String?,
    private val plusEnabled: Boolean,
    private val onOpenPlus: () -> Unit,
    private val onSelect: (T7RemoteAsset) -> Unit
) : GridView(context) {
    private var selected = selectedPath

    init {
        // AUTO_FIT keeps the catalogue usable on narrow phones and makes better use
        // of tablets without changing the minimum visual width of a cosmetic card.
        numColumns = GridView.AUTO_FIT
        horizontalSpacing = AndroidUtilities.dp(9f)
        verticalSpacing = AndroidUtilities.dp(9f)
        columnWidth = AndroidUtilities.dp(156f)
        stretchMode = STRETCH_COLUMN_WIDTH
        clipToPadding = false
        setPadding(AndroidUtilities.dp(14f), AndroidUtilities.dp(8f), AndroidUtilities.dp(14f), AndroidUtilities.dp(24f))
        isVerticalScrollBarEnabled = true
        selector = android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT)
        adapter = CosmeticAdapter()
    }

    fun setSelectedPath(path: String?) {
        selected = path
        (adapter as? CosmeticAdapter)?.notifyDataSetChanged()
    }

    private inner class CosmeticAdapter : BaseAdapter() {
        override fun getCount() = assets.size
        override fun getItem(position: Int) = assets[position]
        override fun getItemId(position: Int) = assets[position].id.hashCode().toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val asset = getItem(position)
            val cell = if (convertView == null || convertView.tag !is Holder) createCell() else convertView
            val holder = cell.tag as Holder
            holder.assetId = asset.id
            (holder.preview.drawable as? android.graphics.drawable.Animatable)?.stop()
            holder.preview.setImageDrawable(null)
            holder.preview.setBackgroundColor(T7Theme.backgroundColor(context))
            holder.progress.visibility = View.VISIBLE
            holder.unavailable.visibility = View.GONE
            holder.name.text = asset.name.substringBeforeLast('.')
            val isSelected = selected == asset.path
            val tier = asset.tier.lowercase(java.util.Locale.ROOT).ifBlank { "free" }
            val requiresPlus = category == "frames" && (tier == "plus" || tier == "legendary")
            val locked = requiresPlus && !plusEnabled
            holder.state.text = when {
                locked -> "🔒 T7 Plus · разблокировать"
                tier == "legendary" -> "LEGENDARY" + if (isSelected) " · ✓ Выбрано" else ""
                tier == "plus" -> "PLUS" + if (isSelected) " · ✓ Выбрано" else ""
                tier == "free" -> (if (asset.isAnimated) "FREE · АНИМИРОВАННАЯ" else "FREE · STATIC") +
                    if (isSelected) " · ✓" else ""
                else -> (if (asset.isAnimated) "▶ ANIMATED" else "STATIC") +
                    if (isSelected) " · ✓ Выбрано" else if (category == "frames") " · рамка" else " · 16:9"
            }
            holder.state.setTextColor(when {
                locked -> T7Theme.secondaryTextColor(context)
                tier == "legendary" -> 0xFFE0A0FF.toInt()
                tier == "plus" -> T7Theme.accentAt(0)
                tier == "free" -> 0xFF55C98A.toInt()
                isSelected -> T7Theme.accentAt(0)
                else -> T7Theme.secondaryTextColor(context)
            })
            cell.background = T7DesignSystem.glassCard(context, elevated = isSelected)
            cell.elevation = AndroidUtilities.dp(if (isSelected) 4f else 1.5f).toFloat()
            cell.contentDescription = "${holder.name.text}, ${if (isSelected) "выбрано" else "не выбрано"}"
            fun showPreview(bitmap: android.graphics.Bitmap?) {
                AndroidUtilities.runOnUIThread {
                    // A recycled cell may now represent another asset. Never paint
                    // an old callback into the newly-bound item.
                    if (holder.assetId == asset.id) {
                        holder.progress.visibility = View.GONE
                        if (bitmap != null && !bitmap.isRecycled) {
                            holder.unavailable.visibility = View.GONE
                            holder.preview.setImageBitmap(bitmap)
                        } else {
                            holder.unavailable.visibility = View.VISIBLE
                        }
                    }
                }
            }
            // Animated frames must animate in Profile Studio too, not only on the
            // finished profile. API 28+ can decode the original animated WebP/GIF;
            // older Android versions keep the lightweight static poster.
            if (asset.isAnimated && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P
                && asset.mimeType.startsWith("image/", ignoreCase = true)) {
                T7AssetsApi.loadAnimatedPreview(context, asset) { drawable ->
                    AndroidUtilities.runOnUIThread {
                        if (holder.assetId != asset.id) {
                            (drawable as? android.graphics.drawable.Animatable)?.stop()
                            return@runOnUIThread
                        }
                        holder.progress.visibility = View.GONE
                        if (drawable != null) {
                            holder.unavailable.visibility = View.GONE
                            holder.preview.setImageDrawable(drawable)
                            (drawable as? android.graphics.drawable.Animatable)?.let {
                                if (holder.preview.isAttachedToWindow) it.start()
                            }
                        } else {
                            T7AssetsApi.loadStaticFallback(context, asset, ::showPreview)
                        }
                    }
                }
            } else if (asset.isAnimated) {
                // Older Android versions cannot decode animated WebP. Use the
                // catalog's explicit static fallback instead of decoding the
                // first frame of the original animation file.
                T7AssetsApi.loadStaticFallback(context, asset, ::showPreview)
            } else {
                T7AssetsApi.loadPreview(context, asset, ::showPreview)
            }
            // Network errors are not cached as successful previews. Tapping the
            // error state retries the request instead of leaving a dead catalogue tile.
            holder.unavailable.setOnClickListener {
                if (holder.assetId == asset.id) {
                    holder.unavailable.visibility = View.GONE
                    holder.progress.visibility = View.VISIBLE
                    T7AssetsApi.loadPreview(context, asset, ::showPreview)
                }
            }
            cell.setOnClickListener {
                if (locked) {
                    T7DesignSystem.animatePress(cell, onOpenPlus)
                    return@setOnClickListener
                }
                selected = if (selected == asset.path) null else asset.path
                // The owner updates the selected path and sends one adapter refresh.
                // Avoid rebinding every visible preview twice for a single tap.
                T7DesignSystem.animatePress(cell) { onSelect(asset) }
            }
            return cell
        }

        private fun createCell(): View {
            val tile = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(AndroidUtilities.dp(9f), AndroidUtilities.dp(9f), AndroidUtilities.dp(9f), AndroidUtilities.dp(10f))
                isClickable = true
                isFocusable = true
            }
            val previewArea = object : FrameLayout(context) {
                override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                    val width = MeasureSpec.getSize(widthMeasureSpec)
                    val targetHeight = if (category == "banners") {
                        // Banner artwork is landscape 16:9 on every screen width.
                        (width * 9f / 16f).toInt()
                    } else {
                        AndroidUtilities.dp(132f)
                    }
                    super.onMeasure(
                        widthMeasureSpec,
                        MeasureSpec.makeMeasureSpec(targetHeight, MeasureSpec.EXACTLY)
                    )
                }
            }.apply {
                background = rounded(T7Theme.backgroundColor(context), 12f, T7Theme.strokeColor(context))
                clipToOutline = true
            }
            val preview = ImageView(context).apply {
                // Keep the full WEBM poster visible; cropping here hides parts of the animation.
                scaleType = ImageView.ScaleType.FIT_CENTER
                setPadding(AndroidUtilities.dp(5f), AndroidUtilities.dp(5f), AndroidUtilities.dp(5f), AndroidUtilities.dp(5f))
            }
            preview.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(view: View) {
                    (preview.drawable as? android.graphics.drawable.Animatable)?.start()
                }
                override fun onViewDetachedFromWindow(view: View) {
                    (preview.drawable as? android.graphics.drawable.Animatable)?.stop()
                }
            })
            previewArea.addView(preview, FrameLayout.LayoutParams(-1, -1))
            val progress = ProgressBar(context).apply { isIndeterminate = true }
            previewArea.addView(progress, FrameLayout.LayoutParams(AndroidUtilities.dp(26f), AndroidUtilities.dp(26f), Gravity.CENTER))
            val unavailable = TextView(context).apply {
                text = "Превью недоступно"
                textSize = 10f
                gravity = Gravity.CENTER
                setTextColor(T7Theme.secondaryTextColor(context))
                visibility = View.GONE
            }
            previewArea.addView(unavailable, FrameLayout.LayoutParams(-1, -1))
            // Frames keep a compact preview. Banner cards measure themselves at landscape 16:9,
            // so the artwork is never squashed into the old horizontal strip.
            tile.addView(previewArea, LinearLayout.LayoutParams(-1, if (category == "frames") AndroidUtilities.dp(132f) else -2))

            val name = TextView(context).apply {
                textSize = 12f
                maxLines = 2
                setTextColor(T7Theme.primaryTextColor(context))
                typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
                setPadding(0, AndroidUtilities.dp(7f), 0, AndroidUtilities.dp(3f))
            }
            tile.addView(name, LinearLayout.LayoutParams(-1, -2))
            val state = TextView(context).apply {
                textSize = 10f
                setTextColor(T7Theme.secondaryTextColor(context))
            }
            tile.addView(state, LinearLayout.LayoutParams(-1, -2))
            tile.tag = Holder(preview, name, state, progress, unavailable)
            return tile
        }
    }

    private data class Holder(
        val preview: ImageView,
        val name: TextView,
        val state: TextView,
        val progress: ProgressBar,
        val unavailable: TextView,
        var assetId: String = ""
    )

    private fun rounded(color: Int, radiusDp: Float, stroke: Int): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = AndroidUtilities.dp(radiusDp).toFloat()
            setStroke(AndroidUtilities.dp(1f), stroke)
        }
}
