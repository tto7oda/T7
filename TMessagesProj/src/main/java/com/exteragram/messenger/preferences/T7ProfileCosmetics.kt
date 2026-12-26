package com.exteragram.messenger.preferences

import android.content.Context
import android.graphics.Bitmap
import java.util.function.Consumer

object T7ProfileCosmetics {
    @JvmStatic
    fun loadFrame(context: Context, account: Int, userId: Long, callback: Consumer<Bitmap?>) {
        T7AssetsApi.initialize(context)
        val prefs = context.getSharedPreferences("t7_settings", Context.MODE_PRIVATE)
        val path = prefs.getString("profile_${account}_${userId}_frame_asset", null)
        if (path.isNullOrBlank()) {
            callback.accept(null)
            return
        }
        T7AssetsApi.loadCatalog(context) { result ->
            val asset = result.getOrNull()?.firstOrNull { it.path == path && it.category == "frames" }
            if (asset == null) {
                callback.accept(null)
            } else {
                T7AssetsApi.loadPreview(context, asset) { bitmap -> callback.accept(bitmap) }
            }
        }
    }
}
