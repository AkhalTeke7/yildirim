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
 * Synthetic 2M, 45M and 5H bars are resampled from 1M, 15M and 1H source bars;
 * 1S/5S/10S are built from live `qsd` quote updates on a quote session sharing
 * the same WebSocket. No unsupported synthetic interval is sent to create_series.
 *
 * Quotes already reach `widgetdata.tradingview.com`, so this host lives in the
 * same reachable neighbourhood. Anything that goes wrong leaves the UI on the
 * live tick chart instead of an empty box.
 */
class TradingViewChartFeed(
    http: OkHttpClient,
    private val requireSeriesCompletion: Boolean = false,
    val secondCandleStore: SecondCandleStore? = null,
) {
    private data class ResamplePlan(
        val sourceInterval: String,
        val sourceBarsPerTarget: Int,
        val targetBarMs: Long,
    )

    private var initialSeriesComplete = false

    private val client: OkHttpClient = http.newBuilder()
        .pingInterval(20, TimeUnit.SECONDS)
        .build()

    private val scheduler = Executors.newSingleThreadScheduledExecutor()
    private var retryTask: ScheduledFuture<*>? = null
    private var watchdog: ScheduledFuture<*>? = null

    private var socket: WebSocket? = null
    private var session = ""
    private var quoteSession = ""
    private var quoteSubscribed = false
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

    /** Raw source bars needed to rebuild a synthetic interval after each update. */
    private val resampleSourceBars = TreeMap<Long, Candle>()

    /** Last quote event time per second-bar bucket, for out-of-order quote frames. */
    private val tickBarLastTimes = HashMap<Long, Long>()

    private val _state = MutableStateFlow(ChartSnapshot())
    val state: StateFlow<ChartSnapshot> = _state.asStateFlow()

    /** Attach the chart to a symbol/timeframe, reconnecting only when it changed. */
    @Synchronized
    fun open(symbol: String, interval: String, bars: Int? = null) {
        val count = (bars ?: requestedBars).coerceIn(300, 5000)
        if (attached && this.symbol == symbol && this.interval == interval && requestedBars == count) return
        requestedBars = count
        initialSeriesComplete = false
        resampleSourceBars.clear()
        tickBarLastTimes.clear()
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
        val cutoff = System.currentTimeMillis() - 24L * 60L * 60L * 1000L
        val cached = cache["$symbol|$interval"].orEmpty()
            .filter { !isSecondInterval() || it.time >= cutoff }.takeLast(requestedBars)
        _state.value = ChartSnapshot(
            symbol = symbol,
            interval = interval,
            candles = cached,
            requestedBars = requestedBars,
            status = if (cached.isNotEmpty()) "Cached · refreshing…"
                else if (isSecondInterval()) "Requesting live ticks…" else "Requesting candles…",
            loading = true,
        )
        // Disk access stays off the UI thread. Preserve newer live bars if a
        // socket update arrives while the stored history is being read.
        val store = secondCandleStore
        if (isSecondInterval() && store != null) {
            val openedSymbol = symbol
            val openedInterval = interval
            val openedCount = requestedBars
            scheduler.execute {
                val stored = runCatching {
                    store.read(openedSymbol, ChartTimeframe.barMillis(openedInterval), openedCount)
                }.getOrDefault(emptyList())
                synchronized(this) {
                    if (attached && this.symbol == openedSymbol && this.interval == openedInterval && requestedBars == openedCount && stored.isNotEmpty()) {
                        val combined = TreeMap<Long, Candle>()
                        stored.forEach { combined[it.time] = it }
                        _state.value.candles.forEach { combined[it.time] = it }
                        val restored = combined.values.toList().takeLast(requestedBars)
                        cache["$openedSymbol|$openedInterval"] = restored
                        _state.value = _state.value.copy(candles = restored,
                            status = if (_state.value.loading) "Cached · requesting live ticks…" else _state.value.status)
                    }
                }
            }
        }
        connect()
    }

    /**
     * Re-asks for the candles it is already attached to: the chart card's Refresh.
     *
     * [open] ignores a call that changes nothing — that is what keeps a
     * recomposition from reconnecting the socket — so a deliberate reload detaches
     * first and then reopens the same symbol, timeframe and bar count.
     */
    @Synchronized
    fun reload() {
        if (!attached || symbol.isBlank()) return
        attached = false
        open(symbol, interval, requestedBars)
    }

    @Synchronized
    fun close() {
        attached = false
        attempts = 0
        retryTask?.cancel(false)
        retryTask = null
        watchdog?.cancel(false)
        watchdog = null
        socket?.close(1000, "Chart closed")
        socket = null
        quoteSubscribed = false
        resampleSourceBars.clear()
        tickBarLastTimes.clear()
        _state.value = ChartSnapshot()
    }

    private fun connect() {
        initialSeriesComplete = false
        session = "cs_" + UUID.randomUUID().toString().replace("-", "").take(12)
        quoteSession = "qs_" + UUID.randomUUID().toString().replace("-", "").take(12)
        quoteSubscribed = false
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
            "qsd" -> mergeQuote(packet)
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

        val plan = resamplePlan()
        val targetBars = if (plan == null) {
            fresh
        } else {
            // Keep the lower-timeframe source bars so an update to an open source
            // bar rebuilds its enclosing target candle instead of losing its OHLC.
            fresh.forEach { resampleSourceBars[it.time] = it }
            while (resampleSourceBars.size > MAX_SOURCE_BARS) resampleSourceBars.pollFirstEntry()
            aggregateBars(resampleSourceBars.values, plan.targetBarMs)
        }
        mergeCandles(targetBars)
    }

    /** TradingView has no seconds series here; turn live quote updates into OHLC bars. */
    @Synchronized
    private fun mergeQuote(packet: JSONObject) {
        val payload = packet.optJSONArray("p") ?: return
        if (payload.length() < 2) return
        // qsd commonly carries [session, symbol, quote], but accept the two-item
        // form as well so a protocol shape change cannot silently drop live prices.
        val quote = payload.optJSONObject(2) ?: payload.optJSONObject(1) ?: return
        val quoteSymbol = quote.optString("n")
        if (quoteSymbol.isNotBlank() && !quoteSymbol.equals(symbol, ignoreCase = true)) return
        val values = quote.optJSONObject("v") ?: quote
        val price = values.optDouble("lp", Double.NaN)
        if (!price.isFinite() || price <= 0.0) return
        val lpTime = values.opt("lp_time")
        val tickTime = quoteTimeMillis(
            if (lpTime == null || lpTime == JSONObject.NULL) values.opt("rtc_time") else lpTime,
        )
        val store = secondCandleStore
        val recorded = store != null && runCatching { store.record(symbol, tickTime, price) }.getOrDefault(false)
        if (!isSecondInterval()) return
        val duration = ChartTimeframe.barMillis(interval)
        if (duration <= 0L) return
        // Use persisted 1s buckets for correct OHLC after a timeframe switch and
        // for ticks arriving out of order. Fall back to the existing live path
        // if local storage is unavailable.
        if (recorded) {
            val candle = runCatching { store?.readBucket(symbol, duration, tickTime) }.getOrNull()
            if (candle != null) {
                initialSeriesComplete = true
                mergeCandles(listOf(candle))
                return
            }
        }
        val bucket = Math.floorDiv(tickTime, duration) * duration
        val merged = TreeMap<Long, Candle>()
        _state.value.candles.forEach { merged[it.time] = it }
        val previous = merged[bucket]
        val lastTick = tickBarLastTimes[bucket]
        val close = if (lastTick == null || tickTime >= lastTick) price else previous?.close ?: price
        if (lastTick == null || tickTime >= lastTick) tickBarLastTimes[bucket] = tickTime
        merged[bucket] = Candle(
            time = bucket,
            open = previous?.open ?: price,
            high = maxOf(previous?.high ?: price, price),
            low = minOf(previous?.low ?: price, price),
            close = close,
            volume = previous?.volume ?: 0.0,
        )
        initialSeriesComplete = true
        val candles = merged.values.toList().takeLast(requestedBars)
        tickBarLastTimes.keys.retainAll(candles.map { it.time }.toSet())
        mergeCandles(candles)
    }

    /** Merge target bars, retain the requested tail, cache it and publish one snapshot. */
    private fun mergeCandles(fresh: List<Candle>) {
        if (fresh.isEmpty()) return
        val merged = TreeMap<Long, Candle>()
        _state.value.candles.forEach { merged[it.time] = it }
        fresh.forEach { merged[it.time] = it }
        val cutoff = System.currentTimeMillis() - 24L * 60L * 60L * 1000L
        val candles = merged.values.asSequence()
            .filter { !isSecondInterval() || it.time >= cutoff }.toList().takeLast(requestedBars)
        if (candles.isEmpty()) return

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
     * Lower resolutions the feed can aggregate when TradingView rejects a series.
     *
     * `10M` belongs here: TradingView's chart socket accepts `10` for some
     * symbols and silently returns `series_error` for others, which is exactly
     * the "10-minute candles are broken" report. It is built from the always
     * available 5-minute series instead (two 5M bars per 10M bar), so the
     * timeframe costs one extra socket subscription rather than a failed one.
     */
    private fun resamplePlan(): ResamplePlan? = when (interval.uppercase()) {
        "2" -> ResamplePlan("1", 2, ChartTimeframe.barMillis(interval))
        "10M", "10" -> ResamplePlan("5", 2, ChartTimeframe.barMillis(interval))
        "45M" -> ResamplePlan("15", 3, ChartTimeframe.barMillis(interval))
        "5H" -> ResamplePlan("1H", 5, ChartTimeframe.barMillis(interval))
        else -> null
    }

    /** Fold source bars into UTC-aligned buckets, including the currently forming one. */
    private fun aggregateBars(source: Collection<Candle>, targetBarMs: Long): List<Candle> {
        if (targetBarMs <= 0L) return emptyList()
        val grouped = TreeMap<Long, Candle>()
        for (bar in source) {
            val bucket = Math.floorDiv(bar.time, targetBarMs) * targetBarMs
            val previous = grouped[bucket]
            grouped[bucket] = if (previous == null) {
                bar.copy(time = bucket)
            } else {
                Candle(
                    time = bucket,
                    open = previous.open,
                    high = maxOf(previous.high, bar.high),
                    low = minOf(previous.low, bar.low),
                    close = bar.close,
                    volume = previous.volume + bar.volume,
                )
            }
        }
        return grouped.values.toList()
    }

    private fun isSecondInterval(): Boolean = interval.uppercase() in SECOND_INTERVALS

    /** TradingView quote timestamps are seconds; tolerate millisecond variants too. */
    private fun quoteTimeMillis(value: Any?): Long {
        val time = when (value) {
            is Number -> value.toDouble()
            is String -> value.toDoubleOrNull() ?: return System.currentTimeMillis()
            else -> return System.currentTimeMillis()
        }
        if (!time.isFinite() || time <= 0.0) return System.currentTimeMillis()
        return if (time >= MILLISECOND_TIMESTAMP_THRESHOLD) time.toLong() else (time * 1000.0).toLong()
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

    /** Subscribe to the real series, or to a source we can resample locally. */
    @Synchronized
    private fun requestSeries() {
        if (isSecondInterval()) {
            requestQuoteStream()
            return
        }
        val resolvedSymbol = JSONObject()
            .put("symbol", symbol)
            .put("adjustment", "splits")
            .put("session", "regular")
            .toString()
        val plan = resamplePlan()
        val sourceInterval = plan?.sourceInterval ?: interval
        val sourceBars = plan?.let {
            (requestedBars * it.sourceBarsPerTarget + it.sourceBarsPerTarget - 1)
                .coerceAtMost(MAX_SOURCE_BARS)
        } ?: requestedBars
        send(
            "resolve_symbol",
            JSONArray().put(session).put(SERIES_SYMBOL).put("=$resolvedSymbol"),
        )
        send(
            "create_series",
            JSONArray().put(session).put(SERIES_ID).put(SERIES_NAME)
                .put(SERIES_SYMBOL).put(sourceInterval).put(sourceBars),
        )
        // Keep building the 1-second history while this symbol is open on a
        // longer timeframe, so switching to seconds does not start from zero.
        if (secondCandleStore != null) requestQuoteStream()
    }

    /** Seconds are built from quote ticks; there is no synthetic candle history to fetch. */
    private fun requestQuoteStream() {
        if (!quoteSubscribed) {
            send("quote_create_session", JSONArray().put(quoteSession))
            send(
                "quote_set_fields",
                JSONArray().put(quoteSession).put("lp").put("lp_time").put("volume"),
            )
            send("quote_add_symbols", JSONArray().put(quoteSession).put(symbol))
            quoteSubscribed = true
        }
        // The watchdog can re-arm the fast subscription without creating a second
        // quote session or duplicating its symbol subscription.
        send("quote_fast_symbols", JSONArray().put(quoteSession).put(symbol))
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
                if (attached && (_state.value.candles.isEmpty() || (isSecondInterval() && !initialSeriesComplete))) {
                    attempts++
                    val waitingFor = if (isSecondInterval()) "live price ticks" else "candles"
                    if (attempts <= 2 && socket != null) {
                        val retryStatus = if (isSecondInterval()) "Re-requesting live ticks…" else "Re-requesting candles…"
                        _state.value = _state.value.copy(status = retryStatus)
                        requestSeries()
                        startWatchdog(RETRY_WATCHDOG_SECONDS)
                    } else {
                        endpointIndex++
                        val label = TradingViewEndpoints.CHART[
                            endpointIndex % TradingViewEndpoints.CHART.size
                        ].label
                        _state.value = _state.value.copy(
                            status = "TradingView sent no $waitingFor · reconnecting over $label",
                            loading = true,
                            failed = _state.value.candles.isEmpty(),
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
        const val FIRST_WATCHDOG_SECONDS = 6L
        const val RETRY_WATCHDOG_SECONDS = 6L
        const val MAX_SOURCE_BARS = 5_000
        const val MILLISECOND_TIMESTAMP_THRESHOLD = 100_000_000_000.0
        val SECOND_INTERVALS = setOf("1S", "5S", "10S")
    }
}
