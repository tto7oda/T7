package com.exteragram.messenger.preferences

import android.content.Context
import android.graphics.Bitmap
import java.util.function.Consumer

/**
 * Resolves the selected frame from the persistent T7 asset catalog.
 * The catalog and decoded previews are cached by T7AssetsApi, so opening
 * the profile does not trigger a fresh download after the first visit.
 */
object T7ProfileCosmetics {
    /**
     * Resolve the selected banner metadata without decoding its poster. ProfileActivity
     * uses this to stream WEBM through Telegram's existing Media3-backed VideoPlayer.
     */
    @JvmStatic
    fun loadBannerAsset(context: Context, account: Int, userId: Long, callback: Consumer<T7RemoteAsset?>) {
        val appContext = context.applicationContext
        val prefs = appContext.getSharedPreferences("t7_settings", Context.MODE_PRIVATE)
        val path = prefs.getString("profile_${account}_${userId}_banner_asset", null)
        if (path.isNullOrBlank()) {
            callback.accept(null)
            return
        }

        T7AssetsApi.initialize(appContext)
        T7AssetsApi.loadCatalog(appContext, callback = { result ->
            val asset = result.getOrNull()?.firstOrNull {
                it.path == path && it.category == "banners"
            }
            callback.accept(asset)
        })
    }

    @JvmStatic
    fun loadBannerPreview(context: Context, account: Int, userId: Long, callback: Consumer<Bitmap?>) {
        val appContext = context.applicationContext
        val prefs = appContext.getSharedPreferences("t7_settings", Context.MODE_PRIVATE)
        val path = prefs.getString("profile_${account}_${userId}_banner_asset", null)
        if (path.isNullOrBlank()) {
            callback.accept(null)
            return
        }

        T7AssetsApi.initialize(appContext)
        T7AssetsApi.loadCatalog(appContext, callback = { result ->
            val asset = result.getOrNull()?.firstOrNull {
                it.path == path && it.category == "banners"
            }
            if (asset == null) {
                callback.accept(null)
            } else {
                T7AssetsApi.loadPreview(appContext, asset) { bitmap ->
                    callback.accept(bitmap)
                }
            }
        })
    }

    @JvmStatic
    fun loadFrame(context: Context, account: Int, userId: Long, callback: Consumer<Bitmap?>) {
        val appContext = context.applicationContext
        val prefs = appContext.getSharedPreferences("t7_settings", Context.MODE_PRIVATE)
        val path = prefs.getString("profile_${account}_${userId}_frame_asset", null)
        if (path.isNullOrBlank()) {
            callback.accept(null)
            return
        }

        T7AssetsApi.initialize(appContext)
        T7AssetsApi.loadCatalog(appContext, callback = { result ->
            val asset = result.getOrNull()?.firstOrNull {
                it.path == path && it.category == "frames"
            }
            if (asset == null) {
                callback.accept(null)
            } else {
                T7AssetsApi.loadPreview(appContext, asset) { bitmap ->
                    callback.accept(bitmap)
                }
            }
        })
    }
}
