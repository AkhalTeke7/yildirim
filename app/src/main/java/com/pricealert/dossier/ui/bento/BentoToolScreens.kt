package com.pricealert.dossier.ui.bento

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pricealert.dossier.data.EconEvent
import com.pricealert.dossier.data.TRACKED_PAIRS
import com.pricealert.dossier.data.ai.AlertProposal
import com.pricealert.dossier.data.ai.Skill
import com.pricealert.dossier.data.checklist.ChecklistItem
import com.pricealert.dossier.data.checklist.PreTradeChecklist
import com.pricealert.dossier.data.db.AiMessageEntity
import com.pricealert.dossier.data.db.ChartIndicatorEntity
import com.pricealert.dossier.data.db.IndicatorScriptEntity
import com.pricealert.dossier.data.sessions.MarketSessions
import com.pricealert.dossier.ui.ai.AiViewModel
import com.pricealert.dossier.ui.checklist.ChecklistViewModel
import com.pricealert.dossier.ui.i18n.Text
import com.pricealert.dossier.ui.indicators.IndicatorsViewModel
import com.pricealert.dossier.ui.journal.JournalViewModel
import com.pricealert.dossier.ui.journal.JournalFilters
import com.pricealert.dossier.ui.journal.analyzeJournal
import com.pricealert.dossier.ui.journal.journalMatchesSearch
import com.pricealert.dossier.ui.journal.journalOutcome
import com.pricealert.dossier.ui.journal.journalStrategies
import com.pricealert.dossier.ui.markets.CHART_BACKGROUNDS
import com.pricealert.dossier.ui.markets.CandleTheme
import com.pricealert.dossier.ui.markets.MarketsViewModel
import com.pricealert.dossier.ui.markets.candleThemeOptions
import com.pricealert.dossier.ui.markets.chartSkinOptions
import com.pricealert.dossier.ui.news.NewsViewModel
import com.pricealert.dossier.ui.theme.Dossier
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * The Tools group's Bento document: Analyze, News, Sessions, Checklist, AI,
 * Pine indicators and chart appearance. Each tab has its own tile composition
 * and still writes through the shared phone view models.
 */

private val ANALYSIS_TABS = listOf(
    BentoSegmentItem("overview", "Overview"),
    BentoSegmentItem("outcomes", "Outcomes"),
    BentoSegmentItem("calendar", "Calendar"),
    BentoSegmentItem("breakdown", "Breakdown"),
    BentoSegmentItem("patterns", "Patterns"),
)

/* ------------------------------------------------------------------ Analyze */

@Composable
fun BentoAnalysisScreen(
    viewModel: JournalViewModel,
    route: String,
    onNavigate: (String) -> Unit,
) {
    val allTrades by viewModel.trades.collectAsState()
    val filters by viewModel.filters.collectAsState()
    val strategyEntities by viewModel.strategies.collectAsState()
    var scope by remember { mutableStateOf("live") }
    var filterSheet by remember { mutableStateOf(false) }
    var month by remember { mutableStateOf(YearMonth.now()) }
    // Live / Backtest / All and the Classic journal filters both change the data
    // the analysis is built from, instead of only repainting their own chips.
    val trades = remember(allTrades, scope, filters) {
        allTrades.asSequence()
            .filter { trade ->
                when (scope) {
                    "live" -> trade.journal.equals("live", ignoreCase = true) || trade.tags.contains("live", ignoreCase = true)
                    "backtest" -> trade.journal.equals("backtest", ignoreCase = true) || trade.tags.contains("backtest", ignoreCase = true)
                    else -> true
                }
            }
            .filter { filters.pair.isBlank() || it.pair == filters.pair }
            .filter { filters.outcome.isBlank() || journalOutcome(it) == filters.outcome }
            .filter { filters.strategy.isBlank() || filters.strategy in journalStrategies(it) }
            .filter { trade -> journalMatchesSearch(trade, filters.search) }
            .toList()
    }
    val stats = remember(trades) { analyzeJournal(trades) }
    val parts = bentoRouteParts(route)
    var tab by remember { mutableStateOf(parts.firstOrNull { id -> ANALYSIS_TABS.any { it.id == id } } ?: "overview") }
    val b = Dossier.bento
    val decided = stats.wins + stats.losses + stats.breakeven
    val decidedTrades = stats.wins + stats.losses
    val winRatePercent = if (decidedTrades > 0) stats.wins * 100 / decidedTrades else 0
    val winRate = winRatePercent.toFloat()
    val equity = stats.equity.map { it.toFloat() }.ifEmpty { listOf(-0.8f, -1.4f, -0.6f, 0.4f, 1.6f, 2.2f, 3.1f, 3.4f, 4.2f, 5.74f) }
    val calendarDays = stats.daily.values.filter { it.date.startsWith(month.toString()) }.map { day ->
        BentoCalendarDay(day.date.takeLast(2).toIntOrNull() ?: 1, day.pnl.toFloat())
    }
    val today = month.atDay(1)

    BentoPage {
        BentoTitleRow("Analyze", back = { onNavigate("journal") }, right = { BentoChip("${trades.size} trades", sm = true) })
        BentoScrollRow {
            listOf("Live", "Backtest", "All").forEach { name ->
                BentoChip(name, active = scope == name.lowercase(), sm = true, onClick = { scope = name.lowercase() })
            }
        }
        BentoScrollRow {
            ANALYSIS_TABS.forEach { entry -> BentoChip(entry.label, active = tab == entry.id, onClick = { tab = entry.id }, sm = true) }
        }
        BentoScrollRow {
            BentoCircleButton("search", { filterSheet = true }, size = 38.dp, variant = BentoCircleVariant.PLAIN)
            BentoChip(if (filters.pair.isBlank()) "All pairs" else filters.pair, sm = true, onClick = { filterSheet = true })
            BentoChip(if (filters.outcome.isBlank()) "All outcomes" else filters.outcome, sm = true, onClick = { filterSheet = true })
            BentoChip(if (filters.strategy.isBlank()) "All strategies" else filters.strategy, sm = true, onClick = { filterSheet = true })
            BentoChip(if (filters.search.isBlank()) "All sessions" else "Search · ${filters.search}", sm = true, onClick = { filterSheet = true })
        }

        when (tab) {
            "overview" -> {
                BentoTileCard(wide = true, tone = BentoTone.VIOLET, hero = true, art = "ab", pad = BentoPad.LARGE) {
                    BentoLabel("Net result · all time")
                    BentoValue("${if (stats.net >= 0) "+" else ""}${"%.2f".format(stats.net)}%", fontSize = 44.sp)
                    BentoHint("${trades.size} trades")
                    BentoSparkline(equity, color = b.accent, fill = true)
                }
                BentoGrid {
                    cell {
                        BentoTileCard(tone = BentoTone.LIME, art = "bc", pad = BentoPad.LARGE) {
                            BentoLabel("Win rate")
                            BentoDonut(winRate, Modifier.height(110.dp), value = "${winRatePercent}%", label = "${stats.wins}W · ${stats.losses}L", thickness = 11.dp)
                            BentoHint("% per decided trade")
                        }
                    }
                    cell {
                        BentoTileCard(tone = BentoTone.NAVY, art = "ab", pad = BentoPad.LARGE) {
                            BentoLabel("Profit factor")
                            BentoValue("%.2f".format(stats.profitFactor ?: 0.0), fontSize = 34.sp)
                            BentoBar(72f, color = b.onNavy)
                            BentoHint("Won ${"%+.2f".format(stats.grossProfit)}% · lost ${"%+.2f".format(stats.grossLoss)}%")
                        }
                    }
                    cell {
                        BentoTileCard(tone = BentoTone.TEAL, art = "c", pad = BentoPad.LARGE) {
                            BentoLabel("Expectancy")
                            BentoValue("%+.2f%%".format(stats.expectancy ?: 0.0), fontSize = 30.sp)
                            BentoHint("% per trade")
                        }
                    }
                    cell {
                        BentoTileCard(tone = BentoTone.PLUM, art = "b", pad = BentoPad.LARGE) {
                            BentoLabel("Avg win / loss")
                            BentoBar(68f, color = b.rose)
                            BentoValue("%.2f×".format(stats.avgR ?: stats.profitFactor ?: 0.0), fontSize = 30.sp)
                        }
                    }
                }
                BentoTileCard(wide = true, art = "a", pad = BentoPad.LARGE) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        BentoLabel("Equity curve")
                        BentoChip("All time", sm = true)
                    }
                    BentoSparkline(equity, color = b.accent, fill = true)
                    BentoHint("${trades.size} dossiers · best run ${stats.bestWinStreak} wins")
                }
            }
            "outcomes" -> {
                BentoTileCard(wide = true, art = "a", pad = BentoPad.LARGE) {
                    BentoLabel("Outcomes")
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        BentoDonut(winRate, Modifier.size(130.dp), value = decided.toString(), label = "Decided", thickness = 13.dp)
                        Spacer(Modifier.width(16.dp))
                        Column(Modifier.weight(1f)) {
                            listOf("Win" to stats.wins, "Loss" to stats.losses, "BE" to stats.breakeven).forEach { (name, value) ->
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    BentoLabel(name)
                                    BentoValue(value.toString(), fontSize = 20.sp)
                                }
                            }
                        }
                    }
                }
                BentoTileCard(wide = true, tone = BentoTone.TEAL, art = "ab", pad = BentoPad.LARGE) {
                    BentoLabel("Long / short")
                    listOf("LONG" to stats.longWinRate, "SHORT" to stats.shortWinRate).forEach { (name, rate) ->
                        BentoLabel("$name · ${stats.longCount + stats.shortCount} trades")
                        BentoBar(rate?.toFloat() ?: 0f, color = b.onTeal)
                    }
                }
                BentoGrid {
                    cell { BentoTileCard(tone = BentoTone.LIME, art = "c") { BentoLabel("Best trade"); BentoValue("%+.2f%%".format(stats.best?.second ?: 0.0), fontSize = 24.sp) } }
                    cell { BentoTileCard(tone = BentoTone.PLUM, art = "b") { BentoLabel("Worst trade"); BentoValue("%+.2f%%".format(stats.worst?.second ?: 0.0), fontSize = 24.sp) } }
                }
            }
            "calendar" -> {
                BentoGrid(columns = 4, gap = 9.dp) {
                    cell { BentoTileCard(tone = BentoTone.LIME) { BentoLabel("Net"); BentoValue("%+.1f".format(stats.net), fontSize = 22.sp) } }
                    cell { BentoTileCard(tone = BentoTone.TEAL) { BentoLabel("Green"); BentoValue(calendarDays.count { it.pnl > 0 }.toString(), fontSize = 26.sp) } }
                    cell { BentoTileCard(tone = BentoTone.PLUM) { BentoLabel("Red"); BentoValue(calendarDays.count { it.pnl < 0 }.toString(), fontSize = 26.sp) } }
                    cell { BentoTileCard(tone = BentoTone.NAVY) { BentoLabel("Today"); BentoValue("%02d".format(today.dayOfMonth), fontSize = 26.sp) } }
                }
                BentoTileCard(wide = true, art = "a", pad = BentoPad.LARGE) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        BentoCircleButton("chevronLeft", { month = month.minusMonths(1) }, size = 38.dp, variant = BentoCircleVariant.PLAIN)
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            BentoValue("${today.month.name.lowercase().replaceFirstChar { it.uppercase() }} ${today.year}", fontSize = 20.sp)
                            BentoHint("● Today · ${today.dayOfWeek.name.take(3)} ${today.dayOfMonth}")
                        }
                        BentoCircleButton("chevronRight", { month = month.plusMonths(1) }, size = 38.dp, variant = BentoCircleVariant.PLAIN)
                    }
                    BentoCalendar(calendarDays, year = month.year, month = month.monthValue, today = if (month == YearMonth.now()) LocalDate.now().dayOfMonth else -1)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { BentoLabel("Loss"); BentoLabel("Win") }
                    BentoBar(100f, color = b.accent)
                }
            }
            "breakdown" -> {
                BentoLabel("PnL by strategy · ${stats.strategyBuckets.size}")
                val buckets = stats.strategyBuckets.ifEmpty { listOf(com.pricealert.dossier.ui.journal.JournalBucket("BOS retest", 7, 5, 2, 0, 4.74)) }
                buckets.take(8).forEachIndexed { index, bucket ->
                    BentoTileCard(
                        wide = index == 0,
                        tone = if (index == 0) BentoTone.LIME else listOf(BentoTone.TEAL, BentoTone.NAVY, BentoTone.VIOLET, BentoTone.PLUM)[index % 4],
                        art = if (index == 0) "ac" else "b",
                        pad = BentoPad.LARGE,
                    ) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(bucket.label, fontFamily = Dossier.fonts.spaceGrotesk, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = bentoInkForTile())
                            BentoValue("%+.2f%%".format(bucket.pnl), fontSize = 22.sp)
                        }
                        BentoHint("${bucket.count} tr · ${bucket.wins}W ${bucket.losses}L")
                        BentoBar((bucket.pnl / (buckets.first().pnl.takeIf { it != 0.0 } ?: 1.0) * 100).toFloat().coerceIn(12f, 100f), color = b.accent)
                    }
                }
                BentoTileCard(wide = true, tone = BentoTone.VIOLET, art = "ab", pad = BentoPad.LARGE) {
                    BentoLabel("Weekday edge")
                    BentoHBars(stats.weekdayBuckets.map { BentoBarItem(it.label.take(3), it.pnl.toFloat(), sub = "${it.count} tr") }, sub = true, caps = false)
                }
                BentoTileCard(wide = true, pad = BentoPad.LARGE) {
                    BentoLabel("PnL distribution · per trade")
                    BentoHBars(stats.histogram.mapIndexed { index, count -> BentoBarItem("${index + 1}", count.toFloat()) }, caps = false)
                }
                BentoTileCard(wide = true, tone = BentoTone.LIME, art = "ac", pad = BentoPad.LARGE) {
                    BentoLabel("PnL streaks · oldest → newest")
                    BentoValue("${stats.bestWinStreak}×", fontSize = 34.sp)
                    BentoStreak(stats.outcomeStreaks.map { it.code }.ifEmpty { listOf("W", "W", "L", "W", "W", "W", "L", "W", "W") })
                    BentoHint("Best win run ${stats.bestWinStreak} · worst loss run ${stats.worstLossStreak}")
                }
            }
            else -> {
                BentoTileCard(wide = true, tone = BentoTone.NAVY, art = "ab", pad = BentoPad.LARGE) {
                    BentoFlowerMark(size = 56.dp, color = b.accent, glyph = "Au", glyphColor = b.onAccent)
                    BentoLabel("PnL by pair")
                    BentoValue(stats.pairBuckets.firstOrNull()?.label ?: TRACKED_PAIRS.first().pair, fontSize = 22.sp)
                    BentoHint("${stats.pairBuckets.firstOrNull()?.count ?: trades.size} trades")
                }
                BentoTileCard(wide = true, tone = BentoTone.VIOLET, art = "ac", pad = BentoPad.LARGE) {
                    BentoLabel("Session edge")
                    BentoHBars(stats.sessionBuckets.map { BentoBarItem(it.label.take(3), it.pnl.toFloat(), sub = "${it.count} tr") }, sub = true, caps = false)
                }
                BentoGrid {
                    cell { BentoTileCard(tone = BentoTone.TEAL) { BentoLabel("Avg R"); BentoValue("%.2f×".format(stats.avgR ?: 0.0), fontSize = 26.sp) } }
                    cell { BentoTileCard(tone = BentoTone.PLUM) { BentoLabel("Drawdown"); BentoValue("%+.1f".format(stats.maxDrawdown), fontSize = 26.sp) } }
                    cell { BentoTileCard(tone = BentoTone.LIME) { BentoLabel("Best run"); BentoValue("${stats.bestWinStreak}W", fontSize = 26.sp) } }
                    cell { BentoTileCard(tone = BentoTone.NAVY) { BentoLabel("Decided"); BentoValue(decided.toString(), fontSize = 26.sp) } }
                }
                BentoTileCard(wide = true, art = "a", pad = BentoPad.LARGE) {
                    BentoLabel("Equity · oldest to newest")
                    BentoSparkline(equity, color = b.accent, fill = true)
                }
                BentoPillButton("Open the dossiers", { onNavigate("journal") }, Modifier.fillMaxWidth(), BentoButtonVariant.GHOST, "book")
            }
        }
        BentoCapabilityWorkspace("analysis")
    }

    if (filterSheet) {
        BentoSheet("Analysis filters", "Search & scope", { filterSheet = false }) {
            BentoInput(filters.search, { viewModel.setFilters(filters.copy(search = it)) }, "Search trades", placeholder = "Pair, strategy, note")
            BentoLabel("Pair")
            BentoScrollRow {
                BentoChip("All", active = filters.pair.isBlank(), sm = true, onClick = { viewModel.setFilters(filters.copy(pair = "")) })
                TRACKED_PAIRS.take(8).forEach { entry ->
                    BentoChip(entry.pair, active = filters.pair == entry.pair, sm = true, onClick = { viewModel.setFilters(filters.copy(pair = entry.pair)) })
                }
            }
            BentoLabel("Outcome")
            BentoScrollRow {
                BentoChip("All", active = filters.outcome.isBlank(), sm = true, onClick = { viewModel.setFilters(filters.copy(outcome = "")) })
                listOf("WIN", "LOSS", "BE").forEach { name ->
                    BentoChip(name, active = filters.outcome == name, sm = true, onClick = { viewModel.setFilters(filters.copy(outcome = name)) })
                }
            }
            BentoLabel("Strategy")
            BentoScrollRow {
                BentoChip("All", active = filters.strategy.isBlank(), sm = true, onClick = { viewModel.setFilters(filters.copy(strategy = "")) })
                strategyEntities.take(8).forEach { entry ->
                    BentoChip(entry.name, active = filters.strategy == entry.name, sm = true, onClick = { viewModel.setFilters(filters.copy(strategy = entry.name)) })
                }
            }
            BentoPillButton("Clear filters", {
                viewModel.setFilters(JournalFilters())
                filterSheet = false
            }, Modifier.fillMaxWidth(), BentoButtonVariant.GHOST, "close")
        }
    }
}

@Composable
private fun bentoInkForTile(): Color = LocalBentoTileInk.current ?: Dossier.bento.ink

/* --------------------------------------------------------------------- News */

private data class BentoNewsDay(val key: String, val label: String, val date: String, val isToday: Boolean, val events: List<EconEvent>)

private fun newsDayKey(time: Long): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(time))

private fun buildNewsDays(events: List<EconEvent>, offset: Int): List<BentoNewsDay> {
    val grouped = events.groupBy { newsDayKey(it.time) }
    val today = newsDayKey(System.currentTimeMillis())
    val cal = Calendar.getInstance(Locale.US).apply {
        firstDayOfWeek = Calendar.MONDAY
        set(Calendar.DAY_OF_WEEK, Calendar.MONDAY)
        add(Calendar.WEEK_OF_YEAR, offset)
    }
    val dayFormat = SimpleDateFormat("EEE d MMM", Locale.US)
    val keyFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    val fullFormat = SimpleDateFormat("EEEE, d MMMM", Locale.US)
    val days = (0 until 5).map { index ->
        val time = cal.timeInMillis
        val key = keyFormat.format(Date(time))
        cal.add(Calendar.DAY_OF_YEAR, 1)
        BentoNewsDay(key, dayFormat.format(Date(time)), fullFormat.format(Date(time)), key == today, grouped[key].orEmpty().sortedBy { it.time })
    }
    return days.sortedByDescending { it.isToday }
}

@Composable
fun BentoNewsScreen(
    viewModel: NewsViewModel,
    route: String,
) {
    val events by viewModel.events.collectAsState()
    val loading by viewModel.loading.collectAsState()
    val error by viewModel.error.collectAsState()
    val week by viewModel.weekOffset.collectAsState()
    val b = Dossier.bento
    var importance by remember { mutableStateOf("all") }
    var country by remember { mutableStateOf("all") }
    var selectedDay by remember { mutableStateOf<BentoNewsDay?>(null) }
    val days = remember(events, week) { buildNewsDays(events, week) }
    val filtered = events.filter { ev ->
        (importance == "all" || (if (importance == "high") ev.importance >= 3 else ev.importance >= 2)) &&
            (country == "all" || ev.country.equals(country, ignoreCase = true))
    }

    BentoPage {
        BentoTitleRow("News", right = { BentoChip(viewModel.rangeLabel(week), sm = true) })
        BentoHint("All times in ${viewModel.timeZoneLabel} · the phone's own economic-calendar cache")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BentoCircleButton("chevronLeft", { viewModel.goToWeek(week - 1) }, Modifier, 42.dp)
            BentoPillButton("This week", { viewModel.followCalendar() }, Modifier.weight(1f), BentoButtonVariant.GHOST, "calendar")
            BentoCircleButton("chevronRight", { viewModel.goToWeek(week + 1) }, Modifier, 42.dp)
        }
        BentoScrollRow {
            BentoChip("All", active = importance == "all", sm = true, onClick = { importance = "all" })
            BentoChip("High impact", active = importance == "high", sm = true, onClick = { importance = "high" })
            BentoChip("Medium+", active = importance == "medium", sm = true, onClick = { importance = "medium" })
            listOf("US", "GB", "EU", "JP", "CA", "AU", "CN").forEach { code ->
                BentoChip(code, active = country == code, sm = true, onClick = { country = if (country == code) "all" else code })
            }
        }
        BentoGrid {
            cell { BentoTileCard(tone = BentoTone.LIME, art = "abc") { BentoLabel("Events"); BentoValue(filtered.size.toString(), fontSize = 36.sp) } }
            cell { BentoTileCard(tone = BentoTone.NAVY, art = "b") { BentoLabel("High impact"); BentoValue(filtered.count { it.importance >= 3 }.toString(), fontSize = 36.sp) } }
        }
        if (error != null) {
            BentoTileCard(wide = true, tone = BentoTone.ROSE, art = "ab", pad = BentoPad.LARGE) {
                BentoLabel("Calendar unreachable")
                BentoHint(error.orEmpty())
                BentoPillButton("Refresh", { viewModel.load() }, Modifier.fillMaxWidth(), BentoButtonVariant.GHOST, "refresh")
            }
        }
        BentoScrollRow {
            days.forEach { day -> BentoChip(day.label, active = day.isToday, onClick = { selectedDay = day }) }
        }
        if (loading && events.isEmpty()) {
            BentoTileCard(wide = true, pad = BentoPad.LARGE) { BentoLabel("Loading the week"); BentoHint("Reading the phone's calendar cache…") }
        } else if (filtered.isEmpty()) {
            BentoEmptyState("No events this week", "Try another week, or refresh the calendar from the phone.")
        } else {
            days.forEach { day ->
                val dayEvents = filtered.filter { newsDayKey(it.time) == day.key }
                if (dayEvents.isNotEmpty()) {
                    BentoTileCard(wide = true, tone = if (day.isToday) BentoTone.VIOLET else BentoTone.SURFACE, art = if (day.isToday) "ab" else "c", pad = BentoPad.LARGE, onClick = { selectedDay = day }) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            BentoLabel(day.date)
                            BentoTag("${dayEvents.size}", tone = if (day.isToday) BentoTone.LIME else BentoTone.SURFACE)
                        }
                        dayEvents.take(3).forEach { event ->
                            BentoListRow {
                                BentoTag(if (event.importance >= 3) "HIGH" else "MED", tone = if (event.importance >= 3) BentoTone.ROSE else BentoTone.NAVY)
                                Column(Modifier.weight(1f)) {
                                    Text(event.title, fontFamily = Dossier.fonts.spaceGrotesk, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = bentoInkForTile())
                                    BentoHint("${event.country} · ${SimpleDateFormat("HH:mm", Locale.US).format(Date(event.time))}")
                                }
                                BentoGlyph("chevronRight", size = 17.dp, tint = bentoInkForTile())
                            }
                        }
                    }
                }
            }
        }
        BentoCapabilityWorkspace("news")
    }

    selectedDay?.let { day ->
        val dayEvents = filtered.filter { newsDayKey(it.time) == day.key }
        BentoSheet(day.label, "Weekly Economic Pulse", { selectedDay = null }) {
            if (dayEvents.isEmpty()) {
                BentoTileCard(wide = true, pad = BentoPad.LARGE) { BentoLabel("No events"); BentoHint("Nothing scheduled for this day.") }
            } else {
                dayEvents.forEach { event ->
                    BentoTileCard(wide = true, pad = BentoPad.LARGE) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            BentoLabel(event.country)
                            BentoTag("IMP ${event.importance}", tone = if (event.importance >= 3) BentoTone.ROSE else BentoTone.NAVY)
                        }
                        BentoValue(event.title, fontSize = 20.sp)
                        BentoHint("${event.period} · ${event.unit}")
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            BentoChip("A ${event.actual.ifBlank { "—" }}", sm = true)
                            BentoChip("F ${event.forecast.ifBlank { "—" }}", sm = true)
                            BentoChip("P ${event.previous.ifBlank { "—" }}", sm = true)
                        }
                    }
                }
            }
        }
    }
}

/* ----------------------------------------------------------------- Sessions */

@Composable
fun BentoSessionsScreen() {
    var now by remember { mutableStateOf(Instant.now()) }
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
        BentoHint("All times in ${view.zoneLabel} · ${view.utcOffset}")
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
                BentoClock(view.rows.map { it.city }, view.clock, Modifier.size(250.dp))
            }
        }
        BentoGrid {
            view.rows.forEach { row ->
                cell {
                    BentoTileCard(
                        tone = when (row.tone) {
                            "up" -> BentoTone.TEAL
                            "red" -> BentoTone.ROSE
                            "bone" -> BentoTone.NAVY
                            else -> BentoTone.SURFACE
                        },
                        art = "bc",
                        pad = BentoPad.LARGE,
                    ) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            BentoValue(row.city, fontSize = 19.sp)
                            BentoChip(if (row.openNow) "● Open" else "Closed", active = row.openNow, sm = true)
                        }
                        BentoHint("${row.opensAt} – ${row.closesAt}")
                        BentoMono(row.hint, color = b.accent)
                    }
                }
            }
        }
        BentoTileCard(wide = true, pad = BentoPad.LARGE) {
            BentoLabel("Overlap")
            BentoValue(view.overlap.label, fontSize = 22.sp)
            BentoHint(if (view.overlap.active) "Both floors are trading — the liquid window." else "No overlap right now.")
        }
        BentoHint(view.note)
        BentoCapabilityWorkspace("sessions")
    }
}

/* ---------------------------------------------------------------- Checklist */

@Composable
fun BentoChecklistScreen(viewModel: ChecklistViewModel) {
    val state by viewModel.sheet.collectAsState()
    val pairFallback = TRACKED_PAIRS.firstOrNull()?.pair.orEmpty()
    val view = remember(state, pairFallback) { PreTradeChecklist.view(state, pairFallback) }
    val b = Dossier.bento
    var editorOpen by remember { mutableStateOf(false) }
    BentoPage {
        BentoTitleRow("Before you enter", right = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BentoCircleButton("pencil", { editorOpen = true }, size = 42.dp, variant = BentoCircleVariant.PLAIN)
                BentoCircleButton("refresh", { viewModel.reset() }, size = 42.dp, variant = BentoCircleVariant.PLAIN)
            }
        })
        BentoHint("Ten questions before the order. The sheet is saved on the phone and shared with Classic.")
        BentoGrid {
            cell {
                BentoTileCard(tone = BentoTone.LIME, art = "ac", tall = true, pad = BentoPad.LARGE) {
                    BentoDonut(
                        if (view.total == 0) 0f else view.done * 100f / view.total,
                        Modifier.height(140.dp),
                        value = view.done.toString(),
                        label = "/ ${view.total}",
                        thickness = 10.dp,
                    )
                }
            }
            cell {
                BentoStack {
                    BentoTileCard(tone = BentoTone.VIOLET, art = "b", pad = BentoPad.SMALL) {
                        BentoLabel("Pair")
                        BentoValue(view.pairLabel, fontSize = 20.sp)
                    }
                    BentoTileCard(tone = BentoTone.NAVY, art = "c", pad = BentoPad.SMALL) {
                        BentoLabel("Setup")
                        BentoValue("${view.setupLabel} · ${view.timeframe}", fontSize = 18.sp)
                    }
                }
            }
        }
        view.groups.forEachIndexed { index, group ->
            BentoTileCard(
                wide = true,
                tone = listOf(BentoTone.TEAL, BentoTone.VIOLET, BentoTone.PLUM)[index % 3],
                art = "ab",
                pad = BentoPad.LARGE,
            ) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    BentoValue(group.title, fontSize = 20.sp)
                    BentoTag("${group.done} / ${group.items.size}", tone = BentoTone.SURFACE)
                }
                group.items.forEach { item ->
                    BentoCheckRow(item.id in group.checked, item.label, { viewModel.toggle(item.id) })
                }
            }
        }
        BentoTileCard(wide = true, pad = BentoPad.SMALL) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                BentoLabel("${view.remaining} left to check")
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            BentoPillButton("Reset the sheet", { viewModel.reset() }, Modifier.weight(1f), BentoButtonVariant.QUIET, "refresh")
            BentoPillButton("Edit list", { editorOpen = true }, Modifier.weight(1f), BentoButtonVariant.GHOST, "pencil")
        }
        BentoCapabilityWorkspace("checklist")
    }

    if (editorOpen) {
        var newQuestion by remember { mutableStateOf("") }
        var newGroup by remember { mutableStateOf(state.groups.firstOrNull()?.id.orEmpty()) }
        var renameId by remember { mutableStateOf<String?>(null) }
        var renameLabel by remember { mutableStateOf("") }
        BentoSheet("Edit the questions", "Checklist editor", { editorOpen = false }) {
            BentoScrollRow {
                state.groups.forEach { group ->
                    BentoChip(group.title, active = newGroup == group.id, sm = true, onClick = { newGroup = group.id })
                }
            }
            BentoInput(newQuestion, { newQuestion = it }, "New question", placeholder = "What must be true before entry?")
            BentoPillButton("Add question", {
                if (newQuestion.isNotBlank() && newGroup.isNotBlank()) {
                    val item = ChecklistItem("q${System.currentTimeMillis()}", newQuestion.trim(), newGroup)
                    viewModel.replaceSheet(state.groups, state.items + item)
                    newQuestion = ""
                }
            }, Modifier.fillMaxWidth(), BentoButtonVariant.ACTION, "plus")
            state.items.forEach { item ->
                BentoListRow {
                    if (renameId == item.id) {
                        BentoInput(renameLabel, { renameLabel = it }, "Question", Modifier.weight(1f))
                        BentoCircleButton("check", {
                            viewModel.replaceSheet(state.groups, state.items.map { old ->
                                if (old.id == item.id) old.copy(label = renameLabel) else old
                            })
                            renameId = null
                        }, size = 38.dp, variant = BentoCircleVariant.ACCENT)
                    } else {
                        Text(item.label, Modifier.weight(1f), fontFamily = Dossier.fonts.inter, fontSize = 14.sp, color = b.ink)
                        BentoCircleButton("pencil", {
                            renameId = item.id
                            renameLabel = item.label
                        }, size = 38.dp, variant = BentoCircleVariant.PLAIN)
                    }
                    BentoCircleButton("trash", {
                        viewModel.replaceSheet(state.groups, state.items.filterNot { it.id == item.id })
                    }, size = 38.dp, variant = BentoCircleVariant.PLAIN)
                }
            }
            BentoPillButton("Restore the nine defaults", {
                viewModel.restoreDefaults()
                editorOpen = false
            }, Modifier.fillMaxWidth(), BentoButtonVariant.GHOST, "refresh")
        }
    }
}

/* ----------------------------------------------------------------------- AI */

@Composable
fun BentoAiScreen(
    viewModel: AiViewModel,
    onNavigate: (String) -> Unit,
) {
    val skills by viewModel.skills.collectAsState()
    val thread by viewModel.thread.collectAsState()
    val stream by viewModel.stream.collectAsState()
    val proposals by viewModel.proposals.collectAsState()
    val notice by viewModel.notice.collectAsState()
    val b = Dossier.bento
    var prompt by remember { mutableStateOf("") }
    LaunchedEffect(Unit) { viewModel.bindThread() }
    BentoPage {
        BentoTitleRow("AI console", right = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BentoCircleButton("plus", { viewModel.newChat() }, size = 42.dp, variant = BentoCircleVariant.ACCENT)
                BentoCircleButton("sliders", { onNavigate("settings") }, size = 42.dp, variant = BentoCircleVariant.DEFAULT)
            }
        })
        BentoHint("One conversation table, the phone's own skills and an on-device tool loop.")
        BentoGrid {
            cell { BentoTileCard(tone = BentoTone.LIME, art = "abc") { BentoLabel("Skills"); BentoValue(skills.size.toString(), fontSize = 36.sp) } }
            cell { BentoTileCard(tone = BentoTone.VIOLET, art = "b") { BentoLabel("Messages"); BentoValue(thread.size.toString(), fontSize = 36.sp) } }
        }
        BentoScrollRow {
            skills.forEach { skill ->
                BentoChip(skill.name, active = skill.id == viewModel.skillId.collectAsState().value, onClick = { viewModel.selectSkill(skill.id) }, sm = true)
            }
        }
        if (notice != null) {
            BentoTileCard(wide = true, tone = BentoTone.LIME) {
                BentoHint(notice.orEmpty())
                BentoPillButton("Dismiss", { viewModel.clearNotice() }, Modifier.fillMaxWidth(), BentoButtonVariant.QUIET, "close")
            }
        }
        thread.takeLast(8).forEach { message ->
            BentoTileCard(wide = true, tone = if (message.role == "user") BentoTone.VIOLET else BentoTone.SURFACE, art = if (message.role == "user") "ab" else "c", pad = BentoPad.LARGE) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    BentoLabel(if (message.role == "user") "You" else "Dossier")
                    BentoMono(message.time.takeLast(8), color = b.inkDim)
                }
                Text(message.content, fontFamily = Dossier.fonts.inter, fontSize = 14.sp, lineHeight = 22.sp, color = bentoInkForTile())
            }
        }
        if (stream.sending || stream.text.isNotBlank() || stream.error != null) {
            BentoTileCard(wide = true, tone = BentoTone.TEAL, art = "a", pad = BentoPad.LARGE) {
                BentoLabel(stream.tool ?: if (stream.sending) "Thinking" else "Answer")
                if (stream.error != null) BentoHint(stream.error.orEmpty())
                else Text(stream.text.ifBlank { "Reading the phone's data…" }, fontFamily = Dossier.fonts.inter, fontSize = 14.sp, lineHeight = 22.sp, color = bentoInkForTile())
            }
        }
        proposals.forEach { proposal ->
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
        BentoTileCard(wide = true, tone = BentoTone.FLAT, pad = BentoPad.LARGE) {
            BentoLabel("Ask the dossier")
            BentoTextArea(prompt, { prompt = it }, "Prompt", placeholder = "What is my edge this week?")
            BentoPillButton(
                if (stream.sending) "Sending…" else "Send",
                { if (prompt.isNotBlank()) { viewModel.send(prompt); prompt = "" } },
                Modifier.fillMaxWidth(),
                BentoButtonVariant.ACTION,
                "send",
                enabled = prompt.isNotBlank() && !stream.sending,
            )
        }
        BentoCapabilityWorkspace("ai")
    }
}

/* --------------------------------------------------------------- Indicators */

@Composable
fun BentoIndicatorsScreen(
    viewModel: IndicatorsViewModel,
    marketsViewModel: MarketsViewModel,
    route: String,
    onNavigate: (String) -> Unit,
) {
    val chart by marketsViewModel.chartState.collectAsState()
    val library by viewModel.library.collectAsState()
    val attached by viewModel.attached.collectAsState()
    val status by viewModel.status.collectAsState()
    val b = Dossier.bento
    var tab by remember { mutableStateOf("chart") }
    var term by remember { mutableStateOf("") }
    var settingsOpen by remember { mutableStateOf(bentoRouteParts(route).contains("settings")) }
    var pivot by remember { mutableStateOf("5") }
    var lookback by remember { mutableStateOf("10") }
    var codeTarget by remember { mutableStateOf<ChartIndicatorEntity?>(null) }
    var codeDraft by remember { mutableStateOf("") }

    LaunchedEffect(chart.symbol, chart.interval) {
        viewModel.bindChart(chart.symbol.ifBlank { "OANDA:XAUUSD" }, chart.interval.ifBlank { "2" })
    }

    BentoPage {
        if (settingsOpen) BentoCrumb("Indicator settings", onBack = { settingsOpen = false })
        else BentoCrumb("Pine platform", onBack = { onNavigate("markets") })
        BentoTitleRow(if (settingsOpen) "Study settings" else "Indicators")
        BentoHint("${chart.symbol.ifBlank { "OANDA:XAUUSD" }} · ${chart.interval.ifBlank { "2" }} · ${attached.size} on chart")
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
            BentoInput(term, { term = it }, "Search indicators", placeholder = "Search the Pine library")
            if (tab == "library" || tab == "add") {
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
                                BentoValue(script.name, fontSize = 20.sp)
                                BentoHint("v${script.version} · Pine platform")
                            }
                            BentoCircleButton("plus", { viewModel.attach(script) }, size = 42.dp, variant = BentoCircleVariant.ACCENT)
                        }
                    }
                }
                BentoPillButton("Back to on chart", { tab = "chart" }, Modifier.fillMaxWidth(), BentoButtonVariant.GHOST, "back")
            } else {
                val shown = attached.filter { it.title.contains(term, ignoreCase = true) }
                if (shown.isEmpty()) BentoEmptyState("No studies on chart", "Attach one from the library to draw it on the live chart.")
                shown.forEachIndexed { index, item ->
                    BentoTileCard(wide = true, tone = if (index % 2 == 0) BentoTone.SURFACE else BentoTone.TEAL, art = "ab", pad = BentoPad.LARGE) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            BentoFlowerMark(size = 52.dp, color = if (index % 2 == 0) b.accent else b.mint, glyphIcon = "trend", glyphColor = b.onAccent)
                            Spacer(Modifier.width(12.dp))
                            BentoValue(item.title, fontSize = 20.sp, modifier = Modifier.weight(1f))
                            BentoToggle(item.visible, { viewModel.setVisible(item, it) })
                        }
                        BentoScrollRow {
                            BentoChip("v6", sm = true)
                            BentoChip("Pane", sm = true)
                            BentoChip("◌ Queued", sm = true)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            BentoPillButton("Edit code", {
                                codeTarget = item
                                codeDraft = item.code
                            }, Modifier.weight(1f), BentoButtonVariant.QUIET, "pencil")
                            BentoPillButton("Settings", { settingsOpen = true }, Modifier.weight(1f), BentoButtonVariant.QUIET, "sun")
                            BentoCircleButton("trash", { viewModel.detach(item) }, size = 42.dp, variant = BentoCircleVariant.PLAIN)
                        }
                    }
                }
                BentoTileCard(wide = true, tone = BentoTone.DASHED, onClick = { tab = "library" }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        BentoFlowerMark(size = 44.dp, color = b.accent, glyphIcon = "plus", glyphColor = b.onAccent)
                        Spacer(Modifier.width(12.dp))
                        Column { BentoValue("Add from library", fontSize = 20.sp); BentoHint("${library.size} available") }
                    }
                }
            }
        } else {
            val active = attached.firstOrNull()
            BentoTileCard(wide = true, tone = BentoTone.VIOLET, art = "ab", pad = BentoPad.LARGE) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BentoFlowerMark(size = 52.dp, color = b.accent, glyphIcon = "trend", glyphColor = b.onAccent)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        BentoValue(active?.title ?: "ICT Market Structure Mechanics", fontSize = 19.sp)
                        BentoHint("v6 · overlay · 0 boxes · 0 plots")
                    }
                }
            }
            BentoLabel("Structure settings")
            BentoGrid {
                cell { BentoTileCard(art = "a", pad = BentoPad.LARGE) { BentoLabel("Pivot length"); BentoInput(pivot, { pivot = it }, "Pivot length"); BentoHint("Swing pivot detection") } }
                cell { BentoTileCard(art = "a", pad = BentoPad.LARGE) { BentoLabel("Displacement"); BentoInput(lookback, { lookback = it }, "Displacement"); BentoHint("Break-leg window") } }
            }
            BentoLabel("Visual styling")
            val colors = listOf(Color(0xFF2EC4B6), Color(0xFFFF6F61), Color(0xFF2962FF), Color(0xFFFF9F0A), Color(0xFFF3EFE2), Color(0xFF8C929B), Color(0xFFB84DFF), Color(0xFF12B5CB))
            listOf("Bullish Break", "Bearish Break", "Liquidity Sweep").forEach { group ->
                BentoTileCard(wide = true, pad = BentoPad.LARGE) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(group, fontFamily = Dossier.fonts.spaceGrotesk, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = b.ink)
                        BentoChip("#2962FF", sm = true)
                    }
                    BentoGrid(columns = 4, gap = 9.dp) {
                        colors.forEachIndexed { index, color ->
                            cell { BentoSwatch(color, { }, selected = index == 2, round = true) }
                        }
                    }
                }
            }
            BentoPillButton("Save study settings", {
                active?.let { viewModel.updateSettings(it, mapOf("pivotLength" to pivot, "displacement" to lookback)) }
                settingsOpen = false
            }, Modifier.fillMaxWidth(), BentoButtonVariant.ACTION, "check")
        }
        BentoCapabilityWorkspace("indicators")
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
    val previousClose = settings.candleAppearance.previousClose
    val b = Dossier.bento
    val candles = remember(chart.candles) {
        chart.candles.map { BentoOhlc(it.open, it.high, it.low, it.close) }.ifEmpty { sampleBentoCandles() }
    }
    val lastPrice = candles.last().c

    BentoPage {
        BentoCrumb("Chart style", onBack = { onNavigate("markets") })
        BentoTitleRow(if (tab == "surface") "Chart surface" else "Candles")
        BentoTileCard(wide = true, pad = BentoPad.SMALL) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).padding(1.dp).background(b.accent))
                Spacer(Modifier.width(8.dp))
                BentoLabel("Live preview")
            }
            BentoCandleChart(candles.takeLast(46), height = 130.dp, price = lastPrice, priceLabels = false)
        }
        BentoSegment(listOf(BentoSegmentItem("surface", "Surface"), BentoSegmentItem("candles", "Candles")), tab, { tab = it })
        if (tab == "surface") {
            BentoLabel("Surface")
            BentoGrid {
                skins.forEach { skin ->
                    cell {
                        BentoTileCard(tone = if (skin.id == "steel") BentoTone.FLAT else BentoTone.SURFACE, selected = settings.chartSkin == skin.id, art = if (skin.id == "night") "b" else "", pad = BentoPad.LARGE, onClick = { viewModel.setChartSkin(skin) }) {
                            BentoValue(skin.label.substringBefore(" ·"), fontSize = 20.sp)
                            BentoHint(if (skin.id == "steel") "green & ink" else "green & red")
                        }
                    }
                }
            }
            BentoLabel("Background")
            BentoGrid(columns = 4, gap = 9.dp) {
                CHART_BACKGROUNDS.take(12).forEach { bg ->
                    cell {
                        BentoSwatch(
                            if (bg.color == 0L) b.surface else Color(bg.color or 0xFF000000L),
                            { viewModel.setChartBackground(bg.color) },
                            selected = settings.chartBackground == bg.color,
                        )
                    }
                }
            }
            BentoHint("The surface sets the plot; the background is the colour behind the candles. Both are the phone's own chart settings.")
        } else {
            BentoTileCard(wide = true, pad = BentoPad.SMALL) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BentoValue("Color bars by previous close", fontSize = 16.sp, modifier = Modifier.weight(1f))
                    BentoToggle(previousClose, { checked ->
                        viewModel.updateCandleAppearance { current -> current.copy(previousClose = checked) }
                    })
                }
            }
            BentoLabel("Candle presets")
            BentoGrid {
                presets.forEach { preset ->
                    cell {
                        BentoTileCard(tone = if (preset.id == "bento") BentoTone.VIOLET else BentoTone.SURFACE, selected = preset.matches(settings.candleAppearance), art = "b", pad = BentoPad.LARGE, onClick = {
                            viewModel.updateCandleAppearance { current -> preset.applyTo(current) }
                        }) {
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                listOf(18, 26, 14, 30, 22, 12).forEachIndexed { index, h ->
                                    Box(Modifier.width(7.dp).height(h.dp).background(if (index % 2 == 0) Color(preset.bull) else Color(preset.bear)))
                                }
                            }
                            BentoValue(preset.label, fontSize = 16.sp)
                        }
                    }
                }
            }
            BentoHint("Presets are shared with the phone. The lime / crimson pair is the Bento voice.")
            BentoTileCard(wide = true, pad = BentoPad.LARGE) {
                BentoLabel("Candle parts")
                val appearance = settings.candleAppearance
                listOf(
                    "Body" to appearance.showBody,
                    "Border" to appearance.showBorder,
                    "Wick" to appearance.showWick,
                ).forEach { (name, checked) ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        BentoLabel(name, Modifier.weight(1f))
                        BentoToggle(checked, { value ->
                            viewModel.updateCandleAppearance { current ->
                                when (name) {
                                    "Body" -> current.copy(showBody = value)
                                    "Border" -> current.copy(showBorder = value)
                                    else -> current.copy(showWick = value)
                                }
                            }
                        })
                    }
                }
            }
        }
        BentoCapabilityWorkspace("chart-style")
    }
}
