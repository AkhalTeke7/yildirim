package com.pricealert.dossier.ui.nav

import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import com.pricealert.dossier.data.AppSettings
import com.pricealert.dossier.data.admin.AdminNav
import com.pricealert.dossier.ui.admin.AdminOverlay
import com.pricealert.dossier.ui.admin.FeedbackScreen
import com.pricealert.dossier.ui.admin.Gated
import com.pricealert.dossier.ui.admin.InboxScreen
import com.pricealert.dossier.ui.ai.AiScreen
import com.pricealert.dossier.ui.alerts.AlertScreen
import com.pricealert.dossier.ui.checklist.ChecklistSection
import com.pricealert.dossier.ui.components.BentoFloatingNav
import com.pricealert.dossier.ui.components.BentoHeader
import com.pricealert.dossier.ui.components.BentoMoreSheet
import com.pricealert.dossier.ui.components.BentoNavItem
import com.pricealert.dossier.ui.components.GrainOverlay
import com.pricealert.dossier.ui.components.TabReveal
import com.pricealert.dossier.ui.journal.JournalAnalysisScreen
import com.pricealert.dossier.ui.journal.JournalScreen
import com.pricealert.dossier.ui.journal.JournalViewModel
import com.pricealert.dossier.ui.markets.MarketsScreen
import com.pricealert.dossier.ui.news.NewsScreen
import com.pricealert.dossier.ui.sessions.SessionsSection
import com.pricealert.dossier.ui.settings.SettingsScreen
import com.pricealert.dossier.ui.theme.Dossier

/**
 * Bento's native shell. The same phone data and the same ten destinations as
 * [AppScaffold], but a different graphic language: flower brand, floating pill
 * nav, a bottom sheet of tiled destinations, and shared components that become
 * 28dp tiles through `Dossier.bentoMode`. Classic is never mounted here.
 */

private val BENTO_PRIMARY = listOf(
    BentoNavItem("markets", "Markets", "indicators"),
    BentoNavItem("alerts", "Alerts", "bell"),
    BentoNavItem("journal", "Journal", "book"),
    BentoNavItem("journal/analyze", "Analyze", "activity"),
)

private val BENTO_ALL = listOf(
    BentoNavItem("markets", "Markets", "indicators"),
    BentoNavItem("alerts", "Alerts", "bell"),
    BentoNavItem("journal", "Journal", "book"),
    BentoNavItem("journal/analyze", "Analyze", "activity"),
    BentoNavItem("news", "News", "news"),
    BentoNavItem("sessions", "Sessions", "clock"),
    BentoNavItem("checklist", "Checklist", "checklist"),
    BentoNavItem("ai", "AI", "image"),
    BentoNavItem("inbox", "Inbox", "inbox"),
    BentoNavItem("feedback", "Feedback", "send"),
    BentoNavItem("settings", "Settings", "sliders"),
)

@Composable
fun BentoAppScaffold(
    appViewModel: AppViewModel,
    nav: NavHostController,
    currentRoute: String,
    settings: AppSettings,
) {
    val b = Dossier.bento
    var moreOpen by remember { mutableStateOf(false) }
    val adminRoute by AdminNav.route.collectAsState()
    LaunchedEffect(adminRoute) {
        adminRoute?.let { nav.switchTo(it); AdminNav.consume() }
    }

    Box(Modifier.fillMaxSize().background(b.page)) {
        Column(Modifier.fillMaxSize().imePadding()) {
            BentoHeader(welcomeFor(currentRoute), onMenu = { moreOpen = true })
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 96.dp),
            ) {
                NavHost(
                    navController = nav,
                    startDestination = "markets",
                    modifier = Modifier.fillMaxSize(),
                    enterTransition = { fadeIn(tween(280)) + slideInHorizontally(tween(380)) { it / 14 } },
                    exitTransition = { fadeOut(tween(220)) + slideOutHorizontally(tween(300)) { -it / 14 } },
                    popEnterTransition = { fadeIn(tween(280)) + slideInHorizontally(tween(380)) { -it / 14 } },
                    popExitTransition = { fadeOut(tween(220)) + slideOutHorizontally(tween(300)) { it / 14 } },
                ) {
                    composable("markets") { TabReveal { Gated("markets") { MarketsScreen() } } }
                    composable("alerts") { TabReveal { Gated("alerts") { AlertScreen() } } }
                    composable("journal") { entry ->
                        val journalViewModel: JournalViewModel = viewModel(entry)
                        TabReveal {
                            Gated("journal") {
                                JournalScreen(journalViewModel, onAnalyze = { nav.navigate("journal/analyze") })
                            }
                        }
                    }
                    composable("journal/analyze") { entry ->
                        val journalEntry = remember(entry) { nav.getBackStackEntry("journal") }
                        val journalViewModel: JournalViewModel = viewModel(journalEntry)
                        TabReveal {
                            Gated("journal") {
                                JournalAnalysisScreen(journalViewModel, onBack = { nav.popBackStack() })
                            }
                        }
                    }
                    composable("inbox") { TabReveal { Gated("inbox") { InboxScreen() } } }
                    composable("feedback") { TabReveal { Gated("feedback") { FeedbackScreen() } } }
                    composable("news") { TabReveal { Gated("news") { NewsScreen() } } }
                    composable("sessions") {
                        TabReveal {
                            Gated("sessions") {
                                Column(
                                    Modifier
                                        .fillMaxSize()
                                        .verticalScroll(rememberScrollState())
                                        .padding(horizontal = 16.dp),
                                ) {
                                    SessionsSection()
                                    Spacer(Modifier.height(28.dp))
                                }
                            }
                        }
                    }
                    composable("checklist") {
                        TabReveal {
                            Gated("checklist") {
                                Column(
                                    Modifier
                                        .fillMaxSize()
                                        .verticalScroll(rememberScrollState())
                                        .padding(horizontal = 16.dp),
                                ) {
                                    ChecklistSection()
                                    Spacer(Modifier.height(28.dp))
                                }
                            }
                        }
                    }
                    composable("ai") {
                        TabReveal { Gated("ai") { AiScreen(onOpenSettings = { nav.switchTo("settings") }) } }
                    }
                    composable("settings") {
                        TabReveal {
                            SettingsScreen(
                                onTheme = appViewModel::setTheme,
                                themeMode = settings.themeMode,
                                onCustomTheme = appViewModel::setCustomTheme,
                            )
                        }
                    }
                }
            }
        }
        GrainOverlay()
        BentoFloatingNav(
            items = BENTO_PRIMARY,
            currentRoute = currentRoute,
            onSelect = { route -> nav.switchTo(route) },
            onMore = { moreOpen = true },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(16.dp)
                .windowInsetsPadding(WindowInsets.systemBars),
        )
        BentoMoreSheet(
            open = moreOpen,
            items = BENTO_ALL,
            currentRoute = currentRoute,
            onSelect = { route -> nav.switchTo(route) },
            onDismiss = { moreOpen = false },
            themeMode = settings.themeMode,
            onTheme = appViewModel::setTheme,
            uiStyle = settings.uiStyle,
            onUiStyle = appViewModel::setUiStyle,
        )
        AdminOverlay()
    }
}
