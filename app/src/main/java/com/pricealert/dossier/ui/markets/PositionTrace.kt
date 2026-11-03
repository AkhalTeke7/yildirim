package com.pricealert.dossier.ui.markets

import com.pricealert.dossier.data.local.Candle

/** First inferred entry touch in loaded OHLC bars; intrabar ordering is unknown. */
internal data class PositionTrace(val touchTime: Long, val priceTime: Long, val price: Double)

internal fun positionTrace(candles: List<Candle>, startTime: Long, entry: Double, intervalMs: Long): PositionTrace? {
    val last = candles.lastOrNull() ?: return null
    if (!entry.isFinite() || !last.close.isFinite() || intervalMs <= 0 || startTime.toDouble() >= last.time.toDouble() + intervalMs) return null
    val touch = candles.firstOrNull {
        it.time.toDouble() + intervalMs > startTime.toDouble() && it.high.isFinite() && it.low.isFinite() && it.low <= entry && entry <= it.high
    } ?: return null
    val touchTime = maxOf(startTime, touch.time)
    return PositionTrace(touchTime, maxOf(last.time, touchTime), last.close)
}
