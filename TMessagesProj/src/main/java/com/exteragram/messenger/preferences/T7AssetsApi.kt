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
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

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
    private val workers = Executors.newFixedThreadPool(4)
    private val previewCache = object : LruCache<String, Bitmap>(24 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }
    private val pending = ConcurrentHashMap<String, MutableList<(Bitmap?) -> Unit>>()
    @Volatile private var appContext: Context? = null
    @Volatile private var catalogCache: List<T7RemoteAsset>? = null
    const val BASE_URL = "https://t7-assets-api.vercel.app"

    fun initialize(context: Context) {
        appContext = context.applicationContext
    }

    private fun cacheFile(key: String): File? {
        val context = appContext ?: return null
        val digest = MessageDigest.getInstance("SHA-256").digest(key.toByteArray())
            .joinToString("") { "%02x".format(it) }
        val dir = File(context.filesDir, "t7_asset_previews")
        if (!dir.exists()) dir.mkdirs()
        return File(dir, "$digest.jpg")
    }

    fun loadCatalog(context: android.content.Context, callback: (Result<List<T7RemoteAsset>>) -> Unit) {
        catalogCache?.let { callback(Result.success(it)); return }
        val context = appContext
        if (context != null) {
            val cached = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(CATALOG_KEY, null)
            if (!cached.isNullOrBlank()) {
                try {
                    val parsed = parseCatalog(JSONObject(cached))
                    catalogCache = parsed
                    callback(Result.success(parsed))
                    refreshCatalogInBackground(context)
                    return
                } catch (_: Throwable) { }
            }
        }
        workers.execute {
            try {
                val parsed = fetchCatalog()
                catalogCache = parsed
                context?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)?.edit()
                    ?.putString(CATALOG_KEY, catalogToJson(parsed).toString())?.apply()
                callback(Result.success(parsed))
            } catch (error: Throwable) {
                callback(Result.failure(error))
            }
        }
    }

    private fun refreshCatalogInBackground(context: Context) {
        workers.execute {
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
            } catch (_: Throwable) { }
        }
    }

    private fun fetchCatalog(): List<T7RemoteAsset> {
        val connection = (URL("$BASE_URL/api/catalog").openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 12000
            readTimeout = 20000
            setRequestProperty("Accept", "application/json")
        }
        try {
            if (connection.responseCode !in 200..299) {
                throw IllegalStateException("Assets API: HTTP ${connection.responseCode}")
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
        val key = asset.path
        previewCache.get(key)?.let { callback(it); return }
        synchronized(pending) {
            val callbacks = pending[key]
            if (callbacks != null) {
                callbacks.add(callback)
                return
            }
            pending[key] = mutableListOf(callback)
        }
        workers.execute {
            var bitmap: Bitmap? = null
            try {
                val disk = cacheFile(key)
                if (disk != null && disk.exists() && disk.length() > 0) {
                    bitmap = decodeSampled(disk)
                } else if (asset.mimeType.startsWith("video/")) {
                    val retriever = MediaMetadataRetriever()
                    try {
                        val url = if (asset.url.startsWith("http")) asset.url else BASE_URL + asset.url
                        retriever.setDataSource(url, HashMap())
                        bitmap = retriever.getFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                        bitmap = bitmap?.let { scaleBitmap(it, 480) }
                    } finally {
                        retriever.release()
                    }
                    bitmap?.let { saveJpeg(it, disk) }
                } else {
                    val url = if (asset.url.startsWith("http")) asset.url else BASE_URL + asset.url
                    val connection = (URL(url).openConnection() as HttpURLConnection).apply {
                        connectTimeout = 10000; readTimeout = 20000; instanceFollowRedirects = true
                    }
                    try {
                        if (connection.responseCode in 200..299) {
                            val temp = disk?.let { File(it.parentFile, it.name + ".tmp") }
                            if (temp != null) {
                                connection.inputStream.use { input -> temp.outputStream().use { output -> input.copyTo(output) } }
                                if (temp.length() > 0) {
                                    bitmap = decodeSampled(temp)
                                    if (bitmap != null) temp.renameTo(disk!!)
                                    else temp.delete()
                                } else temp.delete()
                            } else {
                                val bytes = connection.inputStream.use { it.readBytes() }
                                bitmap = decodeSampled(bytes)
                            }
                        }
                    } finally { connection.disconnect() }
                }
                bitmap?.let { previewCache.put(key, it) }
            } catch (_: Throwable) { }
            val listeners = synchronized(pending) { pending.remove(key)?.toList().orEmpty() }
            listeners.forEach { listener -> try { listener(bitmap) } catch (_: Throwable) { } }
        }
    }

    private fun decodeSampled(file: File): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= 480 && bounds.outHeight / (sample * 2) >= 480) sample *= 2
        return BitmapFactory.decodeFile(file.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })
    }

    private fun decodeSampled(bytes: ByteArray): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= 480 && bounds.outHeight / (sample * 2) >= 480) sample *= 2
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
    }

    private fun scaleBitmap(source: Bitmap, maxSide: Int): Bitmap {
        val scale = minOf(1f, maxSide.toFloat() / maxOf(source.width, source.height))
        if (scale >= 1f) return source
        return Bitmap.createScaledBitmap(source, (source.width * scale).toInt().coerceAtLeast(1),
            (source.height * scale).toInt().coerceAtLeast(1), true).also { if (it !== source) source.recycle() }
    }

    private fun saveJpeg(bitmap: Bitmap, file: File?) {
        if (file == null) return
        try { file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 86, it) } } catch (_: Throwable) { }
    }
}
