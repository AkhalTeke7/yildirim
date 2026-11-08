package com.pricealert.dossier.ui.markets

import com.pricealert.dossier.data.local.Candle
import kotlin.math.abs

/**
 * How a position tool ended inside its own time window.
 *
 * [STOP] and [TARGET] are closed trades; [EXPIRED] means the box's clock ran out
 * with neither level reached, and the trade is marked at the closing price;
 * [OPEN] means the box (or the loaded history) has not ended it yet. [closed] is
 * true for the first three — the box decided the trade — and only an [OPEN] trace
 * still follows the live price.
 */
internal enum class PositionOutcome { OPEN, STOP, TARGET, EXPIRED }

/**
 * Entry / exit inferred from loaded OHLC, measured between `startTime` (the entry
 * line) and `endTime` (the box's right edge).
 *
 * [price] is the level that ended the trade, or the mark when it expired; [rMultiple]
 * is that move in units of the risk (`|entry − stop|`), so a stop is always −1R.
 */
internal data class PositionTrace(
    val touchTime: Long,
    val priceTime: Long,
    val price: Double,
    val closed: Boolean = false,
    val outcome: PositionOutcome = if (closed) PositionOutcome.TARGET else PositionOutcome.OPEN,
    val rMultiple: Double? = null,
)

/**
 * Follows a position box through its own clock.
 *
 * A position tool is a trade with a start (`t1`) and an end (`t2`): the price at
 * `t2` is what the box is marked at, and a level crossed *after* the right edge
 * never stopped a trade that had already been closed. The rules are the browser's
 * `positionTrace` word for word, because the two surfaces must agree on whether a
 * setup was stopped:
 *
 *  - nothing before [startTime] or after [endTime] can act on the trade;
 *  - the entry fills on the first candle whose range contains it, at `max(start, bar.time)`;
 *  - inside the window a stop / target touch closes the trade; when one candle
 *    reaches both, the stop is assumed first (OHLC has no intrabar order);
 *  - the candle straddling the right edge is read for its **open** only — the one
 *    price inside it the box could know before it closed; its own wick and close
 *    happen later and cannot decide the trade;
 *  - an unclosed window past the loaded history stays [PositionOutcome.OPEN].
 *
 * @return null when the entry is never touched inside the window: a box that was
 *         never filled has no trade to describe.
 */
internal fun positionTrace(
    candles: List<Candle>,
    startTime: Long,
    entry: Double,
    target: Double,
    stop: Double,
    intervalMs: Long,
    endTime: Long? = null,
): PositionTrace? {
    val last = candles.lastOrNull() ?: return null
    if (!entry.isFinite() || !target.isFinite() || !stop.isFinite() || !last.close.isFinite() || intervalMs <= 0 ||
        !((stop < entry && entry < target) || (target < entry && entry < stop)) ||
        startTime.toDouble() >= last.time.toDouble() + intervalMs) return null
    val limit = last.time + intervalMs
    // A zero-width or reversed box has no clock: read it as open ended rather
    // than claiming the trade ended before it started.
    val windowEnd = endTime?.takeIf { it > startTime }
    val long = target > entry
    val risk = abs(entry - stop)
    fun rOf(price: Double): Double? =
        if (risk > 0.0 && price.isFinite()) (price - entry) * (if (long) 1 else -1) / risk else null

    var touchTime: Long? = null
    var markPrice: Double? = null
    var sawBar = false

    for (bar in candles) {
        if (bar.time.toDouble() + intervalMs <= startTime.toDouble()) continue
        if (windowEnd != null && bar.time >= windowEnd) break
        if (!bar.high.isFinite() || !bar.low.isFinite() || bar.high < bar.low || !bar.close.isFinite()) continue
        sawBar = true
        // The candle holding the right edge is *not* fully inside the window: only
        // its open is a price the box could have known before it closed. Using its
        // close would let a move that happened after the box ended decide the
        // trade — the hindsight this whole function exists to refuse.
        val straddlesEnd = windowEnd != null && bar.time + intervalMs > windowEnd
        // Without an open (synthetic bars), the last close the box could see stands in.
        markPrice = if (straddlesEnd) bar.open.takeIf { it.isFinite() } ?: markPrice else bar.close
        if (touchTime == null) {
            if (bar.low > entry || bar.high < entry) continue
            touchTime = maxOf(startTime, bar.time)
        }
        if (straddlesEnd) break
        // If both levels occur in one OHLC bar, the conservative stop wins.
        val stopHit = if (long) bar.low <= stop else bar.high >= stop
        val targetHit = if (long) bar.high >= target else bar.low <= target
        if (stopHit || targetHit) {
            val price = if (stopHit) stop else target
            return PositionTrace(
                touchTime = touchTime,
                priceTime = maxOf(touchTime, bar.time),
                price = price,
                closed = true,
                outcome = if (stopHit) PositionOutcome.STOP else PositionOutcome.TARGET,
                rMultiple = rOf(price),
            )
        }
    }

    val touched = touchTime ?: return null
    if (!sawBar) return null

    // The clock ran out inside the loaded history: mark the trade at the price
    // the box ends on — the same number the chart shows at its right edge.
    val mark = markPrice
    if (windowEnd != null && windowEnd <= limit && mark != null) {
        val stopped = if (long) mark <= stop else mark >= stop
        val reached = if (long) mark >= target else mark <= target
        if (stopped || reached) {
            val price = if (stopped) stop else target
            return PositionTrace(
                touchTime = touched,
                priceTime = windowEnd,
                price = price,
                closed = true,
                outcome = if (stopped) PositionOutcome.STOP else PositionOutcome.TARGET,
                rMultiple = rOf(price),
            )
        }
        // The clock decided this trade even though no level was reached: it is a
        // closed box marked at its right edge, not a running one.
        return PositionTrace(touched, windowEnd, mark, closed = true, outcome = PositionOutcome.EXPIRED, rMultiple = rOf(mark))
    }

    return PositionTrace(touched, maxOf(last.time, touched), last.close, closed = false, outcome = PositionOutcome.OPEN, rMultiple = rOf(last.close))
}
