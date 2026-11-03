package com.pricealert.dossier.backtest

import java.net.SocketTimeoutException

/** Retry only timeouts; invalid files, provider errors and cancellation are not hidden. */
internal fun <T> retryHistDataTimeout(
    checkCancelled: () -> Unit = {},
    pause: (Long) -> Unit = { Thread.sleep(it) },
    operation: () -> T,
): T {
    var failure: SocketTimeoutException? = null
    repeat(3) { attempt ->
        checkCancelled()
        try { return operation() } catch (e: SocketTimeoutException) {
            failure = e
            if (attempt < 2) {
                // Short slices keep cancellation responsive between retry attempts.
                repeat((attempt + 1) * 4) { checkCancelled(); pause(250) }
            }
        }
    }
    throw failure ?: IllegalStateException("Timeout retry failed")
}
