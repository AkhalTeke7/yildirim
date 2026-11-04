package com.pricealert.dossier.ui.markets

/** Group operations in data space. Groups are flat; no group can contain another. */
internal fun drawingUnitIds(drawings: List<ChartDrawing>, id: String): Set<String> {
    val item = drawings.firstOrNull { it.id == id } ?: return emptySet()
    return if (item.groupId.isBlank()) setOf(id) else drawings.filter { it.groupId == item.groupId }.map { it.id }.toSet()
}

internal fun expandDrawingSelection(drawings: List<ChartDrawing>, ids: Set<String>): Set<String> =
    ids.flatMap { drawingUnitIds(drawings, it) }.toSet()

internal fun toggleDrawingUnit(drawings: List<ChartDrawing>, selected: Set<String>, id: String): Set<String> {
    val unit = drawingUnitIds(drawings, id)
    if (unit.isEmpty()) return selected
    return if (selected.containsAll(unit)) selected - unit else selected + unit
}

internal fun groupDrawings(drawings: List<ChartDrawing>, selected: Set<String>, groupId: String): List<ChartDrawing> {
    val ids = expandDrawingSelection(drawings, selected)
    if (ids.size < 2 || groupId.isBlank()) return drawings
    return drawings.map { if (it.id in ids) it.copy(groupId = groupId) else it }
}

internal fun ungroupDrawings(drawings: List<ChartDrawing>, selected: Set<String>): List<ChartDrawing> {
    val ids = expandDrawingSelection(drawings, selected)
    return drawings.map { if (it.id in ids && it.groupId.isNotBlank()) it.copy(groupId = "") else it }
}

internal fun moveDrawingUnit(drawings: List<ChartDrawing>, start: Pair<Long, Double>, point: Pair<Long, Double>): List<ChartDrawing> =
    if (drawings.any { it.locked }) drawings else drawings.map { editChartDrawing(it, "move", start, point) }

internal fun deleteDrawingUnits(drawings: List<ChartDrawing>, selected: Set<String>): List<ChartDrawing> {
    val ids = expandDrawingSelection(drawings, selected)
    if (drawings.any { it.id in ids && it.locked }) return drawings
    return drawings.filterNot { it.id in ids }
}

internal fun clearUnlockedDrawingUnits(drawings: List<ChartDrawing>): List<ChartDrawing> {
    val protectedGroups = drawings.filter { it.locked && it.groupId.isNotBlank() }.map { it.groupId }.toSet()
    return drawings.filter { it.locked || it.groupId in protectedGroups }
}

internal data class DrawingBounds(val minT: Long, val maxT: Long, val minP: Double, val maxP: Double)

internal fun drawingBounds(drawings: List<ChartDrawing>): DrawingBounds? {
    if (drawings.isEmpty() || drawings.any { !it.p1.isFinite() || !it.p2.isFinite() }) return null
    return DrawingBounds(drawings.minOf { minOf(it.t1, it.t2) }, drawings.maxOf { maxOf(it.t1, it.t2) },
        drawings.minOf { minOf(it.p1, it.p2, it.stopPrice ?: it.p1) }, drawings.maxOf { maxOf(it.p1, it.p2, it.stopPrice ?: it.p1) })
}

/** Resize around the opposite edge/corner, clamping before axes invert. */
internal fun resizeDrawingUnit(drawings: List<ChartDrawing>, bounds: DrawingBounds?, part: String, point: Pair<Long, Double>): List<ChartDrawing> {
    if (bounds == null || drawings.any { it.locked } || !point.second.isFinite()) return drawings
    val timeSpan = bounds.maxT.toDouble() - bounds.minT.toDouble()
    val priceSpan = bounds.maxP - bounds.minP
    val left = part.contains("left"); val right = part.contains("right")
    val top = part.contains("top"); val bottom = part.contains("bottom")
    var scaleT = 1.0; var scaleP = 1.0
    var anchorT = bounds.minT.toDouble(); var anchorP = bounds.minP
    if (timeSpan > 0 && (left || right)) {
        anchorT = (if (left) bounds.maxT else bounds.minT).toDouble()
        val original = (if (left) bounds.minT else bounds.maxT).toDouble()
        scaleT = ((point.first.toDouble() - anchorT) / (original - anchorT)).coerceIn(0.01, 100.0)
        if (left) scaleT = minOf(scaleT, ((anchorT - 1.0) / timeSpan).coerceAtLeast(0.01))
    }
    if (priceSpan > 1e-12 && (top || bottom)) {
        anchorP = if (top) bounds.minP else bounds.maxP
        val original = if (top) bounds.maxP else bounds.minP
        scaleP = ((point.second - anchorP) / (original - anchorP)).coerceIn(0.01, 100.0)
    }
    fun t(value: Long) = if (scaleT == 1.0) value else kotlin.math.round(anchorT + (value.toDouble() - anchorT) * scaleT).toLong().coerceAtLeast(1L)
    fun p(value: Double) = if (scaleP == 1.0) value else anchorP + (value - anchorP) * scaleP
    return drawings.map { it.copy(t1 = t(it.t1), t2 = t(it.t2), p1 = p(it.p1), p2 = p(it.p2), stopPrice = it.stopPrice?.let(::p)) }
}

/** Preserve the original partition of groups, with fresh IDs for every clone. */
internal fun duplicateDrawingUnits(drawings: List<ChartDrawing>, makeId: () -> String): List<ChartDrawing> {
    val groups = mutableMapOf<String, String>()
    return drawings.map { drawing ->
        val group = if (drawing.groupId.isBlank()) "" else groups.getOrPut(drawing.groupId) { makeId() }
        drawing.copy(id = makeId(), groupId = group, locked = false)
    }
}
