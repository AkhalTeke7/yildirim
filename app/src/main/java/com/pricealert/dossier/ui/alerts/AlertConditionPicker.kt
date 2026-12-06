package com.pricealert.dossier.ui.alerts
import com.pricealert.dossier.ui.theme.corner

import com.pricealert.dossier.ui.components.BentoIcon

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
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
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AlertConditionPicker(
    mode: String,
    config: StructureConfirmationConfig = StructureConfirmationConfig.MSS_1M,
    onConfig: ((StructureConfirmationConfig) -> Unit)? = null,
    onMode: (String) -> Unit,
) {
    val active = mode == StructureConfirmationConfig.MODE_MSS_1M
    var advanced by remember { mutableStateOf(true) }
    fun set(next: StructureConfirmationConfig) { onConfig?.invoke(next) }
    fun toggle(kind: String) {
        if (kind == "Immediate") { onMode(StructureConfirmationConfig.MODE_NONE); return }
        val base = if (active) config else config.copy(enableMss = false, enableFvg = false, enableIfvg = false, enableRsi = false, enableCandle = false)
        val next = when (kind) {
            "MSS" -> base.copy(enableMss = !base.enableMss)
            "FVG" -> base.copy(enableFvg = !base.enableFvg)
            "iFVG" -> base.copy(enableIfvg = !base.enableIfvg)
            "Candles" -> base.copy(enableCandle = !base.enableCandle)
            else -> base.copy(enableRsi = !base.enableRsi)
        }
        set(next)
        onMode(if (next.enableMss || next.enableFvg || next.enableIfvg || next.enableRsi || next.enableCandle)
            StructureConfirmationConfig.MODE_MSS_1M else StructureConfirmationConfig.MODE_NONE)
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ConfirmationLabel("Confirmation")
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("Immediate", "MSS", "FVG", "iFVG", "RSI", "Candles").forEach { name ->
                val selected = when (name) {
                    "Immediate" -> !active
                    "MSS" -> active && config.enableMss
                    "FVG" -> active && config.enableFvg
                    "iFVG" -> active && config.enableIfvg
                    "Candles" -> active && config.enableCandle
                    else -> active && config.enableRsi
                }
                PresetChip(name, selected) { toggle(name) }
            }
        }
        if (active && onConfig != null) {
            Text(if (advanced) "Confirmation settings ▴" else "Confirmation settings ▾",
                Modifier.clickable { advanced = !advanced }.padding(vertical = 8.dp), color = Dossier.colors.bone)
            if (advanced) {
                if (config.enableMss) {
                    ConfirmationCard("Market structure") {
                        NamedPresetRow("MSS sensitivity", com.pricealert.dossier.alert.ConfirmationPresets.mssNames,
                            com.pricealert.dossier.alert.ConfirmationPresets.mssName(config)) {
                            set(com.pricealert.dossier.alert.ConfirmationPresets.mss(config, it))
                        }
                        ConfirmationLabel("MSS timeframe")
                        CompactTimeframeBar(config.mssTimeframe) { set(config.copy(mssTimeframe = it)) }
                        CompactToggleRow("Require FVG for shift?", "The shift must leave a qualifying gap", config.requireDisplacement) { set(config.copy(requireDisplacement = it)) }
                        CompactToggleRow("Also confirm 5M MSS?", "Wait for closed five-minute structure", config.requireMss5m) { set(config.copy(requireMss5m = it)) }
                        CompactToggleRow("Require 5M FVG?", "Wait for a closed five-minute gap", config.requireFvg5m) { set(config.copy(requireFvg5m = it)) }
                        CompactToggleRow("Require RSI cross?", "Wilder RSI must cross its selected level", config.enableRsi) { set(config.copy(enableRsi = it)) }
                        if (config.requireDisplacement || config.requireFvg5m) GapSizePreset(config) { set(it) }
                    }
                }
                if (config.enableFvg) {
                    ConfirmationCard("Fair Value Gap (FVG)") {
                        ConfirmationLabel("FVG timeframe")
                        CompactTimeframeBar(config.fvgTimeframe) { set(config.copy(fvgTimeframe = it)) }
                        GapSizePreset(config) { set(it) }
                    }
                }
                if (config.enableIfvg) {
                    ConfirmationCard("Inverse FVG (IFVG)") {
                        val sizes = com.pricealert.dossier.alert.ConfirmationPresets.gapSizes
                        NamedPresetRow("Minimum iFVG size", sizes.keys.toList(), sizes.entries.firstOrNull { it.value == config.minIfvgAtr }?.key ?: "Custom") {
                            set(config.copy(minIfvgAtr = sizes.getValue(it)))
                        }
                        ConfirmationLabel("iFVG timeframe")
                        CompactTimeframeBar(config.ifvgTimeframe) { set(config.copy(ifvgTimeframe = it)) }
                    }
                }
                if (config.enableRsi) {
                    ConfirmationCard("RSI cross") {
                        val lengths = linkedMapOf("Fast" to 7, "Balanced" to 14, "Slow" to 21)
                        NamedPresetRow("RSI response", lengths.keys.toList(), lengths.entries.firstOrNull { it.value == config.rsiLength }?.key ?: "Custom") {
                            set(config.copy(rsiLength = lengths.getValue(it)))
                        }
                        NamedPresetRow("RSI confirmation", listOf("Midline", "Oversold / overbought"),
                            if (config.rsiBullLevel == 50.0 && config.rsiBearLevel == 50.0) "Midline"
                            else if (config.rsiBullLevel == 30.0 && config.rsiBearLevel == 70.0) "Oversold / overbought" else "Custom") {
                            set(config.copy(rsiBullLevel = if (it == "Midline") 50.0 else 30.0, rsiBearLevel = if (it == "Midline") 50.0 else 70.0))
                        }
                        ConfirmationLabel("RSI timeframe")
                        CompactTimeframeBar(config.rsiTimeframe) { set(config.copy(rsiTimeframe = it)) }
                    }
                }
                if (config.enableCandle) {
                    ConfirmationCard("Candlestick reversal") {
                        ConfirmationLabel("Candle timeframe")
                        CompactTimeframeBar(config.candleTimeframe) { set(config.copy(candleTimeframe = it)) }
                        val patterns = linkedMapOf("Any reversal pattern" to "any", "Pin bar" to "pin", "Engulfing" to "engulfing", "Strong candle" to "strong")
                        NamedPresetRow("Candle pattern", patterns.keys.toList(), patterns.entries.firstOrNull { it.value == config.candlePattern }?.key ?: "Any reversal pattern") {
                            set(config.copy(candlePattern = patterns.getValue(it)))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ConfirmationLabel(text: String) {
    if (Dossier.bentoMode) Text(text, color = Dossier.bento.inkDim, fontSize = 12.sp, fontWeight = FontWeight.Medium)
    else MonoLabel(text, Dossier.colors.dim)
}

@Composable
private fun GapSizePreset(config: StructureConfirmationConfig, onConfig: (StructureConfirmationConfig) -> Unit) {
    val sizes = com.pricealert.dossier.alert.ConfirmationPresets.gapSizes
    NamedPresetRow("Minimum FVG size", sizes.keys.toList(), sizes.entries.firstOrNull { it.value == config.minFvgAtr }?.key ?: "Custom") {
        onConfig(config.copy(minFvgAtr = sizes.getValue(it)))
    }
}

@Composable
private fun ConfirmationCard(title: String, content: @Composable () -> Unit) {
    val shape = if (Dossier.bentoMode) RoundedCornerShape(18.dp) else Dossier.corner(8.dp)
    Column(Modifier.fillMaxWidth().clip(shape).background(if (Dossier.bentoMode) Dossier.bento.surface else Dossier.colors.panel)
        .border(1.dp, if (Dossier.bentoMode) Dossier.bento.hairline else Dossier.colors.line, shape).padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(title, color = if (Dossier.bentoMode) Dossier.bento.ink else Dossier.colors.bone, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        content()
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NamedPresetRow(label: String, options: List<String>, selected: String, onSelect: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        ConfirmationLabel(if (selected == "Custom") "$label · Custom" else label)
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            options.forEach { name -> PresetChip(name, name == selected) { onSelect(name) } }
        }
    }
}

@Composable
private fun PresetChip(label: String, active: Boolean, onClick: () -> Unit) {
    if (Dossier.bentoMode) {
        com.pricealert.dossier.ui.bento.BentoChip(label, active = active, sm = true, onClick = onClick)
    } else {
        val colors = Dossier.colors
        Text(label, Modifier.clip(Dossier.corner(6.dp)).background(if (active) colors.bone else colors.panel2)
            .clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 9.dp),
            color = if (active) colors.bg else colors.bone, fontSize = 11.sp)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CompactTimeframeBar(
    selected: Int,
    onSelect: (Int) -> Unit,
) {
    val palette = Dossier.colors
    if (Dossier.bentoMode) {
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            StructureConfirmationConfig.SUPPORTED_TIMEFRAMES.forEach { tf ->
                com.pricealert.dossier.ui.bento.BentoChip(tfBadge(tf), active = selected == tf, sm = true, onClick = { onSelect(tf) })
            }
        }
        return
    }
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
    if (Dossier.bentoMode) {
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(label.removeSuffix("?"), Modifier.weight(1f), color = Dossier.bento.ink, fontSize = 13.sp)
            com.pricealert.dossier.ui.bento.BentoToggle(yes, onChange)
        }
        return
    }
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
