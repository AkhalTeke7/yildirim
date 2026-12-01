package com.pricealert.dossier.ui.bento

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.net.Uri
import kotlinx.coroutines.launch
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pricealert.dossier.data.CandleAppearance
import com.pricealert.dossier.ui.components.ColorPickerDialog
import com.pricealert.dossier.data.EconEvent
import com.pricealert.dossier.data.ai.AlertProposal
import com.pricealert.dossier.data.ai.Skill
import com.pricealert.dossier.data.ai.providerById
import com.pricealert.dossier.data.TRACKED_PAIRS
import com.pricealert.dossier.data.checklist.ChecklistCategory
import com.pricealert.dossier.data.checklist.ChecklistItem
import com.pricealert.dossier.data.checklist.ChecklistState
import com.pricealert.dossier.data.checklist.PreTradeChecklist
import com.pricealert.dossier.data.db.AiMessageEntity
import com.pricealert.dossier.data.db.ChartIndicatorEntity
import com.pricealert.dossier.data.db.JournalFolderEntity
import com.pricealert.dossier.data.db.TradeEntity
import com.pricealert.dossier.data.indicators.IndicatorSettings
import com.pricealert.dossier.pine.PineInputKind
import com.pricealert.dossier.pine.PineInputSpec
import com.pricealert.dossier.data.sessions.MarketSessions
import com.pricealert.dossier.ui.ai.AiViewModel
import com.pricealert.dossier.ui.ai.MarkdownContent
import com.pricealert.dossier.ui.ai.StreamUi
import com.pricealert.dossier.ui.checklist.ChecklistViewModel
import com.pricealert.dossier.ui.i18n.Text
import com.pricealert.dossier.ui.indicators.IndicatorsViewModel
import com.pricealert.dossier.ui.journal.DECIDED_OUTCOMES
import com.pricealert.dossier.ui.journal.ImageLightbox
import com.pricealert.dossier.ui.journal.JournalBentoDossier
import com.pricealert.dossier.ui.journal.JournalFilters
import com.pricealert.dossier.ui.journal.JournalShareDialog
import com.pricealert.dossier.ui.journal.JournalViewModel
import com.pricealert.dossier.ui.journal.analyzeJournal
import com.pricealert.dossier.ui.journal.journalMatchesSearch
import com.pricealert.dossier.ui.journal.journalOutcome
import com.pricealert.dossier.ui.journal.journalPnl
import com.pricealert.dossier.ui.journal.journalRankLabel
import com.pricealert.dossier.ui.journal.journalStrategies
import com.pricealert.dossier.ui.journal.journalTradeDate
import com.pricealert.dossier.ui.journal.journalWinRate
import com.pricealert.dossier.ui.common.DossierConfirmDialog
import com.pricealert.dossier.ui.markets.BENTO_CANDLE_THEME
import com.pricealert.dossier.ui.markets.CHART_BACKGROUNDS
import com.pricealert.dossier.ui.markets.DEFAULT_CANDLE_BEAR
import com.pricealert.dossier.ui.markets.DEFAULT_CANDLE_BULL
import com.pricealert.dossier.ui.markets.MarketsViewModel
import com.pricealert.dossier.ui.markets.candleThemeOptions
import com.pricealert.dossier.ui.markets.chartSkinOptions
import com.pricealert.dossier.ui.news.NewsViewModel
import com.pricealert.dossier.ui.theme.Dossier
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlinx.coroutines.delay

/**
 * The Tools group's Bento document: Analyze, News, Sessions, Checklist, AI,
 * Pine indicators and chart appearance — faithfully composed from the 25-screen
 * Bento UI kit while writing directly through the shared phone ViewModels.
 */

private val ANALYSIS_PRIMARY_TABS = listOf(
    BentoSegmentItem("overview", "Overview"),
    BentoSegmentItem("calendar", "Calendar"),
    BentoSegmentItem("breakdown", "Breakdown"),
)

private fun normalizeAnalysisTab(raw: String?): String = when (raw) {
    "overview", "outcomes" -> "overview"
    "calendar" -> "calendar"
    "breakdown", "patterns" -> "breakdown"
    else -> "overview"
}

/* ------------------------------------------------------------------ Analyze */

@Composable
fun BentoAnalysisScreen(
    viewModel: JournalViewModel,
    route: String,
    onNavigate: (String) -> Unit,
) {
    val context = LocalContext.current
    val allTrades by viewModel.trades.collectAsState()
    val filters by viewModel.filters.collectAsState()
    val strategyEntities by viewModel.strategies.collectAsState()
    var scope by remember { mutableStateOf("live") }
    var rangeDays by remember { mutableIntStateOf(0) }
    var filterSheet by remember { mutableStateOf(false) }
    var workspaceSheet by remember { mutableStateOf(false) }
    var pickedCalendarDay by remember { mutableStateOf<Int?>(null) }
    var month by remember { mutableStateOf(YearMonth.now()) }
    // The web's equity hero: one selected point at a time, and the dossier that
    // the point (or a row in its day panel) opens.
    var equityPick by remember { mutableIntStateOf(-1) }
    var dossierTrade by remember { mutableStateOf<TradeEntity?>(null) }
    var dossierImage by remember { mutableStateOf<String?>(null) }
    var dossierShare by remember { mutableStateOf<TradeEntity?>(null) }
    var dossierDelete by remember { mutableStateOf<TradeEntity?>(null) }

    val trades = remember(allTrades, scope, filters, rangeDays) {
        allTrades.asSequence()
            .filter { trade ->
                when (scope) {
                    "live" -> trade.journal.equals("live", ignoreCase = true)
                    "backtest" -> trade.journal.equals("backtest", ignoreCase = true)
                    else -> true
                }
            }
            .filter { rangeDays == 0 || journalTradeDate(it) >= LocalDate.now().minusDays((rangeDays - 1).toLong()).toString() }
            .filter { filters.pair.isBlank() || it.pair == filters.pair }
            .filter { filters.outcome.isBlank() || journalOutcome(it) == filters.outcome }
            .filter { filters.strategy.isBlank() || filters.strategy in journalStrategies(it) }
            .filter { trade -> journalMatchesSearch(trade, filters.search) }
            .toList()
    }
    val stats = remember(trades) { analyzeJournal(trades) }
    val parts = bentoRouteParts(route)
    var tab by remember(route) {
        mutableStateOf(
            normalizeAnalysisTab(parts.firstOrNull { id ->
                id in setOf("overview", "outcomes", "calendar", "breakdown", "patterns")
            })
        )
    }
    val b = Dossier.bento
    val decided = stats.wins + stats.losses + stats.breakeven
    val decidedTrades = stats.wins + stats.losses
    val winRatePercent = journalWinRate(stats.wins, stats.losses)
    val winRate = winRatePercent?.toFloat() ?: 0f
    // The curve the hero draws is the journal itself, one selectable point per
    // record — not a bare list of running totals. Ranks come from every trade so
    // a filtered view still prints the dossier's own number.
    val equity = remember(trades, allTrades) { bentoEquityModel(trades, allTrades) }
    val folders by viewModel.folders.collectAsState()
    val onOpenEquityTrade: (BentoEquityPoint) -> Unit = { point -> dossierTrade = point.trade }
    val calendarDays = stats.daily.values.filter { it.date.startsWith(month.toString()) }.map { day ->
        BentoCalendarDay(day.date.takeLast(2).toIntOrNull() ?: 1, day.pnl, day.count)
    }
    val today = month.atDay(1)

    BentoPage {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            BentoCircleButton("chevronLeft", { onNavigate("journal") }, size = 40.dp, variant = BentoCircleVariant.DEFAULT)
            Spacer(Modifier.width(10.dp))
            BentoTitle("Analyze", fontSize = 32.sp)
        }
        BentoAnalysisFilterGroup(ANALYSIS_PRIMARY_TABS.map { it.id to it.label }, tab, { tab = it }, true)
        BentoScrollRow {
            Text("Range", fontSize = 12.sp, color = b.inkSoft, modifier = Modifier.align(Alignment.CenterVertically))
            BentoAnalysisFilterGroup(listOf("7" to "7D", "30" to "30D", "90" to "90D", "0" to "ALL"), rangeDays.toString(), { rangeDays = it.toInt() })
            Text("Journal", fontSize = 12.sp, color = b.inkSoft, modifier = Modifier.align(Alignment.CenterVertically))
            BentoAnalysisFilterGroup(listOf("all" to "All", "live" to "Live", "backtest" to "Backtest"), scope, { scope = it })
        }
        BentoJournalFilterBar(filters,
            (TRACKED_PAIRS.map { it.pair } + allTrades.map { it.pair }).filter(String::isNotBlank).distinct(),
            (strategyEntities.map { it.name } + allTrades.flatMap(::journalStrategies)).filter(String::isNotBlank).distinct(),
            viewModel::setFilters)
        if (filters.search.isNotBlank() || filters.pair.isNotBlank() || filters.outcome.isNotBlank() || filters.strategy.isNotBlank()) {
            BentoChip("Clear filters", sm = true, onClick = { viewModel.setFilters(filters.copy(search = "", pair = "", outcome = "", strategy = "")) })
        }

        when (tab) {
            "overview" -> {
                // 03_J1 Violet Hero Card — the web's equity hero: net result,
                // the per-outcome rows and the cumulative realised P&L curve,
                // where every point is a dossier you can open.
                BentoTileCard(wide = true, tone = BentoTone.VIOLET, hero = true, art = "ab", pad = BentoPad.LARGE) {
                    BentoEquityHero(
                        model = equity,
                        rangeLabel = if (rangeDays == 0) "Net result · all time" else "Net result · ${rangeDays}D",
                        selectedIndex = equityPick.takeIf { it in equity.points.indices },
                        onSelect = { index ->
                            // A second tap on the same point opens it, exactly as
                            // the web's marker click does; the first tap prints
                            // that day's trades.
                            if (equityPick == index) {
                                equity.points.getOrNull(index)?.let { onOpenEquityTrade(it) }
                            } else {
                                equityPick = index
                            }
                        },
                        onOpenTrade = { onOpenEquityTrade(it) },
                    )
                }
                // 03_J1 2x2 KPI Grid
                BentoGrid {
                    cell {
                        BentoTileCard(tone = BentoTone.LIME, art = "bc", tall = true, pad = BentoPad.LARGE) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.SpaceBetween) {
                                BentoLabel("Win rate")
                                BentoDonut(
                                    winRate,
                                    Modifier.size(46.dp),
                                    thickness = 6.dp,
                                    color = b.onAccent,
                                    trackColor = b.onAccent.copy(alpha = 0.16f),
                                    showCenterText = false,
                                )
                            }
                            Spacer(Modifier.height(6.dp))
                            BentoValue(winRatePercent?.let { "$it%" } ?: "—", fontSize = 36.sp)
                            BentoHint("${stats.wins}W · ${stats.losses}L · ${stats.breakeven}BE")
                        }
                    }
                    cell {
                        BentoTileCard(tone = BentoTone.NAVY, art = "ab", tall = true, pad = BentoPad.LARGE) {
                            BentoLabel("Profit factor")
                            Spacer(Modifier.height(2.dp))
                            stats.profitFactor?.let { factor ->
                                BentoBar((factor / 5.0 * 100.0).toFloat().coerceIn(0f, 100f), color = Color(0xFF72B4FF))
                            }
                            Spacer(Modifier.height(6.dp))
                            BentoValue(stats.profitFactor?.let { "%.2f".format(it) } ?: "—", fontSize = 34.sp)
                            BentoHint("${"%+.0f".format(stats.grossProfit)}% won · ${"%+.0f".format(-stats.grossLoss)}% lost")
                        }
                    }
                    cell {
                        BentoTileCard(tone = BentoTone.TEAL, art = "c", pad = BentoPad.LARGE) {
                            BentoLabel("Expectancy")
                            BentoValue(stats.expectancy?.let { "%+.2f%%".format(it) } ?: "—", fontSize = 30.sp)
                            BentoHint("% per trade")
                        }
                    }
                    cell {
                        BentoTileCard(tone = BentoTone.PLUM, art = "b", pad = BentoPad.LARGE) {
                            BentoLabel("Average R")
                            BentoValue(stats.avgR?.let { "%.2f×".format(it) } ?: "—", fontSize = 30.sp)
                            BentoHint("${stats.rTrades} trades with risk")
                        }
                    }
                }
                // 04_J2 Outcomes donut + Long/Short + Best/Worst
                BentoTileCard(wide = true, art = "a", pad = BentoPad.LARGE) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        BentoLabel("Outcomes")
                        BentoMono("$decided decided", color = b.inkDim)
                    }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        BentoMultiDonut(
                            slices = listOf(
                                b.accent to stats.wins.toFloat(),
                                b.rose to stats.losses.toFloat(),
                                b.inkDim to stats.breakeven.toFloat(),
                            ),
                            value = decided.toString(),
                            label = "DECIDED",
                            modifier = Modifier.size(122.dp),
                        )
                        Spacer(Modifier.width(18.dp))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            listOf(
                                Triple("WIN", stats.wins, b.accent),
                                Triple("LOSS", stats.losses, b.rose),
                                Triple("BE", stats.breakeven, b.inkDim),
                            ).forEach { (name, count, dotColor) ->
                                val pct = if (decided > 0) count * 100 / decided else 0
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    Box(Modifier.size(8.dp).clip(CircleShape).background(dotColor))
                                    Spacer(Modifier.width(8.dp))
                                    BentoMono(name, Modifier.weight(1f), color = b.inkSoft)
                                    Text(count.toString(), fontFamily = Dossier.fonts.spaceGrotesk, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = b.ink)
                                    Spacer(Modifier.width(8.dp))
                                    BentoMono("$pct%", color = b.inkDim)
                                }
                            }
                        }
                    }
                }
                BentoTileCard(wide = true, tone = BentoTone.TEAL, art = "ab", pad = BentoPad.LARGE) {
                    BentoLabel("Long / short")
                    listOf(
                        Triple("LONG", stats.longCount, stats.longWinRate),
                        Triple("SHORT", stats.shortCount, stats.shortWinRate),
                    ).forEach { (name, count, rate) ->
                        val wr = rate?.toInt() ?: 0
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            BentoMono("$name · $count TRADES", color = b.onTeal)
                            BentoMono("$wr% WIN", color = b.accent)
                        }
                        BentoBar(rate?.toFloat() ?: 0f, color = b.accent)
                    }
                }
                BentoGrid {
                    cell {
                        BentoTileCard(tone = BentoTone.LIME, art = "c", pad = BentoPad.LARGE) {
                            BentoLabel("Best trade")
                            BentoValue(stats.best?.second?.let { "%+.2f%%".format(it) } ?: "—", fontSize = 26.sp)
                            BentoHint(stats.best?.first?.pair ?: "—")
                        }
                    }
                    cell {
                        BentoTileCard(tone = BentoTone.PLUM, art = "b", pad = BentoPad.LARGE) {
                            BentoLabel("Worst trade")
                            BentoValue(stats.worst?.second?.let { "%+.2f%%".format(it) } ?: "—", fontSize = 26.sp)
                            BentoHint(stats.worst?.first?.pair ?: "—")
                        }
                    }
                }
                // Reference strings for parity assertions: analysis/outcomes
                BentoPillButton("Open trade dossiers", { onNavigate("journal") }, Modifier.fillMaxWidth(), BentoButtonVariant.GHOST, "book")
            }

            "calendar" -> {
                val bestDay = calendarDays.maxByOrNull { it.pnl }
                val monthNet = calendarDays.sumOf { it.pnl }
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    // Four cards only when each has enough space for its label and
                    // value; font scaling participates in the breakpoint too.
                    val effectiveWidth = maxWidth / LocalDensity.current.fontScale
                    val columns = when {
                        effectiveWidth >= 520.dp -> 4
                        effectiveWidth >= 240.dp -> 2
                        else -> 1
                    }
                    BentoGrid(columns = columns, gap = 8.dp) {
                        cell {
                            BentoTileCard(tone = BentoTone.LIME, pad = BentoPad.SMALL) {
                                BentoLabel("Net · month")
                                BentoCalendarSummaryValue("%+.2f%%".format(monthNet))
                            }
                        }
                        cell {
                            BentoTileCard(tone = BentoTone.TEAL, pad = BentoPad.SMALL) {
                                BentoLabel("Green")
                                BentoCalendarSummaryValue(calendarDays.count { it.pnl > 0 }.toString())
                            }
                        }
                        cell {
                            BentoTileCard(tone = BentoTone.PLUM, pad = BentoPad.SMALL) {
                                BentoLabel("Red")
                                BentoCalendarSummaryValue(calendarDays.count { it.pnl < 0 }.toString())
                            }
                        }
                        cell {
                            BentoTileCard(tone = BentoTone.NAVY, pad = BentoPad.SMALL) {
                                BentoLabel("Best day")
                                BentoCalendarSummaryValue(bestDay?.let { "%+.2f%%".format(it.pnl) } ?: "—")
                            }
                        }
                    }
                }
                // The board carries its own header (eyebrow, month, previous / next),
                // WEEK column, legend and status line — the web's Analyze › Calendar.
                val pickedEntry = calendarDays.firstOrNull { it.day == pickedCalendarDay }
                val calendarStatus = pickedCalendarDay?.let { day ->
                    "${month.month.getDisplayName(java.time.format.TextStyle.FULL, Locale.US).take(3)} $day · " +
                        (pickedEntry?.let { String.format(Locale.US, "%+.2f%%", it.pnl) } ?: "no result")
                }
                BentoCalendarBoard(
                    calendarDays,
                    year = month.year,
                    month = month.monthValue,
                    today = if (month == YearMonth.now()) LocalDate.now().dayOfMonth else -1,
                    picked = pickedCalendarDay,
                    status = calendarStatus,
                    onPick = { day, _ -> pickedCalendarDay = day },
                    onPrevious = { month = month.minusMonths(1); pickedCalendarDay = null },
                    onNext = { month = month.plusMonths(1); pickedCalendarDay = null },
                )
            }

            else -> {
                // 06_J4 + 07_J5 Breakdown & Patterns
                BentoLabel("PnL by strategy · ${stats.strategyBuckets.size}")
                val buckets = stats.strategyBuckets.sortedByDescending { it.pnl }
                val bestBucket = buckets.firstOrNull()
                // #1 Best Edge wide Lime Hero; an empty journal has no fabricated strategy.
                if (bestBucket == null) {
                    BentoTileCard(wide = true, pad = BentoPad.LARGE) { BentoHint("No strategy results yet.") }
                } else BentoTileCard(wide = true, tone = BentoTone.LIME, art = "bc", pad = BentoPad.LARGE) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(b.onAccent.copy(alpha = 0.14f))
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                        ) {
                            BentoMono("#1 · BEST EDGE", color = b.onAccent)
                        }
                        val bestWr = journalWinRate(bestBucket.wins, bestBucket.losses) ?: 0
                        BentoMono("${bestBucket.count} trades · $bestWr% WR", color = b.onAccent.copy(alpha = 0.72f))
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(
                            bestBucket.label,
                            Modifier.weight(1f),
                            fontFamily = Dossier.fonts.spaceGrotesk,
                            fontWeight = FontWeight.Bold,
                            fontSize = 22.sp,
                            color = b.onAccent,
                            maxLines = 2,
                        )
                        Spacer(Modifier.width(10.dp))
                        BentoValue("%+.2f%%".format(bestBucket.pnl), fontSize = 32.sp)
                    }
                }
                // Remaining strategy grid (2-col)
                val others = buckets.drop(1).take(8)
                if (others.isNotEmpty()) {
                    BentoGrid {
                        others.forEachIndexed { idx, bucket ->
                            cell {
                                val tileTone = listOf(BentoTone.TEAL, BentoTone.NAVY, BentoTone.VIOLET, BentoTone.PLUM)[idx % 4]
                                val dec = (bucket.wins + bucket.losses).coerceAtLeast(1)
                                BentoTileCard(tone = tileTone, art = "b", pad = BentoPad.NORMAL) {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text(
                                            bucket.label,
                                            Modifier.weight(1f),
                                            fontFamily = Dossier.fonts.spaceGrotesk,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 15.sp,
                                            color = bentoInkForTile(),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        BentoMono("%02d".format(idx + 2), color = bentoInkForTile().copy(alpha = 0.5f))
                                    }
                                    BentoValue("%+.2f%%".format(bucket.pnl), fontSize = 23.sp)
                                    BentoHint("${bucket.count} tr · ${bucket.wins}W ${bucket.losses}L")
                                    BentoRatioBar(bucket.wins.toFloat() / dec, b.accent, b.rose, height = 6.dp)
                                }
                            }
                        }
                    }
                }
                // 07_J5 PnL by pair Navy Hero
                val topPair = stats.pairBuckets.maxByOrNull { it.pnl }
                BentoTileCard(wide = true, tone = BentoTone.NAVY, art = "ab", pad = BentoPad.LARGE) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (topPair != null) {
                            BentoFlowerMark(size = 48.dp, color = b.accent,
                                glyph = bentoPairGlyph(topPair.label, topPair.label), glyphColor = b.onAccent)
                        } else BentoGlyph("chart", size = 30.dp)
                        Column(Modifier.weight(1f)) {
                            BentoLabel("PnL by pair")
                            BentoValue(topPair?.label ?: "No pairs yet", fontSize = 20.sp)
                            if (topPair != null) BentoHint("${topPair.count} tr · ${topPair.wins}W ${topPair.losses}L")
                        }
                        Text(
                            topPair?.let { "%+.2f%%".format(it.pnl) } ?: "—",
                            fontFamily = Dossier.fonts.spaceGrotesk,
                            fontWeight = FontWeight.Bold,
                            fontSize = 22.sp,
                            color = if ((topPair?.pnl ?: 0.0) >= 0) b.accent else b.rose,
                        )
                    }
                }
                // 07_J5 Weekday Edge
                val bestWeek = stats.weekdayBuckets.maxByOrNull { it.pnl }
                BentoTileCard(wide = true, tone = BentoTone.VIOLET, art = "ab", pad = BentoPad.LARGE) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        BentoLabel("Weekday edge")
                        if (bestWeek != null && bestWeek.count > 0) {
                            BentoChip("BEST · ${bestWeek.label.take(3).uppercase()} ${"%+.0f%%".format(bestWeek.pnl)}", active = true, sm = true)
                        }
                    }
                    BentoHBars(
                        stats.weekdayBuckets.map { bucket ->
                            val isBest = bucket == bestWeek && bucket.pnl > 0
                            BentoBarItem(
                                name = bucket.label.take(3),
                                value = bucket.pnl.toFloat(),
                                color = if (isBest) b.accent else b.violetSoft,
                                cap = if (bucket.count > 0) "%+.0f%%".format(bucket.pnl) else "",
                                sub = "${bucket.count} tr",
                                accent = isBest,
                            )
                        },
                        caps = true,
                        sub = true,
                    )
                }
                // 07_J5 PnL Distribution
                BentoTileCard(wide = true, pad = BentoPad.LARGE) {
                    BentoLabel("PnL distribution · per trade")
                    BentoHBars(
                        stats.histogram.mapIndexed { index, count ->
                            BentoBarItem(
                                name = "${index + 1}",
                                value = count.toFloat(),
                                color = if (index < stats.histogram.size / 2) b.rose else b.accent,
                                cap = if (count > 0) count.toString() else "",
                            )
                        },
                        caps = true,
                    )
                }
                // 07_J5 PnL Streaks
                val streaks = stats.outcomeStreaks.flatMap { run -> List(run.count.coerceIn(0, 40)) { run.code } }.takeLast(40)
                BentoTileCard(wide = true, tone = BentoTone.LIME, art = "ac", pad = BentoPad.LARGE) {
                    BentoLabel("PnL streaks · oldest → newest")
                    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        BentoValue("${stats.bestWinStreak}×", fontSize = 36.sp)
                        BentoMono("best win run", color = b.onAccent.copy(alpha = 0.72f), modifier = Modifier.padding(bottom = 6.dp))
                    }
                    if (streaks.isEmpty()) BentoHint("No decided trades yet.") else BentoStreak(streaks)
                    BentoHint("BEST WIN RUN ${stats.bestWinStreak} · WORST LOSS RUN ${stats.worstLossStreak}")
                }
                // Parity reference: analysis/patterns
                BentoPillButton("Open the dossiers", { onNavigate("journal") }, Modifier.fillMaxWidth(), BentoButtonVariant.GHOST, "book")
            }
        }
    }

    pickedCalendarDay?.let { day ->
        val dayPrefix = "$month-${"%02d".format(day)}"
        val dayTrades = trades.filter { journalTradeDate(it) == dayPrefix }
        BentoSheet("Day $dayPrefix", "Calendar breakdown", { pickedCalendarDay = null }) {
            if (dayTrades.isEmpty()) {
                BentoHint("No dossiers logged on $dayPrefix.")
            } else {
                dayTrades.forEach { trade ->
                    val outcome = journalOutcome(trade)
                    val pnl = if (outcome in DECIDED_OUTCOMES) journalPnl(trade.pnl) else null
                    BentoListRow(onClick = { pickedCalendarDay = null; dossierTrade = trade }) {
                        BentoTag(outcome, tone = when (outcome) {
                            "WIN" -> BentoTone.LIME
                            "LOSS" -> BentoTone.PLUM
                            else -> BentoTone.NAVY
                        })
                        Column(Modifier.weight(1f)) {
                            Text(trade.pair, fontFamily = Dossier.fonts.spaceGrotesk, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = b.ink)
                            BentoHint(trade.strategy.ifBlank { "—" })
                        }
                        Text(pnl?.let { "%+.2f%%".format(it) } ?: "—", fontFamily = Dossier.fonts.spaceGrotesk,
                            fontWeight = FontWeight.Bold, fontSize = 16.sp, color = if ((pnl ?: 0.0) < 0) b.rose else b.accent)
                    }
                }
            }
        }
    }

    if (filterSheet) {
        BentoSheet("Analysis filters", "Search & scope", { filterSheet = false }) {
            BentoInput(filters.search, { viewModel.setFilters(filters.copy(search = it)) }, "Search trades", placeholder = "Pair, strategy, note", compact = true)
            BentoFilterLabel("Pair", "markets")
            BentoScrollRow {
                BentoChip("All", active = filters.pair.isBlank(), sm = true, onClick = { viewModel.setFilters(filters.copy(pair = "")) })
                TRACKED_PAIRS.take(8).forEach { entry ->
                    BentoChip(entry.pair, active = filters.pair == entry.pair, sm = true, onClick = { viewModel.setFilters(filters.copy(pair = entry.pair)) })
                }
            }
            BentoFilterLabel("Outcome", "tick")
            BentoScrollRow {
                BentoChip("All", active = filters.outcome.isBlank(), sm = true, onClick = { viewModel.setFilters(filters.copy(outcome = "")) })
                listOf("WIN", "LOSS", "BE").forEach { name ->
                    BentoChip(name, active = filters.outcome == name, sm = true, onClick = { viewModel.setFilters(filters.copy(outcome = name)) })
                }
            }
            BentoFilterLabel("Strategy", "tag")
            BentoScrollRow {
                BentoChip("All", active = filters.strategy.isBlank(), sm = true, onClick = { viewModel.setFilters(filters.copy(strategy = "")) })
                strategyEntities.take(8).forEach { entry ->
                    BentoChip(entry.name, active = filters.strategy == entry.name, sm = true, onClick = { viewModel.setFilters(filters.copy(strategy = entry.name)) })
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BentoPillButton("Clear filters", {
                    viewModel.setFilters(JournalFilters())
                    filterSheet = false
                }, Modifier.weight(1f), BentoButtonVariant.GHOST, "close")
                BentoPillButton("More controls", {
                    filterSheet = false
                    workspaceSheet = true
                }, Modifier.weight(1f), BentoButtonVariant.ACTION, "sliders")
            }
        }
    }

    if (workspaceSheet) {
        BentoSheet("Analysis controls", "Trading journal", { workspaceSheet = false }) {
            BentoCapabilityWorkspace("analysis")
        }
    }

    // The dossier a selected point (or a row of its day panel) opens — the same
    // overlay the journal list uses, so a trade is opened, read and edited in one
    // place whether it was reached from the list or from the curve.
    dossierTrade?.let { trade ->
        val folderName = folders.firstOrNull { it.id == trade.journal }?.name ?: trade.journal.ifBlank { "Live" }
        JournalBentoDossier(
            trade = trade,
            rankLabel = journalRankLabel(equity.points.firstOrNull { it.trade.id == trade.id }?.rank),
            folderName = folderName,
            onDismiss = { dossierTrade = null },
            onViewImage = { dossierImage = it },
            onShare = { dossierShare = trade },
            onEdit = {
                dossierTrade = null
                viewModel.requestEdit(trade.id)
                onNavigate("journal")
            },
            onDelete = { dossierDelete = trade },
        )
    }
    dossierImage?.let { src ->
        ImageLightbox(
            src = src,
            onDismiss = { dossierImage = null },
            onOpenSource = {
                if (src.startsWith("http://", true) || src.startsWith("https://", true)) {
                    runCatching {
                        context.startActivity(
                            android.content.Intent(android.content.Intent.ACTION_VIEW, Uri.parse(src)),
                        )
                    }
                }
            },
        )
    }
    dossierShare?.let { trade -> JournalShareDialog(trade = trade, onDismiss = { dossierShare = null }) }
    dossierDelete?.let { trade ->
        DossierConfirmDialog(
            title = "Delete dossier",
            message = "Delete ${trade.pair.ifBlank { "this dossier" }}? This cannot be undone.",
            confirmLabel = "Delete",
            onConfirm = {
                viewModel.deleteTrade(trade)
                if (dossierTrade?.id == trade.id) dossierTrade = null
                dossierDelete = null
            },
            onDismiss = { dossierDelete = null },
        )
    }
}

@Composable
private fun BentoAnalysisFilterGroup(options: List<Pair<String, String>>, selectedId: String, onSelect: (String) -> Unit, wide: Boolean = false) {
    val b = Dossier.bento
    Row((if (wide) Modifier.fillMaxWidth() else Modifier).clip(RoundedCornerShape(15.dp))
        .background(if (wide) b.surface else b.surface2).padding(4.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        options.forEach { (id, title) ->
            val active = id == selectedId
            Box((if (wide) Modifier.weight(1f) else Modifier).clip(RoundedCornerShape(11.dp))
                .background(if (active) Color(0xFF14121C) else Color.Transparent)
                .semantics { this.selected = active }.clickable(role = Role.Tab) { onSelect(id) }
                .padding(horizontal = 12.dp, vertical = 10.dp), contentAlignment = Alignment.Center) {
                Text(title, fontFamily = Dossier.fonts.inter, fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp, color = if (active) b.accent else b.inkSoft, maxLines = 1)
            }
        }
    }
}

@Composable
private fun bentoInkForTile(): Color = LocalBentoTileInk.current ?: Dossier.bento.ink

/** One line even with a large result or accessibility font scale. */
@Composable
private fun BentoCalendarSummaryValue(value: String) {
    Text(
        value, fontFamily = Dossier.fonts.spaceGrotesk, fontWeight = FontWeight.Bold,
        fontSize = 22.sp, lineHeight = 25.sp, color = bentoInkForTile(),
        maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis,
    )
}

/* --------------------------------------------------------------------- News */

private data class BentoNewsDay(val key: String, val dow: String, val dayNum: String, val fullLabel: String, val isToday: Boolean)

private fun newsDayKey(time: Long): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(time))

private fun buildWeekStrip(offset: Int): List<BentoNewsDay> {
    val today = newsDayKey(System.currentTimeMillis())
    val cal = Calendar.getInstance(Locale.US).apply {
        firstDayOfWeek = Calendar.MONDAY
        set(Calendar.DAY_OF_WEEK, Calendar.MONDAY)
        add(Calendar.WEEK_OF_YEAR, offset)
    }
    val keyFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    val dowFmt = SimpleDateFormat("EEE", Locale.US)
    val numFmt = SimpleDateFormat("d", Locale.US)
    val fullFmt = SimpleDateFormat("EEE · MMM d", Locale.US)
    return (0 until 7).map {
        val time = cal.timeInMillis
        val key = keyFmt.format(Date(time))
        val day = BentoNewsDay(
            key = key,
            dow = dowFmt.format(Date(time)).uppercase(),
            dayNum = numFmt.format(Date(time)),
            fullLabel = fullFmt.format(Date(time)).uppercase(),
            isToday = key == today,
        )
        cal.add(Calendar.DAY_OF_YEAR, 1)
        day
    }
}

@Composable
fun BentoNewsScreen(
    viewModel: NewsViewModel,
    route: String,
) {
    val events by viewModel.events.collectAsState()
    val loading by viewModel.loading.collectAsState()
    val error by viewModel.error.collectAsState()
    val showingCache by viewModel.showingCache.collectAsState()
    val savedAt by viewModel.savedAt.collectAsState()
    val week by viewModel.weekOffset.collectAsState()
    val b = Dossier.bento
    var importance by remember { mutableStateOf("medium") }
    var country by remember { mutableStateOf("all") }
    val days = remember(week) { buildWeekStrip(week) }
    var selectedDayKey by remember(week) {
        mutableStateOf(days.firstOrNull { it.isToday }?.key ?: days.first().key)
    }
    var pickedEvent by remember { mutableStateOf<EconEvent?>(null) }
    var impSheet by remember { mutableStateOf(false) }
    var countrySheet by remember { mutableStateOf(false) }
    var workspaceSheet by remember { mutableStateOf(false) }

    val filtered = remember(events, importance, country) {
        events.filter { ev ->
            val impOk = when (importance) {
                "high" -> ev.importance >= 1
                "medium" -> ev.importance >= 0
                else -> true
            }
            val countryOk = country == "all" || ev.country.equals(country, ignoreCase = true) ||
                (country == "EU" && ev.country.equals("ERL", ignoreCase = true))
            impOk && countryOk
        }
    }
    val activeDay = days.firstOrNull { it.key == selectedDayKey } ?: days.first()
    val dayEvents = remember(filtered, activeDay) {
        filtered.filter { newsDayKey(it.time) == activeDay.key }.sortedBy { it.time }
    }
    LaunchedEffect(viewModel) {
        viewModel.refreshIfStale()
        while (true) { delay(60_000); viewModel.refreshIfStale() }
    }

    BentoPage {
        // 17_P6 Header
        BentoTitleRow("Weekly events", fontSize = 32.sp, right = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BentoCircleButton("refresh", { viewModel.load() }, size = 40.dp, variant = BentoCircleVariant.DEFAULT)
                BentoCircleButton("more", { workspaceSheet = true }, size = 40.dp, variant = BentoCircleVariant.DEFAULT)
            }
        })
        // 17_P6 Big Violet Week Card with 7 day pills
        BentoTileCard(wide = true, tone = BentoTone.VIOLET, art = "ab", pad = BentoPad.LARGE) {
            BentoMono("01 // WEEK", color = b.onViolet.copy(alpha = 0.7f))
            BentoValue(viewModel.rangeLabel(week), fontSize = 30.sp)
            val status = when {
                loading -> "syncing"
                showingCache -> "saved copy"
                error != null -> "unavailable"
                else -> "up to date"
            }
            val saved = if (showingCache && savedAt > 0L) " · saved ${SimpleDateFormat("MMM d HH:mm", Locale.US).format(Date(savedAt))}" else ""
            BentoHint("${filtered.size} events · ${viewModel.timeZoneLabel} · $status$saved")
            Spacer(Modifier.height(4.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                days.forEach { day ->
                    val selected = day.key == activeDay.key
                    Column(
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(16.dp))
                            .background(if (selected) b.accent else Color.Black.copy(alpha = 0.2f))
                            .clickable { selectedDayKey = day.key }
                            .padding(vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            day.dow,
                            fontFamily = Dossier.fonts.jetbrainsMono,
                            fontSize = 8.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (selected) b.onAccent else b.onViolet.copy(alpha = 0.72f),
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            day.dayNum,
                            fontFamily = Dossier.fonts.spaceGrotesk,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (selected) b.onAccent else b.onViolet,
                        )
                    }
                }
            }
        }
        // 17_P6 2 Filter Pills side-by-side
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            Row(
                Modifier
                    .weight(1.25f)
                    .clip(RoundedCornerShape(999.dp))
                    .background(b.surface)
                    .border(1.dp, b.hairline, RoundedCornerShape(999.dp))
                    .clickable { impSheet = true }
                    .padding(horizontal = 6.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                BentoGlyph("bell", size = 14.dp)
                BentoMono("IMP", color = b.inkDim)
                Text(
                    when (importance) {
                        "high" -> "HIGH"
                        "medium" -> "MEDIUM+"
                        else -> "ALL"
                    },
                    Modifier.weight(1f),
                    fontFamily = Dossier.fonts.inter,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp,
                    color = b.ink,
                    maxLines = 1,
                )
                BentoMono("${filtered.size}", color = b.accent)
                BentoGlyph("chevronDown", size = 13.dp, tint = b.inkDim)
            }
            Row(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(999.dp))
                    .background(b.surface)
                    .border(1.dp, b.hairline, RoundedCornerShape(999.dp))
                    .clickable { countrySheet = true }
                    .padding(horizontal = 6.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                BentoGlyph("globe", size = 14.dp)
                Text(
                    if (country == "all") "All countries" else country,
                    Modifier.weight(1f),
                    fontFamily = Dossier.fonts.inter,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp,
                    color = b.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                BentoGlyph("chevronDown", size = 13.dp, tint = b.inkDim)
            }
        }
        // 17_P6 Plum error card when calendar is unreachable
        if (error != null) {
            BentoTileCard(wide = true, tone = BentoTone.PLUM, art = "ab", pad = BentoPad.LARGE) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    BentoFlowerMark(size = 44.dp, color = b.rose, glyphIcon = "alert", glyphColor = b.onRose)
                    Column(Modifier.weight(1f)) {
                        BentoValue("Calendar unreachable", fontSize = 19.sp)
                        BentoHint(error.orEmpty())
                    }
                }
                // Stacked, full width: two half-width pills squeezed "This week"
                // down to "This w…" on any device with a larger font scale.
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    BentoPillButton("Retry", { viewModel.load() }, Modifier.fillMaxWidth(), BentoButtonVariant.ACTION, "refresh")
                    BentoPillButton("This week", { viewModel.followCalendar() }, Modifier.fillMaxWidth(), BentoButtonVariant.GHOST, "calendar")
                    // The notice tells the reader to open the calendar; this is
                    // that way out, in the phone's own browser.
                    val browser = LocalContext.current
                    Text(
                        "OPEN THE TRADINGVIEW CALENDAR ↗",
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(999.dp))
                            .clickable {
                                runCatching {
                                    browser.startActivity(
                                        android.content.Intent(
                                            android.content.Intent.ACTION_VIEW,
                                            Uri.parse("https://www.tradingview.com/economic-calendar/"),
                                        ),
                                    )
                                }
                            }
                            .padding(vertical = 10.dp),
                        color = bentoInkForTile().copy(alpha = 0.8f),
                        fontFamily = Dossier.fonts.jetbrainsMono,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 10.sp,
                        letterSpacing = 1.2.sp,
                    )
                }
            }
        }
        // 17_P6 Section Header 02 // DAY  [TODAY]
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BentoMono("02 // ${activeDay.fullLabel}", color = b.inkDim)
            if (activeDay.isToday) {
                Box(
                    Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(b.accent.copy(alpha = 0.16f))
                        .padding(horizontal = 9.dp, vertical = 4.dp),
                ) {
                    BentoMono("TODAY", color = b.accent)
                }
            }
            Spacer(Modifier.weight(1f))
            BentoMono("${dayEvents.size}", color = b.inkSoft)
        }
        // 17_P6 Event cards with 3 inset ACTUAL / FORECAST / PREVIOUS boxes
        if (loading && events.isEmpty()) {
            BentoTileCard(wide = true, pad = BentoPad.LARGE) {
                BentoLabel("Loading the week")
                BentoHint("Reading the phone's calendar cache…")
            }
        } else if (dayEvents.isEmpty()) {
            BentoEmptyState("No events on ${activeDay.fullLabel}", "Pick another day in the week strip or relax the impact filter.")
        } else {
            val timeFmt = SimpleDateFormat("HH:mm", Locale.US)
            val utcFmt = SimpleDateFormat("HH:mm", Locale.US).apply { timeZone = java.util.TimeZone.getTimeZone("UTC") }
            val tones = listOf(BentoTone.NAVY, BentoTone.TEAL, BentoTone.VIOLET, BentoTone.PLUM)
            dayEvents.forEachIndexed { idx, event ->
                val tone = if (event.importance >= 1) BentoTone.PLUM else tones[idx % tones.size]
                BentoTileCard(wide = true, tone = tone, art = "ab", pad = BentoPad.LARGE, onClick = { pickedEvent = event }) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            BentoValue(timeFmt.format(Date(event.time)), fontSize = 26.sp)
                            BentoMono("${utcFmt.format(Date(event.time))} UTC", color = bentoInkForTile().copy(alpha = 0.65f))
                        }
                        BentoSignalBars((event.importance + 2).coerceIn(1, 3), activeColor = if (event.importance >= 1) b.rose else b.accent)
                        Spacer(Modifier.width(10.dp))
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color.Black.copy(alpha = 0.25f))
                                .padding(horizontal = 10.dp, vertical = 5.dp),
                        ) {
                            BentoMono(event.country.uppercase(), color = bentoInkForTile())
                        }
                    }
                    Text(
                        event.title,
                        fontFamily = Dossier.fonts.spaceGrotesk,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        color = bentoInkForTile(),
                    )
                    if (event.period.isNotBlank() || event.unit.isNotBlank()) {
                        BentoHint(listOf(event.period, event.unit).filter { it.isNotBlank() }.joinToString(" · "))
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(
                            "ACTUAL" to event.actual,
                            "FORECAST" to event.forecast,
                            "PREVIOUS" to event.previous,
                        ).forEach { (lbl, v) ->
                            Column(
                                Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(Color.Black.copy(alpha = 0.24f))
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(3.dp),
                            ) {
                                BentoMono(lbl, color = bentoInkForTile().copy(alpha = 0.62f))
                                Text(
                                    v.ifBlank { "—" },
                                    fontFamily = Dossier.fonts.jetbrainsMono,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                    color = bentoInkForTile(),
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (impSheet) {
        BentoSheet("Impact filter", "Weekly events", { impSheet = false }) {
            listOf("all" to "All events", "medium" to "Medium+", "high" to "High impact only").forEach { (id, label) ->
                BentoListRow(onClick = { importance = id; impSheet = false }) {
                    Text(label, Modifier.weight(1f), fontFamily = Dossier.fonts.spaceGrotesk, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = b.ink)
                    if (importance == id) BentoGlyph("check", size = 18.dp, tint = b.accent)
                }
            }
        }
    }

    if (countrySheet) {
        BentoSheet("Country filter", "Weekly events", { countrySheet = false }) {
            listOf("all" to "All countries", "US" to "United States (US)", "EU" to "Euro Area (EU)", "GB" to "United Kingdom (GB)", "JP" to "Japan (JP)", "AU" to "Australia (AU)", "CA" to "Canada (CA)", "CN" to "China (CN)").forEach { (code, label) ->
                BentoListRow(onClick = { country = code; countrySheet = false }) {
                    Text(label, Modifier.weight(1f), fontFamily = Dossier.fonts.spaceGrotesk, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = b.ink)
                    if (country == code) BentoGlyph("check", size = 18.dp, tint = b.accent)
                }
            }
        }
    }

    pickedEvent?.let { event ->
        BentoSheet(event.title, "${event.country} · Impact ${event.importance}", { pickedEvent = null }) {
            BentoHint("${event.period} ${event.unit}".trim().ifBlank { "Scheduled macro release" })
            BentoGrid(columns = 3, gap = 8.dp) {
                cell { BentoTileCard(tone = BentoTone.LIME, pad = BentoPad.SMALL) { BentoLabel("Actual"); BentoValue(event.actual.ifBlank { "—" }, fontSize = 20.sp) } }
                cell { BentoTileCard(tone = BentoTone.VIOLET, pad = BentoPad.SMALL) { BentoLabel("Forecast"); BentoValue(event.forecast.ifBlank { "—" }, fontSize = 20.sp) } }
                cell { BentoTileCard(tone = BentoTone.NAVY, pad = BentoPad.SMALL) { BentoLabel("Previous"); BentoValue(event.previous.ifBlank { "—" }, fontSize = 20.sp) } }
            }
        }
    }

    if (workspaceSheet) {
        BentoSheet("Calendar tools", "Weekly Economic Pulse", { workspaceSheet = false }) {
            BentoCapabilityWorkspace("news")
        }
    }
}

/* ----------------------------------------------------------------- Sessions */

@Composable
fun BentoSessionsScreen() {
    var selectedSession by remember { mutableStateOf<Int?>(null) }
    var now by remember { mutableStateOf(Instant.now()) }
    var workspaceSheet by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000L)
            now = Instant.now()
        }
    }
    val view = remember(now) { MarketSessions.view(now, ZoneId.systemDefault()) }
    val b = Dossier.bento
    BentoPage {
        BentoTitleRow("Trading hours")
        BentoGrid {
            cell {
                BentoTileCard(tone = BentoTone.LIME, art = "abc", pad = BentoPad.LARGE) {
                    BentoLabel("Now")
                    BentoValue(view.clock, fontSize = 40.sp)
                    BentoHint(view.dateLabel)
                }
            }
            cell {
                BentoTileCard(tone = BentoTone.VIOLET, art = "b", pad = BentoPad.LARGE) {
                    BentoChip("● ${view.rows.firstOrNull { it.openNow }?.city?.uppercase() ?: "CLOSED"}", active = true, sm = true)
                    BentoValue(view.overlap.label, fontSize = 22.sp)
                    BentoHint(view.overlap.times)
                }
            }
        }
        BentoTileCard(wide = true, tone = BentoTone.VIOLET, art = "ab", pad = BentoPad.LARGE) {
            Box(Modifier.fillMaxWidth().height(270.dp), contentAlignment = Alignment.Center) {
                BentoClock(view.rows, view.clock, Modifier.size(252.dp), selectedSession) { selectedSession = it }
            }
        }
        BentoGrid {
            view.rows.forEachIndexed { idx, row ->
                cell {
                    // Keep each city's identity color stable as its open state changes.
                    val tone = when (row.id.lowercase()) {
                        "syd" -> BentoTone.NAVY
                        "tyo" -> BentoTone.PLUM
                        "ldn" -> BentoTone.TEAL
                        "nyc" -> BentoTone.ROSE
                        else -> listOf(BentoTone.NAVY, BentoTone.PLUM, BentoTone.TEAL, BentoTone.ROSE)[idx % 4]
                    }
                    // A tapped card brightens; it does not sprout an outline. The
                    // accent border `selected = true` drew read as a box on the
                    // tile, and the arc plus the hours row already carry the
                    // pairing, so the mark is this quiet wash alone.
                    val glow = androidx.compose.animation.core.animateFloatAsState(if (selectedSession == idx) .12f else 0f, label = "session card").value
                    BentoTileCard(tone = tone, art = "bc", pad = BentoPad.LARGE,
                        modifier = Modifier.drawWithContent {
                            drawContent()
                            if (glow > 0f) drawRoundRect(Color.White.copy(alpha = glow), cornerRadius = androidx.compose.ui.geometry.CornerRadius(28.dp.toPx()))
                        }, onClick = { selectedSession = idx }) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            BentoValue(row.city, fontSize = 19.sp)
                            BentoChip(if (row.openNow) "● Open" else "Closed", active = row.openNow, sm = true)
                        }
                        BentoHint("${row.opensAt} – ${row.closesAt}")
                        BentoMono(row.hint, color = if (row.openNow) b.accent else b.inkDim)
                    }
                }
            }
        }
        BentoHint(view.note)
    }

    if (workspaceSheet) {
        BentoSheet("Market sessions", "Trading hours", { workspaceSheet = false }) {
            BentoCapabilityWorkspace("sessions")
        }
    }
}

/* ---------------------------------------------------------------- Checklist */

/**
 * The six group voices and their marks, in the order the sheet grows. The
 * drawing names the last three "Style 04 · Rust", "Style 05 · Slate" and
 * "Style 06 · Olive": the 4th, 5th and 6th group you add arrive with their own
 * card colour, their own pale title and their own ornament instead of repeating
 * the first three. A 7th group starts the cycle again. Every colour is a palette
 * token, so Day / Dawn / Navy / Custom redraw the cards.
 */
private val CHECKLIST_TONES = listOf(
    BentoTone.TEAL, BentoTone.NAVY, BentoTone.PLUM,
    BentoTone.RUST, BentoTone.SLATE, BentoTone.OLIVE,
)
private val CHECKLIST_GLYPHS = listOf("markets", "analyze", "warn", "target", "journal", "ai")

/**
 * The plaque under a group's questions. It is mixed away from the card's own
 * ink — darker under a light ink, lighter under a dark one — so the question
 * text keeps the contrast the palette promised, in every theme.
 */
/**
 * The plaque a checklist row sits on: 26% black, as the artifact prints it.
 * A tint of the card would hide the group's ornament, and the ornament is the
 * only thing telling MARKET from SETUP from RISK at a glance.
 */
private fun checklistPlaque(@Suppress("UNUSED_PARAMETER") ink: Color): Color =
    Color.Black.copy(alpha = 0.26f)

@Composable
private fun ChecklistPill(text: String, modifier: Modifier = Modifier) {
    val b = Dossier.bento
    Box(
        modifier
            .clip(RoundedCornerShape(999.dp))
            .background(b.ink)
            .padding(horizontal = 20.dp, vertical = 12.dp),
    ) {
        Text(
            text,
            fontFamily = Dossier.fonts.inter,
            fontWeight = FontWeight.Bold,
            fontSize = 14.sp,
            color = b.page,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * One ornament per group, drawn as the sheet draws it: in the voice's pale
 * accent — the same hue as the group title — over a 300×210 canvas anchored to
 * the card's corner. `lime` is the palette action colour, which the structure
 * ornament uses for the mark it leaves.
 */
private fun DrawScope.checklistOrnament(index: Int, accent: Color, lime: Color) {
    // The web's ornament is a 300×210 viewBox. Keep that exact aspect ratio in
    // the phone canvas too, so the risk gauge and its needle share one geometry.
    val boxWidth = size.width * 0.74f
    val boxHeight = boxWidth * (210f / 300f)
    val sx = boxWidth / 300f
    val sy = boxHeight / 210f
    val unit = if (sx < sy) sx else sy
    fun point(x: Float, y: Float) = Offset(x * sx, y * sy)
    translate(left = size.width - boxWidth, top = 0f) {
        checklistOrnamentBody(index, accent, lime, ::point, sx, sy, unit)
    }
}

/** The six drawings, in the ornament's own 300×210 coordinates. */
private fun DrawScope.checklistOrnamentBody(
    index: Int,
    accent: Color,
    lime: Color,
    point: (Float, Float) -> Offset,
    sx: Float,
    sy: Float,
    unit: Float,
) {
    val soft = accent.copy(alpha = 0.45f)
    when (index % 6) {
        // 1 · candles
        0 -> {
            val wick = accent.copy(alpha = 0.30f)
            val bodyFill = accent.copy(alpha = 0.14f)
            listOf(
                floatArrayOf(170f, 60f, 160f), floatArrayOf(210f, 40f, 140f),
                floatArrayOf(250f, 24f, 114f), floatArrayOf(130f, 90f, 170f),
            ).forEach { bar -> drawLine(wick, point(bar[0], bar[1]), point(bar[0], bar[2]), strokeWidth = 2f * unit) }
            listOf(
                floatArrayOf(158f, 86f, 24f, 46f), floatArrayOf(198f, 64f, 24f, 54f),
                floatArrayOf(238f, 40f, 24f, 44f), floatArrayOf(118f, 110f, 24f, 34f),
            ).forEach { body ->
                val topLeft = point(body[0], body[1])
                val bodySize = Size(body[2] * sx, body[3] * sy)
                val corner = CornerRadius(6f * unit, 6f * unit)
                drawRoundRect(bodyFill, topLeft, bodySize, corner)
                drawRoundRect(wick, topLeft, bodySize, corner, style = Stroke(width = 2f * unit))
            }
        }
        // 2 · structure, the level it retests, and the lime mark it left
        1 -> {
            val path = Path().apply {
                moveTo(70f * sx, 160f * sy)
                lineTo(120f * sx, 110f * sy)
                lineTo(160f * sx, 138f * sy)
                lineTo(220f * sx, 66f * sy)
                lineTo(270f * sx, 96f * sy)
            }
            drawPath(path, soft, style = Stroke(width = 3.5f * unit, cap = StrokeCap.Round, join = StrokeJoin.Round))
            drawLine(
                accent.copy(alpha = 0.40f), point(160f, 138f), point(300f, 138f), strokeWidth = 2f * unit,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f * unit, 5f * unit)),
            )
            drawCircle(lime.copy(alpha = 0.75f), radius = 8f * unit, center = point(220f, 66f))
        }
        // 3 · the risk gauge
        2 -> {
            // Arc bounds are centered at (170, 180), so their top edge is y=90.
            // Using y=180 here put the entire dial below the card and left its
            // needle floating by itself.
            val dialTop = point(80f, 90f)
            val dialSize = Size(180f * sx, 180f * sy)
            val wire = Stroke(width = 16f * unit, cap = StrokeCap.Round)
            // Trace the full upper semicircle like the SVG; the active arc ends
            // at the same 118,106 point used by the web's gauge illustration.
            drawArc(accent.copy(alpha = 0.22f), 180f, 180f, false, dialTop, dialSize, style = wire)
            drawArc(accent.copy(alpha = 0.50f), 180f, 55f, false, dialTop, dialSize, style = wire)
            drawLine(accent.copy(alpha = 0.70f), point(170f, 180f), point(208f, 112f), strokeWidth = 4f * unit, cap = StrokeCap.Round)
            drawCircle(accent.copy(alpha = 0.75f), radius = 9f * unit, center = point(170f, 180f))
        }
        // 4 · targets
        3 -> {
            listOf(34f to 0.40f, 64f to 0.25f, 94f to 0.14f).forEach { ring ->
                drawCircle(
                    accent.copy(alpha = ring.second), radius = ring.first * unit, center = point(230f, 100f),
                    style = Stroke(width = 3f * unit),
                )
            }
            drawCircle(accent.copy(alpha = 0.70f), radius = 12f * unit, center = point(230f, 100f))
        }
        // 5 · notes, tilted like the sheet's three bars
        4 -> {
            rotate(degrees = -8f, pivot = point(200f, 100f)) {
                listOf(
                    floatArrayOf(110f, 40f, 170f, 30f),
                    floatArrayOf(150f, 84f, 130f, 30f),
                    floatArrayOf(90f, 128f, 150f, 30f),
                ).forEach { note ->
                    drawRoundRect(
                        color = accent.copy(alpha = 0.28f),
                        topLeft = point(note[0], note[1]),
                        size = Size(note[2] * sx, note[3] * sy),
                        cornerRadius = CornerRadius(15f * unit, 15f * unit),
                        style = Stroke(width = 3f * unit),
                    )
                }
            }
        }
        // 6 · waves
        else -> {
            listOf(70 to 0.30f, 110 to 0.20f, 150 to 0.12f).forEach { band ->
                val y = band.first.toFloat()
                val wave = Path().apply {
                    moveTo(60f * sx, y * sy)
                    var x = 60f
                    var up = true
                    while (x < 300f) {
                        val controlY = (if (up) y - 34f else y + 34f) * sy
                        quadraticBezierTo((x + 30f) * sx, controlY, (x + 60f) * sx, y * sy)
                        up = !up
                        x += 60f
                    }
                }
                drawPath(wave, accent.copy(alpha = band.second), style = Stroke(width = 3f * unit, cap = StrokeCap.Round))
            }
        }
    }
}
/** Candlestick + entry/TP/SL zones + bullseye badge artwork for Plan the trade. */
private fun DrawScope.checklistPlanArt(ink: Color, accent: Color) {
    val rose = Color(0xFFFF9BB9)
    val dark = Color(0xFF17151F)
    val violetFill = Color(0xFF4B2FA8)
    val left = size.width * .34f
    val right = size.width * .97f
    val width = (right - left).coerceAtLeast(1f)
    val top = size.height * .06f
    val height = size.height * .56f
    val entryY = top + height * .52f
    val tpTop = top + height * .14f
    val slBottom = top + height * .86f
    val zoneX = left + width * .42f
    val zoneW = (right - zoneX).coerceAtLeast(1f)

    for (col in 0..8) {
        for (row in 0..4) {
            val dx = left + width * (col / 8f)
            val dy = top + height * (row / 4f)
            drawCircle(ink.copy(alpha = 0.14f), 2.dp.toPx(), Offset(dx, dy))
        }
    }
    drawRoundRect(
        accent.copy(alpha = 0.14f),
        topLeft = Offset(zoneX, tpTop),
        size = Size(zoneW, (entryY - tpTop).coerceAtLeast(1f)),
        cornerRadius = CornerRadius(8.dp.toPx()),
    )
    drawRoundRect(
        rose.copy(alpha = 0.13f),
        topLeft = Offset(zoneX, entryY),
        size = Size(zoneW, (slBottom - entryY).coerceAtLeast(1f)),
        cornerRadius = CornerRadius(8.dp.toPx()),
    )
    val dash = PathEffect.dashPathEffect(floatArrayOf(12f, 12f), 0f)
    drawLine(accent, Offset(zoneX, tpTop), Offset(right - 22.dp.toPx(), tpTop), strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round, pathEffect = dash)
    drawLine(rose, Offset(zoneX, slBottom), Offset(right, slBottom), strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round, pathEffect = dash)
    drawLine(ink.copy(alpha = 0.52f), Offset(left, entryY), Offset(right, entryY), strokeWidth = 1.8.dp.toPx(), cap = StrokeCap.Round, pathEffect = dash)

    val candles = listOf(
        floatArrayOf(0.06f, 0f, 0.34f, 0.62f, 0.40f, 0.56f),
        floatArrayOf(0.14f, 1f, 0.42f, 0.72f, 0.48f, 0.64f),
        floatArrayOf(0.22f, 0f, 0.26f, 0.54f, 0.32f, 0.48f),
        floatArrayOf(0.30f, 1f, 0.38f, 0.68f, 0.45f, 0.62f),
        floatArrayOf(0.52f, 1f, 0.34f, 0.60f, 0.40f, 0.54f),
        floatArrayOf(0.64f, 1f, 0.26f, 0.52f, 0.32f, 0.46f),
        floatArrayOf(0.76f, 0f, 0.30f, 0.56f, 0.36f, 0.48f),
        floatArrayOf(0.88f, 1f, 0.16f, 0.42f, 0.22f, 0.36f),
    )
    val bodyW = 7.dp.toPx()
    candles.forEach { spec ->
        val cx = left + width * spec[0]
        val cColor = if (spec[1] > 0.5f) accent else rose
        val w0 = top + height * spec[2]
        val w1 = top + height * spec[3]
        val b0 = top + height * spec[4]
        val b1 = top + height * spec[5]
        drawLine(cColor, Offset(cx, w0), Offset(cx, w1), strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round)
        drawRoundRect(
            cColor,
            topLeft = Offset(cx - bodyW / 2f, b0),
            size = Size(bodyW, (b1 - b0).coerceAtLeast(3.dp.toPx())),
            cornerRadius = CornerRadius(2.5.dp.toPx()),
        )
    }
    val entryCenter = Offset(zoneX, entryY)
    drawCircle(ink.copy(alpha = 0.16f), 10.dp.toPx(), entryCenter)
    drawCircle(violetFill, 5.5.dp.toPx(), entryCenter)
    drawCircle(ink, 5.5.dp.toPx(), entryCenter, style = Stroke(width = 2.2.dp.toPx()))

    val badgeCenter = Offset(right - 14.dp.toPx(), tpTop + 2.dp.toPx())
    drawCircle(accent, 14.dp.toPx(), badgeCenter)
    drawCircle(dark, 7.5.dp.toPx(), badgeCenter, style = Stroke(width = 1.8.dp.toPx()))
    drawCircle(dark, 2.8.dp.toPx(), badgeCenter)
}

@Composable
private fun ChecklistPlanActionButton(
    text: String,
    glyph: String,
    ground: Color,
    ink: Color,
    badgeBg: Color,
    badgeInk: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    dashedBorder: Color? = null,
    enabled: Boolean = true,
) {
    val shape = RoundedCornerShape(22.dp)
    Box(
        modifier
            .heightIn(min = 62.dp)
            .clip(shape)
            .background(ground)
            .let { base -> if (dashedBorder != null) base.border(1.5.dp, dashedBorder, shape) else base }
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(badgeBg),
                contentAlignment = Alignment.Center,
            ) {
                BentoGlyph(glyph, size = 18.dp, tint = badgeInk.copy(alpha = if (enabled) 1f else 0.45f), decorated = false)
            }
            Text(
                text,
                fontFamily = Dossier.fonts.spaceGrotesk,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp,
                letterSpacing = (-0.4).sp,
                color = ink.copy(alpha = if (enabled) 1f else 0.45f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun BentoChecklistScreen(viewModel: ChecklistViewModel) {
    val state by viewModel.sheet.collectAsState()
    val pairFallback = TRACKED_PAIRS.firstOrNull()?.pair.orEmpty()
    val view = remember(state, pairFallback) { PreTradeChecklist.view(state, pairFallback) }
    val b = Dossier.bento
    var editorOpen by remember { mutableStateOf(false) }
    var metaSheet by remember { mutableStateOf(false) }
    var workspaceSheet by remember { mutableStateOf(false) }

    BentoPage {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                BentoLabel("Trading journal")
                Text(
                    "Checklist",
                    fontFamily = Dossier.fonts.spaceGrotesk,
                    fontWeight = FontWeight.Bold,
                    fontSize = 34.sp,
                    letterSpacing = (-1.5).sp,
                    color = b.ink,
                )
            }
            Box(
                Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(b.accent)
                    .padding(horizontal = 13.dp, vertical = 8.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    Box(Modifier.size(7.dp).clip(CircleShape).background(b.onAccent))
                    BentoMono("LIVE", color = b.onAccent)
                }
            }
        }

        BentoTileCard(
            Modifier.fillMaxWidth().heightIn(min = 290.dp),
            tone = BentoTone.LIME,
            gradient = true,
            radius = 34.dp,
            pad = BentoPad.LARGE,
        ) {
            Column(
                Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                BentoLabel("Your score")
                BentoChecklistRing(
                    view.done,
                    view.total,
                    Modifier.size(128.dp),
                    color = b.onAccent,
                    trackColor = b.onAccent.copy(alpha = 0.22f),
                    segmented = true,
                )
                Text(
                    if (view.ready) "Ready to enter" else "Finish your pre-trade checks",
                    fontFamily = Dossier.fonts.inter,
                    fontSize = 14.sp,
                    color = b.onAccent.copy(alpha = 0.78f),
                )
            }
        }

        BentoTileCard(
            Modifier.fillMaxWidth().heightIn(min = 270.dp),
            tone = BentoTone.VIOLET,
            gradient = true,
            radius = 34.dp,
            pad = BentoPad.LARGE,
            ornament = { checklistPlanArt(b.onViolet, b.accent) },
        ) {
            val planInk = b.onViolet
            val planTitle = state.setup.trim().ifBlank { "Plan the trade" }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    planTitle,
                    fontFamily = Dossier.fonts.spaceGrotesk,
                    fontWeight = FontWeight.Bold,
                    fontSize = 30.sp,
                    letterSpacing = (-1.1).sp,
                    color = planInk,
                )
                Box(
                    Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xFFDDD3FF))
                        .clickable { metaSheet = true },
                    contentAlignment = Alignment.Center,
                ) {
                    BentoGlyph("pencil", size = 18.dp, tint = Color(0xFF17151F), decorated = false)
                }
            }
            Spacer(Modifier.height(22.dp))
            ChecklistPlanActionButton(
                text = "Edit plan",
                glyph = "sliders",
                ground = b.accent,
                ink = b.onAccent,
                badgeBg = Color(0xFF17151F),
                badgeInk = b.accent,
                onClick = { editorOpen = true },
                modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ChecklistPlanActionButton(
                    text = "Reset checks",
                    glyph = "refresh",
                    ground = Color(0xFFFFFDF9),
                    ink = Color(0xFF17151F),
                    badgeBg = Color(0xFFDDD3FF),
                    badgeInk = Color(0xFF17151F),
                    onClick = { viewModel.reset() },
                    modifier = Modifier.weight(1f),
                )
                ChecklistPlanActionButton(
                    text = "Restore defaults",
                    glyph = "menu",
                    ground = Color.White.copy(alpha = 0.06f),
                    ink = Color(0xFFEBE4FF),
                    badgeBg = Color.White.copy(alpha = 0.14f),
                    badgeInk = Color(0xFFDDD3FF),
                    onClick = { viewModel.restoreDefaults() },
                    modifier = Modifier.weight(1f),
                    dashedBorder = Color.White.copy(alpha = 0.34f),
                    enabled = !view.isDefault,
                )
            }
        }

        view.groups.forEachIndexed { index, group ->
            val tone = CHECKLIST_TONES[index % CHECKLIST_TONES.size]
            val ink = bentoToneInk(tone)
            val title = bentoToneTitle(tone)
            BentoTileCard(
                Modifier.fillMaxWidth(),
                tone = tone,
                gradient = true,
                radius = 34.dp,
                pad = BentoPad.LARGE,
                ornament = { checklistOrnament(index, title, b.accent) },
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    BentoGlyph(
                        CHECKLIST_GLYPHS[index % CHECKLIST_GLYPHS.size],
                        size = 31.dp,
                        tint = ink,
                        // A shadow under the glyph, never black ink on it: the
                        // artifact prints the flower at 32% black and the
                        // pictogram in the card's own ink.
                        flower = Color.Black.copy(alpha = 0.32f),
                        flowerInk = ink,
                    )
                    Text(
                        group.title.uppercase(Locale.ROOT),
                        Modifier.weight(1f),
                        fontFamily = if (group.title.any { it in '\u0600'..'\u06ff' }) Dossier.fonts.vazirmatn else Dossier.fonts.jetbrainsMono,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = if (group.title.any { it in '\u0600'..'\u06ff' }) 15.sp else 10.5.sp,
                        letterSpacing = if (group.title.any { it in '\u0600'..'\u06ff' }) 0.sp else 2.6.sp,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Left,
                        color = title,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    BentoMono("${group.done} / ${group.items.size}", color = ink)
                }
                if (group.items.isEmpty()) {
                    BentoHint("No questions in this group yet")
                }
                group.items.forEach { item ->
                    BentoCheckRow(
                        checked = item.id in group.checked,
                        text = item.label,
                        onToggle = { viewModel.toggle(item.id) },
                        ringColor = b.accent,
                        plaque = checklistPlaque(ink),
                        strike = false,
                        box = 28.dp,
                    )
                }
            }
        }

        Box(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(999.dp))
                .background(if (view.remaining == 0) b.accent else b.surface)
                .border(1.dp, b.hairline, RoundedCornerShape(999.dp))
                .padding(vertical = 15.dp),
            contentAlignment = Alignment.Center,
        ) {
            BentoMono(
                if (view.remaining == 0) "READY TO ENTER" else "${view.remaining} LEFT TO CHECK",
                color = if (view.remaining == 0) b.onAccent else b.inkSoft,
            )
        }
    }

    if (metaSheet) {
        var setupDraft by remember { mutableStateOf(state.setup.trim().ifBlank { "Plan the trade" }) }
        BentoSheet("Plan the trade", "Checklist", { metaSheet = false }) {
            BentoTileCard(wide = true, pad = BentoPad.NORMAL) {
                BentoInput(setupDraft, { setupDraft = it.take(80) }, "Plan title", placeholder = "Plan the trade")
            }
            BentoPillButton("Save title", {
                viewModel.setPlan(view.pair, setupDraft.trim().ifBlank { "Plan the trade" }, view.timeframe)
                metaSheet = false
            }, Modifier.fillMaxWidth(), BentoButtonVariant.ACTION, "check")
        }
    }

    if (editorOpen) {
        // Draft the complete sheet locally: cancelling does not partially edit it.
        var groups by remember { mutableStateOf(state.groups) }
        var items by remember { mutableStateOf(state.items) }
        var drafts by remember { mutableStateOf(emptyMap<String, String>()) }
        var newGroup by remember { mutableStateOf("") }
        BentoSheet("The questions", "Checklist editor", { editorOpen = false }) {
            BentoHint("Organise the checks you want to answer before entering a trade.")
            groups.forEachIndexed { index, group ->
                key(group.id) {
                    BentoTileCard(wide = true, pad = BentoPad.NORMAL) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            BentoGlyph(CHECKLIST_GLYPHS[index % CHECKLIST_GLYPHS.size], size = 22.dp, tint = b.accent, decorated = false)
                            BentoLabel("Group ${index + 1}")
                        }
                        BentoInput(group.title, { title -> groups = groups.map { if (it.id == group.id) it.copy(title = title.take(PreTradeChecklist.MAX_LABEL)) else it } },
                            "Group name", icon = "folder", compact = true)
                        items.filter { it.group == group.id }.forEachIndexed { questionIndex, item ->
                            key(item.id) {
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    BentoInput(item.label, { text -> items = items.map { if (it.id == item.id) it.copy(label = text.take(PreTradeChecklist.MAX_LABEL)) else it } },
                                        "Question ${questionIndex + 1}", modifier = Modifier.weight(1f), icon = "check", compact = true)
                                    BentoCircleButton("trash", { items = items.filterNot { it.id == item.id } }, size = 38.dp, variant = BentoCircleVariant.PLAIN)
                                }
                            }
                        }
                        val draft = drafts[group.id].orEmpty()
                        BentoInput(draft, { drafts = drafts + (group.id to it.take(PreTradeChecklist.MAX_LABEL)) },
                            "New question", icon = "plus", compact = true, trailing = {
                                BentoInlineAdd("Add", {
                                    items = items + ChecklistItem(ChecklistState.newItemId(items), draft.trim(), group.id)
                                    drafts = drafts + (group.id to "")
                                }, enabled = draft.isNotBlank() && items.size < PreTradeChecklist.MAX_ITEMS)
                            })
                        BentoPillButton("Remove group", {
                            groups = groups.filterNot { it.id == group.id }
                            items = items.filterNot { it.group == group.id }
                        }, Modifier.fillMaxWidth(), BentoButtonVariant.QUIET, "trash")
                    }
                }
            }
            BentoInput(newGroup, { newGroup = it.take(PreTradeChecklist.MAX_LABEL) }, "New group", icon = "folder", compact = true, trailing = {
                BentoInlineAdd("Add group", {
                    groups = groups + ChecklistCategory("g${System.nanoTime().toString(36)}", newGroup.trim())
                    newGroup = ""
                }, enabled = newGroup.isNotBlank() && groups.size < PreTradeChecklist.MAX_GROUPS)
            })
            BentoPillButton("Save list", {
                viewModel.replaceSheet(groups, items)
                editorOpen = false
            }, Modifier.fillMaxWidth(), BentoButtonVariant.ACTION, "check",
                enabled = groups.all { it.title.isNotBlank() } && items.all { it.label.isNotBlank() })
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BentoPillButton("Restore defaults", {
                    viewModel.restoreDefaults()
                    editorOpen = false
                }, Modifier.weight(1f), BentoButtonVariant.GHOST, "refresh")
                BentoPillButton("More tools", {
                    editorOpen = false
                    workspaceSheet = true
                }, Modifier.weight(1f), BentoButtonVariant.QUIET, "sliders")
            }
        }
    }

    if (workspaceSheet) {
        BentoSheet("Checklist tools", "Pre-trade checklist", { workspaceSheet = false }) {
            BentoCapabilityWorkspace("checklist")
        }
    }
}

/* ----------------------------------------------------------------------- AI */

@Composable
private fun BentoAiMessageBubble(message: AiMessageEntity) {
    val b = Dossier.bento
    AnimatedVisibility(
        visible = true,
        enter = fadeIn(tween(280)) + slideInVertically(tween(280)) { it / 12 },
    ) {
        if (message.role == "user") {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                Box(
                    Modifier
                        .widthIn(max = 310.dp)
                        .clip(RoundedCornerShape(22.dp, 22.dp, 8.dp, 22.dp))
                        .background(b.violetSoft)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                ) {
                    Text(message.content, fontFamily = Dossier.fonts.inter, fontSize = 14.sp, lineHeight = 20.sp, color = b.violetSoftInk,
                        style = androidx.compose.ui.text.TextStyle(textDirection = androidx.compose.ui.text.style.TextDirection.Content))
                }
            }
        } else {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    BentoAppIcon(size = 28.dp)
                    Spacer(Modifier.width(8.dp))
                    Text("Yildirim AI", fontFamily = Dossier.fonts.spaceGrotesk, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = b.ink)
                    Spacer(Modifier.weight(1f))
                    BentoMono(message.time.takeLast(5), color = b.inkDim)
                }
                BentoAiAnswerTile { MarkdownContent(message.content) }
            }
        }
    }
}

@Composable
private fun BentoAiProposalCard(proposal: AlertProposal, viewModel: AiViewModel) {
    BentoTileCard(wide = true, tone = BentoTone.NAVY, art = "bc", pad = BentoPad.LARGE) {
        BentoLabel("Proposed alert")
        BentoValue("${proposal.pair} @ ${proposal.level}", fontSize = 20.sp)
        BentoHint(proposal.note)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BentoPillButton("Save", { viewModel.saveProposal(proposal.id) }, Modifier.weight(1f), BentoButtonVariant.ACTION, "check")
            BentoPillButton("Discard", { viewModel.discardProposal(proposal.id) }, Modifier.weight(1f), BentoButtonVariant.QUIET, "close")
        }
    }
}

@Composable
fun BentoAiScreen(
    viewModel: AiViewModel,
    onNavigate: (String) -> Unit,
) {
    val skills by viewModel.skills.collectAsState()
    val activeSkillId by viewModel.skillId.collectAsState()
    val thread by viewModel.thread.collectAsState()
    val stream by viewModel.stream.collectAsState()
    val proposals by viewModel.proposals.collectAsState()
    val notice by viewModel.notice.collectAsState()
    val aiSettings by viewModel.settings.collectAsState()
    val b = Dossier.bento
    val activeSkill = skills.firstOrNull { it.id == activeSkillId }
    val activeKey = aiSettings.activeKeyOrNull
    val activeProviderId = aiSettings.activeProvider.ifBlank { "demo" }
    val activeCatalog = remember(activeProviderId) { providerById(activeProviderId) }
    // The credential in use decides the model: a second key may well be a
    // different model on the same provider.
    val activeModelId = (activeKey?.model?.takeIf { it.isNotBlank() }
        ?: aiSettings.primaryKey(activeProviderId)?.model).orEmpty().trim()
        .ifBlank { activeCatalog?.defaultModel.orEmpty() }
    // With more than one key the header names the one answering, so "OpenAI" is
    // never ambiguous about whose quota was spent.
    val activeKeyName = activeKey?.name?.takeIf { aiSettings.keysFor(activeProviderId).size > 1 }
    val modelLabel = listOfNotNull(
        activeKeyName,
        bentoAiModelLabel(activeModelId, activeCatalog?.name ?: "Choose model").takeIf { activeKeyName == null || it != activeCatalog?.name },
    ).joinToString(" · ").ifBlank { activeCatalog?.name ?: "Choose model" }
    val replyTarget = bentoAiReplyTarget(activeProviderId, activeModelId, activeCatalog?.name ?: "AI")
    val visibleMessages = remember(thread) { thread.filterNot { it.role.equals("tool", ignoreCase = true) } }
    val listState = rememberLazyListState()
    var prompt by remember { mutableStateOf("") }
    val context = LocalContext.current
    val focusView = LocalView.current
    val attachScope = rememberCoroutineScope()
    var attachments by remember { mutableStateOf(listOf<com.pricealert.dossier.data.ai.AiAttachment>()) }
    var attachmentError by remember { mutableStateOf<String?>(null) }
    // Images are staged into the request only when the active model can see them —
    // tell the user plainly otherwise, and keep the draft untouched.
    val canSeeImages = activeCatalog?.let { catalog ->
        com.pricealert.dossier.data.ai.modelSupportsVision(catalog, activeModelId)
    } == true

    fun stageUris(uris: List<Uri>) {
        attachScope.launch {
            for (uri in uris) {
                if (attachments.size >= com.pricealert.dossier.data.ai.AiAttachments.MAX_ATTACHMENTS) {
                    attachmentError = "At most ${com.pricealert.dossier.data.ai.AiAttachments.MAX_ATTACHMENTS} attachments per message"
                    break
                }
                runCatching { com.pricealert.dossier.data.ai.AiAttachments.read(context, uri) }
                    .onSuccess { staged -> attachments = attachments + staged }
                    .onFailure { error -> attachmentError = error.message ?: "That attachment could not be read" }
            }
        }
    }

    val pickFiles = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        stageUris(uris)
    }

    // Direct paste of an image/file into the composer, straight from the keyboard's
    // commit-content channel (Gboard "Paste" on an image). Plain text pastes flow
    // to the field as usual; only URIs we can stage are consumed.
    DisposableEffect(focusView) {
        val resolver = context.contentResolver
        val listener = androidx.core.view.OnReceiveContentListener { _, payload ->
            val clip = payload.clip
            val items = (0 until clip.itemCount).mapNotNull { clip.getItemAt(it) }
            val withUris = items.filter { it.uri != null }
            if (withUris.isEmpty()) return@OnReceiveContentListener payload
            val stageable = withUris.filter { item ->
                val mime = runCatching { resolver.getType(item.uri) }.getOrNull()?.lowercase().orEmpty()
                val ext = item.uri.toString().substringAfterLast('.', "").lowercase()
                mime.startsWith("image/") || mime.startsWith("text/") ||
                    mime in setOf("application/json", "application/xml", "application/csv",
                        "application/x-yaml", "application/yaml", "application/octet-stream") ||
                    ext in setOf("txt", "md", "markdown", "csv", "tsv", "json", "xml", "yml", "yaml",
                        "log", "kt", "kts", "java", "js", "ts", "py", "pine", "png", "jpg", "jpeg", "webp", "gif")
            }
            if (stageable.isEmpty()) return@OnReceiveContentListener payload
            stageUris(stageable.map { it.uri })
            null // consume the staged portion
        }
        val mimeTypes = arrayOf("image/*", "text/*", "application/octet-stream", "application/json", "application/xml")
        androidx.core.view.ViewCompat.setOnReceiveContentListener(focusView, mimeTypes, listener)
        onDispose {
            androidx.core.view.ViewCompat.setOnReceiveContentListener(focusView, mimeTypes, null)
        }
    }

    fun onSendStaged() {
        val staged = attachments
        val hasImages = staged.any { it.kind == com.pricealert.dossier.data.ai.AiAttachment.KIND_IMAGE }
        if (hasImages && !canSeeImages) {
            attachmentError = "مدل «${activeCatalog?.name ?: activeProviderId} · $modelLabel» تصویر نمی‌بیند — یک مدل دارای بینایی (vision) در تنظیمات → AI فعال کنید، یا فقط متن/فایل متنی بفرستید."
            return
        }
        val hasPdf = staged.any { it.kind == com.pricealert.dossier.data.ai.AiAttachment.KIND_PDF }
        if (hasPdf && activeCatalog?.let { com.pricealert.dossier.data.ai.modelSupportsPdf(it) } != true) {
            attachmentError = "ارائه‌دهنده «${activeCatalog?.name ?: activeProviderId}» فایل PDF نمی‌پذیرد — متن/فایل متنی بفرستید یا Claude / Gemini را فعال کنید."
            return
        }
        if ((prompt.isNotBlank() || staged.isNotEmpty()) && !stream.sending) {
            viewModel.sendWith(prompt, staged)
            prompt = ""
            attachments = emptyList()
        }
    }

    LaunchedEffect(attachmentError) {
        if (attachmentError != null) {
            kotlinx.coroutines.delay(6_000)
            attachmentError = null
        }
    }

    val turnPhase = aiTurnPhase(stream)
    val showTurnError = stream.error != null
    val showWelcome = visibleMessages.isEmpty() && turnPhase == null && !showTurnError && proposals.isEmpty()
    // The ai-deck LazyColumn item is always composed (a zero-height AnimatedVisibility
    // at rest) so its exit animation can play — it always counts as one item.
    val feedItems = visibleMessages.size + proposals.size + 1 + (if (showTurnError) 1 else 0) + (if (showWelcome) 1 else 0)

    LaunchedEffect(Unit) { viewModel.bindThread() }
    LaunchedEffect(activeSkillId) {
        if (feedItems > 0) listState.scrollToItem(0)
    }
    LaunchedEffect(visibleMessages.size, visibleMessages.lastOrNull()?.id, stream.sending, stream.text, stream.error, proposals.size, showWelcome) {
        if (feedItems > 0 && listState.firstVisibleItemIndex == 0) listState.scrollToItem(0)
    }

    Column(
        Modifier.fillMaxSize().navigationBarsPadding().padding(horizontal = 18.dp).padding(bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        BentoTitleRow("Ask the market", right = {
            BentoCircleButton("sliders", { onNavigate("settings/ai") }, size = 40.dp, variant = BentoCircleVariant.DEFAULT)
        })
        if (notice != null) {
            BentoTileCard(wide = true, tone = BentoTone.LIME, pad = BentoPad.SMALL, onClick = { viewModel.clearNotice() }) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    BentoHint(notice.orEmpty())
                    Spacer(Modifier.weight(1f))
                    BentoGlyph("close", size = 16.dp, tint = b.onAccent, decorated = false, plain = true)
                }
            }
        }
        if (attachmentError != null) {
            BentoTileCard(wide = true, tone = BentoTone.SURFACE, pad = BentoPad.SMALL, onClick = { attachmentError = null }) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    BentoGlyph("close", size = 16.dp, tint = b.rose, decorated = false, plain = true)
                    Spacer(Modifier.width(8.dp))
                    BentoHint(attachmentError.orEmpty())
                }
            }
        }
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth()
                .clip(RoundedCornerShape(26.dp))
                .background(b.surface)
                .border(1.dp, b.hairline, RoundedCornerShape(26.dp)),
            state = listState,
            reverseLayout = true,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (showTurnError) item(key = "ai-error") {
                BentoTileCard(wide = true, tone = BentoTone.SURFACE, pad = BentoPad.LARGE) {
                    BentoMono("Could not complete", color = b.rose)
                    BentoHint(stream.error.orEmpty())
                }
            }
            // The AI-motion deck: compact, one card per phase, the newest covers
            // the previous one, and the whole deck unmounts when the turn ends.
            item(key = "ai-deck") {
                androidx.compose.animation.AnimatedVisibility(
                    visible = turnPhase != null,
                    enter = expandVertically(tween(280)) + fadeIn(tween(280)),
                    exit = shrinkVertically(tween(340)) + fadeOut(tween(340)),
                ) {
                    key(stream.turnId) { AiPhaseDeck(turnPhase ?: AiTurnPhase.THINKING, stream) }
                }
            }
            items(proposals.asReversed(), key = { "ai-proposal-${it.id}" }) { proposal ->
                BentoAiProposalCard(proposal, viewModel)
            }
            items(visibleMessages.asReversed(), key = { "ai-message-${it.id}" }) { message ->
                BentoAiMessageBubble(message)
            }
            if (showWelcome) item(key = "ai-welcome") {
                BentoTileCard(wide = true, tone = BentoTone.VIOLET, art = "ab", pad = BentoPad.LARGE) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        BentoAppIcon(size = 44.dp)
                        Column {
                            BentoValue("Yildirim AI", fontSize = 22.sp)
                            BentoHint("Ask for your daily brief, live alerts, or strategy edge.")
                        }
                    }
                    BentoScrollRow {
                        listOf("Daily brief", "Order blocks · BTC 15m", "Macro news", "What is my edge?").forEach { suggestion ->
                            BentoChip(suggestion, sm = true, onClick = { prompt = suggestion })
                        }
                    }
                }
            }
        }
        BentoChatComposer(
            value = prompt,
            onValueChange = { prompt = it },
            skillName = activeSkill?.name ?: "Choose a skill",
            skillTagline = activeSkill?.tagline ?: "Select a skill to start a conversation.",
            modelLabel = modelLabel,
            placeholder = "Reply to $replyTarget…",
            onAdd = { pickFiles.launch(arrayOf("*/*")) },
            onChooseModel = { onNavigate("settings/ai") },
            onSend = ::onSendStaged,
            sending = stream.sending,
            enabled = activeSkill != null,
            attachments = attachments,
            onRemoveAttachment = { index -> attachments = attachments.toMutableList().also { it.removeAt(index) } },
            skillOptions = remember(skills) { skills.map { BentoSkillOption(it.id, it.name, it.tagline) } },
            activeSkillId = activeSkillId,
            onSelectSkill = { viewModel.selectSkill(it) },
        )
    }
}

internal fun bentoAiModelLabel(modelId: String, fallback: String): String = when (modelId.trim().lowercase(Locale.US)) {
    "dossier-demo" -> "Dossier Demo"
    "claude-sonnet-4-5" -> "Claude Sonnet 4.5"
    "claude-haiku-4-5" -> "Claude Haiku 4.5"
    "claude-opus-4-1" -> "Claude Opus 4.1"
    else -> modelId.trim().ifBlank { fallback }
}

internal fun bentoAiReplyTarget(providerId: String, modelId: String, fallback: String): String =
    if (providerId == "anthropic" || modelId.startsWith("claude-", ignoreCase = true)) "Claude" else fallback

/* --------------------------------------------------------------- Indicators */

@Composable
fun BentoIndicatorsScreen(
    viewModel: IndicatorsViewModel,
    marketsViewModel: MarketsViewModel,
    route: String,
    onNavigate: (String) -> Unit,
) {
    val primaryChart by marketsViewModel.chartState.collectAsState()
    val feeds by marketsViewModel.paneFeeds.collectAsState()
    val paneIndex = bentoRouteParts(route).let { parts ->
        val at = parts.indexOf("pane")
        if (at < 0) 0 else parts.getOrNull(at + 1)?.toIntOrNull()?.takeIf { it in 0..8 } ?: 0
    }
    val chart = if (paneIndex == 0) primaryChart else feeds.getOrNull(paneIndex - 1)?.state?.collectAsState()?.value
    val library by viewModel.library.collectAsState()
    val attached by viewModel.attached.collectAsState()
    val runtimes by viewModel.runtimes.collectAsState()
    val status by viewModel.status.collectAsState()
    val b = Dossier.bento
    var tab by remember { mutableStateOf("chart") }
    var term by remember { mutableStateOf("") }
    var settingsOpen by remember { mutableStateOf(bentoRouteParts(route).contains("settings")) }
    var settingsId by remember { mutableStateOf<String?>(null) }
    var codeTarget by remember { mutableStateOf<ChartIndicatorEntity?>(null) }
    var codeDraft by remember { mutableStateOf("") }
    var newName by remember { mutableStateOf("") }
    var newCode by remember { mutableStateOf("") }
    var workspaceSheet by remember { mutableStateOf(false) }

    LaunchedEffect(chart?.symbol, chart?.interval, chart?.candles, paneIndex) {
        viewModel.bindChart(chart?.symbol.orEmpty(), chart?.interval.orEmpty(), paneIndex)
        viewModel.setCandles(chart?.candles.orEmpty())
    }

    BentoPage {
        // 08_I1 / 09_I2 Top Bar
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            if (settingsOpen) {
                BentoChip("< INDICATORS", onClick = { settingsOpen = false })
                BentoMono("SETTINGS", color = b.inkDim)
            } else {
                BentoChip("× CLOSE", onClick = { onNavigate("markets") })
                BentoMono("PINE PLATFORM", color = b.rose)
            }
        }
        BentoTitleRow(if (settingsOpen) "Study settings" else "Indicators", fontSize = 34.sp, right = {
            BentoCircleButton("more", { workspaceSheet = true }, size = 38.dp, variant = BentoCircleVariant.DEFAULT)
        })
        if (!settingsOpen) {
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                BentoMono("${chart?.symbol.orEmpty().ifBlank { "No chart" }} · ${chart?.interval.orEmpty()} · Pane ${paneIndex + 1} · ", color = b.inkDim)
                BentoMono("${attached.size} on chart", color = b.accent)
            }
        }
        if (status.isNotBlank()) BentoHint(status)
        if (!settingsOpen) {
            BentoSegment(
                listOf(
                    BentoSegmentItem("chart", "On chart · ${attached.size}"),
                    BentoSegmentItem("library", "Library · ${library.size}"),
                    BentoSegmentItem("add", "Add"),
                ),
                tab,
                { tab = it },
            )
            if (tab != "add") {
                BentoSearchField(term, { term = it }, "Search indicators")
            }
            if (tab == "library") {
                val shown = library.filter { it.name.contains(term, ignoreCase = true) }
                if (shown.isEmpty()) BentoEmptyState("No studies found", "The phone's built-in Pine library is empty until it is seeded.")
                shown.forEachIndexed { index, script ->
                    BentoTileCard(
                        wide = true,
                        tone = listOf(BentoTone.VIOLET, BentoTone.TEAL, BentoTone.NAVY)[index % 3],
                        art = "bc",
                        pad = BentoPad.LARGE,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            BentoFlowerMark(size = 46.dp, color = b.accent, glyphIcon = "code", glyphColor = b.onAccent)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                BentoValue(script.name, fontSize = 19.sp)
                                BentoHint("v${script.version} · Pine platform")
                            }
                            BentoCircleButton("plus", { viewModel.attach(script); tab = "chart" }, size = 40.dp, variant = BentoCircleVariant.ACCENT)
                        }
                    }
                }
            } else if (tab == "add") {
                BentoTileCard(wide = true, pad = BentoPad.LARGE) {
                    BentoLabel("Add Pine script")
                    BentoInput(newName, { newName = it }, "Study title", placeholder = "My custom study")
                    BentoTextArea(newCode, { newCode = it }, "Pine source", placeholder = "//@version=6\nindicator(\"Study\", overlay=true)")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        BentoPillButton("Attach to chart", {
                            if (newCode.isNotBlank()) {
                                viewModel.attachCode(newName.ifBlank { "Custom study" }, newCode, saveToLibrary = true)
                                newName = ""
                                newCode = ""
                                tab = "chart"
                            }
                        }, Modifier.weight(1f), BentoButtonVariant.ACTION, "plus")
                        BentoPillButton("Import file", { workspaceSheet = true }, Modifier.weight(1f), BentoButtonVariant.GHOST, "code")
                    }
                }
            } else {
                val shown = attached.filter { it.title.contains(term, ignoreCase = true) }
                if (shown.isEmpty()) BentoEmptyState("No studies on chart", "Attach one from the library to draw it on the live chart.")
                shown.forEachIndexed { index, item ->
                    val cardTone = listOf(BentoTone.VIOLET, BentoTone.TEAL, BentoTone.NAVY)[index % 3]
                    val flowerCol = if (index % 3 == 0) b.accent else b.mint
                    BentoTileCard(wide = true, tone = cardTone, art = "ab", pad = BentoPad.LARGE) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            BentoFlowerMark(size = 48.dp, color = flowerCol, glyphIcon = "trend", glyphColor = b.onAccent)
                            Spacer(Modifier.width(12.dp))
                            Text(
                                item.title,
                                Modifier.weight(1f),
                                fontFamily = Dossier.fonts.spaceGrotesk,
                                fontWeight = FontWeight.Bold,
                                fontSize = 18.sp,
                                color = bentoInkForTile(),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(Modifier.width(8.dp))
                            BentoToggle(item.visible, { viewModel.setVisible(item, it) })
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf("v6", "PANE", if (item.visible) "● ACTIVE" else "◌ PAUSED").forEach { tag ->
                                Box(
                                    Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(Color.Black.copy(alpha = 0.25f))
                                        .padding(horizontal = 10.dp, vertical = 5.dp),
                                ) {
                                    BentoMono(tag, color = bentoInkForTile())
                                }
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            BentoPillButton("Edit code", {
                                codeTarget = item
                                codeDraft = item.code
                            }, Modifier.weight(1f), BentoButtonVariant.QUIET, "pencil")
                            BentoPillButton("Settings", { settingsId = item.id; settingsOpen = true }, Modifier.weight(1f), BentoButtonVariant.QUIET, "sliders")
                            Box(
                                Modifier
                                    .size(44.dp)
                                    .clip(CircleShape)
                                    .background(b.rose.copy(alpha = 0.18f))
                                    .clickable { viewModel.detach(item) },
                                contentAlignment = Alignment.Center,
                            ) {
                                BentoGlyph("trash", size = 18.dp, tint = b.rose)
                            }
                        }
                    }
                }
                BentoTileCard(wide = true, tone = BentoTone.DASHED, onClick = { tab = "library" }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        BentoFlowerMark(size = 44.dp, color = b.accent, glyphIcon = "plus", glyphColor = b.onAccent)
                        Spacer(Modifier.width(12.dp))
                        Column {
                            BentoValue("Add from library", fontSize = 19.sp)
                            BentoHint("${library.size} available")
                        }
                    }
                }
            }
        } else {
            val active = if (settingsId == null) attached.firstOrNull() else attached.firstOrNull { it.id == settingsId }
            if (active == null) {
                BentoEmptyState("Study unavailable", "Attach a study to the chart before editing its inputs.")
            } else {
                // Draft the selected attachment's real settings, preserving keys
                // from scripts that the interpreter cannot currently describe.
                var draft by remember(active.id) { mutableStateOf(IndicatorSettings.decode(active.settingsJson)) }
                var discovered by remember(active.id, active.code) { mutableStateOf<List<PineInputSpec>>(emptyList()) }
                LaunchedEffect(active.id, active.code) { discovered = viewModel.inputSpecs(active) }
                val liveSpecs = runtimes.firstOrNull { it.attachment.id == active.id }?.inputs.orEmpty()
                val specs = (discovered + liveSpecs).associateBy { it.id }.values.toList()
                BentoTileCard(wide = true, tone = BentoTone.VIOLET, art = "ab", pad = BentoPad.LARGE) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        BentoFlowerMark(size = 48.dp, color = b.accent, glyphIcon = "trend", glyphColor = b.onAccent)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            BentoValue(active.title.ifBlank { "Study" }, fontSize = 19.sp)
                            BentoHint(if (active.overlay) "Overlay · chart study" else "Separate pane · chart study")
                        }
                        BentoToggle(active.visible, { viewModel.setVisible(active, it) })
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        BentoChip("INPUTS", active = true, sm = true)
                        BentoChip("CODE", sm = true, onClick = { codeTarget = active; codeDraft = active.code })
                    }
                }
                BentoLabel("Study inputs")
                if (specs.isEmpty() && draft.isEmpty()) {
                    BentoHint("No declared inputs found. If the script needs a live feed, open its chart and try again.")
                }
                specs.groupBy { it.group }.forEach { (group, entries) ->
                    if (group.isNotBlank()) BentoEyebrow(group)
                    entries.forEach { spec ->
                        val value = draft[spec.id] ?: spec.defaultValue
                        BentoTileCard(wide = true, pad = BentoPad.NORMAL) {
                            if (spec.kind == PineInputKind.BOOL) {
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        BentoLabel(spec.title)
                                        if (spec.tooltip.isNotBlank()) BentoHint(spec.tooltip)
                                    }
                                    BentoToggle(value.equals("true", ignoreCase = true), { next ->
                                        draft = draft + (spec.id to next.toString())
                                    })
                                }
                            } else if (spec.options.isNotEmpty() || spec.kind == PineInputKind.TIMEFRAME) {
                                BentoLabel(spec.title)
                                val options = spec.options.ifEmpty { listOf("1", "5", "15", "60", "240", "1D", "1W") }
                                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    options.forEach { option ->
                                        BentoChip(option, active = value == option, sm = true,
                                            onClick = { draft = draft + (spec.id to option) })
                                    }
                                }
                                if (spec.tooltip.isNotBlank()) BentoHint(spec.tooltip)
                            } else {
                                BentoInput(value, { next -> draft = draft + (spec.id to next) }, spec.title,
                                    placeholder = if (spec.kind == PineInputKind.COLOR) "#RRGGBB" else "Value")
                                if (spec.tooltip.isNotBlank()) BentoHint(spec.tooltip)
                            }
                        }
                    }
                }
                val declared = specs.map { it.id }.toSet()
                draft.filterKeys { it !in declared }.forEach { (key, value) ->
                    BentoInput(value, { next -> draft = draft + (key to next) }, key)
                }
                BentoPillButton("Save study settings", {
                    viewModel.updateSettings(active, draft)
                    settingsOpen = false
                }, Modifier.fillMaxWidth(), BentoButtonVariant.ACTION, "check")
            }
        }
    }

    if (codeTarget != null) {
        BentoSheet("Edit Pine code", codeTarget?.title ?: "Study", { codeTarget = null }) {
            BentoInput(
                codeDraft,
                { codeDraft = it },
                "Pine source",
                Modifier.fillMaxWidth(),
                singleLine = false,
                minLines = 8,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                BentoPillButton("Save code", {
                    codeTarget?.let { viewModel.updateCode(it, codeDraft) }
                    codeTarget = null
                }, Modifier.weight(1f), BentoButtonVariant.ACTION, "check")
                BentoPillButton("Save to library", {
                    viewModel.saveToLibrary(codeTarget?.title ?: "Bento study", codeDraft)
                    codeTarget = null
                }, Modifier.weight(1f), BentoButtonVariant.GHOST, "book")
            }
        }
    }

    if (workspaceSheet) {
        BentoSheet("Pine tools", "Pine platform", { workspaceSheet = false }) {
            BentoCapabilityWorkspace("indicators")
        }
    }
}

/* --------------------------------------------------------------- Chart style */

@Composable
fun BentoChartStyleScreen(
    viewModel: MarketsViewModel,
    route: String,
    onNavigate: (String) -> Unit,
) {
    val settings by viewModel.settings.collectAsState()
    val chart by viewModel.chartState.collectAsState()
    val skins = chartSkinOptions()
    val presets = candleThemeOptions()
    var tab by remember { mutableStateOf(if (bentoRouteParts(route).contains("candles")) "candles" else "surface") }
    var workspaceSheet by remember { mutableStateOf(false) }
    var editingCandleColor by remember { mutableStateOf<String?>(null) }
    var initialCandleColor by remember { mutableStateOf(0L) }
    var initialCandleAppearance by remember { mutableStateOf<CandleAppearance?>(null) }
    val previousClose = settings.candleAppearance.previousClose
    val b = Dossier.bento
    val candles = remember(chart.candles) {
        chart.candles.map { BentoOhlc(it.open, it.high, it.low, it.close) }.ifEmpty { sampleBentoCandles() }
    }
    val lastPrice = candles.last().c
    val effectivePreviewAppearance = remember(settings.candleAppearance, settings.candleBull, settings.candleBear) {
        if (settings.candleBull == DEFAULT_CANDLE_BULL && settings.candleBear == DEFAULT_CANDLE_BEAR) {
            BENTO_CANDLE_THEME.applyTo(settings.candleAppearance)
        } else {
            settings.candleAppearance
        }
    }
    fun updateCandleColor(field: String, color: Long) {
        viewModel.updateCandleAppearance { current ->
            val previewBase = if (settings.candleBull == DEFAULT_CANDLE_BULL && settings.candleBear == DEFAULT_CANDLE_BEAR) {
                current.copy(bodyUp = effectivePreviewAppearance.bodyUp, bodyDown = effectivePreviewAppearance.bodyDown)
            } else current
            when (field) {
                "bodyUp" -> previewBase.copy(bodyUp = color)
                "bodyDown" -> previewBase.copy(bodyDown = color)
                "borderUp" -> previewBase.copy(borderUp = color)
                "borderDown" -> previewBase.copy(borderDown = color)
                "wickUp" -> previewBase.copy(wickUp = color)
                else -> previewBase.copy(wickDown = color)
            }
        }
    }

    BentoPage {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            BentoChip("× CLOSE", onClick = { onNavigate("markets") })
            BentoMono("CHART STYLE", color = b.inkDim)
        }
        BentoTitleRow(if (tab == "surface") "Chart surface" else "Candles", fontSize = 34.sp)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.size(7.dp).clip(CircleShape).background(b.accent))
                BentoLabel("Live preview")
            }
            BentoCandleChart(
                candles.takeLast(44),
                height = 148.dp,
                price = lastPrice,
                priceLabels = true,
                skinId = settings.chartSkin,
                backgroundColor = settings.chartBackground,
                candleAppearance = effectivePreviewAppearance,
            )
        }
        BentoSegment(listOf(BentoSegmentItem("surface", "Surface"), BentoSegmentItem("candles", "Candles")), tab, { tab = it })
        if (tab == "surface") {
            BentoLabel("Surface")
            BentoGrid {
                skins.forEach { skin ->
                    val isSteel = skin.id == "steel"
                    val selected = settings.chartSkin == skin.id
                    cell {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(24.dp))
                                .background(if (isSteel) Color(0xFFF3F5FA) else b.surface)
                                .border(
                                    if (selected) 2.dp else 1.dp,
                                    if (selected) b.accent else b.hairline,
                                    RoundedCornerShape(24.dp),
                                )
                                .clickable { viewModel.setChartSkin(skin) }
                                .padding(16.dp),
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.Bottom) {
                                    listOf(12, 20, 10, 22, 16).forEachIndexed { idx, h ->
                                        Box(
                                            Modifier
                                                .width(6.dp)
                                                .height(h.dp)
                                                .clip(RoundedCornerShape(3.dp))
                                                .background(
                                                    when {
                                                        isSteel && idx % 2 == 0 -> Color(0xFF1B9E3E)
                                                        isSteel -> Color(0xFF1F2329)
                                                        idx % 2 == 0 -> b.accent
                                                        else -> b.rose
                                                    }
                                                ),
                                        )
                                    }
                                }
                                Text(
                                    skin.label.substringBefore(" ·"),
                                    fontFamily = Dossier.fonts.spaceGrotesk,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 18.sp,
                                    color = if (isSteel) Color(0xFF15181E) else b.ink,
                                )
                                Text(
                                    if (isSteel) "green & ink" else "green & red",
                                    fontFamily = Dossier.fonts.inter,
                                    fontSize = 12.sp,
                                    color = if (isSteel) Color(0xFF5D6370) else b.inkDim,
                                )
                            }
                            if (selected) {
                                Box(
                                    Modifier
                                        .size(28.dp)
                                        .clip(CircleShape)
                                        .background(b.accent)
                                        .align(Alignment.TopEnd),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    BentoGlyph("check", size = 15.dp, tint = b.onAccent)
                                }
                            }
                        }
                    }
                }
            }
            BentoLabel("Background")
            BentoGrid(columns = 5, gap = 9.dp) {
                CHART_BACKGROUNDS.take(15).forEach { bg ->
                    cell {
                        val selected = settings.chartBackground == bg.color
                        if (bg.color == 0L) {
                            Box(
                                Modifier
                                    .aspectRatio(1f)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(b.surface)
                                    .border(if (selected) 2.dp else 1.dp, if (selected) b.accent else b.hairline, RoundedCornerShape(16.dp))
                                    .clickable { viewModel.setChartBackground(0L) },
                                contentAlignment = Alignment.Center,
                            ) {
                                BentoMono("AUTO", color = if (selected) b.accent else b.inkSoft)
                            }
                        } else {
                            BentoSwatch(
                                Color(bg.color or 0xFF000000L),
                                { viewModel.setChartBackground(bg.color) },
                                selected = selected,
                            )
                        }
                    }
                }
            }
            // Any colour, not only the thirteen presets: the web's Chart style
            // pairs the swatches with a full picker, and the phone endpoint
            // (`PUT /api/markets/background`) has always accepted any CSS colour.
            val customBackground = settings.chartBackground != 0L && CHART_BACKGROUNDS.none { it.color == settings.chartBackground }
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(b.surface)
                    .border(1.dp, b.hairline, RoundedCornerShape(18.dp))
                    .clickable { editingCandleColor = "background" }
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (customBackground) {
                    Box(
                        Modifier.size(28.dp).clip(CircleShape)
                            .background(Color(settings.chartBackground or 0xFF000000L))
                            .border(1.dp, b.hairline, CircleShape),
                    )
                } else {
                    BentoGlyph("palette", size = 20.dp, tint = b.inkSoft, decorated = false)
                }
                Text(
                    "Pick any colour",
                    Modifier.weight(1f),
                    fontFamily = Dossier.fonts.spaceGrotesk,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    color = b.ink,
                )
                BentoMono(
                    if (customBackground) String.format(Locale.US, "#%06X", settings.chartBackground and 0xFFFFFF) else "CUSTOM",
                    color = if (customBackground) b.accent else b.inkSoft,
                )
            }
            BentoHint("The surface sets the plot; the background is the colour behind the candles.")
        } else {
            // 11_C2 Candles tab
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(999.dp))
                    .background(b.surface)
                    .border(1.dp, b.hairline, RoundedCornerShape(999.dp))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "Color bars by previous close",
                    Modifier.weight(1f),
                    fontFamily = Dossier.fonts.spaceGrotesk,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    color = b.ink,
                )
                BentoToggle(previousClose, { checked ->
                    viewModel.updateCandleAppearance { current -> current.copy(previousClose = checked) }
                })
            }
            val appearance = effectivePreviewAppearance
            listOf(
                Triple("Body", appearance.showBody, "bodyUp" to "bodyDown"),
                Triple("Borders", appearance.showBorder, "borderUp" to "borderDown"),
                Triple("Wick", appearance.showWick, "wickUp" to "wickDown"),
            ).forEach { (partName, enabled, fields) ->
                val onToggle: (Boolean) -> Unit = { value ->
                    viewModel.updateCandleAppearance { current ->
                        when (partName) {
                            "Body" -> current.copy(showBody = value)
                            "Borders" -> current.copy(showBorder = value)
                            else -> current.copy(showWick = value)
                        }
                    }
                }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(999.dp))
                        .background(b.surface)
                        .border(1.dp, b.hairline, RoundedCornerShape(999.dp))
                        .clickable { onToggle(!enabled) }
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(if (enabled) b.accent else b.surface2)
                            .border(1.dp, if (enabled) Color.Transparent else b.hairline, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (enabled) BentoGlyph("check", size = 15.dp, tint = b.onAccent)
                    }
                    Spacer(Modifier.width(12.dp))
                    Text(
                        partName,
                        Modifier.weight(1f),
                        fontFamily = Dossier.fonts.spaceGrotesk,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        color = b.ink,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(fields.first, fields.second).forEach { field ->
                            val swatchColor = when (field) {
                                "bodyUp" -> appearance.bodyUp
                                "bodyDown" -> appearance.bodyDown
                                "borderUp" -> appearance.borderUp
                                "borderDown" -> appearance.borderDown
                                "wickUp" -> appearance.wickUp
                                else -> appearance.wickDown
                            }
                            Box(
                                Modifier.size(24.dp).clip(RoundedCornerShape(8.dp))
                                    .background(Color(swatchColor)).border(1.dp, b.hairline, RoundedCornerShape(8.dp))
                                    .clickable(onClickLabel = "Choose $field colour") {
                                        initialCandleColor = swatchColor
                                        initialCandleAppearance = settings.candleAppearance
                                        editingCandleColor = field
                                    },
                            )
                        }
                    }
                }
            }
            BentoLabel("Candle presets")
            BentoGrid {
                presets.forEach { preset ->
                    val matched = preset.matches(effectivePreviewAppearance)
                    cell {
                        BentoTileCard(
                            tone = if (matched || preset.id == "bento") BentoTone.VIOLET else BentoTone.SURFACE,
                            selected = matched,
                            art = if (matched || preset.id == "bento") "b" else "",
                            pad = BentoPad.SMALL,
                            onClick = { viewModel.updateCandleAppearance { current -> preset.applyTo(current) } },
                        ) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.Bottom) {
                                    listOf(
                                        Triple(preset.bull, preset.borderUp, preset.wickUp),
                                        Triple(preset.bear, preset.borderDown, preset.wickDown),
                                    ).forEachIndexed { index, (body, edge, wick) ->
                                        Box(Modifier.width(9.dp).height(if (index == 0) 26.dp else 20.dp), contentAlignment = Alignment.Center) {
                                            Box(Modifier.width(1.dp).height(if (index == 0) 26.dp else 20.dp).background(Color(wick)))
                                            Box(
                                                Modifier.width(7.dp).height(if (index == 0) 18.dp else 13.dp)
                                                    .clip(RoundedCornerShape(2.dp)).background(Color(body))
                                                    .border(1.dp, Color(edge), RoundedCornerShape(2.dp)),
                                            )
                                        }
                                    }
                                }
                                Text(
                                    preset.label,
                                    Modifier.weight(1f),
                                    fontFamily = Dossier.fonts.spaceGrotesk,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                    color = bentoInkForTile(),
                                    maxLines = 2,
                                )
                                if (matched) {
                                    Box(Modifier.size(22.dp).clip(CircleShape).background(b.accent), contentAlignment = Alignment.Center) {
                                        BentoGlyph("check", size = 12.dp, tint = b.onAccent)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        BentoPillButton("Pinned tools & hidden pairs", { workspaceSheet = true }, Modifier.fillMaxWidth(), BentoButtonVariant.GHOST, "sliders")
    }

    if (editingCandleColor == "background") {
        // Seed the wheel with the surface on screen; the picker writes the same
        // settings key as the presets and the desktop web page.
        ColorPickerDialog(
            value = if (settings.chartBackground != 0L) settings.chartBackground else 0xFF0B0E14L,
            title = "Chart background",
            onDismiss = { editingCandleColor = null },
            onPick = { color ->
                viewModel.setChartBackground(color or 0xFF000000L)
                editingCandleColor = null
            },
        )
    }
    editingCandleColor?.let { field ->
        if (field == "background") return@let
        ColorPickerDialog(
            value = initialCandleColor,
            title = "${field.removeSuffix("Up").removeSuffix("Down").replaceFirstChar { it.uppercase() }} ${if (field.endsWith("Up")) "bullish" else "bearish"} colour",
            onDismiss = {
                initialCandleAppearance?.let { original -> viewModel.updateCandleAppearance { original } }
                editingCandleColor = null
            },
            onLivePreview = { updateCandleColor(field, it) },
            onPick = {
                updateCandleColor(field, it)
                editingCandleColor = null
            },
        )
    }

    if (workspaceSheet) {
        BentoSheet("Chart style controls", "Chart style", { workspaceSheet = false }) {
            BentoCapabilityWorkspace("chart-style")
        }
    }
}
