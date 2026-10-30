package com.pricealert.dossier.data.local

import com.pricealert.dossier.data.PriceQuote
import com.pricealert.dossier.data.TRACKED_PAIRS
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import kotlin.math.min

/** Shared direct TradingView widgetdata socket for the live chart and alert engine. */
class TradingViewQuoteFeed(private val http: OkHttpClient) {
    private val owners = mutableSetOf<Any>()
    private val retryExecutor = Executors.newSingleThreadScheduledExecutor()
    private var retryTask: ScheduledFuture<*>? = null
    private var socket: WebSocket? = null
    private var quoteSession = ""
    private var retryMs = 1_000L
    private val lastPrices = mutableMapOf<String, Double>()
    private val priceHistory = mutableMapOf<String, MutableList<Double>>()

    private val _quotes = MutableStateFlow<Map<String, PriceQuote>>(emptyMap())
    val quotes = _quotes.asStateFlow()

    private val _ticks = MutableSharedFlow<PriceQuote>(extraBufferCapacity = 128)
    val ticks = _ticks.asSharedFlow()

    private val _status = MutableStateFlow("Disconnected")
    val status = _status.asStateFlow()

    @Synchronized
    fun historyFor(symbol: String): List<Double> = priceHistory[symbol]?.toList().orEmpty()

    @Synchronized
    fun acquire(owner: Any) {
        owners += owner
        if (socket == null) connectLocked()
    }

    @Synchronized
    fun release(owner: Any) {
        owners -= owner
        if (owners.isEmpty()) {
            retryTask?.cancel(false)
            retryTask = null
            socket?.close(1000, "No active quote consumers")
            socket = null
            _quotes.value = emptyMap()
            priceHistory.clear()
            lastPrices.clear()
            _status.value = "Disconnected"
        }
    }

    @Synchronized
    private fun connectLocked() {
        if (owners.isEmpty() || socket != null) return
        retryTask = null
        lastPrices.clear()
        _quotes.value = emptyMap()
        quoteSession = "qs_" + UUID.randomUUID().toString().replace("-", "").take(12)
        _status.value = "Connecting to TradingView…"
        val request = Request.Builder()
            .url(WIDGET_SOCKET_URL)
            .header("Origin", "https://www.tradingview.com")
            .header("Referer", WIDGET_REFERER)
            .header("User-Agent", USER_AGENT)
            .build()
        socket = http.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                synchronized(this@TradingViewQuoteFeed) {
                    if (socket !== webSocket || owners.isEmpty()) {
                        webSocket.close(1000, "No quote consumers")
                        return
                    }
                    retryMs = 1_000L
                    _status.value = "Connected · subscribing to ${TRACKED_PAIRS.size} TradingView markets"
                }
                send("set_auth_token", JSONArray().put("unauthorized_user_token"))
                send("set_locale", JSONArray().put("en").put("US"))
                send("quote_create_session", JSONArray().put(quoteSession))
                val fields = JSONArray().put(quoteSession)
                listOf("lp", "ch", "chp", "lp_time", "current_session", "exchange", "short_name", "pro_name")
                    .forEach { fields.put(it) }
                send("quote_set_fields", fields)
                TRACKED_PAIRS.forEach { pair ->
                    send(
                        "quote_add_symbols",
                        JSONArray().put(quoteSession).put(pair.symbol)
                            .put(JSONObject().put("flags", JSONArray().put("force_permission"))),
                    )
                }
                val fastSymbols = JSONArray().put(quoteSession)
                TRACKED_PAIRS.forEach { fastSymbols.put(it.symbol) }
                send("quote_fast_symbols", fastSymbols)
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                unpack(text).forEach { frame ->
                    if (frame.startsWith("~h~")) sendRaw(frame)
                    else runCatching { JSONObject(frame) }.getOrNull()?.let(::handlePacket)
                }
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                socketEnded(webSocket, "TradingView closed the quote connection ($code)")
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                val detail = response?.code?.let { "HTTP $it" } ?: (t.message ?: "network error")
                socketEnded(webSocket, "TradingView unavailable · $detail")
            }
        })
    }

    @Synchronized
    private fun handlePacket(packet: JSONObject) {
        if (packet.optString("m") != "qsd") return
        val args = packet.optJSONArray("p") ?: return
        if (args.length() < 2 || args.optString(0) != quoteSession) return
        val quotePacket = args.optJSONObject(1) ?: return
        if (quotePacket.optString("s") != "ok") return
        val symbol = quotePacket.optString("n")
        val values = quotePacket.optJSONObject("v") ?: return
        if (!values.has("lp") || values.isNull("lp")) return
        val price = values.optDouble("lp", Double.NaN)
        if (!price.isFinite() || price <= 0 || lastPrices[symbol] == price) return
        lastPrices[symbol] = price
        val history = priceHistory.getOrPut(symbol) { mutableListOf() }
        history += price
        if (history.size > 60) history.removeAt(0)
        val meta = TRACKED_PAIRS.firstOrNull { it.symbol == symbol } ?: return
        val quote = PriceQuote(
            symbol = symbol,
            price = price,
            change = values.optDouble("chp", 0.0),
            display = String.format(Locale.US, "%.${meta.fixed}f", price),
        )
        _quotes.value = _quotes.value + (symbol to quote)
        _ticks.tryEmit(quote)
    }

    @Synchronized
    private fun socketEnded(endedSocket: WebSocket, message: String) {
        if (socket !== endedSocket) return
        socket = null
        _quotes.value = emptyMap()
        if (owners.isEmpty()) {
            _status.value = "Disconnected"
            return
        }
        _status.value = "$message · retrying"
        if (retryTask != null) return
        val wait = retryMs
        retryMs = min(retryMs * 2, 60_000L)
        retryTask = retryExecutor.schedule({
            synchronized(this) {
                retryTask = null
                connectLocked()
            }
        }, wait, TimeUnit.MILLISECONDS)
    }

    private fun send(method: String, params: JSONArray) {
        val body = JSONObject().put("m", method).put("p", params).toString()
        sendRaw(body)
    }

    private fun sendRaw(payload: String) {
        val current = socket ?: return
        current.send("~m~${payload.length}~m~$payload")
    }

    private fun unpack(raw: String): List<String> {
        val packets = mutableListOf<String>()
        var cursor = 0
        while (cursor < raw.length) {
            if (!raw.startsWith("~m~", cursor)) {
                val heartbeatAt = raw.indexOf("~h~", cursor)
                if (heartbeatAt < 0) break
                val end = raw.indexOf('~', heartbeatAt + 3).let { if (it < 0) raw.length else it }
                packets += raw.substring(heartbeatAt, end)
                cursor = end
                continue
            }
            val separator = raw.indexOf("~m~", cursor + 3)
            if (separator < 0) break
            val length = raw.substring(cursor + 3, separator).toIntOrNull() ?: break
            val start = separator + 3
            val end = start + length
            if (end > raw.length) break
            packets += raw.substring(start, end)
            cursor = end
        }
        return packets
    }

    companion object {
        private const val WIDGET_SOCKET_URL =
            "wss://widgetdata.tradingview.com/socket.io/websocket?api_key=tradingview&ancestor-origin=www.tradingview.com&page-uri=www.tradingview.com%2Fwidget-docs%2Fwidgets%2Ftickers%2Ftickers%2F%3Foptions%3D%25257B%252522hideChart%252522%25253Atrue%25257D"
        private const val WIDGET_REFERER =
            "https://www.tradingview.com/widget-docs/widgets/tickers/tickers/?options=%257B%2522hideChart%2522%253Atrue%257D"
        private const val USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/120 Mobile Safari/537.36"
    }
}
