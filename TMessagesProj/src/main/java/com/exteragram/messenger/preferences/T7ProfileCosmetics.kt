package com.exteragram.messenger.preferences

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.webkit.MimeTypeMap
import android.os.Handler
import android.os.Looper
import org.telegram.messenger.UserConfig
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.Executors
import java.util.concurrent.ConcurrentHashMap
import java.util.function.Consumer

data class T7LocalBanner(val uri: String, val mimeType: String)

private val t7LocalBannerPreviewWorker = Executors.newSingleThreadExecutor()
private val t7RemoteProfileWorker = Executors.newCachedThreadPool()
private val t7ProfileMain = Handler(Looper.getMainLooper())
private data class T7CachedProfileValue(val value: String?, val fetchedAt: Long)
private val t7ProfileValueCache = ConcurrentHashMap<String, T7CachedProfileValue>()
private val t7ProfileValuePending = HashMap<String, MutableList<Consumer<String?>>>()
private val t7BannerRepublishPending = ConcurrentHashMap.newKeySet<String>()
private const val T7_PROFILE_VALUE_CACHE_MS = 30_000L
private const val T7_PROFILE_NULL_VALUE = "\u0000"

private const val T7_PROFILE_API = "https://zwojhnrxjiodytelnhyz.supabase.co/functions/v1"

/**
 * Resolves the selected frame from the persistent T7 asset catalog.
 * The catalog and decoded previews are cached by T7AssetsApi, so opening
 * the profile does not trigger a fresh download after the first visit.
 */
object T7ProfileCosmetics {
    private fun getSelectedValue(context: Context, account: Int, userId: Long, name: String): String? {
        val key = "profile_${account}_${userId}_$name"
        val current = context.getSharedPreferences("t7_profile_cosmetics", Context.MODE_PRIVATE)
        current.getString(key, null)?.let { return it }
        val legacyValue = context.getSharedPreferences("t7_settings", Context.MODE_PRIVATE)
            .getString(key, null) ?: return null
        current.edit().putString(key, legacyValue).apply()
        return legacyValue
    }

    private fun resolveSelectedValue(
        context: Context,
        account: Int,
        userId: Long,
        name: String,
        callback: Consumer<String?>
    ) {
        val ownId = UserConfig.getInstance(account).clientUserId.toLong()
        // The owner also resolves the published URL from the server. The local picker URI
        // is only a fallback; it must not hide the public Storage URL from the owner's profile.
        if (userId == ownId && name != "custom_banner_url") {
            callback.accept(getSelectedValue(context, account, userId, name))
            return
        }

        val cacheKey = "$account:$userId:$name"
        val now = System.currentTimeMillis()
        val cached = t7ProfileValueCache[cacheKey]
        if (cached != null && now - cached.fetchedAt < T7_PROFILE_VALUE_CACHE_MS) {
            callback.accept(cached.value)
            return
        }

        // Reuse the last known public cosmetics immediately after app restart, then
        // refresh them in the background. This avoids a blank profile banner while
        // the profile metadata endpoint is waking up over a mobile connection.
        val profilePrefs = context.getSharedPreferences("t7_profile_cosmetics", Context.MODE_PRIVATE)
        val persistentKey = "profile_${account}_${userId}_$name"
        if (profilePrefs.contains(persistentKey)) {
            val persisted = profilePrefs.getString(persistentKey, null)
            callback.accept(persisted?.takeUnless { it == T7_PROFILE_NULL_VALUE })
        }

        synchronized(t7ProfileValuePending) {
            val waiting = t7ProfileValuePending[cacheKey]
            if (waiting != null) {
                waiting.add(callback)
                return
            }
            t7ProfileValuePending[cacheKey] = mutableListOf(callback)
        }

        t7RemoteProfileWorker.execute {
            var value: String? = null
            var requestSucceeded = false
            try {
                val url = URL("$T7_PROFILE_API/profile-cosmetics?user_id=" +
                    URLEncoder.encode(userId.toString(), "UTF-8"))
                val connection = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 8000
                    readTimeout = 10000
                    setRequestProperty("Accept", "application/json")
                }
                try {
                    if (connection.responseCode in 200..299) {
                        val response = JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
                        requestSucceeded = response.optBoolean("success", false)
                        val cosmetics = response.optJSONObject("cosmetics")
                        value = cosmetics?.optString(name)?.takeIf { !it.isNullOrBlank() && it != "null" }
                        if (requestSucceeded) {
                            // One successful profile request supplies every cosmetic field. Cache
                            // explicit empty values too, including profiles that have no row yet,
                            // so recycled list cells do not repeatedly request the same empty profile.
                            val fetchedAt = System.currentTimeMillis()
                            val prefix = "profile_${account}_${userId}_"
                            val editor = context.getSharedPreferences("t7_profile_cosmetics", Context.MODE_PRIVATE).edit()
                            listOf("banner_asset", "custom_banner_url", "frame_asset", "nicknameDesignId").forEach { field ->
                                val cachedValue = cosmetics?.optString(field)
                                    ?.takeIf { it.isNotBlank() && it != "null" }
                                t7ProfileValueCache["$account:$userId:$field"] =
                                    T7CachedProfileValue(cachedValue, fetchedAt)
                                editor.putString(prefix + field, cachedValue ?: T7_PROFILE_NULL_VALUE)
                            }
                            if (cosmetics != null) {
                                editor.putInt(prefix + "banner_scale", (cosmetics.optDouble("banner_scale", 1.0) * 100.0).toInt())
                                    // API coordinates are normalized (0.0..1.0); the renderer expects
                                    // offsets around the center (0 = centered), not absolute coordinates.
                                    .putInt(prefix + "banner_x", ((cosmetics.optDouble("banner_x", 0.5) - 0.5) * 100.0).toInt())
                                    .putInt(prefix + "banner_y", ((cosmetics.optDouble("banner_y", 0.5) - 0.5) * 100.0).toInt())
                            }
                            editor.apply()
                        }
                    }
                } finally {
                    connection.disconnect()
                }
            } catch (_: Throwable) { }
            val resolved = value
            if (requestSucceeded) {
                t7ProfileValueCache[cacheKey] = T7CachedProfileValue(resolved, System.currentTimeMillis())
            } else {
                // A transport/server failure is not an authoritative empty profile.
                // Do not emit null after serving a persisted banner: that made the
                // profile briefly show its image and then replace it with the green
                // placeholder when the background request timed out.
                t7ProfileValueCache.remove(cacheKey)
            }
            t7ProfileMain.post {
                val callbacks = synchronized(t7ProfileValuePending) {
                    t7ProfileValuePending.remove(cacheKey)?.toList().orEmpty()
                }
                if (requestSucceeded) {
                    callbacks.forEach { it.accept(resolved) }
                } else if (!profilePrefs.contains(persistentKey)) {
                    callbacks.forEach { it.accept(null) }
                }
            }
        }
    }

    /** Cached nickname design selection. Rendering code must never perform network I/O. */
    @JvmStatic
    fun getCachedNicknameDesignId(context: Context, account: Int, userId: Long): String? {
        return getSelectedValue(context.applicationContext, account, userId, "nicknameDesignId")
    }

    /** Loads the public nickname design selection for another profile. */
    @JvmStatic
    fun loadNicknameDesignId(context: Context, account: Int, userId: Long, callback: Consumer<String?>) {
        resolveSelectedValue(context.applicationContext, account, userId, "nicknameDesignId", callback)
    }

    /**
     * Public T7 Plus entitlement for profile presentation. This is intentionally
     * independent from Telegram Premium and is resolved from the owner's public profile.
     */
    @JvmStatic
    fun loadPlusStatus(context: Context, userId: Long, callback: Consumer<Boolean>) {
        val appContext = context.applicationContext
        t7RemoteProfileWorker.execute {
            var active = false
            try {
                val url = URL("$T7_PROFILE_API/profile-cosmetics?user_id=" +
                    URLEncoder.encode(userId.toString(), "UTF-8"))
                val connection = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 8000
                    readTimeout = 10000
                    setRequestProperty("Accept", "application/json")
                }
                try {
                    if (connection.responseCode in 200..299) {
                        val response = JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
                        active = response.optBoolean("plus_active", false)
                    }
                } finally {
                    connection.disconnect()
                }
            } catch (_: Throwable) {
                active = false
            }
            val result = active
            t7ProfileMain.post { callback.accept(result) }
        }
    }

    /** Update the public banner cache immediately after a successful upload. */
    @JvmStatic
    fun updateCustomBannerCache(context: Context, account: Int, userId: Long, publicUrl: String) {
        val appContext = context.applicationContext
        val key = "profile_${account}_${userId}_custom_banner_url"
        appContext.getSharedPreferences("t7_profile_cosmetics", Context.MODE_PRIVATE)
            .edit().putString(key, publicUrl).apply()
        t7ProfileValueCache["${account}:${userId}:custom_banner_url"] =
            T7CachedProfileValue(publicUrl, System.currentTimeMillis())
    }

    @JvmStatic
    fun loadCustomBanner(context: Context, account: Int, userId: Long, callback: Consumer<T7LocalBanner?>) {
        val appContext = context.applicationContext
        val ownId = UserConfig.getInstance(account).clientUserId.toLong()
        val isOwnProfile = userId == ownId
        val tag = "T7Banner"
        android.util.Log.i(tag, "loadCustomBanner account=$account userId=$userId isOwnProfile=$isOwnProfile")
        // Resolve the shared public URL for both the owner and visitors. This guarantees
        // that the owner's screen displays the same uploaded object that everyone else sees.
        resolveSelectedValue(appContext, account, userId, "custom_banner_url", Consumer { remoteUrl ->
            val localUriForLog = if (isOwnProfile) getSelectedValue(appContext, account, userId, "custom_banner_uri") else null
            android.util.Log.i(tag, "load resolved isOwnProfile=$isOwnProfile remote custom_banner_url=$remoteUrl local custom_banner_uri=$localUriForLog")
            if (!remoteUrl.isNullOrBlank() && (remoteUrl.startsWith("https://") || remoteUrl.startsWith("http://"))) {
                val extension = Uri.parse(remoteUrl).lastPathSegment?.substringAfterLast('.', "")?.lowercase().orEmpty()
                var mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension).orEmpty()
                // Supabase public object URLs often have extensionless storage keys.
                // Resolve the actual response Content-Type instead of silently hiding those banners.
                if (mime !in setOf("image/jpeg", "image/png", "image/webp", "image/gif")) {
                    try {
                        val connection = (URL(remoteUrl).openConnection() as HttpURLConnection).apply {
                            requestMethod = "HEAD"
                            connectTimeout = 8000
                            readTimeout = 8000
                            instanceFollowRedirects = true
                        }
                        try {
                            if (connection.responseCode in 200..299) {
                                mime = connection.contentType?.substringBefore(';')?.trim()?.lowercase().orEmpty()
                            }
                        } finally {
                            connection.disconnect()
                        }
                    } catch (_: Throwable) {
                        // Fall through to the local owner copy if this is their own banner.
                    }
                }
                if (mime in setOf("image/jpeg", "image/png", "image/webp", "image/gif")) {
                    callback.accept(T7LocalBanner(remoteUrl, mime))
                    return@Consumer
                }
            }
            // Upload may have failed or the profile may still use an older local-only banner.
            if (userId == ownId) {
                val value = getSelectedValue(appContext, account, userId, "custom_banner_uri")
                if (!value.isNullOrBlank()) {
                    val uri = Uri.parse(value)
                    val mime = appContext.contentResolver.getType(uri)
                        ?: MimeTypeMap.getSingleton().getMimeTypeFromExtension(uri.lastPathSegment?.substringAfterLast('.', "")?.lowercase().orEmpty())
                        ?: ""
                    if (mime in setOf("image/jpeg", "image/png", "image/webp", "image/gif")) {
                        android.util.Log.i(tag, "migration upload branch entered mime=$mime uri=$value")
                        // Older builds saved the selected banner URI locally before the
                        // upload/publication flow was reliable. When the owner opens their
                        // profile and no public URL exists, migrate that saved image once.
                        // Keep showing the local copy while the server publication runs.
                        callback.accept(T7LocalBanner(value, mime))
                        val publishKey = "$account:$userId:$value"
                        if (t7BannerRepublishPending.add(publishKey)) {
                            T7PlusApi.uploadCustomBanner(appContext, account, uri) { result ->
                                t7BannerRepublishPending.remove(publishKey)
                                // uploadCustomBanner persists the public URL and refreshes
                                // the cache only after both upload and metadata publication succeed.
                                result.onSuccess { publicUrl ->
                                    android.util.Log.i(tag, "migration upload success public_url=$publicUrl")
                                }.onFailure { error ->
                                    android.util.Log.e(tag, "migration upload failed: ${error.javaClass.simpleName}: ${error.message}", error)
                                }
                            }
                        }
                        return@Consumer
                    } else {
                        android.util.Log.w(tag, "migration upload branch not entered: unsupported local MIME=$mime uri=$value")
                    }
                } else {
                    android.util.Log.i(tag, "migration upload branch not entered: local custom_banner_uri missing")
                }
            } else {
                android.util.Log.i(tag, "migration upload branch not entered: not own profile")
            }
            callback.accept(null)
        })
    }

    @JvmStatic
    fun loadCustomBannerPreview(context: Context, uriValue: String, callback: Consumer<Bitmap?>) {
        val appContext = context.applicationContext
        t7LocalBannerPreviewWorker.execute {
            var bitmap: Bitmap? = null
            try {
                val uri = Uri.parse(uriValue)
                if (uri.scheme == "https" || uri.scheme == "http") {
                    val bytes = URL(uriValue).openStream().use { it.readBytes() }
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                    if (bounds.outWidth > 0 && bounds.outHeight > 0) {
                        var sample = 1
                        val longest = maxOf(bounds.outWidth, bounds.outHeight)
                        while (longest / (sample * 2) >= 960) sample *= 2
                        val options = BitmapFactory.Options().apply { inSampleSize = sample }
                        bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
                    }
                } else {
                    val mime = appContext.contentResolver.getType(uri).orEmpty()
                    if (mime.startsWith("video/")) {
                        val retriever = MediaMetadataRetriever()
                        try {
                            retriever.setDataSource(appContext, uri)
                            bitmap = retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                        } finally {
                            retriever.release()
                        }
                    } else if (mime.startsWith("image/")) {
                        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        appContext.contentResolver.openInputStream(uri)?.use {
                            BitmapFactory.decodeStream(it, null, bounds)
                        }
                        if (bounds.outWidth > 0 && bounds.outHeight > 0) {
                            var sample = 1
                            val longest = maxOf(bounds.outWidth, bounds.outHeight)
                            while (longest / (sample * 2) >= 960) sample *= 2
                            val options = BitmapFactory.Options().apply { inSampleSize = sample }
                            appContext.contentResolver.openInputStream(uri)?.use {
                                bitmap = BitmapFactory.decodeStream(it, null, options)
                            }
                        }
                    }
                }
                bitmap?.let { source ->
                    val scale = minOf(1f, 1280f / maxOf(source.width, source.height))
                    if (scale < 1f) {
                        bitmap = Bitmap.createScaledBitmap(source,
                            (source.width * scale).toInt().coerceAtLeast(1),
                            (source.height * scale).toInt().coerceAtLeast(1), true).also {
                            if (it !== source) source.recycle()
                        }
                    }
                }
            } catch (_: Throwable) {
                bitmap = null
            }
            callback.accept(bitmap)
        }
    }


    /**
     * Resolve the selected banner metadata without decoding its poster. ProfileActivity
     * uses this to stream WEBM through Telegram's existing Media3-backed VideoPlayer.
     */
    /**
     * Decode a user-uploaded GIF as a native animated drawable. The file is decoded
     * off the UI thread; remote public URLs are downloaded with the same 8 MB limit
     * enforced by the upload endpoint.
     */
    @JvmStatic
    fun loadCustomBannerAnimation(context: Context, uriValue: String, callback: Consumer<android.graphics.drawable.Drawable?>) {
        val appContext = context.applicationContext
        t7LocalBannerPreviewWorker.execute {
            var drawable: android.graphics.drawable.Drawable? = null
            try {
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                    val uri = Uri.parse(uriValue)
                    val source = if (uri.scheme == "https" || uri.scheme == "http") {
                        val connection = (URL(uriValue).openConnection() as HttpURLConnection).apply {
                            connectTimeout = 12000
                            readTimeout = 30000
                            instanceFollowRedirects = true
                        }
                        val bytes = try {
                            if (connection.responseCode !in 200..299) throw IllegalStateException("Не удалось загрузить GIF")
                            val length = connection.getHeaderField("Content-Length")?.toLongOrNull() ?: -1L
                            if (length > 8L * 1024L * 1024L) throw IllegalStateException("GIF не должен превышать 8 МБ")
                            connection.inputStream.use { input ->
                                val output = java.io.ByteArrayOutputStream()
                                val buffer = ByteArray(16 * 1024)
                                var total = 0
                                while (true) {
                                    val count = input.read(buffer)
                                    if (count < 0) break
                                    total += count
                                    if (total > 8 * 1024 * 1024) throw IllegalStateException("GIF не должен превышать 8 МБ")
                                    output.write(buffer, 0, count)
                                }
                                output.toByteArray()
                            }
                        } finally {
                            connection.disconnect()
                        }
                        android.graphics.ImageDecoder.createSource(java.nio.ByteBuffer.wrap(bytes))
                    } else {
                        android.graphics.ImageDecoder.createSource(appContext.contentResolver, uri)
                    }
                    val decoded = android.graphics.ImageDecoder.decodeDrawable(source)
                    if (decoded is android.graphics.drawable.AnimatedImageDrawable) {
                        decoded.repeatCount = android.graphics.drawable.AnimatedImageDrawable.REPEAT_INFINITE
                        drawable = decoded
                    }
                }
            } catch (_: Throwable) {
                drawable = null
            }
            val result = drawable
            t7ProfileMain.post { callback.accept(result) }
        }
    }

    @JvmStatic
    fun loadBannerAsset(context: Context, account: Int, userId: Long, callback: Consumer<T7RemoteAsset?>) {
        val appContext = context.applicationContext
        resolveSelectedValue(appContext, account, userId, "banner_asset", Consumer { path ->
            if (path.isNullOrBlank()) {
                callback.accept(null)
                return@Consumer
            }
            T7AssetsApi.initialize(appContext)
            T7AssetsApi.loadCatalog(appContext, callback = { result ->
                val asset = result.getOrNull()?.firstOrNull { it.path == path && it.category == "banners" }
                callback.accept(asset)
            }, notifyRefresh = true)
        })
    }

    @JvmStatic
    fun loadBannerPreview(context: Context, account: Int, userId: Long, callback: Consumer<Bitmap?>) {
        val appContext = context.applicationContext
        resolveSelectedValue(appContext, account, userId, "banner_asset", Consumer { path ->
            if (path.isNullOrBlank()) {
                callback.accept(null)
                return@Consumer
            }
            T7AssetsApi.initialize(appContext)
            T7AssetsApi.loadCatalog(appContext, callback = { result ->
                val asset = result.getOrNull()?.firstOrNull { it.path == path && it.category == "banners" }
                if (asset == null) {
                    callback.accept(null)
                } else {
                    T7AssetsApi.loadPreview(appContext, asset) { bitmap -> callback.accept(bitmap) }
                }
            }, notifyRefresh = true)
        })
    }

    @JvmStatic
    fun loadFrameAnimation(context: Context, account: Int, userId: Long, callback: Consumer<android.graphics.drawable.Drawable?>) {
        val appContext = context.applicationContext
        resolveSelectedValue(appContext, account, userId, "frame_asset", Consumer { path ->
            if (path.isNullOrBlank()) {
                callback.accept(null)
                return@Consumer
            }
            T7AssetsApi.initialize(appContext)
            T7AssetsApi.loadCatalog(appContext, callback = { result ->
                val asset = result.getOrNull()?.firstOrNull { it.path == path && it.category == "frames" }
                if (asset == null || !asset.isAnimated ||
                    android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.P) {
                    callback.accept(null)
                } else {
                    T7AssetsApi.loadAnimatedPreview(appContext, asset) { drawable -> callback.accept(drawable) }
                }
            }, notifyRefresh = true)
        })
    }

    @JvmStatic
    fun loadFrame(context: Context, account: Int, userId: Long, callback: Consumer<Bitmap?>) {
        val appContext = context.applicationContext
        resolveSelectedValue(appContext, account, userId, "frame_asset", Consumer { path ->
            if (path.isNullOrBlank()) {
                callback.accept(null)
                return@Consumer
            }
            T7AssetsApi.initialize(appContext)
            T7AssetsApi.loadCatalog(appContext, callback = { result ->
                val asset = result.getOrNull()?.firstOrNull { it.path == path && it.category == "frames" }
                if (asset == null) {
                    callback.accept(null)
                } else if (asset.isAnimated) {
                    T7AssetsApi.loadStaticFallback(appContext, asset) { bitmap -> callback.accept(bitmap) }
                } else {
                    T7AssetsApi.loadPreview(appContext, asset) { bitmap -> callback.accept(bitmap) }
                }
            }, notifyRefresh = true)
        })
    }
}
