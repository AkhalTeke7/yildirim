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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.runtime.Composable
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
import com.pricealert.dossier.data.local.ChartTimeframe
import com.pricealert.dossier.ui.bento.BentoGlyph
import com.pricealert.dossier.ui.bento.BentoGlyphPaths
import com.pricealert.dossier.ui.bento.BentoGlyphState
import com.pricealert.dossier.ui.components.LineIcon
import com.pricealert.dossier.ui.components.SpotlightDropdownMenuItem
import com.pricealert.dossier.ui.i18n.Text
import com.pricealert.dossier.ui.theme.Dossier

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
                .padding(horizontal = 6.dp, vertical = 5.dp),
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
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            frame.label,
                            fontFamily = Dossier.fonts.jetbrainsMono,
                            fontSize = 11.sp,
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
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            val spotlight = remember { mutableStateOf(-1) }
            TRACKED_PAIRS.forEachIndexed { index, meta ->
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
                    onClick = { open = false; onPick(meta) },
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

/** A square icon control for the command strips and the rail; the active one is a filled tile. */
@Composable
internal fun ChartIconButton(
    icon: String,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    active: Boolean = false,
    size: Dp = ChartModeSpec.iconSize,
    tint: Color? = null,
) {
    val palette = Dossier.colors
    // Bento's chart controls carry the sheet's flower; an active one is the "on"
    // voice, so the state is told by the mark itself instead of a filled tile
    // that would sit behind (and swallow) the badge.
    val bento = if (Dossier.bentoMode) Dossier.bento else null
    val flowering = bento != null && BentoGlyphPaths.has(icon)
    val description = contentDescription
    Box(
        modifier
            .size(size)
            .clip(Dossier.corner(if (flowering) 999.dp else 8.dp))
            .background(if (active && !flowering) palette.filled else Color.Transparent)
            .clickable(onClick = onClick)
            .semantics { this.contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        if (flowering) {
            BentoGlyph(
                icon,
                size = size * 0.62f,
                tint = when {
                    active -> bento!!.onAccent
                    tint != null -> tint
                    else -> palette.muted
                },
                state = if (active) BentoGlyphState.ON else BentoGlyphState.DEFAULT,
            )
        } else {
            LineIcon(
                icon,
                size = size * 0.55f,
                tint = when {
                    active -> palette.onFilled
                    tint != null -> tint
                    else -> palette.muted
                },
            )
        }
    }
}

/**
 * The vertical drawing rail the pencil opens over the plot's left edge:
 * `↑`, `↓`, `↖`, `╱`, `□`, `✎` (expandable extra tools + ☆/★ pins), `🔔`, `↶`, `↷`, `🗑`.
 */
@Composable
internal fun ChartToolRail(
    tool: DrawingTool,
    onTool: (DrawingTool) -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onClear: () -> Unit,
    onAlert: () -> Unit,
    alertArmed: Boolean,
    modifier: Modifier = Modifier,
    onClose: (() -> Unit)? = null,
    /** Tool ids the trader starred, in pin order. */
    pinnedTools: List<String> = emptyList(),
    onTogglePin: (DrawingTool) -> Unit = {},
    /** Every tool this chart can draw, in the order the "more" column lists them. */
    allTools: List<Pair<DrawingTool, String>> = emptyList(),
) {
    val palette = Dossier.colors
    val bentoMode = Dossier.bentoMode
    val b = if (bentoMode) Dossier.bento else null
    var moreOpen by remember { mutableStateOf(false) }
    val pinned = allTools.filter { it.first.id in pinnedTools }
    val railBg = b?.surface ?: palette.panel
    val railBorder = b?.hairlineStrong ?: palette.lineStrong
    Column(
        modifier
            .width(48.dp)
            .clip(Dossier.corner(24.dp))
            .background(railBg)
            .border(1.dp, railBorder, Dossier.corner(24.dp))
            .padding(vertical = 8.dp)
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        pinned.forEach { (kind, icon) ->
            ToolRow(kind, icon, kind.label, tool, onTool)
        }
        if (pinned.isNotEmpty()) RailDivider()
        ToolRow(DrawingTool.HLINE, "arrowUpBar", "Level above the price", tool, onTool)
        ToolRow(DrawingTool.HLINE, "arrowDownBar", "Level below the price", tool, onTool)
        RailDivider()
        ToolRow(DrawingTool.NONE, "cursor", "Select", tool, onTool)
        ToolRow(DrawingTool.TREND, "trend", "Trend line", tool, onTool)
        ToolRow(DrawingTool.RECT, "rect", "Rectangle", tool, onTool)
        if (b != null) {
            Box(
                Modifier
                    .size(ChartModeSpec.activeTile)
                    .clip(CircleShape)
                    .clickable { moreOpen = !moreOpen }
                    .semantics {
                        contentDescription = if (moreOpen) "Hide the other drawing tools" else "More drawing tools"
                    },
                contentAlignment = Alignment.Center,
            ) {
                BentoGlyph(
                    "pencil",
                    size = ChartModeSpec.activeTile * 0.54f,
                    tint = b.onViolet,
                    state = if (moreOpen) BentoGlyphState.ON else BentoGlyphState.DEFAULT,
                )
            }
        } else {
            ChartIconButton(
                icon = "pencil",
                contentDescription = if (moreOpen) "Hide the other drawing tools" else "More drawing tools",
                onClick = { moreOpen = !moreOpen },
                active = moreOpen || tool in allTools.map { it.first },
                size = ChartModeSpec.activeTile,
            )
        }
        if (moreOpen) {
            val listed = allTools.filterNot { it.first.id in pinnedTools }
            listed.forEach { (kind, icon) ->
                ToolRow(kind, icon, kind.label, tool, onTool, onLongClick = { onTogglePin(kind) })
            }
            if (listed.isNotEmpty()) RailDivider()
        }
        ChartIconButton(
            icon = "bell",
            contentDescription = if (alertArmed) "Cancel the alert line" else "Alert line",
            onClick = onAlert,
            active = alertArmed,
            size = ChartModeSpec.activeTile,
        )
        RailDivider()
        ChartIconButton("undo", "Undo drawing", onUndo, size = ChartModeSpec.activeTile)
        ChartIconButton("redo", "Redo drawing", onRedo, size = ChartModeSpec.activeTile)
        RailDivider()
        ChartIconButton("trash", "Clear drawings", onClear, size = ChartModeSpec.activeTile, tint = b?.rose ?: palette.red)
        if (onClose != null) {
            RailDivider()
            ChartIconButton("close", "Close the drawing tools", onClose, size = ChartModeSpec.activeTile)
        }
    }
}

/** One tool row. A long press stars it, the phone's version of the web's pin. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun ToolRow(
    kind: DrawingTool,
    icon: String,
    label: String,
    tool: DrawingTool,
    onTool: (DrawingTool) -> Unit,
    onLongClick: (() -> Unit)? = null,
) {
    val palette = Dossier.colors
    val bentoMode = Dossier.bentoMode
    val b = if (bentoMode) Dossier.bento else null
    val active = tool == kind
    val flowering = b != null && BentoGlyphPaths.has(icon)
    val shape = if (bentoMode) CircleShape else Dossier.corner(10.dp)
    Box(
        Modifier
            .size(ChartModeSpec.activeTile)
            .clip(shape)
            .background(
                when {
                    // The on-voice flower is the active mark; a lime tile behind a
                    // lime flower would be the exact clash the sheet forbids. The
                    // tiles below only appear for a name the sheet cannot draw.
                    !active || flowering -> Color.Transparent
                    b != null -> b.accent
                    else -> palette.filled
                }
            )
            .then(
                if (onLongClick != null) {
                    Modifier.combinedClickable(onClick = { onTool(kind) }, onLongClick = onLongClick)
                } else {
                    Modifier.clickable { onTool(kind) }
                }
            )
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        if (flowering) {
            BentoGlyph(
                icon,
                size = ChartModeSpec.activeTile * 0.54f,
                tint = if (active) b!!.onAccent else b.inkSoft,
                state = if (active) BentoGlyphState.ON else BentoGlyphState.DEFAULT,
            )
        } else {
            LineIcon(
                icon,
                size = ChartModeSpec.activeTile * 0.52f,
                tint = when {
                    active && b != null -> b.onAccent
                    active -> palette.onFilled
                    b != null -> b.inkSoft
                    else -> palette.bone
                },
            )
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
