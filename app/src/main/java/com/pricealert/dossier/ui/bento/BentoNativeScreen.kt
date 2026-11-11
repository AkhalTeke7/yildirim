package com.pricealert.dossier.ui.bento

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import com.pricealert.dossier.data.AppSettings
import com.pricealert.dossier.ui.ai.AiViewModel
import com.pricealert.dossier.ui.alerts.AlertViewModel
import com.pricealert.dossier.ui.checklist.ChecklistViewModel
import com.pricealert.dossier.ui.indicators.IndicatorsViewModel
import com.pricealert.dossier.ui.journal.JournalViewModel
import com.pricealert.dossier.ui.markets.MarketsViewModel
import com.pricealert.dossier.ui.nav.AppViewModel
import com.pricealert.dossier.ui.news.NewsViewModel
import com.pricealert.dossier.ui.remote.RemoteAccessViewModel
import com.pricealert.dossier.ui.settings.SettingsViewModel
import com.pricealert.dossier.ui.theme.Dossier

/**
 * One phone-wide set of view models for the whole Bento document.
 *
 * These must be created above the NavHost, not inside each `composable(route)`
 * destination: a destination-scoped `viewModel()` is a different instance, so
 * navigating from Markets to Chart style would reset the chart selection, from
 * AI to Settings would lose the thread, and the advanced panels would edit a
 * second copy of the same phone state. The underlying `PriceAlertApp`, Room,
 * DataStore and Ktor graph is shared by both UIs; this container keeps the
 * screen-level state shared too.
 */
data class BentoViewModels(
    val markets: MarketsViewModel,
    val alerts: AlertViewModel,
    val journal: JournalViewModel,
    val news: NewsViewModel,
    val ai: AiViewModel,
    val checklist: ChecklistViewModel,
    val settings: SettingsViewModel,
    val indicators: IndicatorsViewModel,
    val remote: RemoteAccessViewModel,
)

@Composable
fun rememberBentoViewModels(): BentoViewModels {
    val markets: MarketsViewModel = viewModel()
    val alerts: AlertViewModel = viewModel()
    val journal: JournalViewModel = viewModel()
    val news: NewsViewModel = viewModel()
    val ai: AiViewModel = viewModel()
    val checklist: ChecklistViewModel = viewModel()
    val settings: SettingsViewModel = viewModel()
    val indicators: IndicatorsViewModel = viewModel()
    val remote: RemoteAccessViewModel = viewModel()
    return remember(markets, alerts, journal, news, ai, checklist, settings, indicators, remote) {
        BentoViewModels(markets, alerts, journal, news, ai, checklist, settings, indicators, remote)
    }
}

/** The native Bento document's router. */
@Composable
fun BentoNativeScreen(
    route: String,
    settings: AppSettings,
    appViewModel: AppViewModel,
    viewModels: BentoViewModels,
    onNavigate: (String) -> Unit,
    onBack: () -> Unit,
    onOpenAdvanced: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier.fillMaxSize().background(Dossier.bento.page)) {
        when (bentoRouteFor(route)) {
            "markets" -> BentoMarketsScreen(viewModels.markets, route, onNavigate, onOpenAdvanced)
            "alerts" -> BentoAlertsScreen(viewModels.alerts, route, onNavigate, onOpenAdvanced)
            "journal" -> BentoJournalScreen(viewModels.journal, route, onNavigate, onOpenAdvanced)
            "analysis" -> BentoAnalysisScreen(viewModels.journal, route, onNavigate, onOpenAdvanced)
            "chart-style" -> BentoChartStyleScreen(viewModels.markets, route, onNavigate, onOpenAdvanced)
            "indicators" -> BentoIndicatorsScreen(viewModels.indicators, viewModels.markets, route, onNavigate, onOpenAdvanced)
            "checklist" -> BentoChecklistScreen(viewModels.checklist, onOpenAdvanced)
            "sessions" -> BentoSessionsScreen(onOpenAdvanced)
            "news" -> BentoNewsScreen(viewModels.news, route, onOpenAdvanced)
            "ai" -> BentoAiScreen(viewModels.ai, onNavigate, onOpenAdvanced)
            "settings" -> BentoSettingsScreen(route, settings, appViewModel, viewModels.settings, viewModels.remote, onNavigate, onOpenAdvanced)
            "inbox" -> BentoInboxScreen(onOpenAdvanced)
            "feedback" -> BentoFeedbackScreen(onOpenAdvanced)
            "server" -> BentoServerScreen(settings, appViewModel, viewModels.remote, onNavigate, onOpenAdvanced)
            "capabilities" -> BentoCapabilitiesScreen(onNavigate, onOpenAdvanced)
            else -> BentoPage {
                BentoTitleRow("Unknown destination")
                BentoHint("That page is not in this UI yet. The phone's own endpoint registry is below.")
                BentoPillButton("Every endpoint", { onNavigate("capabilities") }, Modifier.fillMaxWidth(), BentoButtonVariant.ACTION, "database")
            }
        }
    }
}
