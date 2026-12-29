package com.exteragram.messenger.preferences

import android.content.Context
import org.json.JSONObject
import org.telegram.messenger.AndroidUtilities
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.Executors

object T7PlusApi {
    private const val BASE_URL = "https://t7-plus-api-git-t7-phase5-work-tt-o7o-da.vercel.app"
    private val worker = Executors.newFixedThreadPool(2) { task ->
        Thread(task, "T7PlusApi").apply { isDaemon = true }
    }

    data class PairingStart(val token: String, val botLink: String)
    data class PairingStatus(val paired: Boolean, val telegramUserId: String?, val sessionToken: String?)
    data class Entitlement(val active: Boolean, val telegramUserId: String?, val expiresAt: String?, val daysLeft: Int)

    private fun request(path: String, body: JSONObject): JSONObject {
        val connection = (URL(BASE_URL + path).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 12_000
            readTimeout = 12_000
            instanceFollowRedirects = false
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            doOutput = true
        }
        try {
            connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val responseText = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            val json = try {
                if (responseText.isBlank()) JSONObject() else JSONObject(responseText)
            } catch (_: Exception) {
                throw IllegalStateException("Сервер T7 Plus вернул некорректный ответ (HTTP " + status + ")")
            }
            if (status !in 200..299 || !json.optBoolean("ok", false)) {
                throw IllegalStateException(json.optString("error").takeIf { it.isNotBlank() } ?: "Ошибка T7 Plus (HTTP " + status + ")")
            }
            return json
        } finally {
            connection.disconnect()
        }
    }

    private fun <T> runAsync(callback: (Result<T>) -> Unit, block: () -> T) {
        worker.execute {
            val result = try { Result.success(block()) } catch (error: Throwable) { Result.failure(error) }
            AndroidUtilities.runOnUIThread { callback(result) }
        }
    }

    fun startPairing(callback: (Result<PairingStart>) -> Unit) = runAsync(callback) {
        val json = request("/api/pair/start", JSONObject())
        PairingStart(json.optString("pairingToken"), json.optString("botLink"))
    }

    fun pairStatus(token: String, callback: (Result<PairingStatus>) -> Unit) = runAsync(callback) {
        val json = request("/api/pair/status", JSONObject().put("token", token))
        PairingStatus(
            json.optBoolean("paired", false),
            json.optString("telegramUserId").takeIf { it.isNotBlank() && it != "null" },
            json.optString("sessionToken").takeIf { it.isNotBlank() && it != "null" }
        )
    }

    fun redeem(sessionToken: String, code: String, callback: (Result<Entitlement>) -> Unit) = runAsync(callback) {
        parseEntitlement(request("/api/plus/redeem", JSONObject().put("sessionToken", sessionToken).put("code", code)))
    }

    fun status(sessionToken: String, callback: (Result<Entitlement>) -> Unit) = runAsync(callback) {
        parseEntitlement(request("/api/plus/status", JSONObject().put("sessionToken", sessionToken)))
    }

    private fun parseEntitlement(json: JSONObject) = Entitlement(
        json.optBoolean("active", false),
        json.optString("telegramUserId").takeIf { it.isNotBlank() && it != "null" },
        json.optString("expiresAt").takeIf { it.isNotBlank() && it != "null" },
        json.optInt("daysLeft", 0)
    )
}

object T7PlusEntitlement {
    private const val CACHE_TTL_MS = 24L * 60L * 60L * 1000L
    private fun preferences(context: Context) =
        context.applicationContext.getSharedPreferences("t7_plus", Context.MODE_PRIVATE)

    fun isActive(context: Context, account: Int): Boolean {
        val prefs = preferences(context)
        val now = System.currentTimeMillis()
        return prefs.getLong("expires_at_$account", 0L) > now &&
            prefs.getLong("verified_at_$account", 0L) > 0L &&
            now - prefs.getLong("verified_at_$account", 0L) <= CACHE_TTL_MS
    }

    fun saveStatus(context: Context, account: Int, telegramUserId: String?, active: Boolean, expiresAt: String?) {
        val expiryMillis = if (active) parseDate(expiresAt) else 0L
        val editor = preferences(context).edit()
            .putLong("expires_at_$account", expiryMillis)
            .putLong("verified_at_$account", System.currentTimeMillis())
        if (!telegramUserId.isNullOrBlank()) editor.putString("telegram_user_id_$account", telegramUserId)
        editor.apply()
    }

    fun clear(context: Context, account: Int) {
        preferences(context).edit()
            .remove("session_token_$account")
            .remove("telegram_user_id_$account")
            .remove("expires_at_$account")
            .remove("verified_at_$account")
            .apply()
    }

    fun formatExpiry(value: String?): String = formatExpiry(parseDate(value))

    fun formatExpiry(millis: Long): String {
        if (millis <= 0L) return "не указана"
        return SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault()).format(Date(millis))
    }

    private fun parseDate(value: String?): Long {
        if (value.isNullOrBlank()) return 0L
        return try {
            SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            }.parse(value)?.time ?: 0L
        } catch (_: Exception) { 0L }
    }
}
