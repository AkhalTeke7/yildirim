package com.pricealert.dossier.ui.markets

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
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
 * The candle view is interactive the way a real chart is: a sideways pinch zooms
 * the time axis (whole series .. six candles), an up/down pinch zooms the price
 * axis on its own, dragging walks through history or the price band, and a
 * double-tap snaps everything back to the latest bars.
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

    // Horizontal zoom: 1 shows every bar, higher values show a narrower time window.
    var zoomX by remember { mutableFloatStateOf(1f) }
    // How many bars are pushed off the right edge (0 = latest bar is visible).
    var offsetBars by remember { mutableFloatStateOf(0f) }
    // Vertical zoom on the price axis: 1 fits the window, >1 zooms into the range.
    var zoomY by remember { mutableFloatStateOf(1f) }
    // Vertical pan, expressed as a fraction of the fitted price span.
    var priceShift by remember { mutableFloatStateOf(0f) }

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
        zoomX = 1f
        offsetBars = 0f
        zoomY = 1f
        priceShift = 0f
    }

    val total = candles.size
    val visibleCount = if (total > 0) {
        ceil(total / zoomX).toInt().coerceIn(6.coerceAtMost(total), total)
    } else 0

    Canvas(
        modifier
            .pointerInput(total) {
                if (total < 2) return@pointerInput
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    var pinching = false
                    // Which axis a one-finger drag is moving: 1 = time, -1 = price.
                    var axis = 0
                    // Finger separation from the previous event, used to tell a
                    // horizontal pinch from a vertical one.
                    var lastSpanX = -1f
                    var lastSpanY = -1f
                    do {
                        val event = awaitPointerEvent()
                        val pointers = event.changes.filter { it.pressed }
                        if (pointers.size >= 2) {
                            pinching = true
                            val first = pointers[0].position
                            val second = pointers[1].position
                            val spanX = abs(first.x - second.x)
                            val spanY = abs(first.y - second.y)
                            if (lastSpanX > 1f && lastSpanY > 1f) {
                                val ratioX = spanX / lastSpanX
                                val ratioY = spanY / lastSpanY
                                val moveX = abs(ratioX - 1f)
                                val moveY = abs(ratioY - 1f)
                                // Like TradingView: fingers spreading sideways zoom
                                // time only, spreading vertically zoom the price
                                // scale only, and a diagonal pinch goes to the
                                // axis that moved more.
                                if (moveX > 0.004f || moveY > 0.004f) {
                                    if (moveX >= moveY && ratioX.isFinite() && ratioX > 0f) {
                                        zoomX = (zoomX * ratioX)
                                            .coerceIn(1f, (total / 6f).coerceAtLeast(1f))
                                    } else if (ratioY.isFinite() && ratioY > 0f) {
                                        zoomY = (zoomY * ratioY).coerceIn(0.35f, 12f)
                                    }
                                }
                            }
                            lastSpanX = spanX
                            lastSpanY = spanY
                            // Two-finger drag pans both axes, exactly like the
                            // widget's own chart.
                            val pan = event.calculatePan()
                            if (pan.x != 0f) {
                                val visNow = ceil(total / zoomX).toInt()
                                    .coerceIn(6.coerceAtMost(total), total)
                                val perBar = size.width.toFloat() / visNow.coerceAtLeast(1)
                                val maxOff = (total - visNow).coerceAtLeast(0).toFloat()
                                offsetBars = (offsetBars + pan.x / perBar).coerceIn(0f, maxOff)
                            }
                            if (pan.y != 0f) {
                                priceShift = (priceShift + pan.y / size.height.coerceAtLeast(1))
                                    .coerceIn(-4f, 4f)
                            }
                            event.changes.forEach { it.consume() }
                        } else if (!pinching) {
                            val change = event.changes.firstOrNull() ?: break
                            val dx = change.position.x - change.previousPosition.x
                            val dy = change.position.y - change.previousPosition.y
                            if (axis == 0) {
                                if (abs(dx) > 6f && abs(dx) > abs(dy) * 1.2f) axis = 1
                                else if (abs(dy) > 6f && abs(dy) > abs(dx) * 1.2f) axis = -1
                            }
                            if (axis == 1 && dx != 0f) {
                                val visNow = ceil(total / zoomX).toInt()
                                    .coerceIn(6.coerceAtMost(total), total)
                                val perBar = size.width.toFloat() / visNow.coerceAtLeast(1)
                                val maxOff = (total - visNow).coerceAtLeast(0).toFloat()
                                offsetBars = (offsetBars + dx / perBar).coerceIn(0f, maxOff)
                                change.consume()
                            } else if (axis == -1 && dy != 0f) {
                                priceShift = (priceShift + dy / size.height.coerceAtLeast(1))
                                    .coerceIn(-4f, 4f)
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
        val fittedSpan = high - low
        val center = (low + high) / 2.0
        // Vertical zoom narrows or widens the visible price band; the shift pans it.
        val span = (fittedSpan / zoomY).coerceAtLeast(1e-12)
        low = center - span / 2.0 + priceShift * fittedSpan
        high = low + span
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
                zoomX > 1.01f || zoomY > 1.01f || offsetBars > 0.5f || priceShift != 0f ->
                    String.format(
                        Locale.US,
                        "X %.1f× · Y %.1f× · %d bars · DOUBLE-TAP TO RESET",
                        total.toFloat() / visibleCount,
                        zoomY,
                        window.size,
                    )
                else -> "PINCH SIDEWAYS TO ZOOM TIME · UP/DOWN FOR PRICE"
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
