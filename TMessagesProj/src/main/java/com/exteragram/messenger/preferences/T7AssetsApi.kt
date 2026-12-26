package com.exteragram.messenger.preferences

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import org.json.JSONObject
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
    const val BASE_URL = "https://t7-assets-api.vercel.app"

    fun loadCatalog(callback: (Result<List<T7RemoteAsset>>) -> Unit) {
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
                    callback(Result.success(assets.sortedWith(compareBy<T7RemoteAsset> { it.category }.thenBy { it.name.lowercase() })))
                } finally {
                    connection.disconnect()
                }
            } catch (error: Throwable) {
                callback(Result.failure(error))
            }
        }.start()
    }

    fun loadPreview(asset: T7RemoteAsset, callback: (Bitmap?) -> Unit) {
        Thread {
            var bitmap: Bitmap? = null
            try {
                val url = if (asset.url.startsWith("http")) asset.url else BASE_URL + asset.url
                val connection = (URL(url).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 15000
                    readTimeout = 30000
                    instanceFollowRedirects = true
                }
                try {
                    if (connection.responseCode in 200..299 && !asset.mimeType.startsWith("video/")) {
                        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        connection.inputStream.use { BitmapFactory.decodeStream(it, null, options) }
                        var sample = 1
                        while (options.outWidth / (sample * 2) >= 240 && options.outHeight / (sample * 2) >= 240) sample *= 2
                        val decode = BitmapFactory.Options().apply { inSampleSize = sample }
                        val second = (URL(url).openConnection() as HttpURLConnection).apply {
                            connectTimeout = 15000
                            readTimeout = 30000
                            instanceFollowRedirects = true
                        }
                        try {
                            if (second.responseCode in 200..299) second.inputStream.use { bitmap = BitmapFactory.decodeStream(it, null, decode) }
                        } finally {
                            second.disconnect()
                        }
                    }
                } finally {
                    connection.disconnect()
                }
            } catch (_: Throwable) {
            }
            callback(bitmap)
        }.start()
    }
}
