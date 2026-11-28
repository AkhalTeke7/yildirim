package com.pricealert.dossier.backtest

import com.pricealert.dossier.data.local.Candle
import java.io.IOException
import java.net.SocketTimeoutException
import java.time.LocalDate
import java.time.YearMonth
import java.util.concurrent.Callable
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

/** What one month of downloading produced. */
internal data class DukascopyImportResult(val imported: Int, val missing: List<String>)

/**
 * Downloads Dukascopy M1 day files and hands the decoded candles to the store.
 *
 * One HTTP GET per instrument-day is the whole protocol — no form, no session
 * cookie, no hidden token. A day the provider does not have (weekend, holiday,
 * before the instrument's first day) answers 404 and is simply skipped: it is
 * not an error, and it is never replaced by guessed candles.
 *
 * Waiting, not bandwidth, is what a download costs: a day file is ~20 KB and is
 * served in a few milliseconds, while every request the phone makes waits out a
 * round trip first. One request at a time therefore spent almost all of its time
 * waiting — 22 round trips for a month, ~5 900 for the whole 2003→now archive —
 * which is why a range took minutes and the full archive an hour. Days are now
 * fetched [DEFAULT_PARALLELISM] at a time over a pooled client, and imported in
 * calendar order exactly as before: the same days are asked for once each, a
 * cancel still keeps only completed days, and nothing about the data changes.
 *
 * Cancellation is immediate. A blocking socket read cannot be interrupted by a
 * coroutine, so [cancel] cancels every call in flight — the whole window, not
 * just one read — and the pending reads throw at once instead of waiting out the
 * timeout.
 */
internal class DukascopyDownload(
    private val client: OkHttpClient = defaultClient(),
    private val feed: String = DukascopyProtocol.feed,
    /** How many days of a month/range are fetched at the same time. */
    private val parallelism: Int = DEFAULT_PARALLELISM,
) {
    private val lock = Any()
    private val inFlight = LinkedHashSet<okhttp3.Call>()
    private val fanOut = parallelism.coerceIn(1, MAX_PARALLELISM)
    @Volatile private var cancelled = false

    val isCancelled: Boolean get() = cancelled

    /** Thrown from inside a read when [cancel] was pressed. */
    class CancellationSignal : IOException("Dukascopy download cancelled")

    fun cancel() {
        cancelled = true
        val calls = synchronized(lock) { inFlight.toList().also { inFlight.clear() } }
        calls.forEach { runCatching { it.cancel() } }
    }

    private fun checkpoint() {
        if (cancelled) throw CancellationSignal()
    }

    /**
     * One GET, with the call registered for [cancel] until its body has been read.
     *
     * The call used to be unregistered as soon as the response headers arrived, so
     * Stop could not interrupt the download it was pressed on: the body read
     * carried on for up to the 20 s read timeout and the day was committed anyway.
     */
    private fun <T> get(url: String, consume: (Response) -> T): T {
        checkpoint()
        val request = Request.Builder().url(url).header("User-Agent", USER_AGENT).build()
        val call = client.newCall(request)
        synchronized(lock) {
            if (cancelled) { call.cancel(); throw CancellationSignal() }
            inFlight += call
        }
        try {
            call.execute().use { response ->
                if (response.code == 404 || response.code == 410) throw DayUnavailable(url)
                if (!response.isSuccessful) throw DukascopyHttpException(response.code)
                return consume(response)
            }
        } finally {
            synchronized(lock) { inFlight -= call }
        }
    }

    /** One instrument-day, decoded. Empty when the provider has no file for it. */
    fun day(code: String, day: LocalDate): List<Candle> {
        val instrument = DukascopyProtocol.instrument(code) ?: throw IllegalArgumentException("Unknown instrument $code")
        // Only swap the origin, so a test or a mirror can be pointed at the same path.
        val target = DukascopyProtocol.dayUrl(instrument.code, day).replace(DukascopyProtocol.FEED, feed)
        val payload = retry { get(target) { it.body?.bytes() ?: ByteArray(0) } }
        if (payload.isEmpty()) return emptyList()
        return DukascopyProtocol.decodeDay(payload, instrument, day)
    }

    /** What one day's fetch produced: candles, a day the feed does not have, or a loss. */
    private class Fetched(val candles: List<Candle>?, val failed: Boolean)

    /**
     * Fetches [days] with [fanOut] in flight, then imports them in calendar order.
     *
     * A batch is only started once the previous one has been imported, so the
     * store sees days in ascending order and the bounded window — not the range —
     * decides how much is held in memory: a five-year range never buffers more
     * than [fanOut] decoded days at a time.
     */
    private fun download(
        code: String,
        days: List<LocalDate>,
        announceSkips: Boolean,
        alreadyDownloaded: (String) -> Boolean,
        importDay: (String, List<Candle>) -> Unit,
        report: (String) -> Unit,
        checkCancelled: () -> Unit,
        pause: () -> Unit,
    ): DukascopyImportResult {
        val todo = ArrayList<Pair<LocalDate, String>>(days.size)
        for (day in days) {
            val label = day.toString()
            if (alreadyDownloaded(label)) {
                if (announceSkips) report("Already saved $label; skipping…")
            } else {
                todo += day to label
            }
        }
        if (todo.isEmpty()) return DukascopyImportResult(0, emptyList())

        var imported = 0
        val missing = mutableListOf<String>()
        val pool = Executors.newFixedThreadPool(fanOut) { runnable ->
            Thread(runnable, "dukascopy-fetch").apply { isDaemon = true }
        }
        try {
            for ((batchIndex, batch) in todo.chunked(fanOut).withIndex()) {
                checkCancelled(); checkpoint()
                if (batch.size > 1) {
                    val reached = minOf((batchIndex + 1) * fanOut, todo.size)
                    report(
                        "Downloading ${batch.first().second} → ${batch.last().second} · " +
                            "$reached/${todo.size} days, $fanOut at a time…",
                    )
                }
                pause()
                val futures: List<Future<Fetched>> = batch.map { (day, _) ->
                    pool.submit(Callable { fetchWithin(code, day) })
                }
                for ((slot, entry) in batch.withIndex()) {
                    val label = entry.second
                    checkCancelled(); checkpoint()
                    val fetched = await(futures[slot])
                    if (fetched.failed) {
                        missing.add(label)
                        report("Dukascopy did not serve $label; continuing…")
                        continue
                    }
                    val bars = fetched.candles ?: continue
                    if (bars.isEmpty()) continue
                    importDay(label, bars)
                    imported += 1
                    report("Saved $label · ${bars.size} candles.")
                }
            }
        } finally {
            // Never leaves a fetch thread alive behind a Stop.
            pool.shutdownNow()
        }
        return DukascopyImportResult(imported, missing)
    }

    /** One day, mapped to what the walk needs to know. Cancellation always wins. */
    private fun fetchWithin(code: String, day: LocalDate): Fetched = try {
        Fetched(day(code, day), false)
    } catch (e: DayUnavailable) {
        Fetched(null, false)
    } catch (e: IOException) {
        if (cancelled || e is CancellationSignal) throw e
        Fetched(null, true)
    }

    private fun await(future: Future<Fetched>): Fetched = try {
        future.get()
    } catch (e: ExecutionException) {
        when (val cause = e.cause) {
            is CancellationSignal -> throw cause
            is IOException -> {
                if (cancelled) throw CancellationSignal()
                Fetched(null, true)
            }
            else -> throw cause ?: e
        }
    } catch (e: InterruptedException) {
        throw CancellationSignal()
    }

    /**
     * Downloads every day of [period] (`YYYYMM`), skipping days already stored.
     *
     * [importDay] receives each decoded day exactly once, in calendar order, so the
     * store commits one transaction per day: a cancel keeps every completed day.
     */
    fun month(
        code: String,
        period: String,
        alreadyDownloaded: (String) -> Boolean = { false },
        importDay: (String, List<Candle>) -> Unit,
        report: (String) -> Unit = {},
        checkCancelled: () -> Unit = {},
        pause: () -> Unit = {},
    ): DukascopyImportResult {
        val instrument = DukascopyProtocol.instrument(code) ?: return DukascopyImportResult(0, listOf(period))
        // One parser, one label format: `DukascopyProtocol.monthLabel` writes what
        // `parseMonth` reads, and both are `YYYYMM`.
        val month = DukascopyProtocol.parseMonth(period)
            ?: throw IllegalArgumentException("$period is not a month Dukascopy can serve")
        val days = DukascopyProtocol.daysIn(month.atDay(1)).filter { !it.isBefore(instrument.since) }
        return download(
            code = instrument.code,
            days = days,
            announceSkips = true,
            alreadyDownloaded = alreadyDownloaded,
            importDay = importDay,
            report = report,
            checkCancelled = checkCancelled,
            pause = pause,
        )
    }

    /** A range of days, for the replay prompt's chosen start and end. */
    fun range(
        code: String,
        from: LocalDate,
        to: LocalDate,
        alreadyDownloaded: (String) -> Boolean = { false },
        importDay: (String, List<Candle>) -> Unit,
        report: (String) -> Unit = {},
        checkCancelled: () -> Unit = {},
        pause: () -> Unit = {},
    ): DukascopyImportResult {
        val instrument = DukascopyProtocol.instrument(code) ?: return DukascopyImportResult(0, emptyList())
        val days = generateSequence(maxOf(from, instrument.since)) { it.plusDays(1) }
            .takeWhile { !it.isAfter(to) }
            .filter { it.dayOfWeek.value <= 5 }
            .toList()
        return download(
            code = instrument.code,
            days = days,
            announceSkips = false,
            alreadyDownloaded = alreadyDownloaded,
            importDay = importDay,
            report = report,
            checkCancelled = checkCancelled,
            pause = pause,
        )
    }

    /** Bounded retries: a cancelled download is final and never resurrected. */
    private fun <T> retry(operation: () -> T): T {
        var failure: IOException? = null
        repeat(3) { attempt ->
            checkpoint()
            try {
                return operation()
            } catch (e: IOException) {
                if (cancelled || e is CancellationSignal || e is DayUnavailable) throw e
                val transient = e is SocketTimeoutException || (e is DukascopyHttpException && e.code in setOf(500, 502, 503, 504, 429))
                if (!transient) throw e
                failure = e
                if (attempt < 2) repeat((attempt + 1) * 4) { checkpoint(); Thread.sleep(250) }
            }
        }
        throw failure ?: IllegalStateException("Dukascopy retry failed")
    }

    class DukascopyHttpException(val code: Int) : IOException("Dukascopy returned HTTP $code")
    /** The provider has no file for this instrument-day. Never an error. */
    class DayUnavailable(url: String) : IOException("No Dukascopy file for $url")

    companion object {
        private const val USER_AGENT = "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Safari/537.36"

        /**
         * Days fetched at once.
         *
         * Six keeps a whole window inside the connection pool a phone opens anyway
         * and turns a month's 22 waits into four, while staying far below anything
         * a static file server would call load.
         */
        const val DEFAULT_PARALLELISM = 6

        /** The ceiling: a mistyped number can never turn the archive into a flood. */
        const val MAX_PARALLELISM = 8

        /**
         * One client per download, pooled and sized for [MAX_PARALLELISM].
         *
         * The pool is what makes the window worth having: six requests over one
         * warm connection skip five TLS handshakes per batch. A mirror that speaks
         * HTTP/2 multiplexes them over a single connection instead.
         */
        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .callTimeout(30, TimeUnit.SECONDS)
            .followRedirects(true)
            .retryOnConnectionFailure(true)
            .connectionPool(ConnectionPool(MAX_PARALLELISM * 2, 5, TimeUnit.MINUTES))
            .dispatcher(
                Dispatcher().apply {
                    maxRequests = MAX_PARALLELISM * 4
                    maxRequestsPerHost = MAX_PARALLELISM * 2
                },
            )
            .build()

        /** The first day of [period] as a `LocalDate`, or null when malformed. */
        fun monthStart(period: String): LocalDate? = DukascopyProtocol.parseMonth(period)?.atDay(1)

        fun label(month: YearMonth): String = DukascopyProtocol.monthLabel(month)
    }
}
