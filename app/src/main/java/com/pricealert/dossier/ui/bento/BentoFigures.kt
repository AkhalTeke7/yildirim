package com.pricealert.dossier.ui.bento

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pricealert.dossier.ui.i18n.Text
import com.pricealert.dossier.ui.theme.Dossier
import java.time.LocalDate
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * The kit's figures, drawn natively: equity spark, donut, candles, weekday bars,
 * the 24-hour session clock, the PnL calendar and the win/loss streak.
 * None of these are images; they answer the Bento palette and the phone's data.
 */

data class BentoOhlc(val o: Double, val h: Double, val l: Double, val c: Double)

fun sampleBentoCandles(): List<BentoOhlc> {
    var seed = 11L
    var price = 4040.0
    fun random(): Double {
        seed = (seed * 1103515245L + 12345L) % 2147483648L
        return seed.toDouble() / 2147483648.0
    }
    return (0 until 60).map { index ->
        val open = price
        val close = open + (if (index < 14) 2.4 else if (index < 38) -2.1 else 1.3) + (random() - 0.5) * 3.0
        price = close
        BentoOhlc(open, max(open, close) + random() * 2.0, min(open, close) - random() * 2.0, close)
    }
}

private val BENTO_SAMPLE_EQUITY = listOf(-0.8f, -1.4f, -0.6f, 0.4f, 1.6f, 2.2f, 3.1f, 3.4f, 4.2f, 5.74f)

@Composable
fun BentoSparkline(
    values: List<Float>,
    modifier: Modifier = Modifier,
    color: Color = Dossier.bento.accent,
    fill: Boolean = true,
    dot: Boolean = true,
) {
    val data = if (values.size > 1) values else BENTO_SAMPLE_EQUITY
    val minValue = data.minOrNull() ?: 0f
    val maxValue = data.maxOrNull() ?: 1f
    val span = (maxValue - minValue).takeIf { it != 0f } ?: 1f
    Canvas(modifier.fillMaxWidth().height(80.dp)) {
        val points = data.mapIndexed { index, value ->
            Offset(
                x = (index.toFloat() / (data.size - 1)) * size.width,
                y = size.height * 0.95f - ((value - minValue) / span) * size.height * 0.75f,
            )
        }
        val line = Path().apply {
            points.forEachIndexed { index, point ->
                if (index == 0) moveTo(point.x, point.y) else lineTo(point.x, point.y)
            }
        }
        if (fill) {
            val area = Path().apply {
                addPath(line)
                lineTo(size.width, size.height)
                lineTo(0f, size.height)
                close()
            }
            drawPath(
                area,
                brush = Brush.verticalGradient(
                    listOf(color.copy(alpha = 0.34f), Color.Transparent),
                ),
            )
        }
        drawPath(
            line,
            color = color,
            style = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round),
        )
        if (dot) drawCircle(color = color, radius = 3.dp.toPx(), center = points.last())
    }
}

@Composable
fun BentoDonut(
    percent: Float,
    modifier: Modifier = Modifier,
    value: String? = null,
    label: String? = null,
    thickness: Dp = 11.dp,
    color: Color = Dossier.bento.accent,
    trackColor: Color = Dossier.bento.ghost,
) {
    val b = Dossier.bento
    val pct = percent.coerceIn(0f, 100f)
    Box(modifier.aspectRatio(1f), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            drawCircle(
                color = trackColor,
                style = Stroke(width = thickness.toPx()),
            )
            drawArc(
                color = color,
                startAngle = -90f,
                sweepAngle = 360f * (pct / 100f),
                useCenter = false,
                style = Stroke(width = thickness.toPx(), cap = StrokeCap.Butt),
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            BentoValue(value ?: "${pct.toInt()}%", fontSize = 30.sp)
            if (label != null) BentoLabel(label)
        }
    }
}

data class BentoBarItem(
    val name: String,
    val value: Float,
    val color: Color? = null,
    val cap: String? = null,
    val sub: String? = null,
    val accent: Boolean = false,
    val muted: Boolean = false,
)

@Composable
fun BentoHBars(items: List<BentoBarItem>, modifier: Modifier = Modifier, caps: Boolean = true, sub: Boolean = false) {
    val b = Dossier.bento
    val maxValue = max(1f, items.maxOfOrNull { abs(it.value) } ?: 1f)
    Row(
        modifier.fillMaxWidth().height(140.dp),
        horizontalArrangement = Arrangement.spacedBy(7.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        items.forEach { item ->
            val fraction = (abs(item.value) / maxValue * 0.96f).coerceAtLeast(0.04f)
            val barColor = item.color ?: when {
                item.accent -> b.accent
                item.muted -> b.ink.copy(alpha = 0.22f)
                else -> b.violetSoft
            }
            Column(
                Modifier.weight(1f).fillMaxHeight(),
                verticalArrangement = Arrangement.Bottom,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (caps && item.cap != null) BentoMono(item.cap, color = b.inkDim)
                Box(
                    Modifier
                        .fillMaxHeight(fraction)
                        .width(38.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(barColor),
                )
                BentoMono(item.name, color = b.inkSoft)
                if (sub && item.sub != null) BentoMono(item.sub, color = b.inkDim)
            }
        }
    }
}

@Composable
fun BentoCandleChart(
    candles: List<BentoOhlc>,
    modifier: Modifier = Modifier,
    symbol: String = "XAUUSD",
    interval: String = "2M",
    price: Double? = null,
    alertLevel: Double? = null,
    height: Dp = 216.dp,
    priceLabels: Boolean = true,
) {
    val b = Dossier.bento
    val data = if (candles.size > 1) candles else sampleBentoCandles()
    val last = data.last()
    val lastPrice = price ?: last.c
    val level = alertLevel ?: (lastPrice + 7.0)
    val hi = data.maxOf { it.h }
    val lo = data.minOf { it.l }
    val pad = (hi - lo) * 0.12f + 0.0001
    val maxPrice = hi + pad
    val minPrice = lo - pad
    val shape = RoundedCornerShape(26.dp)
    Box(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(b.surface)
            .border(1.dp, b.hairline, shape)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                BentoMono(symbol, color = b.ink)
                BentoMono("· $interval", color = b.inkDim)
                BentoMono("O ${"%.2f".format(last.o)}", color = b.inkDim)
                BentoMono("H ${"%.2f".format(last.h)}", color = b.inkDim)
                BentoMono("L ${"%.2f".format(last.l)}", color = b.inkDim)
            }
            Box(Modifier.fillMaxWidth().height(height)) {
                Text(
                    symbol,
                    Modifier.align(Alignment.Center),
                    fontFamily = Dossier.fonts.spaceGrotesk,
                    fontWeight = FontWeight.Bold,
                    fontSize = 64.sp,
                    letterSpacing = (-3).sp,
                    color = b.ghost,
                )
                Canvas(Modifier.fillMaxSize()) {
                    val left = 8.dp.toPx()
                    val right = if (priceLabels) 54.dp.toPx() else 8.dp.toPx()
                    val top = 8.dp.toPx()
                    val bottom = size.height - 22.dp.toPx()
                    val plotW = size.width - left - right
                    val step = plotW / data.size
                    fun y(value: Double): Float =
                        top + ((maxPrice - value) / (maxPrice - minPrice)).toFloat() * (bottom - top)
                    for (i in 0..4) {
                        val gy = top + (i / 4f) * (bottom - top)
                        drawLine(b.hairline, Offset(left, gy), Offset(size.width - right, gy), 1f)
                    }
                    val alertY = y(level)
                    drawLine(
                        b.violet,
                        Offset(left, alertY),
                        Offset(size.width - right, alertY),
                        1f,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f),
                    )
                    val lastY = y(lastPrice)
                    drawLine(
                        b.accent,
                        Offset(left, lastY),
                        Offset(size.width - right, lastY),
                        1f,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f), 0f),
                    )
                    data.forEachIndexed { index, bar ->
                        val x = left + index * step + step / 2f
                        val rising = bar.c >= bar.o
                        val candleColor = if (rising) b.up else b.down
                        drawLine(
                            candleColor,
                            Offset(x, y(bar.h)),
                            Offset(x, y(bar.l)),
                            1.dp.toPx(),
                        )
                        val bodyTop = y(max(bar.o, bar.c))
                        val bodyBottom = y(min(bar.o, bar.c))
                        drawRect(
                            candleColor,
                            topLeft = Offset(x - max(1f, step * 0.28f), bodyTop),
                            size = Size(max(2f, step * 0.56f), max(1.5f, bodyBottom - bodyTop)),
                        )
                    }
                }
                if (priceLabels) {
                    Column(
                        Modifier
                            .align(Alignment.CenterEnd)
                            .height(height - 24.dp)
                            .padding(end = 2.dp),
                        verticalArrangement = Arrangement.SpaceBetween,
                        horizontalAlignment = Alignment.End,
                    ) {
                        for (i in 0..4) {
                            BentoMono("%.2f".format(maxPrice - (i / 4f) * (maxPrice - minPrice)), color = b.inkDim)
                        }
                    }
                }
                Box(
                    Modifier
                        .align(Alignment.CenterEnd)
                        .offset(y = (-height.value * 0.18f).dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(b.violet)
                        .padding(horizontal = 11.dp, vertical = 7.dp),
                ) {
                    BentoMono("%.2f".format(level), color = b.onViolet)
                }
                Box(
                    Modifier
                        .align(Alignment.CenterEnd)
                        .offset(y = (height * 0.16f))
                        .clip(RoundedCornerShape(12.dp))
                        .background(b.accent)
                        .padding(horizontal = 11.dp, vertical = 7.dp),
                ) {
                    Column(horizontalAlignment = Alignment.End) {
                        BentoMono("%.2f".format(lastPrice), color = b.onAccent)
                        BentoMono("00:24", color = b.onAccent.copy(alpha = 0.8f))
                    }
                }
                Row(
                    Modifier.fillMaxWidth().align(Alignment.BottomStart),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    BentoMono("19:00", color = b.inkDim)
                    BentoMono("20:00", color = b.inkDim)
                }
            }
        }
    }
}

private data class BentoClockRing(val radius: Float, val color: Color, val from: Float, val to: Float)

@Composable
fun BentoClock(sessions: List<String> = emptyList(), clock: String = "15:11", modifier: Modifier = Modifier) {
    val b = Dossier.bento
    val parts = clock.split(':')
    val hours = parts.getOrNull(0)?.toIntOrNull() ?: 15
    val minutes = parts.getOrNull(1)?.toIntOrNull() ?: 0
    val current = hours + minutes / 60f
    val angle = (current / 24f) * 2f * PI.toFloat() - PI.toFloat() / 2f
    val rings = listOf(
        BentoClockRing(76f, b.accent, 11.5f, 20.5f),
        BentoClockRing(62f, b.mint, 16.5f, 20.5f),
        BentoClockRing(62f, b.rose, 3.5f, 7.5f),
        BentoClockRing(48f, b.inkSoft, 0.5f, 9.5f),
    )
    Box(modifier.aspectRatio(1f), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val scale = size.minDimension / 200f
            fun px(value: Float) = value * scale
            drawCircle(b.ghost, radius = px(88f), style = Stroke(width = px(1f)))
            listOf(76f, 62f, 48f).forEach { radius ->
                drawCircle(b.ghost, radius = px(radius), style = Stroke(width = px(12f)))
            }
            rings.forEach { ring ->
                val length = ((ring.to - ring.from + 24f) % 24f) / 24f
                drawArc(
                    ring.color,
                    startAngle = (ring.from / 24f) * 360f - 90f,
                    sweepAngle = length * 360f,
                    useCenter = false,
                    style = Stroke(width = px(10f), cap = StrokeCap.Round),
                )
            }
            drawLine(
                b.ink,
                Offset(center.x, center.y),
                Offset(center.x + cos(angle) * px(78f), center.y + sin(angle) * px(78f)),
                px(1.4f),
            )
            drawCircle(b.ink, radius = px(4f), center = Offset(center.x + cos(angle) * px(78f), center.y + sin(angle) * px(78f)))
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            BentoLabel("24H")
            BentoValue(clock, fontSize = 26.sp)
        }
    }
}

data class BentoCalendarDay(val day: Int, val pnl: Float)

@Composable
fun BentoCalendar(
    days: List<BentoCalendarDay>,
    modifier: Modifier = Modifier,
    year: Int = 2026,
    month: Int = 11,
    today: Int = 10,
    onPick: (Int, BentoCalendarDay?) -> Unit = { _, _ -> },
) {
    val b = Dossier.bento
    val first = LocalDate.of(year, month, 1).dayOfWeek.value % 7
    val offset = (first + 6) % 7
    val count = LocalDate.of(year, month, 1).lengthOfMonth()
    val cells = mutableListOf<Int?>()
    repeat(offset) { cells.add(null) }
    (1..count).forEach { cells.add(it) }
    while (cells.size % 7 != 0) cells.add(null)
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            listOf("MON", "TUE", "WED", "THU", "FRI", "SAT", "SUN").forEach { name ->
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    BentoMono(name, color = b.inkDim)
                }
            }
        }
        cells.chunked(7).forEach { week ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                week.forEach { day ->
                    Box(Modifier.weight(1f)) {
                        if (day == null) {
                            Box(Modifier.aspectRatio(0.92f))
                        } else {
                            val entry = days.firstOrNull { it.day == day }
                            val win = entry != null && entry.pnl >= 0
                            val bg = when {
                                win -> b.accent
                                entry != null -> b.plum
                                else -> b.surface
                            }
                            val fg = when {
                                win -> b.onAccent
                                entry != null -> b.onPlum
                                else -> b.inkSoft
                            }
                            Box(
                                Modifier
                                    .aspectRatio(0.92f)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(bg)
                                    .border(
                                        if (day == today) 2.dp else 1.dp,
                                        if (day == today) b.accent else b.hairline,
                                        RoundedCornerShape(16.dp),
                                    )
                                    .clickableNoRipple { onPick(day, entry) }
                                    .padding(8.dp),
                                contentAlignment = Alignment.BottomStart,
                            ) {
                                Column {
                                    Text(
                                        day.toString(),
                                        fontFamily = Dossier.fonts.spaceGrotesk,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 13.sp,
                                        color = fg,
                                    )
                                    if (entry != null) {
                                        Text(
                                            "${if (entry.pnl > 0) "+" else ""}${entry.pnl.toInt()}%",
                                            fontFamily = Dossier.fonts.jetbrainsMono,
                                            fontSize = 9.sp,
                                            color = fg,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun Modifier.clickableNoRipple(onClick: () -> Unit): Modifier =
    this.clickable(onClick = onClick)

@Composable
fun BentoStreak(list: List<String>, modifier: Modifier = Modifier) {
    val b = Dossier.bento
    Row(modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        list.forEach { entry ->
            val win = entry == "W"
            Box(
                Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (win) b.accentDeep else b.plum),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    entry,
                    fontFamily = Dossier.fonts.spaceGrotesk,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    color = if (win) b.onAccent else b.onPlum,
                )
            }
        }
    }
}
