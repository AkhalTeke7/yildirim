package com.pricealert.dossier.ui.markets

import kotlin.math.abs
object OpenChartSkin { const val TOP_MARGIN = 0.06f; const val BOTTOM_MARGIN = 0.04f }
var hasPanes = false
var userSpan: Double? = null
var userMid: Double? = null
fun currentFitted() = 90.0 to 110.0
fun activeRange(): Pair<Double, Double> {
    val span = userSpan ?: 20.0
    return (userMid ?: 100.0) - span / 2.0 to span
}
fun main() {
    val box = ChartBox(900f, 500f, 8f, 8f, 70f, 24f)
    val band = priceBand(box, false)
    check(abs(pricePlotBottom(box, false) - 476f) < 0.001f)
    check(abs(band.bottom - (476f - 468f * 0.04f)) < 0.001f)
    val pane = priceBand(box, true)
    check(pane.bottom < band.bottom && pricePlotBottom(box, true) < box.plotBottom)
    val anchorY = 200f
    val fraction = (band.bottom - anchorY) / (band.bottom - band.top)
    val before = activeRange().let { it.first + fraction * it.second }
    repeat(55) { scalePrice(18f, anchorY, box) }
    check(userSpan!! / 20.0 > 100.0)
    val after = activeRange().let { it.first + fraction * it.second }
    check(abs(before - after) < 0.0001)
    repeat(55) { scalePrice(-18f, anchorY, box) }
    check(abs(userSpan!! - 20.0) < 0.0001)
    hasPanes = true
    userSpan = null; userMid = null
    val paneFraction = (pane.bottom - anchorY) / (pane.bottom - pane.top)
    val paneAnchor = activeRange().let { it.first + paneFraction * it.second }
    repeat(55) { scalePrice(18f, anchorY, box) }
    check(userSpan!! / 20.0 > 100.0)
    check(abs(activeRange().let { it.first + paneFraction * it.second } - paneAnchor) < 0.0001)
    println("OK — native price plot, separate indicator pane and deep anchored scale")
}
