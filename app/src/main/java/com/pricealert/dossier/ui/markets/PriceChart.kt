package com.pricealert.dossier.ui.markets

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.focusable
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import com.pricealert.dossier.ui.theme.Dossier
import com.pricealert.dossier.ui.theme.corner
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pricealert.dossier.data.CandleAppearance
import com.pricealert.dossier.data.local.Candle
import com.pricealert.dossier.ui.indicators.IndicatorLayer
import com.pricealert.dossier.ui.indicators.PlotGeometry
import com.pricealert.dossier.ui.indicators.drawIndicatorOverlay
import com.pricealert.dossier.ui.indicators.drawLayerBody
import com.pricealert.dossier.ui.indicators.drawPineBackgrounds
import com.pricealert.dossier.ui.indicators.paneRange
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt

private data class GroupFrame(
    val bounds: DrawingBounds, val left: Float, val right: Float, val top: Float, val bottom: Float,
    val handles: List<Pair<String, Offset>>,
)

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
 * Drawing tools ([DrawingTool]) turn a drag into a line, shape or measurement;
 * the eraser removes the nearest drawing.
 */
@Composable
internal fun PriceChart(
    candles: List<Candle>,
    precision: Int,
    modifier: Modifier = Modifier,
    layers: List<IndicatorLayer> = emptyList(),
    resetKey: Any? = null,
    /** Viewport resets on instrument change, not on timeframe change. */
    viewportKey: Any? = resetKey,
    loading: Boolean = false,
    bullColor: Long? = null,
    bearColor: Long? = null,
    candleAppearance: CandleAppearance? = null,
    drawings: List<ChartDrawing> = emptyList(),
    tool: DrawingTool = DrawingTool.NONE,
    onAddDrawing: (ChartDrawing) -> Unit = {},
    onToolChange: (DrawingTool) -> Unit = {},
    onRemoveDrawing: (ChartDrawing) -> Unit = {},
    selectedDrawingId: String? = null,
    selectedDrawingIds: Set<String> = emptySet(),
    multiSelectMode: Boolean = false,
    onSelectDrawing: (String?) -> Unit = {},
    onDrawingMenuRequested: (String) -> Unit = {},
    onToggleSelection: (String) -> Unit = {},
    onUpdateDrawing: (ChartDrawing) -> Unit = {},
    onUpdateDrawingGroup: (List<ChartDrawing>) -> Unit = {},
    /** Shown in the chart watermark and the top-left legend (`OANDA:XAUUSD`). */
    symbol: String = "",
    /** Timeframe shortcode for the legend (`15M`, `1H`…). */
    timeframeLabel: String = "",
    /** Length of one bar in ms; 0 disables the bar-close countdown. */
    intervalMs: Long = 0L,
    /** Which surface to paint: `steel` (light) or `night` (dark). */
    skinId: String = "steel",
    /** ARGB background override from settings; 0 keeps the skin's own surface. */
    backgroundColor: Long = 0L,
    /**
     * Price of the alert line being placed. Drawn with the chart's own price
     * transform, so the chip value and the pixel row can never disagree.
     */
    alertLine: Double? = null,
    /** When set, tap/drag on the plot reports the price under the finger. */
    onPlaceAlert: ((Double) -> Unit)? = null,
    /** Replay only: newly revealed candles grow/fade in instead of popping onto the plot. */
    barReveal: Boolean = false,
    replaySpeed: Int = 1,
    /** Horizontal inset pushed onto the top-left OHLC legend when a left tool rail is open. */
    legendStartOffset: Dp = 0.dp,
    /** Journal-only capture mode omits position price chips without changing the visible chart. */
    suppressPositionPriceLabels: Boolean = false,
    onViewportSlots: ((Int) -> Unit)? = null,
) {
    val chartFocus = remember { FocusRequester() }
    val context = androidx.compose.ui.platform.LocalContext.current
    val density = LocalDensity.current
    // Scales and legend use the system sans (Roboto) like TradingView, with
    // tabular figures so prices keep their column while they tick.
    val mono = remember { Typeface.create("sans-serif", Typeface.NORMAL) }
    val monoBold = remember { Typeface.create("sans-serif-medium", Typeface.NORMAL) }
    val bentoMode = Dossier.bentoMode
    val bentoPalette = if (bentoMode) Dossier.bento else null
    val skin = rememberChartSkin(skinId, backgroundColor)
    val noteAnchorId = selectedDrawingIds.singleOrNull()?.takeIf { id ->
        !suppressPositionPriceLabels && tool == DrawingTool.NONE && drawings.any { it.id == id && it.tool in attachedNoteTools }
    }
    var anchorDimmed by remember(noteAnchorId) { mutableStateOf(false) }
    LaunchedEffect(noteAnchorId) {
        if (noteAnchorId != null && android.animation.ValueAnimator.areAnimatorsEnabled()) {
            while (true) {
                kotlinx.coroutines.delay(700L)
                anchorDimmed = !anchorDimmed
            }
        }
    }
    // Bento's lime/rose pair is a stand-in for "no candle choice yet", never an
    // override: a saved Ink pair, a picked preset or one edited swatch is a choice
    // and keeps its own colours. See `automaticBentoCandles`.
    val savedAppearance = candleAppearance ?: CandleAppearance(
        bodyUp = bullColor ?: skin.bull, bodyDown = bearColor ?: skin.bear,
    )
    val candleStyle = resolvedCandleAppearance(savedAppearance)
    // The legend, the countdown chip and the price tag follow the *paired* colour
    // of the direction they report: read off the body alone, an automatic Bento
    // chart painted lime candles but a Classic green change percentage.
    val bull = Color(candleStyle.bodyUp)
    val bear = Color(candleStyle.bodyDown)

    // Candle width expressed as "how many bars fill the plot". Held in state so
    // new candles never change the width the user picked.
    var barsVisible by remember(viewportKey) { mutableFloatStateOf(0f) }
    var manualTimeScale by remember(viewportKey) { mutableStateOf(false) }
    // Bars pushed off the right edge (0 = newest bar sits at the right edge).
    if (onViewportSlots != null) {
        val slots = timeSlots(candles.size, barsVisible, manualTimeScale)
        androidx.compose.runtime.SideEffect { onViewportSlots(slots) }
    }
    var offsetBars by remember(viewportKey) { mutableFloatStateOf(0f) }
    var viewportResetKey by remember(viewportKey) { mutableStateOf(resetKey) }
    var pendingOffset by remember(viewportKey) { mutableStateOf<Float?>(null) }
    // Explicit price scale. null = auto-fit to the visible bars.
    var userSpan by remember(viewportKey) { mutableStateOf<Double?>(null) }
    var userMid by remember(viewportKey) { mutableStateOf<Double?>(null) }
    var viewportSize by remember { mutableStateOf(IntSize.Zero) }
    // In-progress drawing while the finger is down.
    var draft by remember(resetKey) { mutableStateOf<ChartDrawing?>(null) }
    var pendingDrawingStart by remember(resetKey, tool) { mutableStateOf<Pair<Long, Double>?>(null) }
    LaunchedEffect(resetKey, tool) { draft = null }
    var editDraft by remember(resetKey) { mutableStateOf<ChartDrawing?>(null) }
    var groupEditDraft by remember(resetKey) { mutableStateOf<List<ChartDrawing>?>(null) }
    // Crosshair (long-press), exactly like the terminal: dashed lines, a chewed
    // price chip on the axis and a time chip on the time scale.
    var crosshair by remember(resetKey) { mutableStateOf<Offset?>(null) }
    // Wall clock, only while a countdown is on screen.
    var nowTick by remember(resetKey) { mutableStateOf(System.currentTimeMillis()) }

    val barIntervalMs = when {
        intervalMs > 0L -> intervalMs
        else -> parseBarIntervalMs(timeframeLabel)
            ?: if (candles.size >= 2) (candles.last().time - candles[candles.lastIndex - 1].time).coerceAtLeast(60_000L) else 60_000L
    }
    val barIntervalMsState by rememberUpdatedState(barIntervalMs)

    LaunchedEffect(intervalMs, candles.lastOrNull()?.time, loading) {
        val start = candles.lastOrNull()?.time ?: return@LaunchedEffect
        if (loading) return@LaunchedEffect
        while (true) {
            val now = System.currentTimeMillis()
            nowTick = now
            val delayMs = candleCountdownDelay(start, intervalMs, now) ?: return@LaunchedEffect
            kotlinx.coroutines.delay(delayMs)
        }
    }

    // Only the visual close is animated. The real OHLC list remains the source
    // for scales, legends, indicators, alerts and historical candles.
    val liveTransition = remember(resetKey) { LiveCandleTransition() }
    var visualClose by remember(resetKey) { mutableStateOf<Pair<Long, Double>?>(null) }
    val positionTraceCache = remember(candles, barIntervalMs, barReveal) { mutableMapOf<List<Any?>, PositionTrace?>() }
    val liveCandle = candles.lastOrNull()
    LaunchedEffect(resetKey, barReveal, liveCandle?.time, liveCandle?.close) {
        if (barReveal || liveCandle == null || !liveCandle.close.isFinite()) {
            liveTransition.reset()
            visualClose = null
        } else {
            var frame = androidx.compose.runtime.withFrameNanos { it }
            liveTransition.update(liveCandle.time, liveCandle.close, frame)
            visualClose = liveCandle.time to (liveTransition.value(frame) ?: liveCandle.close)
            while (liveTransition.running(frame)) {
                frame = androidx.compose.runtime.withFrameNanos { it }
                visualClose = liveCandle.time to (liveTransition.value(frame) ?: liveCandle.close)
            }
        }
    }

    val fullscreenPlot = LocalFullscreenPlot.current
    val total = candles.size

    // Key by timestamp, not list size: a rolling chart window can stay full.
    val tailTime = liveCandle?.time
    var previousTime by remember(resetKey, barReveal) { mutableStateOf(tailTime) }
    val formation = remember(resetKey, barReveal, tailTime) {
        val advance = barReveal && previousTime?.let { tailTime != null && tailTime > it } == true
        Animatable(if (advance) 0f else 1f)
    }
    LaunchedEffect(formation) {
        previousTime = tailTime
        if (formation.value < 1f) formation.animateTo(1f, tween(850 / replaySpeed.coerceAtLeast(1), easing = LinearEasing))
    }

    LaunchedEffect(total, resetKey, loading) {
        if (viewportResetKey != resetKey) {
            if (pendingOffset == null) pendingOffset = offsetBars
            viewportResetKey = resetKey
        }
        if (total > 1 && barsVisible <= 0f) {
            barsVisible = 70f
        }
        // A different interval can have less history. Keep the requested zoom,
        // but bound the pan to the data available so it cannot leave a blank chart.
        if (total > 1) {
            val count = visibleCount(total, barsVisible)
            val slack = maxOf(count, timeSlots(total, barsVisible, manualTimeScale)) * 0.75f
            val maxOffset = (total - count).coerceAtLeast(0)
            val wanted = pendingOffset ?: offsetBars
            offsetBars = wanted.coerceIn(-slack, maxOffset + slack)
            if (offsetBars == wanted || !loading) pendingOffset = null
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
        start - (total - maxOf(count, timeSlots(total, barsVisible, manualTimeScale)) - offsetBars)

    /**
     * Empty slots reserved at the right edge so the live candle is not glued to
     * the price axis. It melts away as soon as the user scrolls back in time.
     */
    fun gapBars(): Float =
        RIGHT_GAP_BARS * (1f - (offsetBars / RIGHT_GAP_BARS).coerceIn(0f, 1f))

    fun slotOf(box: ChartBox, count: Int): Float =
        box.plotWidth / (maxOf(count, timeSlots(total, barsVisible, manualTimeScale)).coerceAtLeast(1) + gapBars())

    fun currentFitted(): Pair<Double, Double> {
        val (start, end) = currentWindow()
        val slice = if (end <= start) emptyList() else candles.subList(start, end.coerceAtMost(candles.size))
        return fittedRange(slice) ?: (0.0 to 1.0)
    }

    /** Visible price range as (low, span). */
    fun activeRange(): Pair<Double, Double> =
        effectiveRange(currentFitted(), userSpan, userMid)

    val hasPanes = layers.any { it.visible && !it.overlay }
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
    val toolChangeState by rememberUpdatedState(onToolChange)
    val removeDrawingState by rememberUpdatedState(onRemoveDrawing)
    val updateDrawingState by rememberUpdatedState(onUpdateDrawing)
    val updateDrawingGroupState by rememberUpdatedState(onUpdateDrawingGroup)
    val toggleSelectionState by rememberUpdatedState(onToggleSelection)
    val multiSelectState by rememberUpdatedState(multiSelectMode)
    val selectedIdsState by rememberUpdatedState(selectedDrawingIds)
    val selectDrawingState by rememberUpdatedState(onSelectDrawing)
    val drawingMenuRequestState by rememberUpdatedState(onDrawingMenuRequested)
    val selectedIdState by rememberUpdatedState(selectedDrawingId)
    val drawingsState by rememberUpdatedState(drawings)

    /**
     * Screen row → price, using the same band the candles are drawn in. Every
     * hit test, drawing anchor and the alert line go through this, so a line is
     * always exactly where its value says it is.
     */
    fun priceAt(box: ChartBox, y: Float): Double? {
        val band = priceBand(box, hasPanes)
        val extent = band.bottom - band.top
        if (extent < 2f) return null
        val (low, span) = activeRange()
        val clamped = y.coerceIn(box.top, pricePlotBottom(box, hasPanes))
        return low + ((band.bottom - clamped) / extent).toDouble() * span
    }

    /** Re-anchors the time scale, including the right-hand gap and fractional pan. */
    fun applyTimeScale(newCountRaw: Float, anchorBar: Float, pivotFraction: Float) {
        pendingOffset = null
        if (total <= 0) return
        val (low, span) = activeRange()
        userSpan = span
        userMid = low + span / 2.0
        barsVisible = newCountRaw.coerceIn(4f.coerceAtMost(total.toFloat()), maxOf(10_000f, total.toFloat()))
        manualTimeScale = true
        val slots = timeSlots(total, barsVisible, manualTimeScale)
        val base = total - slots - 0.5f + pivotFraction * slots - anchorBar
        offsetBars = when {
            base + pivotFraction * RIGHT_GAP_BARS <= 0f -> base + pivotFraction * RIGHT_GAP_BARS
            base >= RIGHT_GAP_BARS -> base
            else -> (base + pivotFraction * RIGHT_GAP_BARS) / (1f + pivotFraction)
        }
        val count = visibleCount(total, barsVisible)
        val maxOffset = (total - count).coerceAtLeast(0).toFloat()
        val slack = slots * 0.75f
        offsetBars = offsetBars.coerceIn(-slack, maxOffset + slack)
    }

    fun pivotOf(box: ChartBox, x: Float): Pair<Float, Float> {
        val slots = timeSlots(total, barsVisible, manualTimeScale)
        val fraction = ((x - box.left) / box.plotWidth).coerceIn(0f, 1f)
        val anchorBar = total - slots - offsetBars - 0.5f + fraction * (slots + gapBars())
        return anchorBar to fraction
    }

    fun timeScaleValue(): Float = if (manualTimeScale) barsVisible else minOf(barsVisible, total.toFloat())

    fun zoomTime(ratio: Float, pivotX: Float, box: ChartBox) {
        if (!pivotX.isFinite() || ratio <= 0f) return
        val (anchorBar, fraction) = pivotOf(box, pivotX)
        applyTimeScale(timeScaleValue() / chartPinchZoomFactor(ratio), anchorBar, fraction)
    }

    fun zoomTimeFromDrag(dx: Float, pivotX: Float, box: ChartBox) {
        if (dx == 0f) return
        val factor = chartAxisZoomFactor(dx, density.density)
        val (anchorBar, fraction) = pivotOf(box, pivotX)
        applyTimeScale(timeScaleValue() * factor, anchorBar, fraction)
    }

    /**
     * Dragging the price axis down zooms out (the range grows); dragging up
     * zooms in. This is the inverse of the old behaviour and matches the web.
     */
    fun scalePrice(dyPixels: Float, pivotY: Float, box: ChartBox) {
        if (dyPixels == 0f) return
        val (low, span) = activeRange()
        val fittedSpan = abs(currentFitted().second - currentFitted().first).coerceAtLeast(1e-9)
        val factor = chartAxisZoomFactor(dyPixels, density.density)
        val newSpan = (span * factor).coerceIn(fittedSpan * 0.02, fittedSpan * 10000.0)
        val band = priceBand(box, hasPanes)
        val pivotFraction = (band.bottom - pivotY.coerceIn(box.top, pricePlotBottom(box, hasPanes))) / (band.bottom - band.top)
        val pivotPrice = low + pivotFraction * span
        val newLow = pivotPrice - pivotFraction * newSpan
        userSpan = newSpan
        userMid = newLow + newSpan / 2.0
    }

    /** The chart follows the finger: drag down and the candles move down too. */
    fun pan(dx: Float, dy: Float, box: ChartBox) {
        if (dx != 0f) {
            pendingOffset = null
            val (start, end) = currentWindow()
            val count = (end - start).coerceAtLeast(1)
            val barWidth = slotOf(box, count)
            val maxOffset = (total - count).toFloat().coerceAtLeast(0f)
            val slack = maxOf(count, timeSlots(total, barsVisible, manualTimeScale)) * 0.75f
            offsetBars = (offsetBars + dx / barWidth).coerceIn(-slack, maxOffset + slack)
        }
        if (dy != 0f) {
            val (low, span) = activeRange()
            // Vertical panning sets an explicit window; auto-fit stops fighting.
            val band = priceBand(box, hasPanes)
            val newLow = low + dy * span / (band.bottom - band.top)
            userSpan = span
            userMid = newLow + span / 2.0
        }
    }

    /**
     * The full Target/Stop edge of a position under a finger — a drag target in any
     * state, from ANY point along the edge's width, not just the midpoint handle.
     * Only the two outer edges (target on top, stop below) resize here; the entry
     * line is deliberately NOT a resize target so dragging it (or anywhere in the
     * body) moves the whole position instead of nudging a single level.
     */
    fun positionLineAt(position: Offset, box: ChartBox): Pair<ChartDrawing, String>? {
        val (start, end) = currentWindow()
        val count = end - start
        if (count < 2) return null
        val slot = slotOf(box, count)
        val shift = panShift(count, start)
        val (low, span) = activeRange()
        val band = priceBand(box, hasPanes)
        fun xOf(time: Long): Float = box.left + slot * (indexOfTime(candles, time, barIntervalMsState) - start + 0.5f + shift)
        fun yOf(price: Double): Float = band.bottom - (((price - low) / span).toFloat() * (band.bottom - band.top))
        val slop = with(density) { 16.dp.toPx() }
        var best: Pair<ChartDrawing, String>? = null
        var bestDistance = slop
        drawingsState.asReversed().forEach { drawing ->
            if (drawing.tool != DrawingTool.LONG && drawing.tool != DrawingTool.SHORT) return@forEach
            if (drawing.locked) return@forEach
            val stop = drawing.stopPrice ?: return@forEach
            val left = minOf(xOf(drawing.t1), xOf(drawing.t2)) - 2f
            val right = maxOf(xOf(drawing.t1), xOf(drawing.t2)) + 2f
            if (position.x < left || position.x > right) return@forEach
            for ((part, price) in listOf("position-target" to drawing.p2, "position-stop" to stop)) {
                val distance = abs(position.y - yOf(price))
                if (distance <= bestDistance) { bestDistance = distance; best = drawing to part }
            }
        }
        return best
    }

    /**
     * The whole top/bottom/left/right edge of a rectangle under the finger — a
     * drag target in any state, exactly like the position bands. Returns the
     * nearest edge within a fingertip-sized slop.
     */
    fun rectEdgeAt(position: Offset, box: ChartBox): Pair<ChartDrawing, String>? {
        val (start, end) = currentWindow()
        val count = end - start
        if (count < 2) return null
        val slot = slotOf(box, count)
        val shift = panShift(count, start)
        val (low, span) = activeRange()
        val band = priceBand(box, hasPanes)
        fun xOf(time: Long): Float = box.left + slot * (indexOfTime(candles, time, barIntervalMsState) - start + 0.5f + shift)
        fun yOf(price: Double): Float = band.bottom - (((price - low) / span).toFloat() * (band.bottom - band.top))
        val slop = with(density) { 16.dp.toPx() }
        var best: Pair<ChartDrawing, String>? = null
        var bestDistance = slop
        drawingsState.asReversed().forEach { drawing ->
            if (drawing.tool != DrawingTool.RECT || drawing.locked) return@forEach
            val left = minOf(xOf(drawing.t1), xOf(drawing.t2)) - 2f
            val right = maxOf(xOf(drawing.t1), xOf(drawing.t2)) + 2f
            val top = minOf(yOf(drawing.p1), yOf(drawing.p2))
            val bottom = maxOf(yOf(drawing.p1), yOf(drawing.p2))
            val inX = position.x >= left - slop && position.x <= right + slop
            val inY = position.y >= top - slop && position.y <= bottom + slop
            if (inX) {
                for ((part, distance) in listOf("edge-top" to abs(position.y - top), "edge-bottom" to abs(position.y - bottom))) {
                    if (distance <= bestDistance) { bestDistance = distance; best = drawing to part }
                }
            }
            if (inY) {
                for ((part, distance) in listOf("edge-left" to abs(position.x - left), "edge-right" to abs(position.x - right))) {
                    if (distance <= bestDistance) { bestDistance = distance; best = drawing to part }
                }
            }
        }
        return best
    }

    /**
     * The whole left/right time edge of a LONG/SHORT position under the finger —
     * the same drag target in any state as the rectangle's vertical edges. Returns
     * the nearest edge within slop (position-start = t1, position-end = t2).
     */
    fun positionXEdgeAt(position: Offset, box: ChartBox): Pair<ChartDrawing, String>? {
        val (start, end) = currentWindow()
        val count = end - start
        if (count < 2) return null
        val slot = slotOf(box, count)
        val shift = panShift(count, start)
        val (low, span) = activeRange()
        val band = priceBand(box, hasPanes)
        fun xOf(time: Long): Float = box.left + slot * (indexOfTime(candles, time, barIntervalMsState) - start + 0.5f + shift)
        fun yOf(price: Double): Float = band.bottom - (((price - low) / span).toFloat() * (band.bottom - band.top))
        val slop = with(density) { 16.dp.toPx() }
        var best: Pair<ChartDrawing, String>? = null
        var bestDistance = slop
        drawingsState.asReversed().forEach { drawing ->
            if (drawing.tool != DrawingTool.LONG && drawing.tool != DrawingTool.SHORT) return@forEach
            if (drawing.locked) return@forEach
            val stop = drawing.stopPrice ?: return@forEach
            val yOne = yOf(drawing.p1); val yTwo = yOf(drawing.p2); val yStop = yOf(stop)
            val top = minOf(yOne, yTwo, yStop) - slop
            val bottom = maxOf(yOne, yTwo, yStop) + slop
            if (position.y < top || position.y > bottom) return@forEach
            for ((part, candidate) in listOf("position-start" to xOf(drawing.t1), "position-end" to xOf(drawing.t2))) {
                val distance = abs(position.x - candidate)
                if (distance <= bestDistance) { bestDistance = distance; best = drawing to part }
            }
        }
        return best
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
        val time = drawingTimeAtIndex(total, { candles[it].time }, index.toDouble(), barIntervalMsState)
        val band = priceBand(box, hasPanes)
        val (low, span) = activeRange()
        val y = position.y.coerceIn(box.top, pricePlotBottom(box, hasPanes))
        val price = low + ((band.bottom - y) / (band.bottom - band.top)).toDouble() * span
        return time to price
    }

    fun buildDrawing(kind: DrawingTool, a: Pair<Long, Double>, b: Pair<Long, Double>): ChartDrawing =
        when (kind) {
            DrawingTool.LONG, DrawingTool.SHORT -> {
                val (target, stop) = positionLevels(kind, a.second, b.second, activeRange().second * 0.12)
                ChartDrawing(id = drawingId(), tool = kind, t1 = a.first, p1 = a.second, t2 = b.first, p2 = target, stopPrice = stop)
            }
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
        val band = priceBand(box, hasPanes)
        val shift = panShift(count, start)
        fun xOf(time: Long): Float = box.left + slot * (indexOfTime(candles, time, barIntervalMsState) - start + 0.5f + shift)
        fun yOf(price: Double): Float =
            band.bottom - (((price - low) / span).toFloat() * (band.bottom - band.top))

        val threshold = with(density) { 20.dp.toPx() }
        var best: ChartDrawing? = null
        var bestDistance = Float.MAX_VALUE
        drawingsState.asReversed().forEach { d ->
            val distance = when (d.tool) {
                DrawingTool.HLINE -> abs(position.y - yOf(d.p1))
                DrawingTool.VLINE -> abs(position.x - xOf(d.t1))
                DrawingTool.TREND, DrawingTool.RAY, DrawingTool.LINE, DrawingTool.MEASURE -> {
                    val a = Offset(xOf(d.t1), yOf(d.p1))
                    val b = Offset(xOf(d.t2), yOf(d.p2))
                    val ends = extendedDrawingEnds(d.tool, a, b, box.width + box.height)
                    distanceToSegment(position, ends.first, ends.second)
                }
                DrawingTool.FIB -> {
                    val x1 = xOf(d.t1); val x2 = xOf(d.t2)
                    val y1 = yOf(d.p1); val y2 = yOf(d.p2)
                    FIB_LEVELS.minOf { level ->
                        val y = fibLevelY(y1, y2, level)
                        distanceToSegment(position, Offset(x1, y), Offset(x2, y))
                    }
                }
                DrawingTool.CHANNEL -> {
                    val a = Offset(xOf(d.t1), yOf(d.p1)); val b = Offset(xOf(d.t2), yOf(d.p2))
                    val legacy = ((b.y - a.y) * 0.5f).let { if (abs(it) < 0.5f) with(density) { 24.dp.toPx() } else it }
                    val dy = channelOffset(d, ::yOf, legacy)
                    minOf(distanceToSegment(position, a, b), distanceToSegment(position, a + Offset(0f, dy), b + Offset(0f, dy)))
                }
                DrawingTool.ELLIPSE -> {
                    val x1 = xOf(d.t1); val x2 = xOf(d.t2); val y1 = yOf(d.p1); val y2 = yOf(d.p2)
                    val rx = (abs(x2 - x1) / 2f).coerceAtLeast(1f); val ry = (abs(y2 - y1) / 2f).coerceAtLeast(1f)
                    val nx = (position.x - (x1 + x2) / 2f) / rx
                    val ny = (position.y - (y1 + y2) / 2f) / ry
                    abs(kotlin.math.sqrt(nx * nx + ny * ny) - 1f) * minOf(rx, ry)
                }
                DrawingTool.LONG, DrawingTool.SHORT -> {
                    val left = minOf(xOf(d.t1), xOf(d.t2)); val right = maxOf(xOf(d.t1), xOf(d.t2))
                    val top = minOf(yOf(d.p2), yOf(d.stopPrice ?: d.p1)); val bottom = maxOf(yOf(d.p2), yOf(d.stopPrice ?: d.p1))
                    if (position.x in left..right && position.y in top..bottom) 0f else minOf(
                        distanceToSegment(position, Offset(left, top), Offset(right, top)),
                        distanceToSegment(position, Offset(left, bottom), Offset(right, bottom)),
                        distanceToSegment(position, Offset(left, top), Offset(left, bottom)),
                        distanceToSegment(position, Offset(right, top), Offset(right, bottom)))
                }
                DrawingTool.RECT -> {
                    val x1 = minOf(xOf(d.t1), xOf(d.t2))
                    val x2 = maxOf(xOf(d.t1), xOf(d.t2))
                    val y1 = minOf(yOf(d.p1), yOf(d.p2))
                    val y2 = maxOf(yOf(d.p1), yOf(d.p2))
                    if (position.x in x1..x2 && position.y in y1..y2) 0f else minOf(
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

    /**
     * A selected Long/Short zone drags as a COMPLETE position from any point inside
     * its colored area that is not on a resize edge. The outer target/stop edges
     * (positionLineAt) and the two time edges (positionXEdgeAt) are matched first, so
     * whatever reaches here is the body: return "move" and the entry, target, stop and
     * both time endpoints all travel together. Empty chart space remains a pan.
     */
    fun positionAreaAt(position: Offset, box: ChartBox): Pair<ChartDrawing, String>? {
        val (start, end) = currentWindow()
        val count = end - start
        if (count < 2) return null
        val slot = slotOf(box, count)
        val shift = panShift(count, start)
        val (low, span) = activeRange()
        val band = priceBand(box, hasPanes)
        fun xOf(time: Long): Float = box.left + slot * (indexOfTime(candles, time, barIntervalMsState) - start + 0.5f + shift)
        fun yOf(price: Double): Float = band.bottom - (((price - low) / span).toFloat() * (band.bottom - band.top))
        for (drawing in drawingsState.asReversed()) {
            if (drawing.id !in selectedIdsState || (drawing.tool != DrawingTool.LONG && drawing.tool != DrawingTool.SHORT) || drawing.locked) continue
            val stop = drawing.stopPrice ?: continue
            val x1 = xOf(drawing.t1); val x2 = xOf(drawing.t2)
            val left = minOf(x1, x2); val right = maxOf(x1, x2)
            val yTarget = yOf(drawing.p2); val yEntry = yOf(drawing.p1); val yStop = yOf(stop)
            val top = minOf(yTarget, yEntry, yStop); val bottom = maxOf(yTarget, yEntry, yStop)
            if (position.x !in left..right || position.y !in top..bottom) continue
            // The edges were already claimed by positionLineAt / positionXEdgeAt, so a
            // touch that lands here is on the body: move the complete position.
            return drawing to "move"
        }
        return null
    }

    /** Resize anchors in screen space; the geometry is shared with the drawing. */
    fun drawingHandles(d: ChartDrawing, box: ChartBox): List<Pair<String, Offset>> {
        val (start, end) = currentWindow()
        val count = end - start
        if (count < 2) return emptyList()
        val slot = slotOf(box, count)
        val shift = panShift(count, start)
        val (low, span) = activeRange()
        val band = priceBand(box, hasPanes)
        fun x(t: Long) = box.left + slot * (indexOfTime(candles, t, barIntervalMsState) - start + 0.5f + shift)
        fun y(p: Double) = band.bottom - (((p - low) / span).toFloat() * (band.bottom - band.top))
        val x1 = x(d.t1); val x2 = x(d.t2); val y1 = y(d.p1); val y2 = y(d.p2)
        return when (d.tool) {
            DrawingTool.LONG, DrawingTool.SHORT -> listOf(
                // No entry handle: the entry line is part of the draggable body. The
                // target/stop edges resize from any point via positionLineAt, and the
                // time edges via positionXEdgeAt; these midpoints are just extra slop.
                "position-target-start" to Offset(x1, y2), "position-target-end" to Offset(x2, y2),
                "position-stop-start" to Offset(x1, y(d.stopPrice ?: d.p1)),
                "position-stop-end" to Offset(x2, y(d.stopPrice ?: d.p1)),
                "position-target" to Offset((x1 + x2) / 2f, y2),
                "position-stop" to Offset((x1 + x2) / 2f, y(d.stopPrice ?: d.p1)),
                "position-start" to Offset(x1, y1), "position-end" to Offset(x2, y1),
            )
            DrawingTool.HLINE -> listOf("h" to Offset(x1.coerceIn(box.left, box.plotRight), y1))
            DrawingTool.VLINE -> listOf("v" to Offset(x1, y1.coerceIn(box.top, box.plotBottom)))
            DrawingTool.RECT -> listOf(
                "edge-left" to Offset(minOf(x1, x2), (y1 + y2) / 2f),
                "edge-right" to Offset(maxOf(x1, x2), (y1 + y2) / 2f),
                "edge-top" to Offset((x1 + x2) / 2f, minOf(y1, y2)),
                "edge-bottom" to Offset((x1 + x2) / 2f, maxOf(y1, y2)),
                "a" to Offset(x1, y1), "b" to Offset(x2, y2),
                "ab" to Offset(x1, y2), "ba" to Offset(x2, y1),
            )
            DrawingTool.ELLIPSE, DrawingTool.FIB -> listOf(
                "a" to Offset(x1, y1), "b" to Offset(x2, y2),
                "ab" to Offset(x1, y2), "ba" to Offset(x2, y1),
            )
            else -> listOf("a" to Offset(x1, y1), "b" to Offset(x2, y2))
        }
    }

    /** Group frame anchored in data space and projected by the candle viewport. */
    fun groupFrame(items: List<ChartDrawing>, box: ChartBox): GroupFrame? {
        if (items.size < 2) return null
        val bounds = drawingBounds(items) ?: return null
        val (start, end) = currentWindow()
        val count = end - start
        if (count < 2) return null
        val slot = slotOf(box, count)
        val shift = panShift(count, start)
        val (low, span) = activeRange()
        val band = priceBand(box, hasPanes)
        fun x(t: Long) = box.left + slot * (indexOfTime(candles, t, barIntervalMsState) - start + 0.5f + shift)
        fun y(p: Double) = band.bottom - (((p - low) / span).toFloat() * (band.bottom - band.top))
        val left = x(bounds.minT); val right = x(bounds.maxT)
        val top = y(bounds.maxP); val bottom = y(bounds.minP)
        val centerX = (left + right) / 2f; val centerY = (top + bottom) / 2f
        val horizontal = bounds.maxT > bounds.minT
        val vertical = bounds.maxP - bounds.minP > 1e-12
        val handles = mutableListOf<Pair<String, Offset>>()
        if (horizontal) { handles += "group-left" to Offset(left, centerY); handles += "group-right" to Offset(right, centerY) }
        if (vertical) { handles += "group-top" to Offset(centerX, top); handles += "group-bottom" to Offset(centerX, bottom) }
        if (horizontal && vertical) {
            handles += "group-top-left" to Offset(left, top); handles += "group-top-right" to Offset(right, top)
            handles += "group-bottom-left" to Offset(left, bottom); handles += "group-bottom-right" to Offset(right, bottom)
        }
        return GroupFrame(bounds, left, right, top, bottom, handles)
    }

    // Axis / legend typography follows the terminal: JetBrains Mono everywhere,
    // 9.5sp on the scales and 10–12sp in the legend.
    val axisPaint = remember(density, mono, monoBold, skin) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = skin.axisText.toArgb()
            textSize = with(density) { 11.sp.toPx() }
            typeface = mono
            fontFeatureSettings = "tnum"
        }
    }
    val axisPaintBold = remember(density, mono, monoBold, skin) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = skin.axisText.toArgb()
            textSize = with(density) { 11.sp.toPx() }
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
            fontFeatureSettings = "tnum"
        }
    }
    val chipPaint = remember(density, mono, monoBold, skin) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = skin.chipText.toArgb()
            textSize = with(density) { 11.sp.toPx() }
            typeface = monoBold
            fontFeatureSettings = "tnum"
        }
    }
    val countdownPaint = remember(density, mono) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = with(density) { 10.sp.toPx() }
            typeface = mono
            fontFeatureSettings = "tnum"
        }
    }
    val chipPaintCenter = remember(density, mono, monoBold, skin) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = skin.chipText.toArgb()
            textSize = with(density) { 11.sp.toPx() }
            typeface = monoBold
            fontFeatureSettings = "tnum"
            textAlign = Paint.Align.CENTER
        }
    }
    val watermarkPaint = remember(density, mono, monoBold, skin) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = skin.watermark.toArgb()
            textSize = with(density) { 30.sp.toPx() }
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
    }
    val legendTitlePaint = remember(density, mono, monoBold, skin) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = skin.legendTitle.toArgb()
            textSize = with(density) { 13.sp.toPx() }
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
        }
    }
    val legendTfPaint = remember(density, mono, monoBold, skin) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = skin.axisText.toArgb()
            textSize = with(density) { 11.sp.toPx() }
            typeface = mono
        }
    }
    val legendLabelPaint = remember(density, mono, monoBold, skin) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = skin.legendLabel.toArgb()
            textSize = with(density) { 10.5.sp.toPx() }
            typeface = mono
            fontFeatureSettings = "tnum"
        }
    }
    val legendValuePaint = remember(density, mono, monoBold, skin) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = with(density) { 10.5.sp.toPx() }
            typeface = monoBold
            fontFeatureSettings = "tnum"
        }
    }
    val emptyPaint = remember(density, mono, monoBold, skin) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = skin.axisText.toArgb()
            textSize = with(density) { 9.5.sp.toPx() }
            typeface = mono
            textAlign = Paint.Align.CENTER
        }
    }
    val overlayPaint = remember(density, mono, monoBold, skin) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFE8E4DA.toInt()
            textSize = with(density) { 9.sp.toPx() }
            typeface = mono
        }
    }
    val overlayBgPaint = remember { Paint(Paint.ANTI_ALIAS_FLAG) }
    // Indicator labels/tables are chart furniture, so in Bento they sit on a
    // translucent tile colour instead of the classic brown scrim.
    val indicatorBg = if (Dossier.bentoMode) {
        Dossier.bento.surface2.copy(alpha = 0.82f)
    } else {
        Color(0xCC14110DL.toInt())
    }
    // Error chips, position traces and the default reward/risk pair are chart
    // furniture too: Bento uses its own tile / lime / rose voices for them.
    val chartFurniture = if (Dossier.bentoMode) Dossier.bento.surface2 else Color(0xFF20242A)
    val errorChip = if (Dossier.bentoMode) Dossier.bento.surface2.copy(alpha = 0.88f) else Color(0xDD222222)
    val rewardDefault = if (Dossier.bentoMode) Dossier.bento.action else Color(0xFF22A86D)
    val riskDefault = if (Dossier.bentoMode) Dossier.bento.rose else Color(0xFFE34F57)

    // Evaluate the actual displayed candle window, including empty time slots and
    // the extended plot margins. Merely being away from the latest bar is not an
    // error: historical candles should not trigger the recovery control.
    val visibility = if (!loading && total >= 2 && viewportSize.width > 0 && viewportSize.height > 0) {
        val box = boxOf(viewportSize.width.toFloat(), viewportSize.height.toFloat())
        val count = visibleCount(total, barsVisible)
        val (start, end) = currentWindow()
        val window = candles.subList(start, end)
        val fitted = fittedRange(window)
        if (fitted == null || box.plotRight <= box.left || pricePlotBottom(box, hasPanes) <= box.top) CandleVisibility.NO_DATA
        else {
            val (low, span) = effectiveRange(fitted, userSpan, userMid)
            val band = priceBand(box, hasPanes)
            val extent = (band.bottom - band.top).coerceAtLeast(1f)
            val visibleLow = low + ((band.bottom - pricePlotBottom(box, hasPanes)) / extent) * span
            val visibleHigh = low + ((band.bottom - box.top) / extent) * span
            candleVisibility(window, panShift(count, start), slotOf(box, count), box.plotWidth,
                visibleLow, visibleHigh, Candle::low, Candle::high)
        }
    } else CandleVisibility.NO_DATA
    val colors = Dossier.colors
    val controlBackground = bentoPalette?.surface2 ?: colors.panel
    val controlInk = bentoPalette?.accent ?: colors.bone
    val controlBorder = bentoPalette?.hairlineStrong ?: colors.lineStrong
    Box(modifier.onSizeChanged { viewportSize = it }.clipToBounds()
        .focusRequester(chartFocus)
        .onPreviewKeyEvent { event ->
            if (event.type != KeyEventType.KeyDown || !event.isAltPressed || event.isCtrlPressed || event.isMetaPressed) false
            else {
                val selected = when (event.key) {
                    Key.T -> DrawingTool.TREND
                    Key.R -> DrawingTool.RAY
                    Key.L -> DrawingTool.LINE
                    Key.H -> DrawingTool.HLINE
                    Key.V -> DrawingTool.VLINE
                    Key.B -> DrawingTool.RECT
                    Key.E -> DrawingTool.ELLIPSE
                    Key.F -> DrawingTool.FIB
                    Key.P -> DrawingTool.CHANNEL
                    Key.M -> DrawingTool.MEASURE
                    Key.G -> DrawingTool.LONG
                    Key.S -> DrawingTool.SHORT
                    else -> null
                }
                if (selected == null) false else { toolChangeState(selected); true }
            }
        }.focusable()) {
    Canvas(
        Modifier.matchParentSize()
            // Nothing may escape the card: drawings, labels and indicator tables are
            // all clipped to this canvas.
            .clipToBounds()
            // Restart after an empty/partial feed gains bars so the gesture
            // scope does not keep the old candle count after a timeframe switch.
            .pointerInput(resetKey, tool, onPlaceAlert != null, total, hasPanes, fullscreenPlot) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    chartFocus.requestFocus()
                    val box = boxOf(size.width.toFloat(), size.height.toFloat())

                    // Leave eraser taps unconsumed for detectTapGestures below.
                    if (tool == DrawingTool.ERASER) return@awaitEachGesture
                    if (tool != DrawingTool.NONE) {
                        val downPoint = pointOf(down.position, box) ?: return@awaitEachGesture
                        val secondTap = pendingDrawingStart != null
                        val anchor = pendingDrawingStart ?: downPoint
                        var current = buildDrawing(tool, anchor, downPoint)
                        var moved = false
                        var multiTouch = false
                        var completed = false
                        draft = current
                        try {
                            do {
                                val event = awaitPointerEvent()
                                if (event.changes.count { it.pressed } > 1) multiTouch = true
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed && change.previousPressed) completed = true
                                if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop) moved = true
                                pointOf(change.position, box)?.let { point ->
                                    val end = if (event.keyboardModifiers.isShiftPressed &&
                                        tool in setOf(DrawingTool.TREND, DrawingTool.RAY, DrawingTool.LINE)) point.first to anchor.second else point
                                    current = buildDrawing(tool, anchor, end)
                                    draft = current
                                }
                                event.changes.forEach { it.consume() }
                            } while (event.changes.any { it.pressed })
                        } finally {
                            draft = null
                        }
                        val pointTool = tool == DrawingTool.HLINE || tool == DrawingTool.VLINE || isPosition(tool)
                        val hasExtent = current.t1 != current.t2 || kotlin.math.abs(current.p1 - current.p2) > 1e-12
                        if (completed && !multiTouch && (pointTool || (hasExtent && (moved || secondTap)))) {
                            pendingDrawingStart = null
                            if (isPosition(current.tool) && !moved) current = buildDrawing(tool, downPoint, downPoint)
                            if (isPosition(current.tool) && current.t1 == current.t2) current = current.copy(t2 = current.t1 + barIntervalMsState.coerceAtLeast(1L) * 14)
                            addDrawingState(current)
                            // One placement completes the selected tool on touch.
                            toolChangeState(DrawingTool.NONE)
                        } else if (completed && !multiTouch && !moved && !secondTap && !pointTool) {
                            // First tap anchors a drawing; the next tap or drag places the other end.
                            pendingDrawingStart = anchor
                            draft = current
                        } else {
                            pendingDrawingStart = null
                            draft = null
                        }
                        return@awaitEachGesture
                    }

                    // First tap arms; a stationary tap on an already selected drawing
                    // opens its actions without a double-tap timer. Drags still edit.
                    suspend fun AwaitPointerEventScope.armDrawing(id: String) {
                        selectDrawingState(id)
                        crosshair = null
                        var panned = false
                        do {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: return
                            val drag = change.position - down.position
                            if (!fullscreenPlot && !panned && change.pressed) {
                                if (drag.getDistance() <= viewConfiguration.touchSlop) continue
                                if (abs(drag.y) > abs(drag.x) || change.isConsumed) return
                            }
                            if (drag.getDistance() > viewConfiguration.touchSlop) panned = true
                            if (panned) {
                                val dx = change.position.x - change.previousPosition.x
                                val dy = change.position.y - change.previousPosition.y
                                if (dx != 0f || dy != 0f) pan(dx, dy, box)
                            }
                            event.changes.forEach { it.consume() }
                        } while (event.changes.any { it.pressed })
                    }
                    // Tap a drawing to select it; dragging its handles resizes it,
                    // dragging its body moves it. Empty plot gestures still pan.
                    if (placeAlertState == null && down.position.x < box.plotRight && down.position.y < box.plotBottom) {
                        val selected = drawingsState.firstOrNull { it.id == selectedIdState }
                        val chosen = drawingsState.filter { it.id in selectedIdsState }
                        val frame = if (!multiSelectState && chosen.none { it.locked }) groupFrame(chosen, box) else null
                        val radius = with(density) { 20.dp.toPx() }
                        val groupHandle = frame?.handles?.filter { (_, p) -> (p - down.position).getDistance() <= radius }
                            ?.minByOrNull { (_, p) -> (p - down.position).getDistance() }
                        val handle = selected?.takeUnless { it.locked || selectedIdsState.size > 1 || multiSelectState }?.let { drawingHandles(it, box).filter { (_, p) -> (p - down.position).getDistance() <= radius }
                            .minByOrNull { (_, p) -> (p - down.position).getDistance() } }
        // The whole Target/Stop edge is a drag target in any state — not only the
        // midpoint handle, and not only when the drawing is selected.
        val lineHit = if (!multiSelectState) positionLineAt(down.position, box) ?: rectEdgeAt(down.position, box) ?: positionXEdgeAt(down.position, box) ?: positionAreaAt(down.position, box) else null
                        // In add/remove mode a tap toggles an entire group as one unit.
                        if (multiSelectState) {
                            val multiHit = hitTest(down.position, box)
                            if (multiHit != null) {
                                toggleSelectionState(multiHit.id)
                                do {
                                    val event = awaitPointerEvent()
                                    event.changes.forEach { it.consume() }
                                } while (event.changes.any { it.pressed })
                                return@awaitEachGesture
                            }
                        }
                        // Drag a selected set (or a persisted group) as a single undoable edit.
                        val groupHit = if (lineHit != null) null else if (groupHandle != null) selected else if (handle == null) hitTest(down.position, box) else null
                        val groupIds = groupHit?.let {
                            if (it.id in selectedIdsState) expandDrawingSelection(drawingsState, selectedIdsState)
                            else drawingUnitIds(drawingsState, it.id)
                        } ?: emptySet()
                        val groupMembers = drawingsState.filter { it.id in groupIds }
                        if (groupHit != null && groupMembers.size > 1 && groupHit.id != selectedIdState) {
                            armDrawing(groupHit.id)
                            return@awaitEachGesture
                        }
                        if (groupHit != null && groupMembers.size > 1) {
                            selectDrawingState(groupHit.id)
                            crosshair = null
                            val start = pointOf(down.position, box)
                            var current = groupMembers
                            var moved = false
                            var completed = false
                            var multiTouch = false
                            try {
                                do {
                                    val event = awaitPointerEvent()
                                    if (event.changes.count { it.pressed } > 1) multiTouch = true
                                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                    if (!change.pressed && change.previousPressed) completed = true
                                    if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop) moved = true
                                    if (moved && start != null && !multiTouch) pointOf(change.position, box)?.let { point ->
                                        current = if (groupHandle != null) resizeDrawingUnit(groupMembers, frame?.bounds, groupHandle.first, point)
                                            else moveDrawingUnit(groupMembers, start, point)
                                        groupEditDraft = current
                                    }
                                    event.changes.forEach { it.consume() }
                                } while (event.changes.any { it.pressed })
                            } finally {
                                groupEditDraft = null
                            }
                            if (completed && moved && !multiTouch && current != groupMembers) updateDrawingGroupState(current)
                            if (completed && !moved && !multiTouch) drawingMenuRequestState(groupHit.id)
                            return@awaitEachGesture
                        }
                        val hit = if (handle != null) selected else lineHit?.first ?: hitTest(down.position, box)
                        if (hit != null && hit.id != selectedIdState) {
                            armDrawing(hit.id)
                            return@awaitEachGesture
                        }
                        if (hit != null) {
                            selectDrawingState(hit.id)
                            crosshair = null
                            val start = pointOf(down.position, box)
                            val part = handle?.first ?: lineHit?.second ?: "move"
                            var moved = false
                            var completed = false
                            var multiTouch = false
                            var current: ChartDrawing = hit
                            try {
                                do {
                                    val event = awaitPointerEvent()
                                    if (event.changes.count { it.pressed } > 1) multiTouch = true
                                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                    if (!change.pressed && change.previousPressed) completed = true
                                    if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop) moved = true
                                    if (moved && start != null && !multiTouch && !hit.locked) pointOf(change.position, box)?.let { point ->
                                        current = editChartDrawing(hit, part, start, point)
                                        editDraft = current
                                    }
                                    event.changes.forEach { it.consume() }
                                } while (event.changes.any { it.pressed })
                            } finally {
                                editDraft = null
                            }
                            if (completed && moved && !multiTouch && current != hit) updateDrawingState(current)
                            if (completed && !moved && !multiTouch) drawingMenuRequestState(hit.id)
                            return@awaitEachGesture
                        }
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
                    var chartMoved = false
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
                                    lastSpan = span
                                }
                            }
                            event.changes.forEach { it.consume() }
                        } else if (pressed.size == 1 && !pinching) {
                            val change = pressed.first()
                            val drag = change.position - down.position
                            if (!chartMoved && mode == GESTURE_BODY && !fullscreenPlot) {
                                // Wait without consuming: the scrolling parent gets the
                                // entire vertical swipe. Once horizontal, keep ownership.
                                if (drag.getDistance() <= viewConfiguration.touchSlop) continue
                                if (abs(drag.y) > abs(drag.x) || change.isConsumed) return@awaitEachGesture
                            }
                            if (drag.getDistance() > viewConfiguration.touchSlop) chartMoved = true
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
                    if (selectedIdState != null && !chartMoved && !pinching) selectDrawingState(null)
                }
            }
            .pointerInput(resetKey, tool, drawings, total, hasPanes) {
                if (tool == DrawingTool.ERASER) {
                    detectTapGestures { position ->
                        val box = boxOf(size.width.toFloat(), size.height.toFloat())
                        hitTest(position, box)?.takeUnless { it.locked }?.let {
                            removeDrawingState(it)
                            toolChangeState(DrawingTool.NONE)
                        }
                    }
                }
            }
            .pointerInput(resetKey, tool, onPlaceAlert != null, total, hasPanes) {
                if (tool == DrawingTool.NONE && onPlaceAlert == null) {
                    detectTapGestures(
                        // Tap the plot to drop the crosshair there (and to read
                        // that bar's OHLC in the legend); tap again to dismiss.
                        onTap = { position ->
                            val box = boxOf(size.width.toFloat(), size.height.toFloat())
                            val inside = position.x < box.plotRight && position.y < box.plotBottom
                            crosshair = if (crosshair == null && inside) position else null
                        },
                        // No double-tap reset: it fired on accident and threw the
                        // chart away from the user's place (the web had the same
                        // double-click handler, removed for the same reason).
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
        // gestures use too (air above and below, with a separate indicator pane).
        val band = priceBand(box, paneLayers.isNotEmpty())
        val priceTop = band.top
        val priceBottom = band.bottom
        val priceHeight = (priceBottom - priceTop).coerceAtLeast(1f)

        val plotWidth = box.plotWidth
        val count = visibleCount(total, barsVisible)
        val (start, end) = windowRange(total, count, offsetBars)
        if (end - start < 2) return@Canvas
        val window: List<Candle> = candles.subList(start, end)
        val fitted = fittedRange(window) ?: return@Canvas
        val forming = if (barReveal && liveCandle != null) replayFrame(liveCandle, formation.value) else null
        val range = effectiveRange(fitted, userSpan, userMid)
        val low = range.first
        val span = range.second
        val high = low + span
        fun yOf(value: Double): Float =
            priceBottom - (((value - low) / span).toFloat() * priceHeight)

        val slot = slotOf(box, count)
        val shift = panShift(count, start)
        val geometry = PlotGeometry(
            left = plotLeft,
            top = plotTop,
            right = plotRight,
            bottom = indBottom,
            startIndex = start.toFloat() - shift,
            barWidth = slot,
            candles = candles,
            intervalMs = barIntervalMs,
            yOfPrice = { value -> yOf(value) },
        )

        val nativeCanvas = drawContext.canvas.nativeCanvas
        val dashed = PathEffect.dashPathEffect(floatArrayOf(4f, 4f), 0f)
        val axisWidthPx = with(density) { AXIS_WIDTH.toPx() }
        val chipHeight = with(density) { 18.dp.toPx() }
        val chipRadius = CornerRadius(with(density) { 3.dp.toPx() })
        // One CSS-like pixel of line, in whole device pixels, so a hairline is
        // never smeared across two rows.
        val lineW = with(density) { 1.dp.toPx() }.roundToInt().coerceAtLeast(1).toFloat()
        fun baseline(top: Float, paint: Paint): Float = top + chipHeight / 2f + paint.textSize * 0.35f
        // Candle geometry in whole device pixels: wick = one line width, body
        // parity matched to it so the wick sits dead centre on the body.
        val wickPx = lineW.roundToInt()
        val bodyCap = with(density) { 16.dp.toPx() }
        // Tighter bodies for replay low timeframes: 1m-5m looked gapped with 26% white.
        var bodyPx = (slot * 0.86f).coerceAtMost(bodyCap).roundToInt().coerceAtLeast(wickPx)
        if ((bodyPx - wickPx) % 2 != 0) bodyPx += 1
        val axisScale = priceTicks(low, high, priceHeight, with(density) { 44.dp.toPx() }, precision)

        // Script backgrounds first (behind the candles), exactly like bgcolor().
        clipRect(left = plotLeft, top = plotTop, right = plotRight, bottom = indBottom) {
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

        clipRect(left = plotLeft, top = plotTop, right = plotRight, bottom = indBottom) {
            window.forEachIndexed { index, source ->
                val candle = if (start + index == total - 1) forming ?: source else source
                val rawX = plotLeft + slot * (index + 0.5f + shift)
                val cx = if (wickPx % 2 == 1) floor(rawX) + 0.5f else rawX.roundToInt().toFloat()
                val absolute = start + index
                val shownClose = if (!barReveal && absolute == total - 1) {
                    visualClose?.takeIf { it.first == candle.time }?.second ?: candle.close
                } else candle.close
                val previous = candles.getOrNull(absolute - 1)?.close
                val reference = if (candleStyle.previousClose && previous != null && previous.isFinite()) previous else candle.open
                val up = shownClose >= reference
                val body = Color(if (up) candleStyle.bodyUp else candleStyle.bodyDown)
                val border = Color(if (up) candleStyle.borderUp else candleStyle.borderDown)
                val wick = Color(if (up) candleStyle.wickUp else candleStyle.wickDown)
                val wickTop = yOf(maxOf(candle.high, candle.open, shownClose)).roundToInt().toFloat()
                val wickBottom = maxOf(wickTop + 1f, yOf(minOf(candle.low, candle.open, shownClose)).roundToInt().toFloat())
                val bodyTop = yOf(maxOf(candle.open, shownClose)).roundToInt().toFloat()
                val bodyBottom = maxOf(bodyTop + 1f, yOf(minOf(candle.open, shownClose)).roundToInt().toFloat())
                if (candleStyle.showWick) drawRect(wick, Offset(cx - wickPx / 2f, wickTop), Size(wickPx.toFloat(), wickBottom - wickTop))
                val left = cx - bodyPx / 2f
                val height = bodyBottom - bodyTop
                if (candleStyle.showBody) drawRect(body, Offset(left, bodyTop), Size(bodyPx.toFloat(), height))
                if (candleStyle.showBorder && (!candleStyle.showBody || border != body)) {
                    val edge = minOf(1f, height)
                    drawRect(border, Offset(left, bodyTop), Size(bodyPx.toFloat(), edge))
                    drawRect(border, Offset(left, bodyBottom - edge), Size(bodyPx.toFloat(), edge))
                    drawRect(border, Offset(left, bodyTop), Size(1f, height))
                    drawRect(border, Offset(left + bodyPx - 1f, bodyTop), Size(1f, height))
                }
            }

            // Overlays use the same transform as the candles.
            drawIndicatorOverlay(layers, geometry, overlayPaint, overlayBgPaint, indicatorBg)

            // User drawings, including the one being dragged right now.
            val groupDrafts = groupEditDraft?.associateBy { it.id }
            val editedDrawings = if (groupDrafts != null) drawings.map { groupDrafts[it.id] ?: it }
                else editDraft?.let { edit -> drawings.map { if (it.id == edit.id) edit else it } } ?: drawings
            val visibleDrawings = if (draft != null) editedDrawings + draft!! else editedDrawings
            visibleDrawings.forEach { drawing ->
                val trace = if (isPosition(drawing.tool) && drawing.id != draft?.id) {
                    if (positionTraceCache.size > 512) positionTraceCache.clear()
                    // In live/static mode `t2` bounds the box's clock; in replay the
                    // tape is revealed forward bar-by-bar, so the setup stays active
                    // past its initial 14-bar rectangle width until SL or TP hits.
                    val traceStart = if (barReveal) minOf(drawing.t1, drawing.t2) else drawing.t1
                    val traceEnd = if (barReveal) null else drawing.t2
                    val key = listOf(traceStart, traceEnd, drawing.p1, drawing.p2, drawing.stopPrice)
                    if (!positionTraceCache.containsKey(key)) {
                        positionTraceCache[key] = positionTrace(
                            candles, traceStart, drawing.p1, drawing.p2,
                            drawing.stopPrice ?: Double.NaN, barIntervalMs, traceEnd,
                        )
                    }
                    positionTraceCache[key]
                } else null
                drawOneDrawing(
                    noteAnchorInk = if (drawing.id == noteAnchorId) skin.axisText.copy(alpha = if (anchorDimmed) 0.25f else 1f) else null,
                    noteTypeface = drawing.noteStyle?.typeface(context),
                    drawing = drawing,
                    candles = candles,
                    intervalMs = barIntervalMs,
                    start = start,
                    shift = shift,
                    slot = slot,
                    plotLeft = plotLeft,
                    plotRight = plotRight,
                    plotTop = plotTop,
                    plotBottom = indBottom,
                    color = drawing.color?.let { Color(android.graphics.Color.parseColor(it)) } ?: skin.axisText,
                    yOf = { value -> yOf(value) },
                    thin = false,
                    pricePrecision = axisScale.decimals,
                    selected = drawing.id in selectedDrawingIds,
                    suppressPositionPriceLabels = suppressPositionPriceLabels,
                    trace = trace,
                    visualPrice = forming?.close ?: visualClose?.takeIf { it.first == candles.lastOrNull()?.time }?.second,
                    rewardDefault = rewardDefault,
                    riskDefault = riskDefault,
                    chartFurniture = chartFurniture,
                )
            }
            val chosen = visibleDrawings.filter { it.id in selectedDrawingIds }
            val frame = if (tool == DrawingTool.NONE) groupFrame(chosen, box) else null
            if (frame != null) {
                val color = skin.axisText.copy(alpha = 0.9f)
                val dash = PathEffect.dashPathEffect(floatArrayOf(6f, 4f))
                drawLine(color, Offset(frame.left, frame.top), Offset(frame.right, frame.top), 1.dp.toPx(), pathEffect = dash)
                drawLine(color, Offset(frame.right, frame.top), Offset(frame.right, frame.bottom), 1.dp.toPx(), pathEffect = dash)
                drawLine(color, Offset(frame.right, frame.bottom), Offset(frame.left, frame.bottom), 1.dp.toPx(), pathEffect = dash)
                drawLine(color, Offset(frame.left, frame.bottom), Offset(frame.left, frame.top), 1.dp.toPx(), pathEffect = dash)
            }
        }

        // Current price and its candle's countdown share the axis chip. Historical
        // windows, expired bars and replay never masquerade as a live countdown.
        val last = window.last()
        val lastPrice = last.close
        val shownLastPrice = if (end == total) forming?.close ?: visualClose?.takeIf { it.first == last.time }?.second ?: lastPrice else lastPrice
        val lastY = yOf(shownLastPrice).coerceIn(plotTop, indBottom)
        val tagColor = if (shownLastPrice < last.open) bear else bull
        val countdown = if (end == total && !loading) candleCountdown(last.time, intervalMs, nowTick) else null
        val priceChipHeight = if (countdown != null) with(density) { 34.dp.toPx() } else chipHeight
        val priceChipTop = (lastY - chipHeight / 2f)
            .coerceIn(plotTop, (indBottom - priceChipHeight).coerceAtLeast(plotTop))
            .roundToInt().toFloat()
        drawRoundRect(
            tagColor,
            Offset(plotRight + 1.dp.toPx(), priceChipTop),
            Size((axisWidthPx - 2.dp.toPx()).coerceAtLeast(1f), priceChipHeight),
            cornerRadius = chipRadius,
        )
        val tagText = formatPrice(lastPrice, axisScale.decimals)
        chipPaint.color = onColorArgb(tagColor)
        nativeCanvas.drawText(
            tagText,
            fitTextX(chipPaint, tagText, start = plotRight + 7.dp.toPx(), width = size.width),
            baseline(priceChipTop, chipPaint),
            chipPaint,
        )
        if (countdown != null) {
            countdownPaint.color = onColorArgb(tagColor)
            nativeCanvas.drawText(
                countdown,
                fitTextX(countdownPaint, countdown, start = plotRight + 7.dp.toPx(), width = size.width),
                baseline(priceChipTop + with(density) { 15.dp.toPx() }, countdownPaint),
                countdownPaint,
            )
        }
        chipPaint.color = skin.chipText.toArgb()

        // Right price scale.
        drawLine(
            skin.grid,
            Offset(crisp(plotRight, lineW), plotTop),
            Offset(crisp(plotRight, lineW), plotBottom),
            strokeWidth = lineW,
        )
        axisScale.values.forEach { price ->
            val y = yOf(price)
            if (y >= priceChipTop - chipHeight * 0.4f && y <= priceChipTop + priceChipHeight + chipHeight * 0.4f) return@forEach
            val text = formatPrice(price, axisScale.decimals)
            nativeCanvas.drawText(
                text,
                fitTextX(axisPaint, text, plotRight + 7.dp.toPx(), size.width),
                y.roundToInt() + axisPaint.textSize * 0.35f,
                axisPaint,
            )
        }

        // Time scale: ticks on round clock values (06:00, 12:00, day numbers).
        drawLine(
            skin.grid,
            Offset(plotLeft, crisp(plotBottom, lineW)),
            Offset(plotRight, crisp(plotBottom, lineW)),
            strokeWidth = lineW,
        )
        val crossTimeFormat = SimpleDateFormat("EEE dd MMM ''yy  HH:mm", Locale.US)
        val timeBaseline = plotBottom + box.time / 2f + axisPaint.textSize * 0.35f
        timeTicks(window, slot, with(density) { 62.dp.toPx() }).forEach { tick ->
            val x = plotLeft + slot * (tick.index + 0.5f + shift)
            val paint = if (tick.strong) axisPaintBold else axisPaint
            val width = paint.measureText(tick.label)
            if (x - width / 2f < plotLeft || x + width / 2f > plotRight) return@forEach
            nativeCanvas.drawText(tick.label, x - width / 2f, timeBaseline, paint)
        }

        // ── Alert line (placed from the panel or by dragging) ─────────────────
        // Only draw it while the value is inside the visible price window; a
        // chip pinned to the edge would claim a price that is not on screen.
        val alertValue = alertLine?.takeIf { it.isFinite() && yOf(it) in plotTop..indBottom }
        if (alertValue != null) {
            val alertY = yOf(alertValue)
            val alertColor = Color.Black
            val bentoAlertColor = if (bentoMode && bentoPalette != null) bentoPalette.violet else null
            if (bentoAlertColor == null) {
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
            } else {
                drawLine(
                    color = bentoAlertColor,
                    start = Offset(plotLeft, alertY),
                    end = Offset(plotRight, alertY),
                    strokeWidth = 2.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(
                        floatArrayOf(with(density) { 10.dp.toPx() }, with(density) { 6.dp.toPx() }),
                        0f,
                    ),
                )
            }
            // The value is printed from the price that produced this row, so the
            // chip cannot disagree with the line.
            val alertText = formatPrice(alertValue, axisScale.decimals)
            val alertChipTop = (alertY - chipHeight / 2f)
                .coerceIn(plotTop, (size.height - chipHeight).coerceAtLeast(plotTop))
                .roundToInt().toFloat()
            drawRoundRect(
                bentoAlertColor ?: alertColor,
                Offset(plotRight + 1.dp.toPx(), alertChipTop),
                Size((axisWidthPx - 2.dp.toPx()).coerceAtLeast(1f), chipHeight),
                cornerRadius = chipRadius,
            )
            if (bentoAlertColor == null) {
                chipPaint.color = onColorArgb(alertColor)
            } else {
                chipPaint.color = onColorArgb(bentoAlertColor)
            }
            nativeCanvas.drawText(
                alertText,
                fitTextX(chipPaint, alertText, start = plotRight + 7.dp.toPx(), width = size.width),
                baseline(alertChipTop, chipPaint),
                chipPaint,
            )
            chipPaint.color = skin.chipText.toArgb()
        }

        // ── Crosshair ────────────────────────────────────────────────────────
        val crossPoint = crosshair
        val crossIndex = crossPoint?.let { point ->
            val index = ((point.x - plotLeft) / slot - shift).toInt()
            if (index in window.indices) index else null
        }
        if (crossPoint != null && crossIndex != null) {
            val cx = plotLeft + slot * (crossIndex + 0.5f + shift)
            val cy = crossPoint.y.coerceIn(plotTop, indBottom)
            // Full-bleed, the way the reference chart draws it: the dashed lines
            // run edge to edge across the whole surface, not just the plot.
            val crispX = crisp(cx, lineW)
            val crispY = crisp(cy, lineW)
            drawLine(skin.crosshair, Offset(crispX, 0f), Offset(crispX, size.height), lineW, pathEffect = dashed)
            drawLine(skin.crosshair, Offset(0f, crispY), Offset(size.width, crispY), lineW, pathEffect = dashed)

            val crossPrice = low + ((priceBottom - cy) / priceHeight).toDouble() * span
            val priceText = formatPrice(crossPrice, axisScale.decimals)
            val chipY = (cy - chipHeight / 2f)
                .coerceIn(plotTop, (size.height - chipHeight).coerceAtLeast(plotTop))
                .roundToInt().toFloat()
            drawRoundRect(
                skin.crosshairChip,
                Offset(plotRight + 1.dp.toPx(), chipY),
                Size((axisWidthPx - 2.dp.toPx()).coerceAtLeast(1f), chipHeight),
                cornerRadius = chipRadius,
            )
            nativeCanvas.drawText(
                priceText,
                fitTextX(chipPaint, priceText, start = plotRight + 7.dp.toPx(), width = size.width),
                baseline(chipY, chipPaint),
                chipPaint,
            )

            val timeText = crossTimeFormat.format(Date(window[crossIndex].time))
            val timeWidth = chipPaintCenter.measureText(timeText) + 16.dp.toPx()
            val chipLeft = (cx - timeWidth / 2f).coerceIn(plotLeft, plotRight - timeWidth).roundToInt().toFloat()
            val timeChipTop = (plotBottom + (box.time - chipHeight) / 2f).roundToInt().toFloat()
            drawRoundRect(
                skin.crosshairChip,
                Offset(chipLeft, timeChipTop),
                Size(timeWidth, chipHeight),
                cornerRadius = chipRadius,
            )
            nativeCanvas.drawText(
                timeText,
                chipLeft + timeWidth / 2f,
                baseline(timeChipTop, chipPaintCenter),
                chipPaintCenter,
            )
        }

        // ── Legend: symbol · timeframe · O H L C · change · volume ────────────
        val legendBarIndex = crossIndex ?: (window.size - 1)
        val selectedBar = window[legendBarIndex.coerceIn(window.indices)]
        val legendBar = forming?.takeIf { it.time == selectedBar.time } ?: selectedBar
        val legendUp = legendBar.close >= legendBar.open
        val legendColor = if (legendUp) bull else bear
        var lx = plotLeft + (7.dp + legendStartOffset).toPx()
        val ly = plotTop + 12.dp.toPx()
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

        // Do not leave a failed or empty indicator looking like an invisible overlay.
        layers.firstOrNull { it.visible && !it.error.isNullOrBlank() }?.error?.let { issue ->
            val message = issue.take(110)
            val x = plotLeft + 6.dp.toPx()
            val top = plotTop + 24.dp.toPx()
            val width = (legendLabelPaint.measureText(message) + 12.dp.toPx()).coerceAtMost((plotRight - x).coerceAtLeast(1f))
            val height = legendLabelPaint.textSize + 8.dp.toPx()
            drawRoundRect(errorChip, Offset(x, top), Size(width, height), cornerRadius = androidx.compose.ui.geometry.CornerRadius(3.dp.toPx()))
            val priorColor = legendLabelPaint.color
            legendLabelPaint.color = android.graphics.Color.WHITE
            clipRect(left = x, top = top, right = x + width, bottom = top + height) {
                nativeCanvas.drawText(message, x + 6.dp.toPx(), top + 4.dp.toPx() + legendLabelPaint.textSize, legendLabelPaint)
            }
            legendLabelPaint.color = priorColor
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
                        intervalMs = barIntervalMs,
                        yOfPrice = { value ->
                            plotBottom - (((value - paneLow) / paneSpan).toFloat() * paneExtent)
                        },
                    )
                    paneLayers.forEach { layer ->
                        drawLayerBody(layer.drawings, paneGeometry, overlayPaint, overlayBgPaint, indicatorBg, paneMode = true)
                    }
                }
            }
            drawLine(skin.grid, Offset(plotLeft, paneTop), Offset(plotRight, paneTop), strokeWidth = 1f)
        }
    }
    if (!suppressPositionPriceLabels && (visibility == CandleVisibility.OFF_TIME || visibility == CandleVisibility.OFF_PRICE)) {
        val shape = if (bentoMode) RoundedCornerShape(16.dp) else Dossier.corner(12.dp)
        val smallPane = with(density) { viewportSize.width.toDp() } < 140.dp
        val shortPane = with(density) { viewportSize.height.toDp() } < 100.dp
        IconButton(
            onClick = {
                // Keep a historical position if only the price scale went out of
                // view; otherwise return to the latest available candle.
                if (visibility == CandleVisibility.OFF_TIME) offsetBars = 0f
                pendingOffset = null
                userSpan = null
                userMid = null
                crosshair = null
            },
            modifier = Modifier.align(Alignment.BottomEnd).padding(end = if (smallPane) 4.dp else 62.dp, bottom = if (shortPane) 4.dp else 30.dp)
                .size(48.dp).shadow(6.dp, shape).clip(shape)
                .background(controlBackground).border(1.dp, controlBorder, shape),
        ) {
            Icon(Icons.Filled.CenterFocusStrong, contentDescription = "Return to candles", tint = controlInk, modifier = Modifier.size(22.dp))
        }
    }
    }
}

/** Keeps the right-hand label inside the canvas by right-aligning when it would overflow. */
private fun fitTextX(paint: Paint, text: String, start: Float, width: Float): Float {
    val measured = paint.measureText(text)
    return if (start + measured <= width - 2f) start else (width - 2f - measured).coerceAtLeast(start - 24f)
}

private fun drawingId(): String = "d" + System.nanoTime().toString().takeLast(9)

/** Fractional bar index for a data-space time, including between bars and off-screen. */
private fun indexOfTime(candles: List<Candle>, time: Long, intervalMs: Long): Float {
    if (candles.size < 2) return 0f
    val last = candles.lastIndex
    if (time <= candles.first().time) {
        val step = if (intervalMs > 0L) intervalMs else (candles[1].time - candles[0].time).coerceAtLeast(1L)
        return ((time - candles[0].time).toDouble() / step).toFloat()
    }
    if (time >= candles[last].time) {
        val step = if (intervalMs > 0L) intervalMs else (candles[last].time - candles[last - 1].time).coerceAtLeast(1L)
        return (last + (time - candles[last].time).toDouble() / step).toFloat()
    }
    var lo = 0
    var hi = last
    while (lo + 1 < hi) {
        val mid = (lo + hi) / 2
        if (candles[mid].time <= time) lo = mid else hi = mid
    }
    val step = (candles[hi].time - candles[lo].time).coerceAtLeast(1L)
    return (lo + (time - candles[lo].time).toDouble() / step).toFloat()
}

/**
 * Vertical offset of a parallel channel. The browser stores the width in price
 * units (`channelWidth`), so a channel drawn there arrives with a measured offset;
 * a channel drawn on the phone keeps the legacy half-of-the-drag offset until the
 * user picks a width.
 */
private fun channelOffset(drawing: ChartDrawing, yOf: (Double) -> Float, fallback: Float): Float {
    val width = drawing.channelWidth
    if (width != null && width > 0f) {
        val centrePrice = (drawing.p1 + drawing.p2) / 2
        val offset = abs(yOf(centrePrice - width) - yOf(centrePrice))
        if (offset.isFinite() && offset > 0.5f) return offset
    }
    return fallback
}

/** Dash pattern in pixels for the drawing, or null for a solid line. */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.dashFor(drawing: ChartDrawing): PathEffect? =
    drawing.dash.takeIf { it.size >= 2 }?.let { PathEffect.dashPathEffect(it.map { length -> length.dp.toPx() }.toFloatArray()) }

private val attachedNoteTools = setOf(DrawingTool.TREND, DrawingTool.RAY, DrawingTool.LINE, DrawingTool.HLINE,
    DrawingTool.VLINE, DrawingTool.RECT, DrawingTool.ELLIPSE, DrawingTool.CHANNEL)
private val angledNoteTools = setOf(DrawingTool.TREND, DrawingTool.RAY, DrawingTool.LINE, DrawingTool.CHANNEL)

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawOneDrawing(
    noteAnchorInk: Color?,
    noteTypeface: Typeface?,
    drawing: ChartDrawing,
    candles: List<Candle>,
    intervalMs: Long,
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
    pricePrecision: Int,
    selected: Boolean,
    suppressPositionPriceLabels: Boolean,
    trace: PositionTrace?,
    visualPrice: Double?,
    rewardDefault: Color,
    riskDefault: Color,
    chartFurniture: Color,
) {
    fun xOf(time: Long): Float =
        plotLeft + slot * (indexOfTime(candles, time, intervalMs) - start + 0.5f + shift)

    val stroke = drawing.width?.dp?.toPx() ?: if (thin) 1.5.dp.toPx() else 2.dp.toPx()
    val dash = dashFor(drawing)
    val drawingColor = color
    val fill = drawing.fillColor?.let { Color(android.graphics.Color.parseColor(it)) } ?: color
    when (drawing.tool) {
        DrawingTool.HLINE -> {
            val y = yOf(drawing.p1)
            drawLine(color.copy(alpha = 0.9f), Offset(plotLeft, y), Offset(plotRight, y), strokeWidth = stroke, pathEffect = dash)
        }
        DrawingTool.VLINE -> {
            val x = xOf(drawing.t1)
            drawLine(
                color.copy(alpha = 0.9f),
                Offset(x, plotTop),
                Offset(x, plotBottom),
                strokeWidth = stroke,
                pathEffect = dash,
            )
        }
        DrawingTool.TREND, DrawingTool.RAY, DrawingTool.LINE, DrawingTool.MEASURE -> {
            val a = Offset(xOf(drawing.t1), yOf(drawing.p1))
            val b = Offset(xOf(drawing.t2), yOf(drawing.p2))
            val ends = extendedDrawingEnds(drawing.tool, a, b, size.width + size.height)
            drawLine(color.copy(alpha = 0.9f), ends.first, ends.second, strokeWidth = stroke, pathEffect = dash)
            if (drawing.tool == DrawingTool.MEASURE) {
                val pct = if (drawing.p1 == 0.0) 0.0 else 100.0 * (drawing.p2 - drawing.p1) / drawing.p1
                val bars = (indexOfTime(candles, drawing.t2, intervalMs) - indexOfTime(candles, drawing.t1, intervalMs)).roundToInt()
                val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    this.color = drawingColor.toArgb(); textSize = 11.sp.toPx()
                    typeface = Typeface.create("monospace", Typeface.NORMAL)
                }
                drawContext.canvas.nativeCanvas.drawText(
                    String.format(Locale.US, "%d bars · %+.4f · %+.2f%%", bars, drawing.p2 - drawing.p1, pct),
                    b.x + 4.dp.toPx(), b.y - 4.dp.toPx(), paint,
                )
            }
        }
        DrawingTool.LONG, DrawingTool.SHORT -> {
            val stop = drawing.stopPrice ?: return
            val left = minOf(xOf(drawing.t1), xOf(drawing.t2)); val right = maxOf(xOf(drawing.t1), xOf(drawing.t2))
            val entry = yOf(drawing.p1); val target = yOf(drawing.p2); val stopY = yOf(stop)
            val width = (right - left).coerceAtLeast(1f)
            // Target/Stop zone colors tint their own box regions; the outcome
            // badge below keeps the fixed semantic tone regardless of these picks.
            val targetZoneColor = drawing.targetColor?.let { runCatching { Color(android.graphics.Color.parseColor(it)) }.getOrNull() }
                ?: rewardDefault
            val stopZoneColor = drawing.stopColor?.let { runCatching { Color(android.graphics.Color.parseColor(it)) }.getOrNull() }
                ?: riskDefault
            val zoneAlpha = if (selected) 0.14f else 0.10f
            drawRect(targetZoneColor.copy(alpha = zoneAlpha), Offset(left, minOf(entry, target)), Size(width, abs(target - entry)))
            drawRect(stopZoneColor.copy(alpha = zoneAlpha), Offset(left, minOf(entry, stopY)), Size(width, abs(stopY - entry)))
            if (trace != null) {
                val price = if (trace.closed) trace.price else visualPrice?.takeIf { it.isFinite() } ?: trace.price
                val progress = yOf(price.coerceIn(minOf(drawing.p2, stop), maxOf(drawing.p2, stop)))
                drawRect(chartFurniture.copy(alpha = 0.16f), Offset(left, minOf(entry, progress)), Size(width, abs(progress - entry)))
                val from = Offset(xOf(trace.touchTime), entry); val to = Offset(xOf(trace.priceTime), yOf(price))
                val arrowColor = Color.White.copy(alpha = 0.95f)
                drawLine(arrowColor, from, to, strokeWidth = 1.2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx())))
                val angle = kotlin.math.atan2((to.y - from.y).toDouble(), (to.x - from.x).toDouble())
                val length = 7.dp.toPx()
                val a = Offset(to.x - length * kotlin.math.cos(angle - 0.5).toFloat(), to.y - length * kotlin.math.sin(angle - 0.5).toFloat())
                val b = Offset(to.x - length * kotlin.math.cos(angle + 0.5).toFloat(), to.y - length * kotlin.math.sin(angle + 0.5).toFloat())
                drawLine(arrowColor, a, to, strokeWidth = 1.2.dp.toPx())
                drawLine(arrowColor, to, b, strokeWidth = 1.2.dp.toPx())
                if (!suppressPositionPriceLabels) {
                    // ── Outcome, printed at the box's own right edge ──────────────
                    // The box ends at `t2`; the candle closing there decides whether the
                    // stop or the target came first, and when neither did the trade is
                    // marked at that close. "Was I stopped?" has to be readable off the
                    // drawing itself — a stray arrow is not an answer.
                    val verdict = when (trace.outcome) {
                        PositionOutcome.STOP -> "STOP ${formatPrice(stop, pricePrecision)}"
                        PositionOutcome.TARGET -> "TARGET ${formatPrice(drawing.p2, pricePrecision)}"
                        PositionOutcome.EXPIRED -> "CLOSED ${formatPrice(trace.price, pricePrecision)}"
                        PositionOutcome.OPEN -> "OPEN"
                    }
                    val rText = trace.rMultiple?.let { value ->
                        " · " + String.format(Locale.US, "%+.2fR", value)
                    } ?: ""
                    val tone = when (trace.outcome) {
                        PositionOutcome.STOP -> riskDefault
                        PositionOutcome.TARGET -> rewardDefault
                        PositionOutcome.EXPIRED -> chartFurniture
                        PositionOutcome.OPEN -> color
                    }
                    val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        this.color = tone.toArgb(); textSize = 10.sp.toPx()
                        typeface = Typeface.create("monospace", Typeface.NORMAL)
                    }
                    val badgeText = verdict + rText
                    val canvas = drawContext.canvas.nativeCanvas
                    val badgeWidth = badgePaint.measureText(badgeText) + 10.dp.toPx()
                    val badgeX = if (right + 10.dp.toPx() + badgeWidth <= plotRight) right + 10.dp.toPx()
                        else maxOf(plotLeft, right - badgeWidth - 4.dp.toPx())
                    val badgeY = yOf(trace.price).coerceIn(plotTop + 8.dp.toPx(), plotBottom - 8.dp.toPx())
                    canvas.drawRect(badgeX, badgeY - 8.dp.toPx(), badgeX + badgeWidth, badgeY + 8.dp.toPx(), badgePaint)
                    badgePaint.color = onColorArgb(tone)
                    canvas.drawText(badgeText, badgeX + 5.dp.toPx(), badgeY + 3.5.dp.toPx(), badgePaint)
                }
            }
            // Only the entry line; the position has no perimeter border. A selected
            // position draws it a hair thicker — the same hue, just a touch more present.
            drawLine(color, Offset(left, entry), Offset(right, entry), strokeWidth = if (selected) stroke + 0.7.dp.toPx() else stroke)
            if (selected && !suppressPositionPriceLabels) {
                val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    this.color = Color.White.toArgb(); textSize = 11.sp.toPx(); typeface = Typeface.create("monospace", Typeface.NORMAL)
                }
                val backgroundPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = chartFurniture.toArgb() }
                val risk = abs(drawing.p1 - stop)
                val ratio = if (risk > 0.0) abs(drawing.p2 - drawing.p1) / risk else 0.0
                val labels = listOf("Target ${formatPrice(drawing.p2, pricePrecision)}",
                    "Entry ${formatPrice(drawing.p1, pricePrecision)} · R:R ${String.format(Locale.US, "%.2f", ratio)}",
                    "Stop ${formatPrice(stop, pricePrecision)}")
                val canvas = drawContext.canvas.nativeCanvas
                val metrics = textPaint.fontMetrics
                val step = maxOf(16.dp.toPx(), metrics.descent - metrics.ascent + 2.dp.toPx())
                val minCenter = plotTop + step - metrics.ascent + 1.dp.toPx()
                val maxCenter = maxOf(minCenter, plotBottom - step - metrics.descent - 1.dp.toPx())
                val centerY = entry.coerceIn(minCenter, maxCenter)
                labels.forEachIndexed { index, label ->
                    val padding = 4.dp.toPx()
                    val width = minOf((plotRight - plotLeft).coerceAtLeast(0f), textPaint.measureText(label) + padding * 2f)
                    val x = (right + 8.dp.toPx()).coerceIn(plotLeft, maxOf(plotLeft, plotRight - width))
                    val baseline = centerY + (index - 1) * step
                    val top = baseline + metrics.ascent - 1.dp.toPx()
                    val bottom = baseline + metrics.descent + 1.dp.toPx()
                    canvas.drawRect(x, top, x + width, bottom, backgroundPaint)
                    canvas.save()
                    canvas.clipRect(x, top, x + width, bottom)
                    val textWidth = textPaint.measureText(label)
                    textPaint.textScaleX = if (textWidth > 0f) minOf(1f, (width - padding * 2f).coerceAtLeast(0f) / textWidth) else 1f
                    canvas.drawText(label, x + padding, baseline, textPaint)
                    textPaint.textScaleX = 1f
                    canvas.restore()
                }
            }
        }
        DrawingTool.ELLIPSE -> {
            val x1 = xOf(drawing.t1); val x2 = xOf(drawing.t2)
            val y1 = yOf(drawing.p1); val y2 = yOf(drawing.p2)
            val fillAlpha = drawing.fillOpacity ?: 0f
            if (fillAlpha > 0f) drawOval(fill.copy(alpha = fillAlpha), Offset(minOf(x1, x2), minOf(y1, y2)),
                Size(abs(x2 - x1).coerceAtLeast(1f), abs(y2 - y1).coerceAtLeast(1f)))
            drawOval(color.copy(alpha = 0.9f), Offset(minOf(x1, x2), minOf(y1, y2)),
                Size(abs(x2 - x1).coerceAtLeast(1f), abs(y2 - y1).coerceAtLeast(1f)),
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = stroke))
        }
        DrawingTool.FIB -> {
            val x1 = xOf(drawing.t1); val x2 = xOf(drawing.t2)
            val y1 = yOf(drawing.p1); val y2 = yOf(drawing.p2)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.color = drawingColor.toArgb(); textSize = 10.sp.toPx()
                typeface = Typeface.create("monospace", Typeface.NORMAL)
            }
            FIB_LEVELS.forEach { level ->
                val y = fibLevelY(y1, y2, level)
                drawLine(color.copy(alpha = 0.8f), Offset(x1, y), Offset(x2, y), strokeWidth = stroke, pathEffect = dash)
                drawContext.canvas.nativeCanvas.drawText(String.format(Locale.US, "%.1f%%", level * 100f), maxOf(x1, x2) + 4.dp.toPx(), y, paint)
            }
        }
        DrawingTool.CHANNEL -> {
            val a = Offset(xOf(drawing.t1), yOf(drawing.p1))
            val b = Offset(xOf(drawing.t2), yOf(drawing.p2))
            val dy = channelOffset(drawing, yOf, ((b.y - a.y) * 0.5f).let { if (abs(it) < 0.5f) 24.dp.toPx() else it })
            val fillAlpha = drawing.fillOpacity ?: 0f
            if (fillAlpha > 0f) {
                val path = Path().apply { moveTo(a.x, a.y); lineTo(b.x, b.y); lineTo(b.x, b.y + dy); lineTo(a.x, a.y + dy); close() }
                drawPath(path, fill.copy(alpha = fillAlpha))
            }
            drawLine(color.copy(alpha = 0.9f), a, b, strokeWidth = stroke, pathEffect = dash)
            drawLine(color.copy(alpha = 0.9f), a + Offset(0f, dy), b + Offset(0f, dy), strokeWidth = stroke, pathEffect = dash)
        }
        DrawingTool.RECT -> {
            val x1 = minOf(xOf(drawing.t1), xOf(drawing.t2))
            val x2 = maxOf(xOf(drawing.t1), xOf(drawing.t2))
            val y1 = minOf(yOf(drawing.p1), yOf(drawing.p2))
            val y2 = maxOf(yOf(drawing.p1), yOf(drawing.p2))
            drawRect(
                fill.copy(alpha = drawing.fillOpacity ?: 0.10f),
                Offset(x1, y1),
                Size((x2 - x1).coerceAtLeast(1f), (y2 - y1).coerceAtLeast(1f)),
            )
            drawRect(
                color.copy(alpha = 0.85f),
                Offset(x1, y1),
                Size((x2 - x1).coerceAtLeast(1f), (y2 - y1).coerceAtLeast(1f)),
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = stroke, pathEffect = dash),
            )
            // Optional equilibrium line through the middle of the box.
            drawing.midLine?.let { style ->
                // Use round-capped, short dashes for actual dots. With the old
                // square 2dp-on / 3dp-off pattern the stroke could visually merge
                // into a continuous line on dense displays and small chart panes.
                val isDot = style == "dot"
                val effect = when (style) {
                    "dot" -> PathEffect.dashPathEffect(floatArrayOf(1.dp.toPx(), 4.dp.toPx()))
                    "dash" -> PathEffect.dashPathEffect(floatArrayOf(8.dp.toPx(), 6.dp.toPx()))
                    else -> null
                }
                val midY = (y1 + y2) / 2f
                drawLine(
                    color.copy(alpha = 0.85f), Offset(x1, midY), Offset(x2, midY),
                    strokeWidth = stroke,
                    cap = if (isDot) StrokeCap.Round else StrokeCap.Butt,
                    pathEffect = effect,
                )
            }
        }
        else -> Unit
    }
    if (drawing.note.isNotBlank() || noteAnchorInk != null) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = drawing.noteStyle?.color?.let { android.graphics.Color.parseColor(it) } ?: drawingColor.toArgb()
            textSize = (drawing.noteStyle?.fontSize ?: 12).sp.toPx()
            typeface = noteTypeface ?: Typeface.create("sans-serif", Typeface.NORMAL)
        }
        val position = ChartDrawings.notePosition(drawing.notePosition).split('-')
        val vertical = position[0]
        val horizontal = position[1]
        val left = if (drawing.tool == DrawingTool.HLINE) plotLeft else minOf(xOf(drawing.t1), xOf(drawing.t2))
        val right = if (drawing.tool == DrawingTool.HLINE) plotRight else maxOf(xOf(drawing.t1), xOf(drawing.t2))
        val top = if (drawing.tool == DrawingTool.VLINE) plotTop else minOf(yOf(drawing.p1), yOf(drawing.p2))
        val bottom = if (drawing.tool == DrawingTool.VLINE) plotBottom else maxOf(yOf(drawing.p1), yOf(drawing.p2))
        val lines = drawing.note.lines()
        val lineHeight = paint.fontSpacing
        val metrics = paint.fontMetrics
        val widths = lines.map { line ->
            if (noteAnchorInk != null && drawing.note.isBlank()) 20.dp.toPx() else paint.measureText(line)
        }
        val blockWidth = widths.maxOrNull() ?: 0f
        val blockHeight = (metrics.descent - metrics.ascent) + lines.lastIndex * lineHeight
        val lineCenter = if (drawing.tool in angledNoteTools) {
            lineNoteBlockCenter(
                x1 = xOf(drawing.t1), y1 = yOf(drawing.p1),
                x2 = xOf(drawing.t2), y2 = yOf(drawing.p2),
                horizontal = horizontal, vertical = vertical,
                textWidth = blockWidth, textHeight = blockHeight, gap = 6.dp.toPx(),
            )
        } else null
        val firstLineBaseline = lineCenter?.let {
            it.y - lines.lastIndex * lineHeight / 2f - (metrics.ascent + metrics.descent) / 2f
        }
        val anchorLine = when (vertical) {
            "top" -> lines.lastIndex.toFloat()
            "middle" -> lines.lastIndex / 2f
            else -> 0f
        }
        lines.forEachIndexed { index, line ->
            val textWidth = widths[index]
            val noteX = if (lineCenter != null) lineCenter.x - textWidth / 2f else if (drawing.tool == DrawingTool.VLINE) {
                val lineX = xOf(drawing.t1)
                when (horizontal) { "left" -> lineX - textWidth - 6.dp.toPx(); "right" -> lineX + 6.dp.toPx(); else -> lineX - textWidth / 2f }
            } else when (horizontal) {
                "center" -> (left + right - textWidth) / 2f
                "right" -> right - textWidth - 4.dp.toPx()
                else -> left + 4.dp.toPx()
            }
            val noteY = when (vertical) {
                "middle" -> (top + bottom) / 2f + paint.textSize * 0.35f
                "bottom" -> bottom + paint.textSize + 4.dp.toPx()
                else -> top - 4.dp.toPx()
            }
            val baseline = firstLineBaseline?.plus(lineHeight * index) ?: noteY + lineHeight * (index - anchorLine)
            drawContext.canvas.nativeCanvas.drawText(line, noteX, baseline, paint)
            if (noteAnchorInk != null && index == 0) {
                val radius = 9.dp.toPx()
                val x = when {
                    drawing.note.isBlank() -> noteX + textWidth / 2
                    noteX + textWidth + 2 * radius < plotRight -> noteX + textWidth + radius
                    else -> noteX - radius
                }
                val centre = Offset(x, baseline + (paint.ascent() + paint.descent()) / 2)
                val halfLine = Offset(radius, 0f)
                drawLine(noteAnchorInk, centre - halfLine, centre + halfLine, 2.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx())))
            }
        }
    }
}

// Retracement fractions measured from the *second* anchor (0%) back to the
// first (100%). Drawing starts at 100% and ends at 0%, with the standard
// 78.6 / 61.8 / 50 / 38.2 / 23.6 levels in between.
private val FIB_LEVELS = listOf(0f, 0.236f, 0.382f, 0.5f, 0.618f, 0.786f, 1f)

/** Screen y for a retracement level: level 1 is the first anchor, 0 the second. */
fun fibLevelY(y1: Float, y2: Float, level: Float): Float = y1 + (y2 - y1) * (1f - level)

private fun extendedDrawingEnds(tool: DrawingTool, a: Offset, b: Offset, extent: Float): Pair<Offset, Offset> {
    if (tool != DrawingTool.RAY && tool != DrawingTool.LINE) return a to b
    val delta = b - a
    val length = delta.getDistance()
    if (length < 0.001f) return a to b
    val reach = extent * 4f / length
    return (if (tool == DrawingTool.LINE) a - delta * reach else a) to (b + delta * reach)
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

private val AXIS_WIDTH = 62.dp
private val TIME_BAND = 26.dp

/** Display-only OHLC path. The simulation never consumes interpolated prices. */
private fun replayFrame(bar: Candle, progress: Float): Candle {
    if (progress >= 1f) return bar
    val up = bar.close >= bar.open
    val first = if (up) bar.low else bar.high
    val second = if (up) bar.high else bar.low
    val phase = progress.toDouble() * 3
    val from = if (phase < 1) bar.open else if (phase < 2) first else second
    val to = if (phase < 1) first else if (phase < 2) second else bar.close
    val t = phase % 1.0
    val close = from + (to - from) * t * t * (3 - 2 * t)
    val a = if (phase >= 1) first else bar.open
    val b = if (phase >= 2) second else bar.open
    return bar.copy(close = close, high = maxOf(bar.open, close, a, b), low = minOf(bar.open, close, a, b))
}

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
}

/**
 * The vertical band the candles are actually drawn in, after the terminal-style
 * scale margins (air above and below, and an indicator pane when present).
 *
 * Rendering and every gesture that converts a screen row to a price go through
 * this, so a line's label and its pixel row can never drift apart.
 */
private class PriceBand(val top: Float, val bottom: Float)

private fun pricePlotBottom(box: ChartBox, hasPanes: Boolean): Float {
    val frameHeight = (box.plotBottom - box.top).coerceAtLeast(1f)
    return box.plotBottom - if (hasPanes) frameHeight * 0.26f else 0f
}

private fun priceBand(box: ChartBox, hasPanes: Boolean): PriceBand {
    val indBottom = pricePlotBottom(box, hasPanes)
    val area = (indBottom - box.top).coerceAtLeast(1f)
    val top = box.top + area * OpenChartSkin.TOP_MARGIN
    val bottom = (indBottom - area * OpenChartSkin.BOTTOM_MARGIN).coerceAtLeast(top + 1f)
    return PriceBand(top, bottom)
}

/** Bars that fit in the plot, clamped to the data set. */
private fun visibleCount(total: Int, barsVisible: Float): Int {
    if (total <= 0) return 0
    val requested = if (barsVisible <= 0f) total.toFloat() else barsVisible
    return ceil(requested).toInt().coerceIn(minOf(4, total), total)
}

/** Requested horizontal slots; exceeding history simply exposes empty time. */
private fun timeSlots(total: Int, barsVisible: Float, manual: Boolean): Int =
    if (total <= 0) 0 else if (manual) ceil(barsVisible).toInt().coerceAtLeast(1)
    else visibleCount(total, barsVisible)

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

/** Snap a line centre so a [width]-px line covers whole device pixels. */
private fun crisp(value: Float, width: Float): Float =
    if (width.roundToInt() % 2 == 1) floor(value) + 0.5f else value.roundToInt().toFloat()

/** Black or white, whichever reads on [background] (pale candle themes need dark text). */
private fun onColorArgb(background: Color): Int =
    if (background.luminance() > 0.55f) 0xFF0B0E14.toInt() else 0xFFFFFFFF.toInt()

private class PriceTicks(val values: List<Double>, val decimals: Int)

/** 1-2-5 price ticks, about one per [spacing] px, so the scale reads 4085, 4090… not 4084.59. */
private fun priceTicks(low: Double, high: Double, pixels: Float, spacing: Float, precision: Int): PriceTicks {
    val target = (pixels / spacing).toInt().coerceAtLeast(3)
    val raw = ((high - low) / target).coerceAtLeast(1e-12)
    val magnitude = 10.0.pow(floor(log10(raw)))
    val norm = raw / magnitude
    val step = when {
        norm < 1.5 -> 1.0
        norm < 3.5 -> 2.0
        norm < 7.5 -> 5.0
        else -> 10.0
    } * magnitude
    val values = ArrayList<Double>()
    var price = ceil(low / step) * step
    var guard = 0
    while (price <= high + step * 1e-9 && guard++ < 64) {
        values += price
        price += step
    }
    val stepDecimals = ceil(-log10(step) - 1e-9).toInt().coerceAtLeast(0)
    val reference = abs(high)
    val cap = when {
        reference >= 1000.0 -> 2
        reference >= 100.0 -> 3
        reference >= 10.0 -> 4
        else -> 5
    }
    return PriceTicks(values, maxOf(stepDecimals, minOf(precision, cap)).coerceAtMost(6))
}

private class TimeTick(val index: Int, val label: String, val strong: Boolean)

private const val MINUTE_MS = 60_000L
private const val HOUR_MS = 3_600_000L
private const val DAY_MS = 86_400_000L
private val TIME_STEPS = longArrayOf(
    MINUTE_MS, 3 * MINUTE_MS, 5 * MINUTE_MS, 15 * MINUTE_MS, 30 * MINUTE_MS,
    HOUR_MS, 2 * HOUR_MS, 4 * HOUR_MS, 6 * HOUR_MS, 12 * HOUR_MS,
    DAY_MS, 2 * DAY_MS, 7 * DAY_MS, 30 * DAY_MS, 90 * DAY_MS, 365 * DAY_MS,
)
private val MONTH_NAMES = arrayOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")

/** Ticks at round clock times; a day change prints the day number in bold. */
private fun timeTicks(window: List<Candle>, slot: Float, minSpacing: Float): List<TimeTick> {
    if (window.size < 2) return emptyList()
    val barMs = (window[1].time - window[0].time).coerceAtLeast(1L)
    val pxPerMs = slot.toDouble() / barMs
    val step = TIME_STEPS.firstOrNull { it * pxPerMs >= minSpacing } ?: TIME_STEPS.last()
    val zone = TimeZone.getDefault()
    val calendar = Calendar.getInstance(zone)
    val firstTime = window.first().time
    val endTime = window.last().time
    val offset = zone.getOffset(firstTime).toLong()
    var time = ((firstTime + offset + step - 1) / step) * step - offset
    val ticks = ArrayList<TimeTick>()
    var cursor = 0
    var lastIndex = -1
    while (time <= endTime && ticks.size < 64) {
        while (cursor < window.size && window[cursor].time < time) cursor++
        if (cursor >= window.size) break
        if (cursor != lastIndex && window[cursor].time - time < step) {
            lastIndex = cursor
            // The label belongs to the candle at this position, even if the
            // selected tick step does not divide the candle interval evenly.
            calendar.timeInMillis = window[cursor].time
            val hour = calendar.get(Calendar.HOUR_OF_DAY)
            val minute = calendar.get(Calendar.MINUTE)
            val day = calendar.get(Calendar.DAY_OF_MONTH)
            val strong = step >= DAY_MS || (hour == 0 && minute == 0)
            val label = when {
                step >= 365 * DAY_MS -> calendar.get(Calendar.YEAR).toString()
                strong && day == 1 -> MONTH_NAMES[calendar.get(Calendar.MONTH)]
                strong -> day.toString()
                else -> String.format(Locale.US, "%02d:%02d", hour, minute)
            }
            ticks += TimeTick(cursor, label, strong)
        }
        time += step
    }
    return ticks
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

/** Nominal bar duration from labels like `M5 REPLAY`, `H1 REPLAY`, `45m`, `1D`, `30s`. */
private fun parseBarIntervalMs(label: String): Long? {
    val head = label.trim().split(Regex("\\s+")).firstOrNull()?.uppercase(Locale.US)?.takeIf { it.isNotEmpty() } ?: return null
    Regex("^M(\\d+)$").matchEntire(head)?.groupValues?.get(1)?.toLongOrNull()?.takeIf { it > 0 }?.let { return it * 60_000L }
    Regex("^(\\d+)M$").matchEntire(head)?.groupValues?.get(1)?.toLongOrNull()?.takeIf { it > 0 }?.let { return it * 60_000L }
    Regex("^H(\\d+)$").matchEntire(head)?.groupValues?.get(1)?.toLongOrNull()?.takeIf { it > 0 }?.let { return it * 3_600_000L }
    Regex("^(\\d+)H$").matchEntire(head)?.groupValues?.get(1)?.toLongOrNull()?.takeIf { it > 0 }?.let { return it * 3_600_000L }
    Regex("^D(\\d+)$").matchEntire(head)?.groupValues?.get(1)?.toLongOrNull()?.takeIf { it > 0 }?.let { return it * 86_400_000L }
    Regex("^(\\d+)D$").matchEntire(head)?.groupValues?.get(1)?.toLongOrNull()?.takeIf { it > 0 }?.let { return it * 86_400_000L }
    Regex("^S(\\d+)$").matchEntire(head)?.groupValues?.get(1)?.toLongOrNull()?.takeIf { it > 0 }?.let { return it * 1_000L }
    Regex("^(\\d+)S$").matchEntire(head)?.groupValues?.get(1)?.toLongOrNull()?.takeIf { it > 0 }?.let { return it * 1_000L }
    head.toLongOrNull()?.takeIf { it > 0 }?.let { return it * 60_000L }
    return null
}
