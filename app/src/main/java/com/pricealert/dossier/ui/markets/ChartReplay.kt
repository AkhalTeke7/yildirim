package com.pricealert.dossier.ui.markets

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.pricealert.dossier.backtest.HistDataDownload
import com.pricealert.dossier.backtest.HistDataProtocol
import com.pricealert.dossier.backtest.HistDataStore
import com.pricealert.dossier.backtest.SimCosts
import com.pricealert.dossier.backtest.SimPosition
import com.pricealert.dossier.backtest.SimSide
import com.pricealert.dossier.backtest.SimStep
import com.pricealert.dossier.backtest.SimTrade
import com.pricealert.dossier.backtest.advanceSimPosition
import com.pricealert.dossier.backtest.closeSimPosition
import com.pricealert.dossier.backtest.importHistDataPeriod
import com.pricealert.dossier.backtest.openSimPosition
import com.pricealert.dossier.data.local.Candle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Everything one historical replay owns, held *outside* the composable tree.
 *
 * The replay used to live in its own dialog with a second 300 dp chart, so the
 * live chart vanished while testing. This state drives the real chart instead:
 * while [active] the visible candle list is revealed M1 history and the floating
 * panel only sends commands.
 *
 * Two rules keep it honest:
 *  - nothing here writes to the live feed, the alert engine or settings — the
 *    replay is a lens over downloaded data, not a second trading surface;
 *  - [busy] is released in a `finally` that is never cancelled, and [stopDownload]
 *    clears it synchronously, so cancelling a download can never leave the UI with
 *    every control disabled — the freeze that was reported.
 */
@Stable
internal class ChartReplayState(
    /** HistData provider code, e.g. `EURUSD`. */
    val symbol: String,
    private val store: HistDataStore,
    private val cacheDir: File,
) {
    var active by mutableStateOf(false); private set
    var available by mutableStateOf(false); private set
    var busy by mutableStateOf(false); private set
    var downloading by mutableStateOf(false); private set
    var message by mutableStateOf("Checking local history…"); private set
    var candles by mutableStateOf<List<Candle>>(emptyList()); private set
    var timeframe by mutableStateOf(1); private set
    var running by mutableStateOf(false); private set
    var position by mutableStateOf<SimPosition?>(null); private set
    var trades by mutableStateOf<List<SimTrade>>(emptyList()); private set
    var pendingGap by mutableStateOf(false); private set
    var startDate by mutableStateOf(DEFAULT_START)
    var startTime by mutableStateOf("00:00")
    var quantity by mutableStateOf("1000")
    var spread by mutableStateOf("0")
    var fee by mutableStateOf("0")
    var stop by mutableStateOf("")
    var target by mutableStateOf("")

    /** Revealed minutes as a fraction of what this session opened, for the bar. */
    var progress by mutableStateOf(0f); private set
    var uncertainCount by mutableStateOf(0); private set

    private var downloadJob: Job? = null
    private var playJob: Job? = null
    private var client: HistDataDownload? = null
    private var openPositionHasGap = false
    private var sessionStart = 0L
    private var sessionEnd = 0L

    val hasPosition: Boolean get() = position != null

    suspend fun refreshAvailability() {
        available = withContext(Dispatchers.IO) { runCatching { store.first(symbol) != null }.getOrDefault(false) }
        if (message.isBlank() || !busy) {
            message = if (available) "Local history ready." else "No history on this device yet — download it first."
        }
    }

    // -------------------------------------------------------------- download

    /** Starts a download, or stops the one in progress. */
    fun toggleDownload(scope: CoroutineScope) {
        if (downloading) stopDownload() else startDownload(scope)
    }

    private fun startDownload(scope: CoroutineScope) {
        downloading = true
        busy = true
        message = "Contacting HistData to list available periods…"
        val fresh = HistDataDownload().also { client = it }
        downloadJob = scope.launch {
            try {
                val periods = withContext(Dispatchers.IO) {
                    val job = currentCoroutineContext()[Job]
                    fresh.availablePeriods(symbol, progress = ::report) { job?.ensureActive() }
                }
                var imported = 0
                val missing = mutableListOf<String>()
                for ((index, period) in periods.withIndex()) {
                    ensureActive()
                    message = "History ${index + 1}/${periods.size} · $period (monthly fallback if needed)"
                    val result = withContext(Dispatchers.IO) {
                        val job = currentCoroutineContext()[Job]
                        importHistDataPeriod(symbol, period, cacheDir,
                            alreadyDownloaded = { store.downloaded(symbol, it) },
                            download = { label, file ->
                                fresh.download(symbol, label, file, progress = ::report) { job?.ensureActive() }
                            },
                            importArchive = { label, file ->
                                store.importArchive(symbol, label, file, progress = { count ->
                                    report("Importing $label · ${count} candles on the phone…")
                                }) { job?.ensureActive() }
                            },
                            checkCancelled = { job?.ensureActive() },
                            progress = ::report)
                    }
                    imported += result.imported
                    missing.addAll(result.missing)
                    if (result.imported > 0) available = true
                }
                message = if (missing.isEmpty()) "History ready · $imported new periods"
                else "Partly downloaded · $imported new periods; unavailable: ${missing.joinToString(", ")}. Retry later."
            } catch (e: CancellationException) {
                message = "Download stopped; completed periods are kept."
                throw e
            } catch (e: Exception) {
                message = if (e is java.net.SocketTimeoutException || e is HistDataDownload.CancellationSignal)
                    "HistData stopped responding. A VPN may be required to download; completed periods are kept."
                else "Download failed: ${e.message ?: "network error"}. Completed periods are kept."
            } finally {
                // Runs even when the job was cancelled, and is itself uncancellable,
                // so the panel can never be left with every control disabled.
                withContext(NonCancellable) {
                    val stored = withContext(Dispatchers.IO) {
                        runCatching { store.first(symbol) != null }.getOrDefault(available)
                    }
                    downloadJob = null
                    client = null
                    downloading = false
                    busy = false
                    available = stored
                }
            }
        }
    }

    /**
     * Stops at once: the socket in flight is closed ([HistDataDownload.cancel]) so
     * the blocking read returns immediately, the job is cancelled, and the busy
     * flag is cleared here rather than waiting for the coroutine to unwind.
     */
    fun stopDownload() {
        if (!downloading) return
        client?.cancel()
        downloadJob?.cancel()
        downloadJob = null
        client = null
        downloading = false
        busy = false
        message = "Download stopped; completed periods are kept."
    }

    fun deleteHistory(scope: CoroutineScope) {
        busy = true
        scope.launch {
            try {
                withContext(Dispatchers.IO) { store.deleteSymbol(symbol) }
                exit()
                available = false
                message = "Local history deleted."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                message = "Delete failed: ${e.message}"
            } finally {
                busy = false
            }
        }
    }

    // ---------------------------------------------------------------- replay

    /** Opens the replay at the typed date and time (stamps are fixed UTC−5). */
    fun open(scope: CoroutineScope) {
        val start = runCatching {
            LocalDate.parse(startDate).atTime(LocalTime.parse(startTime))
                .toInstant(ZoneOffset.ofHours(-5)).toEpochMilli()
        }.getOrNull()
        if (start == null) {
            message = "Enter the start as YYYY-MM-DD and HH:MM."
            return
        }
        busy = true
        scope.launch {
            try {
                val first = withContext(Dispatchers.IO) { store.atOrAfter(symbol, start) }
                if (first == null) {
                    message = "No downloaded bars at or after that moment."
                    return@launch
                }
                val window = withContext(Dispatchers.IO) { store.window(symbol, first.time, 5_000) }
                val last = withContext(Dispatchers.IO) { store.last(symbol) }
                candles = window
                sessionStart = window.first().time
                // The session ends at the newest stored bar; the bar treats it as 100 %.
                sessionEnd = (last?.time ?: first.time).coerceAtLeast(first.time)
                position = null; trades = emptyList(); pendingGap = false
                openPositionHasGap = false; uncertainCount = 0
                progress = 0f
                active = true
                message = "Replay at ${firstLabel()} UTC−5 · press Play to step minutes."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                message = e.message ?: "Could not open history"
            } finally {
                busy = false
            }
        }
    }

    fun exit() {
        playJob?.cancel(); playJob = null
        running = false
        active = false
        candles = emptyList()
        position = null
        trades = emptyList()
        pendingGap = false
        openPositionHasGap = false
        progress = 0f
        message = if (available) "Replay closed." else "No history on this device yet — download it first."
    }

    fun next(scope: CoroutineScope, allowOpenPositionGap: Boolean = false) {
        if (busy) return
        scope.launch { advance(allowOpenPositionGap) }
    }

    /**
     * Reveals one more M1 bar. [busy] is a re-entrancy guard and is always
     * released in `finally`, so a failed query cannot disable Play for good.
     */
    suspend fun advance(allowOpenPositionGap: Boolean = false, fixedDigits: Int = 2): Boolean {
        if (busy || candles.isEmpty()) return false
        busy = true
        val previous = candles.last()
        try {
            val next = withContext(Dispatchers.IO) { store.next(symbol, previous.time) }
            if (next == null) {
                message = "End of downloaded history."
                running = false
                return false
            }
            val open = position
            if (next.time - previous.time > 60_000L && open != null && !allowOpenPositionGap) {
                pendingGap = true
                message = "Gap before the next bar: whether the position survived inside it is unknown."
                running = false
                return false
            }
            pendingGap = false
            if (next.time - previous.time > 60_000L && open != null) openPositionHasGap = true
            if (open != null) when (val step = advanceSimPosition(open, next)) {
                is SimStep.Open -> position = step.position
                is SimStep.Closed -> {
                    if (openPositionHasGap) uncertainCount++
                    openPositionHasGap = false
                    position = null
                    trades = trades + step.trade
                    message = "${step.trade.reason} · ${money(step.trade.netQuote)} quote currency"
                }
            }
            if (next.time - previous.time > 60_000L) message = "Data gap before this candle; no bars were invented."
            candles = candles + next
            updateProgress()
            return true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            message = e.message ?: "Replay failed"
            return false
        } finally {
            busy = false
        }
    }

    /** Play/pause. One minute bar every 120 ms, so the chart visibly walks forward. */
    fun togglePlay(scope: CoroutineScope, fixedDigits: Int) {
        if (running) {
            playJob?.cancel(); playJob = null
            running = false
            return
        }
        running = true
        playJob = scope.launch {
            try {
                while (isActive && running) {
                    if (!advance(fixedDigits = fixedDigits)) break
                    delay(STEP_MS)
                }
            } finally {
                running = false
            }
        }
    }

    fun stepTimeframe(minutes: Int) { timeframe = minutes }

    fun openTrade(side: SimSide, fixedDigits: Int) {
        val current = candles.lastOrNull() ?: return
        try {
            openPositionHasGap = false
            position = openSimPosition(
                side = side,
                bidClose = current.close,
                closedBarTime = current.time,
                quantity = quantity.toDouble(),
                stop = stop.toDoubleOrNull(),
                target = target.toDoubleOrNull(),
                costs = SimCosts(spread.toDouble(), fee.toDouble()),
            )
            message = "${side.name} opened at ${position?.entry?.let { formatPrice(it, fixedDigits) }}"
        } catch (_: Exception) {
            message = "Invalid quantity, spread, fee, stop or target"
        }
    }

    fun closeTrade() {
        val current = candles.lastOrNull() ?: return
        val open = position ?: return
        runCatching { closeSimPosition(open, current.close, current.time).trade }
            .onSuccess { trade ->
                if (openPositionHasGap) uncertainCount++
                openPositionHasGap = false
                trades = trades + trade
                position = null
                message = "Closed · ${money(trade.netQuote)} quote currency"
            }
            .onFailure { message = it.message ?: "Could not close the position" }
    }

    /** Released when the screen or the dialog goes away. */
    fun dispose() {
        client?.cancel(); client = null
        downloadJob?.cancel(); downloadJob = null
        playJob?.cancel(); playJob = null
        running = false
        downloading = false
        busy = false
    }

    private fun updateProgress() {
        val last = candles.lastOrNull() ?: return
        val span = sessionEnd - sessionStart
        progress = if (span <= 0L) 0f else ((last.time - sessionStart).toFloat() / span).coerceIn(0f, 1f)
    }

    private fun report(text: String) { message = text }

    private fun firstLabel(): String = candles.firstOrNull()
        ?.let { Instant.ofEpochMilli(it.time).atOffset(ZoneOffset.ofHours(-5)).format(STAMP) }
        ?: "—"

    companion object {
        const val STEP_MS = 120L
        const val DEFAULT_START = "2000-01-01"
        private val STAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")

        fun money(value: Double): String = String.format(Locale.US, "%.2f", value)
        fun formatPrice(value: Double, digits: Int): String =
            String.format(Locale.US, "%.${digits.coerceIn(0, 8)}f", value)
    }
}

/**
 * One replay session per instrument, closed when the screen leaves composition.
 *
 * Returns null for an instrument HistData does not serve, so callers can simply
 * omit the replay entry point.
 */
@Composable
internal fun rememberChartReplay(marketSymbol: String): ChartReplayState? {
    val provider = HistDataProtocol.providerSymbol(marketSymbol) ?: return null
    val context = LocalContext.current
    val state = remember(provider, context) {
        ChartReplayState(provider, HistDataStore.instance(context), context.cacheDir)
    }
    DisposableEffect(state) { onDispose { state.dispose() } }
    LaunchedEffect(state) { state.refreshAvailability() }
    return state
}
