package com.pricealert.dossier.ui.markets

internal fun isPosition(tool: DrawingTool) = tool == DrawingTool.LONG || tool == DrawingTool.SHORT

internal fun positionLevels(tool: DrawingTool, entry: Double, pointer: Double, fallback: Double): Pair<Double, Double> {
    val direction = if (tool == DrawingTool.LONG) 1.0 else -1.0
    val distance = maxOf(kotlin.math.abs(pointer - entry).takeIf { it > 0.0 } ?: fallback,
        kotlin.math.abs(entry) * 1e-9, 1e-9)
    return entry + direction * distance to entry - direction * distance
}

/** Transform one drawing in data space; unrelated metadata is preserved. */
internal fun editChartDrawing(d: ChartDrawing, part: String, start: Pair<Long, Double>, point: Pair<Long, Double>): ChartDrawing {
    if (isPosition(d.tool) && Regex("position-(target|stop)-(start|end)").matches(part)) {
        val parts = part.split("-")
        return editChartDrawing(editChartDrawing(d, "position-${parts[1]}", start, point), "position-${parts[2]}", start, point)
    }
    val dt = point.first - start.first
    val dp = point.second - start.second
    return when (part) {
        "move" -> d.copy(
            t1 = if (d.tool == DrawingTool.HLINE) d.t1 else d.t1 + dt,
            t2 = if (d.tool == DrawingTool.HLINE) d.t2 else d.t2 + dt,
            p1 = if (d.tool == DrawingTool.VLINE) d.p1 else d.p1 + dp,
            p2 = if (d.tool == DrawingTool.VLINE) d.p2 else d.p2 + dp,
            stopPrice = d.stopPrice?.plus(dp),
        )
        "position-entry" -> if (isPosition(d.tool)) d.copy(p1 = point.second,
            p2 = d.p2 + point.second - d.p1, stopPrice = d.stopPrice?.plus(point.second - d.p1)) else d
        "position-target" -> if (isPosition(d.tool)) {
            val direction = if (d.tool == DrawingTool.LONG) 1.0 else -1.0
            val eps = maxOf(kotlin.math.abs(d.p1) * 1e-9, 1e-9)
            d.copy(p2 = d.p1 + direction * maxOf(eps, direction * (point.second - d.p1)))
        } else d
        "position-stop" -> if (isPosition(d.tool)) {
            val direction = if (d.tool == DrawingTool.LONG) 1.0 else -1.0
            val eps = maxOf(kotlin.math.abs(d.p1) * 1e-9, 1e-9)
            d.copy(stopPrice = d.p1 - direction * maxOf(eps, -direction * (point.second - d.p1)))
        } else d
        "position-start" -> if (isPosition(d.tool)) d.copy(t1 = point.first) else d
        "position-end" -> if (isPosition(d.tool)) d.copy(t2 = point.first) else d
        "h" -> d.copy(p1 = point.second, p2 = point.second)
        "v" -> d.copy(t1 = point.first, t2 = point.first)
        "edge-left" -> if (d.t1 <= d.t2) d.copy(t1 = point.first) else d.copy(t2 = point.first)
        "edge-right" -> if (d.t1 <= d.t2) d.copy(t2 = point.first) else d.copy(t1 = point.first)
        "edge-top" -> if (d.p1 >= d.p2) d.copy(p1 = point.second) else d.copy(p2 = point.second)
        "edge-bottom" -> if (d.p1 >= d.p2) d.copy(p2 = point.second) else d.copy(p1 = point.second)
        "a" -> d.copy(t1 = point.first, p1 = point.second)
        "b" -> d.copy(t2 = point.first, p2 = point.second)
        "ab" -> d.copy(t1 = point.first, p2 = point.second)
        "ba" -> d.copy(t2 = point.first, p1 = point.second)
        else -> d
    }
}
