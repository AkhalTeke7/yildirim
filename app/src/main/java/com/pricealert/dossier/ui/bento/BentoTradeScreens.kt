package com.pricealert.dossier.ui.bento

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pricealert.dossier.PriceAlertApp
import com.pricealert.dossier.alert.StructureConfirmationConfig
import com.pricealert.dossier.alert.TradingViewStreamService
import com.pricealert.dossier.data.TRACKED_PAIRS
import com.pricealert.dossier.data.db.AlertEntity
import com.pricealert.dossier.data.db.TradeEntity
import com.pricealert.dossier.data.local.DEFAULT_CHART_INTERVAL
import com.pricealert.dossier.ui.i18n.Text
import com.pricealert.dossier.ui.journal.JournalViewModel
import com.pricealert.dossier.ui.journal.analyzeJournal
import com.pricealert.dossier.ui.markets.BentoChartWorkspace
import com.pricealert.dossier.ui.markets.ChartCommand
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
) {
    val markets by viewModel.state.collectAsState()
    val chart by viewModel.chartState.collectAsState()
    val fullscreen = "fullscreen" in bentoRouteParts(route)
    var selected by remember { mutableStateOf(TRACKED_PAIRS.first()) }
    var pairSheet by remember { mutableStateOf(false) }
    var chromeHidden by remember { mutableStateOf(false) }
    val b = Dossier.bento
    val quote = markets.firstOrNull { it.symbol == selected.symbol }?.quote

    // One chart feed for Classic, Bento and the web. The compact header follows
    // the instrument the phone actually opened instead of keeping its own copy.
    LaunchedEffect(chart.symbol) {
        if (chart.symbol.isNotBlank()) {
            TRACKED_PAIRS.firstOrNull { it.symbol == chart.symbol }?.let { selected = it }
        }
    }

    BentoPage {
        if (!fullscreen && !chromeHidden) {
            // A compact instrument header: the 218dp hero used to swallow half the
            // first screen and clip "Gold / USD" at the right edge.
            BentoTileCard(
                wide = true,
                tone = BentoTone.VIOLET,
                pad = BentoPad.SMALL,
                modifier = Modifier.heightIn(max = 96.dp),
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    BentoFlowerMark(
                        size = 42.dp,
                        color = b.accent,
                        glyph = selected.pair.take(2).uppercase(),
                        glyphColor = b.onAccent,
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        BentoLabel("Market")
                        Text(
                            selected.pair,
                            Modifier.fillMaxWidth(),
                            fontFamily = Dossier.fonts.spaceGrotesk,
                            fontWeight = FontWeight.Bold,
                            fontSize = 17.sp,
                            color = b.onViolet,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (quote != null) BentoMono(quote.display, color = b.onViolet.copy(alpha = 0.8f))
                    }
                    BentoChip("Live", active = true, sm = true)
                    Spacer(Modifier.width(6.dp))
                    BentoCircleButton("chevronDown", { pairSheet = true }, size = 36.dp, variant = BentoCircleVariant.ACCENT)
                }
            }
            // Every chip drives a real Classic chart state through the shared
            // MarketsViewModel — no decorative buttons, no fake tool rail.
            BentoScrollRow {
                BentoChip("Alert line", sm = true, onClick = { viewModel.requestChartCommand(ChartCommand.ARM_ALERT_LINE) })
                BentoChip("Tools", sm = true, onClick = { viewModel.requestChartCommand(ChartCommand.OPEN_TOOLS) })
                BentoChip("Fullscreen", sm = true, onClick = { viewModel.requestChartCommand(ChartCommand.OPEN_FULLSCREEN) })
                BentoChip("Journal", sm = true, onClick = { viewModel.requestChartCommand(ChartCommand.OPEN_JOURNAL) })
                BentoChip("Replay", sm = true, onClick = { viewModel.requestChartCommand(ChartCommand.OPEN_REPLAY) })
                BentoChip("Style", sm = true, onClick = { viewModel.requestChartCommand(ChartCommand.OPEN_STYLE) })
                BentoChip("Indicators", sm = true, onClick = { onNavigate("indicators") })
                BentoChip("Chart style", sm = true, onClick = { onNavigate("chart-style") })
                BentoChip("Watchlist", sm = true, onClick = { pairSheet = true })
            }
        }
        // The phone's one chart card. Drawing tools, alert-line placement,
        // full-screen mode, replay, split panes, appearance and Send-to-Journal
        // are the real Classic implementations, not Bento lookalikes.
        BentoChartWorkspace(
            viewModel = viewModel,
            modifier = Modifier.fillMaxWidth(),
            onFullscreenChange = { chromeHidden = it },
            onIndicators = { onNavigate("indicators") },
        )
        if (fullscreen) {
            BentoPillButton(
                "Leave full mode",
                { onNavigate("markets") },
                Modifier.fillMaxWidth(),
                BentoButtonVariant.VIOLET,
                "close",
            )
        }
        BentoCapabilityWorkspace("markets")
    }

    if (pairSheet) {
        BentoSheet("Instrument", "Watchlist", { pairSheet = false }) {
            markets.take(14).forEach { market ->
                BentoListRow(onClick = {
                    TRACKED_PAIRS.firstOrNull { it.symbol == market.symbol }?.let { selected = it }
                    viewModel.selectChart(market.symbol, chart.interval.ifBlank { DEFAULT_CHART_INTERVAL })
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
}

/* ------------------------------------------------------------------- Alerts */

@Composable
fun BentoAlertsScreen(
    viewModel: AlertViewModel,
    route: String,
    onNavigate: (String) -> Unit,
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
        BentoCapabilityWorkspace("alerts")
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
    var search by remember { mutableStateOf("") }
    var filterSheet by remember { mutableStateOf(false) }
    var manageSheet by remember { mutableStateOf(false) }
    var selectedTrade by remember { mutableStateOf<TradeEntity?>(null) }
    var newStrategy by remember { mutableStateOf("") }
    var newFolder by remember { mutableStateOf("") }

    LaunchedEffect(route) { if (bentoRouteParts(route).contains("new")) newSheet = true }

    val shown = trades.filter { trade ->
        (folder == "all" || trade.journal.equals(folder, ignoreCase = true) || trade.tags.contains(folder, ignoreCase = true)) &&
            (strategy == "all" || trade.strategy.contains(strategy)) &&
            (search.isBlank() || trade.pair.contains(search, ignoreCase = true) || trade.strategy.contains(search, ignoreCase = true) || trade.note.contains(search, ignoreCase = true))
    }
    val decidedTrades = stats.wins + stats.losses
    val winRatePercent = if (decidedTrades > 0) stats.wins * 100 / decidedTrades else 0
    val winRate = winRatePercent.toFloat()

    BentoPage {
        BentoTitleRow("Trade dossiers", right = {
            BentoCircleButton("filter", { filterSheet = true }, size = 42.dp, variant = BentoCircleVariant.PLAIN)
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
            BentoChip("Manage", sm = true, onClick = { manageSheet = true })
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
                BentoListRow(onClick = { selectedTrade = trade }) {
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
        BentoCapabilityWorkspace("journal")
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

    if (filterSheet) {
        BentoSheet("Filter dossiers", "Search & scope", { filterSheet = false }) {
            BentoInput(search, { search = it }, "Search dossiers", placeholder = "Pair, strategy or note")
            BentoScrollRow {
                BentoChip("All folders", active = folder == "all", sm = true, onClick = { folder = "all" })
                folders.forEach { entry ->
                    BentoChip(entry.name, active = folder == entry.id, sm = true, onClick = { folder = entry.id })
                }
            }
            BentoScrollRow {
                BentoChip("All strategies", active = strategy == "all", sm = true, onClick = { strategy = "all" })
                strategies.take(8).forEach { entry ->
                    BentoChip(entry.name, active = strategy == entry.name, sm = true, onClick = { strategy = entry.name })
                }
            }
            BentoPillButton("Clear filters", {
                search = ""
                folder = "all"
                strategy = "all"
                filterSheet = false
            }, Modifier.fillMaxWidth(), BentoButtonVariant.GHOST, "close")
        }
    }

    if (manageSheet) {
        BentoSheet("Manage the journal", "Strategies & folders", { manageSheet = false }) {
            BentoInput(newStrategy, { newStrategy = it }, "New strategy")
            BentoPillButton("Add strategy", {
                if (newStrategy.isNotBlank()) {
                    viewModel.addStrategy(newStrategy.trim())
                    newStrategy = ""
                }
            }, Modifier.fillMaxWidth(), BentoButtonVariant.ACTION, "plus")
            strategies.forEach { entry ->
                BentoListRow {
                    Text(entry.name, Modifier.weight(1f), fontFamily = Dossier.fonts.spaceGrotesk, fontSize = 14.sp, color = b.ink)
                    BentoCircleButton("trash", { viewModel.deleteStrategy(entry.name) }, size = 38.dp, variant = BentoCircleVariant.PLAIN)
                }
            }
            BentoInput(newFolder, { newFolder = it }, "New folder")
            BentoPillButton("Create folder", {
                if (newFolder.isNotBlank()) {
                    viewModel.createFolder(newFolder.trim())
                    newFolder = ""
                }
            }, Modifier.fillMaxWidth(), BentoButtonVariant.GHOST, "book")
            folders.forEach { entry ->
                BentoListRow {
                    Text(entry.name, Modifier.weight(1f), fontFamily = Dossier.fonts.spaceGrotesk, fontSize = 14.sp, color = b.ink)
                    BentoCircleButton("trash", { viewModel.deleteFolder(entry.id) }, size = 38.dp, variant = BentoCircleVariant.PLAIN)
                }
            }
        }
    }

    selectedTrade?.let { trade ->
        var editPair by remember(trade.id) { mutableStateOf(trade.pair) }
        var editDirection by remember(trade.id) { mutableStateOf(trade.direction) }
        var editOutcome by remember(trade.id) { mutableStateOf(trade.result.ifBlank { if (trade.pnl.trim().startsWith("-")) "LOSS" else "WIN" }) }
        var editPnl by remember(trade.id) { mutableStateOf(trade.pnl) }
        var editSetup by remember(trade.id) { mutableStateOf(trade.strategy) }
        var editTimeframe by remember(trade.id) { mutableStateOf(trade.timeframe) }
        var editNote by remember(trade.id) { mutableStateOf(trade.note) }
        BentoSheet("Edit dossier", trade.journalDate.ifBlank { "Trading journal" }, { selectedTrade = null }) {
            BentoInput(editPair, { editPair = it }, "Instrument")
            BentoScrollRow {
                listOf("Long", "Short").forEach { name ->
                    BentoChip(name, active = editDirection.equals(name, ignoreCase = true), sm = true, onClick = { editDirection = name })
                }
            }
            BentoScrollRow {
                listOf("WIN", "LOSS", "BE").forEach { name ->
                    BentoChip(name, active = editOutcome.equals(name, ignoreCase = true), sm = true, onClick = { editOutcome = name })
                }
            }
            BentoInput(editPnl, { editPnl = it }, "Result · %")
            BentoInput(editSetup, { editSetup = it }, "Strategy")
            BentoInput(editTimeframe, { editTimeframe = it }, "Timeframe")
            BentoTextArea(editNote, { editNote = it }, "Notes")
            Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                BentoPillButton("Save", {
                    viewModel.saveTrade(trade.copy(
                        pair = editPair,
                        direction = editDirection,
                        result = editOutcome,
                        pnl = editPnl,
                        strategy = editSetup,
                        timeframe = editTimeframe,
                        note = editNote,
                    ))
                    selectedTrade = null
                }, Modifier.weight(1f), BentoButtonVariant.ACTION, "check")
                BentoPillButton("Duplicate", {
                    viewModel.duplicateTrade(trade)
                    selectedTrade = null
                }, Modifier.weight(1f), BentoButtonVariant.GHOST, "copy")
            }
            BentoPillButton("Delete dossier", {
                viewModel.deleteTrade(trade)
                selectedTrade = null
            }, Modifier.fillMaxWidth(), BentoButtonVariant.QUIET, "trash")
        }
    }
}
