package com.pricealert.dossier.remote

import com.pricealert.dossier.data.local.Candle

/** Explicit replay input must fail closed, never silently use the live feed. */
internal fun replayIndicatorInputError(candles: List<Candle>): String? {
    if (candles.size !in 1..10000) return "Replay requires 1..10000 revealed candles"
    for ((i, bar) in candles.withIndex()) {
        if (bar.time < 0 || listOf(bar.open, bar.high, bar.low, bar.close, bar.volume).any { !it.isFinite() } ||
            bar.high < maxOf(bar.open, bar.close) || bar.low > minOf(bar.open, bar.close) ||
            bar.low > bar.high || bar.volume < 0 || (i > 0 && bar.time <= candles[i - 1].time)) {
            return "Invalid or unordered replay candle at $i"
        }
    }
    return null
}
