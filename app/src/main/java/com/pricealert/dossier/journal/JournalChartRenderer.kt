package com.pricealert.dossier.journal

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import com.pricealert.dossier.ui.markets.typeface
import com.pricealert.dossier.data.TRACKED_PAIRS
import com.pricealert.dossier.data.local.Candle
import com.pricealert.dossier.ui.markets.ChartDrawing
import com.pricealert.dossier.ui.markets.DrawingTool
import com.pricealert.dossier.ui.markets.lineNoteBlockCenter
import com.pricealert.dossier.ui.markets.barIntervalMsOfLabel
import com.pricealert.dossier.ui.markets.isPosition
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * A styled fallback for **Send to journal** and its optional extra-timeframe
 * pictures. The primary snapshot is cropped from the live Compose chart window;
 * this renderer is used only if that capture is unavailable and for timeframes
 * that are not currently on screen. It honors the user's chart and candle colors,
 * and keeps the position drawing without printing target / entry / stop chips.
 *
 * It mirrors the web layout (steel background, ink/green candles, grid, right price
 * scale, axis bars and the position tool) so the fallback picture is still the chart,
 * not a report page; it works even when the chart is scrolled out of view or the
 * sheet is opened from another screen.
 *
 * The note, session and direction words are deliberately not printed: the
 * journal entry carries the note itself, and the web view would have stacked
 * nothing over the candles either.
 *
 * The output is a lossless PNG in `files/journal/`, the exact shape the journal
 * already stores for a picked or uploaded image, so the entry shows it beside the
 * notes without a second rendering path.
 */
data class JournalChartStyle(
    val background: Int? = null,
    val grid: Int? = null,
    val axis: Int? = null,
    val title: Int? = null,
    val subtitle: Int? = null,
    val bull: Int? = null,
    val bear: Int? = null,
    val wickBull: Int? = null,
    val wickBear: Int? = null,
    val borderBull: Int? = null,
    val borderBear: Int? = null,
    val position: Int? = null,
    val reward: Int? = null,
    val risk: Int? = null,
    val showBody: Boolean? = null,
    val showBorder: Boolean? = null,
    val showWick: Boolean? = null,
    val viewportSlots: Int = 0,
    val viewportAspect: Float? = null,
)

internal object JournalChartRenderer {
    /** Authored at 1200x680 and drawn at [SCALE]x. */
    private const val WIDTH = 1200
    private const val HEIGHT = 680
    private const val SCALE = 2f

    /** The web chart paints up to this many bars; mirror it. */
    private const val MAX_BARS = 300

    // Steel — the dashboard's reference skin (`OpenChartSkin.steel`).
    private const val BACKGROUND = 0xFFB9BCBF.toInt()
    private const val GRID = 0x48000000 // black at ~28%, the skin's grid colour
    private const val AXIS = 0xFF4A4E52.toInt()
    private const val TITLE = 0xFF15181A.toInt()
    private const val SUBTITLE = 0xFF4A4F53.toInt()
    private const val BULL = 0xFF0AB312.toInt()
    private const val BEAR = 0xFF0F0F0F.toInt()
    private const val INK = 0xFF2B2E31.toInt()
    private const val CHIP_TEXT = 0xFFF7F8F9.toInt()
    private const val GREEN_ACCENT = 0xFF12A150.toInt()
    private const val RED_ACCENT = 0xFFD13B2F.toInt()

    // Retracement fractions measured from the *second* anchor (0%) back to the
    // first (100%), the same levels the native and web charts draw.
    private val FIB_LEVELS = floatArrayOf(0f, 0.236f, 0.382f, 0.5f, 0.618f, 0.786f, 1f)

    /**
     * Renders [candles] with every drawing in [drawings] laid over them —
     * all tool kinds, not only the position box.
     *
     * @return the absolute path of the written PNG, or null when there is nothing
     *         drawable or the encode failed — the caller then files the note alone.
     */
    fun render(
        context: Context,
        candles: List<Candle>,
        drawings: List<ChartDrawing>,
        symbol: String,
        timeframeLabel: String,
        style: JournalChartStyle = JournalChartStyle(),
    ): String? = runCatching {
        val allBars = candles.filter { it.close.isFinite() && it.close > 0.0 }
        if (allBars.isEmpty()) return@runCatching null
        val focusPositions = drawings.filter { isPosition(it.tool) }
        // A candle's timestamp is its open, not the end of its coverage. In
        // particular, an intraday position can fall inside the only daily bar.
        val step = barIntervalMsOfLabel(timeframeLabel) ?: allBars.zipWithNext()
            .mapNotNull { (a, b) -> (b.time - a.time).takeIf { it > 0 } }.minOrNull() ?: 60_000L
        if (focusPositions.any { maxOf(it.t1, it.t2) < allBars.first().time || minOf(it.t1, it.t2) >= allBars.last().time + step }) return@runCatching null
        // Keep the recent timeframe context, extending it back to older
        // drawings rather than zooming into the position in isolation.
        val recent = (allBars.size - (style.viewportSlots.takeIf { it > 0 } ?: MAX_BARS)).coerceAtLeast(0)
        val earliest = drawings.minOfOrNull { minOf(it.t1, it.t2) }
        val from = if (earliest == null) recent else min(recent,
            allBars.binarySearchBy(earliest) { it.time }.let { if (it < 0) (-it - 2).coerceAtLeast(0) else it })
        val bars = allBars.subList(from, allBars.size)
        val precision = TRACKED_PAIRS.firstOrNull { it.symbol == symbol }?.fixed ?: 2
        // A fractional bar index for a timestamp, linear past either edge — the
        // on-screen chart maps time the same way, so an anchor drawn between
        // two bars lands between them instead of on the nearest one.
        fun indexOfTime(time: Long): Float {
            val lastIdx = bars.lastIndex
            val index = when {
                time <= bars.first().time -> (time - bars.first().time).toDouble() / step
                time >= bars.last().time -> lastIdx + (time - bars.last().time).toDouble() / step
                else -> {
                    var lo = 0
                    var hi = lastIdx
                    while (lo + 1 < hi) {
                        val mid = (lo + hi) / 2
                        if (bars[mid].time <= time) lo = mid else hi = mid
                    }
                    val step = (bars[hi].time - bars[lo].time).coerceAtLeast(1L)
                    lo + (time - bars[lo].time).toDouble() / step
                }
            }
            return index.toFloat()
        }

        // The price window must hold the candles *and* every level the drawings
        // carry — a target above the visible range is cropped off and the
        // picture stops telling the story, and a trader who asked for every
        // tool on the chart means every tool, visible.
        val positions = drawings.filter { isPosition(it.tool) && it.p1.isFinite() && it.p2.isFinite() }
        val priceAnchors = drawings.flatMap { drawing ->
            val anchors = ArrayList<Double>(2)
            if (drawing.tool != DrawingTool.VLINE) {
                if (drawing.p1.isFinite()) anchors += drawing.p1
                if (drawing.p2.isFinite()) anchors += drawing.p2
            }
            if (drawing.tool == DrawingTool.CHANNEL) drawing.channelWidth?.let { offset ->
                anchors += drawing.p1 - offset
                anchors += drawing.p2 - offset
            }
            drawing.stopPrice?.takeIf { it.isFinite() }?.let { anchors += it }
            anchors
        }
        var low = min(bars.minOf { it.low }, priceAnchors.minOrNull() ?: bars.minOf { it.low })
        var high = max(bars.maxOf { it.high }, priceAnchors.maxOrNull() ?: bars.maxOf { it.high })
        val minimumSpan = max(high * 0.0005, 1e-9)
        if (high - low < minimumSpan) {
            val mid = (high + low) / 2.0
            low = mid - minimumSpan
            high = mid + minimumSpan
        }
        val margin = (high - low) * 0.08
        low -= margin
        high += margin
        val aspect = style.viewportAspect?.coerceIn(0.3f, 4f) ?: (WIDTH.toFloat() / HEIGHT)
        val frameWidth = if (aspect >= 1f) WIDTH.toFloat() else WIDTH * aspect
        val frameHeight = frameWidth / aspect
        val bitmap = Bitmap.createBitmap((frameWidth * SCALE).toInt(), (frameHeight * SCALE).toInt(), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.scale(SCALE, SCALE)
        canvas.drawColor(style.background ?: BACKGROUND)

        val typeface = Typeface.create("sans-serif", Typeface.NORMAL)
        val typefaceBold = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        val mono = Typeface.create("monospace", Typeface.NORMAL)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val plot = RectF(18f, 88f, frameWidth - 88f, frameHeight - 42f)
        val span = high - low

        val anchors = drawings.flatMap { listOf(indexOfTime(it.t1), indexOfTime(it.t2)) }
        val leftIndex = min(0f, anchors.minOrNull() ?: 0f) - 0.5f
        val rightIndex = max(bars.lastIndex.toFloat(), anchors.maxOrNull() ?: 0f) + 0.5f
        val slots = (rightIndex - leftIndex).coerceAtLeast(max(8f, style.viewportSlots.toFloat()))
        fun xAtIndex(index: Float) = plot.centerX() + plot.width() * (index - (leftIndex + rightIndex) / 2f) / slots
        fun xOf(index: Int): Float = xAtIndex(index.toFloat())

        fun yOf(price: Double): Float = (plot.bottom - ((price - low) / span).toFloat() * plot.height())
            .coerceIn(plot.top - 40f, plot.bottom + 40f)

        // X for a timestamp against the visible bars — the linear mapping the
        // on-screen chart uses, so an anchor drawn between two bars lands
        // between them instead of on the nearest one.
        fun xAtTime(time: Long): Float =
            xAtIndex(indexOfTime(time))

        // ---- legend, exactly where the web puts it: symbol, then bars
        paint.style = Paint.Style.FILL
        paint.color = style.title ?: TITLE
        paint.typeface = typefaceBold
        paint.textSize = 29f
        paint.textAlign = Paint.Align.LEFT
        canvas.drawText(symbol.ifBlank { "CHART" }, 30f, 46f, paint)
        paint.typeface = typeface
        paint.textSize = 16.5f
        paint.color = style.subtitle ?: SUBTITLE
        canvas.drawText("$timeframeLabel · ${bars.size} bars", 30f, 72f, paint)

        // ---- dotted grid, horizontal and at the date ticks
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1f
        paint.color = style.grid ?: GRID
        paint.pathEffect = DashPathEffect(floatArrayOf(2f, 3.4f), 0f)
        val gridRows = 5
        for (row in 0..gridRows) {
            val y = plot.top + plot.height() * row / gridRows
            canvas.drawLine(plot.left, y, plot.right, y, paint)
        }
        val dateTickCount = min(6, bars.size)
        for (tick in 0 until dateTickCount) {
            val index = (tick.toFloat() * (bars.size - 1) / (dateTickCount - 1).coerceAtLeast(1)).roundToInt()
            canvas.drawLine(xOf(index), plot.top, xOf(index), plot.bottom, paint)
        }
        paint.pathEffect = null

        // ---- candles: green against ink, like the reference skin
        val slot = plot.width() / slots
        val body = (slot * 0.64f).coerceAtLeast(1f)
        canvas.save()
        canvas.clipRect(plot)
        bars.forEachIndexed { index, bar ->
            val up = bar.close >= bar.open
            val bodyColor = if (up) (style.bull ?: BULL) else (style.bear ?: BEAR)
            val wickColor = if (up) (style.wickBull ?: bodyColor) else (style.wickBear ?: bodyColor)
            val borderColor = if (up) (style.borderBull ?: bodyColor) else (style.borderBear ?: bodyColor)
            val x = xOf(index)
            if (style.showWick != false) {
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = 1.3f
                paint.color = wickColor
                canvas.drawLine(x, yOf(bar.high), x, yOf(bar.low), paint)
            }
            if (style.showBody != false) {
                val top = yOf(max(bar.open, bar.close))
                val bottom = yOf(min(bar.open, bar.close))
                val bodyRect = RectF(x - body / 2f, top, x + body / 2f, max(bottom, top + 1f))
                if (style.showBorder == true) {
                    paint.style = Paint.Style.STROKE
                    paint.strokeWidth = 1f
                    paint.color = borderColor
                    canvas.drawRect(bodyRect, paint)
                }
                paint.style = Paint.Style.FILL
                paint.color = bodyColor
                val inset = if (style.showBorder == true) 0.6f else 0f
                canvas.drawRect(
                    bodyRect.left + inset,
                    bodyRect.top + inset,
                    max(bodyRect.left + inset + 0.1f, bodyRect.right - inset),
                    max(bodyRect.top + inset + 1f, bodyRect.bottom - inset),
                    paint,
                )
            }
        }

        canvas.restore()
        // ---- right price scale, aligned to the grid rows
        for (row in 0..gridRows) {
            val y = plot.top + plot.height() * row / gridRows
            val price = high - span * row / gridRows
            paint.style = Paint.Style.FILL
            paint.color = style.axis ?: AXIS
            paint.typeface = typeface
            paint.textSize = 13f
            paint.textAlign = Paint.Align.LEFT
            canvas.drawText(format(price, precision), plot.right + 10f, y + 4.5f, paint)
        }

        // ---- day-of-month axis along the bottom, like the steel reference
        val dayFormat = SimpleDateFormat("d", Locale.US)
        for (tick in 0 until dateTickCount) {
            val index = (tick.toFloat() * (bars.size - 1) / (dateTickCount - 1).coerceAtLeast(1)).roundToInt()
            paint.style = Paint.Style.FILL
            paint.color = style.axis ?: AXIS
            paint.typeface = typeface
            paint.textSize = 13f
            paint.textAlign = if (tick == 0) {
                Paint.Align.LEFT
            } else if (tick == dateTickCount - 1) {
                Paint.Align.RIGHT
            } else {
                Paint.Align.CENTER
            }
            val anchorX = xOf(index).coerceIn(plot.left, plot.right)
            canvas.drawText(dayFormat.format(Date(bars[index].time)), anchorX, frameHeight - 14f, paint)
        }

        // ---- drawings: every tool on the chart, not just the position box.
        // The picture has to show what the trader sees — candles alone were
        // "all it shows" once, and the journal is not a picture of empty bars.
        // Everything draws clipped to the plot so an extended ray or a fib
        // label never spills onto the price axis or the legend.
        fun parseDrawingColor(value: String?): Int? = value?.let {
            runCatching { android.graphics.Color.parseColor(it) }.getOrNull()
        }
        fun toolColor(drawing: ChartDrawing): Int = parseDrawingColor(drawing.color) ?: (style.position ?: INK)
        fun fillColor(drawing: ChartDrawing): Int = parseDrawingColor(drawing.fillColor) ?: toolColor(drawing)
        fun strokeOn(drawing: ChartDrawing, alpha: Float) {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = drawing.width ?: 2f
            paint.color = withAlpha(toolColor(drawing), alpha)
            paint.pathEffect = drawing.dash.takeIf { it.size >= 2 }
                ?.let { DashPathEffect(it.toFloatArray(), 0f) }
        }

        canvas.save()
        canvas.clipRect(plot)

        drawings.filter { !isPosition(it.tool) }.forEach { drawing ->
            when (drawing.tool) {
                DrawingTool.HLINE -> {
                    val y = yOf(drawing.p1)
                    strokeOn(drawing, 0.9f)
                    canvas.drawLine(plot.left, y, plot.right, y, paint)
                    paint.pathEffect = null
                }
                DrawingTool.VLINE -> {
                    val x = xAtTime(drawing.t1)
                    strokeOn(drawing, 0.9f)
                    canvas.drawLine(x, plot.top, x, plot.bottom, paint)
                    paint.pathEffect = null
                }
                DrawingTool.TREND, DrawingTool.RAY, DrawingTool.LINE, DrawingTool.MEASURE -> {
                    val ax = xAtTime(drawing.t1)
                    val ay = yOf(drawing.p1)
                    val bx = xAtTime(drawing.t2)
                    val by = yOf(drawing.p2)
                    // Rays and extended lines run past their anchors; a segment
                    // shorter than half a pixel extends to infinity either way.
                    val endpoints: FloatArray = if (drawing.tool == DrawingTool.TREND ||
                        drawing.tool == DrawingTool.MEASURE
                    ) {
                        floatArrayOf(ax, ay, bx, by)
                    } else {
                        val dx = bx - ax
                        val dy = by - ay
                        val length = kotlin.math.hypot(dx, dy)
                        if (length < 0.5f) {
                            floatArrayOf(ax, ay, bx, by)
                        } else {
                            val reach = (plot.width() + plot.height()) * 4f / length
                            if (drawing.tool == DrawingTool.LINE) {
                                floatArrayOf(ax - dx * reach, ay - dy * reach, bx + dx * reach, by + dy * reach)
                            } else {
                                floatArrayOf(ax, ay, bx + dx * reach, by + dy * reach)
                            }
                        }
                    }
                    strokeOn(drawing, 0.9f)
                    canvas.drawLine(endpoints[0], endpoints[1], endpoints[2], endpoints[3], paint)
                    paint.pathEffect = null
                    if (drawing.tool == DrawingTool.MEASURE) {
                        val barsBetween = kotlin.math.abs(indexOfTime(drawing.t2) - indexOfTime(drawing.t1)).roundToInt()
                        val delta = drawing.p2 - drawing.p1
                        val pct = if (drawing.p1 == 0.0) 0.0 else 100.0 * delta / drawing.p1
                        paint.style = Paint.Style.FILL
                        paint.typeface = mono
                        paint.textSize = 15f
                        paint.color = withAlpha(toolColor(drawing), 0.95f)
                        paint.textAlign = Paint.Align.LEFT
                        canvas.drawText(
                            String.format(Locale.US, "%d bars · %+.4f · %+.2f%%", barsBetween, delta, pct),
                            endpoints[2] + 8f, endpoints[3] - 8f, paint,
                        )
                    }
                }
                DrawingTool.ELLIPSE -> {
                    val x1 = min(xAtTime(drawing.t1), xAtTime(drawing.t2))
                    val x2 = max(xAtTime(drawing.t1), xAtTime(drawing.t2))
                    val y1 = min(yOf(drawing.p1), yOf(drawing.p2))
                    val y2 = max(yOf(drawing.p1), yOf(drawing.p2))
                    val oval = RectF(x1, y1, max(x2, x1 + 1f), max(y2, y1 + 1f))
                    val fill = drawing.fillOpacity ?: 0f
                    if (fill > 0f) {
                        paint.style = Paint.Style.FILL
                        paint.pathEffect = null
                        paint.color = withAlpha(fillColor(drawing), fill)
                        canvas.drawOval(oval, paint)
                    }
                    strokeOn(drawing, 0.9f)
                    canvas.drawOval(oval, paint)
                    paint.pathEffect = null
                }
                DrawingTool.FIB -> {
                    val x1 = xAtTime(drawing.t1)
                    val x2 = xAtTime(drawing.t2)
                    val y1 = yOf(drawing.p1)
                    val y2 = yOf(drawing.p2)
                    FIB_LEVELS.forEach { level ->
                        val y = y1 + (y2 - y1) * (1f - level)
                        strokeOn(drawing, 0.8f)
                        canvas.drawLine(x1, y, x2, y, paint)
                        paint.pathEffect = null
                        paint.style = Paint.Style.FILL
                        paint.typeface = mono
                        paint.textSize = 13f
                        paint.color = withAlpha(toolColor(drawing), 0.9f)
                        paint.textAlign = Paint.Align.LEFT
                        canvas.drawText(
                            String.format(Locale.US, "%.1f%%", level * 100f),
                            max(x1, x2) + 6f, y + 4.5f, paint,
                        )
                    }
                }
                DrawingTool.CHANNEL -> {
                    val ax = xAtTime(drawing.t1)
                    val ay = yOf(drawing.p1)
                    val bx = xAtTime(drawing.t2)
                    val by = yOf(drawing.p2)
                    // The browser stores the width in price units; a channel drawn
                    // on the phone keeps the legacy half-of-the-drag offset.
                    val centrePrice = (drawing.p1 + drawing.p2) / 2
                    val dy = drawing.channelWidth?.takeIf { it > 0f }?.let { width ->
                        kotlin.math.abs(yOf(centrePrice - width.toDouble()) - yOf(centrePrice))
                            .takeIf { it.isFinite() && it > 2f }
                    } ?: ((by - ay) * 0.5f).let { if (kotlin.math.abs(it) < 2f) 48f else it }
                    val fill = drawing.fillOpacity ?: 0f
                    if (fill > 0f) {
                        paint.style = Paint.Style.FILL
                        paint.pathEffect = null
                        paint.color = withAlpha(fillColor(drawing), fill)
                        val path = android.graphics.Path().apply {
                            moveTo(ax, ay)
                            lineTo(bx, by)
                            lineTo(bx, by + dy)
                            lineTo(ax, ay + dy)
                            close()
                        }
                        canvas.drawPath(path, paint)
                    }
                    strokeOn(drawing, 0.9f)
                    canvas.drawLine(ax, ay, bx, by, paint)
                    canvas.drawLine(ax, ay + dy, bx, by + dy, paint)
                    paint.pathEffect = null
                }
                DrawingTool.RECT -> {
                    val x1 = min(xAtTime(drawing.t1), xAtTime(drawing.t2))
                    val x2 = max(xAtTime(drawing.t1), xAtTime(drawing.t2))
                    val y1 = min(yOf(drawing.p1), yOf(drawing.p2))
                    val y2 = max(yOf(drawing.p1), yOf(drawing.p2))
                    val rect = RectF(x1, y1, max(x2, x1 + 1f), max(y2, y1 + 1f))
                    paint.style = Paint.Style.FILL
                    paint.pathEffect = null
                    paint.color = withAlpha(fillColor(drawing), drawing.fillOpacity ?: 0.10f)
                    canvas.drawRect(rect, paint)
                    strokeOn(drawing, 0.85f)
                    canvas.drawRect(rect, paint)
                    // The equilibrium line through the middle of the box.
                    drawing.midLine?.let { style ->
                        paint.style = Paint.Style.STROKE
                        paint.strokeWidth = drawing.width ?: 2f
                        paint.color = withAlpha(toolColor(drawing), 0.85f)
                        paint.pathEffect = when (style) {
                            "dot" -> DashPathEffect(floatArrayOf(1f, 4f), 0f)
                            "dash" -> DashPathEffect(floatArrayOf(8f, 6f), 0f)
                            else -> null
                        }
                        paint.strokeCap = if (style == "dot") Paint.Cap.ROUND else Paint.Cap.BUTT
                        val midY = (y1 + y2) / 2f
                        canvas.drawLine(x1, midY, x2, midY, paint)
                    }
                    paint.pathEffect = null
                    paint.strokeCap = Paint.Cap.BUTT
                }
                else -> Unit
            }
        }

        // ---- position tools: bands, dashed anchor line, circle anchors, chips
        positions.forEach { position ->
            val entry = position.p1
            val target = position.p2
            val stop = position.stopPrice
            val entryY = yOf(entry)
            val targetY = yOf(target)
            val stopY = stop?.let { yOf(it) }
            val anchor1X = xAtTime(position.t1)
            val anchor2X = xAtTime(position.t2)
            val boxLeft = min(anchor1X, anchor2X)
            val boxRight = max(anchor1X, anchor2X)

            // Position zones follow the tool's time anchors, like the web chart;
            // they must not become full-width price bands in the journal image.
            paint.style = Paint.Style.FILL
            val rewardColor = parseDrawingColor(position.targetColor) ?: (style.reward ?: GREEN_ACCENT)
            val riskColor = parseDrawingColor(position.stopColor) ?: (style.risk ?: RED_ACCENT)
            paint.color = withAlpha(rewardColor, 0.20f)
            canvas.drawRect(boxLeft, min(entryY, targetY), boxRight, max(entryY, targetY), paint)
            if (stopY != null) {
                paint.color = withAlpha(riskColor, 0.20f)
                canvas.drawRect(boxLeft, min(entryY, stopY), boxRight, max(entryY, stopY), paint)
            }

            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 1.6f
            paint.color = parseDrawingColor(position.color) ?: (style.position ?: INK)
            canvas.drawLine(boxLeft, entryY, boxRight, entryY, paint)

            // The dashed diagonal is the tool's spine on the web view.
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 2.4f
            paint.color = parseDrawingColor(position.color) ?: (style.position ?: INK)
            paint.pathEffect = DashPathEffect(floatArrayOf(7f, 5f), 0f)
            canvas.drawLine(anchor1X, entryY, anchor2X, targetY, paint)
            paint.pathEffect = null

            val anchors = buildList {
                add(anchor1X to entryY)
                add(anchor2X to entryY)
                add(anchor2X to targetY)
                if (stopY != null) add(anchor2X to stopY)
            }
            anchors.forEach { (ax, ay) ->
                paint.style = Paint.Style.FILL
                paint.color = CHIP_TEXT
                canvas.drawCircle(ax, ay, 6.4f, paint)
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = 2.2f
                paint.color = parseDrawingColor(position.color) ?: (style.position ?: INK)
                canvas.drawCircle(ax, ay, 6.4f, paint)
            }

            // The journal image is a clean chart view, not a trade-plan
            // report: keep the position zones and handles, but never print
            // Stop / Entry / Target price labels over the candles.
        }

        // ---- notes, attached to any tool — the web prints them the same way
        drawings.filter { it.note.isNotBlank() }.forEach { drawing ->
            val note = drawing.note.trim()
            paint.style = Paint.Style.FILL
            paint.pathEffect = null
            paint.color = withAlpha(parseDrawingColor(drawing.noteStyle?.color) ?: toolColor(drawing), 0.95f)
            paint.typeface = drawing.noteStyle?.typeface(context) ?: typeface
            paint.textSize = drawing.noteStyle?.fontSize?.toFloat() ?: 16f
            paint.textAlign = Paint.Align.LEFT
            val isHline = drawing.tool == DrawingTool.HLINE
            val isVline = drawing.tool == DrawingTool.VLINE
            val left = if (isHline) plot.left else min(xAtTime(drawing.t1), xAtTime(drawing.t2))
            val right = if (isHline) plot.right else max(xAtTime(drawing.t1), xAtTime(drawing.t2))
            val top = if (isVline) plot.top else min(yOf(drawing.p1), yOf(drawing.p2))
            val bottom = if (isVline) plot.bottom else max(yOf(drawing.p1), yOf(drawing.p2))
            val lines = note.lines()
            val vertical = drawing.notePosition.substringBefore('-', "top").ifBlank { "top" }
            val horizontal = drawing.notePosition.substringAfter('-', "left").ifBlank { "left" }
            val anchorLine = when (vertical) {
                "top" -> lines.lastIndex.toFloat()
                "middle" -> lines.lastIndex / 2f
                else -> 0f
            }
            val lineWidths = lines.map { line -> paint.measureText(line) }
            val metrics = paint.fontMetrics
            val angledLine = drawing.tool in setOf(DrawingTool.TREND, DrawingTool.RAY, DrawingTool.LINE, DrawingTool.CHANNEL)
            val lineCenter = if (angledLine) {
                lineNoteBlockCenter(
                    x1 = xAtTime(drawing.t1), y1 = yOf(drawing.p1),
                    x2 = xAtTime(drawing.t2), y2 = yOf(drawing.p2),
                    horizontal = horizontal, vertical = vertical,
                    textWidth = lineWidths.maxOrNull() ?: 0f,
                    textHeight = (metrics.descent - metrics.ascent) + lines.lastIndex * paint.fontSpacing,
                    gap = 6f,
                )
            } else null
            val firstLineBaseline = lineCenter?.let {
                it.y - lines.lastIndex * paint.fontSpacing / 2f - (metrics.ascent + metrics.descent) / 2f
            }
            lines.forEachIndexed { index, line ->
                val textWidth = lineWidths[index]
                val noteX = if (lineCenter != null) lineCenter.x - textWidth / 2f else if (isVline) {
                    val lineX = xAtTime(drawing.t1)
                    when (horizontal) {
                        "left" -> lineX - textWidth - 6f
                        "right" -> lineX + 6f
                        else -> lineX - textWidth / 2f
                    }
                } else when (horizontal) {
                    "center" -> (left + right - textWidth) / 2f
                    "right" -> right - textWidth - 6f
                    else -> left + 6f
                }
                val noteY = when (vertical) {
                    "middle" -> (top + bottom) / 2f + paint.textSize * 0.35f
                    "bottom" -> bottom + paint.textSize + 6f
                    else -> top - 6f
                }
                val baseline = firstLineBaseline?.plus(paint.fontSpacing * index)
                    ?: noteY + paint.fontSpacing * (index - anchorLine)
                canvas.drawText(line, noteX, baseline, paint)
            }
        }

        canvas.restore()

        val directory = File(context.filesDir, "journal").apply { mkdirs() }
        val target = File(directory, "j_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(8)}.png")
        try {
            target.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) { "Could not encode chart image" } }
            target.absolutePath
        } catch (error: Exception) {
            target.delete()
            throw error
        } finally {
            bitmap.recycle()
        }
    }.getOrNull()

    /** Persist an on-screen chart bitmap without changing its dimensions or viewport. */
    fun saveSnapshot(context: Context, bitmap: Bitmap): String? {
        if (bitmap.isRecycled || bitmap.width < 2 || bitmap.height < 2) return null
        val directory = File(context.filesDir, "journal").apply { mkdirs() }
        val target = File(directory, "j_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(8)}.png")
        return runCatching {
            target.outputStream().use {
                check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) { "Could not encode chart snapshot" }
            }
            target.absolutePath
        }.getOrElse {
            target.delete()
            null
        }
    }

    /**
     * Removes a file [render] wrote when the entry it belonged to failed to save,
     * so a failed send does not leave an orphan picture in the journal folder.
     */
    fun discard(path: String) {
        runCatching { File(path).takeIf { it.parentFile?.name == "journal" }?.delete() }
    }

    private fun format(value: Double, precision: Int): String =
        String.format(Locale.US, "%.${precision.coerceIn(0, 8)}f", value)

    private fun withAlpha(color: Int, alpha: Float): Int {
        val a = (alpha.coerceIn(0f, 1f) * 255).toInt()
        return (color and 0x00FFFFFF) or (a shl 24)
    }
}

/** A position drawing's risk/reward, in the terms the journal note prints. */
internal data class PositionSummary(
    val direction: String,
    val entry: Double,
    val target: Double,
    val stop: Double?,
    val riskReward: Double?,
)

/**
 * The first position tool on the chart, read as entry / target / stop.
 *
 * Several position boxes can be on one chart; the journal entry describes the
 * one the chart was drawn for, and the oldest is the one placed first.
 */
internal fun ChartDrawing.positionSummary(): PositionSummary? {
    if (!isPosition(tool)) return null
    val risk = stopPrice?.let { kotlin.math.abs(p1 - it) }
    val reward = kotlin.math.abs(p2 - p1)
    return PositionSummary(
        direction = if (tool == DrawingTool.LONG) "Long" else "Short",
        entry = p1,
        target = p2,
        stop = stopPrice,
        riskReward = if (risk != null && risk > 0.0) reward / risk else null,
    )
}

/**
 * The trade plan the chart actually carries — the phone twin of the browser's
 * `detectTradePlan`.
 *
 * A position tool is the first and best source, because it holds entry, target
 * and stop in one object. When there is none, the plan is read off labelled
 * horizontal levels: a line noted `TP 4170` / `SL 4140` / `entry 4152` is exactly
 * how a screenshot's levels are drawn, and the send sheet used to file nothing at
 * all for them (an empty card with no TP, no SL and no direction). Keyword
 * matching is whole-word, so `support` is never read as `sp` and `entry` is not
 * read out of `re-entry fee`.
 *
 * @return null when the chart carries no levels at all.
 */
internal fun tradePlan(drawings: List<ChartDrawing>): PositionSummary? {
    drawings.firstNotNullOfOrNull { it.positionSummary() }?.let { return it }
    val notes = drawings.mapNotNull { drawing -> drawing.labelText()?.let { drawing to it } }
    fun level(pattern: Regex): Double? = notes
        .firstOrNull { (_, text) -> pattern.containsMatchIn(text) }
        ?.first?.p1
    val target = level(LEVEL_TARGET)
    val stop = level(LEVEL_STOP)
    val entry = level(LEVEL_ENTRY)
    if (target == null && stop == null) return null
    // A target above the entry is a long, below it a short. With no entry the
    // stop is the reference, because the target must sit on the reward side of
    // the risk: above the stop is long, below it is short.
    //
    // The old code compared the target against `minOf(target, stop)`, which is
    // just the stop whenever the target is above it — so the test answered
    // "long" for every long *and* for a short drawn with its stop on top, which
    // is the ordinary way a short is sketched. Every level-only plan came out
    // Long.
    val reference = entry ?: stop ?: target
    val direction = if (target != null && reference != null && target < reference) "Short" else "Long"
    val reward = if (entry != null && target != null) kotlin.math.abs(target - entry) else null
    val risk = if (entry != null && stop != null) kotlin.math.abs(entry - stop) else null
    return PositionSummary(
        direction = direction,
        entry = entry ?: 0.0,
        target = target ?: 0.0,
        stop = stop,
        riskReward = if (risk != null && risk > 0.0 && reward != null) reward / risk else null,
    )
}

/** The drawing's own text, whichever field the surface stored it in. */
private fun ChartDrawing.labelText(): String? {
    note.trim().takeIf { it.isNotEmpty() }?.let { return it }
    return null
}

/*
 * Level keywords, English and Persian.
 *
 * The UI is English, but a level's note is the trader's own text — `حد سود` and
 * `حد ضرر` are how a target and a stop get labelled here. English-only keywords
 * made every such line invisible, so the entry was filed with no TP and no SL.
 *
 * `\b` is a *word* boundary and Persian letters are not `\w` in Kotlin's default
 * (non-Unicode) mode, so `\bحد سود\b` can never match: adding Persian words to the
 * old pattern would have changed nothing on its own. Persian alternatives carry
 * no `\b`. An optional `[:=]` after a keyword accepts `TP 4170`, `TP: 4170` and
 * `TP=4170` as the one label they are to a human.
 */
private const val TARGET_WORDS =
    "tp|t/p|target|take[\\s-]?profit|reward|exit|profit|سود|حد\\s*سود|تارگت|هدف"
private const val STOP_WORDS =
    "sl|s/l|stop|stop[\\s-]?loss|risk|invalidation|ضرر|حد\\s*ضرر|استاپ|استاپ\\s*لاس"
private const val ENTRY_WORDS =
    "(?<!re-)entry|enter|fill|ورود|انتری"

private val LEVEL_TARGET = Regex("(?i)(?:\\b(?:$TARGET_WORDS)\\b|$TARGET_WORDS)\\s*[:=]?(?![a-z])")
private val LEVEL_STOP = Regex("(?i)(?:\\b(?:$STOP_WORDS)\\b|$STOP_WORDS)\\s*[:=]?(?![a-z])")
private val LEVEL_ENTRY = Regex("(?i)(?:\\b(?:$ENTRY_WORDS)\\b|$ENTRY_WORDS)\\s*[:=]?(?![a-z])")

/** True when [position] carries any level worth filing. */
internal fun PositionSummary.hasLevels(): Boolean = target != 0.0 || stop != null || entry != 0.0

/** The drawing tools the position summary understands, for callers filtering. */
internal fun ChartDrawing.isPositionTool(): Boolean = isPosition(tool)
