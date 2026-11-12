package com.pricealert.dossier.ui.bento

import android.content.Intent
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pricealert.dossier.PriceAlertApp
import com.pricealert.dossier.alert.StructureCodec
import com.pricealert.dossier.alert.StructureConfirmationConfig
import com.pricealert.dossier.alert.TradingViewStreamService
import com.pricealert.dossier.data.TRACKED_PAIRS
import com.pricealert.dossier.data.db.AlertEntity
import com.pricealert.dossier.data.db.TradeEntity
import com.pricealert.dossier.data.local.DEFAULT_CHART_INTERVAL
import com.pricealert.dossier.data.sessions.MarketSessions
import com.pricealert.dossier.ui.alerts.AlertViewModel
import com.pricealert.dossier.ui.i18n.Text
import com.pricealert.dossier.ui.journal.JournalViewModel
import com.pricealert.dossier.ui.journal.analyzeJournal
import com.pricealert.dossier.ui.markets.BentoChartWorkspace
import com.pricealert.dossier.ui.markets.ChartCommand
import com.pricealert.dossier.ui.markets.MarketsViewModel
import com.pricealert.dossier.ui.theme.Dossier
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.time.Instant
import java.util.Date
import java.util.Locale
import kotlin.math.abs

/**
 * The Trade group's Bento document: Markets, Alerts and the trade dossier list.
 * These are native tile trees wired to the phone's existing view models and
 * feeds, matching the 25-screen Bento UI kit while keeping every live phone
 * control accessible without dumping cluttered panels below screens.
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
    val settings by viewModel.settings.collectAsState()
    val fullscreen = "fullscreen" in bentoRouteParts(route)
    var selected by remember { mutableStateOf(TRACKED_PAIRS.first()) }
    var pairSheet by remember { mutableStateOf(false) }
    var workspaceSheet by remember { mutableStateOf(false) }
    var chromeHidden by remember { mutableStateOf(false) }
    val b = Dossier.bento
    val activeMarket = markets.firstOrNull { it.symbol == selected.symbol }
    val isLive = activeMarket?.online == true
    val hiddenPairs = remember(settings.hiddenPairs) { settings.hiddenPairs.toSet() }

    LaunchedEffect(chart.symbol) {
        if (chart.symbol.isNotBlank()) {
            TRACKED_PAIRS.firstOrNull { it.symbol == chart.symbol }?.let { selected = it }
        }
    }

    BentoPage {
        if (!fullscreen && !chromeHidden) {
            // Exact 01_N1_markets.png Violet Instrument Pill Card
            BentoTileCard(
                wide = true,
                tone = BentoTone.VIOLET,
                art = "ab",
                pad = BentoPad.SMALL,
                onClick = { pairSheet = true },
                modifier = Modifier.heightIn(max = 96.dp),
            ) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BentoFlowerMark(
                        size = 46.dp,
                        color = b.accent,
                        glyph = bentoPairGlyph(selected.symbol, selected.pair),
                        glyphColor = b.onAccent,
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        BentoLabel("Market")
                        Text(
                            selected.pair,
                            fontFamily = Dossier.fonts.spaceGrotesk,
                            fontWeight = FontWeight.Bold,
                            fontSize = 23.sp,
                            letterSpacing = (-0.8).sp,
                            color = b.onViolet,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Row(
                        Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (isLive) b.accent else b.rose)
                            .padding(horizontal = 11.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Box(
                            Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(if (isLive) b.onAccent else b.onRose),
                        )
                        Text(
                            if (isLive) "LIVE" else "SYNC",
                            fontFamily = Dossier.fonts.jetbrainsMono,
                            fontWeight = FontWeight.Bold,
                            fontSize = 10.sp,
                            letterSpacing = 1.sp,
                            color = if (isLive) b.onAccent else b.onRose,
                            maxLines = 1,
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    BentoCircleButton(
                        "chevronDown",
                        { pairSheet = true },
                        size = 38.dp,
                        variant = BentoCircleVariant.PLAIN,
                    )
                }
            }
            // Exact 01_N1_markets.png 50/50 Violet "Alert line" & Lime "Backtest" buttons
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BentoPillButton(
                    "Alert line",
                    { viewModel.requestChartCommand(ChartCommand.ARM_ALERT_LINE) },
                    Modifier.weight(1f),
                    BentoButtonVariant.VIOLET,
                    "bell",
                )
                BentoPillButton(
                    "Backtest",
                    { viewModel.requestChartCommand(ChartCommand.OPEN_REPLAY) },
                    Modifier.weight(1f),
                    BentoButtonVariant.ACTION,
                    "clock",
                )
            }
        }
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
    }

    if (pairSheet) {
        BentoSheet("Instrument", "Watchlist", { pairSheet = false }) {
            BentoScrollRow {
                BentoChip("Tools", sm = true, onClick = {
                    pairSheet = false
                    viewModel.requestChartCommand(ChartCommand.OPEN_TOOLS)
                })
                BentoChip("Fullscreen", sm = true, onClick = {
                    pairSheet = false
                    viewModel.requestChartCommand(ChartCommand.OPEN_FULLSCREEN)
                })
                BentoChip("Journal", sm = true, onClick = {
                    pairSheet = false
                    viewModel.requestChartCommand(ChartCommand.OPEN_JOURNAL)
                })
                BentoChip("Style", sm = true, onClick = {
                    pairSheet = false
                    viewModel.requestChartCommand(ChartCommand.OPEN_STYLE)
                })
                BentoChip("More", sm = true, outline = true, onClick = {
                    pairSheet = false
                    workspaceSheet = true
                })
            }
            val visibleMarkets = markets.filterNot { it.symbol in hiddenPairs }.ifEmpty { markets }
            visibleMarkets.take(18).forEach { market ->
                val isSelected = market.symbol == selected.symbol
                BentoListRow(onClick = {
                    TRACKED_PAIRS.firstOrNull { it.symbol == market.symbol }?.let { selected = it }
                    viewModel.selectChart(market.symbol, chart.interval.ifBlank { DEFAULT_CHART_INTERVAL })
                    pairSheet = false
                }) {
                    BentoFlowerMark(
                        size = 42.dp,
                        color = if (isSelected) b.accent else b.violetSoft,
                        glyph = bentoPairGlyph(market.symbol, market.pair),
                        glyphColor = if (isSelected) b.onAccent else b.ink,
                    )
                    Column(Modifier.weight(1f)) {
                        Text(market.pair, fontFamily = Dossier.fonts.spaceGrotesk, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = b.ink)
                        BentoMono(market.symbol, color = b.inkDim)
                    }
                    BentoMono(market.quote?.display ?: "—", color = b.accent)
                }
            }
        }
    }

    if (workspaceSheet) {
        BentoSheet("Market controls", "Markets", { workspaceSheet = false }) {
            BentoCapabilityWorkspace("markets")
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
    val app = remember(context) { context.applicationContext as PriceAlertApp }
    val quotes by app.tradingViewFeed.quotes.collectAsState()
    val scope = rememberCoroutineScope()
    val b = Dossier.bento
    var newSheet by remember { mutableStateOf(bentoRouteParts(route).contains("new")) }
    var editingAlert by remember { mutableStateOf<AlertEntity?>(null) }
    var workspaceSheet by remember { mutableStateOf(false) }
    var pair by remember { mutableStateOf(TRACKED_PAIRS.first()) }
    var target by remember { mutableStateOf("4075.00") }
    var note by remember { mutableStateOf("") }
    var channel by remember { mutableStateOf("Phone") }
    var direction by remember { mutableStateOf("above") }
    var confirmation by remember { mutableStateOf(StructureConfirmationConfig.MODE_NONE) }
    var zoneRadius by remember { mutableStateOf("1.5") }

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

    fun openEditor(existing: AlertEntity?) {
        editingAlert = existing
        if (existing != null) {
            pair = TRACKED_PAIRS.firstOrNull { it.pair == existing.pair || it.symbol == existing.symbol } ?: TRACKED_PAIRS.first()
            target = "%.${pair.fixed}f".format(Locale.US, existing.target)
            note = existing.note
            channel = existing.channel.ifBlank { "Phone" }
            direction = if (existing.state.equals("down", ignoreCase = true)) "below" else "above"
            val cfg = StructureCodec.config(existing.confirmationConfig)
            confirmation = when {
                existing.confirmationMode == StructureConfirmationConfig.MODE_NONE -> "none"
                cfg.enableFvg -> "fvg"
                cfg.enableIfvg -> "ifvg"
                cfg.enableRsi -> "rsi"
                else -> "mss"
            }
            zoneRadius = cfg.zoneRadius.toString()
        } else {
            pair = TRACKED_PAIRS.first()
            val live = quotes[pair.symbol]?.price ?: alerts.firstOrNull()?.currentPrice ?: 4070.59
            target = "%.${pair.fixed}f".format(Locale.US, live + 4.41)
            note = ""
            channel = "Phone"
            direction = "above"
            confirmation = "none"
            zoneRadius = "1.5"
        }
        newSheet = true
    }

    BentoPage {
        BentoTitleRow("Alerts", right = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(
                    alerts.count { it.enabled == 1 }.toString(),
                    fontFamily = Dossier.fonts.jetbrainsMono,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp,
                    color = b.accent,
                )
                BentoLabel("Armed")
            }
        })
        if (message != null) {
            BentoTileCard(wide = true, tone = BentoTone.LIME, pad = BentoPad.SMALL, onClick = { viewModel.clearMessage() }) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(message.orEmpty(), Modifier.weight(1f), fontFamily = Dossier.fonts.inter, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = b.onAccent)
                    BentoGlyph("close", size = 14.dp, tint = b.onAccent)
                }
            }
        }
        BentoGrid {
            cell {
                BentoTileCard(tone = BentoTone.LIME, art = "abc", pad = BentoPad.LARGE, onClick = { viewModel.checkNow() }) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier.size(36.dp).clip(CircleShape).background(b.onAccent),
                            contentAlignment = Alignment.Center,
                        ) {
                            BentoGlyph("bolt", size = 16.dp, tint = b.accent)
                        }
                        BentoGlyph("arrowUpRight", size = 16.dp, tint = b.onAccent)
                    }
                    Spacer(Modifier.height(6.dp))
                    BentoValue("Check targets\nnow", fontSize = 20.sp)
                }
            }
            cell {
                BentoTileCard(tone = BentoTone.PLUM, art = "ab", pad = BentoPad.LARGE, onClick = { viewModel.testSound() }) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier.size(36.dp).clip(CircleShape).background(b.rose.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            BentoGlyph("alert", size = 16.dp, tint = b.rose)
                        }
                        BentoGlyph("arrowUpRight", size = 16.dp, tint = b.onPlum.copy(alpha = 0.72f))
                    }
                    Spacer(Modifier.height(6.dp))
                    BentoValue("Ring the phone\nalarm", fontSize = 20.sp)
                }
            }
        }
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(b.surface)
                .border(1.dp, b.hairline, RoundedCornerShape(24.dp))
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BentoLabel("Channels")
            Spacer(Modifier.weight(1f))
            Row(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
                listOf("Phone", "Telegram", "Bale").forEach { name ->
                    BentoChip(name, sm = true, dot = true, onClick = { workspaceSheet = true })
                }
            }
        }
        BentoTileCard(wide = true, pad = BentoPad.LARGE) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                BentoLabel("Armed alerts")
                Spacer(Modifier.weight(1f))
                BentoChip("History", sm = true, onClick = { workspaceSheet = true })
                Spacer(Modifier.width(8.dp))
                BentoCircleButton("plus", { openEditor(null) }, size = 40.dp, variant = BentoCircleVariant.ACCENT)
            }
            if (alerts.isEmpty()) {
                BentoEmptyState(
                    "No alerts armed",
                    "Pick an instrument, a level and a delivery channel. The phone checks every tick, with a REST fallback, so no alert hangs on one socket.",
                ) { BentoPillButton("+ New alert", { openEditor(null) }) }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    alerts.forEach { alert ->
                        val meta = TRACKED_PAIRS.firstOrNull { it.pair == alert.pair || it.symbol == alert.symbol }
                        val live = quotes[alert.symbol]?.price ?: alert.currentPrice?.takeIf { it > 0.0 }
                        val dist = live?.let { abs(alert.target - it) }
                        val fixed = meta?.fixed ?: 2
                        val enabled = alert.enabled == 1
                        val dirLabel = if (alert.state.equals("down", ignoreCase = true)) "BELOW" else "ABOVE"
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(22.dp))
                                .background(b.surface2)
                                .border(1.dp, b.hairline, RoundedCornerShape(22.dp))
                                .clickable { openEditor(alert) }
                                .padding(horizontal = 14.dp, vertical = 13.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            BentoFlowerMark(
                                size = 46.dp,
                                color = if (enabled) b.accent else b.rose.copy(alpha = 0.22f),
                                glyph = bentoPairGlyph(alert.symbol, alert.pair),
                                glyphColor = if (enabled) b.onAccent else b.rose,
                            )
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    alert.pair,
                                    fontFamily = Dossier.fonts.spaceGrotesk,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 16.sp,
                                    color = b.ink,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                    Text(
                                        dirLabel,
                                        fontFamily = Dossier.fonts.jetbrainsMono,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 10.sp,
                                        color = if (enabled) b.accent else b.inkDim,
                                    )
                                    Text(
                                        "%.${fixed}f".format(Locale.US, alert.target) +
                                            (dist?.let { " · %.${fixed}f away".format(Locale.US, it) } ?: ""),
                                        fontFamily = Dossier.fonts.jetbrainsMono,
                                        fontSize = 10.5.sp,
                                        color = b.inkSoft,
                                        maxLines = 1,
                                    )
                                }
                                BentoChip(alert.channel.ifBlank { "Phone" }, sm = true)
                            }
                            BentoToggle(enabled, { toggle(alert, it) })
                        }
                    }
                }
            }
        }
        if (alerts.isNotEmpty()) {
            BentoTileCard(wide = true, tone = BentoTone.DASHED, pad = BentoPad.NORMAL, onClick = { openEditor(null) }) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BentoGlyph("plus", size = 15.dp, tint = b.inkSoft)
                    Spacer(Modifier.width(8.dp))
                    BentoMono("New alert", color = b.inkSoft)
                }
            }
        }
    }

    if (newSheet) {
        val currentPrice = quotes[pair.symbol]?.price ?: editingAlert?.currentPrice?.takeIf { it > 0.0 } ?: 4070.59
        val targetVal = target.toDoubleOrNull()
        val delta = targetVal?.minus(currentPrice)
        BentoSheet(
            if (editingAlert != null) "Edit alert" else "New alert",
            "Create & Track Alerts",
            {
                newSheet = false
                editingAlert = null
                if (route.contains("new")) onNavigate("alerts")
            },
        ) {
            BentoTileCard(
                wide = true,
                tone = BentoTone.VIOLET,
                art = "ab",
                pad = BentoPad.NORMAL,
                onClick = {
                    pair = TRACKED_PAIRS[(TRACKED_PAIRS.indexOf(pair) + 1) % TRACKED_PAIRS.size]
                    val live = quotes[pair.symbol]?.price
                    if (live != null) target = "%.${pair.fixed}f".format(Locale.US, live)
                },
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    BentoFlowerMark(size = 48.dp, color = b.accent, glyph = bentoPairGlyph(pair.symbol, pair.pair), glyphColor = b.onAccent)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        BentoLabel("Instrument")
                        Text(pair.pair, fontFamily = Dossier.fonts.spaceGrotesk, fontWeight = FontWeight.Bold, fontSize = 20.sp, color = b.onViolet)
                    }
                    BentoCircleButton(
                        "chevronDown",
                        {
                            pair = TRACKED_PAIRS[(TRACKED_PAIRS.indexOf(pair) + 1) % TRACKED_PAIRS.size]
                            val live = quotes[pair.symbol]?.price
                            if (live != null) target = "%.${pair.fixed}f".format(Locale.US, live)
                        },
                        size = 40.dp,
                        variant = BentoCircleVariant.PLAIN,
                    )
                }
            }
            BentoSegment(
                listOf(BentoSegmentItem("above", "Above"), BentoSegmentItem("below", "Below"), BentoSegmentItem("crosses", "Crosses")),
                direction,
                { direction = it },
            )
            BentoTileCard(wide = true, pad = BentoPad.LARGE, art = "c") {
                BentoLabel("Level")
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    BasicTextField(
                        value = target,
                        onValueChange = { target = it },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        textStyle = TextStyle(
                            fontFamily = Dossier.fonts.spaceGrotesk,
                            fontWeight = FontWeight.Bold,
                            fontSize = 34.sp,
                            letterSpacing = (-1.2).sp,
                            color = b.ink,
                        ),
                        cursorBrush = SolidColor(b.accent),
                    )
                    BentoCircleButton("minus", {
                        val step = if (pair.fixed >= 4) 0.0010 else 0.50
                        target = "%.${pair.fixed}f".format(Locale.US, (target.toDoubleOrNull() ?: currentPrice) - step)
                    }, size = 40.dp, variant = BentoCircleVariant.PLAIN)
                    Spacer(Modifier.width(8.dp))
                    BentoCircleButton("plus", {
                        val step = if (pair.fixed >= 4) 0.0010 else 0.50
                        target = "%.${pair.fixed}f".format(Locale.US, (target.toDoubleOrNull() ?: currentPrice) + step)
                    }, size = 40.dp, variant = BentoCircleVariant.VIOLET)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    BentoMono("now ${"%.${pair.fixed}f".format(Locale.US, currentPrice)}", color = b.inkDim)
                    if (delta != null) {
                        BentoMono(
                            "· ${if (delta >= 0) "+" else ""}${"%.${pair.fixed}f".format(Locale.US, delta)}",
                            color = if (delta >= 0) b.accent else b.rose,
                        )
                    }
                }
            }
            BentoInput(note, { note = it }, "Note", placeholder = "Why this level?")
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                BentoEyebrow("Deliver via")
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("Phone", "Telegram", "Bale").forEach { name ->
                        val active = channel.equals(name, ignoreCase = true)
                        Box(
                            Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(999.dp))
                                .background(if (active) b.violet else b.surface2)
                                .border(
                                    if (active) 2.dp else 1.dp,
                                    if (active) b.accent else b.hairline,
                                    RoundedCornerShape(999.dp),
                                )
                                .clickable { channel = name }
                                .padding(vertical = 11.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                name,
                                fontFamily = Dossier.fonts.inter,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.SemiBold,
                                fontSize = 12.sp,
                                color = if (active) b.onViolet else b.inkSoft,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                BentoEyebrow("Confirmation")
                BentoScrollRow {
                    listOf(
                        "none" to "Immediate",
                        "mss" to "MSS",
                        "fvg" to "FVG",
                        "ifvg" to "iFVG",
                        "rsi" to "RSI",
                    ).forEach { (mode, label) ->
                        BentoChip(label, active = confirmation == mode, sm = true, onClick = { confirmation = mode })
                    }
                }
            }
            BentoPillButton(
                if (busy) "Saving…" else if (editingAlert != null) "Save alert" else "Arm alert",
                {
                    val mode = if (confirmation == "none") StructureConfirmationConfig.MODE_NONE else StructureConfirmationConfig.MODE_MSS_1M
                    val cfg = StructureConfirmationConfig(
                        zoneRadius = zoneRadius.toDoubleOrNull() ?: 1.5,
                        enableMss = confirmation == "mss",
                        enableFvg = confirmation == "fvg",
                        enableIfvg = confirmation == "ifvg",
                        enableRsi = confirmation == "rsi",
                    )
                    viewModel.save(
                        editingAlert?.id,
                        pair.pair,
                        target,
                        note,
                        channel,
                        cfg,
                        mode,
                    ) {
                        newSheet = false
                        editingAlert = null
                        if (route.contains("new")) onNavigate("alerts")
                    }
                },
                Modifier.fillMaxWidth(),
                BentoButtonVariant.ACTION,
                "bell",
                enabled = !busy,
            )
            if (editingAlert != null) {
                BentoPillButton(
                    "Delete alert",
                    {
                        editingAlert?.let { viewModel.delete(it.id) }
                        newSheet = false
                        editingAlert = null
                    },
                    Modifier.fillMaxWidth(),
                    BentoButtonVariant.QUIET,
                    "trash",
                )
            }
        }
    }

    if (workspaceSheet) {
        BentoSheet("Alert history & tools", "Alerts", { workspaceSheet = false }) {
            BentoCapabilityWorkspace("alerts")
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
    val context = LocalContext.current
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
    var workspaceSheet by remember { mutableStateOf(false) }
    var detailTrade by remember { mutableStateOf<TradeEntity?>(null) }
    var editingTrade by remember { mutableStateOf<TradeEntity?>(null) }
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
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BentoCircleButton("search", { filterSheet = true }, size = 40.dp, variant = BentoCircleVariant.DEFAULT)
                BentoCircleButton("more", { workspaceSheet = true }, size = 40.dp, variant = BentoCircleVariant.DEFAULT)
            }
        })
        BentoScrollRow {
            BentoChip("+ New", onClick = { newSheet = true })
            folders.forEach { entry ->
                BentoChip(entry.name, active = folder == entry.id, onClick = { folder = entry.id }, sm = true)
            }
            BentoChip("All", active = folder == "all", onClick = { folder = "all" }, sm = true)
        }
        BentoTileCard(wide = true, tone = BentoTone.VIOLET, hero = true, art = "ab", pad = BentoPad.LARGE) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    BentoLabel("Net result · ${trades.size} trades")
                    Spacer(Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(
                            "${if (stats.net >= 0) "+" else ""}${"%.2f".format(stats.net)}",
                            fontFamily = Dossier.fonts.spaceGrotesk,
                            fontWeight = FontWeight.Bold,
                            fontSize = 44.sp,
                            letterSpacing = (-1.7).sp,
                            color = b.accent,
                        )
                        Text(
                            "%",
                            fontFamily = Dossier.fonts.spaceGrotesk,
                            fontWeight = FontWeight.Bold,
                            fontSize = 20.sp,
                            color = b.onViolet,
                            modifier = Modifier.padding(bottom = 6.dp, start = 2.dp),
                        )
                    }
                }
                Box(
                    Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color.Black.copy(alpha = 0.25f))
                        .padding(horizontal = 11.dp, vertical = 6.dp),
                ) {
                    BentoMono("ALL TIME", color = b.onViolet)
                }
            }
            BentoSparkline(stats.equity.map { it.toFloat() }, color = b.accent, fill = true)
        }
        BentoGrid(columns = 3, gap = 9.dp) {
            cell {
                BentoTileCard(tone = BentoTone.LIME, art = "bc", pad = BentoPad.SMALL, tall = true) {
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        BentoDonut(
                            winRate,
                            Modifier.size(74.dp),
                            value = "${winRatePercent}%",
                            thickness = 8.dp,
                            color = b.onAccent,
                            trackColor = b.onAccent.copy(alpha = 0.16f),
                            valueFontSize = 18.sp,
                        )
                    }
                    BentoLabel("Win rate")
                }
            }
            cell {
                BentoTileCard(tone = BentoTone.TEAL, art = "a", pad = BentoPad.SMALL, tall = true) {
                    BentoLabel("W / L / BE")
                    BentoValue("${stats.wins}/${stats.losses}/${stats.breakeven}", fontSize = 23.sp)
                    Spacer(Modifier.height(4.dp))
                    BentoRatioBar(
                        leftFraction = if (decidedTrades > 0) stats.wins.toFloat() / decidedTrades else 0.5f,
                        leftColor = b.accent,
                        rightColor = b.rose,
                    )
                }
            }
            cell {
                BentoTileCard(tone = BentoTone.NAVY, art = "b", pad = BentoPad.SMALL, tall = true) {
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
            Text(
                "MANAGE",
                Modifier.clickable { manageSheet = true }.padding(vertical = 4.dp),
                fontFamily = Dossier.fonts.jetbrainsMono,
                fontWeight = FontWeight.SemiBold,
                fontSize = 10.sp,
                letterSpacing = 1.6.sp,
                color = b.rose,
            )
        }
        BentoScrollRow {
            BentoChip("All", active = strategy == "all", onClick = { strategy = "all" }, sm = true)
            strategies.take(10).forEachIndexed { index, entry ->
                BentoChip(entry.name, active = strategy == entry.name, dot = index == 0, sm = true, onClick = { strategy = entry.name })
            }
        }
        if (shown.isEmpty()) {
            BentoTileCard(wide = true, pad = BentoPad.LARGE) {
                BentoLabel("No dossiers in this folder")
                BentoHint("File the first one with + New trade.")
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                shown.take(30).forEach { trade ->
                    val positive = trade.pnl.trim().startsWith("-").not()
                    val badge = if (trade.result.isBlank()) if (positive) "WIN" else "LOSS" else trade.result.take(4).uppercase()
                    BentoListRow(onClick = { detailTrade = trade }) {
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (positive) b.accent.copy(alpha = 0.14f) else b.rose.copy(alpha = 0.16f))
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                        ) {
                            Text(
                                badge,
                                fontFamily = Dossier.fonts.jetbrainsMono,
                                fontWeight = FontWeight.Bold,
                                fontSize = 10.sp,
                                color = if (positive) b.accent else b.rose,
                            )
                        }
                        Column(Modifier.weight(1f)) {
                            Text(trade.pair, fontFamily = Dossier.fonts.spaceGrotesk, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = b.ink)
                            BentoHint("${trade.strategy.ifBlank { "—" }} · ${trade.journalDate}")
                        }
                        Text(
                            trade.pnl,
                            fontFamily = Dossier.fonts.spaceGrotesk,
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp,
                            color = if (positive) b.accent else b.rose,
                        )
                    }
                }
            }
        }
    }

    // 19_P8_trade.png Trade Dossier Detail Sheet
    detailTrade?.let { trade ->
        val positive = trade.pnl.trim().startsWith("-").not()
        val badge = trade.result.ifBlank { if (positive) "WIN" else "LOSS" }.uppercase()
        val indexLabel = "#${(trades.indexOfFirst { it.id == trade.id }.takeIf { it >= 0 } ?: 0) + 1}".padStart(3, '0')
        val bitmap = remember(trade.imagePath) {
            trade.imagePath?.let { path -> runCatching { File(path).takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.absolutePath) } }.getOrNull() }
        }
        val tradeSession = remember(trade.createdAt) {
            MarketSessions.openAt(Instant.ofEpochMilli(trade.createdAt)).orEmpty()
        }
        BentoSheet("Dossier $indexLabel", trade.journalDate.ifBlank { "Trading journal" }, { detailTrade = null }) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BentoTag(badge, tone = if (positive) BentoTone.LIME else BentoTone.PLUM)
                BentoChip(trade.direction.ifBlank { "LONG" }.uppercase(), sm = true)
                Spacer(Modifier.weight(1f))
                BentoMono(indexLabel, color = b.inkDim)
                BentoCircleButton("copy", {
                    viewModel.duplicateTrade(trade)
                    detailTrade = null
                }, size = 36.dp, variant = BentoCircleVariant.DEFAULT)
            }
            BentoTileCard(wide = true, tone = if (positive) BentoTone.TEAL else BentoTone.PLUM, art = "ab", pad = BentoPad.LARGE) {
                BentoLabel(trade.pair.uppercase())
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                    Text(
                        trade.pnl,
                        Modifier.weight(1f),
                        fontFamily = Dossier.fonts.spaceGrotesk,
                        fontWeight = FontWeight.Bold,
                        fontSize = 42.sp,
                        letterSpacing = (-1.6).sp,
                        color = if (positive) b.accent else b.rose,
                    )
                    Column(horizontalAlignment = Alignment.End) {
                        BentoMono(trade.journalDate, color = if (positive) b.onTeal else b.onPlum)
                        if (tradeSession.isNotBlank()) BentoMono(tradeSession.uppercase(), color = b.inkDim)
                    }
                }
            }
            if (bitmap != null) {
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = "Trade screenshot",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(190.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .border(1.dp, b.hairline, RoundedCornerShape(24.dp)),
                )
            } else {
                BentoDossierMiniChart(
                    candles = sampleBentoCandles(),
                    symbol = trade.pair.uppercase(),
                    interval = trade.timeframe.ifBlank { "15M" },
                    height = 170.dp,
                )
            }
            BentoGrid {
                cell {
                    BentoTileCard(tone = BentoTone.VIOLET, art = "a", pad = BentoPad.NORMAL) {
                        BentoLabel("Strategy")
                        BentoValue(trade.strategy.ifBlank { "—" }, fontSize = 18.sp)
                    }
                }
                cell {
                    BentoTileCard(tone = BentoTone.NAVY, art = "b", pad = BentoPad.NORMAL) {
                        BentoLabel("TF")
                        BentoValue(trade.timeframe.ifBlank { "—" }, fontSize = 18.sp)
                    }
                }
            }
            val tags = trade.tags.split(',').map(String::trim).filter(String::isNotEmpty)
            if (tags.isNotEmpty() || trade.direction.isNotBlank() || tradeSession.isNotBlank()) {
                BentoScrollRow {
                    if (tradeSession.isNotBlank()) BentoChip("session:$tradeSession", sm = true)
                    if (trade.direction.isNotBlank()) BentoChip(trade.direction.lowercase(), sm = true)
                    if (trade.timeframe.isNotBlank()) BentoChip("tf:${trade.timeframe}", sm = true)
                    tags.forEach { BentoChip(it, sm = true) }
                }
            }
            BentoTileCard(wide = true, pad = BentoPad.NORMAL) {
                BentoLabel("Notes")
                BentoHint(trade.note.ifBlank { "No notes attached yet." })
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                BentoPillButton("Edit dossier", {
                    editingTrade = trade
                    detailTrade = null
                }, Modifier.weight(1f), BentoButtonVariant.ACTION, "pencil")
                BentoCircleButton("share", {
                    val shareText = "${trade.pair} · ${trade.pnl} · ${trade.strategy}\n${trade.note}".trim()
                    val intent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, shareText)
                    }
                    context.startActivity(Intent.createChooser(intent, "Share dossier"))
                }, size = 48.dp, variant = BentoCircleVariant.DEFAULT)
                BentoCircleButton("trash", {
                    viewModel.deleteTrade(trade)
                    detailTrade = null
                }, size = 48.dp, variant = BentoCircleVariant.PLAIN)
            }
        }
    }

    if (newSheet) {
        BentoSheet("New dossier", "Trading Journal", { newSheet = false; if (route.contains("new")) onNavigate("journal") }) {
            BentoTileCard(wide = true, tone = BentoTone.VIOLET, art = "ab", pad = BentoPad.LARGE) {
                BentoLabel("Instrument")
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BentoFlowerMark(size = 52.dp, color = b.accent, glyph = bentoPairGlyph(pair, pair), glyphColor = b.onAccent)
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

    editingTrade?.let { trade ->
        var editPair by remember(trade.id) { mutableStateOf(trade.pair) }
        var editDirection by remember(trade.id) { mutableStateOf(trade.direction) }
        var editOutcome by remember(trade.id) { mutableStateOf(trade.result.ifBlank { if (trade.pnl.trim().startsWith("-")) "LOSS" else "WIN" }) }
        var editPnl by remember(trade.id) { mutableStateOf(trade.pnl) }
        var editSetup by remember(trade.id) { mutableStateOf(trade.strategy) }
        var editTimeframe by remember(trade.id) { mutableStateOf(trade.timeframe) }
        var editNote by remember(trade.id) { mutableStateOf(trade.note) }
        BentoSheet("Edit dossier", trade.journalDate.ifBlank { "Trading journal" }, { editingTrade = null }) {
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
                    editingTrade = null
                }, Modifier.weight(1f), BentoButtonVariant.ACTION, "check")
                BentoPillButton("Duplicate", {
                    viewModel.duplicateTrade(trade)
                    editingTrade = null
                }, Modifier.weight(1f), BentoButtonVariant.GHOST, "copy")
            }
            BentoPillButton("Delete dossier", {
                viewModel.deleteTrade(trade)
                editingTrade = null
            }, Modifier.fillMaxWidth(), BentoButtonVariant.QUIET, "trash")
        }
    }

    if (workspaceSheet) {
        BentoSheet("Manage & backup", "Trading journal", { workspaceSheet = false }) {
            BentoCapabilityWorkspace("journal")
        }
    }
}
