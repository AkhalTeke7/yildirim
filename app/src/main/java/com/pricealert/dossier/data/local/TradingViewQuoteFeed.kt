package com.pricealert.dossier.data.local

import com.pricealert.dossier.data.PriceQuote
import com.pricealert.dossier.data.TRACKED_PAIRS
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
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

/**
 * Shared live price feed for the chart, the market cards and the alert engine.
 *
 * TradingView's widget socket is the fast path, but it is exactly the thing that
 * dies on mobile networks, proxies and content filters — and while it is down the
 * old version had *no* prices at all: the market card showed "NO QUOTE YET" and
 * armed alerts silently never fired. The feed therefore keeps a REST fallback
 * (the scanner snapshot) that is polled whenever the socket is not delivering,
 * and both paths emit into the same [quotes] / [ticks] streams, so nothing
 * downstream cares which one produced a price.
 */
class TradingViewQuoteFeed(
    private val http: OkHttpClient,
    /** Snapshot fallback, supplied by the app so this class stays network-agnostic. */
    private val snapshot: suspend () -> Map<String, PriceQuote> = { emptyMap() },
) {
    private val owners = mutableSetOf<Any>()
    private val retryExecutor = Executors.newSingleThreadScheduledExecutor()
    private var retryTask: ScheduledFuture<*>? = null
    private var socket: WebSocket? = null
    private var quoteSession = ""
    private var retryMs = 1_000L

    /** Which [TradingViewEndpoints.QUOTE] entry is in use; advances when one is dead. */
    private var endpointIndex = 0

    /** Ticks received since the current endpoint was opened (0 = it never worked). */
    private var ticksOnEndpoint = 0
    private var connected = false
    private var lastStreamAt = 0L
    private var lastPollAt = 0L
    private var pollFailures = 0
    private val lastPrices = mutableMapOf<String, Double>()
    private val priceHistory = mutableMapOf<String, MutableList<Double>>()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var watchdog: Job? = null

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
        if (watchdog == null) startWatchdogLocked()
    }

    @Synchronized
    fun release(owner: Any) {
        owners -= owner
        if (owners.isNotEmpty()) return
        retryTask?.cancel(false)
        retryTask = null
        watchdog?.cancel()
        watchdog = null
        socket?.close(1000, "No active quote consumers")
        socket = null
        connected = false
        lastStreamAt = 0L
        _quotes.value = emptyMap()
        priceHistory.clear()
        lastPrices.clear()
        _status.value = "Disconnected"
    }

    /**
     * One loop for the whole feed: when quotes stop arriving from the socket it
     * polls the REST snapshot instead, so prices (and alerts) keep working.
     */
    private fun startWatchdogLocked() {
        watchdog = scope.launch {
            while (isActive) {
                delay(WATCHDOG_MS)
                if (!hasOwners()) continue
                val now = System.currentTimeMillis()
                val streamStale = !connected || now - lastStreamAt > STREAM_STALE_MS
                if (!streamStale) continue
                if (now - lastPollAt < POLL_MS) continue
                lastPollAt = now
                pollSnapshot()
            }
        }
    }

    @Synchronized
    private fun hasOwners(): Boolean = owners.isNotEmpty()

    /**
     * Runs one REST snapshot right now instead of waiting for the watchdog.
     *
     * Same code path the fallback poll uses, so the quotes, the tick history and
     * the alert evaluation all see one consistent source. It needs an owner (the
     * Remote Access server holds one while it runs), exactly like the watchdog.
     */
    suspend fun refreshNow() = pollSnapshot()

    private suspend fun pollSnapshot() {
        val prices = runCatching { snapshot() }.getOrNull()
        if (prices.isNullOrEmpty()) {
            pollFailures++
            if (pollFailures >= 2) setStatus("No live feed · TradingView snapshot unreachable · retrying")
            return
        }
        pollFailures = 0
        lastPollAt = System.currentTimeMillis()
        val changed = mutableListOf<PriceQuote>()
        synchronized(this) {
            if (owners.isEmpty()) return
            prices.forEach { (symbol, quote) ->
                if (lastPrices[symbol] != quote.price) changed += quote
            }
            changed.forEach { recordLocked(it) }
            if (!connected) {
                _status.value =
                    "Socket unavailable · REST fallback every ${POLL_MS / 1000}s · ${_quotes.value.size} markets"
            }
        }
        changed.forEach { _ticks.tryEmit(it) }
    }

    /** Stores a price and bumps the tick history; caller holds the lock. */
    private fun recordLocked(quote: PriceQuote) {
        ticksOnEndpoint++
        lastPrices[quote.symbol] = quote.price
        lastStreamAt = System.currentTimeMillis()
        val history = priceHistory.getOrPut(quote.symbol) { mutableListOf() }
        history += quote.price
        if (history.size > 60) history.removeAt(0)
        _quotes.value = _quotes.value + (quote.symbol to quote)
    }

    @Synchronized
    private fun setStatus(value: String) {
        _status.value = value
    }

    @Synchronized
    private fun connectLocked() {
        if (owners.isEmpty() || socket != null) return
        retryTask = null
        connected = false
        quoteSession = "qs_" + UUID.randomUUID().toString().replace("-", "").take(12)
        ticksOnEndpoint = 0
        _status.value = "Connecting to TradingView…"
        val endpoint = TradingViewEndpoints.QUOTE[endpointIndex % TradingViewEndpoints.QUOTE.size]
        val request = Request.Builder()
            .url(endpoint.url)
            .header("Origin", endpoint.origin)
            .header("Referer", endpoint.referer)
            .header("User-Agent", TradingViewEndpoints.USER_AGENT)
            .build()
        socket = http.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                synchronized(this@TradingViewQuoteFeed) {
                    if (socket !== webSocket || owners.isEmpty()) {
                        webSocket.close(1000, "No quote consumers")
                        return
                    }
                    retryMs = 1_000L
                    connected = true
                    lastStreamAt = System.currentTimeMillis()
                    _status.value = "Connected · subscribing to ${TRACKED_PAIRS.size} TradingView markets"
                }
                send("set_auth_token", JSONArray().put("unauthorized_user_token"))
                send("set_locale", JSONArray().put("en").put("US"))
                send("quote_create_session", JSONArray().put(quoteSession))
                val fields = JSONArray().put(quoteSession)
                listOf("lp", "ch", "chp", "lp_time", "current_session", "exchange", "short_name", "pro_name")
                    .forEach { fields.put(it) }
                send("quote_set_fields", fields)
                // One message for the whole watchlist. Sending `quote_add_symbols`
                // once per symbol was fine at 47 markets; the catalog now lists
                // ~100, and a hundred frames on connect is a hundred chances to be
                // throttled before the first quote lands. The server accepts the
                // symbols as a list, the way `quote_fast_symbols` below already does.
                val addSymbols = JSONArray().put(quoteSession)
                TRACKED_PAIRS.forEach { addSymbols.put(it.symbol) }
                send("quote_add_symbols", addSymbols)
                val fastSymbols = JSONArray().put(quoteSession)
                TRACKED_PAIRS.forEach { fastSymbols.put(it.symbol) }
                send("quote_fast_symbols", fastSymbols)
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                unpack(text).forEach { frame ->
                    // TradingView heartbeats must be echoed back verbatim.
                    if (frame.startsWith("~h~")) sendRaw(frame)
                    else runCatching { JSONObject(frame) }.getOrNull()?.let(::handlePacket)
                }
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                socketEnded(webSocket, "TradingView closed the quote connection ($code)")
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                val detail = response?.code?.let { "HTTP $it" } ?: (t.message ?: "network error")
                socketEnded(webSocket, "TradingView socket unavailable · $detail")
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
        val meta = TRACKED_PAIRS.firstOrNull { it.symbol == symbol } ?: return
        val quote = PriceQuote(
            symbol = symbol,
            price = price,
            change = values.optDouble("chp", 0.0),
            display = String.format(Locale.US, "%.${meta.fixed}f", price),
        )
        recordLocked(quote)
        _ticks.tryEmit(quote)
    }

    @Synchronized
    private fun socketEnded(endedSocket: WebSocket, message: String) {
        if (socket !== endedSocket) return
        // Try the next endpoint in the list when this one never produced a tick.
        if (ticksOnEndpoint == 0) endpointIndex++
        socketEndedLocked(message)
    }

    private fun socketEndedLocked(message: String) {
        socket = null
        connected = false
        if (owners.isEmpty()) {
            _status.value = "Disconnected"
            return
        }
        val label = TradingViewEndpoints.QUOTE[endpointIndex % TradingViewEndpoints.QUOTE.size].label
        _status.value = "$message · REST fallback active, retrying over $label"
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
        // TradingView frames heartbeats themselves; protocol messages get the ~m~ wrapper.
        if (payload.startsWith("~h~")) current.send(payload)
        else current.send("~m~${payload.length}~m~$payload")
    }

    private fun unpack(raw: String): List<String> {
        val packets = mutableListOf<String>()
        var cursor = 0
        while (cursor < raw.length) {
            if (!raw.startsWith("~m~", cursor)) {
                // Heartbeat frames look like "~h~12"; copy them through untouched.
                val heartbeatAt = raw.indexOf("~h~", cursor)
                if (heartbeatAt < 0) break
                var end = heartbeatAt + 3
                while (end < raw.length && (raw[end].isDigit() || raw[end] == '~')) end++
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
        private const val WATCHDOG_MS = 4_000L

        /** No socket tick for this long means the stream is effectively dead. */
        private const val STREAM_STALE_MS = 12_000L

        /** REST fallback cadence while the socket is down. */
        private const val POLL_MS = 12_000L

    }
}
