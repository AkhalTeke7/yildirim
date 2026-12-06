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

    /**
     * Two hosts, tried in order. The Reuters mirror answers most of the time, but
     * a network that has one blocked (or a proxy that only allows the main site)
     * used to spend the whole 40-second read timeout and then report the week as
     * unreachable. The second host is the calendar the public site itself calls,
     * with the same query and headers, so a single blocked name degrades instead
     * of emptying the screen.
     */
    private val hosts = listOf(
        "https://chartevents-reuters.tradingview.com/events",
        "https://economic-calendar.tradingview.com/events",
    )

    suspend fun fetchEvents(
        fromIso: String,
        toIso: String,
        countries: String,
        minImportance: Int = 0,
    ): List<EconEvent> = withContext(Dispatchers.IO) {
        var first: Exception? = null
        for (host in hosts) {
            try {
                return@withContext fetchFrom(host, fromIso, toIso, countries, minImportance)
            } catch (cancel: kotlinx.coroutines.CancellationException) {
                throw cancel
            } catch (error: Exception) {
                if (first == null) first = error
            }
        }
        throw first ?: IllegalStateException("TradingView calendar unavailable")
    }

    private fun fetchFrom(
        host: String,
        fromIso: String,
        toIso: String,
        countries: String,
        minImportance: Int,
    ): List<EconEvent> {
        val url = host +
            "?minImportance=${URLEncoder.encode(minImportance.toString(), "UTF-8")}" +
            "&from=${URLEncoder.encode(fromIso, "UTF-8")}" +
            "&to=${URLEncoder.encode(toIso, "UTF-8")}" +
            (if (countries == CalendarCountries.query) "" else "&countries=${URLEncoder.encode(countries, "UTF-8")}")
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .header("Origin", "https://www.tradingview.com")
            .header("Referer", "https://www.tradingview.com/economic-calendar/")
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/120 Mobile Safari/537.36")
            .build()
        // Two attempts at 40 seconds each could hold a screen for 80 s. A
        // calendar week is a small JSON document: 20 s is generous, and a dead
        // host now fails while the user is still looking at the spinner.
        // Block-bodied on purpose: the loop above needs a `catch` per host, which
        // an expression body cannot carry.
        return http.newBuilder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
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
