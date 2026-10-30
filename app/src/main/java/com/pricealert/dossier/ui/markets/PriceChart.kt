package com.pricealert.dossier.ui.markets

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pricealert.dossier.data.local.Candle
import com.pricealert.dossier.ui.theme.Dossier
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Native TradingView-data chart: candles when the chart socket delivered bars,
 * otherwise a live tick line from the quote socket. Drawing it ourselves is what
 * makes the Markets card work on networks where the embeddable widget iframe
 * never loads.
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

    Canvas(modifier) {
        val axisWidth = 60.dp.toPx()
        val timeBand = 16.dp.toPx()
        val plotLeft = 3.dp.toPx()
        val plotTop = 8.dp.toPx()
        val plotRight = (size.width - axisWidth).coerceAtLeast(plotLeft + 12f)
        val plotBottom = (size.height - timeBand).coerceAtLeast(plotTop + 12f)

        val useCandles = candles.size >= 2
        val closes = if (useCandles) candles.map { it.close } else liveSeries

        if (closes.size < 2) {
            drawContext.canvas.nativeCanvas.drawText(
                "WAITING FOR TRADINGVIEW DATA…",
                size.width / 2f,
                size.height / 2f,
                centerPaint,
            )
            return@Canvas
        }

        val highs = if (useCandles) candles.map { it.high } else liveSeries
        val lows = if (useCandles) candles.map { it.low } else liveSeries
        var low = lows.minOrNull() ?: return@Canvas
        var high = highs.maxOrNull() ?: return@Canvas
        if (!low.isFinite() || !high.isFinite()) return@Canvas
        if (high - low < 1e-9) {
            val pad = if (high != 0.0) kotlin.math.abs(high) * 0.001 else 1e-4
            low -= pad
            high += pad
        }
        val margin = (high - low) * 0.09
        low -= margin
        high += margin
        val span = high - low
        val plotWidth = plotRight - plotLeft
        val plotHeight = plotBottom - plotTop
        fun yOf(value: Double): Float =
            plotBottom - (((value - low) / span).toFloat() * plotHeight)

        val gridPaint = palette.line
        val rows = 3
        for (row in 0..rows) {
            val y = plotTop + plotHeight * row / rows
            drawLine(gridPaint, Offset(plotLeft, y), Offset(plotRight, y), strokeWidth = 1f)
            val price = high - span * row / rows
            drawContext.canvas.nativeCanvas.drawText(
                formatPrice(price, precision),
                plotRight + 7.dp.toPx(),
                y + 3.dp.toPx(),
                labelPaint,
            )
        }

        val labelEvery = if (useCandles) (candles.size / 3).coerceAtLeast(1) else (liveSeries.size / 3).coerceAtLeast(1)
        val timeFormat = SimpleDateFormat(
            if (useCandles && candles.last().time - candles.first().time > 3L * 86_400_000L) "MMM d" else "HH:mm",
            Locale.US,
        )
        val columns = 3
        for (column in 0..columns) {
            val x = plotLeft + plotWidth * column / columns
            drawLine(palette.lineFaint, Offset(x, plotTop), Offset(x, plotBottom), strokeWidth = 1f)
        }
        if (useCandles) {
            var index = candles.size - 1
            repeat(3) {
                val bar = candles.getOrNull(index) ?: return@repeat
                val x = plotLeft + plotWidth * (index + 0.5f) / candles.size
                val text = timeFormat.format(Date(bar.time))
                val width = labelPaint.measureText(text)
                drawContext.canvas.nativeCanvas.drawText(
                    text,
                    (x - width / 2f).coerceAtLeast(plotLeft),
                    plotBottom + 10.dp.toPx(),
                    labelPaint,
                )
                index -= labelEvery
            }
        }

        if (useCandles) {
            val slot = plotWidth / candles.size
            val bodyWidth = (slot * 0.62f).coerceAtLeast(1.2f)
            candles.forEachIndexed { index, candle ->
                val cx = plotLeft + slot * (index + 0.5f)
                val color = if (candle.close >= candle.open) palette.up else palette.red
                drawLine(
                    color,
                    Offset(cx, yOf(candle.high)),
                    Offset(cx, yOf(candle.low)),
                    strokeWidth = 1.1.dp.toPx(),
                )
                val top = kotlin.math.min(yOf(candle.open), yOf(candle.close))
                val bottom = kotlin.math.max(yOf(candle.open), yOf(candle.close))
                drawRect(
                    color,
                    Offset(cx - bodyWidth / 2f, top),
                    Size(bodyWidth, (bottom - top).coerceAtLeast(1.1.dp.toPx())),
                )
            }
        } else {
            val path = Path()
            val step = plotWidth / (liveSeries.size - 1).coerceAtLeast(1)
            liveSeries.forEachIndexed { index, value ->
                val x = plotLeft + step * index
                val y = yOf(value)
                if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            drawPath(path, palette.bone, style = Stroke(width = 1.6.dp.toPx()))
            val lastX = plotRight
            val lastY = yOf(liveSeries.last())
            drawLine(palette.up, Offset(lastX - 14.dp.toPx(), lastY), Offset(lastX, lastY), strokeWidth = 1.4.dp.toPx())
            drawCircle(palette.up, radius = 2.6.dp.toPx(), center = Offset(lastX, lastY))
            drawContext.canvas.nativeCanvas.drawText(
                "TICK CHART · NO CANDLES",
                plotLeft + 4.dp.toPx(),
                plotTop + 11.dp.toPx(),
                labelPaint,
            )
        }

        val lastPrice = closes.last()
        val lastY = yOf(lastPrice).coerceIn(plotTop, plotBottom)
        val tagColor: Color = if (useCandles && candles.last().close >= candles.last().open) palette.up else palette.red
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
    }
}

private fun formatPrice(value: Double, precision: Int): String =
    String.format(Locale.US, "%,.${precision}f", value)
