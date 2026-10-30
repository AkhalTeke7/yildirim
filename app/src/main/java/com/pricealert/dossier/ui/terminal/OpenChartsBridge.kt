package com.pricealert.dossier.ui.terminal

import android.webkit.JavascriptInterface
import com.pricealert.dossier.PriceAlertApp
import com.pricealert.dossier.data.TRACKED_PAIRS
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.json.JSONObject

/**
 * The Kotlin half of the terminal bridge.
 *
 * The OpenCharts page running in the WebView posts `{id, method, params}` here and
 * gets an answer on `window.YildirimBridge.onResponse`. Only three things cross
 * the boundary, which keeps the contract small enough to reason about:
 *
 *  - `symbols`  — the instruments the app tracks, with their tick sizes
 *  - `candles`  — OHLC history for any symbol/timeframe, paginated backwards
 *  - `connect`  — start/stop the live quote feed the page receives ticks from
 *
 * Nothing else is exposed: no file access, no arbitrary code, no credentials.
 */
class OpenChartsBridge(
    private val app: PriceAlertApp,
    /** Evaluates JavaScript in the terminal WebView (already on the UI thread). */
    private val emit: (String) -> Unit,
    /** Called once the page reports that it mounted. */
    private val onReady: () -> Unit = {},
) {
    @JavascriptInterface
    fun ready() {
        onReady()
    }

    /** Called by the page so the tick stream is pushed only while it is visible. */
    @JavascriptInterface
    fun setForeground(foreground: Boolean) {
        foregroundActive = foreground
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var foregroundActive = true

    @JavascriptInterface
    fun request(json: String) {
        val message = runCatching { JSONObject(json) }.getOrNull() ?: return
        val id = message.optString("id")
        val method = message.optString("method")
        val params = message.optJSONObject("params") ?: JSONObject()
        scope.launch {
            val result = runCatching { handle(method, params) }
            val reply = JSONObject().put("id", id)
            result.onSuccess { reply.put("ok", true).put("result", it) }
                .onFailure { reply.put("ok", false).put("error", it.message ?: "native error") }
            emit("window.YildirimBridge && window.YildirimBridge.onResponse($reply);")
        }
    }

    /** Live price push, one call per tick from the shared quote feed. */
    fun pushTick(symbol: String, price: Double, timestamp: Long) {
        if (!foregroundActive) return
        val payload = JSONObject()
            .put("symbol", symbol)
            .put("price", price)
            .put("timestamp", timestamp)
        emit("window.YildirimBridge && window.YildirimBridge.onTick($payload);")
    }

    fun pushConnection(state: String) {
        emit("window.YildirimBridge && window.YildirimBridge.onConnection(${JSONObject.quote(state)});")
    }

    /** Terminal left the screen: drop the socket and any in-flight request. */
    fun close() {
        foregroundActive = false
        app.tradingViewFeed.release(TERMINAL_OWNER)
        app.chartHistory.close()
        scope.cancel()
    }

    private suspend fun handle(method: String, params: JSONObject): Any = when (method) {
        "symbols" -> symbols()
        "candles" -> candles(params)
        "connect" -> {
            app.tradingViewFeed.acquire(TERMINAL_OWNER)
            true
        }
        "disconnect" -> {
            app.tradingViewFeed.release(TERMINAL_OWNER)
            app.chartHistory.close()
            true
        }
        else -> throw IllegalArgumentException("unknown method $method")
    }

    private fun symbols(): org.json.JSONArray {
        val array = org.json.JSONArray()
        TRACKED_PAIRS.forEach { meta ->
            array.put(
                JSONObject()
                    .put("id", meta.symbol)
                    .put("name", meta.symbol.substringAfter(':'))
                    .put("displayName", meta.pair)
                    .put("category", categoryOf(meta.symbol))
                    .put("tickSize", meta.step)
                    .put("digits", meta.fixed),
            )
        }
        return array
    }

    private suspend fun candles(params: JSONObject): org.json.JSONArray {
        val symbol = params.optString("symbol")
        val interval = params.optString("tvInterval", "15")
        val limit = params.optInt("limit", 300)
        val fromMs = if (params.isNull("fromMs")) null else params.optLong("fromMs")
        val bars = app.chartHistory.candles(symbol, interval, limit, fromMs)
        val array = org.json.JSONArray()
        bars.forEach { bar ->
            array.put(
                JSONObject()
                    .put("time", bar.time)
                    .put("open", bar.open)
                    .put("high", bar.high)
                    .put("low", bar.low)
                    .put("close", bar.close)
                    .put("volume", bar.volume),
            )
        }
        return array
    }

    private fun categoryOf(symbol: String): String {
        val exchange = symbol.substringBefore(':', "").uppercase()
        return when {
            exchange.startsWith("FX") || exchange == "OANDA" || exchange == "TVC" -> "forex"
            exchange in setOf("BITSTAMP", "COINBASE", "BINANCE", "KRAKEN") -> "crypto"
            exchange in setOf("NASDAQ", "NYSE", "AMEX") -> "indices"
            else -> "markets"
        }
    }

    companion object {
        /** Identifies the terminal as a consumer of the shared quote feed. */
        val TERMINAL_OWNER = Any()
    }
}
