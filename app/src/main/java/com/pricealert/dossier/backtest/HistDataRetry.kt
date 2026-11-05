package com.pricealert.dossier.backtest

import java.net.SocketTimeoutException
import java.io.IOException

/** Temporary HTTP responses are retried like the upstream HistData client. */
internal class HistDataHttpException(val code: Int) : IOException("HistData returned HTTP $code")
internal class HistDataPeriodUnavailable(message: String) : IOException(message)

/** Bounded retries; invalid data, cancellation and non-transient HTTP errors are not hidden. */
internal fun <T> retryHistDataTimeout(
    checkCancelled: () -> Unit = {},
    pause: (Long) -> Unit = { Thread.sleep(it) },
    operation: () -> T,
): T {
    var failure: IOException? = null
    repeat(3) { attempt ->
        checkCancelled()
        try { return operation() } catch (e: IOException) {
            // A cancelled download is final: retrying would resurrect it after the
            // user already asked it to stop.
            if (e is HistDataDownload.CancellationSignal) throw e
            if (e !is SocketTimeoutException && (e !is HistDataHttpException || e.code !in setOf(500, 502, 503, 504))) throw e
            failure = e
            if (attempt < 2) {
                repeat((attempt + 1) * 4) { checkCancelled(); pause(250) }
            }
        }
    }
    throw failure ?: IllegalStateException("HistData retry failed")
}
