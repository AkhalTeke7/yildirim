package com.pricealert.dossier.ui.markets

import com.pricealert.dossier.data.local.Candle

fun main() {
    val before = listOf(
        Candle(1000, high = 105.0, low = 95.0, close = 101.0),
        Candle(2000, high = 98.0, low = 94.0, close = 96.0),
        Candle(3000, high = 99.0, low = 94.0, close = 97.0),
    )
    check(positionTrace(before, 2000, 100.0, 1000) == null) // first touch predates entry
    check(positionTrace(before, 4000, 100.0, 1000) == null) // future
    val after = before.toMutableList().also { it[2] = it[2].copy(high = 103.0, close = 102.0) }
    check(positionTrace(after, 2000, 100.0, 1000) == PositionTrace(3000, 3000, 102.0))
    val latest = after + Candle(4000, high = 110.0, low = 101.0, close = 108.0)
    check(positionTrace(latest, 2000, 100.0, 1000) == PositionTrace(3000, 4000, 108.0))
    check(positionTrace(before, 1500, 100.0, 1000) == PositionTrace(1500, 3000, 97.0))
    check(positionTrace(emptyList(), 2000, 100.0, 1000) == null)
    check(positionTrace(before, 2000, Double.NaN, 1000) == null)
    check(positionTrace(before, 2000, 100.0, 0) == null)
    check(positionTrace(before.drop(1), 1000, 100.0, 1000) == null) // no invented touch from missing history
    println("OK — position entry touch and live-price trace from loaded candles")
}
