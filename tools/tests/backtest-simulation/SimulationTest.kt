package com.pricealert.dossier.backtest

import com.pricealert.dossier.data.local.Candle
import kotlin.math.abs

private fun bar(t: Long, o: Double, h: Double, l: Double, c: Double) = Candle(t, o, h, l, c)
private fun near(a: Double, b: Double) = check(abs(a - b) < 0.00000001) { "$a != $b" }
private inline fun fails(f: () -> Unit) { try { f(); error("expected failure") } catch (_: IllegalArgumentException) {} }

fun main() {
    val cost = SimCosts(0.1, 1.0)
    val long = openSimPosition(SimSide.LONG, 100.0, 10L, 10.0, 99.0, 102.0, cost)
    near(long.entry, 100.1)
    fails { advanceSimPosition(long, bar(10L, 100.0, 100.0, 100.0, 100.0)) }
    val still = advanceSimPosition(long, bar(11L, 100.0, 101.0, 99.5, 100.0)) as SimStep.Open
    fails { advanceSimPosition(still.position, bar(11L, 100.0, 100.0, 100.0, 100.0)) }
    val both = (advanceSimPosition(still.position, bar(12L, 100.0, 103.0, 98.0, 100.0)) as SimStep.Closed).trade
    check(both.reason == ExitReason.STOP); near(both.exitPrice, 99.0); near(both.netQuote, -13.0)
    val gap = (advanceSimPosition(long, bar(11L, 103.0, 103.0, 98.0, 99.0)) as SimStep.Closed).trade
    check(gap.reason == ExitReason.TARGET); near(gap.exitPrice, 103.0) // open precedes later stop
    val short = openSimPosition(SimSide.SHORT, 100.0, 10L, 5.0, 101.0, 98.0, cost)
    val stop = (advanceSimPosition(short, bar(11L, 100.0, 100.95, 99.0, 100.0)) as SimStep.Closed).trade
    check(stop.reason == ExitReason.STOP); near(stop.exitPrice, 101.0)
    fails { closeSimPosition(short, 99.0, 11L) }
    val manual = closeSimPosition(short, 99.0, 10L).trade
    near(manual.exitPrice, 99.1); near(manual.netQuote, 2.5)
    fails { openSimPosition(SimSide.LONG, 100.0, 1L, 1.0, 101.0, null, cost) }
    fails { openSimPosition(SimSide.LONG, 100.0, 1L, 1.0, 100.05, null, cost) }
    fails { openSimPosition(SimSide.SHORT, 100.0, 1L, 1.0, 100.05, null, cost) }
    fails { advanceSimPosition(long, bar(11L, 100.0, 99.0, 98.0, 100.0)) }
    fails { SimCosts(-1.0, 0.0) }
    println("OK — bid/ask simulation, replay ordering, gaps, conservative ambiguous stops and costs")
}
