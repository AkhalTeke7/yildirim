package com.pricealert.dossier.ui.nav

import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import com.pricealert.dossier.data.AppSettings
import com.pricealert.dossier.data.admin.AdminNav
import com.pricealert.dossier.ui.admin.AdminOverlay
import com.pricealert.dossier.ui.admin.FeedbackScreen
import com.pricealert.dossier.ui.admin.InboxScreen
import com.pricealert.dossier.ui.ai.AiScreen
import com.pricealert.dossier.ui.alerts.AlertScreen
import com.pricealert.dossier.ui.bento.BentoAdvancedSheet
import com.pricealert.dossier.ui.bento.BentoBottomNav
import com.pricealert.dossier.ui.bento.BentoBrandHeader
import com.pricealert.dossier.ui.bento.BentoDrawer
import com.pricealert.dossier.ui.bento.BentoHint
import com.pricealert.dossier.ui.bento.BentoNativeScreen
import com.pricealert.dossier.ui.bento.BentoViewModels
import com.pricealert.dossier.ui.bento.rememberBentoViewModels
import com.pricealert.dossier.ui.bento.bentoRouteFor
import com.pricealert.dossier.ui.bento.bentoSubtitleFor
import com.pricealert.dossier.ui.checklist.ChecklistSection
import com.pricealert.dossier.ui.components.GrainOverlay
import com.pricealert.dossier.ui.journal.JournalAnalysisScreen
import com.pricealert.dossier.ui.journal.JournalScreen
import com.pricealert.dossier.ui.markets.MarketsScreen
import com.pricealert.dossier.ui.news.NewsScreen
import com.pricealert.dossier.ui.remote.RemoteAccessPane
import com.pricealert.dossier.ui.sessions.SessionsSection
import com.pricealert.dossier.ui.settings.SettingsScreen
import com.pricealert.dossier.ui.theme.Dossier

/**
 * The native phone document for the Bento style.
 *
 * This is not the Classic shell with different colours: it has the web kit's
 * own brand header, two-column tile routes, 15-route left drawer, fixed pill
 * bottom nav, bottom sheets and exact palette. Shared Classic screens remain
 * available behind an explicit "Advanced" sheet for deep tools, but they are
 * never the Bento page itself.
 */

@Composable
private fun BentoRouteBody(
    route: String,
    settings: AppSettings,
    appViewModel: AppViewModel,
    viewModels: BentoViewModels,
    nav: NavHostController,
    onOpenAdvanced: (String) -> Unit,
) {
    BentoNativeScreen(
        route = route,
        settings = settings,
        appViewModel = appViewModel,
        viewModels = viewModels,
        onNavigate = { target -> nav.switchTo(target) },
        onBack = { nav.popBackStack() },
        onOpenAdvanced = onOpenAdvanced,
    )
}

@Composable
fun BentoAppScaffold(
    appViewModel: AppViewModel,
    nav: NavHostController,
    currentRoute: String,
    settings: AppSettings,
) {
    val b = Dossier.bento
    // Created once for the whole document, outside NavHost: every Bento route
    // and every advanced Classic panel edits the same phone-wide state.
    val viewModels = rememberBentoViewModels()
    var drawerOpen by remember { mutableStateOf(false) }
    var advancedOpen by remember { mutableStateOf(false) }
    var advancedKind by remember { mutableStateOf("settings") }
    val adminRoute by AdminNav.route.collectAsState()

    LaunchedEffect(adminRoute) {
        adminRoute?.let { raw ->
            val target = if (raw == "journal/analyze") raw else bentoRouteFor(raw)
            nav.switchTo(target)
            AdminNav.consume()
        }
    }

    val openAdvanced: (String) -> Unit = { kind ->
        advancedKind = kind
        advancedOpen = true
    }

    Box(Modifier.fillMaxSize().background(b.page)) {
        Column(Modifier.fillMaxSize().imePadding()) {
            BentoBrandHeader(bentoSubtitleFor(currentRoute), onMenu = { drawerOpen = true })
            Box(Modifier.weight(1f).fillMaxWidth()) {
                NavHost(
                    navController = nav,
                    startDestination = "markets",
                    modifier = Modifier.fillMaxSize(),
                    enterTransition = { fadeIn(tween(280)) + slideInHorizontally(tween(380)) { it / 14 } },
                    exitTransition = { fadeOut(tween(220)) + slideOutHorizontally(tween(300)) { -it / 14 } },
                    popEnterTransition = { fadeIn(tween(280)) + slideInHorizontally(tween(380)) { -it / 14 } },
                    popExitTransition = { fadeOut(tween(220)) + slideOutHorizontally(tween(300)) { it / 14 } },
                ) {
                    composable("markets") { BentoRouteBody("markets", settings, appViewModel, viewModels, nav, openAdvanced) }
                    composable("markets/fullscreen") { BentoRouteBody("markets/fullscreen", settings, appViewModel, viewModels, nav, openAdvanced) }
                    composable("alerts") { BentoRouteBody("alerts", settings, appViewModel, viewModels, nav, openAdvanced) }
                    composable("alerts/new") { BentoRouteBody("alerts/new", settings, appViewModel, viewModels, nav, openAdvanced) }
                    composable("journal") { BentoRouteBody("journal", settings, appViewModel, viewModels, nav, openAdvanced) }
                    composable("journal/new") { BentoRouteBody("journal/new", settings, appViewModel, viewModels, nav, openAdvanced) }
                    composable("journal/analyze") { BentoRouteBody("journal/analyze", settings, appViewModel, viewModels, nav, openAdvanced) }
                    composable("analysis") { BentoRouteBody("analysis", settings, appViewModel, viewModels, nav, openAdvanced) }
                    composable("analysis/overview") { BentoRouteBody("analysis/overview", settings, appViewModel, viewModels, nav, openAdvanced) }
                    composable("analysis/outcomes") { BentoRouteBody("analysis/outcomes", settings, appViewModel, viewModels, nav, openAdvanced) }
                    composable("analysis/calendar") { BentoRouteBody("analysis/calendar", settings, appViewModel, viewModels, nav, openAdvanced) }
                    composable("analysis/breakdown") { BentoRouteBody("analysis/breakdown", settings, appViewModel, viewModels, nav, openAdvanced) }
                    composable("analysis/patterns") { BentoRouteBody("analysis/patterns", settings, appViewModel, viewModels, nav, openAdvanced) }
                    composable("chart-style") { BentoRouteBody("chart-style", settings, appViewModel, viewModels, nav, openAdvanced) }
                    composable("chart-style/candles") { BentoRouteBody("chart-style/candles", settings, appViewModel, viewModels, nav, openAdvanced) }
                    composable("indicators") { BentoRouteBody("indicators", settings, appViewModel, viewModels, nav, openAdvanced) }
                    composable("indicators/settings") { BentoRouteBody("indicators/settings", settings, appViewModel, viewModels, nav, openAdvanced) }
                    composable("checklist") { BentoRouteBody("checklist", settings, appViewModel, viewModels, nav, openAdvanced) }
                    composable("sessions") { BentoRouteBody("sessions", settings, appViewModel, viewModels, nav, openAdvanced) }
                    composable("news") { BentoRouteBody("news", settings, appViewModel, viewModels, nav, openAdvanced) }
                    composable("ai") { BentoRouteBody("ai", settings, appViewModel, viewModels, nav, openAdvanced) }
                    composable("settings") { BentoRouteBody("settings", settings, appViewModel, viewModels, nav, openAdvanced) }
                    composable("settings/appearance") { BentoRouteBody("settings/appearance", settings, appViewModel, viewModels, nav, openAdvanced) }
                    composable("settings/engine") { BentoRouteBody("settings/engine", settings, appViewModel, viewModels, nav, openAdvanced) }
                    composable("settings/bots") { BentoRouteBody("settings/bots", settings, appViewModel, viewModels, nav, openAdvanced) }
                    composable("settings/ai") { BentoRouteBody("settings/ai", settings, appViewModel, viewModels, nav, openAdvanced) }
                    composable("settings/skills") { BentoRouteBody("settings/skills", settings, appViewModel, viewModels, nav, openAdvanced) }
                    composable("settings/remote") { BentoRouteBody("settings/remote", settings, appViewModel, viewModels, nav, openAdvanced) }
                    composable("inbox") { BentoRouteBody("inbox", settings, appViewModel, viewModels, nav, openAdvanced) }
                    composable("inbox/article") { BentoRouteBody("inbox/article", settings, appViewModel, viewModels, nav, openAdvanced) }
                    composable("feedback") { BentoRouteBody("feedback", settings, appViewModel, viewModels, nav, openAdvanced) }
                    composable("server") { BentoRouteBody("server", settings, appViewModel, viewModels, nav, openAdvanced) }
                    composable("capabilities") { BentoRouteBody("capabilities", settings, appViewModel, viewModels, nav, openAdvanced) }
                }
            }
        }
        BentoBottomNav(
            currentRoute = currentRoute,
            onSelect = { route -> nav.switchTo(route) },
            modifier = Modifier.align(Alignment.BottomCenter),
        )
        GrainOverlay()
        BentoDrawer(
            open = drawerOpen,
            currentRoute = currentRoute,
            onNavigate = { route -> nav.switchTo(route) },
            onDismiss = { drawerOpen = false },
            uiStyle = settings.uiStyle,
            onUiStyle = appViewModel::setUiStyle,
            themeMode = settings.themeMode,
            onTheme = appViewModel::setTheme,
        )
        AdminOverlay()
    }

    if (advancedOpen) {
        BentoAdvancedSheet(
            title = when (advancedKind) {
                "settings" -> "Full settings"
                "remote", "server", "capabilities" -> "Desktop mode"
                "analysis" -> "Full analysis"
                "indicators" -> "Pine editor"
                "chart-style", "markets" -> "Chart tools"
                else -> "Advanced tools"
            },
            eyebrow = "Shared phone tools",
            onDismiss = { advancedOpen = false },
        ) {
            when (advancedKind) {
                "settings" -> SettingsScreen(
                    onTheme = appViewModel::setTheme,
                    themeMode = settings.themeMode,
                    onCustomTheme = appViewModel::setCustomTheme,
                    viewModel = viewModels.settings,
                )
                "markets", "indicators", "chart-style" -> MarketsScreen(viewModels.markets)
                "alerts" -> AlertScreen(viewModels.alerts)
                "journal" -> JournalScreen(viewModels.journal, onAnalyze = {
                    advancedOpen = false
                    nav.switchTo("analysis")
                })
                "analysis" -> JournalAnalysisScreen(viewModels.journal, onBack = { advancedOpen = false })
                "news" -> NewsScreen(viewModels.news)
                "sessions" -> SessionsSection()
                "checklist" -> ChecklistSection(viewModels.checklist)
                "ai" -> AiScreen(
                    onOpenSettings = {
                        advancedOpen = false
                        nav.switchTo("settings")
                    },
                    viewModel = viewModels.ai,
                )
                "inbox" -> InboxScreen()
                "feedback" -> FeedbackScreen()
                "remote", "server", "capabilities" -> RemoteAccessPane(viewModels.remote)
                else -> BentoHint("No advanced panel is registered for this section.")
            }
        }
    }
}
