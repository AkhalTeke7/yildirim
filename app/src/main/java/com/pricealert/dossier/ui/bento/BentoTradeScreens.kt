package com.pricealert.dossier.ui.bento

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import com.pricealert.dossier.data.local.DEFAULT_CHART_INTERVAL
import com.pricealert.dossier.data.sessions.MarketSessions
import com.pricealert.dossier.ui.alerts.AlertViewModel
import com.pricealert.dossier.ui.common.DossierConfirmDialog
import com.pricealert.dossier.ui.i18n.Text
import com.pricealert.dossier.ui.markets.BentoChartWorkspace
import com.pricealert.dossier.ui.markets.ChartCommand
import com.pricealert.dossier.ui.markets.MarketsViewModel
import com.pricealert.dossier.ui.theme.Dossier
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs

/**
 * The Trade group's Bento document contains the Markets and Alerts screens,
 * native tile trees wired to the phone's existing view models and feeds. They
 * match the 25-screen Bento UI kit while keeping live phone controls accessible
 * without dumping cluttered panels below screens.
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

    // The chart card is this route's screen: it runs edge to edge while the tile
    // and the two pills above it keep the page's gutter. BentoPage pads every
    // child alike, so this route builds the same scrolling column itself and
    // pads only what is not the chart.
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .imePadding()
            .navigationBarsPadding()
            .padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(13.dp),
    ) {
        if (!fullscreen && !chromeHidden) {
            Column(
                Modifier.padding(horizontal = 18.dp),
                verticalArrangement = Arrangement.spacedBy(13.dp),
            ) {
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
        }
        // The chart owns the window while it is expanded, and the document behind
        // it hides its own header: a dialog cannot cover chrome the OEM window
        // manager paints a sliver of, and the reference landscape capture showed
        // the brand header sitting over the chart's top-left corner.
        val reportFullscreen = BentoChartFullscreenReporter()
        // Leaving full screen used to be offered twice — the chart's own close tile
        // and a full-width violet pill below an already full-window dialog. The
        // tile is the control (it is the one the frame was drawn with); a second
        // button under the plot only pushed the chart up.
        // The route form opens the dialog by itself, so the report follows that
        // too — otherwise a linked full-screen route kept its header. Once the
        // dialog reports its own changes (both directions), this only has to seed.
        LaunchedEffect(Unit) { if (fullscreen) reportFullscreen(true) }
        BentoChartWorkspace(
            viewModel = viewModel,
            modifier = Modifier.fillMaxWidth(),
            onFullscreenChange = { open ->
                chromeHidden = open
                reportFullscreen(open)
            },
            onIndicators = { pane -> onNavigate("indicators/pane/$pane") },
            onOpenChartStyle = { onNavigate("chart-style") },
            initialFullscreen = fullscreen,
        )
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
                    if (isSelected) BentoTickMark(size = 36.dp)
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
    // Deletion always asks first: one pending row, or the whole list. The
    // "Alert history & tools" sheet is gone — the Bento document no longer
    // offers the triggered list on either surface.
    var pendingDeleteAlert by remember { mutableStateOf<AlertEntity?>(null) }
    var pendingDeleteAll by remember { mutableStateOf(false) }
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
                    BentoGlyph("close", size = 16.dp, tint = b.onAccent, decorated = false, plain = true)
                }
            }
        }
        BentoGrid {
            cell {
                BentoTileCard(Modifier.fillMaxWidth().height(220.dp), tone = BentoTone.LIME, art = "abc", pad = BentoPad.LARGE, onClick = { viewModel.checkNow() }) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        BentoFlowerMark(size = 36.dp, color = b.onAccent, glyphIcon = "target", glyphColor = b.accent)
                        BentoGlyph("arrowUpRight", size = 16.dp, tint = b.onAccent, decorated = false)
                    }
                    Spacer(Modifier.height(6.dp))
                    BentoValue("Check targets\nnow", fontSize = 20.sp)
                }
            }
            cell {
                BentoTileCard(Modifier.fillMaxWidth().height(220.dp), tone = BentoTone.PLUM, art = "ab", pad = BentoPad.LARGE, onClick = { viewModel.testSound() }) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        BentoGlyph("ring", size = 36.dp, tint = b.onPlum, decorated = false)
                        BentoGlyph("arrowUpRight", size = 16.dp, tint = b.onPlum.copy(alpha = 0.72f), decorated = false)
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
                // Delete-all sits where the History chip used to, in the kit's
                // own rose voice; the confirm dialog carries out the wipe.
                if (alerts.isNotEmpty()) {
                    Row(
                        Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(b.rose)
                            .clickable { pendingDeleteAll = true }
                            .padding(horizontal = 11.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        BentoGlyph("trash", size = 13.dp, tint = b.onRose, decorated = false)
                        Text(
                            "Delete all",
                            fontFamily = Dossier.fonts.jetbrainsMono,
                            fontWeight = FontWeight.Bold,
                            fontSize = 10.sp,
                            letterSpacing = 0.6.sp,
                            color = b.onRose,
                            maxLines = 1,
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                }
                BentoCircleButton("plus", { openEditor(null) }, size = 40.dp, variant = BentoCircleVariant.ACCENT)
            }
            if (alerts.isEmpty()) {
                BentoEmptyState(
                    "No alerts armed",
                    "Pick an instrument, a level and a delivery channel. The phone checks every tick, with a REST fallback, so no alert hangs on one socket.",
                ) { BentoPillButton("+ New alert", { openEditor(null) }) }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    // Armed alerts are colourful tiles: each seat in the list is
                    // dealt the next tone of the palette (the web document deals
                    // the same rotation), and a paused alert drops to slate.
                    val alertTones = listOf(
                        b.violet to b.onViolet, b.teal to b.onTeal, b.plum to b.onPlum,
                        b.navyTile to b.onNavy, b.rose to b.onRose, b.rust to b.onRust,
                        b.olive to b.onOlive, b.slate to b.onSlate,
                    )
                    alerts.forEachIndexed { index, alert ->
                        val meta = TRACKED_PAIRS.firstOrNull { it.pair == alert.pair || it.symbol == alert.symbol }
                        val live = quotes[alert.symbol]?.price ?: alert.currentPrice?.takeIf { it > 0.0 }
                        val dist = live?.let { abs(alert.target - it) }
                        val fixed = meta?.fixed ?: 2
                        val enabled = alert.enabled == 1
                        val dirLabel = if (alert.state.equals("down", ignoreCase = true)) "BELOW" else "ABOVE"
                        val tileTone = if (enabled) alertTones[index % alertTones.size] else b.slate to b.onSlate
                        val tileColor = tileTone.first
                        val tileInk = tileTone.second
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(22.dp))
                                .background(tileColor)
                                .clickable { openEditor(alert) }
                                .padding(horizontal = 14.dp, vertical = 13.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            BentoFlowerMark(
                                size = 46.dp,
                                color = if (enabled) tileInk else b.onSlate.copy(alpha = 0.35f),
                                glyph = bentoPairGlyph(alert.symbol, alert.pair),
                                glyphColor = tileColor,
                                // The silhouette rotates with the seat too, so
                                // two cards on one pair still read differently.
                                shape = listOf(
                                    BentoBadgeShape.CLOUD, BentoBadgeShape.SQUIRCLE,
                                    BentoBadgeShape.FLOWER, BentoBadgeShape.DIAMOND,
                                )[index % 4],
                            )
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    alert.pair,
                                    fontFamily = Dossier.fonts.spaceGrotesk,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 16.sp,
                                    color = tileInk,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                    Text(
                                        dirLabel,
                                        fontFamily = Dossier.fonts.jetbrainsMono,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 10.sp,
                                        color = if (enabled) b.accent else tileInk.copy(alpha = 0.6f),
                                    )
                                    Text(
                                        "%.${fixed}f".format(Locale.US, alert.target) +
                                            (dist?.let { " · %.${fixed}f away".format(Locale.US, it) } ?: ""),
                                        fontFamily = Dossier.fonts.jetbrainsMono,
                                        fontSize = 10.5.sp,
                                        color = tileInk.copy(alpha = 0.82f),
                                        maxLines = 1,
                                    )
                                }
                                BentoChip(alert.channel.ifBlank { "Phone" }, sm = true)
                                if (alert.note.isNotBlank()) {
                                    Text(
                                        alert.note,
                                        fontFamily = Dossier.fonts.inter,
                                        fontSize = 12.sp,
                                        color = tileInk.copy(alpha = 0.82f),
                                    )
                                }
                            }
                            BentoToggle(enabled, { toggle(alert, it) })
                            // Deletion asks first: the trash circle only parks
                            // the row in `pendingDeleteAlert`; the shared
                            // confirm dialog carries out the removal.
                            BentoCircleButton(
                                "trash",
                                { pendingDeleteAlert = alert },
                                size = 34.dp,
                                variant = BentoCircleVariant.PLAIN,
                            )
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
                        BentoFlowerMark(size = 42.dp, color = b.accent, glyph = bentoPairGlyph(pair.symbol, pair.pair), glyphColor = b.onAccent, shape = BentoBadgeShape.SQUIRCLE)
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
                            trailingIcon = if (pair == option) ({ BentoTickMark(size = 24.dp) }) else null,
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
                // The level is the sheet's number tile: tinted wash, its own
                // badge, a mono value and a −/+ pair — the same tile the web
                // document prints for entry, stop, target and exit.
                BentoNumberTile(
                    label = "Level",
                    value = target,
                    onValueChange = { target = it },
                    icon = "target",
                    tint = BentoTint.LILAC,
                    step = if (pair.fixed >= 4) 0.0010 else 0.50,
                    onStep = { delta ->
                        target = "%.${pair.fixed}f".format(
                            Locale.US,
                            ((target.toDoubleOrNull() ?: currentPrice ?: 0.0) + delta).coerceAtLeast(0.0),
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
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
            BentoInput(note, { note = it.take(500) }, "Note", placeholder = "Why this level?", iconSize = 34.dp)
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
                        // Ask before the phone forgets the level: the editor
                        // closes and the shared confirm dialog takes over.
                        editingAlert?.let { pendingDeleteAlert = it }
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

    pendingDeleteAlert?.let { alert ->
        DossierConfirmDialog(
            title = "Delete alert",
            message = "Delete the ${alert.pair.ifBlank { "alert" }} level? The phone forgets it right away. This cannot be undone.",
            confirmLabel = "Delete alert",
            onConfirm = {
                viewModel.delete(alert.id)
                pendingDeleteAlert = null
            },
            onDismiss = { pendingDeleteAlert = null },
        )
    }
    if (pendingDeleteAll) {
        DossierConfirmDialog(
            title = "Delete all alerts",
            message = "Every armed and paused level on the phone is removed at once. This cannot be undone.",
            confirmLabel = "Delete all ${alerts.size}",
            onConfirm = {
                viewModel.deleteAll()
                pendingDeleteAll = false
            },
            onDismiss = { pendingDeleteAll = false },
        )
    }
}
