package com.pricealert.dossier.ui.nav

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.Image
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.LocalDensity
import com.pricealert.dossier.R
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Book
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Newspaper
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.lifecycle.viewmodel.compose.viewModel
import com.pricealert.dossier.ui.ai.AiScreen
import com.pricealert.dossier.ui.alerts.AlertScreen
import com.pricealert.dossier.ui.checklist.ChecklistScreen
import com.pricealert.dossier.ui.components.GrainOverlay
import com.pricealert.dossier.ui.journal.JournalScreen
import com.pricealert.dossier.ui.journal.JournalAnalysisScreen
import com.pricealert.dossier.ui.journal.JournalViewModel
import com.pricealert.dossier.ui.markets.MarketsScreen
import com.pricealert.dossier.ui.news.NewsScreen
import com.pricealert.dossier.ui.sessions.SessionsScreen
import com.pricealert.dossier.ui.settings.SettingsScreen
import com.pricealert.dossier.ui.theme.Dossier

private data class Dest(val route: String, val label: String, val icon: ImageVector)

private val destinations = listOf(
    Dest("markets", "Markets", Icons.Filled.Bolt),
    Dest("alerts", "Alert", Icons.Filled.NotificationsActive),
    Dest("journal", "Journal", Icons.Filled.Book),
    Dest("news", "News", Icons.Filled.Newspaper),
    Dest("sessions", "Sessions", Icons.Filled.Schedule),
    Dest("checklist", "Checklist", Icons.Filled.Checklist),
    Dest("ai", "AI", Icons.Filled.Memory),
    Dest("settings", "Settings", Icons.Filled.Settings),
)

private const val WELCOME = "Welcome to Yildirim"

@Composable
fun AppScaffold(appViewModel: AppViewModel) {
    val nav = rememberNavController()
    val palette = Dossier.colors
    val settings by appViewModel.settings.collectAsState()
    val backStack by nav.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination?.route ?: "markets"

    val keyboardOpen = WindowInsets.ime.getBottom(LocalDensity.current) > 0

    Box(Modifier.fillMaxSize().background(palette.bg)) {
        // Edge-to-edge requires explicit IME insets even with adjustResize.
        // Resize the weighted content, not just the composer, to keep it above the keyboard.
        Column(Modifier.fillMaxSize().imePadding()) {
            Header(welcome = welcomeFor(currentRoute))
            Row(Modifier.weight(1f).fillMaxWidth()) {
                // Rail on wide screens — the website's left sidebar.
                if (androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp >= 720) {
                    NavRail(currentRoute) { route -> nav.switchTo(route) }
                }
                NavHost(
                    navController = nav,
                    startDestination = "markets",
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    enterTransition = {
                        fadeIn(tween(280)) + slideInHorizontally(tween(380)) { it / 14 }
                    },
                    exitTransition = {
                        fadeOut(tween(220)) + slideOutHorizontally(tween(300)) { -it / 14 }
                    },
                    popEnterTransition = {
                        fadeIn(tween(280)) + slideInHorizontally(tween(380)) { -it / 14 }
                    },
                    popExitTransition = {
                        fadeOut(tween(220)) + slideOutHorizontally(tween(300)) { it / 14 }
                    },
                ) {
                    composable("markets") {
                        MarketsScreen()
                    }
                    composable("alerts") { AlertScreen() }
                    composable("journal") { entry ->
                        val journalViewModel: JournalViewModel = viewModel(entry)
                        JournalScreen(journalViewModel, onAnalyze = { nav.navigate("journal/analyze") })
                    }
                    composable("journal/analyze") { entry ->
                        val journalEntry = androidx.compose.runtime.remember(entry) { nav.getBackStackEntry("journal") }
                        val journalViewModel: JournalViewModel = viewModel(journalEntry)
                        JournalAnalysisScreen(journalViewModel, onBack = { nav.popBackStack() })
                    }
                    composable("news") { NewsScreen() }
                    composable("sessions") { SessionsScreen() }
                    composable("checklist") { ChecklistScreen() }
                    composable("ai") { AiScreen(onOpenSettings = { nav.switchTo("settings") }) }
                    composable("settings") {
                        SettingsScreen(onTheme = appViewModel::setTheme, themeMode = settings.themeMode)
                    }
                }
            }
            if (androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp < 720 && !keyboardOpen) {
                BottomNav(currentRoute) { route -> nav.switchTo(route) }
            }
        }
        GrainOverlay()
    }
}

private fun androidx.navigation.NavHostController.switchTo(route: String) {
    navigate(route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

private fun welcomeFor(route: String): String = when {
    route == "journal" || route.startsWith("journal/") -> "Trading Journal"
    route == "ai" -> "AI Console · Dossier Mode"
    route == "alerts" -> "Create & Track Alerts"
    route == "news" -> "Weekly Economic Pulse"
    route == "sessions" -> "Market Sessions"
    route == "checklist" -> "Pre-Trade Checklist"
    route == "settings" -> "Settings & API Keys"
    else -> WELCOME
}

@Composable
private fun Header(welcome: String) {
    val palette = Dossier.colors
    if (welcome == "AI Console · Dossier Mode" || welcome == "Settings & API Keys") {
        Row(Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.systemBars).height(68.dp)
            .padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
            Image(painterResource(R.drawable.ic_app_logo), "Yildirim", Modifier.size(42.dp).clip(RoundedCornerShape(13.dp)))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Yildirim", fontFamily = Dossier.fonts.fraunces, fontWeight = FontWeight.Bold,
                    fontSize = 21.sp, color = palette.bone)
                Text(welcome.uppercase(), fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 8.5.sp,
                    letterSpacing = 1.sp, color = palette.muted, maxLines = 1)
            }
        }
        return
    }
    Row(
        Modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.systemBars)
            .height(64.dp)
            .padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(painterResource(R.drawable.ic_app_logo), "Yildirim", Modifier.size(34.dp).clip(RoundedCornerShape(8.dp)))
        Spacer(Modifier.width(10.dp))
        Column {
            Text(
                "Yildirim",
                fontFamily = Dossier.fonts.spaceGrotesk,
                fontWeight = FontWeight.SemiBold,
                color = palette.bone,
                fontSize = 16.sp,
            )
            Text(
                "𐰀 𐰴 𐰚 𐰀 𐰠 · 𐱅 𐰀 𐰚 𐰀",
                fontFamily = Dossier.fonts.orkhon,
                color = palette.dim,
                fontSize = 8.5.sp,
                maxLines = 1,
            )
        }
        Spacer(Modifier.width(12.dp))
        Box(Modifier.width(1.dp).height(20.dp).background(palette.lineStrong))
        Spacer(Modifier.width(12.dp))
        Text(
            welcome,
            fontFamily = Dossier.fonts.inter,
            color = palette.muted,
            fontSize = 12.5.sp,
            modifier = Modifier.weight(1f),
            maxLines = 1,
        )
    }
}

@Composable
private fun NavRail(currentRoute: String, onSelect: (String) -> Unit) {
    val palette = Dossier.colors
    Column(
        Modifier
            .width(96.dp)
            .fillMaxHeight()
            .background(palette.panel)
            .verticalScroll(rememberScrollState())
            .padding(vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        destinations.forEach { d ->
            RailItem(d, currentRoute == d.route || currentRoute.startsWith("${d.route}/")) { onSelect(d.route) }
        }
    }
}

@Composable
private fun RailItem(d: Dest, active: Boolean, onClick: () -> Unit) {
    val palette = Dossier.colors
    Column(
        Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (active) palette.panel2 else androidx.compose.ui.graphics.Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 9.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            d.icon, null,
            tint = if (active) palette.accent else palette.muted,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.height(4.dp))
        Text(
            d.label,
            fontFamily = Dossier.fonts.jetbrainsMono,
            fontSize = 9.sp,
            letterSpacing = 1.sp,
            color = if (active) palette.bone else palette.dim,
        )
    }
}

@Composable
private fun BottomNav(currentRoute: String, onSelect: (String) -> Unit) {
    val palette = Dossier.colors
    // Eight destinations no longer fit a small phone at a readable size, so the bar
    // gives each one an equal slice of the width and scrolls when that slice would
    // fall below a thumb's width.
    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.systemBars)
            .background(palette.panel),
    ) {
        val itemWidth = maxOf(maxWidth / destinations.size.toFloat(), 62.dp)
        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(vertical = 6.dp),
        ) {
            destinations.forEach { d ->
                val active = currentRoute == d.route || currentRoute.startsWith("${d.route}/")
                Column(
                    Modifier
                        .width(itemWidth)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onSelect(d.route) }
                        .padding(vertical = 5.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(
                        d.icon, null,
                        tint = if (active) palette.accent else palette.muted,
                        modifier = Modifier.size(19.dp),
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        d.label,
                        fontFamily = Dossier.fonts.jetbrainsMono,
                        fontSize = 8.5.sp,
                        letterSpacing = 0.8.sp,
                        maxLines = 1,
                        color = if (active) palette.bone else palette.dim,
                    )
                }
            }
        }
    }
}
