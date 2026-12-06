package com.pricealert.dossier.ui.bento

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.layout.layout
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pricealert.dossier.data.CandleAppearance
import com.pricealert.dossier.data.sessions.SessionRow
import com.pricealert.dossier.ui.i18n.Text
import com.pricealert.dossier.ui.theme.BentoColors
import com.pricealert.dossier.ui.theme.Dossier
import com.pricealert.dossier.ui.theme.mix
import java.time.LocalDate
import java.time.Month
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.hypot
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

/** Compact candlestick snapshot card used inside trade dossiers and previews. */
@Composable
fun BentoDossierMiniChart(
    candles: List<BentoOhlc>,
    symbol: String = "XAUUSD",
    interval: String = "15M",
    height: Dp = 152.dp,
    price: Double? = null,
    modifier: Modifier = Modifier,
) {
    BentoCandleChart(
        candles = candles,
        modifier = modifier,
        symbol = symbol,
        interval = interval,
        height = height,
        price = price,
        priceLabels = true,
    )
}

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

@Composable
fun BentoSparkline(
    values: List<Float>,
    modifier: Modifier = Modifier,
    color: Color = Dossier.bento.accent,
    fill: Boolean = true,
    dot: Boolean = true,
) {
    val data = values.filter { it.isFinite() }
    if (data.size < 2) {
        BentoHint("No equity points yet.")
        return
    }
    val minValue = data.minOrNull() ?: 0f
    val maxValue = data.maxOrNull() ?: 1f
    val span = (maxValue - minValue).takeIf { it != 0f } ?: 1f
    Canvas(modifier.fillMaxWidth().height(76.dp)) {
        val points = data.mapIndexed { index, value ->
            Offset(
                x = (index.toFloat() / (data.size - 1)) * size.width,
                y = size.height * 0.92f - ((value - minValue) / span) * size.height * 0.72f,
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
            style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round),
        )
        if (dot) drawCircle(color = color, radius = 3.5.dp.toPx(), center = points.last())
    }
}

/** The actual cumulative journal series, in percentage points, not an account
 * balance. Open/analysis records stay flat because they have no realised P&L. */
@Composable
fun BentoRealisedCurve(values: List<Float>, modifier: Modifier = Modifier) {
    val data = values.filter { it.isFinite() }
    if (data.size < 2) { BentoHint("No journal entries in this selection."); return }
    val b = Dossier.bento
    val low = min(0f, data.minOrNull() ?: 0f)
    val high = max(0f, data.maxOrNull() ?: 0f)
    val padding = if (high == low) .5f else (high - low) * .08f
    val bottom = low - padding
    val top = high + padding
    val last = data.last()
    Column(modifier.fillMaxWidth().semantics {
        contentDescription = "Cumulative realised P and L in percentage points, ${data.size - 1} journal records, ending ${"%.2f".format(Locale.US, last)} percent"
    }, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            BentoMono("REALISED P&L · % POINTS", color = b.onViolet.copy(alpha = .75f))
            BentoMono("${if (last >= 0) "+" else ""}${"%.2f".format(Locale.US, last)}%", color = b.onViolet)
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.width(54.dp).height(88.dp), verticalArrangement = Arrangement.SpaceBetween) {
                BentoMono("${"%.2f".format(Locale.US, top)}", color = b.onViolet.copy(alpha = .65f))
                BentoMono("${"%.2f".format(Locale.US, bottom)}", color = b.onViolet.copy(alpha = .65f))
            }
            Canvas(Modifier.weight(1f).height(88.dp)) {
                fun y(value: Float) = (top - value) / (top - bottom) * size.height
                val zero = y(0f)
                drawLine(b.onViolet.copy(alpha = .35f), Offset(0f, zero), Offset(size.width, zero), 1.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx())))
                val path = Path().apply {
                    data.forEachIndexed { index, value ->
                        val x = index.toFloat() / (data.size - 1) * size.width
                        if (index == 0) moveTo(x, y(value)) else lineTo(x, y(value))
                    }
                }
                drawPath(path, b.accent, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                drawCircle(b.accent, radius = 3.dp.toPx(), center = Offset(size.width, y(last)))
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            BentoMono("START · 0", color = b.onViolet.copy(alpha = .7f))
            BentoMono("${data.size - 1} RECORDS", color = b.onViolet.copy(alpha = .7f))
        }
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
    showCenterText: Boolean = true,
    valueFontSize: TextUnit = 28.sp,
) {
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
                style = Stroke(width = thickness.toPx(), cap = StrokeCap.Round),
            )
        }
        if (showCenterText && (value != null || label != null)) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                if (value != null) BentoValue(value, fontSize = valueFontSize)
                if (label != null) BentoLabel(label)
            }
        }
    }
}

@Composable
fun BentoMultiDonut(
    slices: List<Pair<Color, Float>>,
    value: String,
    label: String,
    modifier: Modifier = Modifier,
    thickness: Dp = 14.dp,
) {
    val b = Dossier.bento
    val total = slices.sumOf { it.second.toDouble() }.toFloat().coerceAtLeast(1f)
    Box(modifier.aspectRatio(1f), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            drawCircle(color = b.ghost, style = Stroke(width = thickness.toPx()))
            var start = -90f
            slices.forEach { (color, count) ->
                if (count > 0f) {
                    val sweep = 360f * (count / total)
                    drawArc(
                        color = color,
                        startAngle = start + 2f,
                        sweepAngle = (sweep - 4f).coerceAtLeast(1f),
                        useCenter = false,
                        style = Stroke(width = thickness.toPx(), cap = StrokeCap.Butt),
                    )
                    start += sweep
                }
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            BentoValue(value, fontSize = 30.sp)
            BentoLabel(label)
        }
    }
}

/**
 * The score ring. `segmented` draws one wedge per question — a nine-question
 * sheet reads as nine, a twenty-question sheet still reads as a ring — and is
 * what the checklist page uses; the default keeps the single-arc figure the
 * other cards were drawn with.
 */
@Composable
fun BentoChecklistRing(
    done: Int,
    total: Int,
    modifier: Modifier = Modifier,
    color: Color = Color(0xFF10100A),
    trackColor: Color = Color(0x2210100A),
    segmented: Boolean = false,
) {
    val pct = if (total > 0) done.toFloat() / total.toFloat() else 0f
    Box(modifier.aspectRatio(1f), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val strokePx = 11.dp.toPx()
            val inset = strokePx / 2f
            if (segmented) {
                val count = total.coerceAtLeast(1)
                val step = 360f / count
                val gap = if (count > 1) 6f else 0f
                val radius = size.minDimension / 2f - inset
                repeat(count) { index ->
                    drawArc(
                        color = if (index < done) color else trackColor,
                        startAngle = -90f + index * step + gap / 2f,
                        sweepAngle = (step - gap).coerceAtLeast(1f),
                        useCenter = false,
                        topLeft = Offset(center.x - radius, center.y - radius),
                        size = Size(radius * 2f, radius * 2f),
                        style = Stroke(width = strokePx, cap = StrokeCap.Round),
                    )
                }
            } else {
                drawCircle(
                    color = trackColor,
                    radius = size.minDimension / 2f - inset,
                    style = Stroke(width = strokePx),
                )
                if (pct > 0f) {
                    drawArc(
                        color = color,
                        startAngle = -90f,
                        sweepAngle = 360f * pct.coerceIn(0f, 1f),
                        useCenter = false,
                        style = Stroke(width = strokePx, cap = StrokeCap.Round),
                    )
                }
                // Start dot at 12 o'clock matching 15_P4_checklist.png
                drawCircle(
                    color = color,
                    radius = strokePx * 0.48f,
                    center = Offset(center.x, inset),
                )
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            BentoValue(done.toString(), fontSize = 38.sp)
            BentoMono("/ $total", color = color.copy(alpha = 0.72f))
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
        modifier.fillMaxWidth().height(142.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        items.forEach { item ->
            val zero = abs(item.value) < 0.001f
            val fraction = (abs(item.value) / maxValue * 0.88f).coerceAtLeast(0.10f)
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
                if (caps && item.cap != null) {
                    Text(
                        item.cap,
                        fontFamily = Dossier.fonts.jetbrainsMono,
                        fontSize = 9.sp,
                        color = if (item.accent) b.accent else b.inkDim,
                        maxLines = 1,
                    )
                }
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
                    if (zero) {
                        Box(
                            Modifier
                                .height(4.dp)
                                .width(26.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(b.ink.copy(alpha = 0.22f)),
                        )
                    } else {
                        Box(
                            Modifier
                                .fillMaxHeight(fraction)
                                .width(28.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(barColor),
                        )
                    }
                }
                androidx.compose.foundation.layout.Spacer(Modifier.height(6.dp))
                Text(
                    item.name,
                    fontFamily = Dossier.fonts.jetbrainsMono,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 10.sp,
                    color = b.inkSoft,
                    maxLines = 1,
                )
                if (sub && item.sub != null) {
                    Text(
                        item.sub,
                        fontFamily = Dossier.fonts.jetbrainsMono,
                        fontSize = 9.sp,
                        color = b.inkDim,
                        maxLines = 1,
                    )
                }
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
    height: Dp = 200.dp,
    priceLabels: Boolean = true,
    skinId: String = "night",
    backgroundColor: Long = 0L,
    candleAppearance: CandleAppearance? = null,
    showWatermark: Boolean = false,
    showAlert: Boolean = false,
) {
    val b = Dossier.bento
    val lightSkin = skinId == "steel" && backgroundColor == 0L
    val chartBg = when {
        backgroundColor != 0L -> Color(backgroundColor or 0xFF000000L)
        lightSkin -> Color(0xFFF3F5FA)
        else -> b.surface
    }
    val gridColor = if (lightSkin) Color(0x180F1218) else b.hairline
    val axisInk = if (lightSkin) Color(0xFF4F5565) else b.inkDim
    val upBody = candleAppearance?.bodyUp?.let { Color(it) } ?: b.up
    val downBody = candleAppearance?.bodyDown?.let { Color(it) } ?: b.down
    val upWick = (candleAppearance?.wickUp ?: candleAppearance?.bodyUp)?.let { Color(it) } ?: b.up
    val downWick = (candleAppearance?.wickDown ?: candleAppearance?.bodyDown)?.let { Color(it) } ?: b.down
    val upBorder = (candleAppearance?.borderUp ?: candleAppearance?.bodyUp)?.let { Color(it) } ?: b.up
    val downBorder = (candleAppearance?.borderDown ?: candleAppearance?.bodyDown)?.let { Color(it) } ?: b.down
    val showBody = candleAppearance?.showBody ?: true
    val showWick = candleAppearance?.showWick ?: true
    val showBorder = candleAppearance?.showBorder ?: false
    val prevCloseMode = candleAppearance?.previousClose ?: false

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
            .background(chartBg)
            .border(1.dp, b.hairline, shape)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Box(Modifier.fillMaxWidth().height(height)) {
            if (showWatermark) {
                Text(
                    symbol,
                    Modifier.align(Alignment.Center),
                    fontFamily = Dossier.fonts.spaceGrotesk,
                    fontWeight = FontWeight.Bold,
                    fontSize = 56.sp,
                    letterSpacing = (-3).sp,
                    color = b.ghost,
                )
            }
            Canvas(Modifier.fillMaxSize()) {
                val left = 6.dp.toPx()
                val right = if (priceLabels) 56.dp.toPx() else 8.dp.toPx()
                val top = 8.dp.toPx()
                val bottom = size.height - 16.dp.toPx()
                val plotW = size.width - left - right
                val step = plotW / data.size
                fun y(value: Double): Float =
                    top + ((maxPrice - value) / (maxPrice - minPrice)).toFloat() * (bottom - top)
                for (i in 0..4) {
                    val gy = top + (i / 4f) * (bottom - top)
                    drawLine(gridColor, Offset(left, gy), Offset(size.width - right, gy), 1f)
                }
                if (showAlert) {
                    val alertY = y(level)
                    drawLine(
                        b.violet,
                        Offset(left, alertY),
                        Offset(size.width - right, alertY),
                        1.4.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f),
                    )
                }
                val lastY = y(lastPrice)
                drawLine(
                    b.accent.copy(alpha = 0.7f),
                    Offset(left, lastY),
                    Offset(size.width - right, lastY),
                    1.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f), 0f),
                )
                data.forEachIndexed { index, bar ->
                    val x = left + index * step + step / 2f
                    val ref = if (prevCloseMode && index > 0) data[index - 1].c else bar.o
                    val rising = bar.c >= ref
                    val bodyCol = if (rising) upBody else downBody
                    val wickCol = if (rising) upWick else downWick
                    val borderCol = if (rising) upBorder else downBorder
                    if (showWick) {
                        drawLine(
                            wickCol,
                            Offset(x, y(bar.h)),
                            Offset(x, y(bar.l)),
                            1.1.dp.toPx(),
                        )
                    }
                    val bodyTop = y(max(bar.o, bar.c))
                    val bodyBottom = y(min(bar.o, bar.c))
                    val bw = max(2f, step * 0.56f)
                    val bh = max(1.5f, bodyBottom - bodyTop)
                    if (showBody) {
                        drawRect(
                            bodyCol,
                            topLeft = Offset(x - bw / 2f, bodyTop),
                            size = Size(bw, bh),
                        )
                    }
                    if (showBorder) {
                        drawRect(
                            borderCol,
                            topLeft = Offset(x - bw / 2f, bodyTop),
                            size = Size(bw, bh),
                            style = Stroke(width = 1.dp.toPx()),
                        )
                    }
                }
            }
            if (priceLabels) {
                Column(
                    Modifier
                        .align(Alignment.CenterEnd)
                        .height(height - 20.dp)
                        .padding(end = 2.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                    horizontalAlignment = Alignment.End,
                ) {
                    for (i in 0..3) {
                        Text(
                            "%.2f".format(maxPrice - (i / 3f) * (maxPrice - minPrice)),
                            fontFamily = Dossier.fonts.jetbrainsMono,
                            fontSize = 9.sp,
                            color = axisInk,
                        )
                    }
                }
            }
            if (showAlert) {
                Box(
                    Modifier
                        .align(Alignment.CenterEnd)
                        .offset(y = (-height.value * 0.18f).dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(b.violet)
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                ) {
                    Text(
                        "%.2f".format(level),
                        fontFamily = Dossier.fonts.jetbrainsMono,
                        fontWeight = FontWeight.Bold,
                        fontSize = 9.sp,
                        color = b.onViolet,
                    )
                }
            }
            Box(
                Modifier
                    .align(Alignment.CenterEnd)
                    .offset(y = (height * 0.16f))
                    .clip(RoundedCornerShape(10.dp))
                    .background(b.accent)
                    .padding(horizontal = 8.dp, vertical = 5.dp),
            ) {
                Text(
                    "%.2f".format(lastPrice),
                    fontFamily = Dossier.fonts.jetbrainsMono,
                    fontWeight = FontWeight.Bold,
                    fontSize = 9.sp,
                    color = b.onAccent,
                )
            }
        }
    }
}

@Composable
fun BentoClock(sessions: List<SessionRow> = emptyList(), clock: String = "15:11", modifier: Modifier = Modifier,
    selectedSession: Int? = null, onSelectSession: (Int) -> Unit = {}) {
    val b = Dossier.bento
    val parts = clock.split(':')
    val hours = parts.getOrNull(0)?.toIntOrNull() ?: 15
    val minutes = parts.getOrNull(1)?.toIntOrNull() ?: 0
    val current = hours + minutes / 60f
    val angle = (current / 24f) * 2f * PI.toFloat() - PI.toFloat() / 2f
    val colors = listOf(b.navyTile, b.plum, b.teal, b.rose)
    fun sessionColor(id: String, index: Int): Color = when (id.lowercase()) {
        "syd" -> b.navyTile
        "tyo", "tokyo" -> b.plum
        "ldn" -> b.teal
        "nyc" -> b.rose
        else -> colors[index % colors.size]
    }
    val highlights = sessions.take(4).mapIndexed { index, _ ->
        animateFloatAsState(if (index == selectedSession) 1f else 0f, label = "session highlight").value
    }
    Box(modifier.aspectRatio(1f).pointerInput(sessions) {
        detectTapGestures { position ->
            val scale = minOf(size.width, size.height) / 210f
            val dx = position.x - size.width / 2f
            val dy = position.y - size.height / 2f
            val radius = hypot(dx, dy) / scale
            val minute = (((atan2(dy, dx) * 180f / PI.toFloat() + 90f + 360f) % 360f) / 360f * 1440f)
            val index = sessions.take(4).indices.firstOrNull { i ->
                abs(radius - (74f - i * 10f)) <= 5f && sessions[i].segments.any { minute >= it.startMinute && minute <= it.endMinute }
            }
            if (index != null) onSelectSession(index)
        }
    }, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val scale = size.minDimension / 210f
            fun px(value: Float) = value * scale
            drawCircle(b.ghost, radius = px(88f), style = Stroke(width = px(1f)))
            // Active time sweep sector
            drawArc(
                b.accent.copy(alpha = 0.08f),
                startAngle = -90f,
                sweepAngle = (current / 24f) * 360f,
                useCenter = true,
                topLeft = Offset(center.x - px(88f), center.y - px(88f)),
                size = Size(px(176f), px(176f)),
            )
            listOf(74f, 64f, 54f, 44f).forEach { radius ->
                drawCircle(b.ghost, radius = px(radius), style = Stroke(width = px(7f)))
            }
            sessions.take(4).forEachIndexed { index, session ->
                val radius = 74f - index * 10f
                session.segments.forEach { segment ->
                    drawArc(
                        androidx.compose.ui.graphics.lerp(sessionColor(session.id, index), Color.White, (highlights.getOrNull(index) ?: 0f) * .32f),
                        startAngle = segment.startMinute / 1440f * 360f - 90f,
                        sweepAngle = (segment.endMinute - segment.startMinute) / 1440f * 360f,
                        useCenter = false,
                        topLeft = Offset(center.x - px(radius), center.y - px(radius)),
                        size = Size(px(radius * 2), px(radius * 2)),
                        style = Stroke(width = px(7f + (highlights.getOrNull(index) ?: 0f) * 3f), cap = StrokeCap.Round),
                    )
                }
            }
            // The hand is a needle from the dial's own hub out to the rim, tipped
            // with an arrowhead — the approved reference shape: a shaft that
            // starts at the centre and a point that aims at the hour it reads,
            // instead of a bead that could read as a speck on the rim. The rings
            // run 44–74 with a 7-unit stroke, so the shaft stops at 72 and the
            // head carries the tip to 80: the outermost ring's outer edge is 79.5
            // and the hour labels sit at 84, so the point crosses the whole band
            // without touching the numeral it aims at.
            val handStart = Offset(center.x + cos(angle) * px(20f), center.y + sin(angle) * px(20f))
            val shaftEnd = Offset(center.x + cos(angle) * px(72f), center.y + sin(angle) * px(72f))
            // The needle is the sketch's red hand: rose on the violet dial, with
            // a soft halo lifting it off the arcs it crosses, in every theme.
            drawLine(b.rose.copy(alpha = 0.25f), handStart, shaftEnd, px(7f), cap = StrokeCap.Round)
            drawLine(b.rose, handStart, shaftEnd, px(2.2f), cap = StrokeCap.Round)
            val tip = Offset(center.x + cos(angle) * px(80f), center.y + sin(angle) * px(80f))
            val back = Offset(center.x + cos(angle) * px(68f), center.y + sin(angle) * px(68f))
            val side = Offset(cos(angle + PI.toFloat() / 2f) * px(5.2f), sin(angle + PI.toFloat() / 2f) * px(5.2f))
            drawPath(
                Path().apply {
                    moveTo(tip.x, tip.y)
                    lineTo(back.x + side.x, back.y + side.y)
                    lineTo(back.x - side.x, back.y - side.y)
                    close()
                },
                b.rose,
            )
        }
        Text("00", Modifier.align(Alignment.TopCenter).padding(top = 2.dp), fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = b.onViolet)
        Text("06", Modifier.align(Alignment.CenterEnd).padding(end = 2.dp), fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = b.onViolet)
        Text("12", Modifier.align(Alignment.BottomCenter).padding(bottom = 2.dp), fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = b.onViolet)
        Text("18", Modifier.align(Alignment.CenterStart).padding(start = 2.dp), fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = b.onViolet)
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            BentoLabel("24H")
            BentoValue(clock, fontSize = 26.sp)
        }
    }
}

data class BentoCalendarDay(val day: Int, val pnl: Double, val count: Int = 0)

/** Compact only the visual cell. The complete value remains in accessibility
 * text and in the day sheet when a long number cannot fit a seven-day grid. */
internal fun calendarCellPnl(pnl: Double): String {
    val magnitude = abs(pnl)
    return when {
        magnitude >= 1_000_000.0 -> String.format(Locale.US, "%+.1fM%%", pnl / 1_000_000.0)
        magnitude >= 1_000.0 -> String.format(Locale.US, "%+.1fk%%", pnl / 1_000.0)
        magnitude > 0.0 && magnitude < 0.1 -> String.format(Locale.US, "%+.2f%%", pnl)
        magnitude < 1.0 && magnitude > 0.0 -> String.format(Locale.US, "%+.1f%%", pnl)
        else -> String.format(Locale.US, "%+.0f%%", pnl)
    }
}

/** The calendar's own small palette, derived from the kit exactly like the
 *  `.b-calendar` tokens in bento.css: the board follows the surface, "today" is
 *  the inverted cell (ink on paper, paper on ink), the WEEK column is a well,
 *  and the four result fills are pale tints of the action, rose and violet
 *  voices — so a green day, a red day and a flat day read the same in every
 *  theme, in Custom, and on the web document. `paper` is a light palette. */
private data class BentoCalendarColors(
    val board: Color,
    val boardInk: Color,
    val boardMuted: Color,
    val eyebrow: Color,
    val prevBg: Color,
    val prevInk: Color,
    val nextBg: Color,
    val nextInk: Color,
    val emptyBg: Color,
    val emptyInk: Color,
    val todayBg: Color,
    val todayInk: Color,
    val weekBg: Color,
    val weekInk: Color,
    val weekLabel: Color,
    val weekValue: Color,
    val weekEmpty: Color,
    val bigWin: Color,
    val bigWinInk: Color,
    val win: Color,
    val winInk: Color,
    val loss: Color,
    val lossInk: Color,
    val flat: Color,
    val flatInk: Color,
    val pickRing: Color,
) {
    companion object {
        fun of(b: BentoColors): BentoCalendarColors {
            val paper = !b.dark
            return BentoCalendarColors(
                board = if (paper) Color(0xFFFFFDF9) else b.surface,
                boardInk = b.ink,
                boardMuted = b.inkSoft,
                eyebrow = if (paper) b.plum else b.rose,
                prevBg = mix(b.violet, b.surface, 0.72f),
                prevInk = b.ink,
                nextBg = if (paper) b.ink else b.accent,
                nextInk = if (paper) b.accent else b.onAccent,
                emptyBg = mix(b.ink, b.surface, 0.95f),
                emptyInk = b.inkSoft,
                todayBg = b.ink,
                todayInk = b.page,
                weekBg = if (paper) b.ink else b.page,
                weekInk = if (paper) b.page else b.ink,
                weekLabel = b.inkSoft,
                weekValue = b.accent,
                weekEmpty = b.inkDim,
                bigWin = b.accent,
                bigWinInk = b.onAccent,
                win = mix(b.accent, Color.White, 0.60f),
                winInk = b.onAccent,
                loss = mix(b.rose, Color.White, 0.60f),
                lossInk = Color(0xFF4A1029),
                flat = mix(b.violet, Color.White, 0.72f),
                flatInk = Color(0xFF2A1A66),
                pickRing = b.violet,
            )
        }
    }
}

/** A month of daily results: eyebrow and "Month YYYY" with the previous / next
 *  controls, the board of day cells with a WEEK column, and a footer that names
 *  the picked day beside the legend. The web twin is `calendar()` in
 *  views/analysis.js. */
@Composable
fun BentoCalendarBoard(
    days: List<BentoCalendarDay>,
    modifier: Modifier = Modifier,
    year: Int = LocalDate.now().year,
    month: Int = LocalDate.now().monthValue,
    today: Int = LocalDate.now().dayOfMonth,
    picked: Int? = null,
    status: String? = null,
    onPick: (Int, BentoCalendarDay?) -> Unit = { _, _ -> },
    onPrevious: () -> Unit = {},
    onNext: () -> Unit = {},
) {
    val b = Dossier.bento
    val c = BentoCalendarColors.of(b)
    val fonts = Dossier.fonts
    val monthName = Month.of(month).getDisplayName(TextStyle.FULL, Locale.US)
    val current = YearMonth.of(year, month) == YearMonth.now()
    val first = LocalDate.of(year, month, 1).dayOfWeek.value % 7
    val offset = (first + 6) % 7
    val count = LocalDate.of(year, month, 1).lengthOfMonth()
    val cells = mutableListOf<Int?>()
    repeat(offset) { cells.add(null) }
    (1..count).forEach { cells.add(it) }
    while (cells.size % 7 != 0) cells.add(null)
    val byDay = days.associateBy { it.day }
    val boardRadius = 28.dp
    // BentoPage reserves 18dp per side. Reclaim it for the phone calendar only.
    val bleed = Modifier.layout { measurable, constraints ->
        val extra = if (constraints.maxWidth < 564.dp.roundToPx()) 36.dp.roundToPx() else 0
        val child = measurable.measure(constraints.copy(minWidth = constraints.maxWidth + extra, maxWidth = constraints.maxWidth + extra))
        layout(constraints.maxWidth, child.height) { child.placeRelative(-extra / 2, 0) }
    }
    BoxWithConstraints(modifier.fillMaxWidth().then(bleed)) {
        val desktopBoard = maxWidth >= 600.dp
        val boardPadding = if (desktopBoard) 18.dp else 4.dp
        val gap = if (maxWidth < 380.dp) 3.dp else 5.dp
        val cellWidth = (maxWidth - boardPadding * 2 - gap * 7) / 7.8f
        val cellHeight = if (desktopBoard) 96.dp else 56.dp
        val cellRadius = if (desktopBoard) 20.dp else 13.dp
        val titleSize = if (desktopBoard) 40.sp else 28.sp
        val dayNumSize = if (desktopBoard) 14.sp else 10.sp
        // A 36dp cell has ~28dp of room: 10sp keeps "+2.5%" on one line.
        val valueSize = if (desktopBoard) 24.sp else 10.sp
        val valueLineHeight = if (desktopBoard) 26.sp else 12.sp
        val valueLetterSpacing = if (desktopBoard) (-0.8).sp else (-0.3).sp
        val weekValueSize = if (desktopBoard) 20.sp else 10.sp
        val weekValueLineHeight = if (desktopBoard) 22.sp else 12.sp
        val roomy = cellWidth >= 44.dp
        val weekdayNames = if (cellWidth < 34.dp) listOf("Mo", "Tu", "We", "Th", "Fr", "Sa", "Su")
        else listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            // Header: eyebrow + month, then the two controls on the right.
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        if (current) "CALENDAR · TODAY $today" else "CALENDAR",
                        fontFamily = fonts.jetbrainsMono, fontWeight = FontWeight.Bold,
                        fontSize = 10.sp, lineHeight = 12.sp, letterSpacing = 2.2.sp,
                        color = c.eyebrow, maxLines = 1, softWrap = false,
                    )
                    Row(verticalAlignment = Alignment.Bottom) {
                        // The year keeps its width; a long month name at a large font scale
                        // ellipsises instead of running under the controls.
                        Text(
                            monthName, Modifier.weight(1f, fill = false),
                            fontFamily = fonts.spaceGrotesk, fontWeight = FontWeight.Bold,
                            fontSize = titleSize, lineHeight = titleSize, letterSpacing = -1.sp,
                            color = c.boardInk, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            " $year", fontFamily = fonts.spaceGrotesk, fontWeight = FontWeight.Bold,
                            fontSize = titleSize, lineHeight = titleSize, letterSpacing = -1.sp,
                            color = c.boardMuted, maxLines = 1, softWrap = false,
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BentoCalendarNav("chevronLeft", c.prevBg, c.prevInk, "Previous month", onPrevious)
                    BentoCalendarNav("chevronRight", c.nextBg, c.nextInk, "Next month", onNext)
                }
            }
            // The board: weekday header, a row per week with the WEEK well at the end.
            Column(
                Modifier.fillMaxWidth()
                    .then(if (desktopBoard) Modifier.clip(RoundedCornerShape(boardRadius)).background(c.board)
                        .then(if (b.dark) Modifier.border(1.dp, b.hairline, RoundedCornerShape(boardRadius)) else Modifier) else Modifier)
                    .padding(boardPadding),
                verticalArrangement = Arrangement.spacedBy(gap),
            ) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                    weekdayNames.forEach { name ->
                        Text(
                            name.uppercase(Locale.US), Modifier.weight(1f),
                            fontFamily = fonts.jetbrainsMono, fontWeight = FontWeight.Bold,
                            fontSize = 8.sp, lineHeight = 10.sp, letterSpacing = 1.sp,
                            color = c.boardMuted, textAlign = TextAlign.Center,
                            maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Text(
                        "WEEK", Modifier.weight(.8f), fontFamily = fonts.jetbrainsMono, fontWeight = FontWeight.Bold,
                        fontSize = 8.sp, lineHeight = 10.sp, letterSpacing = 1.sp,
                        color = c.boardMuted, textAlign = TextAlign.Center, maxLines = 1, softWrap = false,
                    )
                }
                cells.chunked(7).forEachIndexed { weekIndex, week ->
                    val total = week.mapNotNull { day -> day?.let(byDay::get) }.sumOf { it.pnl }
                    val hasResult = week.any { day -> day != null && byDay.containsKey(day) }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap), verticalAlignment = Alignment.Top) {
                        week.forEach { day ->
                            if (day == null) Box(Modifier.weight(1f).height(cellHeight))
                            else {
                                val entry = byDay[day]
                                val isToday = day == today
                                val (bg, ink) = when {
                                    isToday -> c.todayBg to c.todayInk
                                    entry != null && entry.pnl >= 4.0 -> c.bigWin to c.bigWinInk
                                    entry != null && entry.pnl > 0.0 -> c.win to c.winInk
                                    entry != null && entry.pnl < 0.0 -> c.loss to c.lossInk
                                    entry != null -> c.flat to c.flatInk
                                    else -> c.emptyBg to c.emptyInk
                                }
                                val description = if (entry == null) "$year-$month-$day, no trades"
                                else "$year-$month-$day, ${entry.count} trades, ${String.format(Locale.US, "%+.2f", entry.pnl)} percent"
                                val shape = RoundedCornerShape(cellRadius)
                                Column(
                                    Modifier.weight(1f).height(cellHeight).clip(shape).background(bg)
                                        .then(if (picked == day) Modifier.border(2.dp, c.pickRing, shape) else Modifier)
                                        .clickableNoRipple { onPick(day, entry) }
                                        .semantics(mergeDescendants = true) { contentDescription = description }
                                        .padding(horizontal = if (roomy) 7.dp else 4.dp, vertical = 5.dp),
                                    verticalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            day.toString(), fontFamily = fonts.spaceGrotesk, fontWeight = FontWeight.Bold,
                                            fontSize = dayNumSize, lineHeight = 12.sp, color = ink, maxLines = 1, softWrap = false,
                                        )
                                        when {
                                            // "TODAY" only where it fits; the narrow cell keeps the action dot.
                                            isToday && roomy -> Box(Modifier.clip(RoundedCornerShape(6.dp)).background(b.accent).padding(horizontal = 5.dp, vertical = 3.dp)) {
                                                Text("TODAY", fontFamily = fonts.jetbrainsMono, fontWeight = FontWeight.Bold, fontSize = 7.sp, lineHeight = 8.sp, letterSpacing = .8.sp, color = b.onAccent, maxLines = 1, softWrap = false)
                                            }
                                            isToday -> Box(Modifier.size(6.dp).clip(CircleShape).background(b.accent))
                                            // Direction mark in the corner, in the cell's own ink at low alpha.
                                            entry != null && entry.pnl != 0.0 && roomy -> BentoGlyph(
                                                "arrowUpRight", size = 14.dp, tint = ink.copy(alpha = .36f), decorated = false, plain = true,
                                                modifier = if (entry.pnl > 0) Modifier else Modifier.rotate(180f),
                                            )
                                        }
                                    }
                                    if (entry != null) Text(
                                        calendarCellPnl(entry.pnl), Modifier.fillMaxWidth(),
                                        fontFamily = fonts.spaceGrotesk, fontWeight = FontWeight.Bold,
                                        fontSize = valueSize, lineHeight = valueLineHeight, letterSpacing = valueLetterSpacing,
                                        color = ink, textAlign = TextAlign.Start, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                        Column(
                            Modifier.weight(.8f).height(cellHeight).clip(RoundedCornerShape(cellRadius)).background(c.weekBg)
                                .padding(horizontal = if (roomy) 7.dp else 3.dp, vertical = 5.dp),
                            verticalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                "W${weekIndex + 1}", fontFamily = fonts.jetbrainsMono, fontWeight = FontWeight.Bold,
                                fontSize = 8.sp, lineHeight = 10.sp, letterSpacing = 1.sp, color = c.weekLabel, maxLines = 1, softWrap = false,
                            )
                            Text(
                                if (hasResult) calendarCellPnl(total) else "—", Modifier.fillMaxWidth(),
                                fontFamily = fonts.spaceGrotesk, fontWeight = FontWeight.Bold,
                                fontSize = weekValueSize, lineHeight = weekValueLineHeight,
                                letterSpacing = -0.3.sp,
                                color = if (!hasResult) c.weekEmpty else if (total < 0) b.rose else c.weekValue,
                                textAlign = TextAlign.Start, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                // Footer: the pick's status line, then the legend.
                Column(Modifier.fillMaxWidth().padding(top = 4.dp, start = 2.dp, end = 2.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        status ?: "Tap a day to open its dossiers.",
                        fontFamily = fonts.spaceGrotesk, fontWeight = FontWeight.SemiBold,
                        fontSize = 12.sp, lineHeight = 16.sp, color = c.boardInk, maxLines = 2,
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        listOf("BIG WIN" to c.bigWin, "WIN" to c.win, "LOSS" to c.loss, "FLAT" to c.flat).forEach { (name, swatch) ->
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Box(Modifier.size(10.dp).clip(RoundedCornerShape(3.dp)).background(swatch))
                                Text(
                                    name, fontFamily = fonts.jetbrainsMono, fontWeight = FontWeight.Bold,
                                    fontSize = 7.sp, lineHeight = 9.sp, letterSpacing = .8.sp, color = c.boardMuted, maxLines = 1, softWrap = false,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** A 44dp rounded-square month control — lavender "previous", action or ink "next". */
@Composable
private fun BentoCalendarNav(icon: String, bg: Color, ink: Color, label: String, onClick: () -> Unit) {
    Box(
        Modifier.size(44.dp).clip(RoundedCornerShape(15.dp)).background(bg)
            .clickableNoRipple(onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        BentoGlyph(icon, size = 20.dp, tint = ink, decorated = false, plain = true)
    }
}

private fun Modifier.clickableNoRipple(onClick: () -> Unit): Modifier =
    this.clickable(onClick = onClick)

@Composable
fun BentoStreak(list: List<String>, modifier: Modifier = Modifier) {
    val b = Dossier.bento
    Row(modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        list.forEach { entry ->
            val win = entry == "W"
            val loss = entry == "L"
            Box(
                Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(if (loss) b.plum else b.surface),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    entry,
                    fontFamily = Dossier.fonts.spaceGrotesk,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    color = if (win) b.accent else if (loss) b.rose else b.inkSoft,
                )
            }
        }
    }
}
