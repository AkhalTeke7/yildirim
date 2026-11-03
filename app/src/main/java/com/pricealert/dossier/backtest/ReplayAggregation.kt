package com.pricealert.dossier.backtest

import com.pricealert.dossier.data.local.Candle

/** Only aggregates supplied, already revealed M1 bars. The last bucket may be partial. */
internal fun aggregateRevealed(bars: List<Candle>, minutes: Int): List<Candle> {
    require(minutes in setOf(1, 3, 5, 15, 30, 60, 240))
    if (minutes == 1) return bars
    val duration = minutes * 60_000L
    val offset = 5 * 60 * 60_000L // HistData fixed UTC−5, without DST
    val out = ArrayList<Candle>()
    for (bar in bars) {
        val bucket = Math.floorDiv(bar.time - offset, duration) * duration + offset
        val prev = out.lastOrNull()
        if (prev == null || prev.time != bucket) {
            require(prev == null || bucket > prev.time) { "Replay bars must be ordered" }
            out.add(Candle(bucket, bar.open, bar.high, bar.low, bar.close, bar.volume))
        } else {
            out[out.lastIndex] = Candle(bucket, prev.open, maxOf(prev.high, bar.high), minOf(prev.low, bar.low), bar.close, prev.volume + bar.volume)
        }
    }
    return out
}
