package com.pricealert.dossier.ui.indicators

import android.graphics.Paint
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import com.pricealert.dossier.data.local.Candle
import com.pricealert.dossier.pine.PineBgColor
import com.pricealert.dossier.pine.PineBox
import com.pricealert.dossier.pine.PineDrawings
import com.pricealert.dossier.pine.PineHLine
import com.pricealert.dossier.pine.PineLabel
import com.pricealert.dossier.pine.PineLine
import com.pricealert.dossier.pine.PinePlot
import com.pricealert.dossier.pine.PineTable
import com.pricealert.dossier.pine.PineTableLayout
import kotlin.math.abs

/** One indicator's output, ready to be painted on the chart. */
internal data class IndicatorLayer(
    val id: String,
    val title: String,
    val overlay: Boolean,
    val visible: Boolean,
    val drawings: PineDrawings,
    val error: String? = null,
)

/** Geometry of the price plot, shared by candles and overlays. */
internal class PlotGeometry(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    /** Bar index (into the full candle list) of the left edge of the plot. */
    val startIndex: Float,
    /** Pixels per bar. */
    val barWidth: Float,
    val candles: List<Candle>,
    val intervalMs: Long,
    val yOfPrice: (Double) -> Float,
) {
    /** Fractional bar position for a price-relative x (0 = left edge). */
    fun xOfBar(index: Float): Float = left + (index - startIndex + 0.5f) * barWidth

    /** x for a millisecond timestamp; null when it is far outside the data. */
    fun xOfTime(time: Long): Float? {
        if (candles.isEmpty()) return null
        val first = candles.first().time
        val last = candles.last().time
        val firstStep = if (intervalMs > 0L) intervalMs else
            if (candles.size > 1) (candles[1].time - first).coerceAtLeast(1L) else 60_000L
        val lastStep = if (intervalMs > 0L) intervalMs else
            if (candles.size > 1) (last - candles[candles.lastIndex - 1].time).coerceAtLeast(1L) else 60_000L
        val approxBar = when {
            time <= first -> ((time - first).toDouble() / firstStep).toFloat()
            time >= last -> (candles.lastIndex + (time - last).toDouble() / lastStep).toFloat()
            else -> {
                var lo = 0
                var hi = candles.lastIndex
                while (lo + 1 < hi) {
                    val mid = (lo + hi) / 2
                    if (candles[mid].time <= time) lo = mid else hi = mid
                }
                val span = (candles[hi].time - candles[lo].time).coerceAtLeast(1L)
                (lo + (time - candles[lo].time).toDouble() / span).toFloat()
            }
        }
        return xOfBar(approxBar)
    }
}

private fun Color.of(argb: Long): Color = Color(argb.toInt())

private fun dashes(width: Float) =
    PathEffect.dashPathEffect(floatArrayOf(width * 5f, width * 3f), 0f)

internal fun DrawScope.drawPineBackgrounds(
    layers: List<IndicatorLayer>,
    geometry: PlotGeometry,
) {
    layers.filter { it.visible && it.overlay }.forEach { layer ->
        layer.drawings.bgcolors.forEach { bg: PineBgColor ->
            val x = geometry.xOfTime(bg.time) ?: return@forEach
            drawRect(
                color = Color(bg.color.toInt()),
                topLeft = Offset(x - geometry.barWidth / 2f, geometry.top),
                size = Size(geometry.barWidth, geometry.bottom - geometry.top),
            )
        }
    }
}

/**
 * Paints every drawing a script produced. Boxes, lines and labels are stored in
 * time/price space, so they stay pinned while the user pans and zooms.
 */
internal fun DrawScope.drawIndicatorOverlay(
    layers: List<IndicatorLayer>,
    geometry: PlotGeometry,
    textPaint: Paint,
    labelBgPaint: Paint,
    labelBg: Color,
) {
    layers.filter { it.visible && it.overlay }.forEach { layer ->
        drawLayerBody(layer.drawings, geometry, textPaint, labelBgPaint, labelBg, paneMode = false)
    }
}

internal fun DrawScope.drawLayerBody(
    drawings: PineDrawings,
    geometry: PlotGeometry,
    textPaint: Paint,
    labelBgPaint: Paint,
    labelBg: Color,
    paneMode: Boolean,
) {
    // zones first, then lines, then plots, then labels on top
    drawings.boxes.forEach { box -> drawBox(box, geometry, textPaint) }
    drawings.hlines.forEach { line -> drawHLine(line, geometry) }
    drawings.lines.forEach { line -> drawSeriesLine(line, geometry) }
    drawings.plots.forEach { plot -> drawPlot(plot, geometry, paneMode) }
    drawings.labels.forEach { label -> drawLabel(label, geometry, textPaint, labelBgPaint, labelBg) }
    drawings.table?.let { table -> drawTable(table, geometry, textPaint, labelBgPaint, labelBg) }
}

private fun DrawScope.drawBox(box: PineBox, geometry: PlotGeometry, textPaint: Paint) {
    val x1 = geometry.xOfTime(box.leftTime) ?: return
    val x2 = if (box.extendRight || box.rightTime >= Long.MAX_VALUE / 8) {
        geometry.right
    } else {
        geometry.xOfTime(box.rightTime) ?: return
    }
    val left = minOf(x1, x2).coerceAtLeast(geometry.left - geometry.barWidth)
    val right = maxOf(x1, x2).coerceAtMost(geometry.right + 2f)
    if (right <= left) return
    val yTop = geometry.yOfPrice(box.top)
    val yBottom = geometry.yOfPrice(box.bottom)
    val top = minOf(yTop, yBottom)
    val bottom = maxOf(yTop, yBottom)
    val height = (bottom - top).coerceAtLeast(1f)
    if (box.fillColor and 0xFF000000L != 0L) {
        drawRect(
            color = Color(box.fillColor.toInt()),
            topLeft = Offset(left, top),
            size = Size(right - left, height),
        )
    }
    val stroke = Stroke(
        width = box.borderWidth.coerceIn(1, 4).toFloat(),
        pathEffect = if (box.dashed) dashes(1f) else null,
    )
    drawRect(
        color = Color(box.borderColor.toInt()),
        topLeft = Offset(left, top),
        size = Size(right - left, height),
        style = stroke,
    )
    if (box.text.isNotBlank() && height >= textPaint.textSize + 2f && right - left >= 10f) {
        val canvas = drawContext.canvas.nativeCanvas
        val oldColor = textPaint.color
        val oldAlign = textPaint.textAlign
        val save = canvas.save()
        canvas.clipRect(left, top, right, bottom)
        textPaint.color = box.textColor.toInt()
        textPaint.textAlign = Paint.Align.RIGHT
        box.text.split('\n').forEachIndexed { i, line ->
            val baseline = top + textPaint.textSize * (i + 1) + 2f
            if (baseline <= bottom) canvas.drawText(line, right - 4f, baseline, textPaint)
        }
        canvas.restoreToCount(save)
        textPaint.color = oldColor
        textPaint.textAlign = oldAlign
    }
}

private fun DrawScope.drawHLine(line: PineHLine, geometry: PlotGeometry) {
    val y = geometry.yOfPrice(line.price)
    if (y < geometry.top - 2f || y > geometry.bottom + 2f) return
    drawLine(
        color = Color(line.color.toInt()),
        start = Offset(geometry.left, y),
        end = Offset(geometry.right, y),
        strokeWidth = 1f,
        pathEffect = if (line.dashed) dashes(1f) else null,
    )
}

private fun DrawScope.drawSeriesLine(line: PineLine, geometry: PlotGeometry) {
    val x1 = geometry.xOfTime(line.startTime) ?: return
    val y1 = geometry.yOfPrice(line.startPrice)
    val x2 = if (line.endTime >= Long.MAX_VALUE / 8) geometry.right else geometry.xOfTime(line.endTime) ?: return
    val y2 = geometry.yOfPrice(line.endPrice)
    drawLine(
        color = Color(line.color.toInt()),
        start = Offset(x1, y1),
        end = Offset(x2, y2),
        strokeWidth = line.width.coerceIn(1f, 4f),
        pathEffect = if (line.dashed) dashes(line.width) else null,
    )
}

private fun DrawScope.drawPlot(plot: PinePlot, geometry: PlotGeometry, paneMode: Boolean) {
    if (plot.values.isEmpty()) return
    val color = Color(plot.color.toInt())
    val width = plot.width.coerceIn(1f, 4f)
    when (plot.kind) {
        com.pricealert.dossier.pine.PlotKind.HISTOGRAM -> {
            plot.values.forEachIndexed { index, value ->
                if (value.isNaN() || value.isInfinite()) return@forEachIndexed
                val x = geometry.xOfBar(index.toFloat())
                if (x < geometry.left - 2f || x > geometry.right + 2f) return@forEachIndexed
                val zeroY = geometry.yOfPrice(0.0)
                val y = geometry.yOfPrice(value)
                drawLine(
                    color = color,
                    start = Offset(x, zeroY.coerceIn(geometry.top, geometry.bottom)),
                    end = Offset(x, y.coerceIn(geometry.top, geometry.bottom)),
                    strokeWidth = (geometry.barWidth * 0.6f).coerceAtLeast(1f),
                )
            }
        }
        else -> {
            val path = Path()
            var started = false
            var previous: Double? = null
            plot.values.forEachIndexed { index, value ->
                if (value.isNaN() || value.isInfinite()) {
                    started = false
                    previous = null
                    return@forEachIndexed
                }
                val x = geometry.xOfBar(index.toFloat())
                val y = geometry.yOfPrice(value).coerceIn(geometry.top - 2f, geometry.bottom + 2f)
                if (paneMode && (x < geometry.left - 2f || x > geometry.right + 2f)) return@forEachIndexed
                if (!started) {
                    if (plot.kind == com.pricealert.dossier.pine.PlotKind.STEP && previous != null) {
                        path.moveTo(x, geometry.yOfPrice(previous!!).coerceIn(geometry.top, geometry.bottom))
                        path.lineTo(x, y)
                    } else {
                        path.moveTo(x, y)
                    }
                    started = true
                } else if (plot.kind == com.pricealert.dossier.pine.PlotKind.STEP) {
                    path.lineTo(x, geometry.yOfPrice(previous ?: value).coerceIn(geometry.top, geometry.bottom))
                    path.lineTo(x, y)
                } else {
                    path.lineTo(x, y)
                }
                previous = value
            }
            drawPath(path, color, style = Stroke(width = width))
        }
    }
}

private fun DrawScope.drawLabel(
    label: PineLabel,
    geometry: PlotGeometry,
    textPaint: Paint,
    bgPaint: Paint,
    labelBg: Color,
) {
    val x = geometry.xOfTime(label.time) ?: return
    val y = geometry.yOfPrice(label.price)
    if (x < geometry.left - 60f || x > geometry.right + 60f) return
    val text = label.text.ifBlank { return }
    val textSize = textPaint.textSize.toInt()
    textPaint.color = label.textColor.toInt()
    textPaint.textSize = if (label.small) textSize * 0.9f else textSize.toFloat()
    val width = textPaint.measureText(text)
    val padding = 3f
    val boxHeight = textPaint.textSize + padding * 2
    val top = if (label.above) y + 4f else y - boxHeight - 4f
    bgPaint.color = labelBg.toArgb()
    drawRoundRect(
        color = labelBg,
        topLeft = Offset(x - padding, top),
        size = Size(width + padding * 2, boxHeight),
        cornerRadius = androidx.compose.ui.geometry.CornerRadius(2f, 2f),
    )
    drawContext.canvas.nativeCanvas.drawText(
        text,
        x,
        top + textPaint.textSize,
        textPaint,
    )
    textPaint.textSize = textSize.toFloat()
}

private fun DrawScope.drawTable(
    table: PineTable,
    geometry: PlotGeometry,
    textPaint: Paint,
    bgPaint: Paint,
    labelBg: Color,
) {
    if (table.cells.isEmpty()) return
    val grid = PineTableLayout(table)
    val cellPad = 4f
    textPaint.textSize = textPaint.textSize.coerceAtMost(28f)
    val rowHeight = textPaint.textSize + cellPad * 2
    val colWidths = FloatArray(table.columns) { 26f }
    val visible = table.cells.filter { it.column in 0 until table.columns && it.row in 0 until table.rows && !grid.covered(it.column, it.row) }
    visible.forEach { cell ->
        val merge = grid.anchor(cell.column, cell.row)
        if (merge == null || merge.endColumn == cell.column) {
            colWidths[cell.column] = maxOf(colWidths[cell.column], textPaint.measureText(cell.text) + cellPad * 2)
        }
    }
    visible.forEach { cell ->
        val merge = grid.anchor(cell.column, cell.row) ?: return@forEach
        val width = (merge.startColumn..merge.endColumn).sumOf { colWidths[it].toDouble() }.toFloat()
        val deficit = textPaint.measureText(cell.text) + cellPad * 2 - width
        if (deficit > 0) for (column in merge.startColumn..merge.endColumn) colWidths[column] += deficit / (merge.endColumn - merge.startColumn + 1)
    }
    val xOffsets = FloatArray(table.columns + 1)
    for (c in 0 until table.columns) xOffsets[c + 1] = xOffsets[c] + colWidths[c]
    val totalWidth = xOffsets.last()
    val totalHeight = rowHeight * table.rows
    val x0 = when {
        table.position.contains("left") -> geometry.left + 6f
        table.position.contains("center") -> geometry.left + (geometry.right - geometry.left - totalWidth) / 2f
        else -> geometry.right - totalWidth - 6f
    }
    val y0 = when {
        table.position.contains("bottom") -> geometry.bottom - totalHeight - 6f
        table.position.contains("middle") -> geometry.top + (geometry.bottom - geometry.top - totalHeight) / 2f
        else -> geometry.top + 6f
    }
    bgPaint.color = labelBg.toArgb()
    drawRect(labelBg, Offset(x0, y0), Size(totalWidth, totalHeight))
    visible.forEach { cell ->
        val merge = grid.anchor(cell.column, cell.row)
        val endColumn = merge?.endColumn ?: cell.column
        val endRow = merge?.endRow ?: cell.row
        val cx = x0 + xOffsets[cell.column]
        val cy = y0 + rowHeight * cell.row
        cell.backgroundColor?.let { background ->
            drawRect(Color(background.toInt()), Offset(cx, cy), Size(xOffsets[endColumn + 1] - xOffsets[cell.column], rowHeight * (endRow - cell.row + 1)))
        }
        textPaint.color = cell.textColor.toInt()
        drawContext.canvas.nativeCanvas.drawText(cell.text, cx + cellPad, cy + textPaint.textSize + cellPad * 0.5f, textPaint)
    }
    val border = Color(table.borderColor.toInt())
    for (boundary in 0..table.columns) for (row in 0 until table.rows) {
        if (!grid.hideVertical(boundary, row)) {
            val x = x0 + xOffsets[boundary]
            drawLine(border, Offset(x, y0 + row * rowHeight), Offset(x, y0 + (row + 1) * rowHeight), 1f)
        }
    }
    for (boundary in 0..table.rows) for (column in 0 until table.columns) {
        if (!grid.hideHorizontal(column, boundary)) {
            val y = y0 + boundary * rowHeight
            drawLine(border, Offset(x0 + xOffsets[column], y), Offset(x0 + xOffsets[column + 1], y), 1f)
        }
    }
}

/** Auto-scale for a non-overlay pane: min/max of every plotted series. */
internal fun paneRange(layers: List<IndicatorLayer>): Pair<Double, Double>? {
    var low = Double.MAX_VALUE
    var high = -Double.MAX_VALUE
    layers.filter { it.visible && !it.overlay }.forEach { layer ->
        layer.drawings.plots.forEach { plot ->
            plot.values.forEach { value ->
                if (!value.isNaN() && !value.isInfinite()) {
                    if (value < low) low = value
                    if (value > high) high = value
                }
            }
        }
        layer.drawings.hlines.forEach { line ->
            if (line.price < low) low = line.price
            if (line.price > high) high = line.price
        }
    }
    if (low > high || abs(high - low) < 1e-9) return null
    return low to high
}
