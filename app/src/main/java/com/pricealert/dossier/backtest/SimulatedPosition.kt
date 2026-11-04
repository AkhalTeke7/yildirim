package com.pricealert.dossier.backtest

import com.pricealert.dossier.data.local.Candle

/** Pure bar-based simulation primitives. They are not connected to the live feed or orders. */
internal enum class SimSide { LONG, SHORT }
internal enum class ExitReason { STOP, TARGET, MANUAL }

/** Prices are bid for every bar; spread and fees must be chosen by the user, in quote currency. */
internal data class SimCosts(val spread: Double, val feePerSide: Double) {
    init { require(spread.isFinite() && spread >= 0 && feePerSide.isFinite() && feePerSide >= 0) }
}

internal data class SimPosition(
    val side: SimSide, val quantity: Double, val entry: Double,
    val stop: Double?, val target: Double?, val costs: SimCosts,
    val openedTime: Long, val lastProcessedTime: Long,
)

internal data class SimTrade(
    val position: SimPosition, val exitPrice: Double, val exitTime: Long,
    val reason: ExitReason, val grossQuote: Double, val netQuote: Double,
)

internal sealed interface SimStep {
    data class Open(val position: SimPosition) : SimStep
    data class Closed(val trade: SimTrade) : SimStep
}

/** Open at the close of an already revealed bar; no fill is evaluated on that same bar. */
internal fun openSimPosition(
    side: SimSide, bidClose: Double, closedBarTime: Long, quantity: Double,
    stop: Double?, target: Double?, costs: SimCosts,
): SimPosition {
    require(bidClose.isFinite() && bidClose > 0 && quantity.isFinite() && quantity > 0)
    val entry = bidClose + if (side == SimSide.LONG) costs.spread else 0.0
    require(entry.isFinite() && entry > 0)
    // Stops must not already be triggered by the current executable bid/ask.
    val exitQuote = bidClose + if (side == SimSide.SHORT) costs.spread else 0.0
    require(exitQuote.isFinite())
    require(stop == null || (stop.isFinite() && stop > 0 && if (side == SimSide.LONG) stop < exitQuote else stop > exitQuote))
    require(target == null || (target.isFinite() && target > 0 && if (side == SimSide.LONG) target > entry else target < entry))
    return SimPosition(side, quantity, entry, stop, target, costs, closedBarTime, closedBarTime)
}

/**
 * Advances only one closed, strictly later candle. Gaps execute at its open; if both
 * levels are crossed inside one bar their order is unknowable, so stop wins.
 */
internal fun advanceSimPosition(position: SimPosition, bar: Candle): SimStep {
    require(bar.time > position.lastProcessedTime)
    require(listOf(bar.open, bar.high, bar.low, bar.close).all { it.isFinite() && it > 0 })
    require(bar.high >= maxOf(bar.open, bar.close) && bar.low <= minOf(bar.open, bar.close) && bar.high >= bar.low)
    val shift = if (position.side == SimSide.SHORT) position.costs.spread else 0.0
    val o = bar.open + shift; val h = bar.high + shift; val l = bar.low + shift
    require(o.isFinite() && h.isFinite() && l.isFinite())
    val stop = position.stop
    val target = position.target
    val long = position.side == SimSide.LONG
    // Opening gaps happen before any subsequent intrabar touches.
    if (stop != null && if (long) o <= stop else o >= stop) return closed(position, o, bar.time, ExitReason.STOP)
    if (target != null && if (long) o >= target else o <= target) return closed(position, o, bar.time, ExitReason.TARGET)
    if (stop != null && if (long) l <= stop else h >= stop) return closed(position, stop, bar.time, ExitReason.STOP)
    if (target != null && if (long) h >= target else l <= target) return closed(position, target, bar.time, ExitReason.TARGET)
    return SimStep.Open(position.copy(lastProcessedTime = bar.time))
}

/** Manual exit at a revealed bid close; short exits pay the configured spread. */
internal fun closeSimPosition(position: SimPosition, bidClose: Double, closedBarTime: Long): SimStep.Closed {
    // The caller must process every intervening candle before a manual exit.
    require(closedBarTime == position.lastProcessedTime && bidClose.isFinite() && bidClose > 0)
    val price = bidClose + if (position.side == SimSide.SHORT) position.costs.spread else 0.0
    require(price.isFinite())
    return closed(position, price, closedBarTime, ExitReason.MANUAL)
}

private fun closed(p: SimPosition, price: Double, time: Long, reason: ExitReason): SimStep.Closed {
    val delta = if (p.side == SimSide.LONG) price - p.entry else p.entry - price
    val gross = delta * p.quantity
    val net = gross - 2 * p.costs.feePerSide
    require(gross.isFinite() && net.isFinite())
    return SimStep.Closed(SimTrade(p, price, time, reason, gross, net))
}
