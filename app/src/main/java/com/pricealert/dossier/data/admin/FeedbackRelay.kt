package com.pricealert.dossier.data.admin

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.util.Base64
import com.pricealert.dossier.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.TimeUnit

/** A screenshot already shrunk and re-encoded for the Worker (≤600 KB of JPEG). */
class RelayedImage(val mime: String, val base64: String)

/**
 * Files the user's bug report / feature request with the admin Worker — the same place
 * [AdminSync] listens for announcements; the report shows up in the panel's «بازخورد» tab.
 *
 * Used by both the in-app Feedback screen and the web dashboard's `/api/feedback` route,
 * so the image pipeline (decode → bound → JPEG → base64) lives here exactly once. The
 * Worker re-checks the magic bytes and the size; nothing here is trusted to it.
 */
object FeedbackRelay {
    private const val TARGET_PIXELS = 1600
    private const val MAX_BYTES = 600 * 1024
    private const val JSON = "application/json; charset=utf-8"

    private val client by lazy {
        OkHttpClient().newBuilder()
            .callTimeout(30, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .build()
    }

    /** Decode a picked gallery/camera Uri into a bounded JPEG that fits the Worker's cap. */
    suspend fun encodeFeedbackImage(context: Context, uri: Uri): RelayedImage? = withContext(Dispatchers.IO) {
        runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
            val bitmap = context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply {
                    inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight, TARGET_PIXELS)
                })
            } ?: return@runCatching null
            relayedJpeg(bitmap)
        }.getOrNull()
    }

    /** Same, for a `data:image/...;base64,` payload posted by the web dashboard. */
    suspend fun encodeFeedbackImageDataUrl(dataUrl: String): RelayedImage? = withContext(Dispatchers.IO) {
        runCatching {
            val comma = dataUrl.indexOf(',')
            if (comma <= 0) return@runCatching null
            val bytes = Base64.decode(dataUrl.substring(comma + 1), Base64.DEFAULT)
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
            val bitmap = BitmapFactory.decodeByteArray(
                bytes, 0, bytes.size,
                BitmapFactory.Options().apply { inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight, TARGET_PIXELS) },
            ) ?: return@runCatching null
            relayedJpeg(bitmap)
        }.getOrNull()
    }

    /**
     * POST the report. Throws on transport failure or a non-2xx answer so the caller can
     * show the real reason instead of a shrug. Returns the stored report id, if any.
     */
    suspend fun send(
        context: Context,
        kind: String,
        message: String,
        image: RelayedImage?,
        platform: String = "android",
    ): Long? = withContext(Dispatchers.IO) {
        require(AdminConfig.configured) { "Admin sync is not configured" }
        val body = JSONObject().put("kind", kind).put("message", message).put("platform", platform)
        image?.let { body.put("image", JSONObject().put("mime", it.mime).put("data", it.base64)) }
        val request = Request.Builder()
            .url(AdminConfig.BASE_URL + "/api/feedback")
            .header("X-App-Key", AdminConfig.APP_KEY)
            .header("X-Device-Id", AdminConfig.deviceId(context))
            .header("X-Version-Code", BuildConfig.VERSION_CODE.toString())
            .header("X-Version-Name", BuildConfig.VERSION_NAME)
            .header("X-Sdk", Build.VERSION.SDK_INT.toString())
            .header("X-Locale", Locale.getDefault().toLanguageTag())
            .post(body.toString().toRequestBody(JSON.toMediaType()))
            .build()
        client.newCall(request).execute().use { response ->
            val text = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val reason = runCatching { JSONObject(text).optString("error") }.getOrNull()
                throw IllegalStateException(reason?.takeIf { it.isNotBlank() } ?: "The server refused the report (HTTP ${response.code})")
            }
            runCatching { JSONObject(text).optLong("id") }.getOrNull()?.takeIf { it > 0 }
        }
    }

    private fun sampleSize(width: Int, height: Int, target: Int): Int {
        var sample = 1
        val longEdge = maxOf(width, height)
        while (longEdge / (sample * 2) >= target) sample *= 2
        return sample
    }

    /** Scale to the target on the long edge, then walk the JPEG quality down until it fits. */
    private fun relayedJpeg(source: Bitmap): RelayedImage? {
        val scaled = scaleDown(source, TARGET_PIXELS)
        var quality = 82
        var bytes = compress(scaled, quality)
        while (bytes.size > MAX_BYTES && quality > 55) {
            quality -= 12
            bytes = compress(scaled, quality)
        }
        if (bytes.size > MAX_BYTES) {
            val smaller = scaleDown(scaled, 1100)
            bytes = compress(smaller, 70)
            if (smaller !== scaled) smaller.recycle()
        }
        if (scaled !== source) scaled.recycle()
        source.recycle()
        if (bytes.size > MAX_BYTES) return null
        return RelayedImage("image/jpeg", Base64.encodeToString(bytes, Base64.NO_WRAP))
    }

    private fun scaleDown(source: Bitmap, target: Int): Bitmap {
        val longEdge = maxOf(source.width, source.height)
        if (longEdge <= target) return source
        val scale = target.toFloat() / longEdge
        val width = (source.width * scale).toInt().coerceAtLeast(1)
        val height = (source.height * scale).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(source, width, height, true)
    }

    private fun compress(bitmap: Bitmap, quality: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        check(bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)) { "Could not encode the screenshot" }
        return out.toByteArray()
    }
}
