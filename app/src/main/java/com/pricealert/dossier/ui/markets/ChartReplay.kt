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
import com.pricealert.dossier.PriceAlertApp
import com.pricealert.dossier.backtest.HistDataDownload
import com.pricealert.dossier.backtest.HistDataProtocol
import com.pricealert.dossier.backtest.HistDataStore
import com.pricealert.dossier.backtest.ReplayClock
import com.pricealert.dossier.backtest.isRefreshTarget
import com.pricealert.dossier.backtest.SimCosts
import com.pricealert.dossier.backtest.SimPosition
import com.pricealert.dossier.backtest.SimSide
import com.pricealert.dossier.backtest.SimStep
import com.pricealert.dossier.backtest.SimTrade
import com.pricealert.dossier.backtest.advanceSimPosition
import com.pricealert.dossier.backtest.closeSimPosition
import com.pricealert.dossier.backtest.importHistDataPeriod
import com.pricealert.dossier.backtest.openSimPosition
import com.pricealert.dossier.backtest.replayChartCandles
import com.pricealert.dossier.data.journal.JournalRepository
import com.pricealert.dossier.data.journal.JournalResolver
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
 * The replay borrows the real chart: while [active] the visible candle list is
 * months of aggregated context plus only the M1 bars revealed so far. The
 * floating panel sends commands; the chart's own top timeframe rail selects
 * [timeframe]. One Play or "+1 candle" step is one bucket of that timeframe —
 * not one M1 bar — while every position is still evaluated M1 by M1.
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
    private val journal: JournalRepository? = null,
) {
    var active by mutableStateOf(false); private set
    var available by mutableStateOf(false); private set
    /** Newest and oldest stored bars, for the "what we can offer" line. 0 = unknown. */
    var lastBarMs by mutableStateOf(0L); private set
    var firstBarMs by mutableStateOf(0L); private set
    var busy by mutableStateOf(false); private set
    var downloading by mutableStateOf(false); private set
    var message by mutableStateOf("Checking local history…"); private set
    /** Revealed M1 bars, kept in order for the simulation and progress. */
    var candles by mutableStateOf<List<Candle>>(emptyList()); private set
    /**
     * The bars the session has revealed, kept in plain mutable form so a tick of
     * up to [SPEEDS] buckets can accumulate before the observable [candles] list is
     * rebuilt — the chart repaints once per tick instead of once per candle.
     * Explicitly kept in sync with [candles] at the seed/reset and commit points.
     */
    private val simTail = mutableListOf<Candle>()
    /** Preloaded lookback, already aggregated to [timeframe]. */
    var context by mutableStateOf<List<Candle>>(emptyList()); private set
    var timeframe by mutableStateOf(1); private set
    var speed by mutableStateOf(1); private set
    var running by mutableStateOf(false); private set
    var position by mutableStateOf<SimPosition?>(null); private set
    var trades by mutableStateOf<List<SimTrade>>(emptyList()); private set
    var pendingGap by mutableStateOf(false); private set
    var startDate by mutableStateOf(DEFAULT_START)
    var startTime by mutableStateOf("00:00")
    var lookbackMonths by mutableStateOf(ReplayClock.LOOKBACK_MONTHS.toString())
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
    private var startMs = 0L
    private var sessionStart = 0L
    private var sessionEnd = 0L

    val hasPosition: Boolean get() = position != null
    val intervalValue: String get() = ReplayClock.intervalForMinutes(timeframe)
    val timeframeLabel: String get() = ReplayClock.labelForMinutes(timeframe)
    val chartCandles: List<Candle> get() = replayChartCandles(context, candles, timeframe)
    val lastBar: Candle? get() = candles.lastOrNull()

    suspend fun refreshAvailability() {
        val (oldest, newest) = withContext(Dispatchers.IO) {
            runCatching { store.first(symbol)?.time }.getOrNull() to runCatching { store.last(symbol)?.time }.getOrNull()
        }
        firstBarMs = oldest ?: 0L
        lastBarMs = newest ?: 0L
        available = newest != null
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
        // The trailing months are still growing on the provider: re-fetch them
        // instead of honouring the "already saved" skip on a moving file.
        val today = java.time.YearMonth.now(java.time.ZoneOffset.UTC)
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
                            alreadyDownloaded = { label ->
                                store.downloaded(symbol, label) && !isRefreshTarget(label, today)
                            },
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
                    val (first, last) = withContext(Dispatchers.IO) {
                        runCatching { store.first(symbol)?.time }.getOrNull() to runCatching { store.last(symbol)?.time }.getOrNull()
                    }
                    firstBarMs = first ?: 0L
                    lastBarMs = last ?: 0L
                    downloadJob = null
                    client = null
                    downloading = false
                    busy = false
                    available = last != null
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
                firstBarMs = 0L
                lastBarMs = 0L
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
                val newest = withContext(Dispatchers.IO) { store.last(symbol)?.time } ?: 0L
                val oldest = withContext(Dispatchers.IO) { store.first(symbol)?.time } ?: 0L
                lastBarMs = newest; firstBarMs = oldest
                // The reserved day stays on the live chart; the replay never reaches it.
                if (newest > 0L && start >= ReplayClock.reservedDayStart(newest)) {
                    message = "Our data runs through ${dayLabel(newest)}; the backtest can start up to " +
                        "${dayLabel(ReplayClock.maxStartMillis(newest))} — the final day stays on the chart."
                    return@launch
                }
                val first = withContext(Dispatchers.IO) { store.atOrAfter(symbol, start) }
                if (first == null) {
                    message = "No downloaded bars at or after that moment."
                    return@launch
                }
                // Whatever date the user picks, it must carry the months behind it.
                if (oldest > 0L && !ReplayClock.hasPriorCoverage(oldest, first.time, months())) {
                    message = "That date needs ${months()} months of earlier history. The earliest start " +
                        "with that context is ${dayLabel(ReplayClock.earliestStartWithLookback(oldest, months()))}."
                    return@launch
                }
                startMs = first.time
                val seed = withContext(Dispatchers.IO) {
                    store.range(symbol, startMs - 1, Long.MAX_VALUE, ReplayClock.SEED_BARS)
                }
                val freshContext = withContext(Dispatchers.IO) { contextFor(timeframe) }
                candles = seed
                simTail.clear(); simTail.addAll(seed)
                context = freshContext
                // Progress begins at the chosen start; the context is only a lookback.
                sessionStart = startMs
                // The replay stops where the reserved day begins; it is never revealed.
                sessionEnd = ReplayClock.sessionCeiling(newest).coerceAtLeast(first.time)
                position = null; trades = emptyList(); pendingGap = false
                openPositionHasGap = false; uncertainCount = 0
                progress = 0f
                active = true
                updateProgress()
                message = "Replay at ${firstLabel()} UTC−5 · ${freshContext.size} context candles · one $timeframeLabel candle per step."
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
        simTail.clear()
        context = emptyList()
        position = null
        trades = emptyList()
        pendingGap = false
        openPositionHasGap = false
        progress = 0f
        startMs = 0L; sessionStart = 0L; sessionEnd = 0L
        message = if (available) "Replay closed." else "No history on this device yet — download it first."
    }

    fun next(scope: CoroutineScope, allowOpenPositionGap: Boolean = false) {
        if (busy) return
        scope.launch { advance(allowOpenPositionGap) }
    }

    /**
     * Reveals one *displayed* candle: all M1 bars in the next UTC−5 bucket of
     * [timeframe]. [busy] is a re-entrancy guard and is always released in
     * `finally`, so a failed query cannot disable Play for good.
     */
    /**
     * One bucket of replay. The revealed bars are appended to [out] instead of
     * reassigning [candles] per bucket, so the play loop can publish a whole
     * speed-N tick to the UI in one snapshot.
     */
    private suspend fun advanceInternal(
        out: MutableList<Candle>,
        allowOpenPositionGap: Boolean = false,
        fixedDigits: Int = 2,
    ): Boolean {
        if (busy || simTail.isEmpty()) return false
        busy = true
        val previous = simTail.last()
        try {
            // However long the session plays, the reserved day is never revealed.
            if (previous.time >= sessionEnd) {
                message = "End of the offered history — the newest downloaded day stays on the chart."
                running = false
                return false
            }
            val next = withContext(Dispatchers.IO) { store.next(symbol, previous.time) }
            if (next == null) {
                message = "End of downloaded history."
                running = false
                return false
            }
            var until = ReplayClock.bucketEnd(next.time, timeframe)
            if (until > sessionEnd) until = sessionEnd
            // Start at the bucket, not at the cursor. `previous.time` is the last
            // bar that was revealed; when that lands inside the bucket — after a
            // timeframe switch, or a resume — reading from it returns only the
            // remainder, and the candle is aggregated from a fraction of its
            // minutes. The web replay had the same bug and was fixed with it.
            val from = minOf(previous.time, ReplayClock.bucketStart(next.time, timeframe) - ReplayClock.MINUTE_MS)
            val chunk = withContext(Dispatchers.IO) { store.range(symbol, from, until, timeframe) }
            if (chunk.isEmpty()) {
                message = "End of downloaded history."
                running = false
                return false
            }
            // Measured from the bucket's own first minute — which is the first bar
            // the window serves, at every timeframe, because `range` is strictly
            // greater than `from`. Comparing against `previous.time` instead would
            // flag every candle after a timeframe switch as gapped.
            val bucketOpens = ReplayClock.bucketStart(next.time, timeframe)
            // Fill tiny M1 holes inside the bucket with flat bars so 1m-5m
            // replay does not show price gaps / white spacing. Only a bucket
            // that had at least one real bar is filled; whole empty buckets
            // (weekend) stay empty and are simply skipped — no invented weekend.
            val filledChunk = if (chunk.isNotEmpty()) {
                val filled = mutableListOf<Candle>()
                val map = chunk.associateBy { it.time }
                var t = bucketOpens
                var lastClose = previous.close
                // The bucket may be truncated by sessionEnd — only fill up to `until`.
                while (t < until) {
                    val real = map[t]
                    if (real != null) {
                        filled.add(real)
                        lastClose = real.close
                    } else if (map.isNotEmpty()) {
                        // Missing minute inside a bucket that otherwise traded:
                        // invent a flat M1 so the bucket's candle stays continuous
                        // and low timeframes do not show a price gap.
                        // We keep the gap flag for position risk but do not block.
                        filled.add(Candle(t, lastClose, lastClose, lastClose, lastClose, 0.0))
                    }
                    t += ReplayClock.MINUTE_MS
                    // Stop when we've covered the actual chunk's span and the
                    // bucket — for a 1m bucket this is one iteration, for 5m five.
                    if (t >= until) break
                    // Early exit: if we have passed the last real bar and the
                    // bucket is almost done, trailing empties are still flat.
                }
                if (filled.isEmpty()) chunk else filled
            } else chunk
            val hadMissing = filledChunk.size != chunk.size
            val hasGap = chunk.first().time - bucketOpens > ReplayClock.MINUTE_MS ||
                chunk.zipWithNext().any { (a, b) -> b.time - a.time > ReplayClock.MINUTE_MS }
            val open = position
            if (hasGap && open != null && !allowOpenPositionGap && !hadMissing) {
                // Only hard-block on gaps we did NOT already fill (large holes).
                pendingGap = true
                message = "Gap before the next candle: whether the position survived inside it is unknown."
                running = false
                return false
            }
            if ((hasGap || hadMissing) && open != null) openPositionHasGap = true
            pendingGap = false
            var prior = previous
            for (bar in filledChunk) {
                if (bar.time - prior.time > ReplayClock.MINUTE_MS && position != null) openPositionHasGap = true
                val current = position
                if (current != null) when (val step = advanceSimPosition(current, bar)) {
                    is SimStep.Open -> position = step.position
                    is SimStep.Closed -> {
                        if (openPositionHasGap) uncertainCount++
                        openPositionHasGap = false
                        position = null
                        trades = trades + step.trade
                        message = "${step.trade.reason} · ${money(step.trade.netQuote)} quote currency"
                    }
                }
                prior = bar
            }
            simTail.addAll(filledChunk); out.addAll(filledChunk)
            if (hadMissing) message = "Filled ${filledChunk.size - chunk.size} missing minute(s) with flat bars for continuity."
            else if (hasGap) message = "Data gap before this candle; no bars were invented."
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

    /** One bucket, committed to the chart immediately. */
    suspend fun advance(allowOpenPositionGap: Boolean = false, fixedDigits: Int = 2): Boolean {
        val out = mutableListOf<Candle>()
        if (!advanceInternal(out, allowOpenPositionGap, fixedDigits)) return false
        if (out.isNotEmpty()) {
            candles = candles + out
            settleBacktestJournal(out)
        }
        updateProgress()
        return true
    }

    /** Play/pause. Each tick reveals [speed] candles of the selected timeframe. */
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
                    var ok = true
                    val out = mutableListOf<Candle>()
                    for (i in 0 until speed) {
                        // Pause lands between speed steps — not after a full burst.
                        if (!running) { ok = false; break }
                        if (!advanceInternal(out, fixedDigits = fixedDigits)) { ok = false; break }
                    }
                    // One snapshot per tick: the chart redraws once, the candles list
                    // is rebuilt once — 60 candles per tick costs what one used to.
                    if (out.isNotEmpty()) {
                        candles = candles + out
                        settleBacktestJournal(out)
                    }
                    updateProgress()
                    if (!ok) break
                    delay(STEP_MS)
                }
            } finally {
                running = false
            }
        }
    }

    private suspend fun settleBacktestJournal(revealed: List<Candle>) {
        val repo = journal ?: return
        withContext(Dispatchers.IO) {
            runCatching {
                JournalResolver.settleBacktestBars(
                    providerSymbol = symbol,
                    bars = revealed,
                    openTrades = { repo.tradesOnce() },
                    save = { trade -> repo.saveTrade(trade) },
                )
            }
        }
    }

    fun cycleSpeed() {
        val index = ReplayClock.SPEEDS.indexOf(speed).coerceAtLeast(0)
        speed = ReplayClock.SPEEDS[(index + 1) % ReplayClock.SPEEDS.size]
    }

    /** The chart's top rail calls this; there is no separate replay timeframe row. */
    fun setTimeframeFromInterval(scope: CoroutineScope, value: String) =
        setTimeframe(scope, ReplayClock.minutesForInterval(value))

    fun setTimeframe(scope: CoroutineScope, minutes: Int) {
        val normalized = ReplayClock.normalize(minutes)
        if (!active) { timeframe = normalized; return }
        if (busy || normalized == timeframe) return
        scope.launch {
            playJob?.cancel(); playJob = null; running = false
            busy = true
            try {
                val fresh = withContext(Dispatchers.IO) { contextFor(normalized) }
                timeframe = normalized
                context = fresh
                sessionStart = startMs
                updateProgress()
                message = "Replay at ${firstLabel()} UTC−5 · $timeframeLabel candles. Use the chart's top timeframes."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                message = e.message ?: "Could not change timeframe"
            } finally {
                busy = false
            }
        }
    }

    fun openTrade(side: SimSide, fixedDigits: Int) {
        val current = lastBar ?: return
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
        val current = lastBar ?: return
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

    private fun months(): Int = (lookbackMonths.toIntOrNull() ?: ReplayClock.LOOKBACK_MONTHS)
        .coerceIn(1, ReplayClock.MAX_LOOKBACK_MONTHS)

    /** Calendar lookback, aggregated to [minutes] and capped for the chart. */
    private fun contextFor(minutes: Int): List<Candle> {
        val from = ReplayClock.lookbackStart(startMs, months())
        val until = ReplayClock.bucketStart(startMs, minutes)
        return store.aggregate(symbol, from, until, minutes)
    }

    private fun updateProgress() {
        val last = simTail.lastOrNull() ?: candles.lastOrNull() ?: return
        val span = sessionEnd - sessionStart
        progress = if (span <= 0L) 0f else ((last.time - sessionStart).toFloat() / span).coerceIn(0f, 1f)
    }

    private fun report(text: String) { message = text }

    private fun firstLabel(): String = candles.firstOrNull()
        ?.let { Instant.ofEpochMilli(it.time).atOffset(ZoneOffset.ofHours(-5)).format(STAMP) }
        ?: "—"

    private fun dayLabel(ms: Long): String =
        Instant.ofEpochMilli(ms).atOffset(ZoneOffset.ofHours(-5)).format(DAY_STAMP)

    companion object {
        val STEP_MS = ReplayClock.STEP_MS
        const val DEFAULT_START = "2000-01-01"
        private val STAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
        private val DAY_STAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd")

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
    val journal = (context.applicationContext as? PriceAlertApp)?.journal
    val state = remember(provider, context) {
        ChartReplayState(provider, HistDataStore.instance(context), context.cacheDir, journal)
    }
    DisposableEffect(state) { onDispose { state.dispose() } }
    LaunchedEffect(state) { state.refreshAvailability() }
    return state
}
