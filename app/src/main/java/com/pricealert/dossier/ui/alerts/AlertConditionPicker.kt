package com.pricealert.dossier.ui.alerts
import com.pricealert.dossier.ui.theme.corner

import com.pricealert.dossier.ui.components.BentoIcon

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.HelpOutline
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pricealert.dossier.alert.StructureConfirmationConfig
import com.pricealert.dossier.data.normalizeNumber
import com.pricealert.dossier.ui.components.MonoLabel
import com.pricealert.dossier.ui.i18n.Text
import com.pricealert.dossier.ui.theme.Dossier

/**
 * Compact, multi-select alert condition picker shared by the Alerts tab and
 * chart alert drawer.
 *
 * Top-level conditions (`Market structure shift`, `Fair Value Gap (FVG)`,
 * `Inverse FVG (IFVG)`) sit directly alongside `None · alert at target` and can
 * be selected individually or combined together. Short explanations live in
 * `ⓘ` tooltips instead of multi-line paragraphs.
 */
@Composable
fun AlertConditionPicker(
    mode: String,
    config: StructureConfirmationConfig = StructureConfirmationConfig.MSS_1M,
    onConfig: ((StructureConfirmationConfig) -> Unit)? = null,
    onMode: (String) -> Unit,
) {
    val palette = Dossier.colors
    val confirming = mode == StructureConfirmationConfig.MODE_MSS_1M
    val mssActive = confirming && (onConfig == null || config.enableMss)
    val fvgActive = confirming && onConfig != null && config.enableFvg
    val ifvgActive = confirming && onConfig != null && config.enableIfvg

    var advancedOpen by remember { mutableStateOf(false) }

    var zoneText by remember { mutableStateOf(formatDecimal(config.zoneRadius)) }
    var pivotLenText by remember { mutableStateOf(config.pivotLength.toString()) }
    var pivotAtrText by remember { mutableStateOf(formatDecimal(config.minPivotAtr)) }
    var pivotBarsText by remember { mutableStateOf(config.minPivotBars.toString()) }
    var breakAtrText by remember { mutableStateOf(formatDecimal(config.minBreakAtr)) }
    var lookbackText by remember { mutableStateOf(config.displacementLookback.toString()) }
    var rsiLenText by remember { mutableStateOf(config.rsiLength.toString()) }
    var rsiBullText by remember { mutableStateOf(formatDecimal(config.rsiBullLevel)) }
    var rsiBearText by remember { mutableStateOf(formatDecimal(config.rsiBearLevel)) }

    LaunchedEffect(config) {
        if (zoneText.toDoubleOrNull() != config.zoneRadius) zoneText = formatDecimal(config.zoneRadius)
        if (pivotLenText.toIntOrNull() != config.pivotLength) pivotLenText = config.pivotLength.toString()
        if (pivotAtrText.toDoubleOrNull() != config.minPivotAtr) pivotAtrText = formatDecimal(config.minPivotAtr)
        if (pivotBarsText.toIntOrNull() != config.minPivotBars) pivotBarsText = config.minPivotBars.toString()
        if (breakAtrText.toDoubleOrNull() != config.minBreakAtr) breakAtrText = formatDecimal(config.minBreakAtr)
        if (lookbackText.toIntOrNull() != config.displacementLookback) lookbackText = config.displacementLookback.toString()
        if (rsiLenText.toIntOrNull() != config.rsiLength) rsiLenText = config.rsiLength.toString()
        if (rsiBullText.toDoubleOrNull() != config.rsiBullLevel) rsiBullText = formatDecimal(config.rsiBullLevel)
        if (rsiBearText.toDoubleOrNull() != config.rsiBearLevel) rsiBearText = formatDecimal(config.rsiBearLevel)
    }

    fun update(next: StructureConfirmationConfig) {
        onConfig?.invoke(next)
    }

    fun toggleTopCondition(kind: String) {
        if (onConfig == null) {
            onMode(StructureConfirmationConfig.MODE_MSS_1M)
            return
        }
        if (!confirming) {
            val fresh = when (kind) {
                "mss" -> config.copy(enableMss = true, enableFvg = false, enableIfvg = false)
                "fvg" -> config.copy(enableMss = false, enableFvg = true, enableIfvg = false, enableRsi = false)
                else -> config.copy(enableMss = false, enableFvg = false, enableIfvg = true, enableRsi = false)
            }
            onConfig(fresh)
            onMode(StructureConfirmationConfig.MODE_MSS_1M)
            return
        }
        val nextMss = if (kind == "mss") !config.enableMss else config.enableMss
        val nextFvg = if (kind == "fvg") !config.enableFvg else config.enableFvg
        val nextIfvg = if (kind == "ifvg") !config.enableIfvg else config.enableIfvg
        if (!nextMss && !nextFvg && !nextIfvg) {
            onMode(StructureConfirmationConfig.MODE_NONE)
        } else {
            onConfig(
                config.copy(
                    enableMss = nextMss,
                    enableFvg = nextFvg,
                    enableIfvg = nextIfvg,
                    enableRsi = if (!nextMss) false else config.enableRsi,
                ),
            )
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                MonoLabel("Condition", palette.dim)
                if (onConfig != null) {
                    InfoTip("Pick one or combine multiple conditions after target touch.")
                }
            }
            if (confirming) {
                Box(
                    Modifier
                        .clip(Dossier.corner(4.dp))
                        .background(palette.panel2)
                        .border(1.dp, palette.lineStrong, Dossier.corner(4.dp))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                ) {
                    Text(
                        config.summary().uppercase(),
                        fontFamily = Dossier.fonts.jetbrainsMono,
                        fontSize = 9.sp,
                        color = palette.bone,
                    )
                }
            }
        }

        // 1. Immediate / None
        Row(
            Modifier
                .fillMaxWidth()
                .clip(Dossier.corner(7.dp))
                .background(if (!confirming) palette.panel2 else palette.panel)
                .border(1.dp, if (!confirming) palette.bone else palette.lineStrong, Dossier.corner(7.dp))
                .semantics { role = Role.RadioButton; selected = !confirming }
                .clickable { onMode(StructureConfirmationConfig.MODE_NONE) }
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            Box(
                Modifier
                    .size(13.dp)
                    .clip(CircleShape)
                    .background(if (!confirming) palette.bone else palette.panel)
                    .border(1.dp, if (!confirming) palette.bone else palette.muted, CircleShape),
            )
            Text(
                "None · alert at target",
                fontFamily = Dossier.fonts.inter,
                fontWeight = if (!confirming) FontWeight.Medium else FontWeight.Normal,
                fontSize = 12.sp,
                color = palette.bone,
                modifier = Modifier.weight(1f),
            )
            InfoTip("Rings immediately as soon as price hits your target.")
        }

        // 2. Market structure shift
        TopConditionItem(
            checked = mssActive,
            title = "Market structure shift",
            badge = if (mssActive) tfBadge(config.mssTimeframe) else null,
            tip = "Waits for a closed candle to break the opposing swing high/low after touch.",
            onToggle = { toggleTopCondition("mss") },
        ) {
            if (onConfig != null) {
                CompactTimeframeBar(
                    selected = config.mssTimeframe,
                    onSelect = { update(config.copy(mssTimeframe = it)) },
                )
                CompactToggleRow(
                    label = "Require FVG for shift?",
                    tip = "Breakout leg must leave a Fair Value Gap.",
                    yes = config.requireDisplacement,
                    onChange = { update(config.copy(requireDisplacement = it)) },
                )
                if (config.mssTimeframe != 5) {
                    CompactToggleRow(
                        label = "Also confirm 5M MSS?",
                        tip = "5-minute structure must also shift in the same direction.",
                        yes = config.requireMss5m,
                        onChange = { update(config.copy(requireMss5m = it)) },
                    )
                }
                CompactToggleRow(
                    label = "Require 5M FVG?",
                    tip = "Requires a closed 5-minute FVG in the reversal direction.",
                    yes = config.requireFvg5m,
                    onChange = { update(config.copy(requireFvg5m = it)) },
                )
                CompactToggleRow(
                    label = "Require RSI cross?",
                    tip = "Wilder RSI must cross your threshold after target touch.",
                    yes = config.enableRsi,
                    onChange = { update(config.copy(enableRsi = it)) },
                )
                if (config.enableRsi) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(Dossier.corner(6.dp))
                            .background(palette.panel)
                            .border(1.dp, palette.line, Dossier.corner(6.dp))
                            .padding(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        CompactTimeframeBar(
                            selected = config.rsiTimeframe,
                            onSelect = { update(config.copy(rsiTimeframe = it)) },
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            CompactParamField(
                                label = "Period",
                                tip = "Wilder RSI lookback (14 standard).",
                                value = rsiLenText,
                                placeholder = "14",
                                onValueChange = { raw ->
                                    val v = normalizeNumber(raw)
                                    rsiLenText = v
                                    v.toIntOrNull()?.let { update(config.copy(rsiLength = it.coerceIn(2, 100))) }
                                },
                                modifier = Modifier.weight(1f),
                            )
                            CompactParamField(
                                label = "Buy ≥",
                                tip = "50 for midline shift, 30 for oversold exit.",
                                value = rsiBullText,
                                placeholder = "50",
                                onValueChange = { raw ->
                                    val v = normalizeNumber(raw)
                                    rsiBullText = v
                                    v.toDoubleOrNull()?.let { update(config.copy(rsiBullLevel = it.coerceIn(1.0, 99.0))) }
                                },
                                modifier = Modifier.weight(1f),
                            )
                            CompactParamField(
                                label = "Sell ≤",
                                tip = "50 for midline shift, 70 for overbought exit.",
                                value = rsiBearText,
                                placeholder = "50",
                                onValueChange = { raw ->
                                    val v = normalizeNumber(raw)
                                    rsiBearText = v
                                    v.toDoubleOrNull()?.let { update(config.copy(rsiBearLevel = it.coerceIn(1.0, 99.0))) }
                                },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }

                // Collapsible compact 2-column fine-tuning
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(Dossier.corner(5.dp))
                        .clickable { advancedOpen = !advancedOpen }
                        .padding(horizontal = 2.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        "Fine-tune zone & swings",
                        fontFamily = Dossier.fonts.jetbrainsMono,
                        fontSize = 9.5.sp,
                        color = palette.muted,
                    )
                    Text(
                        if (advancedOpen) "HIDE ▴" else "TUNE ▾",
                        fontFamily = Dossier.fonts.jetbrainsMono,
                        fontSize = 9.sp,
                        color = palette.bone,
                    )
                }
                if (advancedOpen) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            CompactParamField(
                                label = "Zone radius",
                                tip = "0 = exact line; >0 arms within ±radius of target.",
                                value = zoneText,
                                placeholder = "0",
                                onValueChange = { raw ->
                                    val v = normalizeNumber(raw)
                                    zoneText = v
                                    v.toDoubleOrNull()?.takeIf { it >= 0.0 }?.let { update(config.copy(zoneRadius = it)) }
                                },
                                modifier = Modifier.weight(1f),
                            )
                            CompactParamField(
                                label = "Swing bars",
                                tip = "Candles on each side of swing high/low (4–5).",
                                value = pivotLenText,
                                placeholder = "5",
                                onValueChange = { raw ->
                                    val v = normalizeNumber(raw)
                                    pivotLenText = v
                                    v.toIntOrNull()?.let { update(config.copy(pivotLength = it.coerceIn(2, 50))) }
                                },
                                modifier = Modifier.weight(1f),
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            CompactParamField(
                                label = "Swing ATR gap",
                                tip = "Min ATR distance from prior swing (0.5–0.75).",
                                value = pivotAtrText,
                                placeholder = "0.75",
                                onValueChange = { raw ->
                                    val v = normalizeNumber(raw)
                                    pivotAtrText = v
                                    v.toDoubleOrNull()?.let { update(config.copy(minPivotAtr = it.coerceIn(0.0, 10.0))) }
                                },
                                modifier = Modifier.weight(1f),
                            )
                            CompactParamField(
                                label = "Min bar gap",
                                tip = "Min candles between two swings (5 recommended).",
                                value = pivotBarsText,
                                placeholder = "5",
                                onValueChange = { raw ->
                                    val v = normalizeNumber(raw)
                                    pivotBarsText = v
                                    v.toIntOrNull()?.let { update(config.copy(minPivotBars = it.coerceIn(1, 200))) }
                                },
                                modifier = Modifier.weight(1f),
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            CompactParamField(
                                label = "Break ATR",
                                tip = "Min close past broken swing in ATR (0.05–0.10).",
                                value = breakAtrText,
                                placeholder = "0.10",
                                onValueChange = { raw ->
                                    val v = normalizeNumber(raw)
                                    breakAtrText = v
                                    v.toDoubleOrNull()?.let { update(config.copy(minBreakAtr = it.coerceIn(0.0, 5.0))) }
                                },
                                modifier = Modifier.weight(1f),
                            )
                            CompactParamField(
                                label = "FVG lookback",
                                tip = "Max bars between FVG and swing break (8–10).",
                                value = lookbackText,
                                placeholder = "10",
                                onValueChange = { raw ->
                                    val v = normalizeNumber(raw)
                                    lookbackText = v
                                    v.toIntOrNull()?.let { update(config.copy(displacementLookback = it.coerceIn(1, 100))) }
                                },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        }

        // 3. Top-level Fair Value Gap (FVG)
        if (onConfig != null) {
            TopConditionItem(
                checked = fvgActive,
                title = "Fair Value Gap (FVG)",
                badge = if (fvgActive) tfBadge(config.fvgTimeframe) else null,
                tip = "After touching target, waits for a closed 3-candle FVG in the reversal direction.",
                onToggle = { toggleTopCondition("fvg") },
            ) {
                CompactTimeframeBar(
                    selected = config.fvgTimeframe,
                    onSelect = { update(config.copy(fvgTimeframe = it)) },
                )
            }

            // 4. Top-level Inverse FVG (IFVG)
            TopConditionItem(
                checked = ifvgActive,
                title = "Inverse FVG (IFVG)",
                badge = if (ifvgActive) tfBadge(config.ifvgTimeframe) else null,
                tip = "After touching target, waits for a closed candle to break through an opposing FVG.",
                onToggle = { toggleTopCondition("ifvg") },
            ) {
                CompactTimeframeBar(
                    selected = config.ifvgTimeframe,
                    onSelect = { update(config.copy(ifvgTimeframe = it)) },
                )
            }

            if (confirming && !mssActive) {
                CompactParamField(
                    label = "Zone radius (optional)",
                    tip = "0 = exact line; >0 arms within ±radius of target.",
                    value = zoneText,
                    placeholder = "0",
                    onValueChange = { raw ->
                        val v = normalizeNumber(raw)
                        zoneText = v
                        v.toDoubleOrNull()?.takeIf { it >= 0.0 }?.let { update(config.copy(zoneRadius = it)) }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun TopConditionItem(
    checked: Boolean,
    title: String,
    badge: String?,
    tip: String,
    onToggle: () -> Unit,
    content: @Composable () -> Unit,
) {
    val palette = Dossier.colors
    Column(
        Modifier
            .fillMaxWidth()
            .clip(Dossier.corner(7.dp))
            .background(if (checked) palette.panel2 else palette.panel)
            .border(1.dp, if (checked) palette.bone else palette.lineStrong, Dossier.corner(7.dp)),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .semantics { role = Role.Checkbox; selected = checked }
                .clickable(onClick = onToggle)
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            Box(
                Modifier
                    .size(15.dp)
                    .clip(Dossier.corner(4.dp))
                    .background(if (checked) palette.bone else palette.panel)
                    .border(1.dp, if (checked) palette.bone else palette.muted, Dossier.corner(4.dp)),
                contentAlignment = Alignment.Center,
            ) {
                if (checked) {
                    BentoIcon(
                        imageVector = Icons.Filled.Check,
                        contentDescription = null,
                        tint = palette.bg,
                        modifier = Modifier.size(10.dp),
                    )
                }
            }
            Text(
                title,
                fontFamily = Dossier.fonts.inter,
                fontWeight = if (checked) FontWeight.SemiBold else FontWeight.Normal,
                fontSize = 12.sp,
                color = palette.bone,
                modifier = Modifier.weight(1f),
            )
            if (badge != null) {
                Box(
                    Modifier
                        .clip(Dossier.corner(4.dp))
                        .background(palette.panel)
                        .border(1.dp, palette.lineStrong, Dossier.corner(4.dp))
                        .padding(horizontal = 6.dp, vertical = 1.5.dp),
                ) {
                    Text(
                        badge,
                        fontFamily = Dossier.fonts.jetbrainsMono,
                        fontSize = 9.sp,
                        color = palette.bone,
                    )
                }
            }
            InfoTip(tip)
        }
        if (checked) {
            Box(Modifier.fillMaxWidth().height(1.dp).background(palette.line))
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 9.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                content()
            }
        }
    }
}

@Composable
private fun CompactTimeframeBar(
    selected: Int,
    onSelect: (Int) -> Unit,
) {
    val palette = Dossier.colors
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            "TF",
            fontFamily = Dossier.fonts.jetbrainsMono,
            fontSize = 9.5.sp,
            color = palette.dim,
            modifier = Modifier.padding(end = 2.dp),
        )
        StructureConfirmationConfig.SUPPORTED_TIMEFRAMES.forEach { tf ->
            val active = selected == tf
            Box(
                Modifier
                    .weight(1f)
                    .height(25.dp)
                    .clip(Dossier.corner(5.dp))
                    .background(if (active) palette.bone else palette.panel)
                    .border(1.dp, if (active) palette.bone else palette.lineStrong, Dossier.corner(5.dp))
                    .clickable { onSelect(tf) },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    tfBadge(tf),
                    fontFamily = Dossier.fonts.jetbrainsMono,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                    fontSize = 9.5.sp,
                    color = if (active) palette.bg else palette.bone,
                )
            }
        }
    }
}

@Composable
private fun CompactToggleRow(
    label: String,
    tip: String,
    yes: Boolean,
    onChange: (Boolean) -> Unit,
) {
    val palette = Dossier.colors
    Row(
        Modifier
            .fillMaxWidth()
            .clip(Dossier.corner(5.5.dp))
            .background(palette.panel)
            .border(1.dp, palette.line, Dossier.corner(5.5.dp))
            .clickable { onChange(!yes) }
            .padding(horizontal = 9.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            label,
            fontFamily = Dossier.fonts.inter,
            fontSize = 11.5.sp,
            color = palette.bone,
            modifier = Modifier.weight(1f),
        )
        InfoTip(tip)
        Spacer(Modifier.width(2.dp))
        Box(
            Modifier
                .clip(Dossier.corner(999.dp))
                .background(if (yes) palette.up.copy(alpha = 0.16f) else palette.panel2)
                .border(1.dp, if (yes) palette.up else palette.lineStrong, Dossier.corner(999.dp))
                .padding(horizontal = 8.dp, vertical = 2.5.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                if (yes) "YES" else "NO",
                fontFamily = Dossier.fonts.jetbrainsMono,
                fontSize = 9.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (yes) palette.up else palette.muted,
            )
        }
    }
}

@Composable
private fun CompactParamField(
    label: String,
    tip: String,
    value: String,
    placeholder: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = Dossier.colors
    Column(modifier, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                label,
                fontFamily = Dossier.fonts.jetbrainsMono,
                fontSize = 9.sp,
                color = palette.muted,
                maxLines = 1,
            )
            InfoTip(tip)
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = TextStyle(
                color = palette.bone,
                fontSize = 11.5.sp,
                fontFamily = Dossier.fonts.jetbrainsMono,
            ),
            cursorBrush = SolidColor(palette.bone),
            modifier = Modifier
                .fillMaxWidth()
                .height(29.dp)
                .clip(Dossier.corner(5.dp))
                .background(palette.panel)
                .border(1.dp, palette.lineStrong, Dossier.corner(5.dp))
                .padding(horizontal = 8.dp),
            decorationBox = { inner ->
                Box(contentAlignment = Alignment.CenterStart) {
                    if (value.isEmpty()) {
                        Text(
                            placeholder,
                            fontFamily = Dossier.fonts.jetbrainsMono,
                            fontSize = 11.sp,
                            color = palette.dim,
                        )
                    }
                    inner()
                }
            },
        )
    }
}

@Composable
private fun InfoTip(text: String) {
    val palette = Dossier.colors
    var open by remember { mutableStateOf(false) }
    Box {
        Box(
            Modifier
                .size(18.dp)
                .clip(CircleShape)
                .background(if (open) palette.panel2 else palette.panel)
                .clickable { open = !open }
                .semantics {
                    role = Role.Button
                    contentDescription = "More information"
                },
            contentAlignment = Alignment.Center,
        ) {
            BentoIcon(
                imageVector = Icons.Filled.HelpOutline,
                contentDescription = null,
                tint = if (open) palette.bone else palette.muted,
                modifier = Modifier.size(16.dp),
            )
        }
        DropdownMenu(
            expanded = open,
            onDismissRequest = { open = false },
            modifier = Modifier
                .background(palette.panel2)
                .widthIn(max = 225.dp),
        ) {
            Text(
                text,
                fontFamily = Dossier.fonts.inter,
                fontSize = 11.sp,
                lineHeight = 15.sp,
                color = palette.bone,
                modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
            )
        }
    }
}

private fun tfBadge(minutes: Int): String =
    if (minutes >= 60 && minutes % 60 == 0) "${minutes / 60}H" else "${minutes}M"

private fun formatDecimal(value: Double): String {
    if (!value.isFinite()) return "0"
    val asLong = value.toLong()
    return if (value == asLong.toDouble()) asLong.toString() else value.toString()
}
