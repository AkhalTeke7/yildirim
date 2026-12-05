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

/**
 * Direct TradingView scanner snapshot; all calls run off the UI thread.
 *
 * It is the REST fallback for the live socket, so it is deliberately stubborn:
 * one batch call for every tracked market, then a per-symbol retry for whatever
 * the batch left out (mixed FX/crypto lists regularly come back half empty).
 */
class PriceApi(private val http: OkHttpClient) {

    suspend fun fetchPrices(): Map<String, PriceQuote> = withContext(Dispatchers.IO) { fetchBlocking() }

    private fun fetchBlocking(): Map<String, PriceQuote> {
        val symbols = TRACKED_PAIRS.map { it.symbol }
        val batch = runCatching { fetchBatch(TradingViewEndpoints.SCANNER_BATCH, symbols) }.getOrDefault(emptyMap())
        if (batch.size >= TRACKED_PAIRS.size) return batch
        // Second path when the global scanner is blocked or partial: one call per
        // TradingView market segment (forex / crypto / america).
        val perMarket = runCatching { fetchByMarket(symbols - batch.keys) }.getOrDefault(emptyMap())
        if (perMarket.isNotEmpty()) {
            val merged = LinkedHashMap(batch)
            merged.putAll(perMarket)
            if (merged.size >= TRACKED_PAIRS.size) return merged
        }
        val missing = symbols.filter { it !in batch }
        val recovered = LinkedHashMap(batch)
        // Only worth the extra round trips when the batch came back nearly empty;
        // one or two missing symbols are usually delisted, not a network problem.
        if (missing.size >= 3) {
            missing.forEach { symbol ->
                runCatching { fetchSingle(symbol) }.getOrNull()?.let { recovered[symbol] = it }
            }
        }
        return recovered
    }

    private fun client(): OkHttpClient = http.newBuilder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    /** Market segment of a TradingView ticker (`OANDA:XAUUSD` -> `forex`). */
    private fun marketOf(symbol: String): String? {
        val exchange = symbol.substringBefore(':', "").uppercase(Locale.US)
        return when {
            exchange.isEmpty() -> null
            exchange.startsWith("FX") || exchange == "OANDA" || exchange == "SAXO" ||
                exchange == "FX_IDC" || exchange == "TVC" -> "forex"
            exchange == "BITSTAMP" || exchange == "COINBASE" || exchange == "BINANCE" ||
                exchange == "KRAKEN" || exchange == "BITFINEX" -> "crypto"
            exchange == "NASDAQ" || exchange == "NYSE" || exchange == "AMEX" -> "america"
            // Continuous futures (natural gas and friends). A segment the scanner
            // does not serve simply comes back empty and the per-symbol retry
            // picks the quote up, so mapping these is never worse than dropping them.
            exchange == "NYMEX" || exchange == "COMEX" || exchange == "CBOT" ||
                exchange == "CME" || exchange.startsWith("ICE") -> "futures"
            else -> null
        }
    }

    /** One scanner call per market segment, for whatever the global batch dropped. */
    private fun fetchByMarket(symbols: List<String>): Map<String, PriceQuote> {
        val grouped = symbols.groupBy { marketOf(it) }.filterKeys { it != null }
        val out = LinkedHashMap<String, PriceQuote>()
        grouped.forEach { (market, group) ->
            runCatching {
                fetchBatch("${TradingViewEndpoints.SCANNER_ROOT}/$market/scan", group)
            }.getOrNull()?.let { out.putAll(it) }
        }
        return out
    }

    private fun fetchBatch(url: String, symbols: List<String>): Map<String, PriceQuote> {
        if (symbols.isEmpty()) return emptyMap()
        val tickers = symbols.joinToString(",") { "\"$it\"" }
        val payload = """{"symbols":{"tickers":[$tickers]},"columns":["close","change"]}"""
        val request = Request.Builder()
            .url(url)
            .header("Content-Type", "application/json")
            .header("Origin", "https://www.tradingview.com")
            .header("Referer", "https://www.tradingview.com/")
            .header("User-Agent", TradingViewEndpoints.USER_AGENT)
            .post(payload.toRequestBody("application/json".toMediaType()))
            .build()
        client().newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IllegalStateException("TradingView scanner unavailable (HTTP ${response.code})")
            }
            val obj = JSONObject(response.body?.string().orEmpty())
            val rows = obj.optJSONArray("data") ?: return emptyMap()
            val out = LinkedHashMap<String, PriceQuote>()
            for (index in 0 until rows.length()) {
                val row = rows.optJSONObject(index) ?: continue
                quoteOf(row.optString("s"), row.optJSONArray("d"))?.let { out[it.symbol] = it }
            }
            return out
        }
    }

    /** Single-symbol scanner call, used for the rows the batch call dropped. */
    private fun fetchSingle(symbol: String): PriceQuote? {
        val encoded = java.net.URLEncoder.encode(symbol, "UTF-8")
        val request = Request.Builder()
            .url("${TradingViewEndpoints.SCANNER_SINGLE}?symbol=$encoded&fields=close,change&no_404=true")
            .header("Origin", "https://www.tradingview.com")
            .header("Referer", "https://www.tradingview.com/")
            .header("User-Agent", TradingViewEndpoints.USER_AGENT)
            .get()
            .build()
        client().newCall(request).execute().use { response ->
            if (!response.isSuccessful) return null
            val obj = runCatching { JSONObject(response.body?.string().orEmpty()) }.getOrNull() ?: return null
            val values = obj.optJSONArray("d") ?: return null
            return quoteOf(symbol, values)
        }
    }

    private fun quoteOf(symbol: String?, values: org.json.JSONArray?): PriceQuote? {
        if (symbol.isNullOrBlank() || values == null) return null
        val price = values.optDouble(0, Double.NaN)
        if (!price.isFinite() || price <= 0) return null
        val change = if (values.length() > 1) values.optDouble(1, 0.0) else 0.0
        val fixed = TRACKED_PAIRS.firstOrNull { it.symbol == symbol }?.fixed ?: 2
        return PriceQuote(
            symbol = symbol,
            price = price,
            change = if (change.isFinite()) change else 0.0,
            display = String.format(Locale.US, "%.${fixed}f", price),
        )
    }

}
