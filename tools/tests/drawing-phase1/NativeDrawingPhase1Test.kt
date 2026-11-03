package com.pricealert.dossier.ui.markets

enum class DrawingTool { TREND, HLINE, VLINE, RECT, LONG, SHORT }
data class ChartDrawing(val id: String, val tool: DrawingTool, val t1: Long, val p1: Double, val t2: Long, val p2: Double, val locked: Boolean = false, val groupId: String = "", val stopPrice: Double? = null)

fun main() {
    val d = ChartDrawing("a", DrawingTool.RECT, 100, 5.0, 200, 15.0)
    val start = 100L to 5.0
    val point = 120L to 7.0
    check(editChartDrawing(d, "edge-left", start, point) == d.copy(t1 = 120))
    check(editChartDrawing(d, "edge-right", start, point) == d.copy(t2 = 120))
    check(editChartDrawing(d, "edge-top", start, point) == d.copy(p2 = 7.0))
    check(editChartDrawing(d, "edge-bottom", start, point) == d.copy(p1 = 7.0))
    val reversed = d.copy(t1 = 200, t2 = 100, p1 = 15.0, p2 = 5.0)
    check(editChartDrawing(reversed, "edge-left", start, point) == reversed.copy(t2 = 120))
    check(editChartDrawing(reversed, "edge-right", start, point) == reversed.copy(t1 = 120))
    check(editChartDrawing(reversed, "edge-top", start, point) == reversed.copy(p1 = 7.0))
    check(editChartDrawing(reversed, "edge-bottom", start, point) == reversed.copy(p2 = 7.0))
    check(editChartDrawing(d, "move", start, point) == d.copy(t1 = 120, t2 = 220, p1 = 7.0, p2 = 17.0))
    check(editChartDrawing(d, "a", start, point) == d.copy(t1 = 120, p1 = 7.0))
    check(editChartDrawing(d, "b", start, point) == d.copy(t2 = 120, p2 = 7.0))
    check(editChartDrawing(d, "ab", start, point) == d.copy(t1 = 120, p2 = 7.0))
    check(editChartDrawing(d, "ba", start, point) == d.copy(t2 = 120, p1 = 7.0))
    val times = listOf(1000L, 2000L, 5000L)
    check(drawingTimeAtIndex(3, times::get, 1.5, 1000) == 3500L)
    check(drawingTimeAtIndex(3, times::get, -0.5, 1000) == 500L)
    check(drawingTimeAtIndex(3, times::get, 2.5, 1000) == 5500L)
    val history = DrawingHistory(limit = 2)
    val first = history.change(emptyList()) { listOf(d) }
    val second = history.change(first) { it + reversed.copy(id = "b") }
    check(history.undo(second) == first)
    check(history.redo(first) == second)
    check(history.undo(second) == first)
    val edited = history.change(first) { listOf(d.copy(p1 = 9.0)) }
    check(history.redo(edited) == edited)
    val external = listOf(d.copy(p1 = 20.0))
    check(history.undo(external) == external) // never undo across a remote change
    check(history.redo(external) == external)
    val other = d.copy(id = "b", tool = DrawingTool.HLINE)
    val third = d.copy(id = "c")
    val initial = listOf(d, other, third)
    val grouped = groupDrawings(initial, setOf("a", "b"), "g")
    check(drawingUnitIds(grouped, "a") == setOf("a", "b"))
    check(toggleDrawingUnit(grouped, emptySet(), "a") == setOf("a", "b"))
    check(toggleDrawingUnit(grouped, setOf("a", "b", "c"), "b") == setOf("c"))
    val moved = moveDrawingUnit(grouped.take(2), start, point)
    check(moved[0].t1 == 120L && moved[1].t1 == other.t1 && moved[1].p1 == 7.0)
    val locked = grouped.map { if (it.id == "b") it.copy(locked = true) else it }
    check(moveDrawingUnit(locked.take(2), start, point) == locked.take(2))
    check(deleteDrawingUnits(locked, setOf("a")) == locked)
    check(clearUnlockedDrawingUnits(locked).map { it.id }.toSet() == setOf("a", "b"))
    check(deleteDrawingUnits(grouped, setOf("a")) == listOf(third))
    check(ungroupDrawings(grouped, setOf("a")).all { it.groupId.isEmpty() })
    val bounds = drawingBounds(listOf(d, other))!!
    val checks = listOf(
        Triple("group-left", 50L to 0.0, d.copy(t1 = 50)),
        Triple("group-right", 300L to 0.0, d.copy(t2 = 300)),
        Triple("group-top", 0L to 25.0, d.copy(p2 = 25.0)),
        Triple("group-bottom", 0L to 0.0, d.copy(p1 = 0.0)),
        Triple("group-top-left", 50L to 25.0, d.copy(t1 = 50, p2 = 25.0)),
        Triple("group-top-right", 300L to 25.0, d.copy(t2 = 300, p2 = 25.0)),
        Triple("group-bottom-left", 50L to 0.0, d.copy(t1 = 50, p1 = 0.0)),
        Triple("group-bottom-right", 300L to 0.0, d.copy(t2 = 300, p1 = 0.0)),
    )
    checks.forEach { (part, point, expected) -> check(resizeDrawingUnit(listOf(d, other), bounds, part, point).first() == expected) }
    val crossed = resizeDrawingUnit(listOf(d), bounds, "group-left", 500L to 5.0).first()
    check(crossed.t1 < crossed.t2)
    check(resizeDrawingUnit(locked, bounds, "group-right", 300L to 0.0) == locked)
    val flat = d.copy(t2 = d.t1)
    check(resizeDrawingUnit(listOf(flat), drawingBounds(listOf(flat)), "group-right", 300L to 0.0).first() == flat)
    var serial = 0
    val copies = duplicateDrawingUnits(grouped + third.copy(id = "free", locked = true)) { "new${++serial}" }
    check(copies[0].groupId.isNotEmpty() && copies[0].groupId == copies[1].groupId && copies[0].groupId != "g")
    check(copies[2].groupId.isEmpty() && copies[3].groupId.isEmpty())
    check(copies.none { it.locked } && copies.map { it.id }.toSet().size == copies.size)
    val longPosition = d.copy(tool = DrawingTool.LONG, p1 = 10.0, p2 = 14.0, stopPrice = 8.0)
    val shortPosition = d.copy(tool = DrawingTool.SHORT, p1 = 10.0, p2 = 6.0, stopPrice = 12.0)
    check(positionLevels(DrawingTool.LONG, 10.0, 5.0, 1.0) == (15.0 to 5.0))
    check(positionLevels(DrawingTool.SHORT, 10.0, 15.0, 1.0) == (5.0 to 15.0))
    check(editChartDrawing(longPosition, "position-target", start, 100L to 16.0).p2 == 16.0)
    check(editChartDrawing(shortPosition, "position-stop", start, 100L to 14.0).stopPrice == 14.0)
    check(editChartDrawing(longPosition, "position-stop", start, 100L to 20.0).stopPrice!! < 10.0)
    check(editChartDrawing(shortPosition, "position-target", start, 100L to 20.0).p2 < 10.0)
    check(editChartDrawing(longPosition, "position-entry", start, 100L to 12.0) == longPosition.copy(p1 = 12.0, p2 = 16.0, stopPrice = 10.0))
    check(editChartDrawing(longPosition, "move", 100L to 10.0, 120L to 12.0).stopPrice == 10.0)
    val positionBounds = drawingBounds(listOf(longPosition, shortPosition))!!
    check(positionBounds.minP == 6.0 && positionBounds.maxP == 14.0)
    val positionResized = resizeDrawingUnit(listOf(longPosition, shortPosition), positionBounds, "group-top", 0L to 22.0)
    check(positionResized[0].stopPrice == 10.0 && positionResized[0].p1 == 14.0 && positionResized[0].p2 == 22.0)
    println("OK — native geometry, grouping, resize, duplicate, locking, time interpolation and guarded history")
}
