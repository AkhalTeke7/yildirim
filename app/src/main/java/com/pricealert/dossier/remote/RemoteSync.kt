package com.pricealert.dossier.remote

import android.util.Log
import com.pricealert.dossier.PriceAlertApp
import com.pricealert.dossier.data.TRACKED_PAIRS
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject

/**
 * Pushes the app's own state to every connected browser.
 *
 * Nothing here polls and nothing here owns data: each collector subscribes to a
 * flow the Android screens already observe — Room's `observeAll()` for alerts,
 * triggered crossings, trades, strategies, skills and the indicator library, the
 * DataStore flows for settings and paired devices, and the two TradingView feeds
 * for quotes and candles. A write from the phone therefore reaches the browser on
 * the same invalidation that updates the Compose UI, and a write from the browser
 * reaches the phone the same way. One source of truth, two observers.
 *
 * It lives exactly as long as the server does: [start] also claims the quote feed
 * (so prices flow while no screen is open) and [stop] releases it and closes a
 * chart the browser opened, leaving a chart the phone opened alone.
 */
class RemoteSync(
    private val app: PriceAlertApp,
    private val sockets: WebSocketManager,
    private val store: RemoteStore,
) {

    companion object {
        /** Subscription topics a browser can narrow its stream to. */
        val TOPICS = listOf(
            "quotes", "chart", "alerts", "journal", "news",
            "ai", "indicators", "settings", "theme", "checklist", "server", "devices",
        )

        /** Coalescing windows. Quotes move every second; a trade list does not. */
        private const val QUOTE_WINDOW_MS = 700L
        private const val CHART_WINDOW_MS = 300L
        private const val DATA_WINDOW_MS = 250L

        /** A journal push stays bounded; the REST endpoint returns everything. */
        private const val TRADE_PUSH_LIMIT = 200

        private const val TAG = "Yildirim.Remote"

        /** Sentinel for "no value waiting to be flushed". */
        private val NOTHING = Any()
    }

    /**
     * A collector that throws must not take the process down — on Android an
     * uncaught coroutine exception reaches the default handler, which is the
     * crash reporter. Failures are logged and the stream ends instead.
     */
    private val guard = CoroutineExceptionHandler { _, error ->
        if (error !is CancellationException) Log.e(TAG, "a live sync collector failed", error)
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + guard)
    private val jobs = mutableListOf<Job>()

    /** Identity used to hold the quote feed while the server runs. */
    private val feedOwner = Any()

    /** `symbol|interval` of a chart *this* module opened, so only that one is closed. */
    @Volatile
    private var remoteChart: String? = null

    @Volatile
    private var started = false

    val running: Boolean get() = started

    // ---------------------------------------------------------------- lifecycle

    /** Subscribes to every observable the app exposes. Idempotent. */
    @Synchronized
    fun start() {
        if (started) return
        started = true
        runCatching { app.tradingViewFeed.acquire(feedOwner) }
            .onFailure { Log.w(TAG, "could not claim the quote feed", it) }
        jobs += listOf(
            collectQuotes(),
            collectFeedStatus(),
            collectChart(),
            collectPanes(),
            collectAlerts(),
            collectTriggered(),
            collectTrades(),
            collectStrategies(),
            collectSkills(),
            collectLibrary(),
            collectSettings(),
            collectChecklist(),
            collectDevices(),
        )
        Log.i(TAG, "live sync started (${jobs.size} collectors)")
    }

    /** Cancels the collectors, releases the feed and closes a browser-opened chart. */
    @Synchronized
    fun stop() {
        if (!started) return
        started = false
        jobs.forEach { job -> runCatching { job.cancel() } }
        jobs.clear()
        runCatching { app.tradingViewFeed.release(feedOwner) }
            .onFailure { Log.w(TAG, "could not release the quote feed", it) }
        closeRemoteChart()
        app.webChartPanes.setLayout(com.pricealert.dossier.data.local.ChartPaneLayout.SINGLE)
        Log.i(TAG, "live sync stopped")
    }

    /**
     * Records that a browser pointed the shared chart feed at a symbol, so [stop]
     * can close it again. Called only when the feed was idle: a chart the phone
     * opened is the phone's to close.
     */
    fun noteChartOpen(symbol: String, interval: String) {
        remoteChart = "$symbol|$interval"
    }

    private fun closeRemoteChart() {
        val key = remoteChart ?: return
        remoteChart = null
        val snapshot = app.chartFeed.state.value
        if ("${snapshot.symbol}|${snapshot.interval}" != key) return
        runCatching { app.chartFeed.close() }
            .onFailure { Log.w(TAG, "could not close the remote chart feed", it) }
    }

    // --------------------------------------------------------------- collectors

    private fun collectQuotes(): Job = scope.launch {
        app.tradingViewFeed.quotes.coalesced(QUOTE_WINDOW_MS).collect { quotes ->
            val ordered = TRACKED_PAIRS.mapNotNull { meta -> quotes[meta.symbol] }
            sockets.broadcast(
                "quotes.update",
                JSONObject()
                    .put("feed", app.tradingViewFeed.status.value)
                    .put("count", ordered.size)
                    .put("at", System.currentTimeMillis())
                    .put("quotes", jsonArray(ordered, RemoteJson::quote)),
                topic = "quotes",
            )
        }
    }

    /** The socket's own health line, so a browser sees a dead feed immediately. */
    private fun collectFeedStatus(): Job = scope.launch {
        app.tradingViewFeed.status.collect { status ->
            sockets.broadcast(
                "server.status",
                JSONObject().put("feed", status).put("at", System.currentTimeMillis()),
                topic = "quotes",
            )
        }
    }

    private fun collectChart(): Job = scope.launch {
        app.chartFeed.state.coalesced(CHART_WINDOW_MS).collect { snapshot ->
            sockets.broadcast("chart.update", RemoteJson.chart(snapshot), topic = "chart")
        }
    }

    /**
     * The extra charts of a split view. Pane 0 already streams as `chart.update`;
     * these arrive as `panes.update` with their own index, so a browser never has
     * to guess which chart a candle belongs to. Closing a pane cancels its
     * collector, because [collectLatest] sees the shorter list.
     */
    private fun collectPanes(): Job = scope.launch {
        app.webChartPanes.extra.collectLatest { feeds ->
            coroutineScope {
                feeds.forEachIndexed { offset, feed ->
                    launch {
                        feed.state.coalesced(CHART_WINDOW_MS).collect { snapshot ->
                            sockets.broadcast(
                                "panes.update",
                                RemoteJson.chart(snapshot).put("index", offset + 1),
                                topic = "chart",
                            )
                        }
                    }
                }
            }
        }
    }

    private fun collectAlerts(): Job = scope.launch {
        app.db.alertDao().observeAll().collect { alerts ->
            sockets.broadcast(
                "alerts.changed",
                JSONObject()
                    .put("count", alerts.size)
                    .put("enabled", alerts.count { it.enabled == 1 })
                    .put("alerts", jsonArray(alerts, RemoteJson::alert)),
                topic = "alerts",
            )
        }
    }

    private fun collectTriggered(): Job = scope.launch {
        app.db.triggeredDao().observeAll().collect { events ->
            sockets.broadcast(
                "triggered.changed",
                JSONObject()
                    .put("count", events.size)
                    .put("events", jsonArray(events.take(50), RemoteJson::triggered)),
                topic = "alerts",
            )
        }
    }

    private fun collectTrades(): Job = scope.launch {
        app.journal.observeTrades().coalesced(DATA_WINDOW_MS).collect { trades ->
            sockets.broadcast(
                "journal.changed",
                JSONObject()
                    .put("count", trades.size)
                    .put("truncated", trades.size > TRADE_PUSH_LIMIT)
                    .put("trades", jsonArray(trades.take(TRADE_PUSH_LIMIT), RemoteJson::trade)),
                topic = "journal",
            )
        }
    }

    private fun collectStrategies(): Job = scope.launch {
        app.journal.observeStrategies().collect { strategies ->
            sockets.broadcast(
                "strategies.changed",
                JSONObject()
                    .put("count", strategies.size)
                    .put("strategies", jsonArray(strategies, RemoteJson::strategy)),
                topic = "journal",
            )
        }
    }

    private fun collectSkills(): Job = scope.launch {
        app.db.skillDao().observeAll().collect { custom ->
            sockets.broadcast(
                "skills.changed",
                JSONObject()
                    .put("count", custom.size)
                    .put("skills", jsonArray(custom, RemoteJson::skill)),
                topic = "ai",
            )
        }
    }

    /**
     * The Pine library. Chart attachments have no observable "everything" query,
     * so those changes are pushed by the routes that write them.
     */
    private fun collectLibrary(): Job = scope.launch {
        app.indicators.observeLibrary().coalesced(DATA_WINDOW_MS).collect { scripts ->
            sockets.broadcast(
                "indicators.changed",
                JSONObject()
                    .put("count", scripts.size)
                    .put("scripts", jsonArray(scripts) { script -> RemoteJson.script(script, false) }),
                topic = "indicators",
            )
        }
    }

    private fun collectSettings(): Job = scope.launch {
        app.settings.settings.coalesced(DATA_WINDOW_MS).collect { settings ->
            // Theme is the only settings data every open route needs. Keep it a
            // small shell event; send the full (secret-masked) settings snapshot
            // only to clients currently viewing settings, chart or the AI console.
            sockets.broadcast(
                "theme.changed",
                JSONObject()
                    .put("themeMode", settings.themeMode.name)
                    .put("themeBackground", settings.themeBackground)
                    .put("themeFilled", settings.themeFilled),
                topic = "theme",
            )
            sockets.broadcast("settings.changed", RemoteJson.settings(settings), topic = "settings")
        }
    }

    /**
     * The pre-trade sheet is a field of the settings blob, so a tick made on the
     * phone is already a settings write. The browser gets a signal rather than a
     * second copy: it re-reads `/api/checklist`, which is the same answer the route
     * that wrote it would have returned.
     */
    private fun collectChecklist(): Job = scope.launch {
        app.settings.settings
            .map { it.checklist }
            .distinctUntilChanged()
            .drop(1)
            .collect {
                sockets.broadcast(
                    "checklist.changed",
                    JSONObject().put("saved", true),
                    topic = "checklist",
                )
            }
    }

    private fun collectDevices(): Job = scope.launch {
        store.pairedDevices.collect { devices ->
            sockets.broadcast(
                "devices.changed",
                JSONObject()
                    .put("count", devices.size)
                    .put("devices", jsonArray(devices, RemoteJson::device)),
                topic = "devices",
            )
        }
    }

    /**
     * Coalesces a busy flow: the first value goes out at once, later ones are
     * merged into a single trailing push per window.
     *
     * Written by hand because `Flow.sample`/`debounce` are still `@FlowPreview`
     * in the coroutines version this app builds against, and a preview API in the
     * middle of the sync path is not worth an opt-in.
     */
    private fun <T> Flow<T>.coalesced(windowMs: Long): Flow<T> = channelFlow {
        var lastSent = 0L
        var pending: Any? = NOTHING
        val lock = Mutex()
        val flusher = launch {
            while (isActive) {
                delay(windowMs)
                lock.withLock {
                    val value = pending
                    if (value !== NOTHING) {
                        pending = NOTHING
                        lastSent = System.nanoTime() / 1_000_000L
                        @Suppress("UNCHECKED_CAST")
                        send(value as T)
                    }
                }
            }
        }
        try {
            collect { value ->
                lock.withLock {
                    val now = System.nanoTime() / 1_000_000L
                    if (lastSent == 0L || now - lastSent >= windowMs) {
                        // A newer leading value supersedes any queued trailing value.
                        // Otherwise the next flush can send an older chart snapshot.
                        pending = NOTHING
                        lastSent = now
                        send(value)
                    } else {
                        pending = value
                    }
                }
            }
        } finally {
            flusher.cancel()
        }
    }

}
