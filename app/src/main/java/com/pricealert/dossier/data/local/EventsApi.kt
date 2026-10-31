package com.pricealert.dossier.data.local

import com.pricealert.dossier.data.EconEvent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.SocketTimeoutException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/** Direct TradingView/Reuters economic-calendar feed, fetched off the UI thread. */
class EventsApi(private val http: OkHttpClient) {

    /** One fetch policy for both native News and Remote Access. */
    suspend fun fetchCalendarWeek(fromIso: String, toIso: String, countries: String): List<EconEvent> = try {
        fetchEvents(fromIso, toIso, countries, -1)
    } catch (cancel: kotlinx.coroutines.CancellationException) {
        throw cancel
    } catch (error: Exception) {
        val httpRejected = error !is SocketTimeoutException && error.message?.contains("HTTP") == true
        if (!httpRejected) throw error
        fetchEvents(fromIso, toIso, countries, 0)
    }

    suspend fun fetchEvents(
        fromIso: String,
        toIso: String,
        countries: String,
        minImportance: Int = 0,
    ): List<EconEvent> = withContext(Dispatchers.IO) {
        val url = "https://chartevents-reuters.tradingview.com/events" +
            "?minImportance=${URLEncoder.encode(minImportance.toString(), "UTF-8")}" +
            "&from=${URLEncoder.encode(fromIso, "UTF-8")}" +
            "&to=${URLEncoder.encode(toIso, "UTF-8")}" +
            "&countries=${URLEncoder.encode(countries, "UTF-8")}"
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .header("Origin", "https://www.tradingview.com")
            .header("Referer", "https://www.tradingview.com/economic-calendar/")
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/120 Mobile Safari/537.36")
            .build()
        http.newBuilder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(40, TimeUnit.SECONDS)
            .build()
            .newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IllegalStateException("TradingView calendar unavailable (HTTP ${response.code})")
            }
            val text = response.body?.string().orEmpty()
            val parsed = runCatching { JSONObject(text) }.getOrNull()
            val rows = when {
                parsed == null -> runCatching { JSONArray(text) }.getOrElse {
                    throw IllegalStateException("TradingView calendar returned invalid JSON", it)
                }
                parsed.optJSONArray("result") != null -> parsed.getJSONArray("result")
                parsed.optJSONArray("payload") != null -> parsed.getJSONArray("payload")
                parsed.optJSONArray("events") != null -> parsed.getJSONArray("events")
                else -> throw IllegalStateException("Unexpected TradingView calendar response shape")
            }
            val events = (0 until rows.length())
                .mapNotNull { index -> runCatching { EconEvent.parse(rows.getJSONObject(index)) }.getOrNull() }
                .sortedBy { it.time }
            // A schema change must not silently look like an empty economic week.
            if (rows.length() > 0 && events.isEmpty()) {
                throw IllegalStateException("Calendar returned ${rows.length()} rows, but none contained a supported event date")
            }
            events
        }
    }
}
