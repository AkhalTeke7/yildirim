package com.pricealert.dossier.data.local

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import java.util.TreeMap
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import kotlin.math.min

/** Default chart timeframe: 15 minutes, the same one the site opens with. */
const val DEFAULT_CHART_INTERVAL = "15"

/** One OHLC bar. [time] is the bar's open time in epoch milliseconds (UTC). */
data class Candle(
    val time: Long,
    val open: Double,
    val high: Double,
    val low: Double,
    val close: Double,
    /** Bar volume when TradingView sent it, otherwise 0. Used by Pine scripts. */
    val volume: Double = 0.0,
)

data class ChartSnapshot(
    val symbol: String = "",
    val interval: String = DEFAULT_CHART_INTERVAL,
    val candles: List<Candle> = emptyList(),
    val status: String = "Idle",
    val loading: Boolean = false,
    val failed: Boolean = false,
    val requestedBars: Int = 300,
)

/**
 * Native OHLC feed for the Markets chart.
 *
 * The embeddable TradingView widget iframe is served from
 * `tradingview-widget.com`, which is unreachable or degraded on plenty of
 * networks (and inside a WebView), which is why the chart could report itself
 * "offline" while live quotes kept working. Instead of depending on that
 * iframe, the app talks to the same TradingView chart socket the real chart
 * uses and draws the candles itself:
 *
 *   set_auth_token -> chart_create_session -> resolve_symbol -> create_series
 *   <- timescale_update / du   (bars arrive as [time, open, high, low, close, ...])
 *
 * Quotes already reach `widgetdata.tradingview.com`, so this host lives in the
 * same reachable neighbourhood. Anything that goes wrong leaves the UI on the
 * live tick chart instead of an empty box.
 */
class TradingViewChartFeed(
    http: OkHttpClient,
    private val requireSeriesCompletion: Boolean = false,
    /** Builds the second timeframes from live ticks; without it they are requested from TradingView as before. */
    private val ticks: TickCandleStore? = null,
) {
    /** Stops the tick subscription of a seconds timeframe. */
    private var tickUnsubscribe: (() -> Unit)? = null

    /** The fetched bars behind an aggregated timeframe (5H is built from 1H bars). */
    private var raw: List<Candle> = emptyList()

    private var initialSeriesComplete = false

    private val client: OkHttpClient = http.newBuilder()
        .pingInterval(20, TimeUnit.SECONDS)
        .build()

    private val scheduler = Executors.newSingleThreadScheduledExecutor()
    private var retryTask: ScheduledFuture<*>? = null
    private var watchdog: ScheduledFuture<*>? = null

    private var socket: WebSocket? = null
    private var session = ""
    private var symbol = ""
    private var interval = DEFAULT_CHART_INTERVAL
    private var requestedBars = 300
    private var attached = false
    private var retryMs = 1_000L
    private var attempts = 0

    /**
     * Which of [TradingViewEndpoints.CHART] is being tried. A refused or silent
     * endpoint rotates to the next one; the one that worked is remembered so later
     * symbol changes start there instead of re-discovering the dead host.
     */
    private var endpointIndex = 0
    private var workingEndpoint: Int? = null

    /** Last bars per symbol|interval, so returning to the chart is instant. */
    private val cache = HashMap<String, List<Candle>>()

    private val _state = MutableStateFlow(ChartSnapshot())
    val state: StateFlow<ChartSnapshot> = _state.asStateFlow()

    /** Attach the chart to a symbol/timeframe, reconnecting only when it changed. */
    @Synchronized
    fun open(symbol: String, interval: String, bars: Int? = null) {
        val count = (bars ?: requestedBars).coerceIn(300, 5000)
        if (attached && this.symbol == symbol && this.interval == interval && requestedBars == count) return
        requestedBars = count
        initialSeriesComplete = false
        this.symbol = symbol
        this.interval = interval
        attached = true
        retryMs = 1_000L
        endpointIndex = workingEndpoint ?: endpointIndex
        retryTask?.cancel(false)
        retryTask = null
        watchdog?.cancel(false)
        watchdog = null
        socket?.close(1000, "Chart reload")
        socket = null
        attempts = 0
        tickUnsubscribe?.invoke()
        tickUnsubscribe = null
        raw = emptyList()
        if (ticks != null && ChartTimeframe.seconds(interval) > 0) {
            startTickMode(symbol, ChartTimeframe.seconds(interval))
            return
        }
        val cached = cache["$symbol|$interval"].orEmpty().takeLast(requestedBars)
        _state.value = ChartSnapshot(
            symbol = symbol,
            interval = interval,
            candles = cached,
            requestedBars = requestedBars,
            status = if (cached.isEmpty()) "Requesting candles…" else "Cached · refreshing…",
            loading = true,
        )
        connect()
    }

    /** Seconds timeframes: no socket, the candles come from the tick store. */
    private fun startTickMode(sym: String, seconds: Int) {
        tickUnsubscribe = ticks?.subscribe(sym) { refreshFromTicks(sym, seconds) }
        refreshFromTicks(sym, seconds)
    }

    @Synchronized
    private fun refreshFromTicks(sym: String, seconds: Int) {
        val store = ticks ?: return
        if (!attached || symbol != sym || ChartTimeframe.seconds(interval) != seconds) return
        val candles = store.candles(sym, seconds, requestedBars)
        val ready = candles.size >= 2
        _state.value = ChartSnapshot(
            symbol = sym,
            interval = interval,
            candles = candles,
            status = if (ready) "Live · built from ticks · ${candles.size} bars"
                else "Collecting live ticks · ${seconds}s candles appear as prices arrive",
            loading = !ready,
            failed = false,
            requestedBars = requestedBars,
        )
    }

    /** Folds fetched bars into [bucketMs]-wide bars aligned to the epoch (OHLC, summed volume). */
    internal fun aggregateCandles(bars: List<Candle>, bucketMs: Long): List<Candle> {
        if (bucketMs <= 0L) return bars
        val out = ArrayList<Candle>()
        for (bar in bars) {
            val bucket = bar.time / bucketMs * bucketMs
            val last = out.lastOrNull()
            if (last != null && last.time == bucket) {
                out[out.lastIndex] = last.copy(
                    high = maxOf(last.high, bar.high),
                    low = minOf(last.low, bar.low),
                    close = bar.close,
                    volume = last.volume + bar.volume,
                )
            } else {
                out += bar.copy(time = bucket)
            }
        }
        return out
    }

    @Synchronized
    fun close() {
        tickUnsubscribe?.invoke()
        tickUnsubscribe = null
        raw = emptyList()
        attached = false
        attempts = 0
        retryTask?.cancel(false)
        retryTask = null
        watchdog?.cancel(false)
        watchdog = null
        socket?.close(1000, "Chart closed")
        socket = null
        _state.value = ChartSnapshot()
    }

    private fun connect() {
        initialSeriesComplete = false
        session = "cs_" + UUID.randomUUID().toString().replace("-", "").take(12)
        val endpoint = TradingViewEndpoints.CHART[endpointIndex % TradingViewEndpoints.CHART.size]
        val request = Request.Builder()
            .url(endpoint.url)
            .header("Origin", endpoint.origin)
            .header("Referer", endpoint.referer)
            .header("User-Agent", TradingViewEndpoints.USER_AGENT)
            .header("Accept-Language", "en-US,en;q=0.9")
            .header("Cache-Control", "no-cache")
            .build()
        socket = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                synchronized(this@TradingViewChartFeed) {
                    if (socket !== webSocket || !attached) {
                        webSocket.close(1000, "Chart closed")
                        return
                    }
                    retryMs = 1_000L
                }
                send("set_auth_token", JSONArray().put("unauthorized_user_token"))
                send("set_locale", JSONArray().put("en").put("US"))
                send("chart_create_session", JSONArray().put(session).put(""))
                requestSeries()
                startWatchdog(FIRST_WATCHDOG_SECONDS)
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                synchronized(this@TradingViewChartFeed) {
                    // A closed socket can still deliver an already queued frame
                    // after a symbol/timeframe switch. Never merge it into the new series.
                    if (socket !== webSocket || !attached) return
                    unpack(text).forEach { frame ->
                        if (frame.startsWith("~h~")) sendRaw(frame)
                        else runCatching { JSONObject(frame) }.getOrNull()?.let(::handlePacket)
                    }
                }
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                socketEnded(webSocket, "TradingView closed the chart connection ($code)")
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                val detail = response?.code?.let { "HTTP $it" } ?: (t.message ?: "network error")
                socketEnded(webSocket, "Chart connection failed · $detail")
            }
        })
    }

    @Synchronized
    private fun handlePacket(packet: JSONObject) {
        when (packet.optString("m")) {
            "timescale_update", "du", "series_timeframe" -> mergeBars(packet)
            "series_completed" -> {
                initialSeriesComplete = true
                if (requireSeriesCompletion && _state.value.candles.isNotEmpty()) {
                    _state.value = _state.value.copy(loading = false, failed = false,
                        status = "Live · ${_state.value.candles.size} bars")
                }
            }
            "symbol_resolved", "series_loading" -> Unit
            "symbol_error", "series_error", "critical_error", "protocol_error", "error" -> {
                val method = packet.optString("m").replace('_', ' ')
                _state.value = _state.value.copy(
                    status = "TradingView chart: $method",
                    loading = false,
                    failed = _state.value.candles.isEmpty(),
                )
            }
        }
    }

    @Synchronized
    private fun mergeBars(packet: JSONObject) {
        val fresh = parseBars(packet)
        if (fresh.isEmpty()) return

        val factor = ChartTimeframe.aggregateFactor(interval)
        val candles = if (factor > 1) {
            raw = mergeCandles(raw, fresh, RAW_BARS_MAX)
            aggregateCandles(raw, ChartTimeframe.barMillis(interval)).takeLast(requestedBars)
        } else {
            mergeCandles(_state.value.candles, fresh, requestedBars)
        }

        watchdog?.cancel(false)
        watchdog = null
        attempts = 0
        retryMs = 1_000L
        workingEndpoint = endpointIndex % TradingViewEndpoints.CHART.size
        cache["$symbol|$interval"] = candles
        _state.value = ChartSnapshot(
            symbol = symbol,
            interval = interval,
            candles = candles,
            requestedBars = requestedBars,
            status = "Live · ${candles.size} bars",
            loading = requireSeriesCompletion && !initialSeriesComplete,
            failed = false,
        )
    }

    /**
     * Folds new bars into the sorted history. A live tick only touches the last bar
     * or two, so only the tail is re-sorted; rebuilding a TreeMap of up to 5000
     * candles on every tick (per pane) was the feed's hottest allocation.
     */
    internal fun mergeCandles(current: List<Candle>, fresh: List<Candle>, limit: Int): List<Candle> {
        val firstFresh = fresh.minOf { it.time }
        var lo = 0
        var hi = current.size
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (current[mid].time < firstFresh) lo = mid + 1 else hi = mid
        }
        val tail = TreeMap<Long, Candle>()
        for (index in lo until current.size) tail[current[index].time] = current[index]
        fresh.forEach { tail[it.time] = it }
        val out = ArrayList<Candle>(lo + tail.size)
        out.addAll(current.subList(0, lo))
        out.addAll(tail.values)
        return if (out.size > limit) ArrayList(out.subList(out.size - limit, out.size)) else out
    }

    /**
     * Every bar a TradingView chart packet carries, whatever the series is
     * called. Bars look like `{"i":0,"v":[seconds, open, high, low, close, volume]}`.
     */
    internal fun parseBars(packet: JSONObject): List<Candle> {
        val payload = packet.optJSONArray("p") ?: return emptyList()
        if (payload.length() < 2) return emptyList()
        val body = payload.optJSONObject(1) ?: return emptyList()
        val bars = ArrayList<Candle>()
        val keys = body.keys()
        while (keys.hasNext()) {
            val series = body.optJSONObject(keys.next()) ?: continue
            val rows = series.optJSONArray("s") ?: continue
            for (index in 0 until rows.length()) {
                val bar = rows.optJSONObject(index) ?: continue
                val values = bar.optJSONArray("v") ?: continue
                if (values.length() < 5) continue
                val seconds = values.optLong(0, 0L)
                if (seconds <= 0L) continue
                val open = values.optDouble(1, Double.NaN)
                val high = values.optDouble(2, Double.NaN)
                val low = values.optDouble(3, Double.NaN)
                val close = values.optDouble(4, Double.NaN)
                if (!open.isFinite() || !high.isFinite() || !low.isFinite() || !close.isFinite()) continue
                val volume = if (values.length() > 5) values.optDouble(5, 0.0) else 0.0
                bars += Candle(
                    time = seconds * 1000L,
                    open = open,
                    high = high,
                    low = low,
                    close = close,
                    volume = if (volume.isFinite()) volume else 0.0,
                )
            }
        }
        return bars
    }

    /** resolve_symbol + create_series for the current symbol/timeframe. */
    private fun requestSeries() {
        val resolvedSymbol = JSONObject()
            .put("symbol", symbol)
            .put("adjustment", "splits")
            .put("session", "regular")
            .toString()
        send(
            "resolve_symbol",
            JSONArray().put(session).put(SERIES_SYMBOL).put("=$resolvedSymbol"),
        )
        send(
            "create_series",
            JSONArray().put(session).put(SERIES_ID).put(SERIES_NAME)
                .put(SERIES_SYMBOL).put(ChartTimeframe.wire(interval))
                .put((requestedBars * ChartTimeframe.aggregateFactor(interval)).coerceAtMost(RAW_BARS_MAX)),
        )
    }

    /**
     * A socket that connects but never answers used to leave the chart empty
     * until the user switched symbols. Now: ask again shortly, then reconnect
     * with a fresh session, then keep retrying on a short backoff.
     */
    private fun startWatchdog(delaySeconds: Long) {
        watchdog?.cancel(false)
        watchdog = scheduler.schedule({
            synchronized(this) {
                if (attached && _state.value.candles.isEmpty()) {
                    attempts++
                    if (attempts <= 2 && socket != null) {
                        _state.value = _state.value.copy(status = "Re-requesting candles…")
                        requestSeries()
                        startWatchdog(RETRY_WATCHDOG_SECONDS)
                    } else {
                        endpointIndex++
                        val label = TradingViewEndpoints.CHART[
                            endpointIndex % TradingViewEndpoints.CHART.size
                        ].label
                        _state.value = _state.value.copy(
                            status = "TradingView sent no candles · reconnecting over $label",
                            loading = true,
                            failed = true,
                        )
                        retryTask?.cancel(false)
                        retryTask = null
                        socket?.cancel()
                        socket = null
                        connect()
                    }
                }
            }
        }, delaySeconds, TimeUnit.SECONDS)
    }

    @Synchronized
    private fun socketEnded(ended: WebSocket, message: String) {
        if (socket !== ended) return
        socket = null
        watchdog?.cancel(false)
        watchdog = null
        if (!attached) return
        // Nothing to draw yet: this endpoint is not working, try the next one.
        if (_state.value.candles.isEmpty()) endpointIndex++
        val label = TradingViewEndpoints.CHART[endpointIndex % TradingViewEndpoints.CHART.size].label
        _state.value = _state.value.copy(
            status = "$message · retrying over $label",
            loading = false,
            failed = _state.value.candles.isEmpty(),
        )
        if (retryTask != null) return
        val wait = retryMs
        retryMs = min(retryMs * 2, 15_000L)
        retryTask = scheduler.schedule({
            synchronized(this) {
                retryTask = null
                if (attached && socket == null) connect()
            }
        }, wait, TimeUnit.MILLISECONDS)
    }

    private fun send(method: String, params: JSONArray) {
        sendRaw(JSONObject().put("m", method).put("p", params).toString())
    }

    private fun sendRaw(payload: String) {
        socket?.send("~m~${payload.length}~m~$payload")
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

    private companion object {
        const val SERIES_SYMBOL = "symbol_1"
        const val SERIES_ID = "s1"
        const val SERIES_NAME = "s1"
        /** Most bars TradingView is asked for in one series (5H asks for 5x the 1H bars it shows). */
        const val RAW_BARS_MAX = 5000
        const val FIRST_WATCHDOG_SECONDS = 6L
        const val RETRY_WATCHDOG_SECONDS = 6L
    }
}
