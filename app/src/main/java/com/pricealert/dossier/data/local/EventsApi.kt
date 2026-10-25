package com.pricealert.dossier.data.local

import com.pricealert.dossier.data.EconEvent
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder

/**
 * Direct TradingView Reuters economic-calendar feed — the same upstream the
 * Worker proxied at /api/events.
 */
class EventsApi(private val http: OkHttpClient) {

    fun fetchEvents(fromIso: String, toIso: String, countries: String, minImportance: Int = 0): List<EconEvent> {
        val url = "https://chartevents-reuters.tradingview.com/events" +
            "?minImportance=${URLEncoder.encode(minImportance.toString(), "UTF-8")}" +
            "&from=${URLEncoder.encode(fromIso, "UTF-8")}" +
            "&to=${URLEncoder.encode(toIso, "UTF-8")}" +
            "&countries=${URLEncoder.encode(countries, "UTF-8")}"
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .header("User-Agent", "PriceAlert-Dossier/1.0 (Android)")
            .build()
        http.newCall(request).execute().use { resp ->
            if (!resp.isSuccessful) throw IllegalStateException("Calendar unavailable (HTTP ${resp.code})")
            val text = resp.body?.string().orEmpty()
            val parsed = runCatching { JSONObject(text) }.getOrNull()
            val arr: JSONArray = when {
                parsed == null -> JSONArray(text)
                parsed.has("result") -> parsed.getJSONArray("result")
                parsed.has("payload") -> parsed.getJSONArray("payload")
                parsed.has("events") -> parsed.getJSONArray("events")
                else -> JSONArray()
            }
            return (0 until arr.length())
                .mapNotNull { EconEvent.parse(arr.getJSONObject(it)) }
                .sortedBy { it.time }
        }
    }
}
