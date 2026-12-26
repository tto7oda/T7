package com.exteragram.messenger.preferences

import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.GridView
import android.widget.ImageView
import android.widget.LinearLayout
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
    private val onSelect: (T7RemoteAsset) -> Unit
) : GridView(context) {
    private var selected = selectedPath

    init {
        numColumns = 2
        horizontalSpacing = AndroidUtilities.dp(9f)
        verticalSpacing = AndroidUtilities.dp(9f)
        columnWidth = AndroidUtilities.dp(156f)
        stretchMode = STRETCH_COLUMN_WIDTH
        clipToPadding = false
        setPadding(AndroidUtilities.dp(14f), AndroidUtilities.dp(8f), AndroidUtilities.dp(14f), AndroidUtilities.dp(24f))
        isVerticalScrollBarEnabled = true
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
            val holder = (convertView?.tag as? Holder) ?: createCell().also { it.tag = it.tag }
            val cell = if (convertView == null || convertView.tag !is Holder) createCell() else convertView
            val h = cell.tag as Holder
            h.assetId = asset.id
            h.preview.setImageDrawable(null)
            h.preview.setBackgroundColor(T7Theme.backgroundColor(context))
            h.name.text = asset.name.substringBeforeLast('.')
            val isSelected = selected == asset.path
            h.state.text = if (isSelected) "✓ Выбрано" else if (category == "frames") "PNG · рамка" else "WEBM · баннер"
            h.state.setTextColor(if (isSelected) T7Theme.accentAt(0) else T7Theme.secondaryTextColor(context))
            cell.background = rounded(T7Theme.surfaceColor(context), 16f,
                if (isSelected) T7Theme.accentAt(0) else T7Theme.strokeColor(context))
            T7AssetsApi.loadPreview(context, asset) { bitmap ->
                if (bitmap != null) AndroidUtilities.runOnUIThread {
                    if (h.assetId == asset.id) h.preview.setImageBitmap(bitmap)
                }
            }
            cell.setOnClickListener {
                selected = if (selected == asset.path) null else asset.path
                notifyDataSetChanged()
                onSelect(asset)
            }
            return cell
        }

        private fun createCell(): View {
            val tile = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(AndroidUtilities.dp(9f), AndroidUtilities.dp(9f), AndroidUtilities.dp(9f), AndroidUtilities.dp(10f))
            }
            val preview = ImageView(context).apply {
                scaleType = if (category == "frames") ImageView.ScaleType.FIT_CENTER else ImageView.ScaleType.CENTER_CROP
                background = rounded(T7Theme.backgroundColor(context), 12f, T7Theme.strokeColor(context))
                setPadding(AndroidUtilities.dp(5f), AndroidUtilities.dp(5f), AndroidUtilities.dp(5f), AndroidUtilities.dp(5f))
            }
            tile.addView(preview, LinearLayout.LayoutParams(-1, AndroidUtilities.dp(if (category == "frames") 126f else 112f)))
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
            tile.tag = Holder(preview, name, state)
            return tile
        }
    }

    private data class Holder(val preview: ImageView, val name: TextView, val state: TextView, var assetId: String = "")

    private fun rounded(color: Int, radiusDp: Float, stroke: Int): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = AndroidUtilities.dp(radiusDp).toFloat()
            setStroke(AndroidUtilities.dp(1f), stroke)
        }
}
