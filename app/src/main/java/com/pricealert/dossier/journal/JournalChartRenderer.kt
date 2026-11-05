package com.pricealert.dossier.journal

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import com.pricealert.dossier.data.TRACKED_PAIRS
import com.pricealert.dossier.data.local.Candle
import com.pricealert.dossier.ui.markets.ChartDrawing
import com.pricealert.dossier.ui.markets.DrawingTool
import java.io.File
import java.util.Locale
import java.util.UUID
import kotlin.math.max
import kotlin.math.min

/**
 * The picture a **Send to journal** action attaches: the candles as they were on
 * screen, with the position tool's entry, stop and target drawn on top.
 *
 * Why a renderer instead of a screenshot of the Compose canvas: the chart is a
 * `Canvas` whose whole draw routine lives inside its composable, so grabbing its
 * pixels means re-architecting that function. Re-rendering the same geometry here
 * gives the same picture, at a resolution chosen for print (`2x`), and works even
 * when the chart is scrolled out of view or the sheet opened from another screen.
 *
 * The output is a lossless PNG in `files/journal/`, the exact shape the journal
 * already stores for a picked or uploaded image, so the entry shows it beside the
 * notes without a second rendering path.
 */
internal object JournalChartRenderer {
    /** Authored at 1200x680 and drawn at [SCALE]x, like the alert chart image. */
    private const val WIDTH = 1200
    private const val HEIGHT = 680
    private const val SCALE = 2f

    private const val BACKGROUND = 0xFF0A0A0A.toInt()
    private const val PANEL = 0xFF101010.toInt()
    private const val GRID = 0xFF262622.toInt()
    private const val BONE = 0xFFE9E4D6.toInt()
    private const val MUTED = 0xFF96938A.toInt()
    private const val GREEN = 0xFF3BC47A.toInt()
    private const val RED = 0xFFD13B2F.toInt()
    private const val AMBER = 0xFFE0A63A.toInt()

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
        session: String,
        note: String,
        directions: List<String> = emptyList(),
    ): String? = runCatching {
        val bars = candles.filter { it.close.isFinite() && it.close > 0.0 }.takeLast(160)
        if (bars.size < 2) return@runCatching null
        val precision = TRACKED_PAIRS.firstOrNull { it.symbol == symbol }?.fixed ?: 2

        // The price window must hold the candles *and* every level the position
        // tool carries; otherwise a target above the visible range is cropped off
        // and the picture stops telling the story.
        val positions = drawings.filter { isPositionTool(it.tool) }
        val levels = positions.flatMap { position -> listOfNotNull(position.p1, position.p2, position.stopPrice) }
        var low = min(bars.minOf { it.low }, levels.minOrNull() ?: bars.minOf { it.low })
        var high = max(bars.maxOf { it.high }, levels.maxOrNull() ?: bars.maxOf { it.high })
        val minimumSpan = max(high * 0.0005, 1e-9)
        if (high - low < minimumSpan) {
            val mid = (high + low) / 2.0
            low = mid - minimumSpan
            high = mid + minimumSpan
        }
        val margin = (high - low) * 0.10
        low -= margin
        high += margin

        val bitmap = Bitmap.createBitmap((WIDTH * SCALE).toInt(), (HEIGHT * SCALE).toInt(), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.scale(SCALE, SCALE)
        canvas.drawColor(BACKGROUND)

        val typeface = Typeface.create("sans-serif", Typeface.NORMAL)
        val typefaceBold = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val plot = RectF(96f, 150f, WIDTH - 132f, HEIGHT - 76f)
        val span = high - low
        fun xOf(index: Int): Float =
            if (bars.size <= 1) plot.left else plot.left + plot.width() * index / (bars.size - 1f)
        fun yOf(price: Double): Float = (plot.bottom - ((price - low) / span).toFloat() * plot.height())
            .coerceIn(plot.top - 40f, plot.bottom + 40f)

        // ---- panel, grid and price scale
        paint.color = PANEL
        paint.style = Paint.Style.FILL
        canvas.drawRoundRect(plot, 10f, 10f, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1f
        paint.color = GRID
        val gridRows = 5
        for (row in 0..gridRows) {
            val y = plot.top + plot.height() * row / gridRows
            canvas.drawLine(plot.left, y, plot.right, y, paint)
            val price = high - span * row / gridRows
            paint.style = Paint.Style.FILL
            paint.color = MUTED
            paint.textSize = 15f
            paint.typeface = typeface
            paint.textAlign = Paint.Align.LEFT
            canvas.drawText(format(price, precision), plot.right + 12f, y + 5f, paint)
            paint.style = Paint.Style.STROKE
            paint.color = GRID
        }

        // ---- candles
        val slot = plot.width() / bars.size
        val body = (slot * 0.62f).coerceAtLeast(1.2f)
        bars.forEachIndexed { index, bar ->
            val up = bar.close >= bar.open
            paint.color = if (up) GREEN else RED
            val x = xOf(index)
            // The wick is a stroke, the body a fill: leaving the style as FILL would
            // draw the wick as a zero-area rectangle and it would vanish.
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 1.4f
            canvas.drawLine(x, yOf(bar.high), x, yOf(bar.low), paint)
            paint.style = Paint.Style.FILL
            val top = yOf(max(bar.open, bar.close))
            val bottom = yOf(min(bar.open, bar.close))
            canvas.drawRect(x - body / 2f, top, x + body / 2f, max(bottom, top + 1f), paint)
        }

        // ---- position tools: entry, stop and target as labelled bands
        positions.forEach { position ->
            val entry = position.p1
            val target = position.p2
            val stop = position.stopPrice
            val long = position.tool == DrawingTool.LONG
            // The band between entry and target is the reward; between entry and
            // stop is the risk. Unknown stops simply draw nothing there.
            val entryY = yOf(entry)
            val targetY = yOf(target)
            val stopY = stop?.let { yOf(it) }
            paint.style = Paint.Style.FILL
            paint.color = withAlpha(GREEN, 0.16f)
            canvas.drawRect(plot.left, min(entryY, targetY), plot.right, max(entryY, targetY), paint)
            if (stopY != null) {
                paint.color = withAlpha(RED, 0.16f)
                canvas.drawRect(plot.left, min(entryY, stopY), plot.right, max(entryY, stopY), paint)
            }
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 1.6f
            paint.color = BONE
            canvas.drawLine(plot.left, entryY, plot.right, entryY, paint)
            paint.color = GREEN
            canvas.drawLine(plot.left, targetY, plot.right, targetY, paint)
            if (stopY != null) {
                paint.color = RED
                canvas.drawLine(plot.left, stopY, plot.right, stopY, paint)
            }
            // The tooltip carries the numbers the journal entry also stores.
            val risk = stop?.let { kotlin.math.abs(entry - it) }
            val reward = kotlin.math.abs(target - entry)
            val ratio = if (risk != null && risk > 0.0) String.format(Locale.US, "1 : %.2f", reward / risk) else "—"
            val label = buildString {
                append(if (long) "LONG" else "SHORT")
                append(" · entry ").append(format(entry, precision))
                append(" · target ").append(format(target, precision))
                if (stop != null) append(" · stop ").append(format(stop, precision))
                append(" · R:R ").append(ratio)
            }
            paint.style = Paint.Style.FILL
            paint.typeface = typefaceBold
            paint.textSize = 16f
            paint.textAlign = Paint.Align.LEFT
            val textWidth = paint.measureText(label)
            val chipTop = (max(entryY, targetY) + 8f).coerceAtMost(plot.bottom - 30f)
            paint.color = withAlpha(BACKGROUND, 0.86f)
            canvas.drawRoundRect(RectF(plot.left + 10f, chipTop, plot.left + 26f + textWidth, chipTop + 26f), 6f, 6f, paint)
            paint.color = if (long) GREEN else RED
            canvas.drawText(label, plot.left + 18f, chipTop + 18f, paint)
        }

        // ---- headings
        paint.style = Paint.Style.FILL
        paint.color = BONE
        paint.typeface = typefaceBold
        paint.textSize = 26f
        paint.textAlign = Paint.Align.LEFT
        canvas.drawText(symbol.ifBlank { "CHART" }, 40f, 58f, paint)
        paint.typeface = typeface
        paint.textSize = 15f
        paint.color = MUTED
        canvas.drawText(
            listOf(timeframeLabel.ifBlank { "chart" }, session, if (directions.isEmpty()) "" else directions.joinToString(" + "))
                .filter { it.isNotBlank() }.joinToString("  ·  "),
            40f, 84f, paint,
        )
        if (note.isNotBlank()) {
            paint.textSize = 15f
            paint.color = BONE
            canvas.drawText(trim(note, paint, WIDTH - 80f), 40f, 116f, paint)
        }
        paint.textSize = 13f
        paint.color = MUTED
        paint.textAlign = Paint.Align.RIGHT
        canvas.drawText(
            java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(java.util.Date()) + " · Yildirim",
            WIDTH - 40f, HEIGHT - 26f, paint,
        )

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

    private fun isPositionTool(tool: DrawingTool): Boolean =
        tool == DrawingTool.LONG || tool == DrawingTool.SHORT

    private fun format(value: Double, precision: Int): String =
        String.format(Locale.US, "%.${precision.coerceIn(0, 8)}f", value)

    private fun withAlpha(color: Int, alpha: Float): Int {
        val a = (alpha.coerceIn(0f, 1f) * 255).toInt()
        return (color and 0x00FFFFFF) or (a shl 24)
    }

    /** One line of the note, ellipsised to the width available. */
    private fun trim(text: String, paint: Paint, maxWidth: Float): String {
        val clean = text.replace(Regex("\\s+"), " ").trim()
        if (paint.measureText(clean) <= maxWidth) return clean
        var end = clean.length
        while (end > 1 && paint.measureText(clean.take(end) + "…") > maxWidth) end--
        return clean.take(end) + "…"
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
    if (tool != DrawingTool.LONG && tool != DrawingTool.SHORT) return null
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
internal fun ChartDrawing.isPositionTool(): Boolean = tool == DrawingTool.LONG || tool == DrawingTool.SHORT
