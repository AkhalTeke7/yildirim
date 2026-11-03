package com.pricealert.dossier.ui.markets

import java.util.Locale

/** Time to the nominal end of the current bar; stale/future bars have no clock. */
internal fun candleCountdown(startTime: Long, intervalMs: Long, now: Long): String? {
    if (intervalMs <= 0L || now < startTime) return null
    val elapsed = now - startTime
    if (elapsed < 0L || elapsed >= intervalMs) return null
    val remaining = intervalMs - elapsed
    val seconds = remaining / 1000L + if (remaining % 1000L != 0L) 1L else 0L
    val hours = seconds / 3600L
    val minutes = (seconds % 3600L) / 60L
    return if (hours > 0) String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds % 60L)
        else String.format(Locale.US, "%02d:%02d", minutes, seconds % 60L)
}
