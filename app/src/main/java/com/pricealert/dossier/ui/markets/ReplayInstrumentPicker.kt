package com.pricealert.dossier.ui.markets

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pricealert.dossier.ui.theme.Dossier
import com.pricealert.dossier.ui.theme.corner

/**
 * The instrument list, shared by the classic dialog and the Bento sheet.
 *
 * Dukascopy publishes 60+ instruments and TradingView quotes far fewer, so this
 * is where a replay-only instrument becomes reachable from the phone: the prompt
 * is opened from a market card, and the picker below it can cross to any provider
 * series. A row that TradingView does not quote says *replay only*; a row with
 * nothing stored says *no bars yet*. Those are the same words the dashboard's
 * picker uses, so the two surfaces describe the catalogue identically.
 *
 * The list is bounded and scrolls inside the prompt: rendering 60+ rows into a
 * sheet would push the date fields off the screen.
 */
@Composable
internal fun ReplayInstrumentList(
    options: List<ReplayInstrumentOption>,
    selected: String,
    onPick: (String) -> Unit,
    modifier: Modifier = Modifier,
    maxHeight: Dp = 208.dp,
) {
    val palette = Dossier.colors
    if (options.isEmpty()) {
        Text(
            "Reading the Dukascopy catalogue…",
            fontFamily = Dossier.fonts.jetbrainsMono,
            fontSize = 10.sp,
            color = palette.muted,
            modifier = modifier.fillMaxWidth().padding(vertical = 6.dp),
        )
        return
    }
    Column(
        modifier
            .fillMaxWidth()
            .heightIn(max = maxHeight)
            .clip(Dossier.corner(10.dp))
            .border(1.dp, palette.muted.copy(alpha = 0.25f), Dossier.corner(10.dp))
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(1.dp),
    ) {
        options.forEach { option ->
            val active = option.code == selected
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(if (active) palette.bone.copy(alpha = 0.08f) else palette.bg.copy(alpha = 0f))
                    .clickable(role = Role.RadioButton) { onPick(option.code) }
                    .semantics {
                        this.selected = active
                        contentDescription = "Replay instrument ${option.label}, ${option.code}"
                    }
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    "${option.label} · ${option.code}",
                    fontFamily = Dossier.fonts.jetbrainsMono,
                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                    fontSize = 11.sp,
                    color = if (active) palette.bone else palette.muted,
                    modifier = Modifier.weight(1f),
                )
                val note = when {
                    option.available -> ""
                    option.replayOnly -> "replay only · no bars yet"
                    else -> "no bars yet"
                }
                if (note.isNotEmpty()) {
                    Text(
                        note,
                        fontFamily = Dossier.fonts.jetbrainsMono,
                        fontSize = 9.sp,
                        color = palette.muted.copy(alpha = 0.75f),
                    )
                }
                if (active) {
                    com.pricealert.dossier.ui.bento.BentoTickMark(size = 24.dp)
                }
            }
        }
    }
}
