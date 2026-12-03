package com.pricealert.dossier.ui.markets

import com.pricealert.dossier.data.local.Candle
import java.util.Locale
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
 *  - the candle straddling the right edge is read for its **open** and for its
 *    **stop** — the open is the one price inside it the box could know before it
 *    closed, and a stop is a resting order that fills the moment price touches
 *    it, so a wick through the stop inside that candle still stopped the
 *    position; its target and its close happen later and cannot decide the trade;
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
        // The candle holding the right edge is *not* fully inside the window: its
        // close is a price the box could not have known before it closed, and a
        // target reached inside it would let a move after the box ended decide the
        // trade — the hindsight this whole function exists to refuse. The stop is
        // the one exception: it is a resting order, not a later decision, so a
        // wick through it inside this candle still stopped the position.
        val straddlesEnd = windowEnd != null && bar.time + intervalMs > windowEnd
        // Without an open (synthetic bars), the last close the box could see stands in.
        markPrice = if (straddlesEnd) bar.open.takeIf { it.isFinite() } ?: markPrice else bar.close
        if (touchTime == null) {
            if (bar.low > entry || bar.high < entry) {
                if (straddlesEnd) break
                continue
            }
            touchTime = maxOf(startTime, bar.time)
        }
        // If both levels occur in one OHLC bar, the conservative stop wins.
        val stopHit = if (long) bar.low <= stop else bar.high >= stop
        val targetHit = !straddlesEnd && (if (long) bar.high >= target else bar.low <= target)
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

/**
 * The bar length a position's clock has to read, in milliseconds.
 *
 * The capture records its timeframe in whole minutes, and whole minutes cannot
 * describe a sub-minute chart: `ReplayClock.minutesForInterval` resolves the
 * seconds chips (`1S` / `5S` / `10S`) to `1`. A 5S box was therefore measured
 * with a one-minute bar, so every candle in its last 55 seconds counted as the
 * one straddling the right edge and was read for its open only — the chart
 * itself parses the real bar length and printed the stop, while the journal
 * filed the same trade as still open, or closed at a mark. The label is read
 * first (it is the text `PriceChart` parses), then the recorded minutes, then
 * the gap between the newest candles.
 *
 * @return `0` when no bar length is knowable; [positionTrace] then has no clock
 *         and answers null instead of guessing one.
 */
internal fun positionBarIntervalMs(timeframeLabel: String?, timeframeMinutes: Int, candles: List<Candle>): Long {
    barIntervalMsOfLabel(timeframeLabel)?.let { return it }
    if (timeframeMinutes > 0) return timeframeMinutes * 60_000L
    if (candles.size >= 2) {
        val gap = candles[candles.size - 1].time - candles[candles.size - 2].time
        if (gap > 0) return gap
    }
    return 0L
}

/**
 * The bar length a timeframe label names: `5S`, `15M`, `M5 REPLAY`, `1H`, `1D`,
 * or a bare `5` (the wire value of a minutes chip). Null when it names none.
 */
internal fun barIntervalMsOfLabel(label: String?): Long? {
    val head = label?.trim()?.split(Regex("\\s+"))?.firstOrNull()?.uppercase(Locale.US)
        ?.takeIf { it.isNotEmpty() } ?: return null
    fun units(pattern: String, unitMs: Long): Long? =
        Regex(pattern).matchEntire(head)?.groupValues?.get(1)?.toLongOrNull()
            ?.takeIf { it > 0 }?.let { it * unitMs }
    return units("^(\\d+)S$", 1_000L)
        ?: units("^(\\d+)M$", 60_000L)
        ?: units("^M(\\d+)$", 60_000L)
        ?: units("^(\\d+)H$", 3_600_000L)
        ?: units("^(\\d+)D$", 86_400_000L)
        ?: units("^(\\d+)$", 60_000L)
}
