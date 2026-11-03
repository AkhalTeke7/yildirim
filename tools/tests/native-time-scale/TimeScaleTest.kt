package com.pricealert.dossier.ui.markets
import kotlin.math.abs
const val RIGHT_GAP_BARS = 9f
class ChartBox(val left: Float, val plotWidth: Float)
var total = 20
var barsVisible = 70f
var manualTimeScale = false
var offsetBars = 0f
var pendingOffset: Float? = null
var userSpan: Double? = null
var userMid: Double? = null
fun activeRange(): Pair<Double, Double> = (userMid ?: 100.0) - (userSpan ?: 20.0) / 2 to (userSpan ?: 20.0)
fun gapBars(): Float = RIGHT_GAP_BARS * (1f - (offsetBars / RIGHT_GAP_BARS).coerceIn(0f, 1f))
fun main() {
    val box = ChartBox(8f, 820f)
    val x = 650f
    check(timeSlots(total, barsVisible, manualTimeScale) == 20)
    val before = pivotOf(box, x).first
    repeat(100) { zoomTimeFromDrag(0.2f, x, box) }
    check(barsVisible > 22f) { "small drag deltas did not accumulate: $barsVisible" }
    check(timeSlots(total, barsVisible, manualTimeScale) > total) { "failed to compress beyond data" }
    check(abs(pivotOf(box, x).first - before) < 0.001f) { "time anchor moved" }
    check(userSpan == 20.0 && userMid == 100.0)
    repeat(100) { zoomTimeFromDrag(-0.2f, x, box) }
    check(abs(barsVisible - 20f) < 0.002f) { "opposite drags did not restore scale: $barsVisible" }
    repeat(40) { zoomTime(1.0025f, x, box) }
    check(barsVisible < 19f) { "small pinch deltas did not accumulate" }
    repeat(40) { zoomTime(1f / 1.0025f, x, box) }
    check(abs(barsVisible - 20f) < 0.002f)
    zoomTime(0.00001f, x, box)
    check(barsVisible == 10_000f)
    check(visibleCount(total, barsVisible) == total)
    println("OK — native fractional drags/pinches, empty-space compression, anchored zoom and limits")
}
