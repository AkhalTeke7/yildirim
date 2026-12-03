package com.pricealert.dossier.ui.nav

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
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
import androidx.compose.ui.Modifier
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import com.pricealert.dossier.data.AppSettings
import com.pricealert.dossier.data.admin.AdminNav
import com.pricealert.dossier.ui.admin.AdminOverlay
import com.pricealert.dossier.ui.admin.Gated
import com.pricealert.dossier.ui.bento.BentoBrandHeader
import com.pricealert.dossier.ui.bento.BentoDrawer
import com.pricealert.dossier.ui.bento.BentoNativeScreen
import com.pricealert.dossier.ui.bento.BentoViewModels
import com.pricealert.dossier.ui.bento.rememberBentoViewModels
import com.pricealert.dossier.ui.bento.bentoGateFor
import com.pricealert.dossier.ui.bento.bentoRouteFor
import com.pricealert.dossier.ui.bento.bentoSubtitleFor
import com.pricealert.dossier.ui.bento.rememberBentoChartFullscreen
import com.pricealert.dossier.ui.components.GrainOverlay
import com.pricealert.dossier.ui.theme.Dossier

/**
 * The native phone document for the Bento style.
 *
 * This is not the Classic shell with different colours: it has the web kit's
 * own brand header, two-column tile routes, left drawer, fixed pill bottom
 * nav, bottom sheets and exact palette. Indicators and chart style are not
 * drawer entries: they are reached from the chart itself (the indicators
 * chip and the sliders appearance button), exactly as in the web document.
 * Every route carries its own
 * in-page capability tile against the hoisted phone ViewModels; there is no
 * "Full …" escape hatch back to the Classic UI.
 */

@Composable
private fun BentoRouteBody(
    route: String,
    settings: AppSettings,
    appViewModel: AppViewModel,
    viewModels: BentoViewModels,
    nav: NavHostController,
) {
    val screen: @Composable () -> Unit = {
        BentoNativeScreen(
            route = route,
            settings = settings,
            appViewModel = appViewModel,
            viewModels = viewModels,
            onNavigate = { target -> nav.switchTo(target) },
            onBack = { nav.popBackStack() },
        )
    }
    val feature = bentoGateFor(route)
    if (feature == null) screen() else Gated(feature) { screen() }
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
    // and every in-page capability tile edits the same phone-wide state.
    val viewModels = rememberBentoViewModels()
    var drawerOpen by remember { mutableStateOf(false) }
    val adminRoute by AdminNav.route.collectAsState()

    LaunchedEffect(adminRoute) {
        adminRoute?.let { raw ->
            val target = if (raw == "journal/analyze") raw else bentoRouteFor(raw)
            nav.switchTo(target)
            AdminNav.consume()
        }
    }

    // Two ways into a full-window chart: the route the trader can link to, and
    // the expand button inside the card, which opens the very same dialog without
    // changing the route. Both hide the brand header, because the header paints
    // in the document below the dialog and showed through its top-left corner.
    val chartFullscreen = rememberBentoChartFullscreen()
    val hideShellChrome = currentRoute == "markets/fullscreen" || chartFullscreen
    fun sameSettingsFamily(from: String?, to: String?): Boolean =
        (from == "settings" || from?.startsWith("settings/") == true) &&
            (to == "settings" || to?.startsWith("settings/") == true)

    Box(Modifier.fillMaxSize().background(b.page)) {
        Column(Modifier.fillMaxSize().imePadding()) {
            if (!hideShellChrome) {
                BentoBrandHeader(bentoSubtitleFor(currentRoute), onMenu = { drawerOpen = true })
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                NavHost(
                    navController = nav,
                    startDestination = "markets",
                    modifier = Modifier.fillMaxSize(),
                    enterTransition = {
                        if (sameSettingsFamily(initialState.destination.route, targetState.destination.route)) EnterTransition.None
                        else fadeIn(tween(280)) + slideInHorizontally(tween(380)) { it / 14 }
                    },
                    exitTransition = {
                        if (sameSettingsFamily(initialState.destination.route, targetState.destination.route)) ExitTransition.None
                        else fadeOut(tween(220)) + slideOutHorizontally(tween(300)) { -it / 14 }
                    },
                    popEnterTransition = {
                        if (sameSettingsFamily(initialState.destination.route, targetState.destination.route)) EnterTransition.None
                        else fadeIn(tween(280)) + slideInHorizontally(tween(380)) { -it / 14 }
                    },
                    popExitTransition = {
                        if (sameSettingsFamily(initialState.destination.route, targetState.destination.route)) ExitTransition.None
                        else fadeOut(tween(220)) + slideOutHorizontally(tween(300)) { it / 14 }
                    },
                ) {
                    composable("markets") { BentoRouteBody("markets", settings, appViewModel, viewModels, nav) }
                    composable("markets/fullscreen") { BentoRouteBody("markets/fullscreen", settings, appViewModel, viewModels, nav) }
                    composable("alerts") { BentoRouteBody("alerts", settings, appViewModel, viewModels, nav) }
                    composable("alerts/new") { BentoRouteBody("alerts/new", settings, appViewModel, viewModels, nav) }
                    composable("journal") { BentoRouteBody("journal", settings, appViewModel, viewModels, nav) }
                    composable("journal/new") { BentoRouteBody("journal/new", settings, appViewModel, viewModels, nav) }
                    composable("journal/analyze") { BentoRouteBody("journal/analyze", settings, appViewModel, viewModels, nav) }
                    composable("analysis") { BentoRouteBody("analysis", settings, appViewModel, viewModels, nav) }
                    composable("analysis/overview") { BentoRouteBody("analysis/overview", settings, appViewModel, viewModels, nav) }
                    composable("analysis/outcomes") { BentoRouteBody("analysis/outcomes", settings, appViewModel, viewModels, nav) }
                    composable("analysis/calendar") { BentoRouteBody("analysis/calendar", settings, appViewModel, viewModels, nav) }
                    composable("analysis/breakdown") { BentoRouteBody("analysis/breakdown", settings, appViewModel, viewModels, nav) }
                    composable("analysis/patterns") { BentoRouteBody("analysis/patterns", settings, appViewModel, viewModels, nav) }
                    composable("chart-style") { BentoRouteBody("chart-style", settings, appViewModel, viewModels, nav) }
                    composable("chart-style/candles") { BentoRouteBody("chart-style/candles", settings, appViewModel, viewModels, nav) }
                    composable("indicators") { BentoRouteBody("indicators", settings, appViewModel, viewModels, nav) }
                    composable("indicators/settings") { BentoRouteBody("indicators/settings", settings, appViewModel, viewModels, nav) }
                    composable("indicators/pane/{pane}") { entry ->
                        val pane = entry.arguments?.getString("pane")?.toIntOrNull()?.coerceIn(0, 8) ?: 0
                        BentoRouteBody("indicators/pane/$pane", settings, appViewModel, viewModels, nav)
                    }
                    composable("indicators/pane/{pane}/settings") { entry ->
                        val pane = entry.arguments?.getString("pane")?.toIntOrNull()?.coerceIn(0, 8) ?: 0
                        BentoRouteBody("indicators/pane/$pane/settings", settings, appViewModel, viewModels, nav)
                    }
                    composable("checklist") { BentoRouteBody("checklist", settings, appViewModel, viewModels, nav) }
                    composable("sessions") { BentoRouteBody("sessions", settings, appViewModel, viewModels, nav) }
                    composable("news") { BentoRouteBody("news", settings, appViewModel, viewModels, nav) }
                    composable("ai") { BentoRouteBody("ai", settings, appViewModel, viewModels, nav) }
                    composable("settings") { BentoRouteBody("settings", settings, appViewModel, viewModels, nav) }
                    composable("settings/appearance") { BentoRouteBody("settings/appearance", settings, appViewModel, viewModels, nav) }
                    composable("settings/engine") { BentoRouteBody("settings/engine", settings, appViewModel, viewModels, nav) }
                    composable("settings/bots") { BentoRouteBody("settings/bots", settings, appViewModel, viewModels, nav) }
                    composable("settings/ai") { BentoRouteBody("settings/ai", settings, appViewModel, viewModels, nav) }
                    composable("settings/ai/custom") { BentoRouteBody("settings/ai/custom", settings, appViewModel, viewModels, nav) }
                    composable("settings/skills") { BentoRouteBody("settings/skills", settings, appViewModel, viewModels, nav) }
                    composable("settings/remote") { BentoRouteBody("settings/remote", settings, appViewModel, viewModels, nav) }
                    composable("inbox") { BentoRouteBody("inbox", settings, appViewModel, viewModels, nav) }
                    composable("inbox/article") { BentoRouteBody("inbox/article", settings, appViewModel, viewModels, nav) }
                    composable("feedback") { BentoRouteBody("feedback", settings, appViewModel, viewModels, nav) }
                    composable("server") { BentoRouteBody("server", settings, appViewModel, viewModels, nav) }
                    composable("capabilities") { BentoRouteBody("capabilities", settings, appViewModel, viewModels, nav) }
                }
            }
        }
        GrainOverlay()
        BentoDrawer(
            open = drawerOpen,
            currentRoute = currentRoute,
            onNavigate = { route -> nav.switchTo(route) },
            onDismiss = { drawerOpen = false },
        )
        AdminOverlay()
    }
}
