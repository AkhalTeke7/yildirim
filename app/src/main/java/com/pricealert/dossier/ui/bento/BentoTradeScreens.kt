package com.pricealert.dossier.ui.bento

import android.content.Context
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pricealert.dossier.PriceAlertApp
import com.pricealert.dossier.alert.StructureConfirmationConfig
import com.pricealert.dossier.alert.TradingViewStreamService
import com.pricealert.dossier.data.TRACKED_PAIRS
import com.pricealert.dossier.data.db.AlertEntity
import com.pricealert.dossier.data.db.TradeEntity
import com.pricealert.dossier.data.local.ChartPaneLayout
import com.pricealert.dossier.data.local.ChartTimeframe
import com.pricealert.dossier.ui.i18n.Text
import com.pricealert.dossier.ui.journal.JournalViewModel
import com.pricealert.dossier.ui.journal.analyzeJournal
import com.pricealert.dossier.ui.markets.MarketsViewModel
import com.pricealert.dossier.ui.theme.Dossier
import com.pricealert.dossier.ui.alerts.AlertViewModel
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * The Trade group's Bento document: Markets, Alerts and the trade dossier list.
 * These are native tile trees wired to the phone's existing view models and
 * feeds, not the Classic screens wrapped in a coloured box.
 */

/* ------------------------------------------------------------------ Markets */

@Composable
fun BentoMarketsScreen(
    viewModel: MarketsViewModel,
    route: String,
    onNavigate: (String) -> Unit,
    onOpenAdvanced: (String) -> Unit,
) {
    val markets by viewModel.state.collectAsState()
    val chart by viewModel.chartState.collectAsState()
    val settings by viewModel.settings.collectAsState()
    val feedStatus by viewModel.feedStatus.collectAsState()
    val paneLayout by viewModel.paneLayout.collectAsState()
    val parts = bentoRouteParts(route)
    val fullscreen = "fullscreen" in parts
    var selected by remember { mutableStateOf(TRACKED_PAIRS.first()) }
    var interval by remember { mutableStateOf("2") }
    var pairSheet by remember { mutableStateOf(false) }
    var splitSheet by remember { mutableStateOf(false) }
    var replaySheet by remember { mutableStateOf(false) }

    LaunchedEffect(selected.symbol, interval) {
        viewModel.selectChart(selected.symbol, interval)
    }

    val candles = remember(chart.candles) {
        chart.candles.map { BentoOhlc(it.open, it.high, it.low, it.close) }
            .ifEmpty { sampleBentoCandles() }
    }
    val quote = markets.firstOrNull { it.symbol == selected.symbol }?.quote
    val lastPrice = quote?.price ?: candles.last().c
    // The range and volume tiles used to be hardcoded decoration. They now read
    // the same chart feed the candle plot and Classic Markets screen use.
    val dayHigh = candles.maxOfOrNull { it.h } ?: lastPrice
    val dayLow = candles.minOfOrNull { it.l } ?: lastPrice
    val dayRangePercent = if (dayLow > 0) (dayHigh - dayLow) / dayLow * 100.0 else 0.0
    val volume = chart.candles.sumOf { it.volume }.takeIf { it > 0 } ?: candles.size.toDouble()
    val intervalLabel = ChartTimeframe.label(interval)
    val b = Dossier.bento

    BentoPage {
        if (!fullscreen) {
            BentoTileCard(
                wide = true,
                tone = BentoTone.VIOLET,
                hero = true,
                art = "ab",
                pad = BentoPad.LARGE,
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    BentoFlowerMark(
                        size = 58.dp,
                        color = b.accent,
                        glyph = selected.pair.take(2).uppercase(),
                        glyphColor = b.onAccent,
                    )
                    Spacer(Modifier.width(13.dp))
                    Column(Modifier.weight(1f)) {
                        BentoLabel("Market")
                        BentoTitle(selected.pair, fontSize = 24.sp)
                        if (quote != null) BentoMono(quote.display, color = b.onViolet.copy(alpha = 0.8f))
                    }
                    BentoChip("Live", active = true, sm = true)
                    Spacer(Modifier.width(8.dp))
                    BentoCircleButton("chevronDown", { pairSheet = true }, size = 42.dp, variant = BentoCircleVariant.ACCENT)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                BentoPillButton("Alert line", { onNavigate("alerts/new") }, Modifier.weight(1f), BentoButtonVariant.VIOLET, "bell")
                BentoPillButton("Backtest", { replaySheet = true }, Modifier.weight(1f), BentoButtonVariant.ACTION, "clock")
            }
        }

        BentoScrollRow {
            ChartTimeframe.all.take(if (fullscreen) 7 else 9).forEach { frame ->
                BentoChip(
                    frame.label,
                    active = frame.value == interval,
                    sm = true,
                    onClick = { interval = frame.value },
                )
            }
            if (fullscreen) BentoCircleButton("close", { onNavigate("markets") }, size = 42.dp)
        }

        BentoTileCard(wide = true, pad = BentoPad.SMALL, art = "c") {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                BentoMono("$intervalLabel · ${chart.status}", color = b.inkDim)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    BentoCircleButton("levels", { splitSheet = true }, size = 38.dp, variant = BentoCircleVariant.PLAIN)
                    BentoCircleButton("sliders", { onNavigate("chart-style") }, size = 38.dp, variant = BentoCircleVariant.PLAIN)
                    BentoCircleButton("pencil", { onNavigate("indicators") }, size = 38.dp, variant = BentoCircleVariant.ACCENT)
                    BentoCircleButton("fullscreen", { onNavigate("markets/fullscreen") }, size = 38.dp, variant = BentoCircleVariant.PLAIN)
                }
            }
        }

        BentoCandleChart(
            candles = candles,
            symbol = selected.pair.replace(" / ", ""),
            interval = intervalLabel,
            price = lastPrice,
            alertLevel = lastPrice + 7.0,
            height = if (fullscreen) 330.dp else 216.dp,
        )

        if (!fullscreen) {
            BentoScrollRow {
                markets.take(6).forEach { market ->
                    val change = market.quote?.change ?: 0.0
                    BentoChip(
                        "${market.pair} ${if (change >= 0) "+" else ""}${"%.2f".format(change)}%",
                        active = market.symbol == selected.symbol,
                        sm = true,
                        onClick = {
                            TRACKED_PAIRS.firstOrNull { it.symbol == market.symbol }?.let { selected = it }
                        },
                    )
                }
            }
            BentoGrid {
                cell {
                    BentoTileCard(tone = BentoTone.TEAL, art = "b") {
                        BentoLabel("Day range")
                        BentoValue("${"%.2f".format(dayRangePercent)}%", fontSize = 30.sp)
                        BentoHint("High ${"%.2f".format(dayHigh)} · Low ${"%.2f".format(dayLow)}")
                    }
                }
                cell {
                    BentoTileCard(tone = BentoTone.NAVY, art = "c") {
                        BentoLabel("Volume")
                        BentoValue("%.0f".format(volume), fontSize = 30.sp)
                        BentoHint("${chart.candles.size} bars · shared chart feed")
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                BentoPillButton("Refresh quotes", { viewModel.refresh() }, Modifier.weight(1f), BentoButtonVariant.GHOST, "refresh")
                BentoPillButton("Chart style", { onNavigate("chart-style") }, Modifier.weight(1f), BentoButtonVariant.QUIET, "palette")
            }
            BentoPillButton("Advanced chart tools", { onOpenAdvanced("markets") }, Modifier.fillMaxWidth(), BentoButtonVariant.QUIET, "layers")
            BentoHint("${settings.chartSkin.replaceFirstChar { it.uppercase() }} surface · ${chart.candles.size} bars · $feedStatus")
        } else {
            BentoScrollRow {
                listOf("arrowUp", "arrowDown", "hline", "cursor", "line", "rect", "pencil", "bell", "undo", "redo", "trash").forEach { name ->
                    BentoCircleButton(name, { onOpenAdvanced("markets") }, size = 42.dp, variant = BentoCircleVariant.DEFAULT)
                }
            }
            BentoPillButton("Leave fullscreen", { onNavigate("markets") }, Modifier.fillMaxWidth(), BentoButtonVariant.VIOLET, "close")
        }
    }

    if (pairSheet) {
        BentoSheet("Instrument", "Watchlist", { pairSheet = false }) {
            markets.take(14).forEach { market ->
                BentoListRow(onClick = {
                    TRACKED_PAIRS.firstOrNull { it.symbol == market.symbol }?.let { selected = it }
                    pairSheet = false
                }) {
                    BentoFlowerMark(size = 42.dp, color = b.accent, glyph = market.pair.take(2).uppercase(), glyphColor = b.onAccent)
                    Column(Modifier.weight(1f)) {
                        Text(market.pair, fontFamily = Dossier.fonts.spaceGrotesk, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = b.ink)
                        BentoMono(market.symbol, color = b.inkDim)
                    }
                    BentoMono(market.quote?.display ?: "—", color = b.accent)
                }
            }
        }
    }
    if (splitSheet) {
        BentoSheet("Split view", "Live market chart", { splitSheet = false }) {
            BentoGrid(columns = 3, gap = 9.dp) {
                val layouts = ChartPaneLayout.entries
                val activeLayout = layouts.indexOf(paneLayout).coerceAtLeast(0)
                listOf("One chart", "Two columns", "Two rows", "Four panes", "Six panes", "Nine panes").forEachIndexed { index, name ->
                    cell {
                        BentoTileCard(tone = if (index == activeLayout) BentoTone.LIME else BentoTone.SURFACE, selected = index == activeLayout, onClick = {
                            viewModel.setPaneLayout(layouts.getOrNull(index) ?: ChartPaneLayout.SINGLE)
                            splitSheet = false
                        }) {
                            BentoMono("0${index + 1}", color = b.inkDim)
                            BentoValue(name.substringBefore(' '), fontSize = 22.sp)
                            BentoHint(name)
                        }
                    }
                }
            }
        }
    }
    if (replaySheet) {
        BentoSheet("Replay a session", "Historical simulation", { replaySheet = false }) {
            BentoTileCard(wide = true, tone = BentoTone.VIOLET, art = "ab", pad = BentoPad.LARGE) {
                BentoLabel("One bar at a time")
                BentoValue("2 Jan 2024", fontSize = 28.sp)
                BentoHint("The chart walks the phone's stored candles. Every replay bar is the real feed, replayed.")
            }
            BentoGrid {
                cell { BentoTileCard(tone = BentoTone.LIME) { BentoLabel("Timeframe"); BentoValue("15M", fontSize = 26.sp) } }
                cell { BentoTileCard(tone = BentoTone.NAVY) { BentoLabel("Lookback"); BentoValue("3 mo", fontSize = 26.sp) } }
            }
            BentoScrollRow {
                listOf("1M", "5M", "15M", "1H").forEach { BentoChip(it, active = it == "15M", sm = true) }
            }
            BentoPillButton("Open the replay", { replaySheet = false; onOpenAdvanced("markets") }, Modifier.fillMaxWidth(), BentoButtonVariant.ACTION, "play")
        }
    }
}

/* ------------------------------------------------------------------- Alerts */

@Composable
fun BentoAlertsScreen(
    viewModel: AlertViewModel,
    route: String,
    onNavigate: (String) -> Unit,
    onOpenAdvanced: (String) -> Unit,
) {
    val alerts by viewModel.alerts.collectAsState()
    val busy by viewModel.busy.collectAsState()
    val message by viewModel.message.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val b = Dossier.bento
    var newSheet by remember { mutableStateOf(bentoRouteParts(route).contains("new")) }
    var pair by remember { mutableStateOf(TRACKED_PAIRS.first()) }
    var target by remember { mutableStateOf("4075.00") }
    var note by remember { mutableStateOf("") }
    var channel by remember { mutableStateOf("Phone") }
    var direction by remember { mutableStateOf("above") }

    LaunchedEffect(route) {
        if (bentoRouteParts(route).contains("new")) newSheet = true
    }
    LaunchedEffect(Unit) { viewModel.startMonitoring() }

    fun toggle(alert: AlertEntity, checked: Boolean) {
        scope.launch {
            val app = context.applicationContext as PriceAlertApp
            app.db.alertDao().setEnabled(alert.id, if (checked) 1 else 0)
            TradingViewStreamService.sync(app)
            viewModel.checkNow()
        }
    }

    BentoPage {
        BentoTitleRow("Alerts", right = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BentoValue(alerts.count { it.enabled == 1 }.toString(), fontSize = 26.sp)
                Spacer(Modifier.width(8.dp))
                BentoLabel("Armed")
            }
        })
        if (message != null) BentoTileCard(wide = true, tone = BentoTone.LIME) { BentoHint(message.orEmpty()) }
        BentoGrid {
            cell {
                BentoTileCard(tone = BentoTone.LIME, art = "abc", onClick = { viewModel.checkNow() }) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        BentoCircleButton("bolt", { viewModel.checkNow() }, size = 38.dp, variant = BentoCircleVariant.PLAIN)
                        BentoGlyph("arrowUpRight", size = 18.dp, tint = b.onAccent)
                    }
                    BentoValue("Check targets", fontSize = 21.sp)
                    BentoHint("Evaluate every armed level now")
                }
            }
            cell {
                BentoTileCard(tone = BentoTone.PLUM, art = "ab", onClick = { viewModel.testSound() }) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        BentoCircleButton("alert", { viewModel.testSound() }, size = 38.dp, variant = BentoCircleVariant.PLAIN)
                        BentoGlyph("arrowUpRight", size = 18.dp, tint = b.onPlum)
                    }
                    BentoValue("Ring alarm", fontSize = 21.sp)
                    BentoHint("Test the phone sound")
                }
            }
        }
        BentoTileCard(wide = true, pad = BentoPad.SMALL) {
            BentoScrollRow {
                BentoLabel("Channels")
                listOf("Phone", "Telegram", "Bale").forEach { BentoChip(it, sm = true, dot = true) }
            }
        }
        BentoTileCard(wide = true, pad = BentoPad.LARGE) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                BentoLabel("Armed alerts")
                Spacer(Modifier.weight(1f))
                BentoCircleButton("plus", { newSheet = true }, size = 42.dp, variant = BentoCircleVariant.ACCENT)
            }
            if (alerts.isEmpty()) {
                BentoEmptyState(
                    "No alerts armed",
                    "Pick an instrument, a level and a delivery channel. The phone checks every tick, with a REST fallback.",
                ) { BentoPillButton("New alert", { newSheet = true }, leadingIcon = "plus") }
            } else {
                alerts.forEach { alert ->
                    Spacer(Modifier.height(10.dp))
                    BentoListRow {
                        BentoFlowerMark(
                            size = 48.dp,
                            color = if (alert.enabled == 1) b.accent else b.rose,
                            glyph = alert.pair.take(2).uppercase(),
                            glyphColor = if (alert.enabled == 1) b.onAccent else b.onRose,
                        )
                        Column(Modifier.weight(1f)) {
                            Text(alert.pair, fontFamily = Dossier.fonts.spaceGrotesk, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = b.ink)
                            BentoHint("${if (alert.state == "up") "ABOVE" else "BELOW"} ${"%.2f".format(alert.target)}")
                            BentoChip(alert.channel, sm = true)
                        }
                        BentoToggle(alert.enabled == 1, { toggle(alert, it) })
                        BentoCircleButton("trash", { viewModel.delete(alert.id) }, size = 38.dp, variant = BentoCircleVariant.PLAIN)
                    }
                }
            }
        }
        BentoTileCard(wide = true, tone = BentoTone.DASHED, onClick = { newSheet = true }) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { BentoChip("+ New alert", active = true) }
        }
        BentoPillButton("Advanced alert editor", { onOpenAdvanced("alerts") }, Modifier.fillMaxWidth(), BentoButtonVariant.QUIET, "layers")
    }

    if (newSheet) {
        BentoSheet("New alert", "Create & Track Alerts", { newSheet = false; if (route.contains("new")) onNavigate("alerts") }) {
            BentoTileCard(wide = true, tone = BentoTone.VIOLET, art = "ab", pad = BentoPad.LARGE) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BentoFlowerMark(size = 54.dp, color = b.accent, glyph = pair.pair.take(2).uppercase(), glyphColor = b.onAccent)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        BentoLabel("Instrument")
                        BentoValue(pair.pair, fontSize = 20.sp)
                    }
                    BentoCircleButton("chevronDown", {
                        pair = TRACKED_PAIRS[(TRACKED_PAIRS.indexOf(pair) + 1) % TRACKED_PAIRS.size]
                    }, size = 42.dp, variant = BentoCircleVariant.PLAIN)
                }
            }
            BentoSegment(
                listOf(BentoSegmentItem("above", "Above"), BentoSegmentItem("below", "Below"), BentoSegmentItem("crosses", "Crosses")),
                direction,
                { direction = it },
            )
            BentoTileCard(wide = true, pad = BentoPad.LARGE, art = "c") {
                BentoLabel("Level")
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BentoValue(target, fontSize = 38.sp)
                    Spacer(Modifier.weight(1f))
                    BentoCircleButton("minus", { target = "%.2f".format(target.toDoubleOrNull()?.minus(0.1) ?: 0.0) }, size = 42.dp, variant = BentoCircleVariant.PLAIN)
                    Spacer(Modifier.width(8.dp))
                    BentoCircleButton("plus", { target = "%.2f".format(target.toDoubleOrNull()?.plus(0.1) ?: 0.0) }, size = 42.dp, variant = BentoCircleVariant.VIOLET)
                }
                BentoHint("Now ${"%.2f".format(alerts.firstOrNull()?.currentPrice ?: 4070.59)}")
            }
            BentoInput(target, { target = it }, "Target price", placeholder = "4075.00")
            BentoInput(note, { note = it }, "Note", placeholder = "Why this level?")
            BentoScrollRow {
                listOf("Phone", "Telegram", "Bale").forEach { name ->
                    BentoChip(name, active = channel == name, outline = channel == name, onClick = { channel = name })
                }
            }
            BentoPillButton(
                if (busy) "Arming…" else "Arm alert",
                {
                    viewModel.save(
                        null,
                        pair.pair,
                        target,
                        note,
                        channel,
                        StructureConfirmationConfig.MSS_1M,
                        StructureConfirmationConfig.MODE_NONE,
                    ) {
                        newSheet = false
                        if (route.contains("new")) onNavigate("alerts")
                    }
                },
                Modifier.fillMaxWidth(),
                BentoButtonVariant.ACTION,
                "bell",
                enabled = !busy,
            )
        }
    }
}

/* ------------------------------------------------------------------ Journal */

@Composable
fun BentoJournalScreen(
    viewModel: JournalViewModel,
    route: String,
    onNavigate: (String) -> Unit,
    onOpenAdvanced: (String) -> Unit,
) {
    val trades by viewModel.trades.collectAsState()
    val strategies by viewModel.strategies.collectAsState()
    val folders by viewModel.folders.collectAsState()
    val stats = remember(trades) { analyzeJournal(trades) }
    val b = Dossier.bento
    var folder by remember { mutableStateOf("all") }
    var strategy by remember { mutableStateOf("all") }
    var newSheet by remember { mutableStateOf(bentoRouteParts(route).contains("new")) }
    var pair by remember { mutableStateOf("Gold / USD") }
    var outcome by remember { mutableStateOf("WIN") }
    var direction by remember { mutableStateOf("Long") }
    var pnl by remember { mutableStateOf("1.00") }
    var setup by remember { mutableStateOf("BOS retest 15m") }
    var timeframe by remember { mutableStateOf("15M") }
    var note by remember { mutableStateOf("") }

    LaunchedEffect(route) { if (bentoRouteParts(route).contains("new")) newSheet = true }

    val shown = trades.filter { trade ->
        (folder == "all" || trade.tags.contains(folder) || trade.journalDate.contains(folder)) &&
            (strategy == "all" || trade.strategy.contains(strategy))
    }
    val decidedTrades = stats.wins + stats.losses
    val winRatePercent = if (decidedTrades > 0) stats.wins * 100 / decidedTrades else 0
    val winRate = winRatePercent.toFloat()

    BentoPage {
        BentoTitleRow("Trade dossiers", right = {
            BentoCircleButton("more", { onOpenAdvanced("journal") }, size = 42.dp, variant = BentoCircleVariant.PLAIN)
        })
        BentoScrollRow {
            BentoChip("+ New", active = true, onClick = { newSheet = true })
            folders.forEach { entry -> BentoChip(entry.name, active = folder == entry.id, onClick = { folder = entry.id }, sm = true) }
            BentoChip("All", active = folder == "all", onClick = { folder = "all" }, sm = true)
        }
        BentoTileCard(wide = true, tone = BentoTone.VIOLET, hero = true, art = "ab", pad = BentoPad.LARGE) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    BentoLabel("Net result · all time")
                    BentoValue("${if (stats.net >= 0) "+" else ""}${"%.2f".format(stats.net)}%", fontSize = 42.sp)
                    BentoHint("${trades.size} trades")
                }
                BentoChip("All time", sm = true, outline = true)
            }
            BentoSparkline(stats.equity.map { it.toFloat() }, color = b.accent, fill = true)
        }
        BentoGrid(columns = 3, gap = 9.dp) {
            cell {
                BentoTileCard(tone = BentoTone.LIME, pad = BentoPad.SMALL) {
                    BentoDonut(winRate, Modifier.height(92.dp), value = "${winRatePercent}%", thickness = 9.dp)
                    BentoLabel("Win rate")
                }
            }
            cell {
                BentoTileCard(tone = BentoTone.TEAL, pad = BentoPad.SMALL) {
                    BentoLabel("W / L / BE")
                    BentoValue("${stats.wins}/${stats.losses}/${stats.breakeven}", fontSize = 25.sp)
                    BentoBar(winRate, color = b.onTeal)
                }
            }
            cell {
                BentoTileCard(tone = BentoTone.NAVY, pad = BentoPad.SMALL) {
                    BentoLabel("Trades")
                    BentoValue(trades.size.toString(), fontSize = 34.sp)
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            BentoPillButton("New trade", { newSheet = true }, Modifier.weight(1f), BentoButtonVariant.ACTION, "plus")
            BentoPillButton("Analyze", { onNavigate("analysis") }, Modifier.weight(1f), BentoButtonVariant.GHOST, "activity")
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            BentoLabel("Strategies · ${strategies.size}")
            Spacer(Modifier.weight(1f))
            BentoChip("Manage", sm = true, onClick = { onOpenAdvanced("journal") })
        }
        BentoScrollRow {
            BentoChip("All", active = strategy == "all", onClick = { strategy = "all" }, sm = true)
            strategies.take(8).forEachIndexed { index, entry ->
                BentoChip(entry.name, active = strategy == entry.name, dot = index % 3 == 0, sm = true, onClick = { strategy = entry.name })
            }
        }
        if (shown.isEmpty()) {
            BentoTileCard(wide = true, pad = BentoPad.LARGE) {
                BentoLabel("No dossiers in this folder")
                BentoHint("File the first one with + New.")
            }
        } else {
            shown.take(24).forEach { trade ->
                BentoListRow(onClick = { onOpenAdvanced("journal") }) {
                    val positive = trade.pnl.trim().startsWith("-").not()
                    BentoTag(if (trade.result.isBlank()) if (positive) "WIN" else "LOSS" else trade.result.take(4), tone = if (positive) BentoTone.LIME else BentoTone.PLUM)
                    Column(Modifier.weight(1f)) {
                        Text(trade.pair, fontFamily = Dossier.fonts.spaceGrotesk, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = b.ink)
                        BentoHint("${trade.strategy.ifBlank { "—" }} · ${trade.journalDate}")
                    }
                    BentoValue(trade.pnl, fontSize = 20.sp)
                }
            }
        }
        BentoPillButton("Full dossier editor", { onOpenAdvanced("journal") }, Modifier.fillMaxWidth(), BentoButtonVariant.QUIET, "layers")
    }

    if (newSheet) {
        BentoSheet("New dossier", "Trading Journal", { newSheet = false; if (route.contains("new")) onNavigate("journal") }) {
            BentoTileCard(wide = true, tone = BentoTone.VIOLET, art = "ab", pad = BentoPad.LARGE) {
                BentoLabel("Instrument")
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BentoFlowerMark(size = 52.dp, color = b.accent, glyph = "Au", glyphColor = b.onAccent)
                    Spacer(Modifier.width(12.dp))
                    BentoInput(pair, { pair = it }, "Instrument", Modifier.weight(1f))
                }
            }
            BentoGrid {
                cell {
                    BentoTileCard(tone = BentoTone.LIME, pad = BentoPad.LARGE) {
                        BentoLabel("Outcome")
                        BentoScrollRow {
                            BentoChip("WIN", active = outcome == "WIN", sm = true, onClick = { outcome = "WIN" })
                            BentoChip("LOSS", active = outcome == "LOSS", sm = true, onClick = { outcome = "LOSS" })
                        }
                    }
                }
                cell {
                    BentoTileCard(tone = BentoTone.NAVY, pad = BentoPad.LARGE) {
                        BentoLabel("Direction")
                        BentoScrollRow {
                            BentoChip("Long", active = direction == "Long", sm = true, onClick = { direction = "Long" })
                            BentoChip("Short", active = direction == "Short", sm = true, onClick = { direction = "Short" })
                        }
                    }
                }
            }
            BentoTileCard(wide = true, art = "c", pad = BentoPad.LARGE) {
                BentoLabel("Result · %")
                BentoInput(pnl, { pnl = it }, "Result percent")
                BentoHint("Positive for a win, negative for a loss.")
            }
            BentoGrid {
                cell { BentoTileCard(pad = BentoPad.LARGE) { BentoLabel("Strategy"); BentoInput(setup, { setup = it }, "Strategy") } }
                cell { BentoTileCard(pad = BentoPad.LARGE) { BentoLabel("Timeframe"); BentoInput(timeframe, { timeframe = it }, "Timeframe") } }
            }
            BentoTileCard(wide = true, pad = BentoPad.LARGE) {
                BentoLabel("Notes")
                BentoTextArea(note, { note = it }, "Notes", placeholder = "What did the chart say?")
            }
            BentoPillButton("File the dossier", {
                val signed = "${if (outcome == "WIN") "+" else "-"}${pnl}%"
                viewModel.saveTrade(
                    TradeEntity(
                        pair = pair,
                        direction = direction,
                        strategy = setup,
                        entry = "",
                        exit = "",
                        pnl = signed,
                        result = outcome,
                        note = note,
                        imagePath = null,
                        createdAt = System.currentTimeMillis(),
                        timeframe = timeframe,
                        journalDate = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()),
                    ),
                )
                newSheet = false
            }, Modifier.fillMaxWidth(), BentoButtonVariant.ACTION, "check")
        }
    }
}
