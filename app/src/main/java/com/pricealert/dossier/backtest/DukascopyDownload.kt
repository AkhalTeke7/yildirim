package com.pricealert.dossier.backtest

import com.pricealert.dossier.data.local.Candle
import java.io.IOException
import java.net.SocketTimeoutException
import java.time.LocalDate
import java.time.YearMonth
import java.util.concurrent.TimeUnit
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
 * Cancellation is immediate. A blocking socket read cannot be interrupted by a
 * coroutine, so [cancel] cancels the OkHttp call that is in flight and the
 * pending read throws at once instead of waiting out the timeout.
 */
internal class DukascopyDownload(
    private val client: OkHttpClient = defaultClient(),
    private val feed: String = DukascopyProtocol.FEED,
) {
    private val lock = Any()
    private var active: okhttp3.Call? = null
    @Volatile private var cancelled = false

    val isCancelled: Boolean get() = cancelled

    /** Thrown from inside a read when [cancel] was pressed. */
    class CancellationSignal : IOException("Dukascopy download cancelled")

    fun cancel() {
        cancelled = true
        val call = synchronized(lock) { active.also { active = null } }
        runCatching { call?.cancel() }
    }

    private fun checkpoint() {
        if (cancelled) throw CancellationSignal()
    }

    private fun open(url: String): Response {
        checkpoint()
        val request = Request.Builder().url(url).header("User-Agent", USER_AGENT).build()
        val call = client.newCall(request)
        synchronized(lock) {
            if (cancelled) { call.cancel(); throw CancellationSignal() }
            active = call
        }
        try {
            val response = call.execute()
            if (response.code == 404 || response.code == 410) {
                response.close()
                throw DayUnavailable(url)
            }
            if (!response.isSuccessful) {
                response.close()
                throw DukascopyHttpException(response.code)
            }
            return response
        } finally {
            synchronized(lock) { if (active === call) active = null }
        }
    }

    /** One instrument-day, decoded. Empty when the provider has no file for it. */
    fun day(code: String, day: LocalDate): List<Candle> {
        val instrument = DukascopyProtocol.instrument(code) ?: throw IllegalArgumentException("Unknown instrument $code")
        val url = DukascopyProtocol.dayUrl(instrument.code, day)
        // Only swap the origin, so a test or a mirror can be pointed at the same path.
        val target = url.replace(DukascopyProtocol.FEED, feed)
        val payload = retry { open(target).use { it.body?.bytes() ?: ByteArray(0) } }
        if (payload.isEmpty()) return emptyList()
        return DukascopyProtocol.decodeDay(payload, instrument, day)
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
        var imported = 0
        val missing = mutableListOf<String>()
        days.forEachIndexed { index, day ->
            checkCancelled(); checkpoint()
            val label = day.toString()
            if (alreadyDownloaded(label)) {
                report("Already saved $label; skipping…")
                return@forEachIndexed
            }
            report("Downloading $label · ${index + 1}/${days.size} from Dukascopy…")
            pause()
            val bars = try {
                day(instrument.code, day)
            } catch (e: DayUnavailable) {
                // The provider has no file for this day (weekend/holiday/pre-listing).
                return@forEachIndexed
            } catch (e: IOException) {
                if (cancelled || e is CancellationSignal) throw e
                missing.add(label)
                report("Dukascopy did not serve $label; continuing…")
                return@forEachIndexed
            }
            if (bars.isEmpty()) return@forEachIndexed
            checkCancelled()
            importDay(label, bars)
            imported += 1
            report("Saved $label · ${bars.size} candles.")
        }
        return DukascopyImportResult(imported, missing)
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
        var imported = 0
        val missing = mutableListOf<String>()
        val days = generateSequence(maxOf(from, instrument.since)) { it.plusDays(1) }
            .takeWhile { !it.isAfter(to) }
            .filter { it.dayOfWeek.value <= 5 }
            .toList()
        days.forEachIndexed { index, day ->
            checkCancelled(); checkpoint()
            val label = day.toString()
            if (alreadyDownloaded(label)) return@forEachIndexed
            report("Downloading $label · ${index + 1}/${days.size} from Dukascopy…")
            pause()
            val bars = try { day(instrument.code, day) }
            catch (e: DayUnavailable) { return@forEachIndexed }
            catch (e: IOException) {
                if (cancelled || e is CancellationSignal) throw e
                missing.add(label); return@forEachIndexed
            }
            if (bars.isEmpty()) return@forEachIndexed
            checkCancelled()
            importDay(label, bars)
            imported += 1
        }
        return DukascopyImportResult(imported, missing)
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

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .callTimeout(30, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()

        /** The first day of [period] as a `LocalDate`, or null when malformed. */
        fun monthStart(period: String): LocalDate? = DukascopyProtocol.parseMonth(period)?.atDay(1)

        fun label(month: YearMonth): String = DukascopyProtocol.monthLabel(month)
    }
}
