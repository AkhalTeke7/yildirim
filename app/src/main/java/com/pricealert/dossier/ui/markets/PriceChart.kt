package com.pricealert.dossier.ui.markets

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pricealert.dossier.data.local.Candle
import com.pricealert.dossier.ui.indicators.IndicatorLayer
import com.pricealert.dossier.ui.indicators.PlotGeometry
import com.pricealert.dossier.ui.indicators.drawIndicatorOverlay
import com.pricealert.dossier.ui.indicators.drawLayerBody
import com.pricealert.dossier.ui.indicators.drawPineBackgrounds
import com.pricealert.dossier.ui.indicators.paneRange
import com.pricealert.dossier.ui.theme.Dossier
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.roundToInt

/**
 * Native candle chart with TradingView-style touch handling.
 *
 * Three independent hit regions, each locked at gesture start until every finger
 * is lifted (no auto-lock to the latest candle, and a scale the user moved is
 * never reset by new data):
 *
 *  - right-hand price axis → vertical drag rescales the price only
 *  - bottom time axis      → horizontal drag changes the candle width only
 *  - plot body             → one-finger drag pans without changing either scale;
 *                            two-finger pinch zooms the time axis only
 *
 * Indicators are painted with the very same price/time transform as the candles,
 * so their boxes, labels and lines stay pinned while the user pans, zooms or
 * switches timeframe.
 */
@Composable
internal fun PriceChart(
    candles: List<Candle>,
    precision: Int,
    modifier: Modifier = Modifier,
    layers: List<IndicatorLayer> = emptyList(),
    resetKey: Any? = null,
) {
    val palette = Dossier.colors
    val density = LocalDensity.current

    // Candle width expressed as "how many bars fill the plot". Held in state so
    // new candles never change the width the user picked.
    var barsVisible by remember(resetKey) { mutableFloatStateOf(0f) }
    // Bars pushed off the right edge (0 = newest bar sits at the right edge).
    var offsetBars by remember(resetKey) { mutableFloatStateOf(0f) }
    // Explicit price scale. null = auto-fit to the visible bars.
    var userSpan by remember(resetKey) { mutableStateOf<Double?>(null) }
    var userMid by remember(resetKey) { mutableStateOf<Double?>(null) }

    val total = candles.size

    LaunchedEffect(total, resetKey) {
        if (total > 1 && barsVisible <= 0f) {
            barsVisible = minOf(total, 70).toFloat()
        }
    }

    fun boxOf(width: Float, height: Float): ChartBox = ChartBox(
        width = width,
        height = height,
        left = with(density) { 4.dp.toPx() },
        top = with(density) { 8.dp.toPx() },
        axis = with(density) { AXIS_WIDTH.toPx() },
        time = with(density) { TIME_BAND.toPx() },
    )

    fun currentWindow(): Pair<Int, Int> {
        val count = visibleCount(total, barsVisible)
        return windowRange(total, count, offsetBars)
    }

    fun currentFitted(): Pair<Double, Double> {
        val (start, end) = currentWindow()
        val slice = if (end <= start) emptyList() else candles.subList(start, end.coerceAtMost(candles.size))
        return fittedRange(slice) ?: (0.0 to 1.0)
    }

    fun activeRange(): Pair<Double, Double> = effectiveRange(currentFitted(), userSpan, userMid)

    fun resetView() {
        barsVisible = minOf(candles.size, 70).toFloat().coerceAtLeast(4f)
        offsetBars = 0f
        userSpan = null
        userMid = null
    }

    /** Re-anchors the time scale so the bar under [pivotX] stays put. */
    fun applyTimeScale(newCountRaw: Float, anchorBar: Float, pivotFraction: Float) {
        val count = visibleCount(total, barsVisible)
        if (count <= 0) return
        val newCount = newCountRaw.coerceIn(
            4f.coerceAtMost(total.toFloat()),
            total.toFloat().coerceAtLeast(4f),
        )
        val newStart = anchorBar - pivotFraction * newCount
        barsVisible = newCount
        offsetBars = (total - newStart - newCount).coerceIn(0f, (total - newCount).coerceAtLeast(0f))
    }

    fun pivotOf(box: ChartBox, x: Float): Pair<Float, Float> {
        val count = visibleCount(total, barsVisible)
        val (start, _) = windowRange(total, count, offsetBars)
        val fraction = ((x - box.left) / box.plotWidth).coerceIn(0f, 1f)
        val anchorBar = start + fraction * count
        return anchorBar to fraction
    }

    fun zoomTime(ratio: Float, pivotX: Float, box: ChartBox) {
        if (!pivotX.isFinite() || ratio <= 0f) return
        val count = visibleCount(total, barsVisible)
        val (anchorBar, fraction) = pivotOf(box, pivotX)
        applyTimeScale(count / ratio, anchorBar, fraction)
    }

    fun zoomTimeFromDrag(dx: Float, pivotX: Float, box: ChartBox) {
        val factor = exp(dx * 0.006f)
        val count = visibleCount(total, barsVisible)
        val (anchorBar, fraction) = pivotOf(box, pivotX)
        applyTimeScale(count * factor, anchorBar, fraction)
    }

    fun scalePrice(dyPixels: Float, pivotY: Float, box: ChartBox) {
        if (dyPixels == 0f) return
        val (low, span) = activeRange()
        val fittedSpan = abs(currentFitted().second - currentFitted().first).coerceAtLeast(1e-9)
        val factor = exp(dyPixels * 0.006f)
        val newSpan = (span * factor).coerceIn(fittedSpan * 0.02, fittedSpan * 40.0)
        val pivotFraction = ((box.priceBottom - pivotY) / box.priceHeight).coerceIn(0f, 1f)
        val pivotPrice = low + pivotFraction * span
        val newLow = pivotPrice - pivotFraction * newSpan
        userSpan = newSpan
        userMid = newLow + newSpan / 2.0
    }

    fun pan(dx: Float, dy: Float, box: ChartBox) {
        if (dx != 0f) {
            val (start, end) = currentWindow()
            val count = (end - start).coerceAtLeast(1)
            val barWidth = (box.plotWidth / count).coerceAtLeast(1f)
            offsetBars = (offsetBars + dx / barWidth)
                .coerceIn(0f, (total - count).toFloat().coerceAtLeast(0f))
        }
        if (dy != 0f) {
            val (low, span) = activeRange()
            // Vertical panning sets an explicit window; auto-fit stops fighting.
            val newLow = low - dy * span / box.priceHeight
            userSpan = span
            userMid = newLow + span / 2.0
        }
    }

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
    val overlayPaint = remember(density) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFE8E4DA.toInt()
            textSize = with(density) { 9.sp.toPx() }
            typeface = Typeface.create("monospace", Typeface.NORMAL)
        }
    }
    val overlayBgPaint = remember { Paint(Paint.ANTI_ALIAS_FLAG) }

    Canvas(
        modifier
            .pointerInput(resetKey) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val box = boxOf(size.width.toFloat(), size.height.toFloat())
                    // The interaction type is decided once, on the first touch, and
                    // held until the gesture ends.
                    val mode = when {
                        down.position.x > box.plotRight -> GESTURE_PRICE_AXIS
                        down.position.y > box.plotBottom -> GESTURE_TIME_AXIS
                        else -> GESTURE_BODY
                    }
                    var pinching = false
                    var lastSpan = -1f
                    do {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.filter { it.pressed }
                        if (pressed.size >= 2) {
                            val a = pressed[0].position
                            val b = pressed[1].position
                            val span = abs(a.x - b.x).coerceAtLeast(1f)
                            val pivot = (a.x + b.x) / 2f
                            if (!pinching) {
                                pinching = true
                                lastSpan = span
                            } else if (lastSpan > 1f) {
                                val ratio = (span / lastSpan).coerceIn(0.5f, 2f)
                                if (abs(ratio - 1f) > 0.002f) {
                                    // Two-finger pinch moves the time scale only:
                                    // no panning, no price rescale.
                                    zoomTime(ratio, pivot, box)
                                }
                                lastSpan = span
                            }
                            event.changes.forEach { it.consume() }
                        } else if (pressed.size == 1 && !pinching) {
                            val change = pressed.first()
                            val dx = change.position.x - change.previousPosition.x
                            val dy = change.position.y - change.previousPosition.y
                            when (mode) {
                                GESTURE_PRICE_AXIS -> scalePrice(dy, change.position.y, box)
                                GESTURE_TIME_AXIS -> zoomTimeFromDrag(dx, change.position.x, box)
                                else -> pan(dx, dy, box)
                            }
                            if (dx != 0f || dy != 0f) change.consume()
                        } else {
                            event.changes.forEach { it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                }
            }
            .pointerInput(resetKey) {
                detectTapGestures(onDoubleTap = { resetView() })
            },
    ) {
        val box = boxOf(size.width, size.height)
        val plotLeft = box.left
        val plotTop = box.top
        val plotRight = box.plotRight
        val plotBottom = box.plotBottom

        if (candles.size < 2) {
            drawContext.canvas.nativeCanvas.drawText(
                "WAITING FOR TRADINGVIEW CANDLES…",
                size.width / 2f,
                size.height / 2f,
                centerPaint,
            )
            return@Canvas
        }

        val paneLayers = layers.filter { it.visible && !it.overlay }
        val paneHeight = if (paneLayers.isNotEmpty()) (plotBottom - plotTop) * 0.26f else 0f
        val priceBottom = plotBottom - paneHeight
        val priceHeight = (priceBottom - plotTop).coerceAtLeast(1f)
        val plotWidth = box.plotWidth

        val count = visibleCount(total, barsVisible)
        val (start, end) = windowRange(total, count, offsetBars)
        if (end - start < 2) return@Canvas
        val window: List<Candle> = candles.subList(start, end)
        val fitted = fittedRange(window) ?: return@Canvas
        val range = effectiveRange(fitted, userSpan, userMid)
        val low = range.first
        val span = range.second
        val high = low + span
        fun yOf(value: Double): Float =
            priceBottom - (((value - low) / span).toFloat() * priceHeight)

        val geometry = PlotGeometry(
            left = plotLeft,
            top = plotTop,
            right = plotRight,
            bottom = priceBottom,
            startIndex = start.toFloat(),
            barWidth = plotWidth / window.size,
            candles = candles,
            yOfPrice = { value -> yOf(value) },
        )

        // Script backgrounds first (behind the candles), exactly like bgcolor().
        drawPineBackgrounds(layers, geometry)

        for (row in 0..4) {
            val y = plotTop + priceHeight * row / 4
            drawLine(palette.line, Offset(plotLeft, y), Offset(plotRight, y), strokeWidth = 1f)
            drawContext.canvas.nativeCanvas.drawText(
                formatPrice(high - span * row / 4, precision),
                plotRight + 7.dp.toPx(),
                y + 3.dp.toPx(),
                labelPaint,
            )
        }
        for (column in 0..2) {
            val x = plotLeft + plotWidth * column / 3
            drawLine(palette.lineFaint, Offset(x, plotTop), Offset(x, priceBottom), strokeWidth = 1f)
        }

        val timeFormat = SimpleDateFormat(
            if (window.last().time - window.first().time > 3L * 86_400_000L) "MMM d" else "HH:mm",
            Locale.US,
        )
        val labelEvery = (window.size / 3).coerceAtLeast(1)
        for (index in window.indices.reversed() step labelEvery) {
            val bar = window[index]
            val x = plotLeft + plotWidth * (index + 0.5f) / window.size
            val text = timeFormat.format(Date(bar.time))
            val width = labelPaint.measureText(text)
            drawContext.canvas.nativeCanvas.drawText(
                text,
                (x - width / 2f).coerceIn(plotLeft, plotRight - width),
                plotBottom + 11.dp.toPx(),
                labelPaint,
            )
        }

        val slot = plotWidth / window.size
        val bodyWidth = (slot * 0.66f).coerceAtLeast(1.6f)
        val wick = if (slot > 6f) 1.4.dp.toPx() else 1.dp.toPx()
        window.forEachIndexed { index, candle ->
            val cx = plotLeft + slot * (index + 0.5f)
            val color = if (candle.close >= candle.open) palette.up else palette.red
            drawLine(color, Offset(cx, yOf(candle.high)), Offset(cx, yOf(candle.low)), strokeWidth = wick)
            val top = minOf(yOf(candle.open), yOf(candle.close))
            val bottom = maxOf(yOf(candle.open), yOf(candle.close))
            drawRect(
                color,
                Offset(cx - bodyWidth / 2f, top),
                Size(bodyWidth, (bottom - top).coerceAtLeast(1.4.dp.toPx())),
            )
        }

        // Overlays use the same transform as the candles.
        drawIndicatorOverlay(layers, geometry, overlayPaint, overlayBgPaint)

        val lastPrice = window.last().close
        val lastY = yOf(lastPrice).coerceIn(plotTop, priceBottom)
        val tagColor = if (window.last().close < window.last().open) palette.red else palette.up
        drawLine(tagColor.copy(alpha = 0.55f), Offset(plotLeft, lastY), Offset(plotRight, lastY), strokeWidth = 1f)
        drawRect(
            tagColor,
            Offset(plotRight + 2.dp.toPx(), lastY - 8.dp.toPx()),
            Size(with(density) { AXIS_WIDTH.toPx() } - 4.dp.toPx(), 16.dp.toPx()),
        )
        drawContext.canvas.nativeCanvas.drawText(
            formatPrice(lastPrice, precision),
            plotRight + 6.dp.toPx(),
            lastY + 3.dp.toPx(),
            priceTagPaint,
        )

        // Indicators with `overlay = false` get their own auto-scaled pane.
        if (paneLayers.isNotEmpty()) {
            val paneTop = plotBottom - paneHeight + 2.dp.toPx()
            drawLine(palette.lineStrong, Offset(plotLeft, paneTop), Offset(plotRight, paneTop), strokeWidth = 1f)
            val paneExtent = (plotBottom - paneTop).coerceAtLeast(1f)
            val paneBounds = paneRange(paneLayers)
            if (paneBounds != null) {
                var paneLow = paneBounds.first
                var paneHigh = paneBounds.second
                val pad = (paneHigh - paneLow) * 0.08
                paneLow -= pad
                paneHigh += pad
                val paneSpan = (paneHigh - paneLow).coerceAtLeast(1e-9)
                val paneGeometry = PlotGeometry(
                    left = plotLeft,
                    top = paneTop,
                    right = plotRight,
                    bottom = plotBottom,
                    startIndex = start.toFloat(),
                    barWidth = plotWidth / window.size,
                    candles = candles,
                    yOfPrice = { value ->
                        plotBottom - (((value - paneLow) / paneSpan).toFloat() * paneExtent)
                    },
                )
                paneLayers.forEach { layer ->
                    drawLayerBody(layer.drawings, paneGeometry, overlayPaint, overlayBgPaint, paneMode = true)
                }
                drawContext.canvas.nativeCanvas.drawText(
                    paneLayers.joinToString(" · ") { it.title }.uppercase(Locale.US),
                    plotLeft + 3.dp.toPx(),
                    paneTop + 10.dp.toPx(),
                    labelPaint,
                )
            }
        }

        drawContext.canvas.nativeCanvas.drawText(
            if (userSpan != null) {
                String.format(Locale.US, "MANUAL SCALE · %d BARS · DOUBLE-TAP TO RESET", window.size)
            } else {
                String.format(Locale.US, "AUTO SCALE · %d BARS · DRAG AN AXIS TO SCALE", window.size)
            },
            plotLeft + 4.dp.toPx(),
            plotTop + 11.dp.toPx(),
            labelPaint,
        )
        // Region boundaries, so the three hit areas are discoverable.
        drawLine(
            palette.lineFaint,
            Offset(plotRight, plotTop),
            Offset(plotRight, size.height),
            strokeWidth = 1f,
        )
        drawLine(
            palette.lineFaint,
            Offset(plotLeft, plotBottom),
            Offset(size.width, plotBottom),
            strokeWidth = 1f,
        )
        drawContext.canvas.nativeCanvas.drawText(
            "PRICE ↕",
            plotRight + 5.dp.toPx(),
            plotTop + 24.dp.toPx(),
            labelPaint,
        )
        drawContext.canvas.nativeCanvas.drawText(
            "TIME ↔",
            plotLeft + 6.dp.toPx(),
            size.height - box.time / 3.2f,
            labelPaint,
        )
    }
}

private const val GESTURE_BODY = 0
private const val GESTURE_PRICE_AXIS = 1
private const val GESTURE_TIME_AXIS = 2

private val AXIS_WIDTH = 58.dp
private val TIME_BAND = 26.dp

/** Pixel geometry shared by the gesture handlers and the renderer. */
private class ChartBox(
    val width: Float,
    val height: Float,
    val left: Float,
    val top: Float,
    val axis: Float,
    val time: Float,
) {
    val plotRight: Float = width - axis
    val plotBottom: Float = height - time
    val plotWidth: Float = (plotRight - left).coerceAtLeast(1f)
    val priceBottom: Float = plotBottom
    val priceHeight: Float = (plotBottom - top).coerceAtLeast(1f)
}

/** Bars that fit in the plot, clamped to the data set. */
private fun visibleCount(total: Int, barsVisible: Float): Int {
    if (total <= 0) return 0
    val requested = if (barsVisible <= 0f) total.toFloat() else barsVisible
    return ceil(requested).toInt().coerceIn(minOf(4, total), total)
}

private fun windowRange(total: Int, count: Int, offset: Float): Pair<Int, Int> {
    if (total <= 0) return 0 to 0
    val safeCount = count.coerceIn(1, total)
    val end = (total - offset.roundToInt()).coerceIn(safeCount, total)
    return (end - safeCount) to end
}

private fun fittedRange(window: List<Candle>): Pair<Double, Double>? {
    if (window.isEmpty()) return null
    var low = Double.MAX_VALUE
    var high = -Double.MAX_VALUE
    window.forEach {
        if (it.low.isFinite() && it.low < low) low = it.low
        if (it.high.isFinite() && it.high > high) high = it.high
    }
    if (low > high) return null
    if (high - low < 1e-9) {
        val pad = if (high != 0.0) abs(high) * 0.001 else 1e-4
        low -= pad
        high += pad
    }
    val margin = (high - low) * 0.08
    return (low - margin) to (high + margin)
}

/** The explicit user scale wins; otherwise the visible bars define the range. */
private fun effectiveRange(
    fitted: Pair<Double, Double>,
    userSpan: Double?,
    userMid: Double?,
): Pair<Double, Double> {
    val fittedLow = fitted.first
    val fittedHigh = fitted.second
    val span = userSpan ?: (fittedHigh - fittedLow).coerceAtLeast(1e-9)
    val mid = userMid ?: ((fittedLow + fittedHigh) / 2.0)
    return (mid - span / 2.0) to span
}

private fun formatPrice(value: Double, precision: Int): String =
    String.format(Locale.US, "%.${precision}f", value)
