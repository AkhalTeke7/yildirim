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
import com.pricealert.dossier.backtest.DukascopyDownload
import com.pricealert.dossier.backtest.DukascopyProtocol
import com.pricealert.dossier.backtest.ReplayStore
import com.pricealert.dossier.backtest.ReplayClock
import com.pricealert.dossier.backtest.SimCosts
import com.pricealert.dossier.backtest.SimPosition
import com.pricealert.dossier.backtest.SimSide
import com.pricealert.dossier.backtest.SimStep
import com.pricealert.dossier.backtest.SimTrade
import com.pricealert.dossier.backtest.advanceSimPosition
import com.pricealert.dossier.backtest.closeSimPosition
import com.pricealert.dossier.backtest.openSimPosition
import com.pricealert.dossier.backtest.replayChartCandles
import com.pricealert.dossier.data.journal.JournalRepository
import com.pricealert.dossier.data.journal.JournalResolver
import com.pricealert.dossier.data.local.Candle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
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
 *  - download cancellation closes the socket immediately, and [busy] is released
 *    in a non-cancellable `finally` after cleanup. A second download cannot race
 *    the first job's cleanup or leave the controls disabled.
 */
@Stable
internal class ChartReplayState(
    /** Dukascopy instrument code the session was opened on, e.g. `EURUSD`. */
    initialSymbol: String,
    private val store: ReplayStore,
    private val cacheDir: File,
    private val journal: JournalRepository? = null,
    /**
     * False when the market card's own symbol has no Dukascopy series. The replay
     * is still offered — the prompt's instrument picker is how such a market
     * reaches the 60+ instruments the provider publishes — but the prompt says so
     * instead of pretending the live symbol is the one being replayed.
     */
    val marketHasSeries: Boolean = true,
) {
    /**
     * The instrument this session replays. Switchable: the picker exists on every
     * surface, so a replay-only instrument (one TradingView does not quote) is one
     * tap away from any market card.
     */
    var symbol by mutableStateOf(initialSymbol); private set

    /**
     * The provider's first day for [symbol], in fixed UTC−5 millis; 0 when unknown.
     *
     * Dukascopy's FX and metals series begin on 2003-05-05. A prompt that offers the
     * year 2000 lets a trader ask for months the feed does not have, and the phone
     * answered that with the raw label (`Invalid history period 200001`).
     */
    val seriesStartMs: Long
        get() = DukascopyProtocol.instrument(symbol)?.since?.let {
            it.atStartOfDay().toInstant(java.time.ZoneOffset.ofHours(-5)).toEpochMilli()
        } ?: 0L

    /** The provider's own decimal convention for [symbol] — the data's, not the market's. */
    val digits: Int get() = DukascopyProtocol.instrument(symbol)?.digits ?: 2

    /** `Gold / USD · XAUUSD`, the name the picker and the prompt title show. */
    val instrumentTitle: String
        get() = DukascopyProtocol.instrument(symbol)?.let { "${it.label} · ${it.code}" } ?: symbol
    var active by mutableStateOf(false); private set
    var available by mutableStateOf(false); private set
    /** Newest and oldest stored bars, for the "what we can offer" line. 0 = unknown. */
    var lastBarMs by mutableStateOf(0L); private set
    var firstBarMs by mutableStateOf(0L); private set
    var busy by mutableStateOf(false); private set
    var downloading by mutableStateOf(false); private set
    var stopping by mutableStateOf(false); private set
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
    /** Empty until [boundChoice] seeds it: a prompt that opens on 2000-01-01 asks for everything. */
    var startDate by mutableStateOf("")
    var startTime by mutableStateOf("00:00")
    /**
     * Inclusive last day of the session (UTC−5), the same field the web prompt
     * offers. Empty until the prompt bounds it to the downloaded range.
     */
    var endDate by mutableStateOf("")
    var quantity by mutableStateOf("1000")
    var spread by mutableStateOf("0")
    var fee by mutableStateOf("0")
    var stop by mutableStateOf("")
    var target by mutableStateOf("")

    /** The picker's rows, filled by [loadInstruments] from the provider catalogue. */
    var instrumentOptions by mutableStateOf<List<ReplayInstrumentOption>>(emptyList()); private set

    /** Revealed minutes as a fraction of what this session opened, for the bar. */
    var progress by mutableStateOf(0f); private set
    var uncertainCount by mutableStateOf(0); private set

    private var downloadJob: Job? = null
    private var playJob: Job? = null
    private var client: DukascopyDownload? = null

    /**
     * Where a download runs — deliberately not the caller's scope.
     *
     * The prompt is a modal sheet, and a modal sheet can be dismissed by dragging
     * it down. The download used to be launched on the *sheet's* scope, so closing
     * the sheet would have killed it, and the sheet therefore refused to close
     * while a download ran (`onDismissRequest = { if (!downloading) … }`).
     * Refusing is what froze the app: Material has already animated the sheet out
     * and still draws its scrim, so the sheet thought it was open, the screen was
     * covered by a scrim, and every tap landed on nothing. A download belongs to
     * the state, which outlives the prompt — so closing is always allowed, and the
     * walk keeps saving days while the prompt is gone.
     */
    private val workScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var openPositionHasGap = false
    private var startMs = 0L
    private var sessionStart = 0L

    /**
     * The first revealed bar of the session, UTC ms; 0 before a replay opens.
     *
     * Public for the split view: a pane's aggregate is only valid for one session,
     * so the pane keys its work on this and drops it when the replay restarts.
     */
    val sessionStartMs: Long get() = startMs
    private var sessionEnd = 0L

    val hasPosition: Boolean get() = position != null
    /**
     * Dukascopy's index CFDs are its own feed, not the live TradingView market:
     * the levels differ, so the prompt says so before the trader trusts them.
     */
    val differentFeed: Boolean get() = DukascopyProtocol.instrument(symbol)?.kind == DukascopyProtocol.Kind.INDEX
    val intervalValue: String get() = ReplayClock.intervalForMinutes(timeframe)
    val timeframeLabel: String get() = ReplayClock.labelForMinutes(timeframe)
    val chartCandles: List<Candle> get() = replayChartCandles(context, candles, timeframe)

    /**
     * The bars the chart would show at [minutes] right now — the same preloaded
     * lookback and revealed M1 merged the way a timeframe switch merges them.
     *
     * Two readers depend on this: the journal's automatic timeframe capture, so a
     * capture can never leak bars the replay has not revealed, and the split view's
     * extra panes, which are other timeframes of the same instrument and have to
     * show the same moment as the pane the replay is driving instead of the live
     * feed. The lookback aggregate is cached per timeframe (see [contextFor]), so
     * a pane asks again on every revealed bar without touching SQLite twice.
     *
     * Blocking on the first call for a timeframe — call it off the main thread.
     */
    fun candlesAt(minutes: Int): List<Candle> = replayChartCandles(contextFor(minutes), candles, minutes)
    val lastBar: Candle? get() = candles.lastOrNull()

    /**
     * Fills the picker from the provider catalogue.
     *
     * The catalogue is compiled in (`DukascopyProtocol.INSTRUMENTS`), so no network
     * is involved; only "has bars on this phone yet" is asked of the store, one
     * indexed `LIMIT 1` per instrument on an IO thread.
     */
    suspend fun loadInstruments() {
        val rows = withContext(Dispatchers.IO) {
            DukascopyProtocol.INSTRUMENTS.map { instrument ->
                ReplayInstrumentOption(
                    code = instrument.code,
                    label = instrument.label,
                    replayOnly = instrument.liveSymbol == null,
                    available = runCatching { store.first(instrument.code) != null }.getOrDefault(false),
                )
            }
        }
        instrumentOptions = rows
    }

    /**
     * Switches the session to another Dukascopy instrument.
     *
     * A running replay is closed first — the revealed tape belongs to the old
     * instrument and mixing them would be a lie. The date fields are cleared and
     * re-seeded from the new archive by [boundChoice], so a range that exists for
     * one instrument is never silently applied to another.
     */
    fun chooseInstrument(scope: CoroutineScope, code: String) {
        val resolved = DukascopyProtocol.instrument(code)?.code ?: return
        if (resolved == symbol) return
        exit()
        symbol = resolved
        available = false
        firstBarMs = 0L
        lastBarMs = 0L
        startDate = ""
        endDate = ""
        message = "Instrument set to ${instrumentTitle}. Checking its history…"
        scope.launch {
            refreshAvailability()
            loadInstruments()
            boundChoice()
            // Say it after the check: `refreshAvailability` writes its own line, and
            // the trader's question here is "which instrument am I on?".
            message = if (available) {
                "Instrument set to $instrumentTitle. Local history ready."
            } else {
                "Instrument set to $instrumentTitle. No history on this device yet — download the range you need."
            }
        }
    }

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
    fun toggleDownload() {
        if (downloading) stopDownload() else startDownload()
    }

    private fun startDownload() {
        val from = runCatching { LocalDate.parse(startDate) }.getOrNull()
        val to = runCatching { LocalDate.parse(endDate) }.getOrNull() ?: DukascopyProtocol.lastCompleteDay()
        downloadJob = workScope.launch(start = CoroutineStart.UNDISPATCHED) { downloadRange(from, to) }
    }

    /**
     * Fetches exactly the months [from]..[to] cover; false when the dates are
     * impossible or the provider could not be read.
     *
     * The prompt's own button snaps the start field to the provider's first day when
     * the range reaches before it ([snapStart]). The replay's automatic fetch does
     * not: the day the trader picked is not the day its context month begins.
     */
    private suspend fun downloadRange(from: LocalDate?, to: LocalDate, snapStart: Boolean = true): Boolean {
        downloading = true
        stopping = false
        busy = true
        message = "Reading the Dukascopy calendar…"
        // The trailing months are still growing on the provider: re-fetch them
        // instead of honouring the "already saved" skip on a moving file.
        val today = java.time.YearMonth.now(java.time.ZoneOffset.UTC)
        val fresh = DukascopyDownload().also { client = it }
        try {
            // The catalog reaches back to 2003, so "download the whole archive" would
            // be hundreds of months of history nobody asked for.
            // An impossible range is a typo to correct; "every month is already
            // saved" is success. Both used to report the typo message, so pressing
            // Download a second time claimed the dates were wrong.
            if (from == null || to < from) {
                message = "Pick a start date on or before the end date."
                return false
            }
            // A date before the instrument's first day is not a typo, it is a
            // month the feed does not have: say which day the series starts
            // instead of sending it and reporting SQLite's or the parser's words.
            val since = DukascopyProtocol.instrument(symbol)?.since
            if (since != null && to.isBefore(since)) {
                message = "Dukascopy's $symbol series starts ${replayDayLabel(since)}; " +
                    "there is nothing to download before that."
                return false
            }
            val first = if (since != null && from.isBefore(since)) since else from
            if (first != from && snapStart) {
                // Snap the field, so the prompt shows the range being downloaded.
                startDate = first.toString()
                message = "Dukascopy's $symbol series starts ${replayDayLabel(first)}; the range starts there."
            }
            val todayUtc = java.time.LocalDate.now(ZoneOffset.UTC)
            val lastComplete = DukascopyProtocol.lastCompleteDay(todayUtc)
            val periods = withContext(Dispatchers.IO) {
                val job = currentCoroutineContext()[Job]
                job?.ensureActive()
                generateSequence(java.time.YearMonth.from(first)) { it.plusMonths(1) }
                    .takeWhile { !it.isAfter(java.time.YearMonth.from(to)) }
                    .map { DukascopyDownload.label(it) }
                    .filterNot { label ->
                        store.downloaded(symbol, label) && !DukascopyProtocol.isRefreshTarget(label, today)
                    }
                    .toList()
            }
            if (periods.isEmpty()) {
                message = "Nothing new: every month of this range is already saved."
                return true
            }
            var imported = 0
            val missing = mutableListOf<String>()
            for ((index, period) in periods.withIndex()) {
                currentCoroutineContext().ensureActive()
                message = "History ${index + 1}/${periods.size} · $period"
                val result = withContext(Dispatchers.IO) {
                    val job = currentCoroutineContext()[Job]
                    fresh.month(symbol, period,
                        alreadyDownloaded = { label ->
                            store.downloaded(symbol, label) && java.time.LocalDate.parse(label).isBefore(lastComplete)
                        },
                        importDay = { label, bars ->
                            store.importDay(symbol, label, bars, progress = { count ->
                                report("Importing $label · $count candles on the phone…")
                            }) { job?.ensureActive() }
                        },
                        report = ::report,
                        checkCancelled = { job?.ensureActive() })
                }
                imported += result.imported
                missing.addAll(result.missing)
                if (result.imported > 0) available = true
            }
            message = when {
                missing.isNotEmpty() -> "Partly downloaded · $imported days; unavailable: ${missing.joinToString(", ")}. Retry later."
                imported == 0 -> "Nothing new: every month of this range is already saved."
                else -> "History ready · $imported days"
            }
            return true
        } catch (e: CancellationException) {
            message = "Download stopped; completed periods are kept."
            throw e
        } catch (e: Exception) {
            message = if (stopping) "Download stopped; completed periods are kept."
            else if (e is java.net.SocketTimeoutException || e is DukascopyDownload.CancellationSignal)
                "Dukascopy stopped responding. Completed days are kept; retry to resume."
            else "Download failed: ${e.message ?: "network error"}. Completed periods are kept."
            return false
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
                stopping = false
                busy = false
            }
        }
    }

    /** Close the in-flight socket immediately; keep controls guarded until cleanup finishes. */
    fun stopDownload() {
        if (!downloading || stopping) return
        stopping = true
        message = "Stopping download; completed periods are kept…"
        client?.cancel()
        downloadJob?.cancel()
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

    /**
     * Clamps both date fields to what the archive can serve.
     *
     * The earliest start still carries its one calendar month of context and the
     * latest is the day before the reserved day; the end date defaults to that
     * latest day and never precedes the start. Both prompts call this once the
     * stored range is known, so neither can offer a session that would fail.
     */
    fun boundChoice() {
        if (firstBarMs <= 0L || lastBarMs <= 0L) {
            // Nothing stored yet, so there is no stored range to clamp to. Seed both
            // fields with the newest day Dukascopy has finished publishing — the same
            // date the dashboard's untouched prompt shows. Without this the fields
            // kept a 2000-01-01 default and one tap on Download asked the provider
            // for every month it has ever published (2003 onward).
            val newest = DukascopyProtocol.lastCompleteDay().toString()
            if (runCatching { LocalDate.parse(startDate) }.getOrNull() == null) startDate = newest
            if (runCatching { LocalDate.parse(endDate) }.getOrNull() == null) endDate = newest
            return
        }
        val zone = ZoneOffset.ofHours(-5)
        val earliest = Instant.ofEpochMilli(
            ReplayClock.earliestStartWithLookback(firstBarMs, ReplayClock.LOOKBACK_MONTHS),
        ).atOffset(zone).toLocalDate()
        val latest = Instant.ofEpochMilli(ReplayClock.maxStartMillis(lastBarMs)).atOffset(zone).toLocalDate()
        if (earliest > latest) return
        val picked = runCatching { LocalDate.parse(startDate) }.getOrNull()
        val bounded = when {
            picked == null || picked < earliest -> earliest
            picked > latest -> latest
            else -> picked
        }
        startDate = bounded.toString()
        val end = runCatching { LocalDate.parse(endDate) }.getOrNull()
        endDate = when {
            end == null || end > latest -> latest.toString()
            end < bounded -> bounded.toString()
            else -> end.toString()
        }
    }

    /**
     * Clamps both dates to the *provider's* lifetime — the archive downloader's window.
     *
     * The Bento prompt offers every day Dukascopy has and [openWithArchive] fetches
     * whatever the chosen range is still missing; bounding the fields by the phone's
     * cache instead trapped a one-year cache in that year, so older or newer history
     * could never be selected. Classic's prompt keeps [boundChoice], which only offers
     * what is already stored.
     */
    fun boundArchive() {
        val earliest = DukascopyProtocol.instrument(symbol)?.since
            ?: firstBarMs.takeIf { it > 0L }?.let { replayDay(it) }
            ?: LocalDate.of(2000, 1, 1)
        val latest = DukascopyProtocol.lastCompleteDay()
        if (earliest > latest) return
        // A fresh prompt opens on the newest start that can be replayed right now:
        // the day before the reserved day, or the newest complete day with no bars.
        val seeded = lastBarMs.takeIf { it > 0L }?.let { replayDay(ReplayClock.maxStartMillis(it)) } ?: latest
        val picked = runCatching { LocalDate.parse(startDate) }.getOrNull()
        val start = when {
            picked == null -> seeded.coerceIn(earliest, latest)
            picked < earliest -> earliest
            picked > latest -> latest
            else -> picked
        }
        startDate = start.toString()
        val end = runCatching { LocalDate.parse(endDate) }.getOrNull()
        endDate = when {
            end == null || end > latest -> latest.toString()
            end < start -> start.toString()
            else -> end.toString()
        }
    }

    /**
     * Opens the replay between the chosen UTC−5 start and the inclusive end date.
     *
     * One calendar month of earlier candles is the context on both surfaces, and
     * the session ends at the chosen day (the reserved day still stays on the live
     * chart when it comes first).
     */
    fun open(scope: CoroutineScope) {
        val zone = ZoneOffset.ofHours(-5)
        val startDay = runCatching { LocalDate.parse(startDate) }.getOrNull()
        val startClock = runCatching { LocalTime.parse(startTime) }.getOrNull()
        val endDay = runCatching { LocalDate.parse(endDate) }.getOrNull()
        if (startDay == null || startClock == null) {
            message = "Choose the start as YYYY-MM-DD and HH:MM."
            return
        }
        if (endDay == null || endDay < startDay) {
            message = "Choose an end date on or after the start, within the available history."
            return
        }
        val start = startDay.atTime(startClock).toInstant(zone).toEpochMilli()
        // The end date is inclusive: the session stops at the end of that UTC−5 day.
        val endExclusive = endDay.plusDays(1).atStartOfDay().toInstant(zone).toEpochMilli()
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
                // The chosen end date and the reserved day both bound the session.
                val ceiling = if (newest > 0L) minOf(ReplayClock.sessionCeiling(newest), endExclusive) else endExclusive
                val first = withContext(Dispatchers.IO) { store.atOrAfter(symbol, start) }
                if (first == null || first.time >= ceiling) {
                    message = "No downloaded bars at or after this start within the chosen end date."
                    return@launch
                }
                // Whatever date the user picks, it must carry its month of history.
                if (oldest > 0L && !ReplayClock.hasPriorCoverage(oldest, first.time, ReplayClock.LOOKBACK_MONTHS)) {
                    message = "That date needs ${ReplayClock.LOOKBACK_MONTHS} month of earlier history. The earliest start " +
                        "with that context is ${dayLabel(ReplayClock.earliestStartWithLookback(oldest, ReplayClock.LOOKBACK_MONTHS))}."
                    return@launch
                }
                startMs = first.time
                val seed = withContext(Dispatchers.IO) {
                    store.range(symbol, startMs - 1, ceiling, ReplayClock.SEED_BARS)
                }
                val freshContext = withContext(Dispatchers.IO) { contextFor(timeframe) }
                candles = seed
                simTail.clear(); simTail.addAll(seed)
                context = freshContext
                // Progress begins at the chosen start; the context is only a lookback.
                sessionStart = startMs
                // The replay stops at the end date, or where the reserved day begins.
                sessionEnd = ceiling
                position = null; trades = emptyList(); pendingGap = false
                openPositionHasGap = false; uncertainCount = 0
                progress = 0f
                active = true
                updateProgress()
                message = "Replay ready · ${freshContext.size} context candles · one $timeframeLabel candle per step."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                message = e.message ?: "Could not open history"
            } finally {
                busy = false
            }
        }
    }

    /**
     * Opens the replay the way the Bento panel does: fetch whatever the chosen range
     * is still missing, then open it.
     *
     * The calendar spans the provider's lifetime, so a date can sit outside the
     * phone's cache. The context month before the start and the chosen range are
     * fetched together, and only then does [open] judge the date — the same order the
     * dashboard's `openReplay` uses. Classic's prompt keeps calling [open], which only
     * ever offers what is already stored.
     */
    fun openWithArchive(scope: CoroutineScope) {
        val zone = ZoneOffset.ofHours(-5)
        val startDay = runCatching { LocalDate.parse(startDate) }.getOrNull()
        val startClock = runCatching { LocalTime.parse(startTime) }.getOrNull()
        val endDay = runCatching { LocalDate.parse(endDate) }.getOrNull()
        if (startDay == null || startClock == null) {
            message = "Choose the start as YYYY-MM-DD and HH:MM."
            return
        }
        if (endDay == null || endDay < startDay) {
            message = "Choose an end date on or after the start, within the available history."
            return
        }
        val start = startDay.atTime(startClock).toInstant(zone).toEpochMilli()
        val contextStart = ReplayClock.lookbackStart(ReplayClock.reservedDayStart(start), ReplayClock.LOOKBACK_MONTHS)
        val since = DukascopyProtocol.instrument(symbol)?.since
        val contextDay = Instant.ofEpochMilli(contextStart).atOffset(zone).toLocalDate()
        val from = if (since != null && contextDay.isBefore(since)) since else contextDay
        // Undispatched: the flags are raised before the first suspension, so a second
        // tap on Open cannot start a second fetch, and a cancelled prompt leaves none set.
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                busy = true
                val oldest = withContext(Dispatchers.IO) { store.first(symbol)?.time } ?: 0L
                val newest = withContext(Dispatchers.IO) { store.last(symbol)?.time } ?: 0L
                val contextMissing = oldest == 0L || oldest > contextStart
                val dateMissing = newest == 0L || start >= ReplayClock.reservedDayStart(newest) ||
                    start < oldest - 4 * ReplayClock.DAY_MS
                if (contextMissing || dateMissing) {
                    // The prompt's Stop button cancels this job, exactly as it cancels
                    // the download button's own.
                    downloadJob = currentCoroutineContext()[Job]
                    if (!downloadRange(from, endDay, snapStart = false)) return@launch
                }
            } catch (e: CancellationException) {
                // A dismissed prompt or a tap on Stop: close the socket at once.
                client?.cancel()
                busy = false
                throw e
            } catch (e: Exception) {
                busy = false
                message = e.message ?: "Could not fetch the missing history"
                return@launch
            }
            open(scope)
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
            // However long the session plays, neither the chosen end date nor the
            // reserved day is ever revealed.
            if (previous.time >= sessionEnd) {
                message = "End of the selected replay period."
                running = false
                return false
            }
            val next = withContext(Dispatchers.IO) { store.next(symbol, previous.time) }
            if (next == null || next.time >= sessionEnd) {
                message = "End of the selected replay period."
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
            // Only real bars after the cursor can introduce a new gap. Older
            // minutes are returned for whole-bucket chart aggregation, not for
            // re-evaluating a position opened after those minutes were revealed.
            val freshReal = chunk.filter { it.time > previous.time }
            val hasGap = next.time - previous.time > ReplayClock.MINUTE_MS ||
                freshReal.zipWithNext().any { (a, b) -> b.time - a.time > ReplayClock.MINUTE_MS }
            val open = position
            if (hasGap && open != null && !allowOpenPositionGap) {
                pendingGap = true
                message = "Gap before the next candle: whether the position survived inside it is unknown."
                running = false
                return false
            }
            // Aggregate only actual M1 records. A synthetic tail can advance
            // the cursor over an unknown interval and conceal the next gap.
            if (hasGap && open != null) openPositionHasGap = true
            pendingGap = false
            val newlyRevealed = freshReal
            var prior = previous
            for (bar in newlyRevealed) {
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
            // Keep older bucket minutes for chart aggregation without replaying
            // them through the simulation or settling the journal a second time.
            for (bar in chunk) {
                if (bar.time > previous.time) break
                val index = simTail.binarySearchBy(bar.time) { it.time }
                if (index < 0) simTail.add(-index - 1, bar)
            }
            simTail.addAll(newlyRevealed); out.addAll(newlyRevealed)
            if (hasGap) message = "Data gap before this candle; no bars were invented."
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
            candles = simTail.toList()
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
                        candles = simTail.toList()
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

    /**
     * Replaces only the stop and target of the open position.
     *
     * The web's `Move levels` button: entry, quantity and fees stay exactly as the
     * trade was opened, so widening a stop can never be applied to bars that were
     * already traded with the old one — the next revealed bar is the first one
     * judged against the new levels.
     */
    fun moveLevels() {
        val open = position ?: return
        position = open.copy(stop = stop.toDoubleOrNull(), target = target.toDoubleOrNull())
        message = "Stop and target updated; entry and fees are unchanged."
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
        contextCache.clear()
        client?.cancel(); client = null
        downloadJob?.cancel(); downloadJob = null
        workScope.cancel()
        playJob?.cancel(); playJob = null
        running = false
        downloading = false
        stopping = false
        busy = false
    }

    /**
     * Calendar lookback, aggregated to [minutes] and capped for the chart.
     *
     * Cached per timeframe and per session: the lookback is a fixed window ending
     * at the chosen start, so it only changes when the session does. The split
     * view asks for one aggregate per pane on every revealed bar; without this the
     * same month of M1 would be re-bucketed in SQLite on each tick.
     */
    private fun contextFor(minutes: Int): List<Candle> {
        if (contextCacheSession != startMs || contextCacheSymbol != symbol) {
            contextCache.clear()
            contextCacheSession = startMs
            contextCacheSymbol = symbol
        }
        contextCache[minutes]?.let { return it }
        val from = ReplayClock.lookbackStart(startMs, ReplayClock.LOOKBACK_MONTHS)
        val until = ReplayClock.bucketStart(startMs, minutes)
        return store.aggregate(symbol, from, until, minutes).also { contextCache[minutes] = it }
    }

    /** Per-timeframe lookback aggregates for the current session (see [contextFor]). */
    private val contextCache = mutableMapOf<Int, List<Candle>>()
    private var contextCacheSession = Long.MIN_VALUE
    private var contextCacheSymbol = ""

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

    /** The UTC−5 calendar day [ms] falls on — the archive's own clock. */
    private fun replayDay(ms: Long): LocalDate =
        Instant.ofEpochMilli(ms).atOffset(ZoneOffset.ofHours(-5)).toLocalDate()

    companion object {
        val STEP_MS = ReplayClock.STEP_MS
        /** Shown in an empty start-date field; the value itself is seeded, never hard-coded. */
        const val DEFAULT_START = "YYYY-MM-DD"
        private val STAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
        private val DAY_STAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd")

        fun money(value: Double): String = String.format(Locale.US, "%.2f", value)
        /** `5 May 2003`, the way a prompt says a series starts. */
        fun replayDayLabel(day: java.time.LocalDate): String =
            day.format(java.time.format.DateTimeFormatter.ofPattern("d MMM yyyy", Locale.US))
        fun formatPrice(value: Double, digits: Int): String =
            String.format(Locale.US, "%.${digits.coerceIn(0, 8)}f", value)
    }
}

/** One row of the prompt's instrument picker — provider catalogue plus local state. */
internal data class ReplayInstrumentOption(
    val code: String,
    val label: String,
    /** True when TradingView does not quote it: the replay is the only chart it has. */
    val replayOnly: Boolean,
    /** True once at least one day of this instrument is stored on the phone. */
    val available: Boolean,
)

/**
 * One replay session per instrument, closed when the screen leaves composition.
 *
 * The state exists for every market, including one Dukascopy does not quote: the
 * prompt's instrument picker is the path to the 60+ instruments the provider
 * publishes, and [ChartReplayState.marketHasSeries] says whether the market's own
 * symbol is one of them. Hiding the entry point instead (the old behaviour) left
 * replay-only instruments unreachable from the phone.
 */
@Composable
internal fun rememberChartReplay(marketSymbol: String): ChartReplayState? {
    val provider = DukascopyProtocol.providerSymbol(marketSymbol)
    val initial = provider ?: DukascopyProtocol.INSTRUMENTS.first().code
    val context = LocalContext.current
    val journal = (context.applicationContext as? PriceAlertApp)?.journal
    val state = remember(initial, context) {
        ChartReplayState(
            initialSymbol = initial,
            store = ReplayStore.instance(context),
            cacheDir = context.cacheDir,
            journal = journal,
            marketHasSeries = provider != null,
        )
    }
    DisposableEffect(state) { onDispose { state.dispose() } }
    LaunchedEffect(state) {
        state.refreshAvailability()
        state.loadInstruments()
    }
    return state
}
