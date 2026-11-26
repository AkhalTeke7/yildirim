package com.pricealert.dossier.data.ai

import com.pricealert.dossier.data.ProviderConfig
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder

sealed class ChatStreamEvent {
    data class Delta(val text: String) : ChatStreamEvent()
    object Done : ChatStreamEvent()
    data class Failed(val message: String) : ChatStreamEvent()
}

/**
 * On-device AI engine. Keys stay in app-private DataStore and are sent only to
 * the provider's own API — request shapes mirror buildUpstreamRequest() in the
 * website's aiCore.js (OpenAI-compatible, Anthropic, Gemini).
 */
class AiEngine(private val http: OkHttpClient) {

    private val jsonType = "application/json; charset=utf-8".toMediaType()

    /**
     * @param attachments images from the user's turn; the last user message in
     *   [history] is rebuilt as a multi-part message when they are present. The
     *   caller is responsible for rejecting image attachments on models that
     *   cannot see them (see modelSupportsVision).
     */
    fun streamChat(
        catalog: ProviderCatalog,
        config: ProviderConfig?,
        systemPrompt: String,
        history: List<Pair<String, String>>,
        attachments: List<AiAttachment> = emptyList(),
        onEvent: (ChatStreamEvent) -> Unit,
    ) {
        if (catalog.kind == "demo") {
            runDemo(onEvent)
            return
        }
        val key = config?.apiKey.orEmpty()
        if (key.isBlank()) {
            onEvent(ChatStreamEvent.Failed("No API key saved — open Settings → AI provider keys"))
            return
        }
        val model = config?.model?.ifBlank { catalog.defaultModel } ?: catalog.defaultModel
        val base = (config?.baseUrl?.ifBlank { catalog.baseUrl } ?: catalog.baseUrl).trimEnd('/')
        if (base.isBlank()) {
            onEvent(ChatStreamEvent.Failed("Base URL is required for this endpoint"))
            return
        }
        try {
            when (catalog.kind) {
                "anthropic" -> streamAnthropic(base, key, model, systemPrompt, history, attachments, onEvent)
                "google" -> streamGoogle(base, key, model, systemPrompt, history, attachments, onEvent)
                else -> streamOpenAi(base, key, model, systemPrompt, history, attachments, onEvent)
            }
        } catch (e: Exception) {
            onEvent(ChatStreamEvent.Failed(connectionHelp(e) ?: e.message ?: "Network error"))
        }
    }

    // ---- OpenAI-compatible (OpenAI, Mistral, Groq, custom) ----------------

    private fun streamOpenAi(
        base: String, key: String, model: String,
        systemPrompt: String, history: List<Pair<String, String>>,
        attachments: List<AiAttachment>,
        onEvent: (ChatStreamEvent) -> Unit,
    ) {
        if (attachments.any { it.kind == AiAttachment.KIND_PDF }) {
            onEvent(ChatStreamEvent.Failed("این ارائه‌دهنده فایل PDF نمی‌پذیرد — متن را پیست کنید یا Claude / Gemini را فعال کنید."))
            return
        }
        val messages = JSONArray()
        if (systemPrompt.isNotBlank()) {
            messages.put(JSONObject().put("role", "system").put("content", systemPrompt))
        }
        val windowed = history.takeLast(40)
        windowed.forEachIndexed { index, (role, content) ->
            val isEdge = index == windowed.lastIndex && role == "user"
            val images = attachments.filter { it.kind == AiAttachment.KIND_IMAGE }
            if (isEdge && images.isNotEmpty()) {
                val parts = JSONArray().put(JSONObject().put("type", "text").put("text", content))
                images.forEach { image ->
                    parts.put(JSONObject().put("type", "image_url").put("image_url",
                        JSONObject().put("url", "data:${image.mime};base64,${image.payload}")))
                }
                messages.put(JSONObject().put("role", "user").put("content", parts))
            } else {
                messages.put(JSONObject().put("role", role).put("content", content))
            }
        }
        val body = JSONObject().put("model", model).put("messages", messages).put("stream", true)
        val request = Request.Builder()
            .url("$base/chat/completions")
            .header("Authorization", "Bearer $key")
            .header("Content-Type", "application/json")
            .post(body.toString().toRequestBody(jsonType))
            .build()
        http.newCall(request).execute().use { resp ->
            if (!resp.isSuccessful) return onEvent(failed(resp.code, resp.body?.string().orEmpty()))
            val source = resp.body?.source() ?: return onEvent(failed(resp.code, ""))
            while (true) {
                val line = source.readUtf8Line() ?: break
                val payload = line.trim().removePrefix("data:").trim()
                if (payload.isEmpty() || payload == "[DONE]") continue
                val obj = runCatching { JSONObject(payload) }.getOrNull() ?: continue
                obj.optString("error").takeIf { it.isNotBlank() }?.let {
                    onEvent(ChatStreamEvent.Failed(it)); return
                }
                val delta = obj.optJSONArray("choices")?.optJSONObject(0)
                    ?.optJSONObject("delta")?.optString("content").orEmpty()
                if (delta.isNotEmpty()) onEvent(ChatStreamEvent.Delta(delta))
            }
            onEvent(ChatStreamEvent.Done)
        }
    }

    // ---- Anthropic --------------------------------------------------------

    private fun streamAnthropic(
        base: String, key: String, model: String,
        systemPrompt: String, history: List<Pair<String, String>>,
        attachments: List<AiAttachment>,
        onEvent: (ChatStreamEvent) -> Unit,
    ) {
        val messages = JSONArray()
        val windowed = history.takeLast(40)
        windowed.forEachIndexed { index, (role, content) ->
            val roleName = if (role == "assistant") "assistant" else "user"
            val isEdge = index == windowed.lastIndex && roleName == "user"
            val vision = attachments.filter { it.kind == AiAttachment.KIND_IMAGE || it.kind == AiAttachment.KIND_PDF }
            if (isEdge && vision.isNotEmpty()) {
                val parts = JSONArray()
                vision.forEach { item ->
                    if (item.kind == AiAttachment.KIND_PDF) {
                        parts.put(JSONObject()
                            .put("type", "document")
                            .put("source", JSONObject()
                                .put("type", "base64")
                                .put("media_type", "application/pdf")
                                .put("data", item.payload)))
                    } else {
                        parts.put(JSONObject()
                            .put("type", "image")
                            .put("source", JSONObject()
                                .put("type", "base64")
                                .put("media_type", item.mime)
                                .put("data", item.payload)))
                    }
                }
                parts.put(JSONObject().put("type", "text").put("text", content))
                messages.put(JSONObject().put("role", "user").put("content", parts))
            } else {
                messages.put(JSONObject().put("role", roleName).put("content", content))
            }
        }
        val body = JSONObject()
            .put("model", model)
            .put("max_tokens", 4096)
            .put("system", systemPrompt)
            .put("messages", messages)
            .put("stream", true)
        val request = Request.Builder()
            .url("$base/messages")
            .header("x-api-key", key)
            .header("anthropic-version", "2023-06-01")
            .header("Content-Type", "application/json")
            .post(body.toString().toRequestBody(jsonType))
            .build()
        http.newCall(request).execute().use { resp ->
            if (!resp.isSuccessful) return onEvent(failed(resp.code, resp.body?.string().orEmpty()))
            val source = resp.body?.source() ?: return onEvent(failed(resp.code, ""))
            while (true) {
                val line = source.readUtf8Line() ?: break
                val payload = line.trim().removePrefix("data:").trim()
                if (payload.isEmpty()) continue
                val obj = runCatching { JSONObject(payload) }.getOrNull() ?: continue
                if (obj.optString("type") == "content_block_delta") {
                    val delta = obj.optJSONObject("delta")?.optString("text").orEmpty()
                    if (delta.isNotEmpty()) onEvent(ChatStreamEvent.Delta(delta))
                }
            }
            onEvent(ChatStreamEvent.Done)
        }
    }

    // ---- Google Gemini ----------------------------------------------------

    private fun streamGoogle(
        base: String, key: String, model: String,
        systemPrompt: String, history: List<Pair<String, String>>,
        attachments: List<AiAttachment>,
        onEvent: (ChatStreamEvent) -> Unit,
    ) {
        val contents = JSONArray()
        val windowed = history.takeLast(40)
        windowed.forEachIndexed { index, (role, content) ->
            val roleName = if (role == "assistant") "model" else "user"
            val isEdge = index == windowed.lastIndex && roleName == "user"
            val files = attachments.filter { it.kind == AiAttachment.KIND_IMAGE || it.kind == AiAttachment.KIND_PDF }
            val parts = JSONArray()
            if (isEdge && files.isNotEmpty()) {
                files.forEach { file ->
                    parts.put(JSONObject().put("inline_data",
                        JSONObject().put("mime_type", file.mime).put("data", file.payload)))
                }
            }
            parts.put(JSONObject().put("text", content))
            contents.put(JSONObject().put("role", roleName).put("parts", parts))
        }
        val body = JSONObject()
        if (systemPrompt.isNotBlank()) {
            body.put(
                "systemInstruction",
                JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemPrompt)))
            )
        }
        body.put("contents", contents)
        body.put("generationConfig", JSONObject().put("maxOutputTokens", 4096))
        val encodedModel = URLEncoder.encode(model, "UTF-8")
        val request = Request.Builder()
            .url("$base/models/$encodedModel:streamGenerateContent?alt=sse")
            .header("x-goog-api-key", key)
            .header("Content-Type", "application/json")
            .post(body.toString().toRequestBody(jsonType))
            .build()
        http.newCall(request).execute().use { resp ->
            if (!resp.isSuccessful) return onEvent(failed(resp.code, resp.body?.string().orEmpty()))
            val source = resp.body?.source() ?: return onEvent(failed(resp.code, ""))
            while (true) {
                val line = source.readUtf8Line() ?: break
                val payload = line.trim().removePrefix("data:").trim()
                if (payload.isEmpty()) continue
                val obj = runCatching { JSONObject(payload) }.getOrNull() ?: continue
                val parts = obj.optJSONArray("candidates")?.optJSONObject(0)
                    ?.optJSONObject("content")?.optJSONArray("parts")
                if (parts != null) {
                    val chunk = (0 until parts.length())
                        .mapNotNull { parts.optJSONObject(it)?.optString("text") }
                        .joinToString("")
                    if (chunk.isNotEmpty()) onEvent(ChatStreamEvent.Delta(chunk))
                }
            }
            onEvent(ChatStreamEvent.Done)
        }
    }

    // ---- Offline demo channel --------------------------------------------

    private fun runDemo(onEvent: (ChatStreamEvent) -> Unit) {
        val reply = """
            # Dossier demo · offline channel

            You are reading the built-in **demo response** — no network or API key is used.
            Save a provider key in **Settings → AI provider keys** to stream live model answers.

            | Section | What to do |
            | --- | --- |
            | Bias | Pick a tracked pair and ask for bull / bear / neutral bias |
            | Levels | Request support, resistance and invalidation levels |
            | Alerts | Turn an idea into a target-price alert ladder |
            | Journal | Paste a trade summary for a process review |

            > Risk note: this channel is a static sample, not market advice.
        """.trimIndent()
        val tokens = reply.split(" ")
        val buffer = StringBuilder()
        tokens.forEachIndexed { i, token ->
            if (i > 0) buffer.append(' ')
            buffer.append(token)
            if (i % 3 == 2 || i == tokens.lastIndex) {
                onEvent(ChatStreamEvent.Delta(buffer.toString()))
                buffer.setLength(0)
                Thread.sleep(45)
            }
        }
        onEvent(ChatStreamEvent.Done)
    }

    /** Lightweight credential check used by the Settings "Test" button. */
    fun testKey(catalog: ProviderCatalog, config: ProviderConfig?): Result<String> {
        if (catalog.kind == "demo") return Result.success("Demo channel always works offline")
        val key = config?.apiKey.orEmpty()
        if (key.isBlank()) return Result.failure(IllegalStateException("Paste an API key first"))
        val base = (config?.baseUrl?.ifBlank { catalog.baseUrl } ?: catalog.baseUrl).trimEnd('/')
        return runCatching {
            when (catalog.kind) {
                "anthropic" -> {
                    val body = JSONObject()
                        .put("model", config?.model?.ifBlank { catalog.defaultModel } ?: catalog.defaultModel)
                        .put("max_tokens", 1)
                        .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", "ping")))
                    val req = Request.Builder().url("$base/messages")
                        .header("x-api-key", key).header("anthropic-version", "2023-06-01")
                        .post(body.toString().toRequestBody(jsonType)).build()
                    http.newCall(req).execute().use { r ->
                        if (!r.isSuccessful) throw IllegalStateException(r.body?.string()?.take(160) ?: "HTTP ${r.code}")
                    }
                    "Key accepted by Anthropic"
                }
                "google" -> {
                    val req = Request.Builder().url("$base/models?key=${URLEncoder.encode(key, "UTF-8")}")
                        .get().build()
                    http.newCall(req).execute().use { r ->
                        if (!r.isSuccessful) throw IllegalStateException(r.body?.string()?.take(160) ?: "HTTP ${r.code}")
                    }
                    "Key accepted by Google"
                }
                else -> {
                    val req = Request.Builder().url("$base/models")
                        .header("Authorization", "Bearer $key").get().build()
                    http.newCall(req).execute().use { r ->
                        if (!r.isSuccessful) throw IllegalStateException(r.body?.string()?.take(160) ?: "HTTP ${r.code}")
                    }
                    "Key accepted — models list reachable"
                }
            }
        }.recoverCatching { error ->
            throw IllegalStateException(connectionHelp(error) ?: error.message ?: "Connection test failed", error)
        }
    }

    private fun connectionHelp(error: Throwable): String? {
        val causes = generateSequence(error) { it.cause }.toList()
        val networkFailure = causes.any {
            it is java.net.UnknownHostException || it is java.net.ConnectException ||
                it is java.net.SocketTimeoutException || it is java.net.NoRouteToHostException
        }
        return if (networkFailure) {
            "Could not reach the selected AI service. Check the saved provider/custom Base URL and Android Wi-Fi, VPN, or system proxy settings. This app does not configure a fixed internal proxy."
        } else null
    }

    private fun failed(code: Int, body: String): ChatStreamEvent.Failed {
        val msg = runCatching { JSONObject(body).optString("error") }.getOrNull()
            ?.takeIf { it.isNotBlank() }
            ?: runCatching {
                JSONObject(body).optJSONObject("error")?.optString("message")
            }.getOrNull()?.takeIf { !it.isNullOrBlank() }
            ?: "Provider returned HTTP $code"
        return ChatStreamEvent.Failed(msg)
    }
}
