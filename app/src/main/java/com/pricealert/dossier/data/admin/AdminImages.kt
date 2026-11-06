package com.pricealert.dossier.data.admin

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

/** Downloads and caches the pictures attached to announcements. Only the admin Worker is ever contacted. */
object AdminImages {
    private const val MAX_BYTES = 2 * 1024 * 1024
    private lateinit var client: OkHttpClient

    private val cache = object : LruCache<String, Bitmap>(20 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }

    fun init(http: OkHttpClient) {
        client = http.newBuilder().callTimeout(20, java.util.concurrent.TimeUnit.SECONDS).build()
    }

    /** The Worker sends `/api/img/<token>`; anything that does not resolve to the Worker is refused. */
    fun absolute(path: String): String {
        if (path.isBlank()) return ""
        val url = if (path.startsWith("/")) AdminConfig.BASE_URL + path else path
        return if (url.startsWith(AdminConfig.BASE_URL + "/")) url else ""
    }

    suspend fun load(url: String, maxDim: Int = 1024): Bitmap? {
        if (url.isBlank() || !this::client.isInitialized) return null
        cache.get(url)?.let { return it }
        return withContext(Dispatchers.IO) {
            runCatching {
                val bytes = client.newCall(Request.Builder().url(url).build()).execute().use { r ->
                    if (!r.isSuccessful) return@use null
                    val body = r.body ?: return@use null
                    if (body.contentLength() > MAX_BYTES) return@use null
                    body.bytes().takeIf { it.size <= MAX_BYTES }
                } ?: return@runCatching null
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                var sample = 1
                while (bounds.outWidth / sample > maxDim * 2 || bounds.outHeight / sample > maxDim * 2) sample *= 2
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
                    ?.also { cache.put(url, it) }
            }.getOrNull()
        }
    }
}
