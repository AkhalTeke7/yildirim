package com.pricealert.dossier.data.local

import com.pricealert.dossier.data.SettingsStore
import com.pricealert.dossier.data.admin.FeatureGate
import com.pricealert.dossier.data.db.TriggeredEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

/** Direct Telegram/Bale Bot API sender; bot credentials remain in local DataStore. */
class BotDeliveryApi(
    private val http: OkHttpClient,
    private val settings: SettingsStore,
) {
    suspend fun sendConfigured(channel: String, text: String): Result<Unit> {
        if (!FeatureGate.isEnabled("bots")) return Result.failure(IllegalStateException(FeatureGate.message("bots")))
        val prefs = settings.settings.first()
        val isTelegram = channel.equals("Telegram", ignoreCase = true)
        val token = if (isTelegram) prefs.telegramBotToken else prefs.baleBotToken
        val chatId = if (isTelegram) prefs.telegramChatId else prefs.baleChatId
        if (token.isBlank()) return Result.failure(IllegalStateException("Configure the $channel bot token in Settings"))
        if (chatId.isBlank()) return Result.failure(IllegalStateException("Configure the $channel channel/chat ID in Settings"))
        val base = if (isTelegram) "https://api.telegram.org" else "https://tapi.bale.ai"
        return post("$base/bot$token/sendMessage", chatId, text)
    }

    suspend fun sendTest(channel: String): Result<Unit> =
        sendConfigured(channel, "Yildirim test message — bot connection is working.")

    suspend fun sendTriggered(channel: String, event: TriggeredEntity): Result<Unit> {
        if (!FeatureGate.isEnabled("bots")) return Result.failure(IllegalStateException(FeatureGate.message("bots")))
        val body = buildString {
            append("Yildirim alert triggered\n")
            append("Market: ").append(event.pair).append('\n')
            append("Target: ").append(event.target)
            if (event.source == "bearish_mss_5m") append("\nConfirmation: bearish MSS on 5m")
            if (event.source == "bullish_mss_5m") append("\nConfirmation: bullish MSS on 5m")
            if (event.source == "bearish_mss_1m") append("\nConfirmation: bearish MSS on 1m")
            if (event.source == "bullish_mss_1m") append("\nConfirmation: bullish MSS on 1m")
            if (event.note.isNotBlank()) append("\nNote: ").append(event.note)
            append("\nTime: ").append(event.triggeredAt)
        }
        val image = event.chartImagePath?.let(::File)?.takeIf { it.isFile }
            ?: return sendConfigured(channel, body)
        val prefs = settings.settings.first()
        val isTelegram = channel.equals("Telegram", ignoreCase = true)
        val token = if (isTelegram) prefs.telegramBotToken else prefs.baleBotToken
        val chatId = if (isTelegram) prefs.telegramChatId else prefs.baleChatId
        if (token.isBlank()) return Result.failure(IllegalStateException("Configure the $channel bot token in Settings"))
        if (chatId.isBlank()) return Result.failure(IllegalStateException("Configure the $channel channel/chat ID in Settings"))
        val base = if (isTelegram) "https://api.telegram.org" else "https://tapi.bale.ai"
        return postPhoto("$base/bot$token/sendPhoto", chatId, body, image)
    }

    private suspend fun postPhoto(url: String, chatId: String, caption: String, image: File): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val body = MultipartBody.Builder()
                    .setType(MultipartBody.FORM)
                    .addFormDataPart("chat_id", chatId)
                    .addFormDataPart("caption", caption.take(1024))
                    .addFormDataPart("photo", image.name, image.asRequestBody("image/jpeg".toMediaType()))
                    .build()
                val request = Request.Builder().url(url).post(body).build()
                http.newBuilder()
                    .connectTimeout(15, TimeUnit.SECONDS)
                    .readTimeout(30, TimeUnit.SECONDS)
                    .writeTimeout(30, TimeUnit.SECONDS)
                    .build()
                    .newCall(request).execute().use { response ->
                        val responseText = response.body?.string().orEmpty()
                        if (!response.isSuccessful) {
                            throw IllegalStateException("Bot photo API returned HTTP ${response.code}: ${responseText.take(200)}")
                        }
                        val payload = runCatching { JSONObject(responseText) }.getOrNull()
                        if (payload != null && !payload.optBoolean("ok", true)) {
                            throw IllegalStateException(payload.optString("description").ifBlank { "Bot API rejected the photo" })
                        }
                    }
            }
        }

    private suspend fun post(url: String, chatId: String, text: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val body = JSONObject()
                .put("chat_id", chatId)
                .put("text", text)
                .toString()
                .toRequestBody("application/json; charset=utf-8".toMediaType())
            val request = Request.Builder().url(url).post(body).build()
            http.newBuilder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(15, TimeUnit.SECONDS)
                .build()
                .newCall(request).execute().use { response ->
                val responseText = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    throw IllegalStateException("Bot API returned HTTP ${response.code}: ${responseText.take(200)}")
                }
                val ok = runCatching { JSONObject(responseText).optBoolean("ok", true) }.getOrDefault(true)
                if (!ok) {
                    val description = runCatching { JSONObject(responseText).optString("description") }.getOrNull()
                    throw IllegalStateException(description?.takeIf { it.isNotBlank() } ?: "Bot API rejected the message")
                }
            }
        }
    }
}
