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
    println("OK — native extended-line geometry and Fibonacci levels")
}
