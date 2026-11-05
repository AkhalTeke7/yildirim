package com.pricealert.dossier.ui.markets

fun main() {
    val a = Offset(10f, 20f)
    val b = Offset(20f, 30f)
    val ray = extendedDrawingEnds(DrawingTool.RAY, a, b, 100f)
    check(ray.first == a && ray.second.x > b.x && ray.second.y > b.y)
    val line = extendedDrawingEnds(DrawingTool.LINE, a, b, 100f)
    check(line.first.x < a.x && line.first.y < a.y && line.second.x > b.x)
    check(extendedDrawingEnds(DrawingTool.TREND, a, b, 100f) == a to b)
    check(extendedDrawingEnds(DrawingTool.RAY, a, a, 100f) == a to a)
    check(FIB_LEVELS == listOf(0f, 0.236f, 0.382f, 0.5f, 0.618f, 0.786f, 1f))
    // A Fibonacci is drawn from 100% at the first anchor down to 0% at the
    // second: level 1 sits on y1 and level 0 on y2, with the standard levels
    // in between measured back from the 0% end.
    fun close(value: Float, expected: Float) = kotlin.math.abs(value - expected) < 0.001f
    check(close(fibLevelY(10f, 110f, 1f), 10f))
    check(close(fibLevelY(10f, 110f, 0f), 110f))
    check(close(fibLevelY(10f, 110f, 0.786f), 31.4f))
    check(close(fibLevelY(10f, 110f, 0.236f), 86.4f))
    check(close(fibLevelY(10f, 110f, 0.5f), 60f))
    println("OK — native extended-line geometry and Fibonacci levels")
}
