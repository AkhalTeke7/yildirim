package com.pricealert.dossier.ui.markets

import com.pricealert.dossier.data.local.Candle

/**
 * The phone's half of the position clock.
 *
 * These are the browser's cases (`tools/tests/chart-position-trace.mjs`) ported to
 * Kotlin, because both surfaces must answer "was this setup stopped?" identically:
 * the web draws the verdict on the canvas, the phone files it into the journal.
 */
fun main() {
    val bars = listOf(
        Candle(1000, open = 98.0, high = 105.0, low = 95.0, close = 101.0),
        Candle(2000, open = 101.0, high = 98.0, low = 94.0, close = 96.0),
        Candle(3000, open = 96.0, high = 99.0, low = 94.0, close = 97.0),
    )
    fun trace(data: List<Candle>, start: Long, target: Double = 110.0, stop: Double = 90.0, end: Long? = null) =
        positionTrace(data, start, 100.0, target, stop, 1000, end)

    // Activation: nothing before the entry, nothing after the loaded history.
    check(trace(bars, 2000) == null) { "an entry touched by an old candle does not activate" }
    check(trace(bars, 4000) == null) { "a future position does not activate" }
    check(trace(emptyList(), 2000) == null)
    check(trace(bars.drop(1), 1000) == null) { "missing history does not invent an entry" }
    check(positionTrace(bars, 2000, Double.NaN, 110.0, 90.0, 1000) == null)
    check(positionTrace(bars, 2000, 100.0, 110.0, 90.0, 0) == null)

    // Still open, and its R is the live move over the risk.
    val open = trace(bars, 1500)
    check(open == PositionTrace(1500, 3000, 97.0, false, PositionOutcome.OPEN, -0.3)) { "open trace: $open" }

    // ── The box's own clock ────────────────────────────────────────────────
    // A candle whose wick pierces the stop *after* the box closed cannot stop it.
    val late = listOf(
        bars[0], bars[1],
        Candle(3000, open = 96.0, high = 99.0, low = 80.0, close = 85.0),
        Candle(4000, open = 85.0, high = 86.0, low = 80.0, close = 82.0),
    )
    val expired = trace(late, 1500, end = 2600)
    check(expired?.outcome == PositionOutcome.EXPIRED) { "a stop after the right edge is not this trade: $expired" }
    check(expired?.price == 101.0) { "an expired box is marked at the last price it could know: $expired" }
    check(expired?.closed == true) { "the clock decides the trade" }
    check(expired?.priceTime == 2600L)

    // A stop crossed inside the box is a stop, and reads exactly −1.00R.
    val stopBar = Candle(4000, open = 96.0, high = 103.0, low = 89.0, close = 91.0)
    val stopped = trace(bars + stopBar, 1500)
    check(stopped == PositionTrace(1500, 4000, 90.0, true, PositionOutcome.STOP, -1.0)) { "stop: $stopped" }

    // The reported case: stopped inside the box, price then walks to the target.
    // The trade is a stop — a later target cannot rewrite an earlier stop.
    val recovers = bars + stopBar + listOf(
        Candle(5000, open = 91.0, high = 112.0, low = 100.0, close = 111.0),
        Candle(6000, open = 111.0, high = 120.0, low = 111.0, close = 118.0),
    )
    val stoppedThenTarget = trace(recovers, 1500)
    check(stoppedThenTarget?.outcome == PositionOutcome.STOP) { "a later target cannot rewrite an earlier stop" }
    check(stoppedThenTarget?.rMultiple == -1.0)
    check(stoppedThenTarget?.priceTime == 4000L) { "the exit time is the candle that stopped it" }

    // Target first, stop later — a win at the plan's own R.
    val targetBar = Candle(4000, open = 96.0, high = 112.0, low = 101.0, close = 108.0)
    val hit = trace(bars + targetBar + Candle(5000, open = 108.0, high = 120.0, low = 85.0, close = 86.0), 1500)
    check(hit?.outcome == PositionOutcome.TARGET) { "target: $hit" }
    check(hit?.price == 110.0 && hit.rMultiple == 1.0)

    // One candle touching both levels books the risk (OHLC has no intrabar order).
    val ambiguous = trace(bars + Candle(4000, open = 96.0, high = 112.0, low = 89.0, close = 100.0), 1500)
    check(ambiguous?.outcome == PositionOutcome.STOP) { "ambiguous bar books the stop" }
    check(ambiguous?.rMultiple == -1.0)

    // Shorts mirror everything.
    val shortBars = listOf(
        bars[0], bars[1],
        Candle(3000, open = 96.0, high = 101.0, low = 97.0, close = 98.0),
    )
    val shortStop = trace(shortBars + Candle(4000, open = 98.0, high = 111.0, low = 99.0, close = 110.0), 2000, 90.0, 110.0)
    check(shortStop == PositionTrace(3000, 4000, 110.0, true, PositionOutcome.STOP, -1.0)) { "short stop: $shortStop" }
    val shortTarget = trace(shortBars + Candle(4000, open = 98.0, high = 101.0, low = 89.0, close = 90.0), 2000, 90.0, 110.0)
    check(shortTarget?.outcome == PositionOutcome.TARGET) { "short target: $shortTarget" }
    check(shortTarget?.rMultiple == 1.0)

    // ── The edge candle is read for its open only ──────────────────────────
    // Its wick dips through the stop, after the box had already closed above it.
    val straddle = trace(bars.dropLast(1) + Candle(3000, open = 99.0, high = 103.0, low = 80.0, close = 101.0), 1500, end = 3500)
    check(straddle?.outcome != PositionOutcome.STOP) { "a wick after the right edge is not a stop: $straddle" }
    check(straddle?.price == 99.0) { "the box is marked at the last price it could know" }

    // Its close cannot claim the target either — that close happens after the end.
    val closeAfterEnd = trace(bars.dropLast(1) + Candle(3000, open = 100.0, high = 111.0, low = 99.0, close = 110.5), 1500, end = 3500)
    check(closeAfterEnd?.outcome == PositionOutcome.EXPIRED) { "a close after the right edge is not a fill: $closeAfterEnd" }

    // A completed candle that reaches the target before the end does count.
    val reachedInside = trace(
        bars.dropLast(1) + Candle(3000, open = 96.0, high = 111.0, low = 99.0, close = 108.0) +
            Candle(4000, open = 108.0, high = 112.0, low = 107.0, close = 109.0),
        1500,
    )
    check(reachedInside?.outcome == PositionOutcome.TARGET && reachedInside.rMultiple == 1.0) { "in-window target: $reachedInside" }

    // A box that ends inside the loaded history but before any fill has no trade.
    check(trace(bars.dropLast(1) + Candle(3000, open = 96.0, high = 99.0, low = 94.0, close = 97.0), 1500, end = 2500) == null)

    // A box that has not closed yet is still running.
    val running = trace(bars, 1500, end = 99_000)
    check(running?.outcome == PositionOutcome.OPEN && running.closed == false)

    // No open on a synthetic bar: the last close the box could see stands in.
    val noOpen = trace(listOf(bars[0], bars[1], Candle(3000, high = 99.0, low = 94.0, close = 97.0)), 1500, end = 3500)
    check(noOpen != null) { "a synthetic bar still lets the clock decide" }

    println("OK — the phone's position clock: stop/target/expired, R multiples and no hindsight past the right edge")
}
