package com.pricealert.dossier.ui.alerts

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pricealert.dossier.alert.StructureConfirmationConfig
import com.pricealert.dossier.data.normalizeNumber
import com.pricealert.dossier.ui.components.DossierTextField
import com.pricealert.dossier.ui.components.MonoLabel
import com.pricealert.dossier.ui.i18n.Text
import com.pricealert.dossier.ui.theme.Dossier

/**
 * Shared post-touch confirmation picker used by both the Alerts tab and the
 * Markets chart alert drawer. Supports selecting multiple confirmation
 * conditions together (MSS, FVG, IFVG, RSI, 5M confluence) with per-condition
 * timeframes and plain-language options.
 */
@Composable
fun AlertConditionPicker(
    mode: String,
    config: StructureConfirmationConfig = StructureConfirmationConfig.MSS_1M,
    onConfig: ((StructureConfirmationConfig) -> Unit)? = null,
    onMode: (String) -> Unit,
) {
    val palette = Dossier.colors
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

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        MonoLabel("Condition", palette.dim)
        listOf(
            StructureConfirmationConfig.MODE_NONE to "Immediate · alert as soon as price hits target",
            StructureConfirmationConfig.MODE_MSS_1M to "Confirm after level touch · MSS / FVG / IFVG / RSI",
        ).forEach { (value, label) ->
            val active = mode == value
            Row(
                Modifier
                    .fillMaxWidth()
                    .border(1.dp, if (active) palette.bone else palette.lineStrong, RoundedCornerShape(6.dp))
                    .background(if (active) palette.panel2 else palette.panel, RoundedCornerShape(6.dp))
                    .semantics { role = Role.RadioButton; selected = active }
                    .clickable { onMode(value) }
                    .padding(horizontal = 10.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    Modifier
                        .size(12.dp)
                        .background(if (active) palette.bone else palette.panel, RoundedCornerShape(50))
                        .border(1.dp, if (active) palette.bone else palette.muted, RoundedCornerShape(50)),
                )
                Text(label, fontFamily = Dossier.fonts.inter, fontSize = 12.sp, color = palette.bone)
            }
        }

        if (mode != StructureConfirmationConfig.MODE_MSS_1M) {
            Text(
                "The alert triggers immediately when price reaches the target.",
                fontFamily = Dossier.fonts.inter,
                fontSize = 11.sp,
                color = palette.muted,
            )
            return@Column
        }

        Text(
            "Stage 1 arms when price touches your level. Stage 2 rings only after ALL selected conditions close in the reversal direction (${config.summary()}).",
            fontFamily = Dossier.fonts.inter,
            fontSize = 11.sp,
            color = palette.muted,
        )

        if (onConfig == null) return@Column

        Spacer(Modifier.height(2.dp))
        MonoLabel("Post-touch conditions (select one or more)", palette.red)

        // 1. Market Structure Shift (MSS / CHoCH)
        ConditionCard(
            checked = config.enableMss,
            title = "Market Structure Shift (MSS / CHoCH)",
            subtitle = "Wait for a closed candle to break the last opposing swing high/low after touching the level.",
            onToggle = {
                val next = !config.enableMss
                if (next || config.enableFvg || config.enableIfvg || config.enableRsi) {
                    update(config.copy(enableMss = next))
                }
            },
        ) {
            TimeframeStrip(
                label = "Structure shift timeframe",
                selected = config.mssTimeframe,
                onSelect = { update(config.copy(mssTimeframe = it)) },
            )
            QuestionToggleRow(
                question = "Does structure shift require an FVG?",
                detail = "Require a Fair Value Gap on the breakout leg so weak wick/body pokes are ignored.",
                yes = config.requireDisplacement,
                onChange = { update(config.copy(requireDisplacement = it)) },
            )
            if (config.mssTimeframe != 5) {
                QuestionToggleRow(
                    question = "Must the same MSS pattern also appear on 5M?",
                    detail = "Wait until 5-minute market structure also shifts in the same direction.",
                    yes = config.requireMss5m,
                    onChange = { update(config.copy(requireMss5m = it)) },
                )
            }
            QuestionToggleRow(
                question = "Must a 5M FVG also form in the reversal direction?",
                detail = "Require a closed 5-minute Fair Value Gap confirming higher-timeframe displacement.",
                yes = config.requireFvg5m,
                onChange = { update(config.copy(requireFvg5m = it)) },
            )
        }

        // 2. Fair Value Gap (FVG) after level touch
        ConditionCard(
            checked = config.enableFvg,
            title = "Wait for Fair Value Gap (FVG) after touch",
            subtitle = "After price hits your target level, wait for a closed 3-candle FVG in the reversal direction.",
            onToggle = {
                val next = !config.enableFvg
                if (next || config.enableMss || config.enableIfvg || config.enableRsi) {
                    update(config.copy(enableFvg = next))
                }
            },
        ) {
            TimeframeStrip(
                label = "FVG timeframe",
                selected = config.fvgTimeframe,
                onSelect = { update(config.copy(fvgTimeframe = it)) },
            )
        }

        // 3. Inverse Fair Value Gap (IFVG) after level touch
        ConditionCard(
            checked = config.enableIfvg,
            title = "Wait for Inverse FVG (IFVG) after touch",
            subtitle = "Wait for a closed candle to break and close through an opposing FVG, flipping it into support/resistance.",
            onToggle = {
                val next = !config.enableIfvg
                if (next || config.enableMss || config.enableFvg || config.enableRsi) {
                    update(config.copy(enableIfvg = next))
                }
            },
        ) {
            TimeframeStrip(
                label = "IFVG timeframe",
                selected = config.ifvgTimeframe,
                onSelect = { update(config.copy(ifvgTimeframe = it)) },
            )
        }

        // 4. RSI cross confirmation
        ConditionCard(
            checked = config.enableRsi,
            title = "Must RSI cross a threshold?",
            subtitle = "Require Wilder RSI to cross your momentum/extremes level after price touches the zone.",
            onToggle = {
                val next = !config.enableRsi
                if (next || config.enableMss || config.enableFvg || config.enableIfvg) {
                    update(config.copy(enableRsi = next))
                }
            },
        ) {
            TimeframeStrip(
                label = "RSI timeframe",
                selected = config.rsiTimeframe,
                onSelect = { update(config.copy(rsiTimeframe = it)) },
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DossierTextField(
                    value = rsiLenText,
                    onValueChange = { raw ->
                        val v = normalizeNumber(raw)
                        rsiLenText = v
                        v.toIntOrNull()?.let { update(config.copy(rsiLength = it.coerceIn(2, 100))) }
                    },
                    label = "RSI period",
                    placeholder = "14",
                    modifier = Modifier.weight(1f),
                )
                DossierTextField(
                    value = rsiBullText,
                    onValueChange = { raw ->
                        val v = normalizeNumber(raw)
                        rsiBullText = v
                        v.toDoubleOrNull()?.let { update(config.copy(rsiBullLevel = it.coerceIn(1.0, 99.0))) }
                    },
                    label = "Buy cross ≥",
                    placeholder = "50",
                    modifier = Modifier.weight(1f),
                )
                DossierTextField(
                    value = rsiBearText,
                    onValueChange = { raw ->
                        val v = normalizeNumber(raw)
                        rsiBearText = v
                        v.toDoubleOrNull()?.let { update(config.copy(rsiBearLevel = it.coerceIn(1.0, 99.0))) }
                    },
                    label = "Sell cross ≤",
                    placeholder = "50",
                    modifier = Modifier.weight(1f),
                )
            }
            Text(
                "Tip: use 50 / 50 for midline momentum shift, or 30 / 70 to wait for exit from oversold/overbought.",
                fontFamily = Dossier.fonts.inter,
                fontSize = 10.sp,
                color = palette.dim,
            )
        }

        // Entry zone buffer
        DossierTextField(
            value = zoneText,
            onValueChange = { raw ->
                val v = normalizeNumber(raw)
                zoneText = v
                v.toDoubleOrNull()?.takeIf { it >= 0.0 }?.let { update(config.copy(zoneRadius = it)) }
            },
            label = "Zone buffer around target (price units)",
            placeholder = "0 (exact line, e.g. 2 for ±2 zone)",
        )

        if (config.enableMss) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(6.dp))
                    .background(palette.panel)
                    .border(1.dp, palette.line, RoundedCornerShape(6.dp))
                    .clickable { advancedOpen = !advancedOpen }
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    "Advanced MSS swing & break tuning",
                    fontFamily = Dossier.fonts.jetbrainsMono,
                    fontSize = 10.5.sp,
                    color = palette.muted,
                )
                Text(
                    if (advancedOpen) "HIDE ▴" else "TUNE ▾",
                    fontFamily = Dossier.fonts.jetbrainsMono,
                    fontSize = 9.5.sp,
                    color = palette.bone,
                )
            }
            if (advancedOpen) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    DossierTextField(
                        value = pivotLenText,
                        onValueChange = { raw ->
                            val v = normalizeNumber(raw)
                            pivotLenText = v
                            v.toIntOrNull()?.let { update(config.copy(pivotLength = it.coerceIn(2, 50))) }
                        },
                        label = "Swing size (candles left/right · 4–5 recommended)",
                        placeholder = "5",
                    )
                    DossierTextField(
                        value = pivotAtrText,
                        onValueChange = { raw ->
                            val v = normalizeNumber(raw)
                            pivotAtrText = v
                            v.toDoubleOrNull()?.let { update(config.copy(minPivotAtr = it.coerceIn(0.0, 10.0))) }
                        },
                        label = "Minimum swing separation (ATR · 0.5–0.75 recommended)",
                        placeholder = "0.75",
                    )
                    DossierTextField(
                        value = pivotBarsText,
                        onValueChange = { raw ->
                            val v = normalizeNumber(raw)
                            pivotBarsText = v
                            v.toIntOrNull()?.let { update(config.copy(minPivotBars = it.coerceIn(1, 200))) }
                        },
                        label = "Minimum candles between swings (5 recommended)",
                        placeholder = "5",
                    )
                    DossierTextField(
                        value = breakAtrText,
                        onValueChange = { raw ->
                            val v = normalizeNumber(raw)
                            breakAtrText = v
                            v.toDoubleOrNull()?.let { update(config.copy(minBreakAtr = it.coerceIn(0.0, 5.0))) }
                        },
                        label = "Minimum close beyond broken swing (ATR · 0.05–0.10)",
                        placeholder = "0.10",
                    )
                    if (config.requireDisplacement) {
                        DossierTextField(
                            value = lookbackText,
                            onValueChange = { raw ->
                                val v = normalizeNumber(raw)
                                lookbackText = v
                                v.toIntOrNull()?.let { update(config.copy(displacementLookback = it.coerceIn(1, 100))) }
                            },
                            label = "Max candles between FVG and break (8–10 recommended)",
                            placeholder = "10",
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ConditionCard(
    checked: Boolean,
    title: String,
    subtitle: String,
    onToggle: () -> Unit,
    content: @Composable () -> Unit,
) {
    val palette = Dossier.colors
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(if (checked) palette.panel2 else palette.panel)
            .border(1.dp, if (checked) palette.bone else palette.lineStrong, RoundedCornerShape(8.dp))
            .padding(11.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .semantics { role = Role.Checkbox; selected = checked }
                .clickable(onClick = onToggle),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                Modifier
                    .padding(top = 2.dp)
                    .size(16.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(if (checked) palette.bone else palette.panel)
                    .border(1.dp, if (checked) palette.bone else palette.muted, RoundedCornerShape(4.dp)),
                contentAlignment = Alignment.Center,
            ) {
                if (checked) {
                    Text("✓", fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = palette.bg)
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, fontFamily = Dossier.fonts.inter, fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp, color = palette.bone)
                Text(subtitle, fontFamily = Dossier.fonts.inter, fontSize = 10.5.sp, lineHeight = 15.sp, color = palette.muted)
            }
        }
        if (checked) {
            Box(Modifier.fillMaxWidth().height(1.dp).background(palette.line))
            content()
        }
    }
}

@Composable
private fun TimeframeStrip(
    label: String,
    selected: Int,
    onSelect: (Int) -> Unit,
) {
    val palette = Dossier.colors
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        MonoLabel(label, palette.dim)
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            StructureConfirmationConfig.SUPPORTED_TIMEFRAMES.forEach { tf ->
                val active = selected == tf
                val text = if (tf >= 60) "${tf / 60}H" else "${tf}M"
                Box(
                    Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(if (active) palette.bone else palette.panel)
                        .border(1.dp, if (active) palette.bone else palette.lineStrong, RoundedCornerShape(999.dp))
                        .clickable { onSelect(tf) }
                        .padding(horizontal = 11.dp, vertical = 5.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text,
                        fontFamily = Dossier.fonts.jetbrainsMono,
                        fontSize = 10.5.sp,
                        color = if (active) palette.bg else palette.bone,
                    )
                }
            }
        }
    }
}

@Composable
private fun QuestionToggleRow(
    question: String,
    detail: String,
    yes: Boolean,
    onChange: (Boolean) -> Unit,
) {
    val palette = Dossier.colors
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(6.dp))
            .background(palette.panel)
            .border(1.dp, palette.line, RoundedCornerShape(6.dp))
            .clickable { onChange(!yes) }
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(question, fontFamily = Dossier.fonts.inter, fontWeight = FontWeight.Medium, fontSize = 11.5.sp, color = palette.bone)
            Text(detail, fontFamily = Dossier.fonts.inter, fontSize = 10.sp, lineHeight = 14.sp, color = palette.dim)
        }
        Box(
            Modifier
                .clip(RoundedCornerShape(999.dp))
                .background(if (yes) palette.up.copy(alpha = 0.18f) else palette.panel2)
                .border(1.dp, if (yes) palette.up else palette.lineStrong, RoundedCornerShape(999.dp))
                .padding(horizontal = 10.dp, vertical = 4.dp),
        ) {
            Text(
                if (yes) "YES" else "NO",
                fontFamily = Dossier.fonts.jetbrainsMono,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (yes) palette.up else palette.muted,
            )
        }
    }
}

private fun formatDecimal(value: Double): String {
    if (!value.isFinite()) return "0"
    val asLong = value.toLong()
    return if (value == asLong.toDouble()) asLong.toString() else value.toString()
}
