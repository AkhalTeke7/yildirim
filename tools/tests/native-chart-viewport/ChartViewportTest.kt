package com.pricealert.dossier.ui.markets

import kotlin.math.abs

private data class Bar(val low: Double, val high: Double)
private fun classify(bars: List<Bar>, shift: Float = 0f, slot: Float = 10f, width: Float = 100f,
                     low: Double = 90.0, high: Double = 110.0) =
    candleVisibility(bars, shift, slot, width, low, high, Bar::low, Bar::high)

fun main() {
    val bars = List(10) { Bar(99.0, 101.0) }
    check(classify(bars) == CandleVisibility.VISIBLE)
    check(classify(bars, shift = -30f) == CandleVisibility.OFF_TIME)
    check(classify(bars, shift = 30f) == CandleVisibility.OFF_TIME)
    check(classify(bars, low = 110.0, high = 120.0) == CandleVisibility.OFF_PRICE)
    check(classify(bars, low = 80.0, high = 90.0) == CandleVisibility.OFF_PRICE)
    check(classify(bars, low = 101.0, high = 120.0) == CandleVisibility.VISIBLE)
    val splitPrices = List(5) { Bar(200.0, 210.0) } + List(5) { Bar(99.0, 101.0) }
    check(classify(splitPrices, shift = -5f) == CandleVisibility.VISIBLE)
    check(classify(splitPrices, shift = 5f) == CandleVisibility.OFF_PRICE) // matching prices are horizontally offscreen
    check(classify(bars, shift = -9f) == CandleVisibility.VISIBLE) // partial history still visible
    check(classify(emptyList()) == CandleVisibility.NO_DATA)
    check(classify(listOf(Bar(Double.NaN, 2.0))) == CandleVisibility.NO_DATA)
    check(classify(bars, slot = 0f) == CandleVisibility.NO_DATA)
    // Equal physical movement in dp is equal on devices with different densities.
    check(abs(chartAxisZoomFactor(300f, 3f) - chartAxisZoomFactor(100f, 1f)) < 1e-6f)
    check(chartAxisZoomFactor(100f, 1f) in 1f..1.4f)
    check(chartAxisZoomFactor(-100f, 1f) < 1f)
    check(chartPinchZoomFactor(2f) in 1f..1.6f)
    check(chartPinchZoomFactor(.5f) in .65f..1f)
    check(chartPinchZoomFactor(Float.NaN) == 1f)
    println("OK — visible, off-time and off-price candles and density-independent gentle zoom")
}
