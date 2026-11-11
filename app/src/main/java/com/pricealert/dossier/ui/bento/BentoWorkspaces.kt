package com.pricealert.dossier.ui.bento

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pricealert.dossier.data.AppSettings
import com.pricealert.dossier.data.local.DEFAULT_CHART_INTERVAL
import com.pricealert.dossier.remote.RemoteFeatures
import com.pricealert.dossier.ui.admin.FeedbackScreen
import com.pricealert.dossier.ui.admin.InboxScreen
import com.pricealert.dossier.ui.ai.AiScreen
import com.pricealert.dossier.ui.alerts.AlertScreen
import com.pricealert.dossier.ui.checklist.ChecklistSection
import com.pricealert.dossier.ui.indicators.IndicatorsPanel
import com.pricealert.dossier.ui.journal.JournalAnalysisScreen
import com.pricealert.dossier.ui.journal.JournalScreen
import com.pricealert.dossier.ui.markets.MarketsScreen
import com.pricealert.dossier.ui.markets.MarketsViewModel
import com.pricealert.dossier.ui.nav.AppViewModel
import com.pricealert.dossier.ui.news.NewsScreen
import com.pricealert.dossier.ui.remote.RemoteAccessPane
import com.pricealert.dossier.ui.sessions.SessionsSection
import com.pricealert.dossier.ui.settings.SettingsScreen
import com.pricealert.dossier.ui.theme.Dossier

/**
 * Everything a Bento route needs to mount its complete capability surface.
 *
 * The scope is provided once above the NavHost. It keeps the Classic capability
 * composables against the *same* hoisted ViewModels as the tile page, so opening
 * a workspace never creates a second copy of the phone state and never switches
 * the user to the Classic UI.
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
        "Market desk",
        "Watchlist, feed and trading hours beside the live chart.",
    )
    "alerts" -> BentoWorkspaceCopy(
        "Alert console",
        "Create, edit, test and review every armed level and trigger.",
    )
    "journal" -> BentoWorkspaceCopy(
        "Dossier editor",
        "Search, filter, edit, duplicate, import and export trades.",
    )
    "analysis" -> BentoWorkspaceCopy(
        "Analysis pages",
        "Overview, outcomes, calendar, breakdown and trade details.",
    )
    "chart-style" -> BentoWorkspaceCopy(
        "Chart setup",
        "The full chart card, timeframes, drawing tools and appearance.",
    )
    "indicators" -> BentoWorkspaceCopy(
        "Pine workspace",
        "Library, paste/file import, code editor and per-study settings.",
    )
    "checklist" -> BentoWorkspaceCopy(
        "Checklist editor",
        "Ticked questions, editable groups and restore defaults.",
    )
    "sessions" -> BentoWorkspaceCopy(
        "Trading hours",
        "Clock, 24-hour bars and every market session.",
    )
    "news" -> BentoWorkspaceCopy(
        "Economic calendar",
        "Week navigation, impact/country filters and event details.",
    )
    "ai" -> BentoWorkspaceCopy(
        "AI console",
        "Skills, thread, streaming answers and proposed alerts.",
    )
    "settings" -> BentoWorkspaceCopy(
        "Settings desk",
        "Themes, bots, providers, skills and hidden instruments.",
    )
    "inbox" -> BentoWorkspaceCopy(
        "Announcements",
        "Read, mark and clear messages with receipt tracking.",
    )
    "feedback" -> BentoWorkspaceCopy(
        "Feedback composer",
        "Report type, message, screenshot and delivery.",
    )
    "server" -> BentoWorkspaceCopy(
        "Desktop mode",
        "Start/stop, port, hostname, pairing and paired browsers.",
    )
    "capabilities" -> BentoWorkspaceCopy(
        "Endpoint registry",
        "Search every GET, POST and PUT endpoint served by the phone.",
    )
    else -> BentoWorkspaceCopy("Workspace", "All controls for this section.")
}

/**
 * The bottom of each Bento page is a real Bento tile, not a "Full …" escape
 * hatch. It embeds the complete shared capability surface in a finite box;
 * `Dossier.colors`, `Dossier.corner()` and Material shapes are already Bento's
 * while this UI is active. `Expand` reopens the same surface in a Bento sheet.
 */
@Composable
fun BentoCapabilityWorkspace(route: String, modifier: Modifier = Modifier) {
    val scope = LocalBentoWorkspaceScope.current ?: return
    val key = bentoRouteFor(route)
    val copy = bentoWorkspaceCopy(key)
    val b = Dossier.bento
    var expanded by remember { mutableStateOf(false) }

    val surface: @Composable () -> Unit = {
        when (key) {
            "markets" -> BentoMarketDesk(scope.viewModels.markets)
            "alerts" -> AlertScreen(scope.viewModels.alerts)
            "journal" -> JournalScreen(
                viewModel = scope.viewModels.journal,
                onAnalyze = { scope.onNavigate("analysis") },
            )
            "analysis" -> JournalAnalysisScreen(
                viewModel = scope.viewModels.journal,
                onBack = {},
            )
            "chart-style" -> MarketsScreen(scope.viewModels.markets)
            "indicators" -> {
                val chart by scope.viewModels.markets.chartState.collectAsState()
                IndicatorsPanel(
                    viewModel = scope.viewModels.indicators,
                    symbol = chart.symbol.ifBlank { "OANDA:XAUUSD" },
                    interval = chart.interval.ifBlank { DEFAULT_CHART_INTERVAL },
                    onClose = {},
                    modifier = Modifier.fillMaxSize(),
                )
            }
            "checklist" -> ChecklistSection(
                viewModel = scope.viewModels.checklist,
                showHeader = false,
            )
            "sessions" -> SessionsSection(showHeader = false)
            "news" -> NewsScreen(scope.viewModels.news)
            "ai" -> AiScreen(
                onOpenSettings = { scope.onNavigate("settings") },
                viewModel = scope.viewModels.ai,
            )
            "settings" -> SettingsScreen(
                onTheme = scope.appViewModel::setTheme,
                themeMode = scope.settings.themeMode,
                onCustomTheme = scope.appViewModel::setCustomTheme,
                viewModel = scope.viewModels.settings,
            )
            "inbox" -> InboxScreen()
            "feedback" -> FeedbackScreen()
            "server" -> RemoteAccessPane(viewModel = scope.viewModels.remote)
            "capabilities" -> BentoEndpointRegistry()
            else -> BentoHint("Every control for this section is already on the tiles above.")
        }
    }

    BentoTileCard(
        modifier = modifier,
        wide = true,
        tone = BentoTone.SURFACE,
        pad = BentoPad.SMALL,
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                BentoLabel(copy.title)
                BentoHint(copy.caption)
            }
            BentoGlyph("grid", size = 20.dp, tint = b.accent)
            Spacer(Modifier.width(8.dp))
            BentoChip("Expand", sm = true, onClick = { expanded = true })
        }
        Spacer(Modifier.height(10.dp))
        if (!expanded) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(360.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(b.surface2),
            ) { surface() }
        }
    }

    if (expanded) {
        BentoWorkspaceSheet(copy.title, copy.caption, { expanded = false }) {
            Box(Modifier.fillMaxSize()) { surface() }
        }
    }
}

@Composable
private fun BentoMarketDesk(viewModel: MarketsViewModel) {
    val markets by viewModel.state.collectAsState()
    val chart by viewModel.chartState.collectAsState()
    val b = Dossier.bento
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        BentoLabel("Watchlist · tap to open on the shared chart")
        markets.take(14).forEach { market ->
            BentoListRow(onClick = {
                viewModel.selectChart(market.symbol, chart.interval.ifBlank { DEFAULT_CHART_INTERVAL })
            }) {
                BentoGlyph("trend", size = 18.dp, tint = b.accent)
                Column(Modifier.weight(1f)) {
                    Text(
                        market.pair,
                        fontFamily = Dossier.fonts.spaceGrotesk,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        color = b.ink,
                    )
                    BentoMono(market.symbol, color = b.inkDim)
                }
                BentoMono(market.quote?.display ?: "—", color = b.accent)
            }
        }
        BentoLabel("24-hour view")
        SessionsSection(showHeader = false)
    }
}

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
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        BentoInput(term, { term = it }, "Search endpoints", placeholder = "GET /api/…")
        BentoHint("${rows.size} operations · ${features.size} feature groups · live registry")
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
