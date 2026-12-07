package com.pricealert.dossier.ui.bento

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pricealert.dossier.data.db.TradeEntity
import com.pricealert.dossier.ui.i18n.Text
import com.pricealert.dossier.ui.journal.DECIDED_OUTCOMES
import com.pricealert.dossier.ui.journal.journalOutcome
import com.pricealert.dossier.ui.journal.journalPnl
import com.pricealert.dossier.ui.journal.journalRankLabel
import com.pricealert.dossier.ui.journal.journalRanks
import com.pricealert.dossier.ui.journal.journalTradeDate
import com.pricealert.dossier.ui.theme.Dossier
import com.pricealert.dossier.ui.theme.corner
import java.util.Locale
import kotlin.math.abs

/** A trade row belonging to a daily marker, with its own dossier rank/result. */
data class BentoEquityTrade(
    val trade: TradeEntity,
    val date: String,
    val outcome: String,
    /** `null` when this record has no realised result (open, analysis, unparseable P&L). */
    val value: Double?,
    val cumulative: Double,
    val rank: Int?,
) {
    val won: Boolean get() = outcome == "WIN"
    val lost: Boolean get() = outcome == "LOSS"
}

/** One marker at the end of each date, representing that day's net P&L. */
data class BentoEquityPoint(
    val date: String,
    val outcome: String,
    val value: Double,
    val cumulative: Double,
    val tradeCount: Int,
) {
    val won: Boolean get() = outcome == "WIN"
    val lost: Boolean get() = outcome == "LOSS"
}

data class BentoEquityModel(
    /** One closing balance per journal date, oldest first. */
    val points: List<BentoEquityPoint> = emptyList(),
    /** Individual trade rows grouped by date, in the same order as [points]. */
    val days: Map<String, List<BentoEquityTrade>> = emptyMap(),
    val tradeCount: Int = 0,
    val total: Double = 0.0,
    val won: Double = 0.0,
    val lost: Double = 0.0,
    val wins: Int = 0,
    val losses: Int = 0,
    val noResult: Int = 0,
) {
    val hasPoints: Boolean get() = points.isNotEmpty()

    fun dayOf(point: BentoEquityPoint): List<BentoEquityTrade> = days[point.date].orEmpty()

    fun dayTotal(point: BentoEquityPoint): Double = point.value
}

/**
 * Mirrors the web's daily `equityModel`: trade rows sort by date, creation time
 * and id, then one point closes each date. [selected] is the filtered set and
 * [all] supplies stable dossier ranks.
 */
fun bentoEquityModel(selected: List<TradeEntity>, all: List<TradeEntity> = selected): BentoEquityModel {
    val ranks = journalRanks(all)
    val ordered = selected.sortedWith(
        compareBy<TradeEntity> { journalTradeDate(it) }
            .thenBy { it.createdAt }
            .thenBy { it.id },
    )
    var total = 0.0
    var won = 0.0
    var lost = 0.0
    var wins = 0
    var losses = 0
    val days = LinkedHashMap<String, MutableList<BentoEquityTrade>>()
    ordered.forEach { trade ->
        val outcome = journalOutcome(trade)
        val value = if (outcome in DECIDED_OUTCOMES) journalPnl(trade.pnl) else null
        when (outcome) {
            "WIN" -> wins++
            "LOSS" -> losses++
        }
        if (value != null) {
            total += value
            if (value > 0) won += value else lost += value
        }
        val point = BentoEquityTrade(
            trade = trade,
            date = journalTradeDate(trade),
            outcome = outcome,
            value = value,
            cumulative = total,
            rank = ranks[trade.id],
        )
        days.getOrPut(point.date) { mutableListOf() } += point
    }
    val dailyPoints = days.map { (date, entries) ->
        val dayValue = entries.sumOf { it.value ?: 0.0 }
        val outcome = when {
            dayValue > 0 -> "WIN"
            dayValue < 0 -> "LOSS"
            else -> "BE"
        }
        BentoEquityPoint(
            date = date,
            outcome = outcome,
            value = dayValue,
            cumulative = entries.last().cumulative,
            tradeCount = entries.size,
        )
    }
    return BentoEquityModel(
        points = dailyPoints,
        days = days.mapValues { (_, entries) -> entries.toList() },
        tradeCount = ordered.size,
        total = total,
        won = won,
        lost = lost,
        wins = wins,
        losses = losses,
        noResult = ordered.size - wins - losses,
    )
}

/** `+1.25%` / `−0.80%` — the sign is always printed, as the web's `percent()`. */
internal fun bentoPercent(value: Double?): String =
    value?.let { (if (it >= 0) "+" else "−") + String.format(Locale.US, "%.2f%%", abs(it)) } ?: "—"

/**
 * The violet hero: net result, one row per outcome and the cumulative realised
 * P&L curve from the web — one selectable point per day, with the day's dossiers below.
 */
@Composable
fun BentoEquityHero(
    model: BentoEquityModel,
    rangeLabel: String,
    selectedIndex: Int?,
    onSelect: (Int) -> Unit,
    onOpenTrade: (BentoEquityTrade) -> Unit,
    modifier: Modifier = Modifier,
) {
    val b = Dossier.bento
    val selected = selectedIndex?.takeIf { it in model.points.indices }?.let { model.points[it] }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            BentoLabel(rangeLabel)
            Spacer(Modifier.weight(1f))
            Box(
                Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(b.accent)
                    .padding(horizontal = 11.dp, vertical = 5.dp),
            ) {
                BentoMono(
                    "${model.tradeCount} ${if (model.tradeCount == 1) "trade" else "trades"}",
                    color = b.onAccent,
                )
            }
        }
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                (if (model.total >= 0) "+" else "−") + String.format(Locale.US, "%.2f", abs(model.total)),
                fontFamily = Dossier.fonts.spaceGrotesk,
                fontWeight = FontWeight.Bold,
                fontSize = 46.sp,
                letterSpacing = (-1.8).sp,
                color = b.accent,
            )
            Text(
                "%",
                fontFamily = Dossier.fonts.spaceGrotesk,
                fontWeight = FontWeight.Bold,
                fontSize = 20.sp,
                color = b.onViolet,
                modifier = Modifier.padding(bottom = 7.dp, start = 2.dp),
            )
        }
        // The three rows the web prints under the number: how many of each, and
        // what they added up to. "No result" is every open/analysis record.
        EquitySummaryRow("${model.wins} ${if (model.wins == 1) "win" else "wins"}", bentoPercent(model.won), b.accent)
        EquitySummaryRow("${model.losses} ${if (model.losses == 1) "loss" else "losses"}", bentoPercent(model.lost), b.rose)
        EquitySummaryRow("${model.noResult} no result", "—", b.onViolet.copy(alpha = 0.66f))
        Spacer(Modifier.height(4.dp))
        BentoRealisedChart(model = model, selectedIndex = selectedIndex, onSelect = onSelect)
        if (selected != null) {
            BentoEquityDayPanel(model = model, point = selected, onOpenTrade = onOpenTrade)
        } else if (model.hasPoints) {
            Text(
                "Select a day for trade details",
                fontFamily = Dossier.fonts.jetbrainsMono,
                fontSize = 9.sp,
                letterSpacing = 1.2.sp,
                color = b.onViolet.copy(alpha = 0.6f),
            )
        }
    }
}

@Composable
private fun EquitySummaryRow(name: String, amount: String, amountColor: Color) {
    val b = Dossier.bento
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
            .background(b.onViolet.copy(alpha = 0.07f))
            .border(1.dp, b.onViolet.copy(alpha = 0.16f), RoundedCornerShape(14.dp))
            .padding(horizontal = 14.dp, vertical = 11.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            name,
            fontFamily = Dossier.fonts.inter,
            fontSize = 14.sp,
            letterSpacing = 0.sp,
            color = b.onViolet.copy(alpha = 0.78f),
        )
        Text(
            amount,
            fontFamily = Dossier.fonts.spaceGrotesk,
            fontWeight = FontWeight.SemiBold,
            fontSize = 15.sp,
            color = amountColor,
        )
    }
}

/**
 * The cumulative curve with selectable markers.
 *
 * Positive days are circles, negative days are squares, and flat days are
 * neutral circles — the web's marker language applied to daily net P&L. A tap
 * picks the nearest day and prints every trade underneath.
 */
@Composable
private fun BentoRealisedChart(
    model: BentoEquityModel,
    selectedIndex: Int?,
    onSelect: (Int) -> Unit,
) {
    val b = Dossier.bento
    val points = model.points
    if (points.isEmpty()) {
        BentoHint("No trades match these filters yet.")
        return
    }
    val values = points.map { it.cumulative }
    val low = minOf(0.0, values.minOrNull() ?: 0.0)
    val high = maxOf(0.0, values.maxOrNull() ?: 0.0)
    val span = (high - low).takeIf { it > 0.0 } ?: 1.0
    val bottom = low - span * 0.08
    val top = high + span * 0.08
    val active = selectedIndex?.takeIf { it in points.indices }
    val axisIndices = listOf(0, (points.size - 1) / 3, (points.size - 1) * 2 / 3, points.lastIndex).distinct()

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {

        Canvas(
            Modifier
                .fillMaxWidth()
                .height(132.dp)
                .semantics {
                    contentDescription =
                        "Cumulative realised profit and loss in percentage points over ${points.size} days, " +
                            "ending ${bentoPercent(points.last().cumulative)}. Tap a day to see its trades."
                }
                .pointerInput(points) {
                    detectTapGestures { offset ->
                        val index = nearestPointIndex(points.size, offset.x, size.width.toFloat())
                        if (index >= 0) onSelect(index)
                    }
                },
        ) {
            val padX = 6.dp.toPx()
            val left = padX
            val right = size.width - padX
            val chartTop = 10.dp.toPx()
            val chartBottom = size.height - 10.dp.toPx()
            val chartHeight = (chartBottom - chartTop).coerceAtLeast(1f)

            fun xOf(index: Int): Float =
                if (points.size <= 1) (left + right) / 2f
                else left + index.toFloat() / (points.size - 1).toFloat() * (right - left)

            fun yOf(value: Double): Float {
                val ratio = ((top - value) / (top - bottom)).toFloat().coerceIn(0f, 1f)
                return chartTop + ratio * chartHeight
            }

            val zeroY = yOf(0.0)
            drawLine(
                b.onViolet.copy(alpha = 0.32f),
                Offset(0f, zeroY),
                Offset(size.width, zeroY),
                1.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx())),
            )

            val line = Path()
            points.forEachIndexed { index, point ->
                val x = xOf(index)
                val y = yOf(point.cumulative)
                if (index == 0) line.moveTo(x, y) else line.lineTo(x, y)
            }
            val area = Path().apply {
                addPath(line)
                lineTo(right, zeroY)
                lineTo(left, zeroY)
                close()
            }
            drawPath(
                area,
                brush = Brush.verticalGradient(
                    listOf(b.accent.copy(alpha = 0.30f), Color.Transparent),
                    startY = chartTop,
                    endY = chartBottom,
                ),
            )
            drawPath(
                line,
                color = b.accent,
                style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
            )

            if (active != null) {
                val guideX = xOf(active)
                drawLine(
                    b.onViolet.copy(alpha = 0.45f),
                    Offset(guideX, chartTop),
                    Offset(guideX, chartBottom),
                    1.dp.toPx(),
                )
            }

            points.forEachIndexed { index, point ->
                val center = Offset(xOf(index), yOf(point.cumulative))
                val isActive = index == active
                val color = when {
                    point.lost -> b.rose
                    point.won -> b.accent
                    else -> b.onViolet.copy(alpha = 0.62f)
                }
                if (isActive) drawCircle(color.copy(alpha = 0.22f), radius = 11.dp.toPx(), center = center)
                if (point.lost) {
                    val side = (if (isActive) 8.dp else 6.dp).toPx()
                    drawRect(color, topLeft = Offset(center.x - side / 2f, center.y - side / 2f), size = Size(side, side))
                } else {
                    drawCircle(color, radius = (if (isActive) 5.5.dp else 4.dp).toPx(), center = center)
                    if (isActive) drawCircle(b.page, radius = 2.dp.toPx(), center = center)
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            axisIndices.forEach { index ->
                Text(
                    points[index].date.takeLast(5),
                    fontFamily = Dossier.fonts.jetbrainsMono,
                    fontSize = 8.5.sp,
                    color = b.onViolet.copy(alpha = 0.55f),
                )
            }
        }
    }
}

/** Nearest marker to a tap, in the same padded space the curve is drawn in. */
private fun nearestPointIndex(count: Int, tapX: Float, width: Float, paddingPx: Float = 6f): Int {
    if (count <= 0) return -1
    if (count == 1) return 0
    if (width <= 0f) return -1
    val usable = (width - paddingPx * 2f).coerceAtLeast(1f)
    var best = -1
    var bestDistance = Float.MAX_VALUE
    for (index in 0 until count) {
        val x = paddingPx + index.toFloat() / (count - 1).toFloat() * usable
        val distance = abs(x - tapX)
        if (distance < bestDistance) {
            bestDistance = distance
            best = index
        }
    }
    return best
}

/**
 * The selected date's complete trade list, with its day net and closing balance.
 * The list owns a scroll region when it grows long; no trade is collapsed into a
 * “more” count. Tapping a row opens that dossier.
 */
@Composable
private fun BentoEquityDayPanel(
    model: BentoEquityModel,
    point: BentoEquityPoint,
    onOpenTrade: (BentoEquityTrade) -> Unit,
) {
    val b = Dossier.bento
    val day = model.dayOf(point)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(Dossier.corner(18.dp))
            .background(b.page.copy(alpha = 0.34f))
            .border(1.dp, b.hairline, Dossier.corner(18.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                point.date.ifBlank { "Date unavailable" },
                fontFamily = Dossier.fonts.jetbrainsMono,
                fontWeight = FontWeight.SemiBold,
                fontSize = 10.sp,
                letterSpacing = 1.1.sp,
                color = b.onViolet,
            )
            Spacer(Modifier.weight(1f))
            BentoMono(
                "${day.size} ${if (day.size == 1) "trade" else "trades"}",
                color = b.onViolet.copy(alpha = 0.62f),
            )
        }
        if (day.size > 4) {
            Text(
                "Scroll to see all trades",
                fontFamily = Dossier.fonts.jetbrainsMono,
                fontSize = 9.sp,
                color = b.onViolet.copy(alpha = 0.6f),
            )
        }
        Column(
            Modifier.fillMaxWidth().heightIn(max = 260.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            day.forEach { entry ->
                EquityTradeRow(entry) { onOpenTrade(entry) }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            BentoMono("Day ${bentoPercent(model.dayTotal(point))}", color = b.onViolet.copy(alpha = 0.8f))
            BentoMono("Total ${bentoPercent(point.cumulative)}", color = b.onViolet.copy(alpha = 0.8f))
        }
    }
}

@Composable
private fun EquityTradeRow(point: BentoEquityTrade, onOpen: () -> Unit) {
    val b = Dossier.bento
    val resultColor = when {
        point.won -> b.accent
        point.lost -> b.rose
        else -> b.onViolet.copy(alpha = 0.6f)
    }
    Row(
        Modifier
            .fillMaxWidth()
            .clip(Dossier.corner(12.dp))
            .background(Color.Transparent)
            .clickable(onClick = onOpen)
            .padding(horizontal = 8.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            when {
                point.won -> "WIN"
                point.lost -> "LOSS"
                else -> "—"
            },
            fontFamily = Dossier.fonts.jetbrainsMono,
            fontWeight = FontWeight.SemiBold,
            fontSize = 9.sp,
            letterSpacing = 1.sp,
            color = resultColor,
            modifier = Modifier.width(40.dp),
        )
        Column(Modifier.weight(1f)) {
            Text(
                point.trade.pair.ifBlank { "—" },
                fontFamily = Dossier.fonts.spaceGrotesk,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
                color = b.onViolet,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                "${journalRankLabel(point.rank)} · ${point.trade.direction.ifBlank { "—" }.uppercase(Locale.ROOT)}",
                fontFamily = Dossier.fonts.jetbrainsMono,
                fontSize = 9.sp,
                color = b.onViolet.copy(alpha = 0.62f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            bentoPercent(point.value),
            fontFamily = Dossier.fonts.jetbrainsMono,
            fontWeight = FontWeight.SemiBold,
            fontSize = 11.sp,
            color = resultColor,
        )
    }
}
