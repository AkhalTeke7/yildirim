package com.pricealert.dossier.ui.bento

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.pricealert.dossier.alert.StructureCodec
import com.pricealert.dossier.alert.StructureConfirmationConfig
import com.pricealert.dossier.data.AppSettings
import com.pricealert.dossier.data.TRACKED_PAIRS
import com.pricealert.dossier.data.admin.InboxStore
import com.pricealert.dossier.data.ai.PROVIDER_CATALOG
import com.pricealert.dossier.data.checklist.PreTradeChecklist
import com.pricealert.dossier.data.db.AlertEntity
import com.pricealert.dossier.data.db.ChartIndicatorEntity
import com.pricealert.dossier.data.db.IndicatorScriptEntity
import com.pricealert.dossier.data.db.TradeEntity
import com.pricealert.dossier.data.local.ChartPaneLayout
import com.pricealert.dossier.data.local.DEFAULT_CHART_INTERVAL
import com.pricealert.dossier.remote.RemoteFeatures
import com.pricealert.dossier.ui.common.DossierConfirmDialog
import com.pricealert.dossier.ui.markets.CHART_BACKGROUNDS
import com.pricealert.dossier.ui.markets.ChartCommand
import com.pricealert.dossier.ui.markets.DrawingTool
import com.pricealert.dossier.ui.markets.MarketsViewModel
import com.pricealert.dossier.ui.markets.chartSkinOptions
import com.pricealert.dossier.ui.nav.AppViewModel
import com.pricealert.dossier.ui.theme.Dossier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.ZoneId
import java.util.Date
import java.util.Locale
import com.pricealert.dossier.data.sessions.MarketSessions

/**
 * Everything a Bento route needs to reach its complete capability surface.
 *
 * The scope is provided once above the NavHost. It keeps every native Bento
 * control against the *same* hoisted ViewModels as the tiles above, so no route
 * creates a second copy of the phone state and no route has to fall back to the
 * Classic UI. The Classic screens are no longer mounted inside Bento at all:
 * a "console from the previous style" is exactly what the follow-up report
 * rejected. The live chart card (`BentoChartWorkspace` -> `MarketCard`) and
 * complete journal editor form are shared components, not second shells.
 */
data class BentoWorkspaceScope(
    val viewModels: BentoViewModels,
    val settings: AppSettings,
    val appViewModel: AppViewModel,
    val onNavigate: (String) -> Unit,
)

val LocalBentoWorkspaceScope = staticCompositionLocalOf<BentoWorkspaceScope?> { null }

private data class BentoWorkspaceCopy(val title: String, val caption: String)

private fun bentoWorkspaceCopy(route: String): BentoWorkspaceCopy = when (route) {
    "markets" -> BentoWorkspaceCopy(
        "Market controls",
        "Panes, timeframes, bars, drawings, refresh, hidden instruments and every chart action.",
    )
    "alerts" -> BentoWorkspaceCopy(
        "Alert controls",
        "Edit, conditions, notification permission, armed levels and trigger history.",
    )
    "journal" -> BentoWorkspaceCopy(
        "Dossier controls",
        "Folders, strategies, search, duplicate, import, export, share and clear all.",
    )
    "analysis" -> BentoWorkspaceCopy(
        "Analysis controls",
        "Live / Backtest / All, every filter, month navigation and trade details.",
    )
    "chart-style" -> BentoWorkspaceCopy(
        "Chart setup controls",
        "Skins, backgrounds, candle parts, pinned tools and hidden instruments.",
    )
    "indicators" -> BentoWorkspaceCopy(
        "Pine controls",
        "Library, attach, detach, visibility, settings, code editor and file import.",
    )
    "checklist" -> BentoWorkspaceCopy(
        "Checklist controls",
        "Ticks, reset, pair / setup / timeframe and editing the whole sheet.",
    )
    "sessions" -> BentoWorkspaceCopy(
        "Trading hours",
        "Clock, overlap, every session row and the day's note.",
    )
    "news" -> BentoWorkspaceCopy(
        "Calendar controls",
        "Week navigation, impact / country filters, refresh and day details.",
    )
    "ai" -> BentoWorkspaceCopy(
        "AI controls",
        "Skills, thread, streaming answers, proposed alerts and a new chat.",
    )
    "settings" -> BentoWorkspaceCopy(
        "Settings controls",
        "Themes, bots, providers, custom skills and hidden instruments.",
    )
    "inbox" -> BentoWorkspaceCopy(
        "Announcement controls",
        "Read, mark, clear, notification permission and receipt tracking.",
    )
    "feedback" -> BentoWorkspaceCopy(
        "Feedback controls",
        "Report type, message, screenshot, clipboard and delivery.",
    )
    "server" -> BentoWorkspaceCopy(
        "Desktop mode controls",
        "Start / stop, port, hostname, pairing, auto-start and paired browsers.",
    )
    "capabilities" -> BentoWorkspaceCopy(
        "Endpoint registry",
        "Search every GET, POST, PUT and DELETE endpoint served by the phone.",
    )
    else -> BentoWorkspaceCopy("Workspace", "All controls for this section.")
}

/**
 * The bottom of each Bento page is a real Bento tile with native controls, not
 * a Classic screen wrapped in a coloured box and not an "Expand" escape hatch.
 * Every control here calls the hoisted phone ViewModels directly, so a disabled
 * feature, a validation error, a permission result and a data mutation behave
 * exactly as they do in Classic.
 */
@Composable
fun BentoCapabilityWorkspace(route: String, modifier: Modifier = Modifier) {
    val scope = LocalBentoWorkspaceScope.current ?: return
    val key = bentoRouteFor(route)
    val copy = bentoWorkspaceCopy(key)
    val b = Dossier.bento

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                BentoLabel(copy.title)
                BentoHint(copy.caption)
            }
            BentoGlyph("grid", size = 20.dp, tint = b.accent)
        }
        when (key) {
            "markets" -> BentoMarketControls(scope)
            "alerts" -> BentoAlertControls(scope)
            "journal" -> BentoJournalControls(scope)
            "analysis" -> BentoAnalysisControls(scope)
            "chart-style" -> BentoChartStyleControls(scope)
            "indicators" -> BentoIndicatorControls(scope)
            "checklist" -> BentoChecklistControls(scope)
            "sessions" -> BentoSessionsControls()
            "news" -> BentoNewsControls(scope)
            "ai" -> BentoAiControls(scope)
            "settings" -> BentoSettingsControls(scope)
            "inbox" -> BentoInboxControls(scope)
            "feedback" -> BentoFeedbackControls(scope)
            "server" -> BentoServerControls(scope)
            "capabilities" -> BentoEndpointRegistry()
            else -> BentoHint("Every control for this section is on the tiles above.")
        }
    }
}

/* ------------------------------------------------------------------ helpers */

@Composable
private fun BentoActionChips(actions: List<Pair<String, () -> Unit>>) {
    BentoScrollRow {
        actions.forEach { (label, action) -> BentoChip(label, sm = true, onClick = action) }
    }
}

/** A single-choice timeframe bar — every chip the same weight, 1M to 1H. */
@Composable
private fun BentoConfirmTimeframes(title: String, selected: Int, onSelect: (Int) -> Unit) {
    BentoLabel(title)
    BentoScrollRow {
        listOf(1, 3, 5, 15, 30, 60).forEach { minutes ->
            BentoChip(
                if (minutes >= 60) "${minutes / 60}H" else "${minutes}M",
                active = selected == minutes,
                sm = true,
                onClick = { onSelect(minutes) },
            )
        }
    }
}

/** A labelled switch: the title and its explanation on the left, the toggle right. */
@Composable
private fun BentoConfirmSwitch(
    title: String,
    detail: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                title,
                fontFamily = Dossier.fonts.inter,
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp,
                color = Dossier.bento.ink,
            )
            BentoHint(detail)
        }
        BentoToggle(checked, onChange)
    }
}

@Composable
private fun BentoControlGroup(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(Dossier.bento.surface2)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        BentoLabel(title)
        content()
    }
}

@Composable
private fun BentoNotice(text: String) {
    if (text.isBlank()) return
    BentoTileCard(wide = true, tone = BentoTone.LIME, pad = BentoPad.SMALL) { BentoHint(text) }
}

/* ------------------------------------------------------------------ Markets */

@Composable
private fun BentoMarketControls(scope: BentoWorkspaceScope) {
    val vm = scope.viewModels.markets
    val markets by vm.state.collectAsState()
    val chart by vm.chartState.collectAsState()
    val layout by vm.paneLayout.collectAsState()
    val settings by vm.settings.collectAsState()
    val context = LocalContext.current
    val b = Dossier.bento
    var notice by remember { mutableStateOf("") }
    var alertSheet by remember { mutableStateOf(false) }

    BentoControlGroup("Watchlist · tap to open on the shared chart") {
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(max = 240.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            markets.take(14).forEach { market ->
                BentoListRow(onClick = {
                    vm.selectChart(market.symbol, chart.interval.ifBlank { DEFAULT_CHART_INTERVAL })
                    notice = "${market.pair} opened on the chart"
                }) {
                    BentoGlyph("trend", size = 18.dp, tint = b.accent)
                    Column(Modifier.weight(1f)) {
                        Text(market.pair, fontFamily = Dossier.fonts.spaceGrotesk,
                            fontWeight = FontWeight.Bold, fontSize = 14.sp, color = b.ink)
                        BentoMono(market.symbol, color = b.inkDim)
                    }
                    BentoMono(market.quote?.display ?: "—", color = b.accent)
                }
            }
        }
    }

    BentoControlGroup("Pane layout") {
        BentoActionChips(ChartPaneLayout.entries.map { entry ->
            entry.label to { vm.setPaneLayout(entry); notice = "${entry.label} selected" }
        })
        BentoHint("Current: ${layout.label}")
    }

    BentoControlGroup("Timeframe · bars · chart actions") {
        BentoActionChips(listOf(
            "1m" to { vm.selectChart(chart.symbol.ifBlank { "OANDA:XAUUSD" }, "1") },
            "5m" to { vm.selectChart(chart.symbol.ifBlank { "OANDA:XAUUSD" }, "5") },
            "15m" to { vm.selectChart(chart.symbol.ifBlank { "OANDA:XAUUSD" }, DEFAULT_CHART_INTERVAL) },
            "1h" to { vm.selectChart(chart.symbol.ifBlank { "OANDA:XAUUSD" }, "60") },
            "300 bars" to { vm.setRequestedBars(300) },
            "1000 bars" to { vm.setRequestedBars(1000) },
            "5000 bars" to { vm.setRequestedBars(5000) },
        ))
        BentoActionChips(listOf(
            "Tools" to { vm.requestChartCommand(ChartCommand.OPEN_TOOLS) },
            "Alert line" to { vm.requestChartCommand(ChartCommand.ARM_ALERT_LINE) },
            "Fullscreen" to { vm.requestChartCommand(ChartCommand.OPEN_FULLSCREEN) },
            "Journal" to { vm.requestChartCommand(ChartCommand.OPEN_JOURNAL) },
            "Style" to { vm.requestChartCommand(ChartCommand.OPEN_STYLE) },
            "Replay" to { vm.requestChartCommand(ChartCommand.OPEN_REPLAY) },
            "Refresh" to { vm.refresh(); notice = "Quotes refreshed" },
            "New chart alert" to { alertSheet = true },
        ))
    }

    BentoControlGroup("Pinned drawing tools") {
        BentoActionChips(DrawingTool.entries.filter { it != DrawingTool.NONE }.map { tool ->
            tool.label to {
                vm.togglePinnedTool(tool)
                notice = "${tool.label} toggled on the chart rail"
            }
        })
        BentoHint("${settings.pinnedDrawingTools.split(',').map(String::trim).filter(String::isNotEmpty).size} pinned")
    }

    BentoControlGroup("Hidden instruments") {
        BentoActionChips(TRACKED_PAIRS.map { meta ->
            val hidden = meta.symbol in settings.hiddenPairs
            (if (hidden) "Show ${meta.pair}" else "Hide ${meta.pair}") to {
                val next = if (hidden) settings.hiddenPairs - meta.symbol else settings.hiddenPairs + meta.symbol
                scope.appViewModel.setHiddenPairs(next)
                notice = "Watchlist updated"
            }
        })
    }

    BentoNotice(notice)

    if (alertSheet) {
        BentoChartAlertSheet(vm, chart.symbol, onDismiss = { alertSheet = false }) { text ->
            notice = text
        }
    }
}

@Composable
private fun BentoChartAlertSheet(
    vm: MarketsViewModel,
    symbol: String,
    onDismiss: () -> Unit,
    onNotice: (String) -> Unit,
) {
    val pair = TRACKED_PAIRS.firstOrNull { symbol.contains(it.symbol, ignoreCase = true) }?.pair
        ?: TRACKED_PAIRS.first().pair
    var target by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var channel by remember { mutableStateOf("Phone") }
    BentoSheet("Alert from the chart", "Create & Track Alerts", onDismiss) {
        BentoInput(target, { target = it }, "Target price", placeholder = "4075.00")
        BentoTextArea(note, { note = it.take(500) }, "Note", placeholder = "Why this level?")
        BentoScrollRow {
            listOf("Phone", "Telegram", "Bale").forEach { name ->
                BentoChip(name, active = channel == name, sm = true, onClick = { channel = name })
            }
        }
        BentoPillButton("Arm alert", {
            vm.createChartAlert(pair, target, note, channel, StructureConfirmationConfig.MODE_NONE) { ok, message ->
                onNotice(message)
                if (ok) onDismiss()
            }
        }, Modifier.fillMaxWidth(), BentoButtonVariant.ACTION, "bell",
            enabled = target.isNotBlank())
    }
}

/* ------------------------------------------------------------------- Alerts */

@Composable
private fun BentoAlertControls(scope: BentoWorkspaceScope) {
    val vm = scope.viewModels.alerts
    val alerts by vm.alerts.collectAsState()
    val triggered by vm.triggered.collectAsState()
    val message by vm.message.collectAsState()
    val busy by vm.busy.collectAsState()
    val context = LocalContext.current
    var notice by remember { mutableStateOf("") }
    var hasNotifPermission by remember {
        mutableStateOf(
            if (Build.VERSION.SDK_INT >= 33) {
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                    PackageManager.PERMISSION_GRANTED
            } else true
        )
    }
    val notifLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> hasNotifPermission = granted }
    var editing by remember { mutableStateOf<AlertEntity?>(null) }
    var details by remember { mutableStateOf<AlertEntity?>(null) }

    LaunchedEffect(Unit) { vm.startMonitoring() }

    message?.let { BentoNotice(it) }
    BentoNotice(notice)

    BentoControlGroup("Engine & permissions") {
        BentoActionChips(listOf(
            "Check targets" to { vm.checkNow() },
            "Test phone sound" to { vm.testSound() },
            "Dismiss message" to { vm.clearMessage() },
        ))
        if (!hasNotifPermission && Build.VERSION.SDK_INT >= 33) {
            BentoHint("Notifications are off — crossed targets cannot ring the full-screen alarm.")
            BentoPillButton("Enable notifications", {
                notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }, Modifier.fillMaxWidth(), BentoButtonVariant.VIOLET, "bell")
        } else {
            BentoHint("Notification permission granted.")
        }
    }

    BentoControlGroup("Armed alerts · ${alerts.size}") {
        if (alerts.isEmpty()) BentoHint("No alerts yet — use New alert above.")
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(max = 320.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            alerts.forEach { alert ->
                BentoListRow {
                    Column(Modifier.weight(1f)) {
                        Text(alert.pair, fontFamily = Dossier.fonts.spaceGrotesk,
                            fontWeight = FontWeight.Bold, fontSize = 14.sp, color = Dossier.bento.ink)
                        BentoHint("${if (alert.state == "up") "ABOVE" else "BELOW"} " +
                            alert.targetInputValue.ifBlank { alert.target.toString() } +
                            " · ${alert.channel} · ${if (alert.enabled == 1) "armed" else "paused"}")
                    }
                    BentoChip("Edit", sm = true, onClick = { editing = alert })
                    BentoChip("Details", sm = true, onClick = { details = alert })
                    BentoChip("Delete", sm = true, onClick = { vm.delete(alert.id) })
                }
            }
        }
    }

    BentoControlGroup("Trigger history · ${triggered.size}") {
        if (triggered.isEmpty()) BentoHint("No triggered levels yet.")
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(max = 200.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            triggered.take(30).forEach { hit ->
                BentoListRow {
                    Column(Modifier.weight(1f)) {
                        BentoLabel(hit.pair)
                        BentoHint("${hit.target} · ${hit.source} · ${hit.triggeredAt}\n" + hit.note.ifBlank { "Target crossed" })
                    }
                }
            }
        }
    }

    if (busy) BentoHint("Working…")

    editing?.let { alert ->
        BentoAlertEditSheet(alert, vm::save, onDismiss = { editing = null }) { text ->
            notice = text
        }
    }
    details?.let { alert ->
        BentoAlertDetailsSheet(alert, onDismiss = { details = null })
    }
}

@Composable
private fun BentoAlertEditSheet(
    alert: AlertEntity,
    save: (
        String?, String, String, String, String,
        StructureConfirmationConfig, String, () -> Unit
    ) -> Unit,
    onDismiss: () -> Unit,
    onNotice: (String) -> Unit,
) {
    var pair by remember(alert.id) { mutableStateOf(alert.pair) }
    var target by remember(alert.id) { mutableStateOf(alert.targetInputValue.ifBlank { alert.target.toString() }) }
    var note by remember(alert.id) { mutableStateOf(alert.note) }
    var channel by remember(alert.id) { mutableStateOf(alert.channel) }
    var config by remember(alert.id) { mutableStateOf(StructureCodec.config(alert.confirmationConfig)) }
    var mode by remember(alert.id) { mutableStateOf(alert.confirmationMode) }
    BentoSheet("Edit alert", "Create & Track Alerts", onDismiss) {
        BentoScrollRow {
            TRACKED_PAIRS.forEach { meta ->
                BentoChip(meta.pair, active = pair == meta.pair, sm = true,
                    onClick = { pair = meta.pair })
            }
        }
        BentoInput(target, { target = it }, "Target price", placeholder = "4075.00")
        BentoTextArea(note, { note = it.take(500) }, "Custom note", placeholder = "good for sell")
        BentoMono("${note.length} / 500")
        BentoScrollRow {
            listOf("Phone", "Telegram", "Bale").forEach { name ->
                BentoChip(name, active = channel == name, sm = true, onClick = { channel = name })
            }
        }
        // Confirmation: the same model the browser edits — mode chips, the
        // structure switches and every number on the approved field tile — so a
        // trigger can be configured here and not only in the web dashboard.
        BentoLabel("Confirmation")
        BentoScrollRow {
            val plain = mode == StructureConfirmationConfig.MODE_NONE
            BentoChip("Immediate", active = plain, sm = true, onClick = {
                mode = StructureConfirmationConfig.MODE_NONE
                config = StructureConfirmationConfig()
            })
            BentoChip("MSS", active = !plain && config.enableMss, sm = true, onClick = {
                val next = !(!plain && config.enableMss)
                config = config.copy(enableMss = next)
                mode = if (next || config.enableFvg || config.enableIfvg) {
                    StructureConfirmationConfig.MODE_MSS_1M
                } else StructureConfirmationConfig.MODE_NONE
            })
            BentoChip("FVG", active = !plain && config.enableFvg, sm = true, onClick = {
                val next = !(!plain && config.enableFvg)
                config = config.copy(enableFvg = next)
                mode = if (next || config.enableMss || config.enableIfvg) {
                    StructureConfirmationConfig.MODE_MSS_1M
                } else StructureConfirmationConfig.MODE_NONE
            })
            BentoChip("iFVG", active = !plain && config.enableIfvg, sm = true, onClick = {
                val next = !(!plain && config.enableIfvg)
                config = config.copy(enableIfvg = next)
                mode = if (next || config.enableMss || config.enableFvg) {
                    StructureConfirmationConfig.MODE_MSS_1M
                } else StructureConfirmationConfig.MODE_NONE
            })
            BentoChip("RSI", active = !plain && config.enableRsi, sm = true, onClick = {
                val next = !(!plain && config.enableRsi)
                config = config.copy(enableRsi = next, enableMss = config.enableMss || next)
                mode = if (config.enableMss || config.enableFvg || config.enableIfvg) {
                    StructureConfirmationConfig.MODE_MSS_1M
                } else StructureConfirmationConfig.MODE_NONE
            })
        }
        if (mode == StructureConfirmationConfig.MODE_MSS_1M) {
            if (config.enableMss) {
                BentoConfirmTimeframes("MSS timeframe", config.mssTimeframe) {
                    config = config.copy(mssTimeframe = it)
                }
                BentoConfirmSwitch("Require FVG for shift", "The breakout leg must leave a gap",
                    config.requireDisplacement) { config = config.copy(requireDisplacement = it) }
                if (config.mssTimeframe != 5) {
                    BentoConfirmSwitch("Also confirm 5M MSS", "Wait for the 5M swing to break too",
                        config.requireMss5m) { config = config.copy(requireMss5m = it) }
                }
                BentoConfirmSwitch("Require 5M FVG", "A closed 5M reversal gap is needed",
                    config.requireFvg5m) { config = config.copy(requireFvg5m = it) }
                BentoConfirmSwitch("Require RSI cross", "Wilder RSI must cross its level",
                    config.enableRsi) { config = config.copy(enableRsi = it) }
                if (config.enableRsi) {
                    BentoConfirmTimeframes("RSI timeframe", config.rsiTimeframe) {
                        config = config.copy(rsiTimeframe = it)
                    }
                    BentoInput(config.rsiLength.toString(),
                        { value -> value.toIntOrNull()?.let { config = config.copy(rsiLength = it.coerceIn(2, 200)) } },
                        "RSI period", placeholder = "14", iconSize = 34.dp)
                    BentoInput(config.rsiBullLevel.toString(),
                        { value -> value.toDoubleOrNull()?.let { config = config.copy(rsiBullLevel = it.coerceIn(0.0, 100.0)) } },
                        "RSI buy at", placeholder = "50", iconSize = 34.dp)
                    BentoInput(config.rsiBearLevel.toString(),
                        { value -> value.toDoubleOrNull()?.let { config = config.copy(rsiBearLevel = it.coerceIn(0.0, 100.0)) } },
                        "RSI sell at", placeholder = "50", iconSize = 34.dp)
                }
                BentoInput(config.zoneRadius.toString(),
                    { value -> value.toDoubleOrNull()?.let { config = config.copy(zoneRadius = it.coerceAtLeast(0.0)) } },
                    "Zone radius", placeholder = "0", iconSize = 34.dp)
                BentoInput(config.pivotLength.toString(),
                    { value -> value.toIntOrNull()?.let { config = config.copy(pivotLength = it.coerceIn(1, 50)) } },
                    "Pivot length", placeholder = "5", iconSize = 34.dp)
                BentoInput(config.minPivotAtr.toString(),
                    { value -> value.toDoubleOrNull()?.let { config = config.copy(minPivotAtr = it.coerceAtLeast(0.0)) } },
                    "Min pivot separation · ATR", placeholder = "0.75", iconSize = 34.dp)
                BentoInput(config.minPivotBars.toString(),
                    { value -> value.toIntOrNull()?.let { config = config.copy(minPivotBars = it.coerceAtLeast(1)) } },
                    "Min pivot separation · bars", placeholder = "5", iconSize = 34.dp)
                BentoInput(config.minBreakAtr.toString(),
                    { value -> value.toDoubleOrNull()?.let { config = config.copy(minBreakAtr = it.coerceAtLeast(0.0)) } },
                    "Min break distance · ATR", placeholder = "0.1", iconSize = 34.dp)
                BentoInput(config.displacementLookback.toString(),
                    { value -> value.toIntOrNull()?.let { config = config.copy(displacementLookback = it.coerceAtLeast(1)) } },
                    "FVG displacement lookback", placeholder = "10", iconSize = 34.dp)
            }
            if (config.enableFvg) {
                BentoConfirmTimeframes("FVG timeframe", config.fvgTimeframe) {
                    config = config.copy(fvgTimeframe = it)
                }
            }
            if (config.enableIfvg) {
                BentoConfirmTimeframes("iFVG timeframe", config.ifvgTimeframe) {
                    config = config.copy(ifvgTimeframe = it)
                }
            }
            BentoHint(config.summary())
        }
        BentoPillButton("Update alert", {
            save(alert.id, pair, target, note, channel, config, mode) {
                onNotice("Alert updated")
                onDismiss()
            }
        }, Modifier.fillMaxWidth(), BentoButtonVariant.ACTION, "check",
            enabled = target.isNotBlank())
    }
}

@Composable
private fun BentoAlertDetailsSheet(alert: AlertEntity, onDismiss: () -> Unit) {
    val config = remember(alert.confirmationConfig) { StructureCodec.config(alert.confirmationConfig) }
    BentoSheet(alert.pair, "Alert details", onDismiss) {
        BentoControlGroup("Target") {
            BentoValue(alert.targetInputValue.ifBlank { alert.target.toString() }, fontSize = 26.sp)
        }
        BentoControlGroup("Channel") { BentoValue(alert.channel, fontSize = 20.sp) }
        BentoControlGroup("Condition") {
            BentoValue(
                if (alert.confirmationMode == StructureConfirmationConfig.MODE_MSS_1M) config.summary() else "None",
                fontSize = 18.sp,
            )
        }
        BentoControlGroup("State") {
            BentoValue(if (alert.enabled != 1) "Paused" else alert.state.uppercase(), fontSize = 18.sp)
            BentoHint(if (alert.armedAt > 0) alert.lastStructureEvent.ifBlank { "Zone reached" } else "Waiting for zone")
        }
        BentoControlGroup("Note") { BentoHint(alert.note.ifBlank { "—" }) }
    }
}

/* ------------------------------------------------------------------ Journal */

@Composable
private fun BentoJournalControls(scope: BentoWorkspaceScope) {
    val vm = scope.viewModels.journal
    val trades by vm.trades.collectAsState()
    val folders by vm.folders.collectAsState()
    val strategies by vm.strategies.collectAsState()
    val filters by vm.filters.collectAsState()
    val context = LocalContext.current
    val coroutine = rememberCoroutineScope()
    var notice by remember { mutableStateOf("") }
    var folderDraft by remember { mutableStateOf("") }
    var strategyDraft by remember { mutableStateOf("") }
    var confirmClear by remember { mutableStateOf(false) }
    var pendingFolder by remember { mutableStateOf<String?>(null) }
    var pendingStrategy by remember { mutableStateOf<String?>(null) }
    var pendingTrade by remember { mutableStateOf<TradeEntity?>(null) }

    val createDocument = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) coroutine.launch {
            runCatching {
                val json = vm.exportJson(filters.journal.ifBlank { "all" })
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray(Charsets.UTF_8)) }
                        ?: error("Could not create the export file")
                }
                notice = "Exported yildirim-journal.json ✓"
            }.onFailure { notice = "Export failed: ${it.message ?: "unknown error"}" }
        }
    }
    val openDocument = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) coroutine.launch {
            runCatching {
                val text = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                        ?: error("Could not read the selected file")
                }
                val result = vm.importJson(text)
                notice = "Import: +${result.added} new · ${result.skipped} skipped · ${result.strategiesAdded} strategies ✓"
            }.onFailure { notice = "Import failed: ${it.message ?: "invalid backup"}" }
        }
    }

    BentoNotice(notice)

    BentoControlGroup("Search & filters") {
        BentoInput(filters.search, { value -> vm.setFilters(filters.copy(search = value)) },
            "Search notes / tags", placeholder = "tag:breakout -news")
        BentoActionChips(listOf(
            "All journals" to { vm.setFilters(filters.copy(journal = "")) },
            "Live" to { vm.setFilters(filters.copy(journal = "live")) },
            "Backtest" to { vm.setFilters(filters.copy(journal = "backtest")) },
            "Clear filters" to { vm.setFilters(com.pricealert.dossier.ui.journal.JournalFilters(journal = "")) },
        ))
    }

    BentoControlGroup("Folders · ${folders.size}") {
        BentoInput(folderDraft, { folderDraft = it }, "New folder", placeholder = "November", compact = true, trailing = {
            BentoInlineAdd("Add folder", {
                vm.createFolder(folderDraft.trim())
                notice = "Folder created"
                folderDraft = ""
            }, enabled = folderDraft.isNotBlank())
        })
        BentoActionChips(folders.map { folder ->
            folder.name to { vm.setFilters(filters.copy(journal = folder.id)) }
        })
        BentoActionChips(folders.filter { it.builtin == 0 }.map { folder ->
            "Delete ${folder.name}" to { pendingFolder = folder.id }
        })
    }

    BentoControlGroup("Strategies · ${strategies.size}") {
        BentoInput(strategyDraft, { strategyDraft = it }, "New strategy", placeholder = "BOS retest", compact = true, trailing = {
            BentoInlineAdd("Add strategy", {
                vm.addStrategy(strategyDraft.trim())
                notice = "Strategy added"
                strategyDraft = ""
            }, enabled = strategyDraft.isNotBlank())
        })
        BentoActionChips(strategies.map { entity ->
            "Remove ${entity.name}" to { pendingStrategy = entity.name }
        })
    }

    BentoControlGroup("Backup & share") {
        BentoActionChips(listOf(
            "Export JSON" to { createDocument.launch("yildirim-journal.json") },
            "Import JSON" to { openDocument.launch(arrayOf("application/json", "text/plain")) },
            "Analyze" to { scope.onNavigate("analysis") },
            "Clear all" to { confirmClear = true },
        ))
        BentoPillButton("Share the latest dossier", {
            val latest = trades.maxByOrNull { it.createdAt }
            if (latest == null) {
                notice = "No dossier to share yet"
            } else {
                val text = "${latest.pair} · ${latest.direction} · ${latest.result} ${latest.pnl}\n" +
                    "${latest.strategy}\n${latest.note}"
                val intent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(android.content.Intent.EXTRA_TEXT, text)
                    putExtra(android.content.Intent.EXTRA_SUBJECT, "Yildirim dossier · ${latest.pair}")
                }
                runCatching {
                    context.startActivity(android.content.Intent.createChooser(intent, "Share dossier"))
                }.onFailure { notice = "No app available to share the dossier" }
            }
        }, Modifier.fillMaxWidth(), BentoButtonVariant.GHOST, "send")
    }

    BentoControlGroup("Dossiers · ${trades.size}") {
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(max = 280.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            trades.take(40).forEach { trade ->
                BentoListRow {
                    Column(Modifier.weight(1f)) {
                        BentoLabel(trade.pair)
                        BentoHint("${trade.result} ${trade.pnl} · ${trade.strategy}")
                    }
                    BentoChip("Edit", sm = true, onClick = {
                        vm.requestEdit(trade.id)
                        notice = "Dossier opened in the editor"
                    })
                    BentoChip("Duplicate", sm = true, onClick = { vm.duplicateTrade(trade) })
                    BentoChip("Delete", sm = true, onClick = { pendingTrade = trade })
                }
            }
        }
    }

    if (confirmClear) {
        DossierConfirmDialog(
            title = "Clear all dossiers?",
            message = "This removes every local trade and its saved images. This cannot be undone.",
            confirmLabel = "Clear all",
            onConfirm = { vm.clearAll(); confirmClear = false; notice = "All dossiers cleared" },
            onDismiss = { confirmClear = false },
        )
    }
    pendingFolder?.let { id ->
        val name = folders.firstOrNull { it.id == id }?.name ?: "This journal"
        DossierConfirmDialog(
            title = "Delete “$name”?",
            message = "Trades in “$name” move to Live; no entries are deleted.",
            confirmLabel = "Delete journal",
            onConfirm = { vm.deleteFolder(id); pendingFolder = null; notice = "Folder deleted" },
            onDismiss = { pendingFolder = null },
        )
    }
    pendingStrategy?.let { name ->
        DossierConfirmDialog(
            title = "Remove this strategy?",
            message = "Trades filed under “$name” keep the name, but it will no longer be offered for new trades.",
            confirmLabel = "Remove",
            onConfirm = { vm.deleteStrategy(name); pendingStrategy = null; notice = "Strategy removed" },
            onDismiss = { pendingStrategy = null },
        )
    }
    pendingTrade?.let { trade ->
        DossierConfirmDialog(
            title = "Delete dossier",
            message = "Delete ${trade.pair.ifBlank { "this dossier" }}? This cannot be undone.",
            confirmLabel = "Delete",
            onConfirm = { vm.deleteTrade(trade); pendingTrade = null },
            onDismiss = { pendingTrade = null },
        )
    }
}

/* ----------------------------------------------------------------- Analysis */

@Composable
private fun BentoAnalysisControls(scope: BentoWorkspaceScope) {
    val vm = scope.viewModels.journal
    val filters by vm.filters.collectAsState()
    val trades by vm.trades.collectAsState()
    var notice by remember { mutableStateOf("") }
    BentoNotice(notice)
    BentoControlGroup("Mode & filters") {
        BentoActionChips(listOf(
            "Live" to { vm.setFilters(filters.copy(journal = "live")) },
            "Backtest" to { vm.setFilters(filters.copy(journal = "backtest")) },
            "All" to { vm.setFilters(filters.copy(journal = "")) },
            "Overview" to { scope.onNavigate("analysis/overview") },
            "Outcomes" to { scope.onNavigate("analysis/outcomes") },
            "Calendar" to { scope.onNavigate("analysis/calendar") },
            "Breakdown" to { scope.onNavigate("analysis/breakdown") },
            "Patterns" to { scope.onNavigate("analysis/patterns") },
        ))
        BentoInput(filters.search, { value -> vm.setFilters(filters.copy(search = value)) },
            "Search dossiers", placeholder = "pair, note or tag")
        BentoActionChips(listOf(
            "All outcomes" to { vm.setFilters(filters.copy(outcome = "")) },
            "Wins" to { vm.setFilters(filters.copy(outcome = "win")) },
            "Losses" to { vm.setFilters(filters.copy(outcome = "loss")) },
        ))
    }
    BentoControlGroup("Trade details · ${trades.size}") {
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(max = 220.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            trades.take(30).forEach { trade ->
                BentoListRow {
                    Column(Modifier.weight(1f)) {
                        BentoLabel(trade.pair)
                        BentoHint("${trade.result} ${trade.pnl} · ${trade.journalDate}")
                    }
                    BentoChip("Open", sm = true, onClick = {
                        vm.requestEdit(trade.id)
                        scope.onNavigate("journal")
                        notice = "Dossier opened in the journal"
                    })
                }
            }
        }
    }
}

/* -------------------------------------------------------------- Chart style */

@Composable
private fun BentoChartStyleControls(scope: BentoWorkspaceScope) {
    val vm = scope.viewModels.markets
    val settings by vm.settings.collectAsState()
    var notice by remember { mutableStateOf("") }
    BentoNotice(notice)
    BentoControlGroup("Surface") {
        BentoActionChips(chartSkinOptions().map { skin ->
            skin.id to { vm.setChartSkin(skin); notice = "${skin.id} applied" }
        })
        BentoActionChips(CHART_BACKGROUNDS.map { choice ->
            choice.label to { vm.setChartBackground(choice.color); notice = "${choice.label} background applied" }
        })
    }
    BentoControlGroup("Candle parts") {
        val appearance = settings.candleAppearance
        BentoCheckRow(appearance.previousClose, "Previous close", {
            vm.updateCandleAppearance { it.copy(previousClose = !it.previousClose) }
        })
        BentoCheckRow(appearance.showBody, "Body", {
            vm.updateCandleAppearance { it.copy(showBody = !it.showBody) }
        })
        BentoCheckRow(appearance.showBorder, "Border", {
            vm.updateCandleAppearance { it.copy(showBorder = !it.showBorder) }
        })
        BentoCheckRow(appearance.showWick, "Wick", {
            vm.updateCandleAppearance { it.copy(showWick = !it.showWick) }
        })
    }
    BentoControlGroup("Pinned tools & hidden instruments") {
        BentoActionChips(DrawingTool.entries.filter { it != DrawingTool.NONE }.map { tool ->
            tool.label to { vm.togglePinnedTool(tool) }
        })
        BentoActionChips(TRACKED_PAIRS.map { meta ->
            val hidden = meta.symbol in settings.hiddenPairs
            (if (hidden) "Show ${meta.pair}" else "Hide ${meta.pair}") to {
                val next = if (hidden) settings.hiddenPairs - meta.symbol else settings.hiddenPairs + meta.symbol
                scope.appViewModel.setHiddenPairs(next)
                notice = "Watchlist updated"
            }
        })
    }
}

/* --------------------------------------------------------------- Indicators */

@Composable
private fun BentoIndicatorControls(scope: BentoWorkspaceScope) {
    val vm = scope.viewModels.indicators
    val library by vm.library.collectAsState()
    val attached by vm.attached.collectAsState()
    val status by vm.status.collectAsState()
    val context = LocalContext.current
    var notice by remember { mutableStateOf(status) }
    var codeSheet by remember { mutableStateOf<ChartIndicatorEntity?>(null) }
    var draft by remember { mutableStateOf("") }
    var scriptName by remember { mutableStateOf("") }

    LaunchedEffect(status) { if (status.isNotBlank()) notice = status }

    val filePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val text = runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            }.getOrNull()
            if (text != null) {
                scriptName = uri.lastPathSegment?.substringBeforeLast('.') ?: "Imported indicator"
                vm.attachCode(scriptName, text, true)
                notice = "$scriptName imported and attached"
            } else notice = "The file could not be read"
        }
    }

    BentoNotice(notice)
    BentoControlGroup("Library · ${library.size}") {
        BentoActionChips(listOf(
            "Import .pine / .txt" to { filePicker.launch(arrayOf("text/plain", "*/*")) },
            "Save draft to library" to {
                vm.saveToLibrary(scriptName.ifBlank { "Untitled" }, draft.ifBlank { "//study(\"Untitled\")" })
                notice = "Script saved to the library"
            },
        ))
        BentoInput(scriptName, { scriptName = it }, "Script name", placeholder = "My study")
        BentoTextArea(draft, { draft = it }, "Pine code", placeholder = "//@version=5")
        BentoPillButton("Attach code to the chart", {
            vm.attachCode(scriptName.ifBlank { "Untitled" }, draft, false)
            notice = "Code attached"
        }, Modifier.fillMaxWidth(), BentoButtonVariant.ACTION, "plus",
            enabled = draft.isNotBlank())
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(max = 220.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            library.forEach { script ->
                BentoIndicatorLibraryRow(script, vm, onNotice = { notice = it })
            }
        }
    }

    BentoControlGroup("On chart · ${attached.size}") {
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(max = 260.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            attached.forEach { item ->
                BentoListRow {
                    Column(Modifier.weight(1f)) {
                        BentoLabel(item.title.ifBlank { item.scriptId.orEmpty() })
                        BentoHint("${item.symbol} · ${item.interval} · " +
                            if (item.visible) "visible" else "hidden")
                    }
                    BentoChip(if (item.visible) "Hide" else "Show", sm = true,
                        onClick = { vm.setVisible(item, !item.visible) })
                    BentoChip("Edit", sm = true, onClick = { codeSheet = item })
                    BentoChip("Detach", sm = true, onClick = { vm.detach(item) })
                }
            }
        }
    }

    codeSheet?.let { item ->
        var code by remember(item.id) { mutableStateOf(item.code) }
        BentoSheet("Edit study", item.title.ifBlank { "Pine" }, { codeSheet = null }) {
            BentoTextArea(code, { code = it }, "Pine code", placeholder = "//@version=5")
            BentoPillButton("Save code", {
                vm.updateCode(item, code)
                notice = "Study updated"
                codeSheet = null
            }, Modifier.fillMaxWidth(), BentoButtonVariant.ACTION, "check")
        }
    }
}

@Composable
private fun BentoIndicatorLibraryRow(
    script: IndicatorScriptEntity,
    vm: com.pricealert.dossier.ui.indicators.IndicatorsViewModel,
    onNotice: (String) -> Unit,
) {
    BentoListRow {
        Column(Modifier.weight(1f)) {
            BentoLabel(script.name)
            BentoMono("${"v${script.version}"} · ${script.id}", color = Dossier.bento.inkDim)
        }
        BentoChip("Attach", sm = true, onClick = {
            vm.attach(script)
            onNotice("${script.name} attached")
        })
        BentoChip("Delete", sm = true, onClick = {
            vm.deleteScript(script)
            onNotice("${script.name} removed")
        })
    }
}

/* ---------------------------------------------------------------- Checklist */

@Composable
private fun BentoChecklistControls(scope: BentoWorkspaceScope) {
    val vm = scope.viewModels.checklist
    val sheet by vm.sheet.collectAsState()
    val setups by vm.setups.collectAsState()
    var notice by remember { mutableStateOf("") }
    val view = remember(sheet) { PreTradeChecklist.view(sheet, TRACKED_PAIRS.firstOrNull()?.pair.orEmpty()) }
    BentoNotice(notice)
    BentoControlGroup("Sheet") {
        BentoActionChips(listOf(
            "Reset ticks" to { vm.reset(); notice = "Checklist reset" },
            "Restore defaults" to { vm.restoreDefaults(); notice = "Default questions restored" },
        ))
        BentoActionChips(TRACKED_PAIRS.take(6).map { meta ->
            meta.pair to { vm.setPair(meta.pair) }
        })
        BentoActionChips((setups.take(8) + listOf("15m", "5m", "1h")).map { value ->
            value to { vm.setSetup(value) }
        })
        BentoActionChips(listOf("1m", "5m", "15m", "1h", "4h", "1D").map { value ->
            value to { vm.setTimeframe(value) }
        })
    }
    BentoControlGroup("Questions · ${view.groups.sumOf { it.items.size }}") {
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(max = 300.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            view.groups.forEach { group ->
                BentoLabel(group.title)
                group.items.forEach { item ->
                    BentoCheckRow(item.id in group.checked, item.label, onToggle = {
                        vm.toggle(item.id)
                        notice = "Checklist updated"
                    })
                }
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}

/* ----------------------------------------------------------------- Sessions */

@Composable
private fun BentoSessionsControls() {
    var now by remember { mutableStateOf(Instant.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            kotlinx.coroutines.delay(30_000L)
            now = Instant.now()
        }
    }
    val view = remember(now) { MarketSessions.view(now, ZoneId.systemDefault()) }
    BentoControlGroup("Clock · ${view.zoneLabel} ${view.utcOffset}") {
        BentoValue(view.clock, fontSize = 30.sp)
        BentoHint(view.dateLabel)
        BentoHint("${view.overlap.label} · ${view.overlap.times}")
    }
    BentoControlGroup("Every session") {
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(max = 280.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            view.rows.forEach { row ->
                BentoListRow {
                    Column(Modifier.weight(1f)) {
                        BentoLabel(row.city)
                        BentoHint("${row.opensAt} – ${row.closesAt} · ${row.hint}")
                    }
                    BentoChip(if (row.openNow) "Open" else "Closed", active = row.openNow, sm = true)
                }
            }
        }
    }
    BentoHint(view.note)
}

/* --------------------------------------------------------------------- News */

@Composable
private fun BentoNewsControls(scope: BentoWorkspaceScope) {
    val vm = scope.viewModels.news
    val events by vm.events.collectAsState()
    val loading by vm.loading.collectAsState()
    val error by vm.error.collectAsState()
    val week by vm.weekOffset.collectAsState()
    var notice by remember { mutableStateOf("") }
    LaunchedEffect(Unit) { vm.refreshIfStale() }
    BentoNotice(error.orEmpty())
    BentoNotice(notice)
    BentoControlGroup("Week · ${vm.rangeLabel(week)}") {
        BentoActionChips(listOf(
            "This week" to { vm.followCalendar() },
            "Refresh" to { vm.load(); notice = "Calendar refreshed" },
        ))
        BentoHint(if (loading) "Loading events…" else "${events.size} events")
    }
    BentoControlGroup("Events") {
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(max = 280.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            events.take(40).forEach { event ->
                BentoListRow {
                    Column(Modifier.weight(1f)) {
                        BentoLabel(event.title)
                        BentoHint("${event.country} · impact ${event.importance} · " +
                            SimpleDateFormat("d MMM HH:mm", Locale.US).format(Date(event.time)))
                    }
                }
            }
        }
    }
}

/* ----------------------------------------------------------------------- AI */

@Composable
private fun BentoAiControls(scope: BentoWorkspaceScope) {
    val vm = scope.viewModels.ai
    val skills by vm.skills.collectAsState()
    val skillId by vm.skillId.collectAsState()
    val stream by vm.stream.collectAsState()
    val proposals by vm.proposals.collectAsState()
    val notice by vm.notice.collectAsState()
    var prompt by remember { mutableStateOf("") }
    var skillSheet by remember { mutableStateOf(false) }
    var skillName by remember { mutableStateOf("") }
    var skillPrompt by remember { mutableStateOf("") }
    notice?.let { BentoNotice(it) }
    BentoControlGroup("Skills") {
        BentoActionChips(skills.map { skill ->
            skill.name to { vm.selectSkill(skill.id) }
        } + listOf(
            "New chat" to { vm.newChat() },
            "New skill" to { skillSheet = true },
            "Settings" to { scope.onNavigate("settings") },
        ))
        BentoHint("Active: ${skills.firstOrNull { it.id == skillId }?.name ?: skillId}")
    }
    BentoControlGroup("Prompt") {
        BentoTextArea(prompt, { prompt = it }, "Ask the console", placeholder = "What changed on Gold?")
        BentoPillButton("Send", {
            vm.send(prompt)
            prompt = ""
        }, Modifier.fillMaxWidth(), BentoButtonVariant.ACTION, "send",
            enabled = prompt.isNotBlank() && !stream.sending)
        if (stream.text.isNotBlank()) BentoHint(stream.text.take(400))
        stream.error?.let { BentoNotice(it) }
    }
    BentoControlGroup("Proposed alerts · ${proposals.size}") {
        proposals.forEach { proposal ->
            BentoListRow {
                Column(Modifier.weight(1f)) {
                    BentoLabel("${proposal.pair} · ${proposal.level}")
                    BentoHint(proposal.note)
                }
                BentoChip("Save", sm = true, onClick = { vm.saveProposal(proposal.id) })
                BentoChip("Discard", sm = true, onClick = { vm.discardProposal(proposal.id) })
            }
        }
    }
    if (skillSheet) {
        BentoSheet("New skill", "AI Console · Dossier Mode", { skillSheet = false }) {
            BentoInput(skillName, { skillName = it }, "Name", placeholder = "Daily brief")
            BentoTextArea(skillPrompt, { skillPrompt = it }, "Instructions", placeholder = "You are…")
            BentoPillButton("Create skill", {
                vm.createSkill(skillName, "", "✦", skillPrompt)
                skillSheet = false
                skillName = ""
                skillPrompt = ""
            }, Modifier.fillMaxWidth(), BentoButtonVariant.ACTION, "plus",
                enabled = skillName.isNotBlank() && skillPrompt.isNotBlank())
        }
    }
}

/* ----------------------------------------------------------------- Settings */

@Composable
private fun BentoSettingsControls(scope: BentoWorkspaceScope) {
    val vm = scope.viewModels.settings
    val settings by vm.settings.collectAsState()
    val flash by vm.flash.collectAsState()
    var notice by remember { mutableStateOf("") }
    var providerSheet by remember { mutableStateOf(false) }
    var providerKey by remember { mutableStateOf("") }
    var providerModel by remember { mutableStateOf("") }
    var providerId by remember { mutableStateOf(PROVIDER_CATALOG.firstOrNull()?.id ?: "demo") }
    // Which named credential the sheet is writing; "" adds a new one.
    var providerKeyId by remember { mutableStateOf("") }
    var providerName by remember { mutableStateOf("") }
    flash?.let { BentoNotice(it) }
    BentoNotice(notice)
    BentoControlGroup("Appearance") {
        BentoActionChips(com.pricealert.dossier.ui.theme.ThemeMode.entries.map { mode ->
            mode.name to { vm.setTheme(mode); notice = "${mode.name} theme applied" }
        })
        BentoHint("Custom colours: ${settings.themeBackground.ifBlank { "—" }} / ${settings.themeFilled.ifBlank { "—" }}")
        BentoActionChips(listOf(
            "Custom purple" to { scope.appViewModel.setCustomTheme("#171126", "#A78BFA") },
            "Custom teal" to { scope.appViewModel.setCustomTheme("#0B1A18", "#4DE0B4") },
            "Clear custom" to { scope.appViewModel.setCustomTheme("", "") },
        ))
    }
    BentoControlGroup("AI providers") {
        BentoActionChips(PROVIDER_CATALOG.map { catalog ->
            val keys = settings.keysFor(catalog.id)
            catalog.id to {
                providerId = catalog.id
                // Open the live key (or the first) so the sheet edits a real
                // credential, not a blank that would overwrite it.
                val key = keys.firstOrNull { it.id == settings.activeKey } ?: keys.firstOrNull()
                providerKeyId = key?.id ?: ""
                providerName = key?.name ?: ""
                providerModel = key?.model ?: catalog.defaultModel
                providerKey = ""
                providerSheet = true
            }
        })
        BentoHint("Active: ${settings.activeProvider}")
    }
    BentoControlGroup("Bots") {
        BentoActionChips(listOf(
            "Test Telegram" to { vm.testBot("telegram"); notice = "Telegram test sent" },
            "Test Bale" to { vm.testBot("bale"); notice = "Bale test sent" },
            "Test alarm" to { vm.testAlarm(); notice = "Phone alarm rung" },
        ))
    }
    BentoControlGroup("Hidden instruments") {
        BentoActionChips(TRACKED_PAIRS.map { meta ->
            val hidden = meta.symbol in settings.hiddenPairs
            (if (hidden) "Show ${meta.pair}" else "Hide ${meta.pair}") to {
                val next = if (hidden) settings.hiddenPairs - meta.symbol else settings.hiddenPairs + meta.symbol
                scope.appViewModel.setHiddenPairs(next)
                notice = "Watchlist updated"
            }
        })
    }
    if (providerSheet) {
        val catalog = PROVIDER_CATALOG.firstOrNull { it.id == providerId }
        BentoSheet(catalog?.name ?: "Provider", "Settings & API Keys", { providerSheet = false }) {
            if (catalog != null) {
                val keys = settings.keysFor(catalog.id)
                if (keys.isNotEmpty()) {
                    // The stored credentials, by name — tapping one switches the
                    // sheet to that key instead of writing over the first.
                    BentoActionChips(keys.map { key ->
                        (if (key.id == providerKeyId) "● ${key.name}" else key.name) to {
                            providerKeyId = key.id
                            providerName = key.name
                            providerModel = key.model.ifBlank { catalog.defaultModel }
                            providerKey = ""
                        }
                    } + ("+ New key" to {
                        providerKeyId = ""
                        providerName = ""
                        providerModel = catalog.defaultModel
                        providerKey = ""
                    }))
                    BentoHint(if (providerKeyId.isBlank()) "Adding a new key" else "Editing ${providerName}")
                }
            }
            BentoInput(providerName, { providerName = it }, "Key name", placeholder = catalog?.name ?: "")
            BentoInput(providerKey, { providerKey = it }, "API key", placeholder = "Paste the API key")
            BentoInput(providerModel, { providerModel = it }, "Model", placeholder = catalog?.defaultModel ?: "")
            if (catalog != null) {
                val targetId = providerKeyId.ifBlank { null }
                BentoActionChips(listOf(
                    "Save" to {
                        vm.saveProvider(catalog, providerKey, providerModel, "", false, targetId, targetId == null, providerName)
                        notice = "Provider saved"
                    },
                    "Save & activate" to {
                        vm.saveProvider(catalog, providerKey, providerModel, "", true, targetId, targetId == null, providerName)
                        notice = "Provider activated"
                    },
                    "Test" to {
                        vm.testProvider(catalog, providerKey, providerModel, "", targetId)
                        notice = "Provider test started"
                    },
                    "Activate" to {
                        val stored = settings.keysFor(catalog.id)
                        val key = stored.firstOrNull { it.id == settings.activeKey } ?: stored.firstOrNull()
                        if (key != null) vm.activateKey(key) else vm.activateProvider(catalog)
                        notice = "Provider activated"
                    },
                    "Remove" to {
                        val key = targetId?.let { id -> settings.keyById(id) }
                        if (key != null) vm.removeKey(key) else vm.removeProvider(catalog)
                        notice = "Provider removed"
                    },
                ))
            }
        }
    }
}

/* -------------------------------------------------------------------- Inbox */

@Composable
private fun BentoInboxControls(scope: BentoWorkspaceScope) {
    val context = LocalContext.current
    val items by InboxStore.items.collectAsState()
    var notice by remember { mutableStateOf("") }
    var permission by remember {
        mutableStateOf(
            if (Build.VERSION.SDK_INT >= 33) {
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                    PackageManager.PERMISSION_GRANTED
            } else true
        )
    }
    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> permission = granted }
    LaunchedEffect(Unit) {
        InboxStore.load(context)
        if (!permission && Build.VERSION.SDK_INT >= 33) {
            launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    BentoNotice(notice)
    BentoControlGroup("Announcements · ${items.count { !it.read }} unread") {
        BentoActionChips(listOf(
            "Mark all read" to { InboxStore.markAllRead(context); notice = "All announcements read" },
            "Clear all" to { InboxStore.clear(context); notice = "Inbox cleared" },
            "Notification permission" to {
                if (Build.VERSION.SDK_INT >= 33 && !permission) {
                    launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else notice = "Notification permission already granted"
            },
        ))
        BentoHint("Opening an article queues an opened receipt; clearing queues a deleted receipt.")
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(max = 240.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items.take(30).forEach { item ->
                BentoListRow {
                    Column(Modifier.weight(1f)) {
                        BentoLabel(item.title)
                        BentoHint(item.body.take(120))
                    }
                    BentoChip(if (item.read) "Read" else "Mark read", sm = true, onClick = {
                        InboxStore.markRead(context, listOf(item.id))
                        notice = "Marked as read"
                    })
                }
            }
        }
    }
}

/* ----------------------------------------------------------------- Feedback */

@Composable
private fun BentoFeedbackControls(scope: BentoWorkspaceScope) {
    val context = LocalContext.current
    var notice by remember { mutableStateOf("") }
    BentoNotice(notice)
    BentoControlGroup("Delivery") {
        BentoHint("Bug / feature, a 4000-character message, a picked or pasted screenshot, device model and app version all go to the team. The send button stays disabled until the message has at least three characters.")
        BentoActionChips(listOf(
            "Open the composer" to { scope.onNavigate("feedback") },
            "Report a bug" to { notice = "Bug report is selected on the tiles above" },
            "Request a feature" to { notice = "Feature request is selected on the tiles above" },
        ))
        BentoHint("Build: ${runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "—"}")
    }
}

/* ------------------------------------------------------------------- Server */

@Composable
private fun BentoServerControls(scope: BentoWorkspaceScope) {
    val vm = scope.viewModels.remote
    val status by vm.status.collectAsState()
    val devices by vm.devices.collectAsState()
    val flash by vm.flash.collectAsState()
    var port by remember { mutableStateOf(status.configuredPort.toString()) }
    var hostname by remember { mutableStateOf(status.hostname) }
    var notice by remember { mutableStateOf("") }
    flash?.let { BentoNotice(it) }
    BentoNotice(notice)
    BentoControlGroup("Server") {
        BentoActionChips(listOf(
            "Start" to { vm.start(); notice = "Starting the server" },
            "Stop" to { vm.stop(); notice = "Stopping the server" },
            "Refresh" to { vm.refresh() },
            "New pairing code" to { vm.newPairingCode() },
            "Revoke every device" to { vm.revokeAll(); notice = "All pairings revoked" },
        ))
        BentoHint("${status.state} · ${status.url ?: "not serving"} · ${devices.size} paired")
    }
    BentoControlGroup("Port & hostname") {
        BentoInput(port, { port = it }, "Port", placeholder = "8080")
        BentoPillButton("Apply port", {
            vm.applyPort(port)
            notice = "Port ${port.trim()} applied"
        }, Modifier.fillMaxWidth(), BentoButtonVariant.VIOLET, "check",
            enabled = port.isNotBlank())
        BentoInput(hostname, { hostname = it }, "Local name", placeholder = "yildirim", icon = "globe")
        BentoPillButton("Save local name", {
            vm.applyHostname(hostname)
            notice = "Local name saved"
        }, Modifier.fillMaxWidth(), BentoButtonVariant.VIOLET, "check",
            enabled = hostname.isNotBlank())
        BentoCheckRow(status.autoStart, "Start with the phone", onToggle = { vm.setAutoStart(!status.autoStart) })
    }
    BentoControlGroup("Paired browsers · ${devices.size}") {
        devices.forEach { device ->
            BentoListRow {
                Column(Modifier.weight(1f)) {
                    BentoLabel(device.name)
                    BentoHint(device.lastAddress.ifBlank { "never used" })
                }
                BentoChip("Revoke", sm = true, onClick = { vm.revoke(device) })
            }
        }
    }
}

/* ------------------------------------------------------- Endpoint registry */

@Composable
private fun BentoEndpointRegistry() {
    val features = remember { RemoteFeatures.all() }
    var term by remember { mutableStateOf("") }
    val rows = remember(features, term) {
        features.flatMap { feature ->
            feature.capabilities.flatMap { capability ->
                capability.operations.map { operation -> Triple(feature, capability, operation) }
            }
        }.filter { (feature, _, operation) ->
            term.isBlank() ||
                operation.title.contains(term, ignoreCase = true) ||
                operation.path.contains(term, ignoreCase = true) ||
                operation.method.contains(term, ignoreCase = true) ||
                feature.title.contains(term, ignoreCase = true)
        }
    }
    val b = Dossier.bento
    BentoControlGroup("Registry") {
        BentoInput(term, { term = it }, "Search endpoints", placeholder = "GET /api/…")
        BentoHint("${rows.size} operations · ${features.size} feature groups · live registry")
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(max = 360.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            rows.forEach { (feature, _, operation) ->
                BentoListRow {
                    BentoChip(operation.method, sm = true, outline = operation.method != "GET")
                    Column(Modifier.weight(1f)) {
                        Text(
                            operation.title,
                            fontFamily = Dossier.fonts.inter,
                            fontSize = 13.sp,
                            color = b.ink,
                            maxLines = 1,
                        )
                        BentoMono(feature.title, color = b.inkDim)
                    }
                    BentoMono(operation.path, color = b.accent)
                }
            }
        }
    }
}
