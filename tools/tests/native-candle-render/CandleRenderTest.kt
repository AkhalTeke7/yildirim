package com.pricealert.dossier.ui.markets

data class Candle(val time: Long, val open: Double, val close: Double)
data class Offset(val x: Float, val y: Float)
data class Size(val width: Float, val height: Float)
class Color
class CornerRadius(val r: Float)
class Paint { var color = 0; var textSize = 10f }
class Canvas { fun drawText(text: String, x: Float, y: Float, paint: Paint) { texts += text } }
class Density
class UnitPx(private val n: Float) { fun toPx() = n }
val Int.dp get() = UnitPx(toFloat())
val texts = mutableListOf<String>()
val rects = mutableListOf<Size>()
fun drawRoundRect(color: Color, offset: Offset, size: Size, cornerRadius: CornerRadius) { rects += size }
fun onColorArgb(color: Color) = 42
fun fitTextX(paint: Paint, text: String, start: Float, width: Float) = start
fun formatPrice(p: Double, decimals: Int) = "%.2f".format(p)
fun yOf(p: Double) = p.toFloat()
fun baseline(top: Float, paint: Paint) = top + 9f + paint.textSize * .35f
fun main() {
    renderPriceChip(now = 1_010_000, end = 2, loading = false, intervalMs = 60_000)
    check(texts == listOf("101.00", "00:50") && rects.single().height == 34f)
    texts.clear(); rects.clear()
    renderPriceChip(now = 1_002_100, end = 2, loading = false, intervalMs = 5_000)
    check(texts == listOf("101.00", "00:03") && rects.single().height == 34f)
    texts.clear(); rects.clear()
    renderPriceChip(now = 1_060_000, end = 2, loading = false, intervalMs = 60_000)
    check(texts == listOf("101.00") && rects.single().height == 18f)
    texts.clear(); rects.clear()
    renderPriceChip(now = 1_010_000, end = 1, loading = false, intervalMs = 60_000)
    check(texts == listOf("101.00"))
    texts.clear(); rects.clear()
    renderPriceChip(now = 1_010_000, end = 2, loading = true, intervalMs = 60_000)
    check(texts == listOf("101.00"))
    texts.clear(); rects.clear()
    renderPriceChip(now = 1_010_000, end = 2, loading = false, intervalMs = 0)
    check(texts == listOf("101.00"))
    println("OK — native extracted price chip and countdown visibility")
}
