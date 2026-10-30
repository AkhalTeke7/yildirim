package com.pricealert.dossier.alert

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import com.pricealert.dossier.data.TRACKED_PAIRS
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Renders the live quote history and crossed target into a shareable chart image. */
object AlertChartRenderer {
    private const val WIDTH = 1200
    private const val HEIGHT = 680
    private const val BACKGROUND = 0xFF0A0A0A.toInt()
    private const val PANEL = 0xFF101010.toInt()
    private const val GRID = 0xFF282722.toInt()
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

        val bitmap = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(BACKGROUND)
        val plot = RectF(86f, 154f, WIDTH - 34f, HEIGHT - 78f)
        val framePaint = paint(PANEL, Paint.Style.FILL)
        canvas.drawRoundRect(RectF(28f, 28f, WIDTH - 28f, HEIGHT - 28f), 18f, 18f, framePaint)

        val titlePaint = paint(BONE, Paint.Style.FILL).apply { textSize = 38f; typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL) }
        val subPaint = paint(MUTED, Paint.Style.FILL).apply { textSize = 22f; typeface = android.graphics.Typeface.create("monospace", android.graphics.Typeface.NORMAL) }
        canvas.drawText(pair, 64f, 83f, titlePaint)
        canvas.drawText(symbol, 64f, 119f, subPaint)

        val gridPaint = paint(GRID, Paint.Style.STROKE).apply { strokeWidth = 1.5f }
        val axisPaint = paint(MUTED, Paint.Style.FILL).apply { textSize = 19f; typeface = android.graphics.Typeface.create("monospace", android.graphics.Typeface.NORMAL) }
        val span = high - low
        for (step in 0..4) {
            val fraction = step / 4f
            val y = plot.top + plot.height() * fraction
            canvas.drawLine(plot.left, y, plot.right, y, gridPaint)
            val value = high - span * fraction
            canvas.drawText(String.format(Locale.US, "%,.${precision}f", value), 44f, y + 7f, axisPaint)
        }
        for (step in 0..5) {
            val x = plot.left + plot.width() * step / 5f
            canvas.drawLine(x, plot.top, x, plot.bottom, gridPaint)
        }

        val yFor: (Double) -> Float = { value ->
            (plot.bottom - ((value - low) / span).toFloat() * plot.height()).coerceIn(plot.top, plot.bottom)
        }
        val trendColor = if (series.last() >= series.first()) GREEN else RED
        val path = Path()
        series.forEachIndexed { index, value ->
            val x = plot.left + (index.toFloat() / (series.lastIndex.coerceAtLeast(1))) * plot.width()
            val y = yFor(value)
            if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        canvas.drawPath(path, paint(trendColor, Paint.Style.STROKE).apply {
            strokeWidth = 5f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        })

        val targetY = yFor(target)
        val targetColor = if (target >= livePrice) GREEN else RED
        canvas.drawLine(plot.left, targetY, plot.right, targetY, paint(targetColor, Paint.Style.STROKE).apply {
            strokeWidth = 3f
            pathEffect = DashPathEffect(floatArrayOf(15f, 10f), 0f)
        })
        canvas.drawCircle(plot.right - 3f, targetY, 8f, paint(targetColor, Paint.Style.FILL))
        val targetLabel = "TARGET  ${String.format(Locale.US, "%,.${precision}f", target)}"
        val labelPaint = paint(BACKGROUND, Paint.Style.FILL).apply {
            textSize = 19f
            typeface = android.graphics.Typeface.create("monospace", android.graphics.Typeface.BOLD)
        }
        val targetTextWidth = labelPaint.measureText(targetLabel)
        val targetBox = RectF(plot.right - targetTextWidth - 30f, (targetY - 36f).coerceAtLeast(plot.top), plot.right, (targetY - 4f).coerceAtLeast(plot.top + 32f))
        canvas.drawRoundRect(targetBox, 7f, 7f, paint(targetColor, Paint.Style.FILL))
        canvas.drawText(targetLabel, targetBox.left + 14f, targetBox.bottom - 9f, labelPaint)

        val liveY = yFor(livePrice)
        canvas.drawCircle(plot.right, liveY, 9f, paint(BONE, Paint.Style.FILL))
        val liveLabel = "LIVE  ${String.format(Locale.US, "%,.${precision}f", livePrice)}"
        canvas.drawText(liveLabel, plot.left + 8f, (liveY - 14f).coerceAtLeast(plot.top + 22f), subPaint)

<<<<<<< HEAD
        val footer = "PRICE ALERT  ·  ${SimpleDateFormat("yyyy-MM-dd HH:mm:ss 'UTC'", Locale.US).apply { timeZone = java.util.TimeZone.getTimeZone("UTC") }.format(Date())}"
=======
        val footer = "YILDIRIM  ·  ${SimpleDateFormat("yyyy-MM-dd HH:mm:ss 'UTC'", Locale.US).apply { timeZone = java.util.TimeZone.getTimeZone("UTC") }.format(Date())}"
>>>>>>> f78e222c67aeb09e84429e3f5b0ab5e2be289ddb
        canvas.drawText(footer, 64f, HEIGHT - 48f, subPaint)
        val imageFile = File(File(context.filesDir, "alert-charts").apply { mkdirs() }, "alert_${eventId}.jpg")
        imageFile.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        bitmap.recycle()
        imageFile.absolutePath
    }.getOrNull()

    private fun paint(color: Int, style: Paint.Style) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        this.style = style
    }

    private fun Double.pow10(power: Int): Double = Math.pow(10.0, power.toDouble())
}
