package com.exteragram.messenger.preferences

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import org.json.JSONObject
import android.util.LruCache
import java.util.concurrent.ConcurrentHashMap
import java.net.HttpURLConnection
import java.net.URL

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
    private val previewCache = object : LruCache<String, Bitmap>(12 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }
    @Volatile private var catalogCache: List<T7RemoteAsset>? = null
    const val BASE_URL = "https://t7-assets-api.vercel.app"

    fun loadCatalog(callback: (Result<List<T7RemoteAsset>>) -> Unit) {
        catalogCache?.let { callback(Result.success(it)); return }
        Thread {
            try {
                val connection = (URL("$BASE_URL/api/catalog").openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 15000
                    readTimeout = 30000
                    setRequestProperty("Accept", "application/json")
                }
                try {
                    if (connection.responseCode !in 200..299) {
                        throw IllegalStateException("Assets API: HTTP ${connection.responseCode}")
                    }
                    val json = JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
                    val categories = json.getJSONObject("categories")
                    val assets = ArrayList<T7RemoteAsset>()
                    val keys = categories.keys()
                    while (keys.hasNext()) {
                        val category = keys.next()
                        val list = categories.getJSONArray(category)
                        for (index in 0 until list.length()) {
                            val item = list.getJSONObject(index)
                            assets.add(T7RemoteAsset(
                                id = item.getString("id"),
                                category = category,
                                name = item.getString("name"),
                                path = item.getString("path"),
                                size = item.optLong("size"),
                                mimeType = item.optString("mimeType"),
                                url = item.getString("url")
                            ))
                        }
                    }
                    val sorted = assets.sortedWith(compareBy<T7RemoteAsset> { it.category }.thenBy { it.name.lowercase() })
                    catalogCache = sorted
                    callback(Result.success(sorted))
                } finally {
                    connection.disconnect()
                }
            } catch (error: Throwable) {
                callback(Result.failure(error))
            }
        }.start()
    }

    fun loadPreview(asset: T7RemoteAsset, callback: (Bitmap?) -> Unit) {
        previewCache.get(asset.path)?.let { callback(it); return }
        Thread {
            var bitmap: Bitmap? = null
            try {
                if (!asset.mimeType.startsWith("video/")) {
                    val url = if (asset.url.startsWith("http")) asset.url else BASE_URL + asset.url
                    val connection = (URL(url).openConnection() as HttpURLConnection).apply {
                        connectTimeout = 10000
                        readTimeout = 20000
                        instanceFollowRedirects = true
                    }
                    try {
                        if (connection.responseCode in 200..299) {
                            val bytes = connection.inputStream.use { it.readBytes() }
                            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                            var sample = 1
                            while (bounds.outWidth / (sample * 2) >= 320 && bounds.outHeight / (sample * 2) >= 320) sample *= 2
                            val options = BitmapFactory.Options().apply { inSampleSize = sample }
                            bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
                            bitmap?.let { previewCache.put(asset.path, it) }
                        }
                    } finally {
                        connection.disconnect()
                    }
                }
            } catch (_: Throwable) {
            }
            callback(bitmap)
        }.start()
    }
}
