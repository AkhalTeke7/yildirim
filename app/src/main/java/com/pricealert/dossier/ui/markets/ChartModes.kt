package com.pricealert.dossier.ui.markets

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
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import com.pricealert.dossier.ui.components.LineIcon
import com.pricealert.dossier.ui.i18n.Text
import com.pricealert.dossier.ui.theme.Dossier

/**
 * The chart's three modes, drawn from one control set.
 *
 * The screenshot this file answers (a phone, three frames: the card, the full
 * window, the full window with the pencil pressed) is one chart shown three ways,
 * not three charts. So every control here is declared once and placed twice:
 *
 *  - [ChartSegmentedPair] / [ChartTimeframeRow] / [ChartBarsSelect] /
 *    [ChartIndicatorsChip] / [ChartLegendLine] / [ChartNavBar] / [ChartToolBar] /
 *    [ChartToolRail] are the *only* pixels the phone draws around a plot;
 *  - the card and the full window compose those pieces at different sizes, so a
 *    change to the segment pair cannot reach one surface and miss the other.
 *
 * Colours are theme tokens only: `--panel` is `palette.panel`, `--bone` is the
 * ink, `--accent` is `palette.accent` and the accent's label is `onAccent` — the
 * pair the custom-theme derivation already guarantees to be readable. Nothing in
 * this file names a hex value, so Day, Night, Dawn, Navy and a custom palette all
 * repaint the same shapes.
 */
internal object ChartModeSpec {
    /** Height of the one control that is a button: `300 ⌄`, `Alert line`, `✕`. */
    val controlHeight: Dp = 34.dp

    /** Height of the timeframe cells; the active one is underlined, not filled. */
    val timeframeHeight: Dp = 30.dp

    /** Side of every square icon control in the strips and the rail. */
    val iconSize: Dp = 32.dp

    /** The active tool's square: the screenshot's black cursor tile, at this size. */
    val activeTile: Dp = 36.dp
}

/**
 * `Live | Historical replay` — one segmented pair, the live half filled.
 *
 * The screenshot floats the pair inside the card's own frame with a hairline
 * joining them; the selected half is the darkest thing on the page and the
 * unselected half is the accent, so the two are told apart by colour *and* by
 * the green dot / clock glyph inside them.
 */
@Composable
internal fun ChartSegmentedPair(
    live: Boolean,
    onLive: () -> Unit,
    onReplay: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val palette = Dossier.colors
    Row(
        modifier
            .clip(RoundedCornerShape(ChartModeSpec.controlHeight / 2))
            .border(1.dp, palette.lineStrong, RoundedCornerShape(ChartModeSpec.controlHeight / 2))
            .padding(3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Segment(
            label = "Live",
            icon = { Dot(palette.up) },
            isSelected = live,
            selectedBackground = palette.filled,
            selectedInk = palette.onFilled,
            idleBackground = Color.Transparent,
            idleInk = palette.muted,
            onClick = onLive,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(4.dp))
        Segment(
            label = "Historical replay",
            icon = { LineIcon("clock", size = 14.dp, tint = if (!live) palette.onAccent else palette.muted) },
            isSelected = !live,
            selectedBackground = palette.accent,
            selectedInk = palette.onAccent,
            idleBackground = Color.Transparent,
            idleInk = palette.muted,
            onClick = { if (enabled) onReplay() },
            modifier = Modifier.weight(1.35f),
            enabled = enabled,
        )
    }
}

/** One half of [ChartSegmentedPair]; also the row of the replay controls. */
@Composable
private fun Segment(
    label: String,
    icon: @Composable () -> Unit,
    isSelected: Boolean,
    selectedBackground: Color,
    selectedInk: Color,
    idleBackground: Color,
    idleInk: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val background = if (isSelected) selectedBackground else idleBackground
    val ink = if (isSelected) selectedInk else idleInk
    Row(
        modifier
            .height(ChartModeSpec.controlHeight)
            .clip(RoundedCornerShape(ChartModeSpec.controlHeight / 2))
            .background(background)
            .clickable(enabled = enabled, role = Role.Tab, onClick = onClick)
            .semantics { this.selected = isSelected }
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        icon()
        Spacer(Modifier.width(7.dp))
        Text(
            label,
            fontFamily = Dossier.fonts.jetbrainsMono,
            fontSize = 12.sp,
            fontWeight = if (isSelected) FontWeight.Medium else FontWeight.Normal,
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
 * the accent.
 *
 * Not the card's old filled rail. In the screenshot the row is a row of *words* —
 * the same seven at both sizes — and the only difference is that the active one
 * is inked and carries a 2dp underline. That makes it shorter, quieter and
 * identical in the card and in the full window.
 */
@Composable
internal fun ChartTimeframeRow(
    interval: String,
    onInterval: (String) -> Unit,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
) {
    val palette = Dossier.colors
    Row(
        modifier.fillMaxWidth(),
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
                        .clip(RoundedCornerShape(6.dp))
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
                        fontWeight = if (active) FontWeight.Medium else FontWeight.Normal,
                        color = if (active) palette.bone else palette.muted,
                        maxLines = 1,
                        softWrap = false,
                    )
                    Spacer(Modifier.height(3.dp))
                    Box(
                        Modifier
                            .width(18.dp)
                            .height(2.dp)
                            .background(if (active) palette.accent else Color.Transparent, RoundedCornerShape(1.dp))
                    )
                }
            }
        }
        if (trailing != null) {
            Spacer(Modifier.width(6.dp))
            trailing()
        }
    }
}

/**
 * `MARKET  Gold / USD  ⌄` — the instrument, as a full-width control.
 *
 * It is inside the card (the reference frame draws it under the heading) but the
 * *choice* belongs to the page: one instrument drives the chart or the focused
 * pane, and the page is what owns that. So this is a control, not a state holder.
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
                .clip(RoundedCornerShape(9.dp))
                // The field is a tint of the page: the card's surface, one step
                // toward the ink. No literal colour, so every theme repaints it.
                .background(palette.bone.copy(alpha = 0.045f))
                .border(1.dp, palette.line, RoundedCornerShape(9.dp))
                .clickable { open = true }
                .semantics { contentDescription = "Choose the market, $pair" }
                .padding(horizontal = 12.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "MARKET",
                fontFamily = Dossier.fonts.jetbrainsMono,
                fontSize = 8.5.sp,
                letterSpacing = 1.2.sp,
                // `muted`, not `dim`: at 8.5sp this is body-sized text, and `dim`
                // measures 2.3–2.5:1 on the field in Day and Night. The eyebrow is
                // carried by its letter-spacing and size, not by going faint.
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
            TRACKED_PAIRS.forEach { meta ->
                DropdownMenuItem(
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

/** `300 ⌄` — the history the chart asks the feed for. */
/** The histories the feed offers; the phone and the browser clamp to the same set. */
internal val BAR_CHOICES_LIST = listOf(300, 1000, 2000, 5000)

@Composable
internal fun ChartBarsSelect(
    bars: Int,
    onBars: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = Dossier.colors
    var open by remember { mutableStateOf(false) }
    val count = if (bars in BAR_CHOICES_LIST) bars else BAR_CHOICES_LIST.firstOrNull { it >= bars } ?: BAR_CHOICES_LIST.first()
    Box {
        Row(
            modifier
                .height(ChartModeSpec.controlHeight)
                .clip(RoundedCornerShape(9.dp))
                .border(1.dp, palette.lineStrong, RoundedCornerShape(9.dp))
                .clickable { open = true }
                .semantics { contentDescription = "Requested candle history, $count" }
                .padding(horizontal = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "$count",
                fontFamily = Dossier.fonts.jetbrainsMono,
                fontSize = 11.sp,
                color = palette.bone,
                // One line, never wrapped: `1000` must not break into `100` / `0`
                // on a narrow card, which it did before the width was pinned.
                maxLines = 1,
                softWrap = false,
            )
            Spacer(Modifier.width(3.dp))
            // The one chevron path, turned down: the caret on a select points at
            // the menu it opens, and there is no second "down" icon to keep in sync.
            LineIcon(
                "chevron",
                size = 12.dp,
                tint = palette.muted,
                modifier = Modifier.rotate(90f),
            )
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            BAR_CHOICES_LIST.forEach { choice ->
                DropdownMenuItem(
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

/** `Indicators · 2 ⌄` — one chip, the count in the accent, an arrow that turns. */
@Composable
internal fun ChartIndicatorsChip(
    count: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    expanded: Boolean? = null,
) {
    val palette = Dossier.colors
    Row(
        modifier
            .height(ChartModeSpec.controlHeight)
            .clip(RoundedCornerShape(9.dp))
            .border(1.dp, palette.lineStrong, RoundedCornerShape(9.dp))
            .clickable(onClick = onClick)
            .semantics { contentDescription = "Indicators, $count attached" }
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LineIcon("indicators", size = 13.dp, tint = palette.bone)
        Spacer(Modifier.width(7.dp))
        Text(
            "Indicators",
            fontFamily = Dossier.fonts.jetbrainsMono,
            fontSize = 11.5.sp,
            color = palette.bone,
            maxLines = 1,
        )
        Spacer(Modifier.width(5.dp))
        Text(
            "·",
            fontFamily = Dossier.fonts.jetbrainsMono,
            fontSize = 11.5.sp,
            color = palette.dim,
        )
        Spacer(Modifier.width(5.dp))
        Text(
            "$count",
            fontFamily = Dossier.fonts.jetbrainsMono,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = palette.accent,
            maxLines = 1,
        )
        Spacer(Modifier.width(5.dp))
        LineIcon(
            "chevron",
            size = 11.dp,
            tint = palette.muted,
            modifier = Modifier.rotate(if (expanded == true) -90f else 90f),
        )
    }
}

/**
 * `XAUUSD · 5M  H 4072.33  L 4066.8` — the one line of numbers the chart shows.
 *
 * It lives in Compose, above the plot, rather than being painted into the canvas
 * legend: the screenshot draws it as page type, it has to survive the chart being
 * 300dp wide, and the plot's own legend is then free to carry the crosshair read.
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
 * The one control that is a *button* rather than an icon: `✕`, the pencil and
 * `Alert line`.
 *
 * [filled] is the screenshot's black tile (pencil, cursor tool); the accent
 * variant is the `✕` that floats over the chart while the tools are open, and
 * [outlined] is the bell beside the pencil and the `Alert line` pill.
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
) {
    val palette = Dossier.colors
    // The semantics property is also called `contentDescription`; read the
    // argument into a local first, or the assignment writes to itself.
    val description = contentDescription
    val background = when (variant) {
        ChartPill.Filled -> palette.filled
        ChartPill.Accent -> palette.accent
        ChartPill.Outlined -> Color.Transparent
    }
    val ink = when (variant) {
        ChartPill.Filled -> palette.onFilled
        ChartPill.Accent -> palette.onAccent
        ChartPill.Outlined -> if (active) palette.bone else palette.muted
    }
    val shape = RoundedCornerShape(ChartModeSpec.controlHeight / 2)
    Row(
        modifier
            .height(ChartModeSpec.controlHeight)
            .clip(shape)
            .background(background)
            .then(
                if (variant == ChartPill.Outlined) {
                    Modifier.border(1.dp, if (active) palette.lineStrong else palette.lineStrong, shape)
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
            Box(Modifier.size(ChartModeSpec.controlHeight), contentAlignment = Alignment.Center) {
                icon?.let { LineIcon(it, size = 16.dp, tint = if (enabled) ink else palette.dim) }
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

/** A square icon control for the strips and the rail; the active one is a filled tile. */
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
    val description = contentDescription
    Box(
        modifier
            .size(size)
            .clip(RoundedCornerShape(8.dp))
            .background(if (active) palette.filled else Color.Transparent)
            .clickable(onClick = onClick)
            .semantics { this.contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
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





/**
 * The vertical drawing rail the pencil opens: the eight rows the reference frame
 * shows, in its order, over the plot's left edge.
 *
 * The reference is a *short* rail, but this chart supports fourteen drawing tools.
 * Dropping the other nine to match the picture would be a capability regression,
 * so the pencil row in the middle of the rail opens a second column of the tools
 * the reference has no room for — inside the same rail, one tap from the top. Every
 * tool in that column carries the ☆/★ pin the web palette uses, and a pinned tool
 * rises to the head of the rail, exactly as a starred tool floats over the
 * browser's chart.
 *
 * The rail scrolls on its own, so on a short landscape window the clear action at
 * the bottom is never cut off by the gesture bar.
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
    // The second column is a state of the rail, not a second rail: one control
    // opens it, and picking a tool from it closes it again.
    var moreOpen by remember { mutableStateOf(false) }
    val pinned = allTools.filter { it.first.id in pinnedTools }
    Column(
        modifier
            .width(52.dp)
            .clip(RoundedCornerShape(26.dp))
            .background(palette.panel)
            .border(1.dp, palette.lineStrong, RoundedCornerShape(26.dp))
            .padding(vertical = 8.dp)
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        // Starred tools first: what this trader actually uses is one tap away.
        pinned.forEach { (kind, icon) ->
            ToolRow(kind, icon, kind.label, tool, onTool)
        }
        if (pinned.isNotEmpty()) RailDivider()
        // The reference's first pair: a level taken from above the price and one
        // from below it. Both place the same tool; the glyph says the direction.
        ToolRow(DrawingTool.HLINE, "arrowUpBar", "Level above the price", tool, onTool)
        ToolRow(DrawingTool.HLINE, "arrowDownBar", "Level below the price", tool, onTool)
        RailDivider()
        ToolRow(DrawingTool.NONE, "cursor", "Select", tool, onTool)
        ToolRow(DrawingTool.TREND, "trend", "Trend line", tool, onTool)
        ToolRow(DrawingTool.RECT, "rect", "Rectangle", tool, onTool)
        // The pencil: the column of every other tool, so the picture's short rail
        // does not cost the trader nine tools.
        ChartIconButton(
            icon = "pencil",
            contentDescription = if (moreOpen) "Hide the other drawing tools" else "More drawing tools",
            onClick = { moreOpen = !moreOpen },
            active = moreOpen || tool in allTools.map { it.first },
            size = ChartModeSpec.activeTile,
        )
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
        ChartIconButton("trash", "Clear drawings", onClear, size = ChartModeSpec.activeTile, tint = palette.red)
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
    val active = tool == kind
    Box(
        Modifier
            .size(ChartModeSpec.activeTile)
            .clip(RoundedCornerShape(8.dp))
            .background(if (active) palette.filled else Color.Transparent)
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
        LineIcon(
            icon,
            size = ChartModeSpec.activeTile * 0.55f,
            tint = if (active) palette.onFilled else palette.muted,
        )
    }
}

@Composable
private fun RailDivider() {
    Box(
        Modifier
            .padding(vertical = 5.dp)
            .width(20.dp)
            .height(1.dp)
            .background(Dossier.colors.line)
    )
}

/**
 * The card's bottom rail: `▲ ▼ │ ◪ cursor ▸ trendline ▭ box │ ( Alert line )`.
 *
 * Horizontal here because a card is wide and short; the same eight actions are
 * vertical in the full window ([ChartToolRail]). The `Alert line` pill is the last
 * element on both, at the far end, exactly where the screenshot puts it.
 */
@Composable
internal fun ChartToolBar(
    tool: DrawingTool,
    onTool: (DrawingTool) -> Unit,
    onAlert: () -> Unit,
    alertArmed: Boolean,
    modifier: Modifier = Modifier,
    /** Whether the rail is showing; the two arrows are its open/close control. */
    toolsOpen: Boolean = false,
    onToggleTools: () -> Unit = {},
) {
    val palette = Dossier.colors
    Row(
        modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // The screenshot's first pair: the two arrows that open and close the
        // drawing rail. One control, two states — the same rule the full window's
        // rail follows, so neither surface has two buttons doing one job.
        ChartIconButton(
            icon = if (toolsOpen) "arrowUpBar" else "arrowDownBar",
            contentDescription = if (toolsOpen) "Close the drawing tools" else "Open the drawing tools",
            onClick = onToggleTools,
            tint = palette.bone,
        )
        Box(Modifier.padding(horizontal = 8.dp).width(1.dp).height(20.dp).background(palette.line))
        Spacer(Modifier.width(8.dp))
        ChartIconButton(
            icon = "cursor",
            contentDescription = "Select",
            onClick = { onTool(DrawingTool.NONE) },
            active = tool == DrawingTool.NONE && !alertArmed,
            size = ChartModeSpec.activeTile,
        )
        Spacer(Modifier.width(4.dp))
        ChartIconButton(
            icon = "trend",
            contentDescription = "Trend line",
            onClick = { onTool(DrawingTool.TREND) },
            active = tool == DrawingTool.TREND,
            size = ChartModeSpec.activeTile,
        )
        Spacer(Modifier.width(4.dp))
        ChartIconButton(
            icon = "rect",
            contentDescription = "Rectangle",
            onClick = { onTool(DrawingTool.RECT) },
            active = tool == DrawingTool.RECT,
            size = ChartModeSpec.activeTile,
        )
        Spacer(Modifier.weight(1f))
        ChartPillButton(
            icon = "bell",
            label = "Alert line",
            contentDescription = if (alertArmed) "Cancel the alert line" else "Alert line",
            onClick = onAlert,
            active = alertArmed,
        )
    }
}

/**
 * `‹ grid · camera  ·····  Live` — the strip the screenshot puts under the plot.
 *
 * The two affordances are the chart's own view of itself rather than a table
 * control, so they belong to the plot: [onGrid] opens the pane-layout menu and
 * [onCamera] files the chart — candles, drawings and the current window — the way
 * the share sheet files a trade card.
 */
@Composable
internal fun ChartNavBar(
    onGrid: () -> Unit,
    onCamera: () -> Unit,
    live: Boolean,
    modifier: Modifier = Modifier,
    /** The layout the grid is in; the control says so, and its label is the menu. */
    layoutLabel: String = "single",
) {
    val palette = Dossier.colors
    Row(
        modifier.fillMaxWidth().height(ChartModeSpec.controlHeight),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // `columns` is the browser's own split-chart glyph: pressing it opens the
        // layout menu the card used to keep in its header row.
        ChartIconButton(
            icon = "columns",
            contentDescription = "Chart layout · $layoutLabel",
            onClick = onGrid,
        )
        Spacer(Modifier.width(2.dp))
        ChartIconButton(
            icon = "image",
            contentDescription = "Save a picture of this chart",
            onClick = onCamera,
        )
        Spacer(Modifier.weight(1f))
        if (live) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Dot(palette.up)
                Spacer(Modifier.width(6.dp))
                Text(
                    "LIVE",
                    fontFamily = Dossier.fonts.jetbrainsMono,
                    fontSize = 9.sp,
                    letterSpacing = 1.2.sp,
                    color = palette.muted,
                )
            }
        }
    }
}

/**
 * The card's heading: `h · Live market chart` … `● LIVE`.
 *
 * The rune is the screen's own — it is the same glyph the section label above the
 * page carries — and the dot is the feed's, so a disconnected feed turns the word
 * red instead of pretending the chart is live.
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
