package com.pricealert.dossier.data.local

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import java.util.TreeMap
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * Request-driven candle history for the on-device terminal.
 *
 * [TradingViewChartFeed] keeps one chart attached and live forever — perfect for
 * the native card, wrong for a terminal that asks for any symbol, any timeframe,
 * and pages backwards while the user scrolls. This class answers those requests
 * from its own socket, with a cache per `SYMBOL|INTERVAL` so switching back is
 * instant and scrolling does not re-download what is already in memory.
 *
 * Every method blocks on the caller's IO thread and is guarded by a single lock:
 * one socket, one outstanding request, no interleaved sessions.
 */
class ChartHistory(http: OkHttpClient) {

    private val client: OkHttpClient = http.newBuilder()
        .pingInterval(20, TimeUnit.SECONDS)
        .build()

    private val cache = HashMap<String, List<Candle>>()
    private var session: Session? = null
    private var sessionKey = ""
    private val lock = Any()
    private var endpointIndex = 0

    /** Bars for one chart window. [fromMs] asks for history that starts before it. */
    suspend fun candles(
        symbol: String,
        interval: String,
        limit: Int,
        fromMs: Long? = null,
    ): List<Candle> = withContext(Dispatchers.IO) { loadBlocking(symbol, interval, limit, fromMs) }

    fun invalidate(symbol: String, interval: String) {
        synchronized(lock) { cache.remove("$symbol|$interval") }
    }

    fun close() {
        synchronized(lock) {
            session?.close()
            session = null
            sessionKey = ""
        }
    }

    private fun loadBlocking(symbol: String, interval: String, limit: Int, fromMs: Long?): List<Candle> =
        synchronized(lock) {
            val key = "$symbol|$interval"
            val want = limit.coerceIn(MIN_BARS, MAX_BARS)
            var bars = cache[key].orEmpty()

            val enoughBars = bars.size >= want
            val coversWindow = fromMs == null || (bars.isNotEmpty() && bars.first().time <= fromMs)
            if (bars.isNotEmpty() && enoughBars && coversWindow) return@synchronized slice(bars, fromMs, want)

            if (session == null || sessionKey != key) {
                session?.close()
                session = Session(symbol, interval)
                sessionKey = key
            }
            val active = session ?: return@synchronized bars

            // First fill: the live request already asks for plenty of bars.
            val fresh = active.request(want)
            if (fresh.isNotEmpty()) {
                bars = merge(bars, fresh)
                cache[key] = bars
            }

            // Scroll-back: walk further into history while the window is uncovered.
            var rounds = 0
            while (fromMs != null && bars.isNotEmpty() && bars.first().time > fromMs && rounds < MAX_PAGE_ROUNDS) {
                val more = active.more(want)
                if (more.isEmpty() || more.size <= bars.size) break
                bars = merge(bars, more)
                cache[key] = bars
                rounds++
            }
            slice(bars, fromMs, want)
        }

    private fun merge(existing: List<Candle>, fresh: List<Candle>): List<Candle> {
        val merged = TreeMap<Long, Candle>()
        existing.forEach { merged[it.time] = it }
        fresh.forEach { merged[it.time] = it }
        return merged.values.toList().takeLast(MAX_BARS)
    }

    /** Newest [want] bars, optionally ending at [fromMs]. */
    private fun slice(bars: List<Candle>, fromMs: Long?, want: Int): List<Candle> {
        if (bars.isEmpty()) return bars
        val windowed = if (fromMs == null) bars else bars.filter { it.time <= fromMs }
        val source = windowed.ifEmpty { bars }
        return source.takeLast(want)
    }

    /**
     * One socket bound to one symbol/timeframe.
     *
     * `request` opens it (rotating through [TradingViewEndpoints.CHART] when a host
     * refuses) and waits for the first bars; `more` asks TradingView for older
     * history with `request_more_data` and waits for the series to grow.
     */
    private inner class Session(
        private val symbol: String,
        private val interval: String,
    ) {
        private val chartSession = "cs_" + UUID.randomUUID().toString().replace("-", "").take(12)
        private val bars = TreeMap<Long, Candle>()
        private val monitor = Object()
        private var socket: WebSocket? = null
        private var seriesRequested = false
        private var closed = false

        fun request(count: Int): List<Candle> {
            if (!seriesRequested) {
                var attempts = 0
                while (attempts < TradingViewEndpoints.CHART.size && !closed) {
                    if (open(count)) return snapshot()
                    attempts++
                }
                return snapshot()
            }
            // Already streaming: only the first bars matter here.
            return snapshot()
        }

        fun more(count: Int): List<Candle> {
            val current = socket ?: return snapshot()
            val before = synchronized(monitor) { bars.size }
            current.send(tvFrame(tvPacket("request_more_data", JSONArray().put(chartSession).put("\$prices").put(count))))
            awaitGrowth(before, MORE_TIMEOUT_MS)
            return snapshot()
        }

        fun close() {
            closed = true
            socket?.close(1000, "History closed")
            socket = null
        }

        private fun snapshot(): List<Candle> = synchronized(monitor) { bars.values.toList() }

        private fun awaitGrowth(before: Int, timeoutMs: Long): Unit = synchronized(monitor) {
            val deadline = System.currentTimeMillis() + timeoutMs
            while (bars.size <= before && System.currentTimeMillis() < deadline) {
                monitor.wait(150)
            }
        }

        private fun open(count: Int): Boolean {
            val endpoint = TradingViewEndpoints.CHART[endpointIndex % TradingViewEndpoints.CHART.size]
            val request = Request.Builder()
                .url(endpoint.url)
                .header("Origin", endpoint.origin)
                .header("Referer", endpoint.referer)
                .header("User-Agent", TradingViewEndpoints.USER_AGENT)
                .header("Accept-Language", "en-US,en;q=0.9")
                .build()
            socket = client.newWebSocket(request, object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    send(webSocket, "set_auth_token", JSONArray().put("unauthorized_user_token"))
                    send(webSocket, "set_locale", JSONArray().put("en").put("US"))
                    send(webSocket, "chart_create_session", JSONArray().put(chartSession).put(""))
                    send(
                        webSocket,
                        "resolve_symbol",
                        JSONArray().put(chartSession).put(SERIES).put(
                            "=" + JSONObject()
                                .put("symbol", symbol)
                                .put("adjustment", "splits")
                                .put("session", "regular")
                                .toString(),
                        ),
                    )
                    send(
                        webSocket,
                        "create_series",
                        JSONArray().put(chartSession).put(SERIES).put(SERIES)
                            .put(SERIES).put(interval).put(count),
                    )
                    seriesRequested = true
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    unpackTvFrames(text).forEach { frame ->
                        if (frame.startsWith("~h~")) {
                            webSocket.send(frame)
                            return@forEach
                        }
                        val packet = runCatching { JSONObject(frame) }.getOrNull() ?: return@forEach
                        when (packet.optString("m")) {
                            "timescale_update", "du", "series_timeframe" -> {
                                val fresh = parseTvBars(packet)
                                if (fresh.isEmpty()) return@forEach
                                synchronized(monitor) {
                                    fresh.forEach { bars[it.time] = it }
                                    monitor.notifyAll()
                                }
                            }
                            "symbol_error", "series_error", "critical_error", "protocol_error" -> {
                                synchronized(monitor) { monitor.notifyAll() }
                            }
                        }
                    }
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    synchronized(monitor) { monitor.notifyAll() }
                }

                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                    synchronized(monitor) { monitor.notifyAll() }
                }
            })

            val deadline = System.currentTimeMillis() + OPEN_TIMEOUT_MS
            synchronized(monitor) {
                while (bars.isEmpty() && System.currentTimeMillis() < deadline && !closed) {
                    monitor.wait(150)
                }
                val delivered = bars.isNotEmpty()
                if (!delivered) {
                    socket?.close(1000, "No bars")
                    socket = null
                    seriesRequested = false
                    endpointIndex++
                }
                return delivered
            }
        }

        private fun send(webSocket: WebSocket, method: String, params: JSONArray) {
            webSocket.send(tvFrame(tvPacket(method, params)))
        }
    }

    private companion object {
        const val SERIES = "s1"
        const val MIN_BARS = 60
        const val MAX_BARS = 1000
        const val MAX_PAGE_ROUNDS = 4
        const val OPEN_TIMEOUT_MS = 6_000L
        const val MORE_TIMEOUT_MS = 4_000L
    }
}
