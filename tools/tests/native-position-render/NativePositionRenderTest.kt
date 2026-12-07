package com.pricealert.dossier.ui.markets

import com.pricealert.dossier.data.local.Candle

// Minimal drawing stubs; real Compose rendering is not exercised here.
data class Offset(val x: Float, val y: Float)
data class Size(val width: Float, val height: Float)
class Color(val argb: Long) {
    constructor(argb: Int) : this(argb.toLong() and 0xffffffffL)
    fun copy(alpha: Float): Color = this
    fun toArgb(): Int = argb.toInt()
    companion object { val White = Color(0xffffffff) }
}
class UnitPx(private val n: Float) { fun toPx() = n }
val Int.dp get() = UnitPx(toFloat())
val Double.dp get() = UnitPx(toFloat())
val Int.sp get() = UnitPx(toFloat())
class Typeface { companion object { const val NORMAL = 0; fun create(s: String, n: Int) = Typeface() } }
class Paint(flags: Int) {
    var color = 0; var textSize = 0f; var textScaleX = 1f; var typeface = Typeface()
    val fontMetrics get() = FontMetrics()
    fun measureText(s: String) = s.length * 6f
    companion object { const val ANTI_ALIAS_FLAG = 1 }
}
class FontMetrics { val ascent = -9f; val descent = 3f }
class PathEffect { companion object { fun dashPathEffect(x: FloatArray) = PathEffect() } }
class NativeCanvas {
    fun drawText(s: String, x: Float, y: Float, p: Paint) { texts += s; textColors += p.color }
    fun drawRect(left: Float, top: Float, right: Float, bottom: Float, p: Paint) { labelBackgrounds += p.color }
    fun save() = 1
    fun clipRect(left: Float, top: Float, right: Float, bottom: Float) = true
    fun restore() {}
}
class Canvas { val nativeCanvas = NativeCanvas() }
class DrawContext { val canvas = Canvas() }
val drawContext = DrawContext()
val texts = mutableListOf<String>()
val textColors = mutableListOf<Int>()
val labelBackgrounds = mutableListOf<Int>()
val fills = mutableListOf<Color>()
val lines = mutableListOf<Pair<Offset, Offset>>()
fun drawRect(color: Color, offset: Offset, size: Size) { fills += color }
fun drawLine(color: Color, from: Offset, to: Offset, strokeWidth: Float, pathEffect: PathEffect? = null) { lines += from to to }
fun formatPrice(v: Double, precision: Int) = "% .2f".format(v)
enum class DrawingTool { LONG, SHORT }
data class ChartDrawing(
    val tool: DrawingTool, val t1: Long, val t2: Long, val p1: Double, val p2: Double,
    val stopPrice: Double?, val targetColor: String? = null, val stopColor: String? = null,
)

fun main() {
    val p = ChartDrawing(
        DrawingTool.LONG, 1000, 2000, 100.0, 110.0, 95.0,
        targetColor = "#14b8a6", stopColor = "#a855f7",
    )
    renderPosition(p, false, null, null)
    check(fills.size == 2) { "reward and risk zones are both shaded" }
    check(fills[0].argb == Color(0xff14b8a6).argb) { "target color fills the reward zone" }
    check(fills[1].argb == Color(0xffa855f7).argb) { "stop color fills the risk zone" }
    check(lines.size == 1 && texts.isEmpty()) { "entry line only, no perimeter" }
    fills.clear(); lines.clear(); texts.clear()

    // A running position: entry, dashed shaft and two arrowhead lines, then the
    // verdict chip says OPEN with the live R.
    renderPosition(p, true, PositionTrace(1200, 3000, 105.0, false, PositionOutcome.OPEN, 1.0), 104.0)
    check(lines.size == 4 && texts.any { it.contains("R:R") }) { "entry, shaft and arrowhead" }
    check(texts.any { it.startsWith("OPEN") && it.contains("+1.00R") }) { "verdict chip reads OPEN +R: $texts" }
    check(lines[1].second.y == 104f) { "open endpoint uses the visual price" }

    // A stopped position: the chip names the stop and the loss in R.
    fills.clear(); lines.clear(); texts.clear()
    renderPosition(p, true, PositionTrace(1200, 3000, 95.0, true, PositionOutcome.STOP, -1.0), 104.0)
    check(lines[1].second.y == 95f) { "a closed endpoint ignores the visual price" }
    check(texts.any { it.startsWith("STOP") && it.contains("-1.00R") }) { "verdict chip reads STOP −1R: $texts" }
    check(labelBackgrounds.last() == Color(0xffe34f57).toArgb()) { "stop chip keeps the semantic tone, not the custom zone color" }

    // A target.
    fills.clear(); lines.clear(); texts.clear()
    renderPosition(p, true, PositionTrace(1200, 3000, 110.0, true, PositionOutcome.TARGET, 1.0), null)
    check(texts.any { it.startsWith("TARGET") && it.contains("+1.00R") }) { "verdict chip reads TARGET: $texts" }
    check(labelBackgrounds.last() == Color(0xff22a86d).toArgb()) { "target chip keeps the semantic tone, not the custom zone color" }

    // The clock ran out: the box is marked at its closing price.
    fills.clear(); lines.clear(); texts.clear()
    renderPosition(p, true, PositionTrace(1200, 3000, 103.5, true, PositionOutcome.EXPIRED, 0.7), null)
    check(texts.any { it.startsWith("CLOSED") && it.contains("+0.70R") }) { "verdict chip reads CLOSED: $texts" }

    // Shorts use the same branch with reversed levels.
    fills.clear(); lines.clear(); texts.clear()
    renderPosition(p.copy(tool = DrawingTool.SHORT, p2 = 90.0, stopPrice = 105.0), true,
        PositionTrace(1200, 3000, 105.0, true, PositionOutcome.STOP, -1.0), null)
    check(fills.size >= 2 && texts.any { it.startsWith("STOP") }) { "a short prints its verdict too" }
    println("OK — native position render: zones, arrow, no border and the STOP/TARGET/CLOSED verdict chip")
}
