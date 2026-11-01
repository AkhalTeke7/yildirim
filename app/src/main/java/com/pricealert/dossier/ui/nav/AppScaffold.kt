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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import com.pricealert.dossier.ui.components.GrainOverlay
import com.pricealert.dossier.ui.components.LineIcon
import com.pricealert.dossier.ui.components.TabReveal
import com.pricealert.dossier.ui.journal.JournalScreen
import com.pricealert.dossier.ui.journal.JournalAnalysisScreen
import com.pricealert.dossier.ui.journal.JournalViewModel
import com.pricealert.dossier.ui.markets.MarketsScreen
import com.pricealert.dossier.ui.news.NewsScreen
import com.pricealert.dossier.ui.settings.SettingsScreen
import com.pricealert.dossier.ui.theme.Dossier

/**
 * A destination: route, the word under the icon, and the *browser's* icon name.
 *
 * The names are the keys of `NAV_ICONS` in `js/app.js` — `markets` is `indicators`
 * there, `alerts` is `bell`, `settings` is `sliders` — so both surfaces draw the same
 * drawing from the same 24-unit path set rather than the phone borrowing Material's
 * filled glyphs.
 */
private data class Dest(val route: String, val label: String, val icon: String)

private val destinations = listOf(
    Dest("markets", "Markets", "indicators"),
    Dest("alerts", "Alert", "bell"),
    Dest("journal", "Journal", "book"),
    Dest("news", "News", "news"),
    // Sessions and the pre-trade sheet are not pages of their own any more: they are
    // sections at the bottom of Markets, under their own headings.
    Dest("ai", "AI", "image"),
    Dest("settings", "Settings", "sliders"),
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
                    // Each page is wrapped in its own reveal scope: arriving at a tab
                    // builds it from the first card to the last, every time.
                    composable("markets") {
                        TabReveal { MarketsScreen() }
                    }
                    composable("alerts") { TabReveal { AlertScreen() } }
                    composable("journal") { entry ->
                        val journalViewModel: JournalViewModel = viewModel(entry)
                        TabReveal {
                            JournalScreen(journalViewModel, onAnalyze = { nav.navigate("journal/analyze") })
                        }
                    }
                    composable("journal/analyze") { entry ->
                        val journalEntry = androidx.compose.runtime.remember(entry) { nav.getBackStackEntry("journal") }
                        val journalViewModel: JournalViewModel = viewModel(journalEntry)
                        TabReveal {
                            JournalAnalysisScreen(journalViewModel, onBack = { nav.popBackStack() })
                        }
                    }
                    composable("news") { TabReveal { NewsScreen() } }
                    composable("ai") {
                        TabReveal { AiScreen(onOpenSettings = { nav.switchTo("settings") }) }
                    }
                    composable("settings") {
                        TabReveal {
                            SettingsScreen(onTheme = appViewModel::setTheme, themeMode = settings.themeMode)
                        }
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
    val tint by androidx.compose.animation.animateColorAsState(
        targetValue = if (active) palette.accent else palette.muted,
        animationSpec = tween(220),
        label = "railTint",
    )
    Column(
        Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (active) palette.panel2 else androidx.compose.ui.graphics.Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 9.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        LineIcon(d.icon, size = 21.dp, tint = tint)
        Spacer(Modifier.height(5.dp))
        Text(
            d.label,
            fontFamily = Dossier.fonts.jetbrainsMono,
            fontSize = 9.sp,
            letterSpacing = 1.sp,
            color = if (active) palette.bone else palette.dim,
        )
    }
}

/**
 * The phone's bar across the bottom: six destinations, all of them on screen, none of
 * them scrolling.
 *
 * It used to be a horizontally scrolling strip with a 62dp minimum per item, which is
 * 372dp of content on a 360dp phone — so the bar slid sideways under the thumb, the
 * selected item could sit half off-screen, and the thing you were looking at moved
 * whenever you pressed it. Each destination now takes an equal slice of whatever width
 * the phone has, and the icon is drawn from the browser's line set in a rounded tile
 * that lifts and colours when it is the page you are on.
 */
@Composable
private fun BottomNav(currentRoute: String, onSelect: (String) -> Unit) {
    val palette = Dossier.colors
    Column(Modifier.fillMaxWidth().background(palette.panel)) {
        // A hairline instead of a shadow: the page above is paper, not a floating layer.
        Box(Modifier.fillMaxWidth().height(1.dp).background(palette.line))
        Row(
            Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.systemBars)
                .padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            destinations.forEach { d ->
                val active = currentRoute == d.route || currentRoute.startsWith("${d.route}/")
                NavItem(d, active, Modifier.weight(1f)) { onSelect(d.route) }
            }
        }
    }
}

/** One destination: rounded tile, line icon inside it, the word underneath. */
@Composable
private fun NavItem(d: Dest, active: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val palette = Dossier.colors
    val tint by androidx.compose.animation.animateColorAsState(
        targetValue = if (active) palette.accent else palette.muted,
        animationSpec = tween(220),
        label = "navTint",
    )
    val tile by androidx.compose.animation.animateColorAsState(
        targetValue = if (active) palette.accent.copy(alpha = 0.14f) else androidx.compose.ui.graphics.Color.Transparent,
        animationSpec = tween(220),
        label = "navTile",
    )
    Column(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 3.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // The tile tints and the icon warms; nothing moves. A bar that shifts under
        // the thumb is exactly what this was asked to stop doing.
        Box(
            Modifier
                .size(width = 44.dp, height = 28.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(tile),
            contentAlignment = Alignment.Center,
        ) {
            LineIcon(d.icon, size = 19.dp, tint = tint)
        }
        Text(
            d.label,
            fontFamily = Dossier.fonts.jetbrainsMono,
            fontSize = 8.5.sp,
            letterSpacing = 0.4.sp,
            maxLines = 1,
            softWrap = false,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            color = if (active) palette.bone else palette.dim,
        )
    }
}
