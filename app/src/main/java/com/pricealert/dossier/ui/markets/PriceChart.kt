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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.res.ResourcesCompat
import com.pricealert.dossier.R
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
 *  - plot body             → one-finger drag pans the chart with the finger;
 *                            two-finger pinch zooms the time axis only
 *
 * Everything is clipped to the plot rectangle, and the newest candle keeps a
 * configurable gap from the right edge so it is never hidden behind the axis.
 *
 * Drawing tools ([DrawingTool]) turn a drag into a trend line, horizontal line,
 * vertical line or box; the eraser removes the nearest one.
 */
@Composable
internal fun PriceChart(
    candles: List<Candle>,
    precision: Int,
    modifier: Modifier = Modifier,
    layers: List<IndicatorLayer> = emptyList(),
    resetKey: Any? = null,
    bullColor: Long? = null,
    bearColor: Long? = null,
    drawings: List<ChartDrawing> = emptyList(),
    tool: DrawingTool = DrawingTool.NONE,
    onAddDrawing: (ChartDrawing) -> Unit = {},
    onRemoveDrawing: (ChartDrawing) -> Unit = {},
    /** Shown in the chart watermark and the top-left legend (`OANDA:XAUUSD`). */
    symbol: String = "",
    /** Timeframe shortcode for the legend (`15M`, `1H`…). */
    timeframeLabel: String = "",
    /** Length of one bar in ms; 0 disables the bar-close countdown. */
    intervalMs: Long = 0L,
    /** Which surface to paint: `steel` (light) or `night` (dark). */
    skinId: String = "steel",
    /**
     * Price of the alert line being placed. Drawn with the chart's own price
     * transform, so the chip value and the pixel row can never disagree.
     */
    alertLine: Double? = null,
    /** When set, tap/drag on the plot reports the price under the finger. */
    onPlaceAlert: ((Double) -> Unit)? = null,
) {
    val palette = Dossier.colors
    val density = LocalDensity.current
    val context = LocalContext.current
    // The terminal's scales and legend are set in JetBrains Mono; the app ships
    // the variable font, so the canvas can use the real thing, not `monospace`.
    val mono = remember(context) {
        runCatching { ResourcesCompat.getFont(context, R.font.jetbrains_mono_variable) }
            .getOrNull() ?: Typeface.MONOSPACE
    }
    val monoBold = remember(mono) { Typeface.create(mono, Typeface.BOLD) }
    val skin = OpenChartSkin.of(skinId)
    val bull = bullColor?.let { Color(it) } ?: skin.bull.let { Color(it) }
    val bear = bearColor?.let { Color(it) } ?: skin.bear.let { Color(it) }

    // Candle width expressed as "how many bars fill the plot". Held in state so
    // new candles never change the width the user picked.
    var barsVisible by remember(resetKey) { mutableFloatStateOf(0f) }
    // Bars pushed off the right edge (0 = newest bar sits at the right edge).
    var offsetBars by remember(resetKey) { mutableFloatStateOf(0f) }
    // Explicit price scale. null = auto-fit to the visible bars.
    var userSpan by remember(resetKey) { mutableStateOf<Double?>(null) }
    var userMid by remember(resetKey) { mutableStateOf<Double?>(null) }
    // In-progress drawing while the finger is down.
    var draft by remember(resetKey) { mutableStateOf<ChartDrawing?>(null) }
    // Crosshair (long-press), exactly like the terminal: dashed lines, a chewed
    // price chip on the axis and a time chip on the time scale.
    var crosshair by remember(resetKey) { mutableStateOf<Offset?>(null) }
    // Wall clock, only while a countdown is on screen.
    var nowTick by remember(resetKey) { mutableStateOf(System.currentTimeMillis()) }

    LaunchedEffect(intervalMs) {
        if (intervalMs <= 0L) return@LaunchedEffect
        while (true) {
            nowTick = System.currentTimeMillis()
            kotlinx.coroutines.delay(1_000L)
        }
    }

    val total = candles.size

    LaunchedEffect(total, resetKey) {
        if (total > 1 && barsVisible <= 0f) {
            barsVisible = minOf(total, 70).toFloat()
        }
    }

    fun boxOf(width: Float, height: Float): ChartBox = ChartBox(
        width = width,
        height = height,
        left = with(density) { 6.dp.toPx() },
        top = with(density) { 8.dp.toPx() },
        axis = with(density) { AXIS_WIDTH.toPx() },
        time = with(density) { TIME_BAND.toPx() },
    )

    fun currentWindow(): Pair<Int, Int> {
        val count = visibleCount(total, barsVisible)
        return windowRange(total, count, offsetBars)
    }

    /** Pixel shift (in bars) when the viewport is panned into empty space. */
    fun panShift(count: Int, start: Int): Float =
        start - (total - count - offsetBars)

    /**
     * Empty slots reserved at the right edge so the live candle is not glued to
     * the price axis. It melts away as soon as the user scrolls back in time.
     */
    fun gapBars(): Float =
        RIGHT_GAP_BARS * (1f - (offsetBars / RIGHT_GAP_BARS).coerceIn(0f, 1f))

    fun slotOf(box: ChartBox, count: Int): Float =
        (box.plotWidth / (count.coerceAtLeast(1) + gapBars())).coerceAtLeast(0.5f)

    fun currentFitted(): Pair<Double, Double> {
        val (start, end) = currentWindow()
        val slice = if (end <= start) emptyList() else candles.subList(start, end.coerceAtMost(candles.size))
        return fittedRange(slice) ?: (0.0 to 1.0)
    }

    /** Visible price range as (low, span). */
    fun activeRange(): Pair<Double, Double> =
        effectiveRange(currentFitted(), userSpan, userMid)

    val hasPanes = layers.any { it.visible && !it.overlay }
    val hasVolume = candles.any { it.volume > 0.0 }
    // The armed/cancelled alert placement must be visible to the long-lived
    // gesture coroutines, which are keyed, not restarted on every recomposition.
    val placeAlertState by rememberUpdatedState(onPlaceAlert)
    // The drawing gesture below lives in a `pointerInput` that is only restarted
    // for the tool and the reset key, so it must read the callbacks through state.
    // A lambda captured at composition closes over the drawing list of that
    // moment: every new stroke would then rebuild that old list plus itself and
    // silently replace the previous drawing. That is why only one shape could be
    // drawn; reading the latest callback keeps appending instead.
    val addDrawingState by rememberUpdatedState(onAddDrawing)
    val removeDrawingState by rememberUpdatedState(onRemoveDrawing)

    /**
     * Screen row → price, using the same band the candles are drawn in. Every
     * hit test, drawing anchor and the alert line go through this, so a line is
     * always exactly where its value says it is.
     */
    fun priceAt(box: ChartBox, y: Float): Double? {
        val band = priceBand(box, hasPanes, hasVolume)
        val extent = band.bottom - band.top
        if (extent < 2f) return null
        val (low, span) = activeRange()
        val clamped = y.coerceIn(band.top, band.bottom)
        return low + ((band.bottom - clamped) / extent).toDouble() * span
    }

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
        val maxOffset = (total - newCount).coerceAtLeast(0f)
        val slack = newCount * 0.75f
        offsetBars = (total - newStart - newCount).coerceIn(-slack, maxOffset + slack)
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

    /**
     * Dragging the price axis down zooms out (the range grows); dragging up
     * zooms in. This is the inverse of the old behaviour and matches the web.
     */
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

    /** The chart follows the finger: drag down and the candles move down too. */
    fun pan(dx: Float, dy: Float, box: ChartBox) {
        if (dx != 0f) {
            val (start, end) = currentWindow()
            val count = (end - start).coerceAtLeast(1)
            val barWidth = slotOf(box, count)
            val maxOffset = (total - count).toFloat().coerceAtLeast(0f)
            val slack = count * 0.75f
            offsetBars = (offsetBars + dx / barWidth).coerceIn(-slack, maxOffset + slack)
        }
        if (dy != 0f) {
            val (low, span) = activeRange()
            // Vertical panning sets an explicit window; auto-fit stops fighting.
            val newLow = low + dy * span / box.priceHeight
            userSpan = span
            userMid = newLow + span / 2.0
        }
    }

    /** Screen point → (bar time, price). Null when there is nothing to map onto. */
    fun pointOf(position: Offset, box: ChartBox): Pair<Long, Double>? {
        if (total < 2) return null
        val (start, end) = currentWindow()
        val count = end - start
        if (count < 2) return null
        val slot = slotOf(box, count)
        val shift = panShift(count, start)
        val index = start + ((position.x - box.left) / slot) - 0.5f - shift
        val barIndex = index.roundToInt().coerceIn(0, total - 1)
        val band = priceBand(box, hasPanes, hasVolume)
        val (low, span) = activeRange()
        val y = position.y.coerceIn(band.top, band.bottom)
        val price = low + ((band.bottom - y) / (band.bottom - band.top)).toDouble() * span
        return candles[barIndex].time to price
    }

    fun buildDrawing(kind: DrawingTool, a: Pair<Long, Double>, b: Pair<Long, Double>): ChartDrawing =
        when (kind) {
            DrawingTool.HLINE -> ChartDrawing(
                id = drawingId(), tool = kind, t1 = a.first, p1 = b.second, t2 = a.first, p2 = b.second,
            )
            DrawingTool.VLINE -> ChartDrawing(
                id = drawingId(), tool = kind, t1 = b.first, p1 = a.second, t2 = b.first, p2 = a.second,
            )
            else -> ChartDrawing(
                id = drawingId(), tool = kind, t1 = a.first, p1 = a.second, t2 = b.first, p2 = b.second,
            )
        }

    /** Nearest drawing under a tap, within a thumb-sized radius. */
    fun hitTest(position: Offset, box: ChartBox): ChartDrawing? {
        val (start, end) = currentWindow()
        val count = end - start
        if (count < 2) return null
        val slot = slotOf(box, count)
        val (low, span) = activeRange()
        val band = priceBand(box, hasPanes, hasVolume)
        val shift = panShift(count, start)
        fun xOf(time: Long): Float = box.left + slot * (indexOfTime(candles, time) - start + 0.5f + shift)
        fun yOf(price: Double): Float =
            band.bottom - (((price - low) / span).toFloat() * (band.bottom - band.top))

        val threshold = with(density) { 20.dp.toPx() }
        var best: ChartDrawing? = null
        var bestDistance = Float.MAX_VALUE
        drawings.forEach { d ->
            val distance = when (d.tool) {
                DrawingTool.HLINE -> abs(position.y - yOf(d.p1))
                DrawingTool.VLINE -> abs(position.x - xOf(d.t1))
                DrawingTool.TREND -> distanceToSegment(
                    position,
                    Offset(xOf(d.t1), yOf(d.p1)),
                    Offset(xOf(d.t2), yOf(d.p2)),
                )
                DrawingTool.RECT -> {
                    val x1 = minOf(xOf(d.t1), xOf(d.t2))
                    val x2 = maxOf(xOf(d.t1), xOf(d.t2))
                    val y1 = minOf(yOf(d.p1), yOf(d.p2))
                    val y2 = maxOf(yOf(d.p1), yOf(d.p2))
                    minOf(
                        minOf(
                            distanceToSegment(position, Offset(x1, y1), Offset(x2, y1)),
                            distanceToSegment(position, Offset(x1, y2), Offset(x2, y2)),
                        ),
                        minOf(
                            distanceToSegment(position, Offset(x1, y1), Offset(x1, y2)),
                            distanceToSegment(position, Offset(x2, y1), Offset(x2, y2)),
                        ),
                    )
                }
                else -> Float.MAX_VALUE
            }
            if (distance < threshold && distance < bestDistance) {
                bestDistance = distance
                best = d
            }
        }
        return best
    }

    // Axis / legend typography follows the terminal: JetBrains Mono everywhere,
    // 9.5sp on the scales and 10–12sp in the legend.
    val axisPaint = remember(density, mono, monoBold) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = skin.axisText.toArgb()
            textSize = with(density) { 9.5.sp.toPx() }
            typeface = mono
        }
    }
    val axisPaintRight = remember(density, mono, monoBold) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = skin.axisText.toArgb()
            textSize = with(density) { 9.5.sp.toPx() }
            typeface = mono
            textAlign = Paint.Align.RIGHT
        }
    }
    val chipPaint = remember(density, mono, monoBold) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = skin.chipText.toArgb()
            textSize = with(density) { 9.sp.toPx() }
            typeface = monoBold
        }
    }
    val chipPaintCenter = remember(density, mono, monoBold) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = skin.chipText.toArgb()
            textSize = with(density) { 9.sp.toPx() }
            typeface = monoBold
            textAlign = Paint.Align.CENTER
        }
    }
    val watermarkPaint = remember(density, mono, monoBold) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = skin.watermark.toArgb()
            textSize = with(density) { 30.sp.toPx() }
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
    }
    val legendTitlePaint = remember(density, mono, monoBold) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = skin.legendTitle.toArgb()
            textSize = with(density) { 12.sp.toPx() }
            typeface = monoBold
        }
    }
    val legendTfPaint = remember(density, mono, monoBold) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = skin.axisText.toArgb()
            textSize = with(density) { 10.sp.toPx() }
            typeface = mono
        }
    }
    val legendLabelPaint = remember(density, mono, monoBold) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = skin.legendLabel.toArgb()
            textSize = with(density) { 9.5.sp.toPx() }
            typeface = mono
        }
    }
    val legendValuePaint = remember(density, mono, monoBold) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = with(density) { 9.5.sp.toPx() }
            typeface = monoBold
        }
    }
    val emptyPaint = remember(density, mono, monoBold) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = skin.axisText.toArgb()
            textSize = with(density) { 9.5.sp.toPx() }
            typeface = mono
            textAlign = Paint.Align.CENTER
        }
    }
    val overlayPaint = remember(density, mono, monoBold) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFE8E4DA.toInt()
            textSize = with(density) { 9.sp.toPx() }
            typeface = mono
        }
    }
    val overlayBgPaint = remember { Paint(Paint.ANTI_ALIAS_FLAG) }

    Canvas(
        modifier
            // Nothing may escape the card: drawings, labels and indicator tables are
            // all clipped to this canvas.
            .clipToBounds()
            .pointerInput(resetKey, tool, onPlaceAlert != null) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val box = boxOf(size.width.toFloat(), size.height.toFloat())

                    if (tool != DrawingTool.NONE && tool != DrawingTool.ERASER) {
                        val anchor = pointOf(down.position, box) ?: return@awaitEachGesture
                        var current = buildDrawing(tool, anchor, anchor)
                        draft = current
                        do {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.pressed } ?: event.changes.first()
                            pointOf(change.position, box)?.let { point ->
                                current = buildDrawing(tool, anchor, point)
                                draft = current
                            }
                            change.consume()
                        } while (event.changes.any { it.pressed })
                        draft = null
                        addDrawingState(current)
                        // The tool stays armed on purpose: drawing several shapes
                        // in a row is the normal case, and the strip has its own
                        // way to switch back to cursor mode.
                        return@awaitEachGesture
                    }

                    // The interaction type is decided once, on the first touch, and
                    // held until the gesture ends.
                    val mode = when {
                        down.position.x > box.plotRight -> GESTURE_PRICE_AXIS
                        down.position.y > box.plotBottom -> GESTURE_TIME_AXIS
                        else -> GESTURE_BODY
                    }
                    // Any drag or pinch puts the crosshair away: it is a tap
                    // gesture in this chart, the way TradingView's mobile app
                    // treats it (tap = inspect, drag = pan).
                    crosshair = null

                    // Placing an alert line: the finger reports the price under
                    // itself on the chart's own scale, so the line, the chip and
                    // the field in the panel always agree.
                    val placeAlert = placeAlertState
                    if (placeAlert != null && mode == GESTURE_BODY) {
                        priceAt(box, down.position.y)?.let(placeAlert)
                        do {
                            val event = awaitPointerEvent()
                            event.changes.firstOrNull { it.pressed }?.let { change ->
                                priceAt(box, change.position.y)?.let(placeAlert)
                            }
                            event.changes.forEach { it.consume() }
                        } while (event.changes.any { it.pressed })
                        return@awaitEachGesture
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
            .pointerInput(resetKey, tool, drawings) {
                if (tool == DrawingTool.ERASER) {
                    detectTapGestures { position ->
                        val box = boxOf(size.width.toFloat(), size.height.toFloat())
                        hitTest(position, box)?.let { removeDrawingState(it) }
                    }
                }
            }
            .pointerInput(resetKey, tool, onPlaceAlert != null) {
                if (tool == DrawingTool.NONE && onPlaceAlert == null) {
                    detectTapGestures(
                        // Tap the plot to drop the crosshair there (and to read
                        // that bar's OHLC in the legend); tap again to dismiss.
                        onTap = { position ->
                            val box = boxOf(size.width.toFloat(), size.height.toFloat())
                            val inside = position.x < box.plotRight && position.y < box.plotBottom
                            crosshair = if (crosshair == null && inside) position else null
                        },
                        onDoubleTap = { resetView() },
                    )
                }
            },
    ) {
        val box = boxOf(size.width, size.height)
        val plotLeft = box.left
        val plotTop = box.top
        val plotRight = box.plotRight
        val plotBottom = box.plotBottom

        // The plot is its own surface (the terminal's near-black panel), so it is
        // painted even before the first candle arrives.
        drawRect(skin.background)

        if (candles.size < 2) {
            drawContext.canvas.nativeCanvas.drawText(
                "WAITING FOR CANDLES…",
                size.width / 2f,
                size.height / 2f,
                emptyPaint,
            )
            return@Canvas
        }

        val paneLayers = layers.filter { it.visible && !it.overlay }
        val frameHeight = (plotBottom - plotTop).coerceAtLeast(1f)
        val paneHeight = if (paneLayers.isNotEmpty()) frameHeight * 0.26f else 0f
        val indBottom = plotBottom - paneHeight

        // Terminal price-scale margins come from the one shared helper the
        // gestures use too (air above, volume lane below).
        val band = priceBand(box, paneLayers.isNotEmpty(), hasVolume)
        val priceTop = band.top
        val priceBottom = band.bottom
        val priceHeight = (priceBottom - priceTop).coerceAtLeast(1f)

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

        val slot = plotWidth / (window.size + gapBars())
        val shift = panShift(count, start)
        val geometry = PlotGeometry(
            left = plotLeft,
            top = priceTop,
            right = plotRight,
            bottom = priceBottom,
            startIndex = start.toFloat() - shift,
            barWidth = slot,
            candles = candles,
            yOfPrice = { value -> yOf(value) },
        )

        val nativeCanvas = drawContext.canvas.nativeCanvas
        val dotted = PathEffect.dashPathEffect(floatArrayOf(1f, 4f), 0f)
        val dashed = PathEffect.dashPathEffect(floatArrayOf(4f, 4f), 0f)
        val axisWidthPx = with(density) { AXIS_WIDTH.toPx() }
        val chipHeight = with(density) { 15.dp.toPx() }
        val chipRadius = CornerRadius(with(density) { 3.dp.toPx() })

        // Grid: dotted, low contrast, exactly like the terminal.
        for (row in 0..4) {
            val y = priceTop + priceHeight * row / 4
            drawLine(
                skin.grid,
                Offset(plotLeft, y),
                Offset(plotRight, y),
                strokeWidth = 1f,
                pathEffect = dotted,
            )
        }

        // Script backgrounds first (behind the candles), exactly like bgcolor().
        clipRect(left = plotLeft, top = priceTop, right = plotRight, bottom = priceBottom) {
            drawPineBackgrounds(layers, geometry)
        }

        // Symbol watermark, centred in the price area and barely there.
        if (symbol.isNotBlank()) {
            nativeCanvas.drawText(
                symbol.substringAfter(':'),
                (plotLeft + plotRight) / 2f,
                (priceTop + priceBottom) / 2f + with(density) { 8.dp.toPx() },
                watermarkPaint,
            )
        }

        // Volume lane: candle-coloured columns at 18%, scaled to the window peak.
        // It occupies everything between the candle band and the indicator pane.
        val volumeLane = if (hasVolume) (indBottom - priceBottom).coerceAtLeast(1f) else 0f
        if (volumeLane > 0f) {
            val peak = window.maxOf { it.volume }
            if (peak > 0.0) {
                val barWidth = (slot * 0.66f).coerceAtLeast(1.6f)
                window.forEachIndexed { index, candle ->
                    val height = (candle.volume / peak * volumeLane * 0.88).toFloat()
                    if (height <= 0f) return@forEachIndexed
                    val cx = plotLeft + slot * (index + 0.5f + shift)
                    val tint = if (candle.close >= candle.open) bull else bear
                    drawRect(
                        tint.copy(alpha = OpenChartSkin.VOLUME_ALPHA),
                        Offset(cx - barWidth / 2f, indBottom - height),
                        Size(barWidth, height),
                    )
                }
            }
        }

        clipRect(left = plotLeft, top = priceTop, right = plotRight, bottom = priceBottom) {
            val bodyWidth = (slot * 0.66f).coerceAtLeast(1.6f)
            val wick = if (slot > 6f) 1.4.dp.toPx() else 1.dp.toPx()
            window.forEachIndexed { index, candle ->
                val cx = plotLeft + slot * (index + 0.5f + shift)
                val color = if (candle.close >= candle.open) bull else bear
                drawLine(color, Offset(cx, yOf(candle.high)), Offset(cx, yOf(candle.low)), strokeWidth = wick)
                val top = minOf(yOf(candle.open), yOf(candle.close))
                val bottom = maxOf(yOf(candle.open), yOf(candle.close))
                val bodyHeight = (bottom - top).coerceAtLeast(1.4.dp.toPx())
                if (candle.close >= candle.open && bodyWidth > 3f) {
                    drawRect(
                        color,
                        Offset(cx - bodyWidth / 2f, top),
                        Size(bodyWidth, bodyHeight),
                        style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.4.dp.toPx()),
                    )
                } else {
                    drawRect(
                        color,
                        Offset(cx - bodyWidth / 2f, top),
                        Size(bodyWidth, bodyHeight),
                    )
                }
            }

            // Overlays use the same transform as the candles.
            drawIndicatorOverlay(layers, geometry, overlayPaint, overlayBgPaint)

            // User drawings, including the one being dragged right now.
            val visibleDrawings = if (draft != null) drawings + draft!! else drawings
            visibleDrawings.forEach { drawing ->
                drawOneDrawing(
                    drawing = drawing,
                    candles = candles,
                    start = start,
                    shift = shift,
                    slot = slot,
                    plotLeft = plotLeft,
                    plotRight = plotRight,
                    plotTop = priceTop,
                    plotBottom = priceBottom,
                    color = palette.bone,
                    yOf = { value -> yOf(value) },
                    thin = false,
                )
            }
        }

        // Last price: a dashed guide plus the price chip on the axis.
        val last = window.last()
        val lastPrice = last.close
        val lastY = yOf(lastPrice).coerceIn(priceTop, priceBottom)
        val tagColor = if (last.close < last.open) bear else bull
        drawLine(
            tagColor.copy(alpha = 0.85f),
            Offset(plotLeft, lastY),
            Offset(plotRight, lastY),
            strokeWidth = 1f,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(1f, 3f), 0f),
        )
        val chipTop = (lastY - chipHeight / 2f)
            .coerceIn(plotTop, (size.height - chipHeight).coerceAtLeast(plotTop))
        drawRoundRect(
            tagColor,
            Offset(plotRight + 2.dp.toPx(), chipTop),
            Size((axisWidthPx - 4.dp.toPx()).coerceAtLeast(1f), chipHeight),
            cornerRadius = chipRadius,
        )
        val tagText = formatPrice(lastPrice, precision)
        nativeCanvas.drawText(
            tagText,
            fitTextX(chipPaint, tagText, start = plotRight + 6.dp.toPx(), width = size.width),
            chipTop + chipHeight * 0.72f,
            chipPaint,
        )

        // Right price scale.
        drawLine(
            skin.grid,
            Offset(plotRight, plotTop),
            Offset(plotRight, plotBottom),
            strokeWidth = 1f,
        )
        for (row in 0..4) {
            val y = priceTop + priceHeight * row / 4
            if (abs(y - lastY) < chipHeight * 0.8f) continue
            val text = formatPrice(high - span * row / 4, precision)
            nativeCanvas.drawText(
                text,
                fitTextX(axisPaint, text, plotRight + 6.dp.toPx(), size.width),
                y + 3.dp.toPx(),
                axisPaint,
            )
        }

        // Time scale.
        drawLine(
            skin.grid,
            Offset(plotLeft, plotBottom),
            Offset(plotRight, plotBottom),
            strokeWidth = 1f,
        )
        val timeFormat = SimpleDateFormat(
            if (window.last().time - window.first().time > 3L * 86_400_000L) "MMM d" else "HH:mm",
            Locale.US,
        )
        val labelEvery = (window.size / 4).coerceAtLeast(1)
        for (index in window.indices.reversed() step labelEvery) {
            val bar = window[index]
            val x = plotLeft + slot * (index + 0.5f + shift)
            val text = timeFormat.format(Date(bar.time))
            val width = axisPaint.measureText(text)
            if (x - width / 2f < plotLeft || x + width / 2f > plotRight) continue
            nativeCanvas.drawText(text, x - width / 2f, plotBottom + 12.dp.toPx(), axisPaint)
        }

        // ── Alert line (placed from the panel or by dragging) ─────────────────
        // Only draw it while the value is inside the visible price window; a
        // chip pinned to the edge would claim a price that is not on screen.
        val alertValue = alertLine?.takeIf { it.isFinite() && it >= low && it <= high }
        if (alertValue != null) {
            val alertY = yOf(alertValue)
            val alertColor = skin.accent
            drawLine(
                color = alertColor,
                start = Offset(plotLeft, alertY),
                end = Offset(plotRight, alertY),
                strokeWidth = 2.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(
                    floatArrayOf(with(density) { 10.dp.toPx() }, with(density) { 6.dp.toPx() }),
                    0f,
                ),
            )
            // The value is printed from the price that produced this row, so the
            // chip cannot disagree with the line.
            val alertText = formatPrice(alertValue, precision)
            val alertChipTop = (alertY - chipHeight / 2f)
                .coerceIn(plotTop, (size.height - chipHeight).coerceAtLeast(plotTop))
            drawRoundRect(
                alertColor,
                Offset(plotRight + 2.dp.toPx(), alertChipTop),
                Size((axisWidthPx - 4.dp.toPx()).coerceAtLeast(1f), chipHeight),
                cornerRadius = chipRadius,
            )
            nativeCanvas.drawText(
                alertText,
                fitTextX(chipPaint, alertText, start = plotRight + 6.dp.toPx(), width = size.width),
                alertChipTop + chipHeight * 0.72f,
                chipPaint,
            )
        }

        // ── Crosshair ────────────────────────────────────────────────────────
        val crossPoint = crosshair
        val crossIndex = crossPoint?.let { point ->
            val index = ((point.x - plotLeft) / slot - shift).toInt()
            if (index in window.indices) index else null
        }
        if (crossPoint != null && crossIndex != null) {
            val cx = plotLeft + slot * (crossIndex + 0.5f + shift)
            val cy = crossPoint.y.coerceIn(priceTop, priceBottom)
            // Full-bleed, the way the reference chart draws it: the dashed lines
            // run edge to edge across the whole surface, not just the plot.
            drawLine(skin.crosshair, Offset(cx, 0f), Offset(cx, size.height), 1f, pathEffect = dashed)
            drawLine(skin.crosshair, Offset(0f, cy), Offset(size.width, cy), 1f, pathEffect = dashed)

            val crossPrice = low + ((priceBottom - cy) / priceHeight).toDouble() * span
            val priceText = formatPrice(crossPrice, precision)
            val chipY = (cy - chipHeight / 2f)
                .coerceIn(plotTop, (size.height - chipHeight).coerceAtLeast(plotTop))
            drawRoundRect(
                skin.crosshairChip,
                Offset(plotRight + 2.dp.toPx(), chipY),
                Size((axisWidthPx - 4.dp.toPx()).coerceAtLeast(1f), chipHeight),
                cornerRadius = chipRadius,
            )
            nativeCanvas.drawText(
                priceText,
                fitTextX(chipPaint, priceText, start = plotRight + 6.dp.toPx(), width = size.width),
                chipY + chipHeight * 0.72f,
                chipPaint,
            )

            val timeText = timeFormat.format(Date(window[crossIndex].time))
            val timeWidth = chipPaintCenter.measureText(timeText) + 12.dp.toPx()
            val chipLeft = (cx - timeWidth / 2f).coerceIn(plotLeft, plotRight - timeWidth)
            drawRoundRect(
                skin.crosshairChip,
                Offset(chipLeft, plotBottom + 1.dp.toPx()),
                Size(timeWidth, chipHeight),
                cornerRadius = chipRadius,
            )
            nativeCanvas.drawText(
                timeText,
                chipLeft + timeWidth / 2f,
                plotBottom + 1.dp.toPx() + chipHeight * 0.72f,
                chipPaintCenter,
            )
        }

        // ── Legend: symbol · timeframe · O H L C · change · volume ────────────
        val legendBarIndex = crossIndex ?: (window.size - 1)
        val legendBar = window[legendBarIndex.coerceIn(window.indices)]
        val legendUp = legendBar.close >= legendBar.open
        val legendColor = if (legendUp) bull else bear
        var lx = plotLeft + 7.dp.toPx()
        val ly = priceTop + 12.dp.toPx()
        fun legendCell(paint: Paint, text: String, gap: Float = 8f): Boolean {
            val width = paint.measureText(text)
            if (lx + width > plotRight - 2.dp.toPx()) return false
            nativeCanvas.drawText(text, lx, ly, paint)
            lx += width + gap
            return true
        }
        if (symbol.isNotBlank()) {
            legendCell(legendTitlePaint, symbol.substringAfter(':'))
        }
        if (timeframeLabel.isNotBlank()) {
            legendCell(legendTfPaint, timeframeLabel, gap = 8.dp.toPx())
        }
        val cells = listOf(
            "O" to legendBar.open,
            "H" to legendBar.high,
            "L" to legendBar.low,
            "C" to legendBar.close,
        )
        legendValuePaint.color = legendColor.toArgb()
        for (cell in cells) {
            if (!legendCell(legendLabelPaint, cell.first, gap = 3.dp.toPx())) break
            if (!legendCell(legendValuePaint, formatPrice(cell.second, precision))) break
        }
        val previousClose = window.getOrNull(legendBarIndex - 1)?.close ?: legendBar.open
        val changePct = if (previousClose != 0.0) (legendBar.close - previousClose) / previousClose * 100.0 else 0.0
        legendValuePaint.color = (if (changePct >= 0) bull else bear).toArgb()
        legendCell(
            legendValuePaint,
            (if (changePct >= 0) "+" else "") + String.format(Locale.US, "%.2f", changePct) + "%",
            gap = 7.dp.toPx(),
        )
        if (legendBar.volume > 0.0) {
            legendCell(legendLabelPaint, "V", gap = 3.dp.toPx())
            legendValuePaint.color = skin.axisText.toArgb()
            legendCell(legendValuePaint, compactVolume(legendBar.volume))
        }

        // Bar-close countdown, top-right, like the terminal's clock chip.
        if (intervalMs > 0L) {
            val elapsed = (nowTick - legendBar.time).coerceAtLeast(0L)
            val remaining = (intervalMs - elapsed).coerceAtLeast(0L)
            val text = "−" + formatCountdown(remaining)
            nativeCanvas.drawText(text, plotRight - 6.dp.toPx(), ly, axisPaintRight)
        }

        // Indicators with `overlay = false` get their own auto-scaled pane.
        if (paneLayers.isNotEmpty()) {
            val paneTop = plotBottom - paneHeight + 2.dp.toPx()
            val paneExtent = (plotBottom - paneTop).coerceAtLeast(1f)
            clipRect(left = plotLeft, top = paneTop, right = plotRight, bottom = plotBottom) {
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
                        startIndex = start.toFloat() - shift,
                        barWidth = slot,
                        candles = candles,
                        yOfPrice = { value ->
                            plotBottom - (((value - paneLow) / paneSpan).toFloat() * paneExtent)
                        },
                    )
                    paneLayers.forEach { layer ->
                        drawLayerBody(layer.drawings, paneGeometry, overlayPaint, overlayBgPaint, paneMode = true)
                    }
                }
            }
            drawLine(skin.grid, Offset(plotLeft, paneTop), Offset(plotRight, paneTop), strokeWidth = 1f)
        }
    }
}

/** Keeps the right-hand label inside the canvas by right-aligning when it would overflow. */
private fun fitTextX(paint: Paint, text: String, start: Float, width: Float): Float {
    val measured = paint.measureText(text)
    return if (start + measured <= width - 2f) start else (width - 2f - measured).coerceAtLeast(start - 24f)
}

private fun drawingId(): String = "d" + System.nanoTime().toString().takeLast(9)

/** Index of the first candle at or after [time]; used to place drawings. */
private fun indexOfTime(candles: List<Candle>, time: Long): Float {
    if (candles.isEmpty()) return 0f
    var lo = 0
    var hi = candles.size - 1
    while (lo < hi) {
        val mid = (lo + hi) / 2
        if (candles[mid].time < time) lo = mid + 1 else hi = mid
    }
    return lo.toFloat()
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawOneDrawing(
    drawing: ChartDrawing,
    candles: List<Candle>,
    start: Int,
    shift: Float = 0f,
    slot: Float,
    plotLeft: Float,
    plotRight: Float,
    plotTop: Float,
    plotBottom: Float,
    color: Color,
    yOf: (Double) -> Float,
    thin: Boolean,
) {
    fun xOf(time: Long): Float =
        plotLeft + slot * (indexOfTime(candles, time) - start + 0.5f + shift)

    val stroke = if (thin) 1.5.dp.toPx() else 2.dp.toPx()
    when (drawing.tool) {
        DrawingTool.HLINE -> {
            val y = yOf(drawing.p1)
            drawLine(color.copy(alpha = 0.9f), Offset(plotLeft, y), Offset(plotRight, y), strokeWidth = stroke)
        }
        DrawingTool.VLINE -> {
            val x = xOf(drawing.t1)
            drawLine(
                color.copy(alpha = 0.9f),
                Offset(x, plotTop),
                Offset(x, plotBottom),
                strokeWidth = stroke,
            )
        }
        DrawingTool.TREND -> {
            drawLine(
                color.copy(alpha = 0.9f),
                Offset(xOf(drawing.t1), yOf(drawing.p1)),
                Offset(xOf(drawing.t2), yOf(drawing.p2)),
                strokeWidth = stroke,
            )
        }
        DrawingTool.RECT -> {
            val x1 = minOf(xOf(drawing.t1), xOf(drawing.t2))
            val x2 = maxOf(xOf(drawing.t1), xOf(drawing.t2))
            val y1 = minOf(yOf(drawing.p1), yOf(drawing.p2))
            val y2 = maxOf(yOf(drawing.p1), yOf(drawing.p2))
            drawRect(
                color.copy(alpha = 0.10f),
                Offset(x1, y1),
                Size((x2 - x1).coerceAtLeast(1f), (y2 - y1).coerceAtLeast(1f)),
            )
            drawRect(
                color.copy(alpha = 0.85f),
                Offset(x1, y1),
                Size((x2 - x1).coerceAtLeast(1f), (y2 - y1).coerceAtLeast(1f)),
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = stroke),
            )
        }
        else -> Unit
    }
}

/** Distance from a tap to a line segment, in pixels. */
private fun distanceToSegment(point: Offset, a: Offset, b: Offset): Float {
    val abx = b.x - a.x
    val aby = b.y - a.y
    val lengthSquared = abx * abx + aby * aby
    if (lengthSquared <= 1e-4f) return (point - a).getDistance()
    val t = (((point.x - a.x) * abx + (point.y - a.y) * aby) / lengthSquared).coerceIn(0f, 1f)
    val projection = Offset(a.x + abx * t, a.y + aby * t)
    return (point - projection).getDistance()
}

private const val GESTURE_BODY = 0
private const val GESTURE_PRICE_AXIS = 1
private const val GESTURE_TIME_AXIS = 2

private val AXIS_WIDTH = 56.dp
private val TIME_BAND = 24.dp

/** Empty bars reserved on the right so the live candle is never under the axis. */
private const val RIGHT_GAP_BARS = 9f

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

/**
 * The vertical band the candles are actually drawn in, after the terminal-style
 * scale margins (air above, the volume lane and an indicator pane below).
 *
 * Rendering and every gesture that converts a screen row to a price go through
 * this, so a line's label and its pixel row can never drift apart.
 */
private class PriceBand(val top: Float, val bottom: Float)

private fun priceBand(box: ChartBox, hasPanes: Boolean, hasVolume: Boolean): PriceBand {
    val frameHeight = (box.plotBottom - box.top).coerceAtLeast(1f)
    val paneHeight = if (hasPanes) frameHeight * 0.26f else 0f
    val indBottom = box.plotBottom - paneHeight
    val area = (indBottom - box.top).coerceAtLeast(1f)
    val volumeLane = if (hasVolume) area * OpenChartSkin.VOLUME_LANE else 0f
    val top = box.top + area * OpenChartSkin.TOP_MARGIN
    val bottom = (indBottom - volumeLane - area * OpenChartSkin.BOTTOM_MARGIN)
        .coerceAtLeast(top + 1f)
    return PriceBand(top, bottom)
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

/** Volume in the terminal's short form: 12.4K, 3.1M, 1.2B. */
private fun compactVolume(value: Double): String = when {
    !value.isFinite() || value <= 0.0 -> "0"
    value >= 1_000_000_000 -> String.format(Locale.US, "%.1fB", value / 1_000_000_000)
    value >= 1_000_000 -> String.format(Locale.US, "%.1fM", value / 1_000_000)
    value >= 1_000 -> String.format(Locale.US, "%.1fK", value / 1_000)
    else -> String.format(Locale.US, "%.0f", value)
}

/** `mm:ss` (or `h:mm:ss`) left in the current bar. */
private fun formatCountdown(remainingMs: Long): String {
    val totalSeconds = (remainingMs / 1000L).coerceAtLeast(0L)
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.US, "%02d:%02d", minutes, seconds)
    }
}
