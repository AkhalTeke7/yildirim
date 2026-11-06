package com.pricealert.dossier.backtest

import java.io.File
import java.util.Locale

internal data class HistDataImportResult(val imported: Int, val missing: List<String>)

/**
 * The trailing months are still being appended to by the provider: the "already
 * saved, skip" rule used to freeze the store at the moment of the first download.
 * Months in this window are re-fetched on every download so the archive reaches
 * the newest publication instead of silently going stale. Years are never
 * refresh targets (they are complete), and older months stay skipped.
 */
internal const val TRAILING_REFRESH_MONTHS = 4

/** True for a `YYYYMM` month inside the trailing refresh window. */
internal fun isRefreshTarget(period: String, today: java.time.YearMonth): Boolean {
    if (!period.matches(Regex("\\d{6}"))) return false
    val month = runCatching { java.time.YearMonth.parse(period) }.getOrNull() ?: return false
    return !month.isBefore(today.minusMonths((TRAILING_REFRESH_MONTHS - 1).toLong())) && !month.isAfter(today)
}

/** Retry an unavailable yearly file as twelve monthly units, preserving per-unit transactions. */
internal fun importHistDataPeriod(
    symbol: String,
    period: String,
    cacheDir: File,
    alreadyDownloaded: (String) -> Boolean,
    download: (String, File) -> Unit,
    importArchive: (String, File) -> Unit,
    checkCancelled: () -> Unit,
    pause: () -> Unit = { Thread.sleep(300) },
    progress: (String) -> Unit = {},
): HistDataImportResult {
    require(HistDataProtocol.supported(symbol) && period.matches(Regex("\\d{4}(?:\\d{2})?")))
    var imported = 0
    val missing = mutableListOf<String>()
    fun unit(label: String) {
        checkCancelled()
        if (alreadyDownloaded(label) || (label.length == 6 && alreadyDownloaded(label.take(4)))) {
            progress("Already saved $label; skipping download…")
            return
        }
        progress("Preparing HistData period $label…")
        pause()
        checkCancelled()
        val file = File.createTempFile("histdata-", ".zip", cacheDir)
        try {
            progress("Requesting HistData period $label…")
            download(label, file)
            checkCancelled()
            progress("Importing candles from $label…")
            importArchive(label, file)
            imported++
            progress("Saved HistData period $label.")
        } finally { file.delete() }
    }
    try {
        unit(period)
    } catch (e: java.io.IOException) {
        if (period.length == 6) {
            if (e is HistDataPeriodUnavailable) {
                missing.add(period)
                progress("HistData has no archive for $period.")
            } else throw e
        } else {
            // Large annual archives can time out even when monthly files work.
            // Once in monthly mode, abort on a network/server failure instead of
            // multiplying a provider outage by twelve; saved months are retained.
            if (e !is HistDataPeriodUnavailable && e !is java.net.SocketTimeoutException &&
                (e !is HistDataHttpException || e.code !in setOf(500, 502, 503, 504))) throw e
            progress("Annual archive $period is unavailable; trying the months one by one…")
            for (month in 1..12) {
                val label = period + "%02d".format(Locale.US, month)
                try { unit(label) } catch (_: HistDataPeriodUnavailable) {
                    missing.add(label)
                    progress("HistData has no archive for $label; continuing…")
                }
            }
        }
    }
    return HistDataImportResult(imported, missing)
}
