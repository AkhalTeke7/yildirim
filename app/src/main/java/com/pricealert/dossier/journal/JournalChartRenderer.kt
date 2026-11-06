package com.pricealert.dossier.journal

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import com.pricealert.dossier.data.TRACKED_PAIRS
import com.pricealert.dossier.data.local.Candle
import com.pricealert.dossier.ui.markets.ChartDrawing
import com.pricealert.dossier.ui.markets.DrawingTool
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
 * The picture a **Send to journal** action attaches: a redrawn snapshot of the
 * dashboard chart in its steel "reference skin" — the light grey canvas, vivid
 * green against ink-black candles, dotted grid, the symbol legend with the bar
 * count, the right price scale and the day-of-month axis — with the position
 * tool's reward/risk bands, dashed anchor line, circle anchors and the stacked
 * `Target / Entry / Stop` chips on top — the same picture the web dashboard's
 * canvas paints by default.
 *
 * Why a renderer instead of a screenshot of the Compose canvas: the chart draw
 * lives inside a composable, so grabbing its pixels means re-architecting it.
 * Re-deriving the same geometry here gives the same look at a resolution chosen
 * for print (`2x`), and works even when the chart is scrolled out of view or the
 * sheet opened from another screen. Unlike the old print card, there is no dark
 * background, header strip or footer watermark — the surface IS the chart, so
 * the picture reads as "the chart", not as a report page.
 *
 * The note, session and direction words are deliberately not printed: the
 * journal entry carries the note itself, and the web view would have stacked
 * nothing over the candles either.
 *
 * The output is a lossless PNG in `files/journal/`, the exact shape the journal
 * already stores for a picked or uploaded image, so the entry shows it beside the
 * notes without a second rendering path.
 */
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

    /**
     * Renders [candles] with every position tool in [drawings] laid over them.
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
    ): String? = runCatching {
        val bars = candles.filter { it.close.isFinite() && it.close > 0.0 }.takeLast(MAX_BARS)
        if (bars.size < 2) return@runCatching null
        val precision = TRACKED_PAIRS.firstOrNull { it.symbol == symbol }?.fixed ?: 2

        // The price window must hold the candles *and* every level the position
        // tool carries; otherwise a target above the visible range is cropped off
        // and the picture stops telling the story.
        val positions = drawings.filter { isPosition(it.tool) }
        val levels = positions.flatMap { position -> listOfNotNull(position.p1, position.p2, position.stopPrice) }
        var low = min(bars.minOf { it.low }, levels.minOrNull() ?: bars.minOf { it.low })
        var high = max(bars.maxOf { it.high }, levels.maxOrNull() ?: bars.maxOf { it.high })
        val minimumSpan = max(high * 0.0005, 1e-9)
        if (high - low < minimumSpan) {
            val mid = (high + low) / 2.0
            low = mid - minimumSpan
            high = mid + minimumSpan
        }
        val margin = (high - low) * 0.08
        low -= margin
        high += margin

        val bitmap = Bitmap.createBitmap((WIDTH * SCALE).toInt(), (HEIGHT * SCALE).toInt(), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.scale(SCALE, SCALE)
        canvas.drawColor(BACKGROUND)

        val typeface = Typeface.create("sans-serif", Typeface.NORMAL)
        val typefaceBold = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        val mono = Typeface.create("monospace", Typeface.NORMAL)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val plot = RectF(18f, 88f, WIDTH - 88f, HEIGHT - 42f)
        val span = high - low

        fun xOf(index: Int): Float =
            if (bars.size <= 1) plot.left else plot.left + plot.width() * index / (bars.size - 1f)

        fun yOf(price: Double): Float = (plot.bottom - ((price - low) / span).toFloat() * plot.height())
            .coerceIn(plot.top - 40f, plot.bottom + 40f)

        // The position tool stores times, not bar indices; map a timestamp onto
        // the nearest rendered bar so its anchors land where the web draws them.
        fun timeIndexX(time: Long): Float {
            var bestIndex = 0
            var bestDiff = Long.MAX_VALUE
            bars.forEachIndexed { index, bar ->
                val diff = if (bar.time > time) bar.time - time else time - bar.time
                if (diff < bestDiff) {
                    bestDiff = diff
                    bestIndex = index
                }
            }
            return xOf(bestIndex)
        }

        // ---- legend, exactly where the web puts it: symbol, then bars
        paint.style = Paint.Style.FILL
        paint.color = TITLE
        paint.typeface = typefaceBold
        paint.textSize = 29f
        paint.textAlign = Paint.Align.LEFT
        canvas.drawText(symbol.ifBlank { "CHART" }, 30f, 46f, paint)
        paint.typeface = typeface
        paint.textSize = 16.5f
        paint.color = SUBTITLE
        canvas.drawText("$timeframeLabel · ${bars.size} bars", 30f, 72f, paint)

        // ---- dotted grid, horizontal and at the date ticks
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1f
        paint.color = GRID
        paint.pathEffect = DashPathEffect(floatArrayOf(2f, 3.4f), 0f)
        val gridRows = 5
        for (row in 0..gridRows) {
            val y = plot.top + plot.height() * row / gridRows
            canvas.drawLine(plot.left, y, plot.right, y, paint)
        }
        val dateTickCount = 6
        for (tick in 0 until dateTickCount) {
            val index = (tick.toFloat() * (bars.size - 1) / (dateTickCount - 1)).roundToInt()
            canvas.drawLine(xOf(index), plot.top, xOf(index), plot.bottom, paint)
        }
        paint.pathEffect = null

        // ---- candles: green against ink, like the reference skin
        val slot = plot.width() / bars.size
        val body = (slot * 0.64f).coerceAtLeast(1f)
        bars.forEachIndexed { index, bar ->
            val up = bar.close >= bar.open
            paint.color = if (up) BULL else BEAR
            val x = xOf(index)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 1.3f
            canvas.drawLine(x, yOf(bar.high), x, yOf(bar.low), paint)
            paint.style = Paint.Style.FILL
            val top = yOf(max(bar.open, bar.close))
            val bottom = yOf(min(bar.open, bar.close))
            canvas.drawRect(x - body / 2f, top, x + body / 2f, max(bottom, top + 1f), paint)
        }

        // ---- right price scale, aligned to the grid rows
        for (row in 0..gridRows) {
            val y = plot.top + plot.height() * row / gridRows
            val price = high - span * row / gridRows
            paint.style = Paint.Style.FILL
            paint.color = AXIS
            paint.typeface = typeface
            paint.textSize = 13f
            paint.textAlign = Paint.Align.LEFT
            canvas.drawText(format(price, precision), plot.right + 10f, y + 4.5f, paint)
        }

        // ---- day-of-month axis along the bottom, like the steel reference
        val dayFormat = SimpleDateFormat("d", Locale.US)
        for (tick in 0 until dateTickCount) {
            val index = (tick.toFloat() * (bars.size - 1) / (dateTickCount - 1)).roundToInt()
            paint.style = Paint.Style.FILL
            paint.color = AXIS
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
            canvas.drawText(dayFormat.format(Date(bars[index].time)), anchorX, HEIGHT - 14f, paint)
        }

        // ---- position tools: bands, dashed anchor line, circle anchors, chips
        positions.forEach { position ->
            val entry = position.p1
            val target = position.p2
            val stop = position.stopPrice
            val entryY = yOf(entry)
            val targetY = yOf(target)
            val stopY = stop?.let { yOf(it) }

            paint.style = Paint.Style.FILL
            paint.color = withAlpha(GREEN_ACCENT, 0.20f)
            canvas.drawRect(plot.left, min(entryY, targetY), plot.right, max(entryY, targetY), paint)
            if (stopY != null) {
                paint.color = withAlpha(RED_ACCENT, 0.20f)
                canvas.drawRect(plot.left, min(entryY, stopY), plot.right, max(entryY, stopY), paint)
            }

            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 1.6f
            paint.color = INK
            canvas.drawLine(plot.left, entryY, plot.right, entryY, paint)
            paint.color = GREEN_ACCENT
            canvas.drawLine(plot.left, targetY, plot.right, targetY, paint)
            if (stopY != null) {
                paint.color = RED_ACCENT
                canvas.drawLine(plot.left, stopY, plot.right, stopY, paint)
            }

            val anchor1X = timeIndexX(position.t1)
            val anchor2X = timeIndexX(position.t2)

            // The dashed diagonal is the tool's spine on the web view.
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 2.4f
            paint.color = INK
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
                paint.color = INK
                canvas.drawCircle(ax, ay, 6.4f, paint)
            }

            // Each pill sits on its OWN line, whatever the direction is: a long has
            // target above entry and stop below, a short the reverse. Sorting by
            // line Y and forcing a minimum gap keeps the pills readable when the
            // levels are close; the ladder is clamped inside the plot.
            val risk = stop?.let { kotlin.math.abs(entry - it) }
            val reward = kotlin.math.abs(target - entry)
            val ratio = if (risk != null && risk > 0.0) reward / risk else null
            val chipItems = mutableListOf<Pair<String, Float>>(
                "Target ${format(target, precision)}" to targetY,
                "Entry ${format(entry, precision)}" + (ratio?.let { String.format(Locale.US, " · R:R %.2f", it) } ?: "") to entryY,
            )
            if (stop != null && stopY != null) chipItems += "Stop ${format(stop, precision)}" to stopY
            chipItems.sortBy { it.second }
            val chipHeight = 25f
            val chipPad = 12f
            val chipGap = 6f
            val chipStep = chipHeight + chipGap
            val centers = chipItems.map { it.second }.toMutableList()
            for (i in 1 until centers.size) {
                if (centers[i] - centers[i - 1] < chipStep) centers[i] = centers[i - 1] + chipStep
            }
            val topOverflow = (plot.top + 2f) - (centers.first() - chipHeight / 2f)
            if (topOverflow > 0f) for (i in centers.indices) centers[i] += topOverflow
            val bottomOverflow = (centers.last() + chipHeight / 2f) - (plot.bottom - 2f)
            if (bottomOverflow > 0f) for (i in centers.indices) centers[i] -= bottomOverflow
            paint.typeface = mono
            paint.textSize = 13.5f
            paint.textAlign = Paint.Align.LEFT
            val chipWidth = chipItems.maxOf { paint.measureText(it.first) } + chipPad * 2f
            var chipX = anchor2X + 16f
            if (chipX + chipWidth > plot.right) chipX = anchor2X - 16f - chipWidth
            chipItems.forEachIndexed { index, (label, _) ->
                val rowTop = centers[index] - chipHeight / 2f
                paint.style = Paint.Style.FILL
                paint.color = INK
                canvas.drawRoundRect(RectF(chipX, rowTop, chipX + chipWidth, rowTop + chipHeight), 5f, 5f, paint)
                paint.color = CHIP_TEXT
                canvas.drawText(label, chipX + chipPad, rowTop + chipHeight - 7.5f, paint)
            }
        }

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

/** The drawing tools the position summary understands, for callers filtering. */
internal fun ChartDrawing.isPositionTool(): Boolean = isPosition(tool)
