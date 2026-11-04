package com.pricealert.dossier.alert

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import androidx.core.graphics.ColorUtils
import com.pricealert.dossier.data.TRACKED_PAIRS
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/** Renders the live quote history and crossed target into a shareable chart image. */
object AlertChartRenderer {
    /** Layout is authored on a 1200x680 grid and drawn at [SCALE]x, so text and lines stay sharp when zoomed. */
    private const val WIDTH = 1200
    private const val HEIGHT = 680
    private const val SCALE = 2f
    private const val BACKGROUND = 0xFF0A0A0A.toInt()
    private const val PANEL = 0xFF101010.toInt()
    private const val GRID = 0xFF2A2A26.toInt()
    private const val BONE = 0xFFE9E4D6.toInt()
    private const val MUTED = 0xFF96938A.toInt()
    private const val GREEN = 0xFF3BC47A.toInt()
    private const val RED = 0xFFD13B2F.toInt()

    fun render(
        context: Context,
        eventId: String,
        pair: String,
        symbol: String,
        target: Double,
        livePrice: Double,
        history: List<Double>,
    ): String? = runCatching {
        require(livePrice.isFinite() && livePrice > 0.0)
        val meta = TRACKED_PAIRS.firstOrNull { it.symbol == symbol }
        val precision = meta?.fixed ?: 2
        val series = (history + livePrice).filter { it.isFinite() && it > 0.0 }.takeLast(60).ifEmpty { listOf(livePrice) }
        var low = min(series.minOrNull() ?: livePrice, target)
        var high = max(series.maxOrNull() ?: livePrice, target)
        val minimumSpan = max(abs(livePrice) * 0.001, 10.0.pow10(-precision))
        if (high - low < minimumSpan) {
            low = livePrice - minimumSpan / 2.0
            high = livePrice + minimumSpan / 2.0
        }
        val margin = (high - low) * 0.12
        low -= margin
        high += margin

        val bitmap = Bitmap.createBitmap((WIDTH * SCALE).toInt(), (HEIGHT * SCALE).toInt(), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.scale(SCALE, SCALE)
        canvas.drawColor(BACKGROUND)
        val plot = RectF(112f, 154f, WIDTH - 40f, HEIGHT - 84f)
        canvas.drawRoundRect(RectF(28f, 28f, WIDTH - 28f, HEIGHT - 28f), 18f, 18f, paint(PANEL, Paint.Style.FILL))

        val sans = Typeface.create("sans-serif", Typeface.NORMAL)
        val medium = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        val bold = Typeface.create("sans-serif", Typeface.BOLD)
        val titlePaint = paint(BONE, Paint.Style.FILL).apply { textSize = 40f; typeface = bold }
        val subPaint = paint(MUTED, Paint.Style.FILL).apply { textSize = 23f; typeface = sans; fontFeatureSettings = "tnum" }
        val axisPaint = paint(MUTED, Paint.Style.FILL).apply { textSize = 20f; typeface = sans; fontFeatureSettings = "tnum" }
        canvas.drawText(pair, 64f, 84f, titlePaint)
        canvas.drawText(symbol, 64f, 120f, subPaint)

        // Whole-number price ticks (4085, 4090, …) instead of arbitrary quarters of the range.
        val span = high - low
        val ticks = niceTicks(low, high, plot.height(), 76f, precision)
        val gridPaint = paint(GRID, Paint.Style.STROKE).apply { strokeWidth = 1f }
        val yFor: (Double) -> Float = { value ->
            (plot.bottom - ((value - low) / span).toFloat() * plot.height()).coerceIn(plot.top, plot.bottom)
        }
        ticks.values.forEach { value ->
            val y = yFor(value).roundToInt().toFloat()
            canvas.drawLine(plot.left, y, plot.right, y, gridPaint)
            canvas.drawText(String.format(Locale.US, "%.${ticks.decimals}f", value), 52f, y + 7f, axisPaint)
        }
        for (step in 0..5) {
            val x = (plot.left + plot.width() * step / 5f).roundToInt().toFloat()
            canvas.drawLine(x, plot.top, x, plot.bottom, gridPaint)
        }

        val trendColor = if (series.last() >= series.first()) GREEN else RED
        val line = Path()
        val xs = FloatArray(series.size)
        series.forEachIndexed { index, value ->
            val x = plot.left + (index.toFloat() / (series.lastIndex.coerceAtLeast(1))) * plot.width()
            xs[index] = x
            val y = yFor(value)
            if (index == 0) line.moveTo(x, y) else line.lineTo(x, y)
        }
        // Soft area under the line, the way a terminal draws a line series.
        val area = Path(line).apply {
            lineTo(xs.last(), plot.bottom)
            lineTo(xs.first(), plot.bottom)
            close()
        }
        canvas.drawPath(area, paint(trendColor, Paint.Style.FILL).apply {
            shader = LinearGradient(
                0f, plot.top, 0f, plot.bottom,
                ColorUtils.setAlphaComponent(trendColor, 70),
                ColorUtils.setAlphaComponent(trendColor, 0),
                Shader.TileMode.CLAMP,
            )
        })
        canvas.drawPath(line, paint(trendColor, Paint.Style.STROKE).apply {
            strokeWidth = 3.5f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        })

        val targetY = yFor(target).roundToInt().toFloat()
        val targetColor = if (target >= livePrice) GREEN else RED
        canvas.drawLine(plot.left, targetY, plot.right, targetY, paint(targetColor, Paint.Style.STROKE).apply {
            strokeWidth = 2f
            pathEffect = DashPathEffect(floatArrayOf(14f, 9f), 0f)
        })
        val targetLabel = "TARGET  ${String.format(Locale.US, "%.${ticks.decimals.coerceAtLeast(precision)}f", target)}"
        val labelPaint = paint(onColor(targetColor), Paint.Style.FILL).apply {
            textSize = 20f
            typeface = medium
            fontFeatureSettings = "tnum"
        }
        val targetTextWidth = labelPaint.measureText(targetLabel)
        val targetBox = RectF(
            plot.right - targetTextWidth - 30f,
            (targetY - 36f).coerceAtLeast(plot.top),
            plot.right,
            (targetY - 4f).coerceAtLeast(plot.top + 32f),
        )
        canvas.drawRoundRect(targetBox, 7f, 7f, paint(targetColor, Paint.Style.FILL))
        canvas.drawText(targetLabel, targetBox.left + 15f, targetBox.bottom - 9f, labelPaint)

        // Live price: dotted level, end marker and a tag on the right edge of the plot.
        val liveY = yFor(livePrice).roundToInt().toFloat()
        canvas.drawLine(plot.left, liveY, plot.right, liveY, paint(BONE, Paint.Style.STROKE).apply {
            strokeWidth = 1.5f
            alpha = 150
            pathEffect = DashPathEffect(floatArrayOf(2f, 6f), 0f)
        })
        canvas.drawCircle(plot.right, liveY, 8f, paint(BACKGROUND, Paint.Style.FILL))
        canvas.drawCircle(plot.right, liveY, 6f, paint(BONE, Paint.Style.FILL))
        val liveLabel = "LIVE  ${String.format(Locale.US, "%.${ticks.decimals.coerceAtLeast(precision)}f", livePrice)}"
        val livePaint = paint(onColor(BONE), Paint.Style.FILL).apply {
            textSize = 20f
            typeface = medium
            fontFeatureSettings = "tnum"
        }
        val liveWidth = livePaint.measureText(liveLabel)
        val belowTarget = liveY >= targetY
        val liveTop = if (belowTarget) liveY + 14f else liveY - 46f
        val liveBox = RectF(
            plot.right - liveWidth - 30f,
            liveTop.coerceIn(plot.top, plot.bottom - 32f),
            plot.right,
            liveTop.coerceIn(plot.top, plot.bottom - 32f) + 32f,
        )
        canvas.drawRoundRect(liveBox, 7f, 7f, paint(BONE, Paint.Style.FILL))
        canvas.drawText(liveLabel, liveBox.left + 15f, liveBox.bottom - 9f, livePaint)

        val footer = "YILDIRIM  ·  ${SimpleDateFormat("yyyy-MM-dd HH:mm:ss 'UTC'", Locale.US).apply { timeZone = java.util.TimeZone.getTimeZone("UTC") }.format(Date())}"
        canvas.drawText(footer, 64f, HEIGHT - 48f, subPaint)
        val imageFile = File(File(context.filesDir, "alert-charts").apply { mkdirs() }, "alert_${eventId}.jpg")
        imageFile.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 95, it) }
        bitmap.recycle()
        imageFile.absolutePath
    }.getOrNull()

    private class Ticks(val values: List<Double>, val decimals: Int)

    /** 1-2-5 steps, roughly one per [spacing] px. */
    private fun niceTicks(low: Double, high: Double, pixels: Float, spacing: Float, precision: Int): Ticks {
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
        return Ticks(values, max(stepDecimals, min(precision, 5)))
    }

    /** Dark or light label text, whichever reads on [background]. */
    private fun onColor(background: Int): Int =
        if (ColorUtils.calculateLuminance(background) > 0.4) 0xFF0A0A0A.toInt() else 0xFFFFFFFF.toInt()

    private fun paint(color: Int, style: Paint.Style) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        this.style = style
    }

    private fun Double.pow10(power: Int): Double = Math.pow(10.0, power.toDouble())
}
