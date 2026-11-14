package com.pricealert.dossier.ui.bento

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import com.pricealert.dossier.ui.common.DossierConfirmDialog
import com.pricealert.dossier.ui.journal.ImageLightbox
import com.pricealert.dossier.ui.journal.JournalBentoCard
import com.pricealert.dossier.ui.journal.JOURNAL_PAIRS
import com.pricealert.dossier.ui.journal.BentoJournalTradeEditor
import com.pricealert.dossier.ui.journal.JournalBentoDossier
import com.pricealert.dossier.ui.journal.JournalFilters
import com.pricealert.dossier.ui.journal.JournalShareDialog
import com.pricealert.dossier.ui.journal.JournalViewModel
import com.pricealert.dossier.ui.journal.filterJournalTrades
import com.pricealert.dossier.ui.journal.journalRanks
import com.pricealert.dossier.ui.journal.journalRankLabel
import com.pricealert.dossier.ui.journal.journalStrategies
import com.pricealert.dossier.ui.markets.BentoChartWorkspace
import com.pricealert.dossier.ui.markets.ChartCommand
import com.pricealert.dossier.ui.markets.MarketsViewModel
import com.pricealert.dossier.ui.theme.Dossier
import kotlinx.coroutines.launch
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
                        shape = BentoBadgeShape.SQUIRCLE,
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
            val visibleMarkets = markets.filterNot { it.symbol in hiddenPairs }.ifEmpty { markets }
            visibleMarkets.forEach { market ->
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
                        shape = BentoBadgeShape.SQUIRCLE,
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
    var target by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var channel by remember { mutableStateOf("Phone") }
    var pairPickerOpen by remember { mutableStateOf(false) }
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
            val live = quotes[pair.symbol]?.price
            target = live?.let { "%.${pair.fixed}f".format(Locale.US, it) }.orEmpty()
            note = ""
            channel = "Phone"
            confirmation = "none"
            zoneRadius = "1.5"
        }
        pairPickerOpen = false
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
                                shape = BentoBadgeShape.CLOUD,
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
                                if (alert.note.isNotBlank()) {
                                    Text(
                                        alert.note,
                                        fontFamily = Dossier.fonts.inter,
                                        fontSize = 12.sp,
                                        color = b.inkSoft,
                                    )
                                }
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
        val currentPrice = quotes[pair.symbol]?.price ?: editingAlert?.takeIf { it.symbol == pair.symbol }?.currentPrice?.takeIf { it > 0.0 }
        val targetVal = target.toDoubleOrNull()
        val delta = currentPrice?.let { live -> targetVal?.minus(live) }
        BentoSheet(
            if (editingAlert != null) "Edit alert" else "New alert",
            "Create & Track Alerts",
            {
                newSheet = false
                editingAlert = null
                if (route.contains("new")) onNavigate("alerts")
            },
        ) {
            // Opening the instrument control shows the actual list. Choosing a
            // row is the only operation that changes pair (no implicit cycling).
            Box(Modifier.fillMaxWidth()) {
                BentoTileCard(
                    wide = true,
                    tone = BentoTone.VIOLET,
                    art = "ab",
                    pad = BentoPad.NORMAL,
                    onClick = { pairPickerOpen = true },
                ) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        BentoFlowerMark(size = 48.dp, color = b.accent, glyph = bentoPairGlyph(pair.symbol, pair.pair), glyphColor = b.onAccent, shape = BentoBadgeShape.SQUIRCLE)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            BentoLabel("Instrument")
                            Text(pair.pair, fontFamily = Dossier.fonts.spaceGrotesk, fontWeight = FontWeight.Bold, fontSize = 20.sp, color = b.onViolet)
                        }
                        BentoCircleButton("chevronDown", { pairPickerOpen = true }, size = 40.dp, variant = BentoCircleVariant.PLAIN)
                    }
                }
                DropdownMenu(
                    expanded = pairPickerOpen,
                    onDismissRequest = { pairPickerOpen = false },
                    modifier = Modifier.heightIn(max = 360.dp).background(b.surface),
                ) {
                    TRACKED_PAIRS.forEach { option ->
                        DropdownMenuItem(
                            text = {
                                Column {
                                    Text(option.pair, color = b.ink, fontFamily = Dossier.fonts.inter)
                                    BentoMono(option.symbol, color = b.inkDim)
                                }
                            },
                            leadingIcon = {
                                BentoFlowerMark(size = 32.dp, color = if (pair == option) b.accent else b.violetSoft,
                                    glyph = bentoPairGlyph(option.symbol, option.pair), glyphColor = b.ink,
                                    shape = BentoBadgeShape.SQUIRCLE)
                            },
                            onClick = {
                                pair = option
                                target = quotes[option.symbol]?.price?.let { "%.${option.fixed}f".format(Locale.US, it) }.orEmpty()
                                pairPickerOpen = false
                            },
                        )
                    }
                }
            }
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
                        target = "%.${pair.fixed}f".format(Locale.US, (target.toDoubleOrNull() ?: currentPrice ?: 0.0).minus(step).coerceAtLeast(step))
                    }, size = 40.dp, variant = BentoCircleVariant.PLAIN)
                    Spacer(Modifier.width(8.dp))
                    BentoCircleButton("plus", {
                        val step = if (pair.fixed >= 4) 0.0010 else 0.50
                        target = "%.${pair.fixed}f".format(Locale.US, (target.toDoubleOrNull() ?: currentPrice ?: 0.0) + step)
                    }, size = 40.dp, variant = BentoCircleVariant.VIOLET)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    BentoMono(currentPrice?.let { "now ${"%.${pair.fixed}f".format(Locale.US, it)}" } ?: "Live quote unavailable", color = b.inkDim)
                    if (delta != null) {
                        BentoMono(
                            "· ${if (delta >= 0) "+" else ""}${"%.${pair.fixed}f".format(Locale.US, delta)}",
                            color = if (delta >= 0) b.accent else b.rose,
                        )
                    }
                }
            }
            BentoInput(note, { note = it.take(500) }, "Note", placeholder = "Why this level?")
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
    val filters by viewModel.filters.collectAsState()
    val requestedEditId by viewModel.requestedEditId.collectAsState()
    val b = Dossier.bento
    val context = LocalContext.current
    var editorOpen by remember { mutableStateOf(false) }
    var filterSheet by remember { mutableStateOf(false) }
    var manageSheet by remember { mutableStateOf(false) }
    var workspaceSheet by remember { mutableStateOf(false) }
    var detailTrade by remember { mutableStateOf<TradeEntity?>(null) }
    var shareTrade by remember { mutableStateOf<TradeEntity?>(null) }
    var lightboxSrc by remember { mutableStateOf<String?>(null) }
    var pendingDeleteTrade by remember { mutableStateOf<TradeEntity?>(null) }
    var pendingDeleteFolder by remember { mutableStateOf<String?>(null) }
    var pendingDeleteStrategy by remember { mutableStateOf<String?>(null) }
    var editingTrade by remember { mutableStateOf<TradeEntity?>(null) }
    var newStrategy by remember { mutableStateOf("") }
    var newFolder by remember { mutableStateOf("") }

    // Bento previously opened on all folders. Only initialise that once, so a
    // filter selected on this page, in Analyze, or in Classic is not discarded.
    LaunchedEffect(viewModel) { viewModel.prepareBentoFilters() }
    LaunchedEffect(route) {
        if ("new" in bentoRouteParts(route)) {
            editingTrade = null
            editorOpen = true
        }
    }
    LaunchedEffect(requestedEditId, trades) {
        requestedEditId?.let { id ->
            trades.firstOrNull { it.id == id }?.let { trade ->
                workspaceSheet = false
                editingTrade = trade
                editorOpen = true
                viewModel.clearRequestedEdit()
            }
        }
    }

    // This reads the same ViewModel filters that Analyze and the management
    // workspace update, and applies Classic's search grammar and folder rules.
    val shown = remember(trades, filters) { filterJournalTrades(trades, filters) }
    val ranks = remember(trades) { journalRanks(trades) }
    val pairOptions = remember(trades, filters.pair) {
        (JOURNAL_PAIRS + trades.map { it.pair } + filters.pair)
            .filter(String::isNotBlank).distinct().sortedBy { it.lowercase(Locale.ROOT) }
    }
    val strategyOptions = remember(strategies, trades, filters.strategy) {
        (strategies.map { it.name } + trades.flatMap(::journalStrategies) + filters.strategy)
            .filter(String::isNotBlank).distinct().sortedBy { it.lowercase(Locale.ROOT) }
    }
    val activeFilterCount = listOf(filters.journal, filters.pair, filters.outcome, filters.strategy, filters.search)
        .count(String::isNotBlank)
    val clearFilters = { viewModel.setFilters(JournalFilters(journal = "")) }
    val dismissEditor: () -> Unit = {
        editorOpen = false
        editingTrade = null
        if ("new" in bentoRouteParts(route)) onNavigate("journal")
    }

    // The actions must be before the dossiers: a large journal can contain
    // hundreds of tall cards, so controls after the list were effectively lost.
    LazyColumn(
        modifier = Modifier.fillMaxSize().imePadding().navigationBarsPadding().padding(horizontal = 18.dp),
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(13.dp),
    ) {
        item(key = "journal-controls") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BentoPillButton("New trade", {
                        editingTrade = null
                        editorOpen = true
                    }, Modifier.weight(1.1f), BentoButtonVariant.ACTION, "plus")
                    BentoPillButton(
                        if (activeFilterCount > 0) "Filter · $activeFilterCount" else "Filter",
                        { filterSheet = true }, Modifier.weight(0.9f), BentoButtonVariant.GHOST, "filter",
                    )
                }
                BentoScrollRow {
                    BentoChip("Manage", sm = true, onClick = { manageSheet = true })
                    BentoChip("Import / export", sm = true, onClick = { workspaceSheet = true })
                    BentoChip("Analyze", sm = true, onClick = { onNavigate("analysis") })
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    BentoLabel("${shown.size} of ${trades.size} dossiers", Modifier.weight(1f))
                    if (activeFilterCount > 0) {
                        BentoChip("Clear filters", sm = true, onClick = clearFilters)
                    }
                }
            }
        }
        if (shown.isEmpty()) {
            item(key = "empty-journal") {
                BentoTileCard(wide = true, pad = BentoPad.LARGE) {
                    BentoLabel(if (trades.isEmpty()) "No trades yet" else "No dossiers match")
                    BentoHint(if (trades.isEmpty()) "Add your first trade above." else "Clear or change the filters to see other trades.")
                }
            }
        } else {
            // The database id is stable and its Long type cannot collide with
            // the string keys reserved for the controls and empty state.
            items(shown, key = { it.id }) { trade ->
                JournalBentoCard(
                    trade = trade,
                    rankLabel = journalRankLabel(ranks[trade.id]),
                    onDuplicate = { viewModel.duplicateTrade(trade) },
                    onEdit = { editingTrade = trade; editorOpen = true },
                    onDelete = { pendingDeleteTrade = trade },
                    onViewImage = { lightboxSrc = it },
                    onShare = { shareTrade = trade },
                    onOpen = { detailTrade = trade },
                )
            }
        }
    }

    detailTrade?.let { selected ->
        val trade = trades.firstOrNull { it.id == selected.id } ?: selected
        val folderName = folders.firstOrNull { it.id == trade.journal }?.name ?: trade.journal
        JournalBentoDossier(
            trade = trade,
            rankLabel = journalRankLabel(ranks[trade.id]),
            folderName = folderName,
            onDismiss = { detailTrade = null },
            onViewImage = { lightboxSrc = it },
            onShare = { shareTrade = trade },
            onDuplicate = { viewModel.duplicateTrade(trade); detailTrade = null },
            onEdit = { editingTrade = trade; detailTrade = null; editorOpen = true },
            onDelete = { pendingDeleteTrade = trade },
        )
    }

    shareTrade?.let { trade ->
        JournalShareDialog(trade = trade, onDismiss = { shareTrade = null })
    }

    lightboxSrc?.let { src ->
        ImageLightbox(
            src = src,
            onDismiss = { lightboxSrc = null },
            onOpenSource = {
                if (src.startsWith("http://", true) || src.startsWith("https://", true)) {
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(src))) }
                }
            },
        )
    }

    if (editorOpen) {
        BentoWorkspaceSheet(if (editingTrade == null) "New trade" else "Edit trade", "Trading Journal", dismissEditor) {
            BentoJournalTradeEditor(
                initial = editingTrade,
                strategies = strategies.map { it.name },
                journals = folders,
                defaultJournal = filters.journal.ifBlank { "live" },
                onAddStrategy = viewModel::addStrategy,
                onStoreImage = { viewModel.storeImage(it) },
                onSave = { trade -> viewModel.saveTrade(trade); dismissEditor() },
            )
        }
    }

    if (filterSheet) {
        BentoSheet("Filter dossiers", "Search & scope", { filterSheet = false }) {
            BentoInput(filters.search, { viewModel.setFilters(filters.copy(search = it)) },
                "Search dossiers", placeholder = "Pair, note or tag · tag:breakout -news")
            BentoHint("Use field:value, quoted phrases, or -words to exclude results.")
            BentoLabel("Journal")
            BentoScrollRow {
                BentoChip("All journals", active = filters.journal.isBlank(), sm = true,
                    onClick = { viewModel.setFilters(filters.copy(journal = "")) })
                folders.forEach { entry ->
                    BentoChip(entry.name, active = filters.journal == entry.id, sm = true,
                        onClick = { viewModel.setFilters(filters.copy(journal = entry.id)) })
                }
            }
            BentoLabel("Pair")
            BentoScrollRow {
                BentoChip("All pairs", active = filters.pair.isBlank(), sm = true,
                    onClick = { viewModel.setFilters(filters.copy(pair = "")) })
                pairOptions.forEach { pair ->
                    BentoChip(pair, active = filters.pair == pair, sm = true,
                        onClick = { viewModel.setFilters(filters.copy(pair = pair)) })
                }
            }
            BentoLabel("Outcome")
            BentoScrollRow {
                BentoChip("All outcomes", active = filters.outcome.isBlank(), sm = true,
                    onClick = { viewModel.setFilters(filters.copy(outcome = "")) })
                listOf("WIN", "LOSS", "BE", "OPEN", "ANALYSIS").forEach { outcome ->
                    BentoChip(outcome, active = filters.outcome.equals(outcome, ignoreCase = true), sm = true,
                        onClick = { viewModel.setFilters(filters.copy(outcome = outcome)) })
                }
            }
            BentoLabel("Strategy")
            BentoScrollRow {
                BentoChip("All strategies", active = filters.strategy.isBlank(), sm = true,
                    onClick = { viewModel.setFilters(filters.copy(strategy = "")) })
                strategyOptions.forEach { strategy ->
                    BentoChip(strategy, active = filters.strategy == strategy, sm = true,
                        onClick = { viewModel.setFilters(filters.copy(strategy = strategy)) })
                }
            }
            BentoHint("${shown.size} of ${trades.size} dossiers match.")
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BentoPillButton("Clear", clearFilters, Modifier.weight(1f), BentoButtonVariant.GHOST, "close")
                BentoPillButton("Done", { filterSheet = false }, Modifier.weight(1f), BentoButtonVariant.ACTION, "check")
            }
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
            }, Modifier.fillMaxWidth(), BentoButtonVariant.ACTION, "plus", enabled = newStrategy.isNotBlank())
            strategies.forEach { entry ->
                BentoListRow {
                    Text(entry.name, Modifier.weight(1f), fontFamily = Dossier.fonts.spaceGrotesk, fontSize = 14.sp, color = b.ink)
                    BentoCircleButton("trash", { pendingDeleteStrategy = entry.name }, size = 38.dp, variant = BentoCircleVariant.PLAIN)
                }
            }
            BentoInput(newFolder, { newFolder = it }, "New folder")
            BentoPillButton("Create folder", {
                if (newFolder.isNotBlank()) {
                    viewModel.createFolder(newFolder.trim())
                    newFolder = ""
                }
            }, Modifier.fillMaxWidth(), BentoButtonVariant.GHOST, "plus", enabled = newFolder.isNotBlank())
            folders.forEach { entry ->
                BentoListRow {
                    Text(entry.name, Modifier.weight(1f), fontFamily = Dossier.fonts.spaceGrotesk, fontSize = 14.sp, color = b.ink)
                    if (entry.builtin == 0) {
                        BentoCircleButton("trash", { pendingDeleteFolder = entry.id }, size = 38.dp, variant = BentoCircleVariant.PLAIN)
                    } else {
                        BentoLabel("Built-in")
                    }
                }
            }
        }
    }

    if (workspaceSheet) {
        BentoSheet("Manage & backup", "Trading journal", { workspaceSheet = false }) {
            BentoCapabilityWorkspace("journal")
        }
    }

    pendingDeleteTrade?.let { trade ->
        DossierConfirmDialog(
            title = "Delete dossier",
            message = "Delete ${trade.pair.ifBlank { "this dossier" }}? This cannot be undone.",
            confirmLabel = "Delete",
            onConfirm = {
                viewModel.deleteTrade(trade)
                if (detailTrade?.id == trade.id) detailTrade = null
                pendingDeleteTrade = null
            },
            onDismiss = { pendingDeleteTrade = null },
        )
    }
    pendingDeleteFolder?.let { id ->
        val name = folders.firstOrNull { it.id == id }?.name ?: "This journal"
        DossierConfirmDialog(
            title = "Delete “$name”?",
            message = "Trades in “$name” move to Live; no entries are deleted.",
            confirmLabel = "Delete journal",
            onConfirm = { viewModel.deleteFolder(id); pendingDeleteFolder = null },
            onDismiss = { pendingDeleteFolder = null },
        )
    }
    pendingDeleteStrategy?.let { name ->
        DossierConfirmDialog(
            title = "Remove this strategy?",
            message = "Trades filed under “$name” keep the name, but it will no longer be offered for new trades.",
            confirmLabel = "Remove",
            onConfirm = { viewModel.deleteStrategy(name); pendingDeleteStrategy = null },
            onDismiss = { pendingDeleteStrategy = null },
        )
    }
}
