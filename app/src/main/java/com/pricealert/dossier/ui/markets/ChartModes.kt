package com.pricealert.dossier.ui.markets
import com.pricealert.dossier.ui.theme.corner

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.layout.layout
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.zIndex
import kotlin.math.roundToInt
import androidx.compose.material3.DropdownMenu
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pricealert.dossier.data.PairMeta
import com.pricealert.dossier.data.TRACKED_PAIRS
import com.pricealert.dossier.data.local.ChartSnapshot
import com.pricealert.dossier.data.local.ChartTimeframe
import com.pricealert.dossier.ui.bento.BentoGlyph
import com.pricealert.dossier.ui.bento.BentoGlyphPaths
import com.pricealert.dossier.ui.components.DossierTextField
import com.pricealert.dossier.ui.components.LineIcon
import com.pricealert.dossier.ui.components.SpotlightDropdownMenuItem
import com.pricealert.dossier.ui.i18n.Text
import com.pricealert.dossier.ui.theme.BentoColors
import com.pricealert.dossier.ui.theme.Dossier
import com.pricealert.dossier.ui.theme.contrastRatio

/**
 * The chart's three modes, drawn from one control set.
 *
 * The reference frames (the card, the full window, and the full window with the
 * pencil pressed) present one chart in three ways rather than three separate charts:
 *
 *  - [ChartCardHeader] / [ChartMarketSelect] / [ChartSegmentedPair] /
 *    [ChartTimeframeRow] / [ChartBarsSelect] / [ChartIndicatorsChip] /
 *    [ChartLegendLine] / [ChartPillButton] / [ChartIconButton] / [ChartToolRail]
 *    are declared once here and shared across both surfaces;
 *  - in the card, `Alert line` sits in the left slot beside `Backtest`
 *    and there is no bottom tool bar beneath the plot.
 *
 * Colours are theme tokens only — Night, Day, Dawn, Navy and custom palettes
 * repaint the exact same shapes without literal hex values.
 */
internal object ChartModeSpec {
    /** Height of compact controls (`300 ⌄`, `Indicators · 2`, top-right pills). */
    val controlHeight: Dp = 34.dp

    /** Height of the floating corner tiles (`✎`, `🔔`, `✕`) in full screen. */
    val floatingTile: Dp = 40.dp

    /** Side of every square icon control in the command strips. */
    val iconSize: Dp = 32.dp

    /** Side of each tool cell inside the vertical drawing rail. */
    val activeTile: Dp = 36.dp
}

/**
 * `Alert line | Backtest` — the card's two primary actions side by side.
 *
 * Placed inside a subtle tinted track matching the reference frame: the left pill
 * wears `filled`/`onFilled` and arms or cancels the alert line on the plot; the
 * right pill wears `accent`/`onAccent` and opens (or exits) historical replay.
 */
@Composable
internal fun ChartSegmentedPair(
    alertArmed: Boolean,
    replaying: Boolean,
    onAlert: () -> Unit,
    onReplay: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val palette = Dossier.colors
    Row(
        modifier
            .clip(Dossier.corner(12.dp))
            .background(palette.bone.copy(alpha = 0.045f))
            .border(1.dp, palette.line, Dossier.corner(12.dp))
            .padding(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PairActionPill(
            label = "Alert line",
            contentDescription = if (alertArmed) "Cancel the alert line" else "Alert line",
            icon = {
                if (alertArmed) {
                    Dot(palette.up)
                    Spacer(Modifier.width(5.dp))
                }
                LineIcon("bell", size = 14.dp, tint = palette.onFilled)
            },
            isSelected = alertArmed,
            background = palette.filled,
            ink = palette.onFilled,
            onClick = onAlert,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(6.dp))
        PairActionPill(
            label = if (replaying) "Exit replay" else "Backtest",
            contentDescription = if (replaying) "Exit backtest" else "Backtest",
            icon = {
                LineIcon(
                    "clock",
                    size = 14.dp,
                    tint = if (enabled) palette.onAccent else palette.dim,
                )
            },
            isSelected = replaying,
            background = if (enabled) palette.accent else palette.panel2,
            ink = if (enabled) palette.onAccent else palette.dim,
            onClick = { if (enabled) onReplay() },
            modifier = Modifier.weight(1.25f),
            enabled = enabled,
        )
    }
}

@Composable
private fun PairActionPill(
    label: String,
    contentDescription: String,
    icon: @Composable () -> Unit,
    isSelected: Boolean,
    background: Color,
    ink: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val description = contentDescription
    Row(
        modifier
            .height(ChartModeSpec.controlHeight)
            .clip(Dossier.corner(9.dp))
            .background(background)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics {
                this.selected = isSelected
                this.contentDescription = description
            }
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        icon()
        Spacer(Modifier.width(7.dp))
        Text(
            label,
            fontFamily = Dossier.fonts.jetbrainsMono,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Medium,
            color = ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun Dot(color: Color) {
    Box(Modifier.size(7.dp).clip(CircleShape).background(color))
}

/** Which feed state the chart card's pill names — the dashboard head's five states. */
internal enum class ChartFeedState { LIVE, UPDATING, CACHED, ISSUE, WAITING }

/**
 * Reads the feed the way the dashboard's chart head does: a socket that answered
 * and is not still loading is live, a failure is an issue, a request in flight is
 * updating, stored bars with no socket are cached, and nothing at all is waiting.
 */
internal fun chartFeedState(snapshot: ChartSnapshot): ChartFeedState {
    val live = snapshot.status.startsWith("Live", ignoreCase = true) && !snapshot.loading && !snapshot.failed
    return when {
        snapshot.failed -> ChartFeedState.ISSUE
        live -> ChartFeedState.LIVE
        snapshot.loading -> ChartFeedState.UPDATING
        snapshot.candles.isNotEmpty() -> ChartFeedState.CACHED
        else -> ChartFeedState.WAITING
    }
}

/**
 * The Bento chart card's feed pill at the end of the timeframe row, which is
 * where the card names its instrument and its candle width. It is a *state*
 * lamp only: the reload circle that used to sit beside it is gone from every
 * chart surface, phone and web — the feed re-fetches on instrument, timeframe
 * and replay changes, and a manual reload only invited a tap that threw the
 * tape away.
 *
 * A replay owns the tape while it runs, so the pill says REPLAY.
 */
@Composable
internal fun ChartFeedControls(
    snapshot: ChartSnapshot,
    replaying: Boolean,
    modifier: Modifier = Modifier,
) {
    val b = Dossier.bento
    val state = chartFeedState(snapshot)
    val label = if (replaying) "REPLAY" else when (state) {
        ChartFeedState.LIVE -> "LIVE"
        ChartFeedState.UPDATING -> "UPDATING"
        ChartFeedState.CACHED -> "CACHED"
        ChartFeedState.ISSUE -> "FEED ISSUE"
        ChartFeedState.WAITING -> "WAITING"
    }
    val tone = when {
        replaying -> b.violet to b.onViolet
        state == ChartFeedState.LIVE -> b.accent to b.onAccent
        state == ChartFeedState.ISSUE -> b.rose to b.onRose
        else -> b.surface2 to b.inkSoft
    }
    val background = tone.first
    val foreground = tone.second
    Row(
        modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            Modifier
                .clip(Dossier.corner(999.dp))
                .background(background)
                .padding(horizontal = 9.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Box(
                Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(foreground),
            )
            Text(
                label,
                fontFamily = Dossier.fonts.jetbrainsMono,
                fontWeight = FontWeight.Bold,
                fontSize = 9.sp,
                letterSpacing = 0.8.sp,
                color = foreground,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

/**
 * The timeframe row: plain labels on the page with the active one underlined in
 * the accent above a shared hairline rule.
 */
@Composable
internal fun ChartTimeframeRow(
    interval: String,
    onInterval: (String) -> Unit,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
    /** Landscape full screen: a shorter row so the plot keeps the scarce height. */
    compact: Boolean = false,
) {
    if (Dossier.bentoMode) {
        val b = Dossier.bento
        val pill = Dossier.corner(999.dp)
        Row(
            modifier
                .fillMaxWidth()
                .clip(pill)
                .background(b.surface)
                .border(1.dp, b.hairline, pill)
                .padding(horizontal = 6.dp, vertical = if (compact) 2.dp else 5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ChartTimeframe.all.forEach { frame ->
                    val active = frame.value == interval
                    Box(
                        Modifier
                            .clip(pill)
                            .background(if (active) b.surface2 else Color.Transparent)
                            .border(
                                if (active) 2.dp else 0.dp,
                                if (active) b.accent else Color.Transparent,
                                pill,
                            )
                            .clickable(role = Role.Tab) { onInterval(frame.value) }
                            .semantics {
                                selected = active
                                contentDescription = "Timeframe ${frame.label}"
                            }
                            .padding(horizontal = if (compact) 8.dp else 10.dp, vertical = if (compact) 4.dp else 7.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            frame.label,
                            fontFamily = Dossier.fonts.jetbrainsMono,
                            fontSize = if (compact) 10.sp else 11.sp,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.SemiBold,
                            color = if (active) b.ink else b.inkSoft,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }
            if (trailing != null) {
                Spacer(Modifier.width(6.dp))
                trailing()
            }
        }
        return
    }
    val palette = Dossier.colors
    Column(modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.Bottom,
            ) {
                ChartTimeframe.all.forEach { frame ->
                    val active = frame.value == interval
                    Column(
                        Modifier
                            .clip(Dossier.corner(6.dp))
                            .clickable(role = Role.Tab) { onInterval(frame.value) }
                            .semantics {
                                selected = active
                                contentDescription = "Timeframe ${frame.label}"
                            }
                            .padding(horizontal = 9.dp, vertical = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            frame.label,
                            fontFamily = Dossier.fonts.jetbrainsMono,
                            fontSize = 11.sp,
                            letterSpacing = 0.3.sp,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (active) palette.bone else palette.muted,
                            maxLines = 1,
                            softWrap = false,
                        )
                        Spacer(Modifier.height(4.dp))
                        Box(
                            Modifier
                                .width(20.dp)
                                .height(2.dp)
                                .background(if (active) palette.accent else Color.Transparent, Dossier.corner(1.dp))
                        )
                    }
                }
            }
            if (trailing != null) {
                Spacer(Modifier.width(6.dp))
                trailing()
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(palette.line))
    }
}

/**
 * `MARKET  Gold / USD  ⌄` — the instrument, as a full-width control.
 */
@Composable
internal fun ChartMarketSelect(
    pair: String,
    onPick: (PairMeta) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = Dossier.colors
    var open by remember { mutableStateOf(false) }
    // The watchlist is ~100 markets now, so the menu carries its own search:
    // name, symbol or family in one haystack (`sek` finds every SEK cross,
    // `xauusd` finds OANDA:XAUUSD without its prefix), the same rule the web
    // pickers and the replay picker use.
    var query by remember { mutableStateOf("") }
    Box(modifier.fillMaxWidth()) {
        Row(
            Modifier
                .fillMaxWidth()
                .clip(Dossier.corner(10.dp))
                .background(palette.bone.copy(alpha = 0.045f))
                .border(1.dp, palette.line, Dossier.corner(10.dp))
                .clickable { open = !open }
                .semantics { contentDescription = "Choose the market, $pair" }
                .padding(horizontal = 12.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "MARKET",
                fontFamily = Dossier.fonts.jetbrainsMono,
                fontSize = 8.5.sp,
                letterSpacing = 1.2.sp,
                color = palette.muted,
            )
            Spacer(Modifier.width(10.dp))
            Text(
                pair,
                fontFamily = Dossier.fonts.spaceGrotesk,
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp,
                color = palette.bone,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            LineIcon("chevron", size = 13.dp, tint = palette.muted, modifier = Modifier.rotate(90f))
        }
        // Material's menu already scrolls its content; do not nest another
        // scroll layout inside its unbounded content column.
        DropdownMenu(
            expanded = open,
            onDismissRequest = { open = false; query = "" },
            modifier = Modifier.heightIn(max = 400.dp),
        ) {
            Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
                DossierTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = "SEARCH",
                    placeholder = "Gold, XAUUSD, SEK…",
                )
            }
            val wanted = query.trim().lowercase()
            val shown = TRACKED_PAIRS.filter { meta ->
                wanted.isEmpty() ||
                    meta.pair.lowercase().contains(wanted) ||
                    meta.symbol.lowercase().contains(wanted) ||
                    meta.kind.name.lowercase().contains(wanted)
            }
            val spotlight = remember { mutableStateOf(-1) }
            shown.forEachIndexed { index, meta ->
                SpotlightDropdownMenuItem(
                    index = index,
                    spotlight = spotlight,
                    text = {
                        Text(
                            meta.pair,
                            fontFamily = Dossier.fonts.inter,
                            fontSize = 13.sp,
                            color = if (meta.pair == pair) palette.accent else palette.bone,
                        )
                    },
                    onClick = { open = false; query = ""; onPick(meta) },
                )
            }
            if (shown.isEmpty()) {
                Text(
                    "No matching instrument",
                    fontFamily = Dossier.fonts.inter,
                    fontSize = 12.sp,
                    color = palette.muted,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                )
            }
        }
    }
}

/** The histories the feed offers; the phone and the browser clamp to the same set. */
internal val BAR_CHOICES_LIST = listOf(300, 1000, 2000, 5000)

/** `300 ⌄` — the history the chart asks the feed for. */
@Composable
internal fun ChartBarsSelect(
    bars: Int,
    onBars: (Int) -> Unit,
    modifier: Modifier = Modifier,
    bordered: Boolean = true,
) {
    val palette = Dossier.colors
    val bentoMode = Dossier.bentoMode
    val b = if (bentoMode) Dossier.bento else null
    var open by remember { mutableStateOf(false) }
    val count = if (bars in BAR_CHOICES_LIST) bars else BAR_CHOICES_LIST.firstOrNull { it >= bars } ?: BAR_CHOICES_LIST.first()
    val shape = if (bentoMode) Dossier.corner(999.dp) else Dossier.corner(9.dp)
    Box {
        Row(
            modifier
                .height(ChartModeSpec.controlHeight)
                .clip(shape)
                .then(if (b != null) Modifier.background(b.surface2) else Modifier)
                .then(
                    if (b != null) Modifier.border(1.dp, b.hairline, shape)
                    else if (bordered) Modifier.border(1.dp, palette.lineStrong, shape)
                    else Modifier
                )
                .clickable { open = !open }
                .semantics { contentDescription = "Requested candle history, $count" }
                .padding(horizontal = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "$count",
                fontFamily = Dossier.fonts.jetbrainsMono,
                fontSize = 11.sp,
                fontWeight = if (bentoMode) FontWeight.SemiBold else FontWeight.Normal,
                color = b?.ink ?: palette.bone,
                maxLines = 1,
                softWrap = false,
            )
            Spacer(Modifier.width(4.dp))
            LineIcon(
                "chevron",
                size = 12.dp,
                tint = b?.inkDim ?: palette.muted,
                modifier = Modifier.rotate(90f),
            )
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            val spotlight = remember { mutableStateOf(-1) }
            BAR_CHOICES_LIST.forEachIndexed { index, choice ->
                SpotlightDropdownMenuItem(
                    index = index,
                    spotlight = spotlight,
                    text = {
                        Text(
                            "$choice bars",
                            fontFamily = Dossier.fonts.jetbrainsMono,
                            fontSize = 12.sp,
                            color = if (choice == count) palette.bone else palette.muted,
                        )
                    },
                    onClick = { open = false; onBars(choice) },
                )
            }
        }
    }
}

/** `Indicators · 2 ⌄` — one chip, the count in the accent, optional chevron. */
@Composable
internal fun ChartIndicatorsChip(
    count: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    expanded: Boolean? = null,
    showChevron: Boolean = true,
) {
    val palette = Dossier.colors
    val bentoMode = Dossier.bentoMode
    val b = if (bentoMode) Dossier.bento else null
    val shape = if (bentoMode) Dossier.corner(999.dp) else Dossier.corner(9.dp)
    Row(
        modifier
            .height(ChartModeSpec.controlHeight)
            .clip(shape)
            .then(if (b != null) Modifier.background(b.surface2) else Modifier)
            .border(1.dp, b?.hairline ?: palette.lineStrong, shape)
            .clickable(onClick = onClick)
            .semantics { contentDescription = "Indicators, $count attached" }
            .padding(horizontal = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LineIcon("indicators", size = 13.dp, tint = b?.ink ?: palette.bone)
        Spacer(Modifier.width(7.dp))
        Text(
            "Indicators",
            fontFamily = Dossier.fonts.jetbrainsMono,
            fontSize = 11.5.sp,
            color = b?.ink ?: palette.bone,
            maxLines = 1,
        )
        Spacer(Modifier.width(5.dp))
        Text(
            "·",
            fontFamily = Dossier.fonts.jetbrainsMono,
            fontSize = 11.5.sp,
            color = b?.inkDim ?: palette.dim,
        )
        Spacer(Modifier.width(5.dp))
        Text(
            "$count",
            fontFamily = Dossier.fonts.jetbrainsMono,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = b?.accent ?: palette.accent,
            maxLines = 1,
        )
        if (showChevron) {
            Spacer(Modifier.width(5.dp))
            LineIcon(
                "chevron",
                size = 11.dp,
                tint = b?.inkDim ?: palette.muted,
                modifier = Modifier.rotate(if (expanded == true) -90f else 90f),
            )
        }
    }
}

/**
 * `XAUUSD · 5M  H 4072.33  L 4066.8` — the one line of numbers above the plot.
 */
@Composable
internal fun ChartLegendLine(
    symbol: String,
    timeframeLabel: String,
    high: Double?,
    low: Double?,
    precision: Int,
    modifier: Modifier = Modifier,
) {
    val palette = Dossier.colors
    Row(
        modifier.fillMaxWidth().semantics { contentDescription = "Chart legend" },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            symbol.substringAfter(':'),
            fontFamily = Dossier.fonts.jetbrainsMono,
            fontSize = 9.5.sp,
            letterSpacing = 0.4.sp,
            color = palette.red,
            maxLines = 1,
        )
        LegendGap()
        Text("·", fontSize = 9.5.sp, fontFamily = Dossier.fonts.jetbrainsMono, color = palette.dim)
        LegendGap()
        Text(
            timeframeLabel,
            fontFamily = Dossier.fonts.jetbrainsMono,
            fontSize = 9.5.sp,
            color = palette.muted,
            maxLines = 1,
        )
        if (high != null && low != null) {
            LegendGap(wider = true)
            Text("H", fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 9.5.sp, color = palette.dim)
            Spacer(Modifier.width(4.dp))
            Text(
                priceText(high, precision),
                fontFamily = Dossier.fonts.jetbrainsMono,
                fontSize = 9.5.sp,
                color = palette.muted,
                maxLines = 1,
            )
            LegendGap()
            Text("L", fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 9.5.sp, color = palette.dim)
            Spacer(Modifier.width(4.dp))
            Text(
                priceText(low, precision),
                fontFamily = Dossier.fonts.jetbrainsMono,
                fontSize = 9.5.sp,
                color = palette.muted,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun LegendGap(wider: Boolean = false) {
    Spacer(Modifier.width(if (wider) 10.dp else 6.dp))
}

internal fun priceText(value: Double, precision: Int): String =
    String.format(java.util.Locale.US, "%.${precision}f", value)

/**
 * Pill / floating tile button used for the replay clock pill in the fullscreen
 * header and the floating bottom-left `✎` / `🔔` / `✕` tiles over the plot.
 */
@Composable
internal fun ChartPillButton(
    icon: String?,
    label: String?,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    variant: ChartPill = ChartPill.Outlined,
    active: Boolean = false,
    enabled: Boolean = true,
    square: Boolean = false,
) {
    val palette = Dossier.colors
    val description = contentDescription
    val side = if (square) ChartModeSpec.floatingTile else ChartModeSpec.controlHeight
    val background = when (variant) {
        ChartPill.Filled -> palette.filled
        ChartPill.Accent -> palette.accent
        ChartPill.Outlined -> if (active) palette.filled else if (square) palette.panel else Color.Transparent
    }
    val ink = when (variant) {
        ChartPill.Filled -> palette.onFilled
        ChartPill.Accent -> palette.onAccent
        ChartPill.Outlined -> if (active) palette.onFilled else if (square) palette.bone else palette.muted
    }
    val shape = if (square) Dossier.corner(12.dp) else Dossier.corner(side / 2)
    Row(
        modifier
            .height(side)
            .clip(shape)
            .background(background)
            .then(
                if (variant == ChartPill.Outlined && !active) {
                    Modifier.border(1.dp, palette.lineStrong, shape)
                } else {
                    Modifier
                }
            )
            .clickable(enabled = enabled, onClick = onClick)
            .semantics { this.contentDescription = description }
            .padding(horizontal = if (label == null) 0.dp else 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (label == null) {
            Box(Modifier.size(side), contentAlignment = Alignment.Center) {
                icon?.let { LineIcon(it, size = if (square) 18.dp else 16.dp, tint = if (enabled) ink else palette.dim) }
            }
        } else {
            icon?.let {
                LineIcon(it, size = 14.dp, tint = if (enabled) ink else palette.dim)
                Spacer(Modifier.width(7.dp))
            }
            Text(
                label,
                fontFamily = Dossier.fonts.jetbrainsMono,
                fontSize = 11.5.sp,
                color = if (enabled) ink else palette.dim,
                maxLines = 1,
            )
        }
    }
}

internal enum class ChartPill { Filled, Accent, Outlined }

/** A selected bare glyph needs enough contrast on both Bento chart surfaces. */
private fun chartActiveInk(b: BentoColors): Color {
    val candidate = if (b.dark) b.accent else b.violet
    return if (contrastRatio(candidate, b.surface) >= 3f && contrastRatio(candidate, b.surface2) >= 3f) candidate else b.ink
}

/** A square icon control for the command strips and the rail. */
@Composable
internal fun ChartIconButton(
    icon: String,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    active: Boolean = false,
    size: Dp = ChartModeSpec.iconSize,
    tint: Color? = null,
    /** The drawing rail in Bento: its marks wear Bento's glyph set, not the mono bar's. */
    bentoGlyph: Boolean = false,
) {
    val palette = Dossier.colors
    val bento = if (Dossier.bentoMode) Dossier.bento else null
    // Keep Bento's existing button shape/background; only the glyph changes.
    val badgeContainer = bento != null && BentoGlyphPaths.has(icon)
    val description = contentDescription
    Box(
        modifier
            .size(size)
            .clip(Dossier.corner(if (badgeContainer) 999.dp else 8.dp))
            .background(if (active && !badgeContainer) palette.filled else Color.Transparent)
            .clickable(onClick = onClick)
            .semantics { this.contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        // The chart's own marks (undo, redo, the pencil, layout, journal, full
        // screen, appearance) are the bar's mono set in both modes; the bell and
        // the bin this composable also draws are not part of it and keep their
        // line glyphs.
        val ink = when {
            active && badgeContainer -> chartActiveInk(bento!!)
            active -> palette.onFilled
            tint != null -> tint
            else -> palette.muted
        }
        // The rail asks for the supplied glyph set in *both* skins now — one tool
        // kit, two palettes — while the strip keeps the bar's mono marks unless a
        // caller opts in.
        if (bentoGlyph && BentoGlyphPaths.has(icon)) {
            BentoGlyph(icon, plain = true, size = size * 0.55f, tint = ink)
        } else {
            ChartBarMark(icon, size = size * 0.55f, tint = ink)
        }
    }
}

/**
 * The vertical drawing rail, rebuilt to match the web's TradingView-style toolbar:
 * a cursor, then one button per tool FAMILY (lines, shapes, position, more). Tapping
 * a family opens a side flyout with that family's tools — exactly like the web — and
 * picking one arms it. Below sit undo / redo / clear, then the current color swatch and
 * stroke width. There is no starring/pinning: the flyouts already keep every tool one
 * tap away without spending the phone's scarce vertical space on a pinned column.
 */
private data class RailGroup(
    val id: String,
    val icon: String,
    val label: String,
    val tools: List<Pair<DrawingTool, String>>,
)

@Composable
internal fun ChartToolRail(
    tool: DrawingTool,
    onTool: (DrawingTool) -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
    onClose: (() -> Unit)? = null,
    /** Color shown in the swatch (the selected drawing's, or the theme default). */
    currentColor: Color? = null,
    onColor: (() -> Unit)? = null,
    /** Stroke width shown under the swatch, in px. */
    currentWidth: Float? = null,
    onWidth: (() -> Unit)? = null,
) {
    val palette = Dossier.colors
    val b = if (Dossier.bentoMode) Dossier.bento else null
    val groups = remember {
        listOf(
            RailGroup("lines", "trend", "Lines", listOf(
                DrawingTool.TREND to "trend", DrawingTool.RAY to "ray", DrawingTool.LINE to "extended",
                DrawingTool.HLINE to "hline", DrawingTool.VLINE to "vline",
            )),
            RailGroup("shapes", "rect", "Shapes", listOf(
                DrawingTool.RECT to "rect", DrawingTool.ELLIPSE to "ellipse",
            )),
            RailGroup("position", "longPosition", "Position", listOf(
                DrawingTool.LONG to "longPosition", DrawingTool.SHORT to "shortPosition",
            )),
            RailGroup("brush", "brush", "More tools", listOf(
                DrawingTool.FIB to "fib", DrawingTool.CHANNEL to "channel",
                DrawingTool.MEASURE to "measure", DrawingTool.ERASER to "eraser",
            )),
        )
    }
    var openGroup by remember { mutableStateOf<String?>(null) }
    // A one-click placement returns the tool to cursor; drop any open flyout with it.
    LaunchedEffect(tool) { if (tool == DrawingTool.NONE) openGroup = null }
    val railBg = b?.surface ?: palette.panel
    val railBorder = b?.hairlineStrong ?: palette.lineStrong
    // Anchor each family button so its flyout opens at the same height, even after the
    // rail scrolls. Window coordinates minus the rail's own origin survive scrolling.
    var boxOrigin by remember { mutableStateOf(Offset.Zero) }
    val groupY = remember { mutableStateMapOf<String, Float>() }
    Box(modifier.zIndex(if (openGroup != null) 1f else 0f).onGloballyPositioned { boxOrigin = it.positionInWindow() }) {
        Column(
            Modifier
                .width(48.dp)
                .clip(Dossier.corner(24.dp))
                .background(railBg)
                .border(1.dp, railBorder, Dossier.corner(24.dp))
                .padding(vertical = 8.dp)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            RailToolButton("cursor", "Select", tool == DrawingTool.NONE) {
                onTool(DrawingTool.NONE); openGroup = null
            }
            RailDivider()
            groups.forEach { g ->
                val activeTool = g.tools.firstOrNull { it.first == tool }
                Box(Modifier.onGloballyPositioned { groupY[g.id] = it.positionInWindow().y }) {
                    RailToolButton(activeTool?.second ?: g.icon, g.label, activeTool != null || openGroup == g.id) {
                        openGroup = if (openGroup == g.id) null else g.id
                    }
                }
            }
            RailDivider()
            ChartIconButton("undo", "Undo drawing", onUndo, size = ChartModeSpec.activeTile, bentoGlyph = true)
            ChartIconButton("redo", "Redo drawing", onRedo, size = ChartModeSpec.activeTile, bentoGlyph = true)
            ChartIconButton("trash", "Clear drawings", onClear, size = ChartModeSpec.activeTile, tint = b?.rose ?: palette.red, bentoGlyph = true)
            if (onColor != null || onWidth != null) {
                RailDivider()
                if (onColor != null) {
                    Box(
                        Modifier.size(ChartModeSpec.activeTile).clip(CircleShape)
                            .clickable(onClick = onColor)
                            .semantics { contentDescription = "Drawing color" },
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            Modifier.size(22.dp).clip(Dossier.corner(6.dp))
                                .background(currentColor ?: (b?.ink ?: palette.bone))
                                .border(1.dp, railBorder, Dossier.corner(6.dp)),
                        )
                    }
                }
                if (onWidth != null) {
                    Box(
                        Modifier.clip(Dossier.corner(8.dp)).clickable(onClick = onWidth)
                            .padding(horizontal = 4.dp, vertical = 6.dp)
                            .semantics { contentDescription = "Drawing width" },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            String.format(java.util.Locale.US, "%.1fpx", currentWidth ?: 1.6f),
                            fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 9.sp,
                            color = b?.inkSoft ?: palette.muted,
                        )
                    }
                }
            }
            if (onClose != null) {
                RailDivider()
                ChartIconButton("close", "Close the drawing tools", onClose, size = ChartModeSpec.activeTile, bentoGlyph = true)
            }
        }
        val open = groups.firstOrNull { it.id == openGroup }
        if (open != null) {
            // Include the side panel in the measured hit area: offset alone drew
            // the last buttons past their parent, where taps went to the canvas.
            RailFlyout(
                group = open,
                tool = tool,
                modifier = Modifier.padding(start = 56.dp).layout { measurable, constraints ->
                    val panel = measurable.measure(constraints)
                    val anchor = ((groupY[open.id] ?: boxOrigin.y) - boxOrigin.y).roundToInt()
                    val top = anchor.coerceIn(0, constraints.maxHeight - panel.height)
                    layout(panel.width, top + panel.height) { panel.placeRelative(0, top) }
                },
            ) { picked -> onTool(picked); openGroup = null }
        }
    }
}

/** One round rail button; the active family/tool wears a quiet highlight, not a loud badge. */
@Composable
private fun RailToolButton(icon: String, label: String, active: Boolean, onClick: () -> Unit) {
    val palette = Dossier.colors
    val b = if (Dossier.bentoMode) Dossier.bento else null
    Box(
        Modifier
            .size(ChartModeSpec.activeTile)
            .clip(CircleShape)
            .background(if (active) (b?.surface2 ?: palette.filled) else Color.Transparent)
            .clickable(onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        val ink = when {
            active && b != null -> b.ink
            active -> palette.onFilled
            b != null -> b.inkSoft
            else -> palette.bone
        }
        // The rail prints the supplied glyph set — the same plain 2.3-stroke
        // drawings the browser's rail uses — in *both* skins: one tool kit, two
        // palettes. Only the ink and the tile colour follow the skin.
        BentoGlyph(icon, plain = true, size = ChartModeSpec.activeTile * 0.52f, tint = ink)
    }
}

/** The side panel a family button opens: its tools in a row, icon + name, like the web. */
@Composable
private fun RailFlyout(
    group: RailGroup,
    tool: DrawingTool,
    modifier: Modifier = Modifier,
    onPick: (DrawingTool) -> Unit,
) {
    val palette = Dossier.colors
    val b = if (Dossier.bentoMode) Dossier.bento else null
    Row(
        modifier
            .widthIn(max = 252.dp)
            .clip(Dossier.corner(16.dp))
            .background(b?.surface ?: palette.panel)
            .border(1.dp, b?.hairlineStrong ?: palette.lineStrong, Dossier.corner(16.dp))
            .padding(horizontal = 6.dp, vertical = 6.dp)
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        group.tools.forEach { (kind, icon) ->
            val active = tool == kind
            Column(
                Modifier
                    .clip(Dossier.corner(10.dp))
                    .clickable { onPick(kind) }
                    .padding(horizontal = 6.dp, vertical = 4.dp)
                    .widthIn(min = 46.dp)
                    .semantics { contentDescription = kind.label },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    Modifier.size(30.dp).clip(CircleShape)
                        .background(if (active) (b?.surface2 ?: palette.filled) else Color.Transparent),
                    contentAlignment = Alignment.Center,
                ) {
                    val ink = when {
                        active && b != null -> b.ink
                        active -> palette.onFilled
                        b != null -> b.inkSoft
                        else -> palette.bone
                    }
                    BentoGlyph(icon, plain = true, size = 18.dp, tint = ink)
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    kind.label, fontFamily = Dossier.fonts.inter, fontSize = 8.5.sp,
                    color = b?.inkSoft ?: palette.muted, maxLines = 1,
                )
            }
        }
    }
}
@Composable
private fun RailDivider() {
    Box(
        Modifier
            .padding(vertical = 4.dp)
            .width(20.dp)
            .height(1.dp)
            .background(Dossier.colors.line)
    )
}

/**
 * The card's heading: `𐰴 Live market chart` … `[ ● LIVE ]`.
 */
@Composable
internal fun ChartCardHeader(
    online: Boolean,
    modifier: Modifier = Modifier,
) {
    val palette = Dossier.colors
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            "𐰴",
            fontFamily = Dossier.fonts.orkhon,
            fontSize = 15.sp,
            color = palette.red,
        )
        Spacer(Modifier.width(9.dp))
        Text(
            "Live market chart",
            fontFamily = Dossier.fonts.fraunces,
            fontWeight = FontWeight.SemiBold,
            fontSize = 21.sp,
            color = palette.bone,
            modifier = Modifier.weight(1f),
            maxLines = 1,
        )
        Spacer(Modifier.width(8.dp))
        Row(
            Modifier
                .clip(Dossier.corner(999.dp))
                .background(palette.bone.copy(alpha = 0.045f))
                .border(1.dp, palette.line, Dossier.corner(999.dp))
                .padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Dot(if (online) palette.up else palette.red)
            Spacer(Modifier.width(6.dp))
            Text(
                if (online) "LIVE" else "OFFLINE",
                fontFamily = Dossier.fonts.jetbrainsMono,
                fontSize = 9.sp,
                letterSpacing = 1.sp,
                color = if (online) palette.muted else palette.red,
            )
        }
    }
}
