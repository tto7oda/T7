package com.exteragram.messenger.preferences

import android.content.Context
import android.os.Handler
import android.net.Uri
import android.os.Looper
import org.json.JSONObject
import org.telegram.messenger.UserConfig
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.Executors

data class T7PlusStatus(val active: Boolean, val until: String?)

object T7PlusApi {
    private const val BASE = "https://zwojhnrxjiodytelnhyz.supabase.co/functions/v1"
    private val worker = Executors.newCachedThreadPool()
    private val main = Handler(Looper.getMainLooper())

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences("t7_plus", Context.MODE_PRIVATE)

    private fun token(context: Context, account: Int): String? {
        val store = prefs(context)
        val userId = UserConfig.getInstance(account).clientUserId.toLong()
        val userKey = "session_token_user_$userId"
        store.getString(userKey, null)?.let { return it }
        // Migrate the older account-slot key to a stable Telegram user ID key.
        return store.getString("session_token_$account", null)?.also {
            store.edit().putString(userKey, it).apply()
        }
    }

    @JvmStatic
    fun hasSavedLink(context: Context, account: Int): Boolean = !token(context, account).isNullOrBlank()

    private fun request(
        path: String,
        method: String,
        body: JSONObject? = null,
        bearer: String? = null
    ): JSONObject {
        val connection = (URL("$BASE/$path").openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 12000
            readTimeout = 15000
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "T7-Android/13.2.2")
            if (body != null) setRequestProperty("Content-Type", "application/json")
            if (!bearer.isNullOrBlank()) setRequestProperty("Authorization", "Bearer $bearer")
            if (body != null) doOutput = true
        }
        try {
            if (body != null) {
                connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val response = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            val json = if (response.isBlank()) JSONObject() else JSONObject(response)
            if (status !in 200..299) {
                throw IllegalStateException(json.optString("error").ifBlank { "HTTP $status" })
            }
            return json
        } finally {
            connection.disconnect()
        }
    }

    fun startLink(context: Context, account: Int, callback: (Result<String>) -> Unit) {
        val app = context.applicationContext
        worker.execute {
            val result = runCatching {
                val response = request("profile-link", "POST", JSONObject().put("action", "start"))
                if (!response.optBoolean("success")) throw IllegalStateException(response.optString("error"))
                val challenge = response.getString("challenge")
                val botUrl = response.getString("bot_url")
                challenge to botUrl
            }
            main.post {
                result.fold(
                    onSuccess = { (challenge, botUrl) ->
                        callback(Result.success(botUrl))
                        pollLink(app, account, challenge) { linked -> callback(linked.map { "linked" }) }
                    },
                    onFailure = { callback(Result.failure(it)) }
                )
            }
        }
    }

    private fun pollLink(context: Context, account: Int, challenge: String, callback: (Result<String>) -> Unit) {
        worker.execute {
            val result = runCatching {
                val encoded = URLEncoder.encode(challenge, "UTF-8")
                val deadline = System.currentTimeMillis() + 10 * 60 * 1000L
                while (System.currentTimeMillis() < deadline) {
                    val response = request("profile-link?challenge=$encoded", "GET")
                    when (response.optString("status")) {
                        "pending" -> Thread.sleep(2500)
                        "linked" -> {
                            val linkedUserId = response.optLong("user_id", -1L)
                            val currentUserId = UserConfig.getInstance(account).clientUserId.toLong()
                            if (linkedUserId <= 0L || linkedUserId != currentUserId) {
                                throw IllegalStateException(
                                    "Бот привязал другой Telegram-аккаунт. Откройте ссылку из T7 в нужном аккаунте."
                                )
                            }
                            val accessToken = response.getString("access_token")
                            val expiresAt = response.optString("expires_at")
                            prefs(context).edit()
                                .putString("session_token_$account", accessToken)
                                .putString("session_token_user_$currentUserId", accessToken)
                                .putString("session_expires_$account", expiresAt)
                                .putString("session_expires_user_$currentUserId", expiresAt)
                                .apply()
                            return@runCatching "linked"
                        }
                        "expired" -> throw IllegalStateException("Ссылка привязки истекла")
                        else -> throw IllegalStateException(response.optString("error").ifBlank { "Не удалось привязать Telegram" })
                    }
                }
                throw IllegalStateException("Время привязки истекло")
            }
            main.post { callback(result) }
        }
    }

    fun refreshStatus(context: Context, account: Int, callback: (Result<T7PlusStatus>) -> Unit) {
        val app = context.applicationContext
        worker.execute {
            val result = runCatching {
                val accessToken = token(app, account) ?: return@runCatching T7PlusStatus(false, null)
                val response = request("plus", "GET", bearer = accessToken)
                val active = response.optBoolean("active")
                val until = response.optString("until").takeIf { it.isNotBlank() && it != "null" }
                val userId = UserConfig.getInstance(account).clientUserId.toLong()
                prefs(app).edit()
                    .putBoolean("active_$account", active)
                    .putString("until_$account", until)
                    .putBoolean("active_user_$userId", active)
                    .putString("until_user_$userId", until)
                    .apply()
                T7PlusStatus(active, until)
            }
            main.post { callback(result) }
        }
    }

    fun activate(context: Context, account: Int, code: String, callback: (Result<T7PlusStatus>) -> Unit) {
        val app = context.applicationContext
        worker.execute {
            val result = runCatching {
                val accessToken = token(app, account) ?: throw IllegalStateException("Сначала привяжите Telegram")
                val response = request("promo", "POST", JSONObject().put("code", code.trim().uppercase()), accessToken)
                if (!response.optBoolean("success")) throw IllegalStateException(response.optString("error"))
                val until = response.optString("plusUntil").takeIf { it.isNotBlank() }
                prefs(app).edit()
                    .putBoolean("active_$account", true)
                    .putString("until_$account", until)
                    .apply()
                T7PlusStatus(true, until)
            }
            main.post { callback(result) }
        }
    }

    fun syncProfileCosmetics(
        context: Context,
        account: Int,
        frameAsset: String?,
        bannerAsset: String?,
        bannerScale: Float = 1f,
        bannerX: Float = 0.5f,
        bannerY: Float = 0.5f,
        clearCustomBanner: Boolean = false,
        nicknameDesignId: String? = null,
        callback: (Result<Unit>) -> Unit = {}
    ) {
        val app = context.applicationContext
        worker.execute {
            val result = runCatching {
                val accessToken = token(app, account) ?: throw IllegalStateException("telegram_not_linked")
                val body = JSONObject()
                    .put("frame_asset", frameAsset)
                    .put("banner_asset", bannerAsset)
                    .put("banner_scale", bannerScale.coerceIn(0.25f, 4f).toDouble())
                    .put("banner_x", bannerX.coerceIn(0f, 1f).toDouble())
                    .put("banner_y", bannerY.coerceIn(0f, 1f).toDouble())
                if (clearCustomBanner) body.put("custom_banner_url", JSONObject.NULL)
                if (nicknameDesignId != null) body.put("nicknameDesignId", nicknameDesignId)
                val response = request("profile-cosmetics", "PUT", body, accessToken)
                if (!response.optBoolean("success")) throw IllegalStateException(response.optString("error"))
                Unit
            }
            main.post { callback(result) }
        }
    }

    /** Partial profile update for nickname styling; the backend preserves frame and banner fields. */
    fun syncNicknameDesign(
        context: Context,
        account: Int,
        nicknameDesignId: String?,
        callback: (Result<Unit>) -> Unit = {}
    ) {
        val app = context.applicationContext
        worker.execute {
            val result = runCatching {
                val accessToken = token(app, account) ?: throw IllegalStateException("telegram_not_linked")
                val body = JSONObject().put(
                    "nicknameDesignId",
                    nicknameDesignId ?: JSONObject.NULL
                )
                val response = request("profile-cosmetics", "PUT", body, accessToken)
                if (!response.optBoolean("success")) {
                    throw IllegalStateException(response.optString("error").ifBlank { "profile_sync_failed" })
                }
                Unit
            }
            main.post { callback(result) }
        }
    }

    fun uploadCustomBanner(context: Context, account: Int, uri: Uri, callback: (Result<String>) -> Unit) {
        val app = context.applicationContext
        val tag = "T7Banner"
        android.util.Log.i(tag, "upload invoked account=$account uri=$uri")
        worker.execute {
            val result = runCatching {
                val accessToken = token(app, account)
                android.util.Log.i(tag, "token present=${!accessToken.isNullOrBlank()} account=$account")
                val bearer = accessToken ?: throw IllegalStateException("Сначала привяжите Telegram в T7 Plus")
                val extension = uri.lastPathSegment?.substringAfterLast('.', "")?.lowercase().orEmpty()
                val mime = app.contentResolver.getType(uri)?.lowercase()
                    ?.takeIf { it.isNotBlank() }
                    ?: android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension)?.lowercase()
                    ?: throw IllegalStateException("Не удалось определить формат изображения")
                android.util.Log.i(tag, "upload mime=$mime")
                if (mime !in setOf("image/png", "image/jpeg", "image/webp", "image/gif")) {
                    throw IllegalStateException("Поддерживаются PNG, JPEG, WebP и GIF")
                }
                // Entitlement remains enforced by the existing upload endpoint.
                val bytes = try {
                    app.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        ?: throw IllegalStateException("openInputStream returned null")
                } catch (error: Exception) {
                    android.util.Log.e(tag, "upload openInputStream fail: ${error.javaClass.simpleName}: ${error.message}", error)
                    throw error
                }
                android.util.Log.i(tag, "upload openInputStream success bytes.size=${bytes.size}")
                if (bytes.isEmpty() || bytes.size > 8 * 1024 * 1024) {
                    throw IllegalStateException("Размер баннера должен быть не больше 8 МБ")
                }
                val connection = (URL("$BASE/profile-banner-upload").openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 15000
                    readTimeout = 30000
                    doOutput = true
                    setFixedLengthStreamingMode(bytes.size)
                    setRequestProperty("Authorization", "Bearer $bearer")
                    setRequestProperty("Content-Type", mime)
                    setRequestProperty("Accept", "application/json")
                }
                try {
                    connection.outputStream.use { it.write(bytes) }
                    val status = connection.responseCode
                    val stream = if (status in 200..299) connection.inputStream else connection.errorStream
                    val response = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
                    android.util.Log.i(tag, "POST profile-banner-upload HTTP=$status body=$response")
                    val json = if (response.isBlank()) JSONObject() else JSONObject(response)
                    if (status !in 200..299 || !json.optBoolean("success")) {
                        throw IllegalStateException(json.optString("error").ifBlank { "HTTP $status" })
                    }
                    val publicUrl = json.getString("public_url")
                    android.util.Log.i(tag, "POST success public_url=$publicUrl")
                    val published = try {
                        request(
                            "profile-cosmetics",
                            "PUT",
                            JSONObject().put("custom_banner_url", publicUrl),
                            bearer
                        )
                    } catch (error: Exception) {
                        android.util.Log.e(tag, "PUT profile-cosmetics exception: ${error.javaClass.simpleName}: ${error.message}", error)
                        throw error
                    }
                    if (!published.optBoolean("success")) {
                        android.util.Log.e(tag, "PUT profile-cosmetics fail body=$published")
                        throw IllegalStateException(published.optString("error").ifBlank { "Не удалось опубликовать баннер" })
                    }
                    android.util.Log.i(tag, "PUT profile-cosmetics success body=$published")
                    T7ProfileCosmetics.updateCustomBannerCache(
                        app, account, UserConfig.getInstance(account).clientUserId.toLong(), publicUrl
                    )
                    android.util.Log.i(tag, "upload final success public_url=$publicUrl")
                    publicUrl
                } finally {
                    connection.disconnect()
                }
            }.onFailure { error ->
                android.util.Log.e(tag, "upload final exception: ${error.javaClass.simpleName}: ${error.message}", error)
            }
            main.post { callback(result) }
        }
    }

    fun isActive(context: Context, account: Int): Boolean {
        val p = prefs(context)
        val userId = UserConfig.getInstance(account).clientUserId.toLong()
        val active = p.getBoolean("active_user_$userId", p.getBoolean("active_$account", false))
        val until = p.getString("until_user_$userId", null) ?: p.getString("until_$account", null)
        return active &&
            (until?.let { raw ->
                runCatching {
                    var normalized = raw.replace("Z", "+0000")
                        .replace(Regex("([+-])\\d\\d:(\\d\\d)$"), "$1$2")
                    val fraction = Regex("\\.(\\d+)([+-]\\d{4})$").find(normalized)
                    val pattern = if (fraction != null) {
                        val millis = fraction.groupValues[1].padEnd(3, '0').take(3)
                        normalized = normalized.substring(0, fraction.range.first) + "." + millis + fraction.groupValues[2]
                        "yyyy-MM-dd'T'HH:mm:ss.SSSZ"
                    } else {
                        "yyyy-MM-dd'T'HH:mm:ssZ"
                    }
                    val parser = java.text.SimpleDateFormat(pattern, java.util.Locale.US)
                    parser.timeZone = java.util.TimeZone.getTimeZone("UTC")
                    (parser.parse(normalized)?.time ?: 0L) > System.currentTimeMillis()
                }.getOrDefault(false)
            } ?: false)
    }
}
