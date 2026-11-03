package com.pricealert.dossier.ui.markets

/** Transform one drawing in data space; unrelated metadata is preserved. */
internal fun editChartDrawing(d: ChartDrawing, part: String, start: Pair<Long, Double>, point: Pair<Long, Double>): ChartDrawing {
    val dt = point.first - start.first
    val dp = point.second - start.second
    return when (part) {
        "move" -> d.copy(
            t1 = if (d.tool == DrawingTool.HLINE) d.t1 else d.t1 + dt,
            t2 = if (d.tool == DrawingTool.HLINE) d.t2 else d.t2 + dt,
            p1 = if (d.tool == DrawingTool.VLINE) d.p1 else d.p1 + dp,
            p2 = if (d.tool == DrawingTool.VLINE) d.p2 else d.p2 + dp,
        )
        "h" -> d.copy(p1 = point.second, p2 = point.second)
        "v" -> d.copy(t1 = point.first, t2 = point.first)
        "a" -> d.copy(t1 = point.first, p1 = point.second)
        "b" -> d.copy(t2 = point.first, p2 = point.second)
        "ab" -> d.copy(t1 = point.first, p2 = point.second)
        "ba" -> d.copy(t2 = point.first, p1 = point.second)
        else -> d
    }
}
