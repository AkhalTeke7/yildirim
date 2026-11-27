package com.pricealert.dossier.ui.markets

import kotlin.math.exp
import kotlin.math.pow

/** Gesture deltas arrive in physical pixels; use dp so density does not amplify zoom. */
internal fun chartAxisZoomFactor(deltaPixels: Float, density: Float): Float {
    if (!deltaPixels.isFinite() || !density.isFinite() || density <= 0f) return 1f
    return exp((deltaPixels / density * 0.003f).coerceIn(-2f, 2f))
}

/** Dampen pinch without changing its pivot or direction. */
internal fun chartPinchZoomFactor(ratio: Float): Float =
    if (ratio.isFinite() && ratio > 0f) ratio.coerceIn(0.5f, 2f).pow(0.55f) else 1f

internal enum class CandleVisibility { NO_DATA, VISIBLE, OFF_TIME, OFF_PRICE }

/** Checks actual candle wicks against the plot in both dimensions. The caller
 * supplies the same window, slot/shift and price transform used to render them. */
internal fun <T> candleVisibility(
    window: List<T>, shift: Float, slot: Float, plotWidth: Float,
    priceLow: Double, priceHigh: Double, lowOf: (T) -> Double, highOf: (T) -> Double,
): CandleVisibility {
    if (window.isEmpty() || !slot.isFinite() || slot <= 0f || !plotWidth.isFinite() || plotWidth <= 0f ||
        !priceLow.isFinite() || !priceHigh.isFinite() || priceHigh < priceLow) return CandleVisibility.NO_DATA
    var onTime = false
    var valid = false
    for ((index, candle) in window.withIndex()) {
        val low = lowOf(candle)
        val high = highOf(candle)
        if (!low.isFinite() || !high.isFinite() || high < low) continue
        valid = true
        val x = slot * (index + 0.5f + shift)
        // The candle's body can overlap the plot even if its centre is just out.
        if (x + slot * 0.43f < 0f || x - slot * 0.43f > plotWidth) continue
        onTime = true
        if (high >= priceLow && low <= priceHigh) return CandleVisibility.VISIBLE
    }
    return when { !valid -> CandleVisibility.NO_DATA; !onTime -> CandleVisibility.OFF_TIME; else -> CandleVisibility.OFF_PRICE }
}
