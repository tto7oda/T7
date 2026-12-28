package com.exteragram.messenger.preferences

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.util.LruCache
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

data class T7RemoteAsset(
    val id: String,
    val category: String,
    val name: String,
    val path: String,
    val size: Long,
    val mimeType: String,
    val url: String
)

object T7AssetsApi {
    private const val PREFS = "t7_asset_cache"
    private const val CATALOG_KEY = "catalog_json"
    private const val PREVIEW_CACHE_LIMIT_BYTES = 120L * 1024L * 1024L
    private val workers = Executors.newFixedThreadPool(4)
    // Preview decoding/downloading is isolated from catalog requests and has a hard
    // queue limit so a fast scroll cannot enqueue an unbounded number of bitmaps.
    private val previewWorkers = ThreadPoolExecutor(
        2, 2, 0L, TimeUnit.MILLISECONDS, ArrayBlockingQueue<Runnable>(64),
        ThreadPoolExecutor.AbortPolicy()
    )
    private val previewCache = object : LruCache<String, Bitmap>(24 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }
    private val pending = ConcurrentHashMap<String, MutableList<(Bitmap?) -> Unit>>()
    @Volatile private var appContext: Context? = null
    @Volatile private var catalogCache: List<T7RemoteAsset>? = null
    private val catalogRefreshLock = Any()
    private var catalogLoadInFlight = false
    private val catalogLoadCallbacks = ArrayList<(Result<List<T7RemoteAsset>>) -> Unit>()
    private var catalogRefreshInFlight = false
    private val catalogRefreshCallbacks = ArrayList<(Result<List<T7RemoteAsset>>) -> Unit>()
    const val BASE_URL = "https://t7-assets-api.vercel.app"

    fun initialize(context: Context) {
        appContext = context.applicationContext
    }

    private fun cacheFile(key: String, preserveAlpha: Boolean): File? {
        val context = appContext ?: return null
        val digest = MessageDigest.getInstance("SHA-256").digest(key.toByteArray())
            .joinToString("") { "%02x".format(it) }
        val dir = File(context.filesDir, "t7_asset_previews")
        if (!dir.exists()) dir.mkdirs()
        return File(dir, "$digest.${if (preserveAlpha) "png" else "jpg"}")
    }

    private fun videoCacheFile(key: String): File? {
        val context = appContext ?: return null
        val digest = MessageDigest.getInstance("SHA-256").digest(key.toByteArray())
            .joinToString("") { "%02x".format(it) }
        val dir = File(context.cacheDir, "t7_asset_video_work")
        if (!dir.exists()) dir.mkdirs()
        return File(dir, "$digest.webm")
    }

    /**
     * Keep persistent previews for fast reopening, but cap their total disk footprint.
     * Access updates lastModified so the least recently used previews are evicted first.
     */
    private fun trimPreviewCache() {
        val context = appContext ?: return
        val directory = File(context.filesDir, "t7_asset_previews")
        // Only completed JPEG posters belong to this persistent cache.
        // Ignore .tmp files currently being written by concurrent downloads.
        val files = directory.listFiles()?.filter {
            it.isFile && (it.extension.equals("jpg", ignoreCase = true) || it.extension.equals("png", ignoreCase = true))
        } ?: return
        var totalBytes = files.sumOf { it.length() }
        if (totalBytes <= PREVIEW_CACHE_LIMIT_BYTES) return
        for (file in files.sortedBy { it.lastModified() }) {
            if (totalBytes <= PREVIEW_CACHE_LIMIT_BYTES) break
            val length = file.length()
            if (file.delete()) totalBytes -= length
        }
    }

    private fun downloadToFile(url: String, destination: File): Boolean {
        val temp = File(destination.parentFile, destination.name + ".tmp")
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 12000
            readTimeout = 30000
            instanceFollowRedirects = true
            setRequestProperty("Accept", "*/*")
            setRequestProperty("User-Agent", "T7-Android/13.2.2")
        }
        return try {
            if (connection.responseCode !in 200..299) return false
            connection.inputStream.use { input ->
                temp.outputStream().use { output -> input.copyTo(output) }
            }
            if (temp.length() <= 0L) {
                temp.delete()
                false
            } else {
                if (destination.exists()) destination.delete()
                temp.renameTo(destination)
            }
        } finally {
            connection.disconnect()
            if (temp.exists()) temp.delete()
        }
    }

    fun loadCatalog(
        context: android.content.Context,
        callback: (Result<List<T7RemoteAsset>>) -> Unit,
        notifyRefresh: Boolean = false
    ) {
        val initializedContext = appContext ?: context.applicationContext.also { appContext = it }
        catalogCache?.let {
            callback(Result.success(it))
            refreshCatalogInBackground(initializedContext) { refreshed ->
                if (notifyRefresh) callback(refreshed)
            }
            return
        }

        val cached = initializedContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(CATALOG_KEY, null)
        if (!cached.isNullOrBlank()) {
            try {
                val parsed = parseCatalog(JSONObject(cached))
                catalogCache = parsed
                callback(Result.success(parsed))
                refreshCatalogInBackground(initializedContext) { refreshed ->
                    if (notifyRefresh) callback(refreshed)
                }
                return
            } catch (_: Throwable) {
                // A corrupt persisted catalog must not prevent a network recovery.
            }
        }

        val shouldStartLoad = synchronized(catalogRefreshLock) {
            catalogLoadCallbacks.add(callback)
            if (catalogLoadInFlight) {
                false
            } else {
                catalogLoadInFlight = true
                true
            }
        }
        if (!shouldStartLoad) return

        workers.execute {
            val result = try {
                val parsed = fetchCatalog()
                catalogCache = parsed
                initializedContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                    .putString(CATALOG_KEY, catalogToJson(parsed).toString()).apply()
                Result.success(parsed)
            } catch (error: Throwable) {
                Result.failure(error)
            }
            val callbacks = synchronized(catalogRefreshLock) {
                catalogLoadInFlight = false
                catalogLoadCallbacks.toList().also { catalogLoadCallbacks.clear() }
            }
            callbacks.forEach { listener ->
                try { listener(result) } catch (_: Throwable) { }
            }
        }
    }

    /**
     * Refreshes a cached catalog without blocking the caller. When a refresh is already
     * running, callbacks join that request instead of starting duplicate network loads.
     * A cache hit is delivered immediately by loadCatalog(); this callback receives the
     * fresh catalog when the background request completes.
     */
    private fun refreshCatalogInBackground(
        context: Context,
        callback: ((Result<List<T7RemoteAsset>>) -> Unit)? = null
    ) {
        val shouldStart = synchronized(catalogRefreshLock) {
            callback?.let { catalogRefreshCallbacks.add(it) }
            if (catalogRefreshInFlight) {
                false
            } else {
                catalogRefreshInFlight = true
                true
            }
        }
        if (!shouldStart) return

        workers.execute {
            var result: Result<List<T7RemoteAsset>>
            try {
                val fresh = fetchCatalog()
                val old = catalogCache
                catalogCache = fresh
                context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                    .putString(CATALOG_KEY, catalogToJson(fresh).toString()).apply()
                if (old != null) {
                    val oldIds = old.map { it.id }.toSet()
                    val added = fresh.filter { it.id !in oldIds }
                    if (added.isNotEmpty()) {
                        val frameCount = added.count { it.category == "frames" }
                        val bannerCount = added.count { it.category == "banners" }
                        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                            .putInt("catalog_new_frames", frameCount)
                            .putInt("catalog_new_banners", bannerCount)
                            .putBoolean("catalog_has_updates", true)
                            .apply()
                    }
                }
                result = Result.success(fresh)
            } catch (error: Throwable) {
                result = Result.failure(error)
            }

            val callbacks = synchronized(catalogRefreshLock) {
                catalogRefreshInFlight = false
                catalogRefreshCallbacks.toList().also { catalogRefreshCallbacks.clear() }
            }
            callbacks.forEach { listener ->
                try { listener(result) } catch (_: Throwable) { }
            }
        }
    }

    private fun fetchCatalog(): List<T7RemoteAsset> {
        val connection = (URL("$BASE_URL/api/catalog").openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 12000
            readTimeout = 20000
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "T7-Android/13.2.2")
        }
        try {
            if (connection.responseCode !in 200..299) {
                val status = connection.responseCode
                val detail = connection.errorStream?.bufferedReader()?.use { it.readText() }?.take(240)
                throw IllegalStateException("Assets API: HTTP $status${detail?.let { ": $it" } ?: ""}")
            }
            return parseCatalog(JSONObject(connection.inputStream.bufferedReader().use { it.readText() }))
        } finally {
            connection.disconnect()
        }
    }

    private fun parseCatalog(json: JSONObject): List<T7RemoteAsset> {
        val categories = json.getJSONObject("categories")
        val assets = ArrayList<T7RemoteAsset>()
        val keys = categories.keys()
        while (keys.hasNext()) {
            val category = keys.next()
            val list = categories.getJSONArray(category)
            for (index in 0 until list.length()) {
                val item = list.getJSONObject(index)
                assets.add(T7RemoteAsset(
                    id = item.getString("id"), category = category,
                    name = item.getString("name"), path = item.getString("path"),
                    size = item.optLong("size"), mimeType = item.optString("mimeType"),
                    url = item.getString("url")
                ))
            }
        }
        return assets.sortedWith(compareBy<T7RemoteAsset> { it.category }.thenBy { it.name.lowercase() })
    }

    private fun catalogToJson(assets: List<T7RemoteAsset>) = JSONObject().apply {
        val categories = JSONObject()
        assets.groupBy { it.category }.forEach { (category, items) ->
            categories.put(category, JSONArray().apply {
                items.forEach { asset -> put(JSONObject().apply {
                    put("id", asset.id); put("name", asset.name); put("path", asset.path)
                    put("size", asset.size); put("mimeType", asset.mimeType); put("url", asset.url)
                }) }
            })
        }
        put("categories", categories)
    }

    fun loadPreview(context: android.content.Context, asset: T7RemoteAsset, callback: (Bitmap?) -> Unit) {
        // Include the remote size in the key so replacing an asset at the same path
        // invalidates its old poster without requiring a full cache purge.
        val key = "${asset.path}:${asset.size}:${asset.mimeType}"
        previewCache.get(key)?.let { callback(it); return }
        synchronized(pending) {
            val callbacks = pending[key]
            if (callbacks != null) {
                callbacks.add(callback)
                return
            }
            pending[key] = mutableListOf(callback)
        }
        try {
            previewWorkers.execute {
            var bitmap: Bitmap? = null
            try {
                val normalizedMime = asset.mimeType.lowercase(java.util.Locale.ROOT)
                val preserveAlpha = asset.category.equals("frames", ignoreCase = true)
                    || normalizedMime == "image/png" || normalizedMime == "image/webp"
                val isVideo = normalizedMime.startsWith("video/")
                val posterFile = cacheFile(key, preserveAlpha)
                if (posterFile != null && posterFile.exists() && posterFile.length() > 0L) {
                    posterFile.setLastModified(System.currentTimeMillis())
                    bitmap = decodeSampled(posterFile)
                    if (bitmap == null) posterFile.delete()
                }

                if (bitmap == null && isVideo) {
                    val url = if (asset.url.startsWith("http")) asset.url else BASE_URL + asset.url

                    // The asset API supports HTTP Range requests. Let the platform retriever
                    // seek remotely first, so opening a banner does not require downloading
                    // the complete WEBM just to obtain its first frame.
                    bitmap = try {
                        val retriever = MediaMetadataRetriever()
                        try {
                            retriever.setDataSource(url, emptyMap())
                            retriever.getFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                                ?.let { scaleBitmap(it, 480) }
                        } finally {
                            retriever.release()
                        }
                    } catch (_: Throwable) {
                        null
                    }

                    // Compatibility fallback for servers/devices that cannot retrieve
                    // remote media through the HTTP Range path.
                    if (bitmap == null) {
                        val videoFile = videoCacheFile(key)
                        if (videoFile != null && downloadToFile(url, videoFile)) {
                            val retriever = MediaMetadataRetriever()
                            try {
                                retriever.setDataSource(videoFile.absolutePath)
                                bitmap = retriever.getFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                                    ?.let { scaleBitmap(it, 480) }
                            } finally {
                                retriever.release()
                                videoFile.delete()
                            }
                        }
                    }
                    bitmap?.let { savePreview(it, posterFile, preserveAlpha) }
                } else if (bitmap == null) {
                    val url = if (asset.url.startsWith("http")) asset.url else BASE_URL + asset.url
                    val destination = posterFile
                    if (destination != null && downloadToFile(url, destination)) {
                        bitmap = decodeSampled(destination)
                        if (bitmap == null) destination.delete()
                    } else if (destination == null) {
                        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
                            connectTimeout = 10000
                            readTimeout = 20000
                            instanceFollowRedirects = true
                            setRequestProperty("User-Agent", "T7-Android/13.2.2")
                            setRequestProperty("Accept", "*/*")
                        }
                        try {
                            if (connection.responseCode in 200..299) {
                                bitmap = decodeSampled(connection.inputStream.use { it.readBytes() })
                            }
                        } finally {
                            connection.disconnect()
                        }
                    }
                }
                bitmap?.let { previewCache.put(key, it) }
            } catch (_: Throwable) { }
            trimPreviewCache()
            val listeners = synchronized(pending) { pending.remove(key)?.toList().orEmpty() }
            listeners.forEach { listener -> try { listener(bitmap) } catch (_: Throwable) { } }
            }
        } catch (_: RejectedExecutionException) {
            // Never strand callbacks when the bounded queue is full.
            val listeners = synchronized(pending) { pending.remove(key)?.toList().orEmpty() }
            listeners.forEach { listener -> try { listener(null) } catch (_: Throwable) { } }
        }
    }

    private fun decodeSampled(file: File): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        val longestSide = maxOf(bounds.outWidth, bounds.outHeight)
        while (longestSide / (sample * 2) >= 480) sample *= 2
        return BitmapFactory.decodeFile(file.absolutePath, BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
            inScaled = false
        })
    }

    private fun decodeSampled(bytes: ByteArray): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        val longestSide = maxOf(bounds.outWidth, bounds.outHeight)
        while (longestSide / (sample * 2) >= 480) sample *= 2
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
            inScaled = false
        })
    }

    private fun scaleBitmap(source: Bitmap, maxSide: Int): Bitmap {
        val scale = minOf(1f, maxSide.toFloat() / maxOf(source.width, source.height))
        if (scale >= 1f) return source
        return Bitmap.createScaledBitmap(source, (source.width * scale).toInt().coerceAtLeast(1),
            (source.height * scale).toInt().coerceAtLeast(1), true).also { if (it !== source) source.recycle() }
    }

    private fun savePreview(bitmap: Bitmap, file: File?, preserveAlpha: Boolean) {
        if (file == null) return
        val temp = File(file.parentFile, file.name + ".tmp")
        try {
            val written = temp.outputStream().use {
                if (preserveAlpha) bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
                else bitmap.compress(Bitmap.CompressFormat.JPEG, 86, it)
            }
            if (written && temp.length() > 0L) {
                if (file.exists()) file.delete()
                if (!temp.renameTo(file)) temp.delete()
                else file.setLastModified(System.currentTimeMillis())
            } else {
                temp.delete()
            }
        } catch (_: Throwable) {
            temp.delete()
        }
    }
}
