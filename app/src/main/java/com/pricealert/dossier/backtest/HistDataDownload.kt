package com.pricealert.dossier.backtest

import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.LocalDate
import java.util.Locale
import java.util.zip.ZipException
import java.util.zip.ZipFile

/**
 * On-device implementation of histdata-fetcher's public ASCII M1 download flow.
 *
 * Cancellation is *immediate*: a blocking socket read cannot be interrupted by a
 * coroutine, so [cancel] closes the connection that is currently in flight and
 * the pending `read` throws at once. Without that, a cancel could sit behind a
 * whole 45 s read timeout — the phone looked frozen and every button stayed
 * disabled while nothing appeared to happen.
 */
internal class HistDataDownload(private val origin: String = "https://www.histdata.com") {
    private val userAgent = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Safari/537.36"

    /** The connection a read may be blocked on right now; closed by [cancel]. */
    private val lock = Any()
    private var active: HttpURLConnection? = null
    @Volatile private var cancelled = false

    /** True once [cancel] ran, so the next checkpoint fails fast instead of hanging. */
    val isCancelled: Boolean get() = cancelled

    /**
     * Aborts the download in progress. Safe from any thread and idempotent: the
     * socket is closed, which unblocks the reading thread immediately.
     */
    fun cancel() {
        cancelled = true
        val open = synchronized(lock) { active.also { active = null } }
        runCatching { open?.disconnect() }
    }

    private fun attach(c: HttpURLConnection): HttpURLConnection {
        synchronized(lock) {
            if (cancelled) { runCatching { c.disconnect() }; throw CancellationSignal() }
            active = c
        }
        return c
    }

    private fun release(c: HttpURLConnection?) {
        if (c == null) return
        synchronized(lock) { if (active === c) active = null }
    }

    /** Thrown from inside a socket callback when [cancel] was pressed. */
    class CancellationSignal : java.io.IOException("HistData download cancelled")

    private fun connection(url: String): HttpURLConnection = (URL(url).openConnection() as HttpURLConnection).apply {
        instanceFollowRedirects = false
        connectTimeout = 15_000
        // Short enough that a cancel is never hidden behind a long silence, long
        // enough that a slow archive stream (which resets this per read) is fine.
        readTimeout = 10_000
        setRequestProperty("User-Agent", userAgent)
    }

    /** Like requests, follow redirects, but never send a form/token to another origin. */
    private fun open(url: String, body: ByteArray? = null, referer: String? = null): HttpURLConnection {
        val base = URL(origin)
        var target = URL(url)
        var post = body
        repeat(6) { hop ->
            require(target.protocol == base.protocol && target.host.equals(base.host, true) && target.port == base.port) { "HistData redirected to a different origin" }
            if (cancelled) throw CancellationSignal()
            val c = attach(connection(target.toString()))
            try {
                if (post != null) {
                    c.requestMethod = "POST"; c.doOutput = true
                    c.setRequestProperty("Referer", referer)
                    c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
                    c.setFixedLengthStreamingMode(post!!.size)
                    c.outputStream.use { it.write(post) }
                }
                val status = c.responseCode
                if (status in listOf(301, 302, 303, 307, 308)) {
                    val location = c.getHeaderField("Location") ?: throw HistDataHttpException(status)
                    require(hop < 5) { "Too many HistData redirects" }
                    target = URL(target, location)
                    if (status == 301 || status == 302 || status == 303) post = null
                    c.disconnect()
                } else {
                    if (status == 404 || status == 410) throw HistDataPeriodUnavailable("HistData period not available (HTTP $status)")
                    if (status != 200) throw HistDataHttpException(status)
                    // Kept attached: the caller streams this body and the cancel
                    // button must be able to close it mid-read.
                    return c
                }
            } catch (e: Exception) { release(c); c.disconnect(); if (cancelled) throw CancellationSignal(); throw e }
        }
        error("Too many HistData redirects")
    }

    private fun page(url: String, checkCancelled: () -> Unit): String {
        checkCancelled()
        val c = open(url)
        try {
            return c.inputStream.use { input ->
                val out = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                while (true) {
                    checkCancelled()
                    val n = input.read(buffer)
                    if (n < 0) break
                    require(out.size() + n <= 2_000_000) { "HistData page is too large" }
                    out.write(buffer, 0, n)
                }
                out.toString("UTF-8")
            }
        } catch (e: Exception) {
            // A closed socket is what cancel() looks like from in here.
            if (cancelled) throw CancellationSignal()
            throw e
        } finally { release(c); c.disconnect() }
    }

    fun availablePeriods(
        symbol: String,
        progress: (String) -> Unit = {},
        checkCancelled: () -> Unit = {},
    ): List<String> {
        require(HistDataProtocol.supported(symbol))
        if (cancelled) throw CancellationSignal()
        return retryHistDataTimeout(checkCancelled) {
            progress("Contacting HistData catalog…")
            val html = page("$origin/download-free-forex-data/?/ascii/1-minute-bar-quotes", checkCancelled)
            try {
                progress("Reading HistData availability for $symbol…")
                HistDataProtocol.plannedPeriods(HistDataProtocol.catalogStart(html, symbol), LocalDate.now(java.time.ZoneOffset.UTC))
            } catch (catalogError: IllegalArgumentException) {
                // Keep the previous per-symbol index as a compatibility fallback
                // if the catalog markup changes. Do not fall back on network errors.
                progress("Catalog format changed; checking the $symbol history index…")
                val index = page("$origin/download-free-forex-historical-data/?/ascii/1-minute-bar-quotes/${symbol.lowercase(Locale.US)}", checkCancelled)
                try { HistDataProtocol.periods(index, symbol) }
                catch (_: IllegalArgumentException) { throw catalogError }
            }
        }
    }

    fun download(
        symbol: String,
        period: String,
        destination: File,
        progress: (String) -> Unit = {},
        checkCancelled: () -> Unit,
    ) {
        try { retryHistDataTimeout(checkCancelled) { downloadOnce(symbol, period, destination, progress, checkCancelled) } }
        catch (e: Exception) { destination.delete(); throw e }
    }

    private fun downloadOnce(
        symbol: String,
        period: String,
        destination: File,
        progress: (String) -> Unit,
        checkCancelled: () -> Unit,
    ) {
        require(HistDataProtocol.supported(symbol) && period.matches(Regex("\\d{4}(?:\\d{2})?")))
        val suffix = if (period.length == 4) period else "${period.take(4)}/${period.takeLast(2).toInt()}"
        val url = "$origin/download-free-forex-historical-data/?/ascii/1-minute-bar-quotes/${symbol.lowercase(Locale.US)}/$suffix"
        progress("Loading the HistData download form for $period…")
        checkCancelled()
        val fields = HistDataProtocol.downloadFields(page(url, checkCancelled), symbol, period)
        val body = fields.entries.joinToString("&") { (k, v) -> "${URLEncoder.encode(k, "UTF-8")}=${URLEncoder.encode(v, "UTF-8")}" }.toByteArray(Charsets.UTF_8)
        progress("Requesting the $period archive from HistData…")
        val c = open("$origin/get.php", body, url)
        try {
            val expected = c.getHeaderField("Content-Length")?.toLongOrNull()?.takeIf { it >= 0L }
            c.inputStream.use { input -> destination.outputStream().buffered().use { output ->
                val buffer = ByteArray(16_384)
                var total = 0L
                var lastReportBytes = 0L
                var lastReportAt = System.nanoTime()
                progress("Receiving the $period archive…")
                while (true) {
                    checkCancelled()
                    val n = input.read(buffer)
                    if (n < 0) break
                    total += n
                    require(total <= 50_000_000) { "HistData archive is too large" }
                    output.write(buffer, 0, n)
                    val now = System.nanoTime()
                    if (total - lastReportBytes >= 256 * 1024 || now - lastReportAt >= 1_000_000_000L) {
                        progress("Receiving $period · ${formatBytes(total)}${expected?.let { " / ${formatBytes(it)}" }.orEmpty()}")
                        lastReportBytes = total
                        lastReportAt = now
                    }
                }
                checkCancelled()
                if (total == 0L) throw HistDataPeriodUnavailable("HistData has no archive for $period")
                progress("Validating the $period archive (${formatBytes(total)})…")
            } }
            try {
                ZipFile(destination).use { zip -> if (!zip.entries().hasMoreElements()) throw HistDataPeriodUnavailable("HistData returned an empty ZIP for $period") }
            } catch (_: ZipException) { throw HistDataPeriodUnavailable("HistData did not return a valid ZIP for $period") }
        } catch (e: Exception) {
            if (cancelled) throw CancellationSignal()
            throw e
        } finally { release(c); c.disconnect() }
    }

    private fun formatBytes(bytes: Long): String = if (bytes < 1024 * 1024) {
        "${bytes / 1024} KB"
    } else {
        String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
    }
}
