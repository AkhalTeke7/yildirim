package com.pricealert.dossier.data.local

import com.pricealert.dossier.data.PriceQuote
import com.pricealert.dossier.data.TRACKED_PAIRS
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Direct TradingView scanner feed — the exact upstream the Worker used to call
 * in js/fetchPrice.js. A native app has no CORS, so no proxy is needed.
 */
class PriceApi(private val http: OkHttpClient) {

    fun fetchPrices(): Map<String, PriceQuote> {
        val tickers = TRACKED_PAIRS.joinToString(",") { "\"${it.symbol}\"" }
        val payload =
            """{"symbols":{"tickers":[$tickers]},"columns":["close","change"]}"""
        val request = Request.Builder()
            .url("https://scanner.tradingview.com/global/scan")
            .header("Content-Type", "application/json")
            .header("User-Agent", "PriceAlert-Dossier/1.0 (Android)")
            .post(payload.toRequestBody("application/json".toMediaType()))
            .build()

        http.newBuilder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
            .newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) throw IllegalStateException("Price provider unavailable (HTTP ${resp.code})")
                val obj = JSONObject(resp.body?.string().orEmpty())
                val arr = obj.optJSONArray("data") ?: return emptyMap()
                val out = LinkedHashMap<String, PriceQuote>()
                for (i in 0 until arr.length()) {
                    val row = arr.getJSONObject(i)
                    val symbol = row.optString("s")
                    val d = row.optJSONArray("d") ?: continue
                    val price = d.optDouble(0, Double.NaN)
                    if (price.isNaN()) continue
                    val change = d.optDouble(1, 0.0)
                    val fixed = TRACKED_PAIRS.firstOrNull { it.symbol == symbol }?.fixed ?: 2
                    val display = String.format("%.${fixed}f", price)
                    out[symbol] = PriceQuote(symbol, price, change, display)
                }
                return out
            }
    }
}
