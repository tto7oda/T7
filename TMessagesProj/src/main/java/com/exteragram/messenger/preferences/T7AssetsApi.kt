package com.exteragram.messenger.preferences

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.drawable.Drawable
import android.os.Build
import org.telegram.messenger.AndroidUtilities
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

data class T7RemoteAsset @JvmOverloads constructor(
    val id: String,
    val category: String,
    val name: String,
    val path: String,
    val size: Long,
    val mimeType: String,
    val url: String,
    val format: String = "",
    val framesCount: Int? = null,
    val durationMs: Long? = null,
    val tier: String = "",
    val heroOk: Boolean = false,
    val previewUrl: String? = null,
    val staticUrl: String? = null,
    val collectionId: String? = null,
    val source: String = "supabase"
) {
    val isAnimated: Boolean
        get() = format.equals("webp_anim", ignoreCase = true) ||
            format.equals("gif", ignoreCase = true) ||
            (framesCount ?: 0) > 1 || (durationMs ?: 0L) > 0L ||
            mimeType.startsWith("video/", ignoreCase = true) ||
            mimeType.equals("image/gif", ignoreCase = true)
}

object T7AssetsApi {
    private const val PREFS = "t7_asset_cache"
    private const val CATALOG_KEY = "catalog_json"
    private const val KEEP_V5_CATALOG_KEY = "keep_v5_catalog_json"
    private const val KEEP_V5_WARNING_KEY = "keep_v5_catalog_warning"
    private const val KEEP_V5_BASE_URL = "https://storage.yandexcloud.net/t7-frames/Keep-v5/"
    private const val KEEP_V5_CATALOG_URL = KEEP_V5_BASE_URL + "catalog.json"
    private const val PREVIEW_CACHE_LIMIT_BYTES = 120L * 1024L * 1024L
    private const val MAX_PREVIEW_DOWNLOAD_BYTES = 64L * 1024L * 1024L
    private const val MAX_ANIMATED_PREVIEW_BYTES = 32L * 1024L * 1024L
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
    @Volatile var lastCatalogWarning: String? = null
        private set
    private val catalogRefreshLock = Any()
    private var catalogLoadInFlight = false
    private val catalogLoadCallbacks = ArrayList<(Result<List<T7RemoteAsset>>) -> Unit>()
    private var catalogRefreshInFlight = false
    private val catalogRefreshCallbacks = ArrayList<(Result<List<T7RemoteAsset>>) -> Unit>()
    const val SUPABASE_BANNER_STORAGE_BASE_URL = "https://zwojhnrxjiodytelnhyz.supabase.co/storage/v1/object/public/t7-banner-catalog/"
    private const val SUPABASE_BANNER_CATALOG_URL = "https://zwojhnrxjiodytelnhyz.supabase.co/functions/v1/profile-banner-catalog"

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

    private fun downloadToFile(
        url: String,
        destination: File,
        maxBytes: Long = MAX_PREVIEW_DOWNLOAD_BYTES
    ): Boolean {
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
            val declaredLength = connection.getHeaderField("Content-Length")?.toLongOrNull() ?: -1L
            if (declaredLength > maxBytes) return false
            var totalBytes = 0L
            connection.inputStream.use { input ->
                temp.outputStream().use { output ->
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        totalBytes += count
                        if (totalBytes > maxBytes) {
                            temp.delete()
                            return false
                        }
                        output.write(buffer, 0, count)
                    }
                }
            }
            if (totalBytes <= 0L || !temp.isFile) {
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

        val cachedPrefs = initializedContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        lastCatalogWarning = cachedPrefs.getString(KEEP_V5_WARNING_KEY, null)
        val cached = cachedPrefs.getString(CATALOG_KEY, null)
        if (!cached.isNullOrBlank()) {
            try {
                val parsed = filterVisibleAssets(parseCatalog(JSONObject(cached)))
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
                val parsed = filterVisibleAssets(fetchCatalog())
                catalogCache = parsed
                val prefs = initializedContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                prefs.edit().putString(CATALOG_KEY, catalogToJson(parsed).toString())
                    .also { editor ->
                        if (lastCatalogWarning.isNullOrBlank()) editor.remove(KEEP_V5_WARNING_KEY)
                        else editor.putString(KEEP_V5_WARNING_KEY, lastCatalogWarning)
                    }.apply()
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
                val fresh = filterVisibleAssets(fetchCatalog())
                val old = catalogCache
                catalogCache = fresh
                val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                prefs.edit().putString(CATALOG_KEY, catalogToJson(fresh).toString())
                    .also { editor ->
                        if (lastCatalogWarning.isNullOrBlank()) editor.remove(KEEP_V5_WARNING_KEY)
                        else editor.putString(KEEP_V5_WARNING_KEY, lastCatalogWarning)
                    }.apply()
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

    /**
     * Frames are sourced exclusively from Yandex Keep-v5 and profile banners
     * exclusively from Supabase. Legacy cached banner entries are filtered out.
     */
    private fun filterVisibleAssets(assets: List<T7RemoteAsset>): List<T7RemoteAsset> =
        assets.filterNot {
            (it.category == "frames" && it.source != "keep-v5") ||
                (it.category == "banners" && it.source != "supabase")
        }
    private fun fetchCatalog(): List<T7RemoteAsset> {
        val context = appContext
        val prefs = context?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        var keepV5Warning: String? = null
        val keepV5 = try {
            val json = fetchJson(KEEP_V5_CATALOG_URL, "Yandex Keep-v5")
            val parsed = parseKeepV5Catalog(json)
            prefs?.edit()?.putString(KEEP_V5_CATALOG_KEY, json.toString())?.apply()
            parsed
        } catch (error: Throwable) {
            val reason = error.message ?: "неизвестная ошибка сети"
            val cachedJson = prefs?.getString(KEEP_V5_CATALOG_KEY, null)
            val cachedKeepV5 = try {
                if (cachedJson.isNullOrBlank()) emptyList()
                else parseKeepV5Catalog(JSONObject(cachedJson))
            } catch (_: Throwable) {
                emptyList()
            }
            keepV5Warning = if (cachedKeepV5.isNotEmpty()) {
                "Yandex Keep-v5 временно недоступен. Показана последняя сохранённая версия каталога. $reason"
            } else {
                "Yandex Keep-v5 недоступен; коллекция рамок временно не обновлена: $reason"
            }
            cachedKeepV5
        }

        var bannerWarning: String? = null
        val banners = try {
            parseCatalog(fetchJson(SUPABASE_BANNER_CATALOG_URL, "Supabase banners"))
                .filter { it.category == "banners" && it.source == "supabase" }
        } catch (error: Throwable) {
            bannerWarning = "Каталог баннеров Supabase временно недоступен: ${error.message ?: "ошибка сети"}"
            emptyList()
        }

        lastCatalogWarning = listOfNotNull(keepV5Warning, bannerWarning).joinToString(" ")
            .takeIf { it.isNotBlank() }
        if (keepV5.isEmpty() && banners.isEmpty() && !lastCatalogWarning.isNullOrBlank()) {
            throw IllegalStateException(lastCatalogWarning)
        }

        // Frames remain on Yandex Keep-v5. The shared banner catalogue and all
        // banner media are served from Supabase; the legacy catalogue is no longer used.
        return (keepV5 + banners).sortedWith(
            compareBy<T7RemoteAsset> { it.category }.thenBy { it.name.lowercase() }
        )
    }

    private fun fetchJson(url: String, label: String): JSONObject {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 12000
            readTimeout = 25000
            instanceFollowRedirects = true
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "T7-Android/13.2.2")
        }
        try {
            val status = connection.responseCode
            if (status !in 200..299) {
                val detail = connection.errorStream?.bufferedReader()?.use { it.readText() }?.take(240)
                throw IllegalStateException("$label: HTTP $status${detail?.let { ": $it" } ?: ""}")
            }
            return JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
        } finally {
            connection.disconnect()
        }
    }

    private fun parseKeepV5Catalog(json: JSONObject): List<T7RemoteAsset> {
        val collections = json.optJSONArray("collections")
            ?: throw IllegalStateException("Keep-v5 catalog has no collections array")
        val assets = ArrayList<T7RemoteAsset>()
        for (collectionIndex in 0 until collections.length()) {
            val collection = collections.optJSONObject(collectionIndex) ?: continue
            val collectionTitle = collection.optString("title").ifBlank { collection.optString("name") }
            val collectionId = collection.optString("id")
                .ifBlank { collection.optString("slug").ifBlank { collectionTitle } }
            val items = collection.optJSONArray("items") ?: continue
            for (itemIndex in 0 until items.length()) {
                val item = items.optJSONObject(itemIndex) ?: continue
                val assetPath = item.optString("asset")
                if (assetPath.isBlank()) continue
                val resolvedAsset = resolveKeepV5Url(assetPath) ?: continue
                val normalizedPath = normalizeKeepV5Path(assetPath)
                val id = item.optString("id").ifBlank { normalizedPath }
                val format = item.optString("format")
                val framesCount = if (item.has("frames_count") && !item.isNull("frames_count"))
                    item.optInt("frames_count") else null
                val durationMs = if (item.has("duration_ms") && !item.isNull("duration_ms"))
                    item.optLong("duration_ms") else null
                val staticPath = item.optString("static_fallback")
                val previewPath = item.optString("preview")
                    .ifBlank {
                        when {
                            staticPath.isNotBlank() -> staticPath
                            format.equals("webp_anim", ignoreCase = true) || (framesCount ?: 0) > 1 -> {
                                val stem = assetPath.substringBeforeLast('.', assetPath)
                                "${stem}_prev.webp"
                            }
                            else -> ""
                        }
                    }
                val sizeBytes = when {
                    item.has("size_bytes") -> item.optLong("size_bytes")
                    item.has("size_kb") -> item.optLong("size_kb") * 1024L
                    else -> 0L
                }
                assets.add(T7RemoteAsset(
                    id = "keep-v5:$collectionId:$id",
                    category = "frames",
                    name = item.optString("title").ifBlank { id },
                    path = normalizedPath,
                    size = sizeBytes,
                    mimeType = mimeTypeFor(assetPath),
                    url = resolvedAsset,
                    format = format,
                    framesCount = framesCount,
                    durationMs = durationMs,
                    tier = item.optString("tier"),
                    heroOk = item.optBoolean("hero_ok", false),
                    previewUrl = resolveKeepV5Url(previewPath),
                    staticUrl = resolveKeepV5Url(staticPath),
                    collectionId = collectionId,
                    source = "keep-v5"
                ))
            }
        }
        if (assets.isEmpty()) throw IllegalStateException("Keep-v5 catalog contains no frame items")
        return assets
    }

    private fun normalizeKeepV5Path(path: String): String {
        val clean = path.trimStart('/')
        return if (clean.startsWith("Keep-v5/", ignoreCase = true)) clean else "Keep-v5/$clean"
    }

    private fun resolveKeepV5Url(path: String): String? {
        if (path.isBlank()) return null
        if (path.startsWith("https://", ignoreCase = true) || path.startsWith("http://", ignoreCase = true)) {
            return path
        }
        val clean = path.trimStart('/').removePrefix("Keep-v5/").removePrefix("keep-v5/")
        return KEEP_V5_BASE_URL + clean
    }

    private fun mimeTypeFor(path: String): String {
        val clean = path.substringBefore('?').lowercase(java.util.Locale.ROOT)
        return when {
            clean.endsWith(".webp") -> "image/webp"
            clean.endsWith(".png") -> "image/png"
            clean.endsWith(".jpg") || clean.endsWith(".jpeg") -> "image/jpeg"
            clean.endsWith(".gif") -> "image/gif"
            clean.endsWith(".webm") -> "video/webm"
            clean.endsWith(".mp4") -> "video/mp4"
            else -> "application/octet-stream"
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
                    size = item.optLong("size"),
                    mimeType = item.optString("mimeType").ifBlank {
                        mimeTypeFor(item.optString("url").ifBlank { item.optString("path") })
                    },
                    url = item.getString("url"),
                    format = item.optString("format"),
                    framesCount = if (item.has("frames_count") && !item.isNull("frames_count")) item.optInt("frames_count") else null,
                    durationMs = if (item.has("duration_ms") && !item.isNull("duration_ms")) item.optLong("duration_ms") else null,
                    tier = item.optString("tier"),
                    heroOk = item.optBoolean("hero_ok", false),
                    previewUrl = resolvePreviewUrl(
                        item.optString("preview").ifBlank { item.optString("previewUrl") },
                        item.getString("url"),
                        item.optString("format").equals("webp_anim", ignoreCase = true) ||
                            item.optInt("frames_count", 1) > 1 || item.optLong("duration_ms", 0L) > 0L ||
                            item.optString("mimeType").startsWith("video/", ignoreCase = true)
                    ),
                    staticUrl = item.optString("static_fallback")
                        .ifBlank { item.optString("staticUrl").ifBlank { item.optString("static_url") } }
                        .takeIf { it.isNotBlank() }
                        ?.let { resolvePreviewUrl(it, item.getString("url"), false) },
                    collectionId = item.optString("collection_id").takeIf { it.isNotBlank() },
                    source = item.optString("source").ifBlank { "yandex" }
                ))
            }
        }
        return assets.sortedWith(compareBy<T7RemoteAsset> { it.category }.thenBy { it.name.lowercase() })
    }

    private fun resolvePreviewUrl(declaredPreview: String, assetUrl: String, animated: Boolean): String? {
        val source = if (assetUrl.startsWith("http", ignoreCase = true)) assetUrl
            else KEEP_V5_BASE_URL + assetUrl.trimStart('/')
        if (declaredPreview.isNotBlank()) {
            if (declaredPreview.startsWith("http", ignoreCase = true)) return declaredPreview
            val cleanPreview = declaredPreview.trimStart('/')
            if (cleanPreview.startsWith("Keep-v5/", ignoreCase = true)) {
                return KEEP_V5_BASE_URL + cleanPreview.substringAfter('/')
            }
            return try {
                URL(URL(source), cleanPreview).toString()
            } catch (_: Exception) {
                null
            }
        }
        if (!animated) return source
        if (source.endsWith(".webm", ignoreCase = true) || source.endsWith(".mp4", ignoreCase = true)) {
            return source
        }
        val fileName = source.substringAfterLast('/')
        val stem = fileName.substringBeforeLast('.', fileName)
        if (stem.isBlank()) return null
        return source.substringBeforeLast('/') + "/" + stem + "_prev.webp"
    }

    private fun catalogToJson(assets: List<T7RemoteAsset>) = JSONObject().apply {
        val categories = JSONObject()
        assets.groupBy { it.category }.forEach { (category, items) ->
            categories.put(category, JSONArray().apply {
                items.forEach { asset -> put(JSONObject().apply {
                    put("id", asset.id); put("name", asset.name); put("path", asset.path)
                    put("size", asset.size); put("mimeType", asset.mimeType); put("url", asset.url)
                    put("format", asset.format); asset.framesCount?.let { put("frames_count", it) }
                    asset.durationMs?.let { put("duration_ms", it) }; put("tier", asset.tier)
                    put("hero_ok", asset.heroOk); asset.previewUrl?.let { put("preview", it) }
                    asset.staticUrl?.let { put("static_fallback", it); put("static_url", it) }
                    asset.collectionId?.let { put("collection_id", it) }
                    put("source", asset.source)
                }) }
            })
        }
        put("categories", categories)
    }

    fun loadStaticFallback(context: Context, asset: T7RemoteAsset, callback: (Bitmap?) -> Unit) {
        val fallback = asset.staticUrl?.takeIf { it.isNotBlank() }
            ?: asset.previewUrl?.takeIf { it.isNotBlank() }
        loadPreview(context, if (fallback == null) asset else asset.copy(previewUrl = fallback), callback)
    }

    fun loadPreview(context: android.content.Context, asset: T7RemoteAsset, callback: (Bitmap?) -> Unit) {
        // Include the remote size in the key so replacing an asset at the same path
        // invalidates its old poster without requiring a full cache purge.
        val previewUrl = asset.previewUrl?.takeIf { it.isNotBlank() } ?: asset.url
        val previewMime = if (previewUrl != asset.url) mimeTypeFor(previewUrl) else asset.mimeType
        val key = "${asset.source}:${asset.path}:${asset.size}:${previewUrl}"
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
                val normalizedMime = previewMime.lowercase(java.util.Locale.ROOT)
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
                    val url = if (previewUrl.startsWith("http")) previewUrl else KEEP_V5_BASE_URL.trimEnd() + "/" + previewUrl.trimStart('/')

                    // Supabase Storage supports HTTP Range requests. Let the platform retriever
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
                    val url = if (previewUrl.startsWith("http")) previewUrl else KEEP_V5_BASE_URL.trimEnd() + "/" + previewUrl.trimStart('/')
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

    /**
     * Decode the original animated WebP for live catalogue previews on API 28+.
     * Older Android versions keep using the static poster returned by loadPreview().
     */
    fun loadAnimatedPreview(context: Context, asset: T7RemoteAsset, callback: (Drawable?) -> Unit) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P ||
            !asset.isAnimated || !asset.mimeType.startsWith("image/", ignoreCase = true)) {
            callback(null)
            return
        }
        val animationUrl = asset.url
        val key = "${asset.source}:${asset.path}:${asset.size}:${animationUrl}"
        val digest = MessageDigest.getInstance("SHA-256").digest(key.toByteArray())
            .joinToString("") { "%02x".format(it) }
        val directory = File(context.cacheDir, "t7_asset_animations")
        val file = File(directory, "$digest.anim")
        try {
            previewWorkers.execute {
                var drawable: Drawable? = null
                try {
                    if (!directory.exists()) directory.mkdirs()
                    if (!animationUrl.startsWith("http://", ignoreCase = true)
                        && !animationUrl.startsWith("https://", ignoreCase = true)) {
                        throw IllegalStateException("Animated asset URL is not absolute")
                    }
                    if (!file.exists() || file.length() <= 0L) {
                        downloadToFile(animationUrl, file, MAX_ANIMATED_PREVIEW_BYTES)
                    }
                    if (file.exists() && file.length() > 0L) {
                        file.setLastModified(System.currentTimeMillis())
                        drawable = ImageDecoder.decodeDrawable(ImageDecoder.createSource(file)).also { decoded ->
                            // AnimatedImageDrawable defaults to a single play. Profile frames
                            // are looping cosmetics, so keep them moving while their view is attached.
                            if (decoded is android.graphics.drawable.AnimatedImageDrawable) {
                                decoded.repeatCount = android.graphics.drawable.AnimatedImageDrawable.REPEAT_INFINITE
                            }
                        }
                        trimAnimatedPreviewCache(directory)
                    }
                } catch (_: Throwable) {
                    drawable = null
                }
                val result = drawable
                AndroidUtilities.runOnUIThread { callback(result) }
            }
        } catch (_: RejectedExecutionException) {
            callback(null)
        }
    }

    private fun trimAnimatedPreviewCache(directory: File) {
        val files = directory.listFiles()?.filter { it.isFile && it.extension == "anim" }
            ?.sortedBy { it.lastModified() } ?: return
        var total = files.sumOf { it.length() }
        for (file in files) {
            if (total <= 120L * 1024L * 1024L) break
            val length = file.length()
            if (file.delete()) total -= length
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
