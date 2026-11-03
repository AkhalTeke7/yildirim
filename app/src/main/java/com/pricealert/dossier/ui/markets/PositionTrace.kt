package com.pricealert.dossier.ui.markets

import com.pricealert.dossier.data.local.Candle

/** Entry/exit inferred from loaded OHLC; intrabar ordering is unavailable. */
internal data class PositionTrace(val touchTime: Long, val priceTime: Long, val price: Double, val closed: Boolean = false)

internal fun positionTrace(candles: List<Candle>, startTime: Long, entry: Double, target: Double, stop: Double, intervalMs: Long): PositionTrace? {
    val last = candles.lastOrNull() ?: return null
    if (!entry.isFinite() || !target.isFinite() || !stop.isFinite() || !last.close.isFinite() || intervalMs <= 0 ||
        !((stop < entry && entry < target) || (target < entry && entry < stop)) ||
        startTime.toDouble() >= last.time.toDouble() + intervalMs) return null
    val long = target > entry
    var touchTime: Long? = null
    for (bar in candles) {
        if (bar.time.toDouble() + intervalMs <= startTime.toDouble() || !bar.high.isFinite() || !bar.low.isFinite() || bar.high < bar.low) continue
        if (touchTime == null) {
            if (bar.low > entry || bar.high < entry) continue
            touchTime = maxOf(startTime, bar.time)
        }
        // If both levels occur in one OHLC bar, the conservative stop wins.
        val stopHit = if (long) bar.low <= stop else bar.high >= stop
        val targetHit = if (long) bar.high >= target else bar.low <= target
        if (stopHit || targetHit) return PositionTrace(touchTime, maxOf(touchTime, bar.time), if (stopHit) stop else target, true)
    }
    return touchTime?.let { PositionTrace(it, maxOf(last.time, it), last.close) }
}
