package com.pricealert.dossier.data.local

import com.pricealert.dossier.data.PriceQuote
import com.pricealert.dossier.data.TRACKED_PAIRS
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.TimeUnit

/** Direct TradingView scanner snapshot fallback; all calls run off the UI thread. */
class PriceApi(private val http: OkHttpClient) {

    suspend fun fetchPrices(): Map<String, PriceQuote> = withContext(Dispatchers.IO) {
        val tickers = TRACKED_PAIRS.joinToString(",") { "\"${it.symbol}\"" }
        val payload =
            """{"symbols":{"tickers":[$tickers]},"columns":["close","change"]}"""
        val request = Request.Builder()
            .url("https://scanner.tradingview.com/global/scan")
            .header("Content-Type", "application/json")
            .header("Origin", "https://www.tradingview.com")
            .header("Referer", "https://www.tradingview.com/")
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/120 Mobile Safari/537.36")
            .post(payload.toRequestBody("application/json".toMediaType()))
            .build()

        http.newBuilder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
            .newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw IllegalStateException("TradingView scanner unavailable (HTTP ${response.code})")
                }
                val obj = JSONObject(response.body?.string().orEmpty())
                val rows = obj.optJSONArray("data")
                if (rows == null) {
                    emptyMap()
                } else {
                    val out = LinkedHashMap<String, PriceQuote>()
                    for (i in 0 until rows.length()) {
                        val row = rows.getJSONObject(i)
                        val symbol = row.optString("s")
                        val values = row.optJSONArray("d") ?: continue
                        val price = values.optDouble(0, Double.NaN)
                        if (!price.isFinite() || price <= 0) continue
                        val change = values.optDouble(1, 0.0)
                        val fixed = TRACKED_PAIRS.firstOrNull { it.symbol == symbol }?.fixed ?: 2
                        out[symbol] = PriceQuote(
                            symbol = symbol,
                            price = price,
                            change = change,
                            display = String.format(Locale.US, "%.${fixed}f", price),
                        )
                    }
                    out
                }
            }
    }
}
