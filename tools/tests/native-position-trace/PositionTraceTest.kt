package com.pricealert.dossier.ui.markets

import com.pricealert.dossier.data.local.Candle

fun main() {
    val bars = listOf(
        Candle(1000, high = 105.0, low = 95.0, close = 101.0),
        Candle(2000, high = 98.0, low = 94.0, close = 96.0),
        Candle(3000, high = 99.0, low = 94.0, close = 97.0),
    )
    fun trace(data: List<Candle>, start: Long, target: Double = 110.0, stop: Double = 90.0) = positionTrace(data, start, 100.0, target, stop, 1000)
    check(trace(bars, 2000) == null && trace(bars, 4000) == null)
    check(trace(bars, 1500) == PositionTrace(1500, 3000, 97.0))
    check(trace(emptyList(), 2000) == null && trace(bars.drop(1), 1000) == null)
    check(positionTrace(bars, 2000, Double.NaN, 110.0, 90.0, 1000) == null)
    check(positionTrace(bars, 2000, 100.0, 110.0, 90.0, 0) == null)
    val touched = bars.toMutableList().also { it[2] = it[2].copy(high = 103.0, close = 102.0) }
    check(trace(touched, 2000) == PositionTrace(3000, 3000, 102.0))
    val target = touched + Candle(4000, high = 112.0, low = 101.0, close = 108.0)
    val closed = PositionTrace(3000, 4000, 110.0, true)
    check(trace(target, 2000) == closed)
    check(trace(target + Candle(5000, high = 120.0, low = 90.0, close = 95.0), 2000) == closed)
    check(trace(touched + Candle(4000, high = 103.0, low = 89.0, close = 91.0), 2000) == PositionTrace(3000, 4000, 90.0, true))
    check(trace(touched + Candle(4000, high = 112.0, low = 89.0, close = 100.0), 2000)?.price == 90.0)
    check(trace(touched + Candle(4000, high = 111.0, low = 89.0, close = 100.0), 2000, 90.0, 110.0) == PositionTrace(3000, 4000, 110.0, true))
    check(trace(target, 2000, 120.0, 90.0)?.closed == false)
    check(trace(touched + Candle(4000, high = 101.0, low = 89.0, close = 90.0), 2000, 90.0, 110.0) == PositionTrace(3000, 4000, 90.0, true))
    check(trace(touched + Candle(4000, high = 111.0, low = 99.0, close = 110.0), 2000, 90.0, 110.0) == PositionTrace(3000, 4000, 110.0, true))
    check(trace(listOf(Candle(1000, high = 111.0, low = 99.0, close = 105.0)), 1000) == PositionTrace(1000, 1000, 110.0, true))
    check(trace(touched + Candle(9000, high = 120.0, low = 115.0, close = 118.0), 2000) == PositionTrace(3000, 9000, 110.0, true))
    check(trace(listOf(Candle(1000, high = 112.0, low = 108.0, close = 110.0)) + bars.drop(1), 1000) == null)
    println("OK — inferred entry, stable target/stop exit and ambiguous-bar rule")
}
