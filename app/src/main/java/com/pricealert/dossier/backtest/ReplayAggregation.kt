package com.pricealert.dossier.backtest

import com.pricealert.dossier.data.local.Candle

/** Only aggregates supplied, already revealed M1 bars. The last bucket may be partial. */
internal fun aggregateRevealed(bars: List<Candle>, minutes: Int): List<Candle> {
    require(minutes in ReplayClock.SUPPORTED_MINUTES) { "Unsupported replay timeframe" }
    if (minutes == 1) return bars
    val duration = ReplayClock.duration(minutes)
    val out = ArrayList<Candle>()
    for (bar in bars) {
        val bucket = ReplayClock.bucketStart(bar.time, minutes)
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

/**
 * Joins two already-aggregated, ordered candle lists. The first bucket of a new
 * M1 chunk can still belong to the previous chart candle, so it is merged rather
 * than drawn twice.
 */
internal fun mergeAggregated(left: List<Candle>, right: List<Candle>): List<Candle> {
    if (left.isEmpty()) return right
    if (right.isEmpty()) return left
    val out = left.toMutableList()
    val last = out.last()
    val first = right.first()
    if (last.time == first.time) {
        out[out.lastIndex] = Candle(
            last.time,
            last.open,
            maxOf(last.high, first.high),
            minOf(last.low, first.low),
            first.close,
            last.volume + first.volume,
        )
        out.addAll(right.drop(1))
    } else {
        require(last.time < first.time) { "Replay candles must be ordered" }
        out.addAll(right)
    }
    return out
}

/** The chart sees the preloaded context plus only the M1 bars revealed so far. */
internal fun replayChartCandles(context: List<Candle>, revealed: List<Candle>, minutes: Int): List<Candle> =
    mergeAggregated(context, aggregateRevealed(revealed, minutes))
