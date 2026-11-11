package com.pricealert.dossier.ui.bento

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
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
 * The native Bento document's router. One set of phone-wide view models is
 * created here and handed to the tile screens, so Markets and Chart style read
 * the same chart feed, Journal and Analyze read the same trades, and Settings
 * and the drawer write the same phone-wide style.
 */
@Composable
fun BentoNativeScreen(
    route: String,
    settings: AppSettings,
    appViewModel: AppViewModel,
    onNavigate: (String) -> Unit,
    onBack: () -> Unit,
    onOpenAdvanced: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val marketsViewModel: MarketsViewModel = viewModel()
    val alertViewModel: AlertViewModel = viewModel()
    val journalViewModel: JournalViewModel = viewModel()
    val newsViewModel: NewsViewModel = viewModel()
    val aiViewModel: AiViewModel = viewModel()
    val checklistViewModel: ChecklistViewModel = viewModel()
    val settingsViewModel: SettingsViewModel = viewModel()
    val indicatorsViewModel: IndicatorsViewModel = viewModel()
    val remoteViewModel: RemoteAccessViewModel = viewModel()

    Box(modifier.fillMaxSize().background(Dossier.bento.page)) {
        when (bentoRouteFor(route)) {
            "markets" -> BentoMarketsScreen(marketsViewModel, route, onNavigate, onOpenAdvanced)
            "alerts" -> BentoAlertsScreen(alertViewModel, route, onNavigate, onOpenAdvanced)
            "journal" -> BentoJournalScreen(journalViewModel, route, onNavigate, onOpenAdvanced)
            "analysis" -> BentoAnalysisScreen(journalViewModel, route, onNavigate, onOpenAdvanced)
            "chart-style" -> BentoChartStyleScreen(marketsViewModel, route, onNavigate, onOpenAdvanced)
            "indicators" -> BentoIndicatorsScreen(indicatorsViewModel, marketsViewModel, route, onNavigate, onOpenAdvanced)
            "checklist" -> BentoChecklistScreen(checklistViewModel, onOpenAdvanced)
            "sessions" -> BentoSessionsScreen(onOpenAdvanced)
            "news" -> BentoNewsScreen(newsViewModel, route, onOpenAdvanced)
            "ai" -> BentoAiScreen(aiViewModel, onNavigate, onOpenAdvanced)
            "settings" -> BentoSettingsScreen(route, settings, appViewModel, settingsViewModel, remoteViewModel, onNavigate, onOpenAdvanced)
            "inbox" -> BentoInboxScreen(onOpenAdvanced)
            "feedback" -> BentoFeedbackScreen(onOpenAdvanced)
            "server" -> BentoServerScreen(settings, appViewModel, remoteViewModel, onNavigate, onOpenAdvanced)
            "capabilities" -> BentoCapabilitiesScreen(onNavigate, onOpenAdvanced)
            else -> BentoPage {
                BentoTitleRow("Unknown destination")
                BentoHint("That page is not in this UI yet. The phone's own endpoint registry is below.")
                BentoPillButton("Every endpoint", { onNavigate("capabilities") }, Modifier.fillMaxWidth(), BentoButtonVariant.ACTION, "database")
            }
        }
    }
}
