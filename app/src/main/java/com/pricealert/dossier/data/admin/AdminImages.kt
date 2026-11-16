package com.pricealert.dossier.data.admin

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.ByteArrayOutputStream

/** Downloads and caches the pictures attached to announcements. Only the admin Worker is ever contacted. */
object AdminImages {
    private const val MAX_BYTES = 2 * 1024 * 1024
    private lateinit var client: OkHttpClient

    private val cache = object : LruCache<String, Bitmap>(20 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }

    fun init(http: OkHttpClient) {
        client = http.newBuilder()
            .callTimeout(20, java.util.concurrent.TimeUnit.SECONDS)
            // Never follow a redirect to a host outside the admin Worker.
            .followRedirects(false).followSslRedirects(false)
            .build()
    }

    /** Only the Worker's immutable image endpoint can be used by a message. */
    fun absolute(path: String): String {
        val raw = path.trim()
        val relative = when {
            raw.startsWith(AdminConfig.BASE_URL + "/") -> raw.removePrefix(AdminConfig.BASE_URL)
            raw.startsWith("/") && !raw.startsWith("//") -> raw
            else -> return ""
        }
        if (!Regex("^/api/img/[A-Za-z0-9_-]+$").matches(relative)) return ""
        return AdminConfig.BASE_URL + relative
    }

    suspend fun load(url: String, maxDim: Int = 1024): Bitmap? {
        // Older stored messages can still contain a relative Worker image path.
        // Resolve and validate here as well as during sync, for every caller.
        val source = absolute(url)
        if (source.isBlank() || !this::client.isInitialized) return null
        // A small list thumbnail must not become the cached full-size article hero.
        val cacheKey = "$source|$maxDim"
        cache.get(cacheKey)?.let { return it }
        return withContext(Dispatchers.IO) {
            runCatching {
                val bytes = client.newCall(Request.Builder().url(source).build()).execute().use { r ->
                    if (!r.isSuccessful) return@use null
                    val body = r.body ?: return@use null
                    if (body.contentLength() > MAX_BYTES) return@use null
                    // Content-Length can be absent or dishonest. Stop reading
                    // immediately at the limit instead of buffering an unbounded body.
                    body.byteStream().use stream@ { input ->
                        val output = ByteArrayOutputStream()
                        val buffer = ByteArray(8192)
                        var total = 0
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            total += count
                            if (total > MAX_BYTES) return@stream null
                            output.write(buffer, 0, count)
                        }
                        output.toByteArray()
                    }
                } ?: return@runCatching null
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                var sample = 1
                while (bounds.outWidth / sample > maxDim * 2 || bounds.outHeight / sample > maxDim * 2) sample *= 2
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
                    ?.also { cache.put(cacheKey, it) }
            }.getOrNull()
        }
    }
}
