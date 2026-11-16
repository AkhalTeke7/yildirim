package com.pricealert.dossier.ui.nav
import com.pricealert.dossier.ui.theme.corner

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.Canvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import com.pricealert.dossier.R
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.shape.RoundedCornerShape
import com.pricealert.dossier.ui.i18n.Text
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.lifecycle.viewmodel.compose.viewModel
import com.pricealert.dossier.data.admin.AdminNav
import com.pricealert.dossier.data.admin.FeatureGate
import com.pricealert.dossier.data.admin.InboxStore
import com.pricealert.dossier.ui.admin.InboxScreen
import com.pricealert.dossier.ui.admin.FeedbackScreen
import com.pricealert.dossier.ui.admin.AdminOverlay
import com.pricealert.dossier.ui.admin.Gated
import com.pricealert.dossier.ui.ai.AiScreen
import com.pricealert.dossier.ui.alerts.AlertScreen
import com.pricealert.dossier.ui.checklist.ChecklistSection
import com.pricealert.dossier.ui.components.GrainOverlay
import com.pricealert.dossier.ui.components.LineIcon
import com.pricealert.dossier.ui.components.TabReveal
import com.pricealert.dossier.ui.journal.JournalScreen
import com.pricealert.dossier.ui.journal.JournalAnalysisScreen
import com.pricealert.dossier.ui.journal.JournalViewModel
import com.pricealert.dossier.ui.markets.MarketsScreen
import com.pricealert.dossier.ui.news.NewsScreen
import com.pricealert.dossier.ui.sessions.SessionsSection
import com.pricealert.dossier.ui.settings.SettingsScreen
import com.pricealert.dossier.ui.theme.Dossier
import com.pricealert.dossier.ui.theme.DossierColors
import com.pricealert.dossier.ui.theme.UiStyle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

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
    // Sessions and the pre-trade sheet are places you can go, not chapters of Markets:
    // a heading inside a scrolling list cannot be linked to, remembered or returned to.
    // They sit here in the order the website's sidebar lists them — the registry's own.
    Dest("sessions", "Sessions", "clock"),
    Dest("checklist", "Checklist", "checklist"),
    Dest("ai", "AI", "image"),
    Dest("inbox", "Inbox", "inbox"),
    Dest("feedback", "Feedback", "send"),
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
    // The drawer's state lives up here because the header button opens it and the panel
    // answers to it: one flag, two controls, never a state that disagrees with itself.
    var menuOpen by remember { mutableStateOf(false) }
    // A tapped announcement notification asks to open a screen (the inbox).
    val adminRoute by AdminNav.route.collectAsState()
    // The second UI is a whole shell, not a theme: its own header, floating nav,
    // destination sheet and tile language. Classic below is left exactly as it was.
    if (settings.uiStyle == UiStyle.BENTO) {
        BentoAppScaffold(appViewModel, nav, currentRoute, settings)
        return
    }
    LaunchedEffect(adminRoute) {
        adminRoute?.let { nav.switchTo(it); AdminNav.consume() }
    }

    Box(Modifier.fillMaxSize().background(palette.bg)) {
        // Edge-to-edge requires explicit IME insets even with adjustResize.
        // Resize the weighted content, not just the composer, to keep it above the keyboard.
        Column(Modifier.fillMaxSize().imePadding()) {
            Header(welcome = welcomeFor(currentRoute), onOpenMenu = { menuOpen = true })
            Row(Modifier.weight(1f).fillMaxWidth()) {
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
                        TabReveal { Gated("markets") { MarketsScreen() } }
                    }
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
                        val journalEntry = androidx.compose.runtime.remember(entry) { nav.getBackStackEntry("journal") }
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
                    // Both are sections, not screens: they bring no scroller of their
                    // own, so the page supplies one and they stay usable inside Markets
                    // as well as here.
                    composable("sessions") {
                        TabReveal { Gated("sessions") {
                            Column(
                                Modifier
                                    .fillMaxSize()
                                    .verticalScroll(rememberScrollState())
                                    .padding(horizontal = 16.dp),
                            ) {
                                SessionsSection()
                                Spacer(Modifier.height(28.dp))
                            }
                        } }
                    }
                    composable("checklist") {
                        TabReveal { Gated("checklist") {
                            Column(
                                Modifier
                                    .fillMaxSize()
                                    .verticalScroll(rememberScrollState())
                                    .padding(horizontal = 16.dp),
                            ) {
                                ChecklistSection()
                                Spacer(Modifier.height(28.dp))
                            }
                        } }
                    }
                    composable("ai") {
                        TabReveal { Gated("ai") { AiScreen(onOpenSettings = { nav.switchTo("settings") }) } }
                    }
                    composable("settings") {
                        TabReveal {
                            SettingsScreen(onTheme = appViewModel::setTheme, themeMode = settings.themeMode, onCustomTheme = appViewModel::setCustomTheme)
                        }
                    }
                }
            }
        }
        GrainOverlay()
        // The menu hangs over the page, so it is drawn after the grain: its labels stay
        // crisp while the page behind them keeps the paper texture.
        AppDrawer(
            currentRoute = currentRoute,
            onSelect = { route -> nav.switchTo(route) },
            open = menuOpen,
            onOpenChange = { menuOpen = it },
        )
        // Maintenance mode / forced update from the admin panel, drawn over everything else.
        AdminOverlay()
    }
}

internal fun androidx.navigation.NavHostController.switchTo(route: String) {
    navigate(route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

internal fun welcomeFor(route: String): String = when {
    route == "sessions" -> "Market Sessions"
    route == "checklist" -> "Pre-trade Checklist"
    route == "journal" || route.startsWith("journal/") -> "Trading Journal"
    route == "ai" -> "AI Console · Dossier Mode"
    route == "alerts" -> "Create & Track Alerts"
    route == "news" -> "Weekly Economic Pulse"
    route == "inbox" -> "Announcements"
    route == "feedback" -> "Send Feedback"
    route == "settings" -> "Settings & API Keys"
    else -> WELCOME
}

/** The Classic shell uses the actual adaptive launcher artwork, not the Bento badge. */
@Composable
private fun ClassicBrandIcon(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val launcher = remember(context) { context.getDrawable(R.mipmap.ic_launcher) }
    Canvas(modifier.semantics { contentDescription = "Yildirim"; role = Role.Image }) {
        launcher?.let { drawable ->
            // Draw at intrinsic size before scaling: the adaptive foreground's
            // 12dp insets must scale with the icon, not stay 12dp in a tiny header.
            val width = drawable.intrinsicWidth.takeIf { it > 0 } ?: size.width.toInt()
            val height = drawable.intrinsicHeight.takeIf { it > 0 } ?: size.height.toInt()
            if (width > 0 && height > 0) {
                drawable.setBounds(0, 0, width, height)
                val canvas = drawContext.canvas.nativeCanvas
                val save = canvas.save()
                canvas.scale(size.width / width, size.height / height)
                drawable.draw(canvas)
                canvas.restoreToCount(save)
            }
        }
    }
}

@Composable
private fun Header(welcome: String, onOpenMenu: () -> Unit) {
    val palette = Dossier.colors
    if (welcome == "AI Console · Dossier Mode" || welcome == "Settings & API Keys") {
        Row(Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.systemBars).height(68.dp)
            .padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
            MenuButton(palette, onOpenMenu)
            Spacer(Modifier.width(12.dp))
            ClassicBrandIcon(Modifier.size(42.dp))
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
        MenuButton(palette, onOpenMenu)
        Spacer(Modifier.width(12.dp))
        ClassicBrandIcon(Modifier.size(34.dp))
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


/**
 * The menu button — the same control the browser's header carries. The phone used to open
 * the drawer from a tab standing on the left edge of the page; the user crossed that out
 * ("this part is too big") and asked for this button on both surfaces instead.
 */
@Composable
private fun MenuButton(palette: DossierColors, onOpenMenu: () -> Unit) {
    Box(
        Modifier
            .size(38.dp)
            .clip(Dossier.corner(10.dp))
            .background(palette.panel2)
            .border(1.dp, palette.lineStrong, Dossier.corner(10.dp))
            .clickable(onClick = onOpenMenu)
            .semantics { contentDescription = "Open the menu" },
        contentAlignment = Alignment.Center,
    ) {
        LineIcon("menu", size = 18.dp, tint = palette.bone)
    }
}

/** How wide the drawer's panel is when it is out. */
private val DRAWER_WIDTH = 268.dp

/**
 * The menu, hung off the left edge of the phone.
 *
 * There is no bar at the bottom any more and no rail down the side: a permanent strip
 * of eight words is a sixth of a phone's width spent on a list you consult twice an
 * hour. The drawer is hidden until it is pulled in — press the handle, or anywhere in
 * the first 20dp of the page, and drag right; drag it back to dismiss. The handle sits
 * at mid-height on the very edge, where a thumb coming from off-screen already is, so
 * the pull needs no precision.
 */
@Composable
private fun AppDrawer(
    currentRoute: String,
    onSelect: (String) -> Unit,
    open: Boolean,
    onOpenChange: (Boolean) -> Unit,
) {
    val palette = Dossier.colors
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    // Keyed on the width: a rotation recomputes the pixels rather than leaving the
    // drawer half off a screen it was not measured against.
    val widthPx = with(density) { DRAWER_WIDTH.toPx() }
    val rtl = false
    val closedOffset = if (rtl) widthPx else -widthPx
    // -widthPx is closed (the panel sits fully off the screen), 0 is open.
    val offset = remember(widthPx) { Animatable(closedOffset) }
    // The flag lives in the scaffold, because the header's button owns the other end of
    // it. Everything that moves the panel — that button, a drag, choosing a destination —
    // moves the flag, and the panel follows it from wherever it happens to be.
    LaunchedEffect(open, widthPx, rtl) {
        offset.animateTo(
            targetValue = if (open) 0f else closedOffset,
            animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing),
        )
    }

    // A release can leave the panel anywhere between the two edges, so it is animated to
    // the flag's target here as well as by the effect above: the flag may already hold the
    // value the drag decided, and a state that never changes fires no effect.
    val settle = { want: Boolean ->
        onOpenChange(want)
        scope.launch {
            offset.animateTo(
                targetValue = if (want) 0f else closedOffset,
                animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing),
            )
        }
    }

    val drag = rememberDraggableState { delta ->
        scope.launch { offset.snapTo((offset.value + if (rtl) -delta else delta).coerceIn(minOf(closedOffset, 0f), maxOf(closedOffset, 0f))) }
    }
    // `draggable` hands the release a suspended scope, so the signature has to say so.
    val onDragStopped: suspend CoroutineScope.(Float) -> Unit = { velocity ->
        // Past the middle, or flicked: the gesture decided, not the pixel count alone.
        settle(if (rtl) offset.value < widthPx / 2f || velocity < -700f else offset.value > -widthPx / 2f || velocity > 700f)
    }

    // Its own Box, so the pieces that hang off the left edge can say `align`.
    Box(Modifier.fillMaxSize()) {
        // The scrim dims the page and takes the tap that closes the menu.
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = (1f - kotlin.math.abs(offset.value) / widthPx).coerceIn(0f, 1f) }
                .background(palette.bg.copy(alpha = 0.62f))
                .then(if (open) Modifier.clickable { settle(false) } else Modifier)
        )

        Column(
            Modifier
                .align(Alignment.CenterStart)
                .offset { IntOffset(offset.value.toInt(), 0) }
                .width(DRAWER_WIDTH)
                .fillMaxHeight()
                .background(palette.panel)
                .draggable(drag, Orientation.Horizontal, onDragStopped = onDragStopped),
        ) {
            Row(
                Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.statusBars)
                    .padding(start = 20.dp, end = 16.dp, top = 18.dp, bottom = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ClassicBrandIcon(Modifier.size(34.dp))
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        "Yildirim",
                        fontFamily = Dossier.fonts.fraunces,
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp,
                        color = palette.bone,
                    )
                    Text(
                        "TRADE DOSSIER",
                        fontFamily = Dossier.fonts.jetbrainsMono,
                        fontSize = 8.sp,
                        letterSpacing = 1.4.sp,
                        color = palette.dim,
                    )
                }
                // The panel's own way out, the same one the browser's panel carries: the
                // scrim covers the header, so closing must not depend on reaching it.
                Box(
                    Modifier
                        .size(30.dp)
                        .clip(Dossier.corner(9.dp))
                        .background(palette.panel2)
                        .border(1.dp, palette.line, Dossier.corner(9.dp))
                        .clickable { settle(false) }
                        .semantics { contentDescription = "Close the menu" },
                    contentAlignment = Alignment.Center,
                ) {
                    LineIcon("close", size = 15.dp, tint = palette.muted)
                }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(palette.line))
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                val gate by FeatureGate.state.collectAsState()
                val inbox by InboxStore.items.collectAsState()
                destinations.filter { gate.enabled(it.route) }.forEach { d ->
                    val unread = if (d.route == "inbox") inbox.count { !it.read } else 0
                    DrawerItem(if (unread > 0) d.copy(label = "${d.label} ($unread)") else d, currentRoute == d.route || currentRoute.startsWith("${d.route}/")) {
                        settle(false)
                        onSelect(d.route)
                    }
                }
            }
        }
    }
}

/**
 * One destination in the drawer: the browser's line icon, the page's name, and one
 * filled pill — the same shape the website's sidebar uses, so the two read alike.
 */
@Composable
private fun DrawerItem(d: Dest, active: Boolean, onClick: () -> Unit) {
    val palette = Dossier.colors
    val tint by androidx.compose.animation.animateColorAsState(
        targetValue = if (active) palette.accent else palette.muted,
        animationSpec = tween(200),
        label = "drawerTint",
    )
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp)
            .clip(Dossier.corner(10.dp))
            .background(if (active) palette.panel2 else androidx.compose.ui.graphics.Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LineIcon(d.icon, size = 19.dp, tint = tint)
        Spacer(Modifier.width(12.dp))
        Text(
            d.label,
            Modifier.weight(1f),
            fontFamily = Dossier.fonts.inter,
            fontSize = 14.sp,
            color = if (active) palette.bone else palette.muted,
            maxLines = 1,
        )
        if (active) {
            Box(Modifier.width(3.dp).height(16.dp).clip(Dossier.corner(2.dp)).background(palette.accent))
        }
    }
}
