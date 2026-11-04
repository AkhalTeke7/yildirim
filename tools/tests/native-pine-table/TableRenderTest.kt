package test

import com.pricealert.dossier.pine.*

data class Offset(val x: Float, val y: Float)
data class Size(val width: Float, val height: Float)
data class Color(val value: Int)
class Paint(var textSize: Float = 10f, var color: Int = 0) { fun measureText(s: String) = 20f }
class PlotGeometry(val left: Float = 0f, val top: Float = 0f, val right: Float = 500f, val bottom: Float = 400f)
class NativeCanvas { val texts = mutableListOf<String>(); fun drawText(s: String, x: Float, y: Float, paint: Paint) { texts += s } }
class Canvas { val nativeCanvas = NativeCanvas() }
class DrawContext { val canvas = Canvas() }
class DrawScope {
    val drawContext = DrawContext()
    val rects = mutableListOf<Triple<Color,Offset,Size>>()
    val lines = mutableListOf<Pair<Offset,Offset>>()
    fun drawRect(color: Color, offset: Offset, size: Size) { rects += Triple(color,offset,size) }
    fun drawLine(color: Color, from: Offset, to: Offset, width: Float) { lines += from to to }
}
fun main() {
    val table = PineTable("top_left", 3, 2, listOf(
        PineTableCell(0,0,"Header",0xffffffff,0xffff0000),
        PineTableCell(1,0,"Hidden",0xffffffff,0xff00ff00),
        PineTableCell(2,0,"Visible",0xffffffff),
    ), 0xff123456, listOf(PineTableMerge(0,0,1,1)))
    val d = DrawScope(); d.testDrawTable(table, PlotGeometry(), Paint(), Paint())
    check(d.drawContext.canvas.nativeCanvas.texts == listOf("Header", "Visible"))
    val red = d.rects.single { it.first.value == 0xffff0000.toInt() }
    check(red.third.width == 52f && red.third.height == 36f)
    check(d.rects.none { it.first.value == 0xff00ff00.toInt() })
    val x = red.second.x; val y = red.second.y
    check(d.lines.none { (a,b) -> a.x == x + 26 && b.x == a.x && a.y >= y && b.y <= y + 36 })
    check(d.lines.none { (a,b) -> a.y == y + 18 && b.y == a.y && a.x >= x && b.x <= x + 52 })
    check(d.lines.any { (a,b) -> a.y == y + 18 && a.x == x + 52 && b.x > a.x })
    println("OK — native table branch hides covered cells and merged grid borders with stubs")
}
