package com.pricealert.dossier.ui.markets

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pricealert.dossier.data.local.Candle
import com.pricealert.dossier.ui.theme.Dossier
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * Native TradingView-data chart: candles when the chart socket delivered bars,
 * otherwise a live tick line from the quote socket. Drawing it ourselves is what
 * makes the Markets card work on networks where the embeddable widget iframe
 * never loads.
 *
 * The candle view is interactive the way a real chart is: pinch to zoom between
 * "the whole series" and six candles, drag sideways to pan through history, and
 * double-tap to snap back to the latest bars.
 */
@Composable
internal fun PriceChart(
    candles: List<Candle>,
    liveSeries: List<Double>,
    precision: Int,
    modifier: Modifier = Modifier,
) {
    val palette = Dossier.colors
    val density = LocalDensity.current

    // zoom = 1 shows every bar; higher values show a narrower window.
    var zoom by remember { mutableFloatStateOf(1f) }
    // How many bars are pushed off the right edge (0 = latest bar is visible).
    var offsetBars by remember { mutableFloatStateOf(0f) }

    val labelPaint = remember(precision, palette.dim, density) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.dim.toArgb()
            textSize = with(density) { 9.sp.toPx() }
            typeface = Typeface.create("monospace", Typeface.NORMAL)
        }
    }
    val priceTagPaint = remember(palette.bg, density) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.bg.toArgb()
            textSize = with(density) { 9.sp.toPx() }
            typeface = Typeface.create("monospace", Typeface.BOLD)
        }
    }
    val centerPaint = remember(palette.muted, density) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.muted.toArgb()
            textSize = with(density) { 9.5.sp.toPx() }
            typeface = Typeface.create("monospace", Typeface.NORMAL)
            textAlign = Paint.Align.CENTER
        }
    }

    fun resetView() {
        zoom = 1f
        offsetBars = 0f
    }

    val total = candles.size
    val visibleCount = if (total > 0) ceil(total / zoom).toInt().coerceIn(6.coerceAtMost(total), total) else 0

    Canvas(
        modifier
            .pointerInput(total) {
                if (total < 2) return@pointerInput
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    var zooming = false
                    var panning = false
                    do {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.count { it.pressed }
                        // Read the live zoom state: the gesture block is only
                        // restarted when the series length changes.
                        val visNow = ceil(total / zoom).toInt()
                            .coerceIn(6.coerceAtMost(total), total)
                        val maxOff = (total - visNow).coerceAtLeast(0).toFloat()
                        if (pressed >= 2) {
                            zooming = true
                            val pinch = event.calculateZoom()
                            if (pinch.isFinite() && pinch != 1f) {
                                val nextZoom = (zoom * pinch).coerceIn(1f, (total / 6f).coerceAtLeast(1f))
                                val nextVis = ceil(total / nextZoom).toInt()
                                    .coerceIn(6.coerceAtMost(total), total)
                                val perBar = size.width.toFloat() / nextVis.coerceAtLeast(1)
                                zoom = nextZoom
                                offsetBars = (offsetBars + event.calculatePan().x / perBar)
                                    .coerceIn(0f, (total - nextVis).coerceAtLeast(0).toFloat())
                            }
                            event.changes.forEach { it.consume() }
                        } else if (!zooming) {
                            val change = event.changes.firstOrNull() ?: break
                            val dx = change.position.x - change.previousPosition.x
                            val dy = change.position.y - change.previousPosition.y
                            if (!panning && abs(dx) > 6f && abs(dx) > abs(dy) * 1.4f) panning = true
                            if (panning && dx != 0f) {
                                val perBar = size.width.toFloat() / visNow.coerceAtLeast(1)
                                offsetBars = (offsetBars + dx / perBar).coerceIn(0f, maxOff)
                                change.consume()
                            }
                        }
                    } while (event.changes.any { it.pressed })
                }
            }
            .pointerInput(total) {
                detectTapGestures(onDoubleTap = { resetView() })
            },
    ) {
        val axisWidth = 60.dp.toPx()
        val timeBand = 16.dp.toPx()
        val plotLeft = 3.dp.toPx()
        val plotTop = 8.dp.toPx()
        val plotRight = (size.width - axisWidth).coerceAtLeast(plotLeft + 12f)
        val plotBottom = (size.height - timeBand).coerceAtLeast(plotTop + 12f)
        val plotWidth = plotRight - plotLeft
        val plotHeight = plotBottom - plotTop

        val useCandles = candles.size >= 2

        if (!useCandles && liveSeries.isEmpty()) {
            drawContext.canvas.nativeCanvas.drawText(
                "WAITING FOR TRADINGVIEW DATA…",
                size.width / 2f,
                size.height / 2f,
                centerPaint,
            )
            return@Canvas
        }

        // The visible candle window follows the zoom/pan state.
        val window: List<Candle>
        if (useCandles) {
            val count = visibleCount.coerceAtMost(candles.size)
            val end = (candles.size - offsetBars.roundToInt()).coerceIn(count, candles.size)
            window = candles.subList(end - count, end)
        } else {
            window = emptyList()
        }
        val closes = if (useCandles) window.map { it.close } else liveSeries
        if (closes.isEmpty()) return@Canvas

        val highs = if (useCandles) window.map { it.high } else liveSeries
        val lows = if (useCandles) window.map { it.low } else liveSeries
        var low = lows.minOrNull() ?: return@Canvas
        var high = highs.maxOrNull() ?: return@Canvas
        if (!low.isFinite() || !high.isFinite()) return@Canvas
        if (high - low < 1e-9) {
            val pad = if (high != 0.0) abs(high) * 0.001 else 1e-4
            low -= pad
            high += pad
        }
        val margin = (high - low) * 0.09
        low -= margin
        high += margin
        val span = high - low
        fun yOf(value: Double): Float =
            plotBottom - (((value - low) / span).toFloat() * plotHeight)

        for (row in 0..4) {
            val y = plotTop + plotHeight * row / 4
            drawLine(palette.line, Offset(plotLeft, y), Offset(plotRight, y), strokeWidth = 1f)
            val price = high - span * row / 4
            drawContext.canvas.nativeCanvas.drawText(
                formatPrice(price, precision),
                plotRight + 7.dp.toPx(),
                y + 3.dp.toPx(),
                labelPaint,
            )
        }
        for (column in 0..2) {
            val x = plotLeft + plotWidth * column / 3
            drawLine(palette.lineFaint, Offset(x, plotTop), Offset(x, plotBottom), strokeWidth = 1f)
        }

        val timeFormat = SimpleDateFormat(
            if (useCandles && window.last().time - window.first().time > 3L * 86_400_000L) "MMM d" else "HH:mm",
            Locale.US,
        )
        val labelled = if (useCandles) window else emptyList()
        if (labelled.isNotEmpty()) {
            val labelEvery = (labelled.size / 3).coerceAtLeast(1)
            for (index in labelled.indices.reversed() step labelEvery) {
                val bar = labelled[index]
                val x = plotLeft + plotWidth * (index + 0.5f) / labelled.size
                val text = timeFormat.format(Date(bar.time))
                val width = labelPaint.measureText(text)
                drawContext.canvas.nativeCanvas.drawText(
                    text,
                    (x - width / 2f).coerceIn(plotLeft, plotRight - width),
                    plotBottom + 10.dp.toPx(),
                    labelPaint,
                )
            }
        }

        if (useCandles) {
            val slot = plotWidth / window.size
            val bodyWidth = (slot * 0.66f).coerceAtLeast(1.6f)
            val wick = if (slot > 6f) 1.4.dp.toPx() else 1.dp.toPx()
            window.forEachIndexed { index, candle ->
                val cx = plotLeft + slot * (index + 0.5f)
                val color = if (candle.close >= candle.open) palette.up else palette.red
                drawLine(
                    color,
                    Offset(cx, yOf(candle.high)),
                    Offset(cx, yOf(candle.low)),
                    strokeWidth = wick,
                )
                val top = minOf(yOf(candle.open), yOf(candle.close))
                val bottom = maxOf(yOf(candle.open), yOf(candle.close))
                drawRect(
                    color,
                    Offset(cx - bodyWidth / 2f, top),
                    Size(bodyWidth, (bottom - top).coerceAtLeast(1.4.dp.toPx())),
                )
            }
        } else if (liveSeries.size == 1) {
            // A single price still gets a line, so the card shows the level it
            // knows instead of an empty plot.
            val y = yOf(liveSeries.first())
            drawLine(palette.up.copy(alpha = 0.75f), Offset(plotLeft, y), Offset(plotRight, y), strokeWidth = 1.8.dp.toPx())
            drawCircle(palette.up, radius = 2.6.dp.toPx(), center = Offset(plotRight, y))
            drawContext.canvas.nativeCanvas.drawText(
                "LIVE PRICE · WAITING FOR A SECOND TICK",
                plotLeft + 4.dp.toPx(),
                plotTop + 11.dp.toPx(),
                labelPaint,
            )
            drawContext.canvas.nativeCanvas.drawText(
                formatPrice(liveSeries.first(), precision),
                plotLeft + plotWidth / 2f,
                y - 5.dp.toPx(),
                labelPaint,
            )
        } else {
            val path = Path()
            val fill = Path()
            val step = plotWidth / (liveSeries.size - 1).coerceAtLeast(1)
            liveSeries.forEachIndexed { index, value ->
                val x = plotLeft + step * index
                val y = yOf(value)
                if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            fill.addPath(path)
            fill.lineTo(plotRight, plotBottom)
            fill.lineTo(plotLeft, plotBottom)
            fill.close()
            drawPath(fill, palette.up.copy(alpha = 0.10f))
            drawPath(path, palette.bone, style = Stroke(width = 1.8.dp.toPx()))
            val lastY = yOf(liveSeries.last())
            drawCircle(palette.up, radius = 2.6.dp.toPx(), center = Offset(plotRight, lastY))
            drawContext.canvas.nativeCanvas.drawText(
                "TICK CHART · NO CANDLES",
                plotLeft + 4.dp.toPx(),
                plotTop + 11.dp.toPx(),
                labelPaint,
            )
        }

        val lastPrice = closes.last()
        val lastY = yOf(lastPrice).coerceIn(plotTop, plotBottom)
        val tagColor = if (useCandles && window.last().close < window.last().open) palette.red else palette.up
        drawLine(tagColor.copy(alpha = 0.55f), Offset(plotLeft, lastY), Offset(plotRight, lastY), strokeWidth = 1f)
        drawRect(
            tagColor,
            Offset(plotRight + 2.dp.toPx(), lastY - 7.dp.toPx()),
            Size(axisWidth - 4.dp.toPx(), 14.dp.toPx()),
        )
        drawContext.canvas.nativeCanvas.drawText(
            formatPrice(lastPrice, precision),
            plotRight + 6.dp.toPx(),
            lastY + 3.dp.toPx(),
            priceTagPaint,
        )

        if (useCandles) {
            val badge = when {
                offsetBars > 0.5f -> "${(total.toFloat() / visibleCount).coerceAtLeast(1f).let { String.format(Locale.US, "%.1f", it) }}× · ${window.size} bars · panned"
                zoom > 1.01f -> String.format(Locale.US, "%.1f× · %d bars", total.toFloat() / visibleCount, window.size)
                else -> "PINCH TO ZOOM · DRAG TO PAN"
            }
            drawContext.canvas.nativeCanvas.drawText(
                badge,
                plotLeft + 4.dp.toPx(),
                plotTop + 11.dp.toPx(),
                labelPaint,
            )
        }
    }
}

private fun formatPrice(value: Double, precision: Int): String =
    String.format(Locale.US, "%,.${precision}f", value)
