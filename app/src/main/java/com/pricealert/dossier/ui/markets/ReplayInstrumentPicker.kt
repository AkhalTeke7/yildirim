package com.pricealert.dossier.ui.markets

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pricealert.dossier.ui.bento.BentoBadgeShape
import com.pricealert.dossier.ui.bento.BentoFlowerMark
import com.pricealert.dossier.ui.bento.BentoTickMark
import com.pricealert.dossier.ui.theme.Dossier
import com.pricealert.dossier.ui.theme.corner

/** How the shared list dresses a row: the classic dialog's, or the dashboard's. */
internal enum class ReplayInstrumentListStyle { CLASSIC, BENTO }

/**
 * The first letter of an instrument's own name — the mark its row wears.
 *
 * "EUR / USD" → E, "Gold / USD" → G. The dashboard's picker draws the same letter
 * (`instrumentGlyph` in `bento/flows.js`), so a row is recognisable on both
 * surfaces before its code is read.
 */
internal fun replayInstrumentLetter(label: String, code: String): String {
    val name = label.ifBlank { code }.trim()
    return name.firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "?"
}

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
 *
 * [ReplayInstrumentListStyle.BENTO] is the dashboard's row — a letter mark, the
 * name, the code, what the instrument is, what is stored, and a tick on the chosen
 * one — for the sheet whose picker mirrors `b-replay-instrument-option`.
 */
@Composable
internal fun ReplayInstrumentList(
    options: List<ReplayInstrumentOption>,
    selected: String,
    onPick: (String) -> Unit,
    modifier: Modifier = Modifier,
    maxHeight: Dp = 208.dp,
    style: ReplayInstrumentListStyle = ReplayInstrumentListStyle.CLASSIC,
    /** The Bento row's silhouette; the sheet passes the dashboard's 20 dp tile. */
    rowShape: Shape = Dossier.corner(10.dp),
    emptyLabel: String = "Reading the Dukascopy catalogue…",
) {
    if (style == ReplayInstrumentListStyle.BENTO) {
        BentoReplayInstrumentRows(options, selected, onPick, modifier, maxHeight, rowShape, emptyLabel)
        return
    }
    val palette = Dossier.colors
    if (options.isEmpty()) {
        Text(
            emptyLabel,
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
                    BentoTickMark(size = 24.dp)
                }
            }
        }
    }
}

/** The dashboard's row, drawn in Bento's own tokens. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BentoReplayInstrumentRows(
    options: List<ReplayInstrumentOption>,
    selected: String,
    onPick: (String) -> Unit,
    modifier: Modifier,
    maxHeight: Dp,
    rowShape: Shape,
    emptyLabel: String,
) {
    val b = Dossier.bento
    if (options.isEmpty()) {
        Text(
            emptyLabel,
            fontFamily = Dossier.fonts.inter,
            fontSize = 13.sp,
            color = b.inkDim,
            textAlign = TextAlign.Center,
            modifier = modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 20.dp),
        )
        return
    }
    Column(
        modifier
            .fillMaxWidth()
            .heightIn(max = maxHeight)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        options.forEach { option ->
            val active = option.code == selected
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(rowShape)
                    .background(if (active) b.accent.copy(alpha = 0.12f) else b.surface2)
                    .border(1.dp, if (active) b.accent else b.hairline, rowShape)
                    .clickable(role = Role.RadioButton) { onPick(option.code) }
                    .semantics {
                        this.selected = active
                        contentDescription = "Replay instrument ${option.label}, ${option.code}"
                    }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                BentoFlowerMark(
                    size = 40.dp,
                    color = if (active) b.accent else b.violetSoft,
                    glyph = replayInstrumentLetter(option.label, option.code),
                    glyphColor = if (active) b.onAccent else b.ink,
                    shape = BentoBadgeShape.SQUIRCLE,
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        option.label,
                        fontFamily = Dossier.fonts.spaceGrotesk,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        color = b.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    // The dashboard wraps this line; a narrow phone must not clip a tag.
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            option.code,
                            fontFamily = Dossier.fonts.jetbrainsMono,
                            fontSize = 11.sp,
                            color = b.inkSoft,
                            maxLines = 1,
                        )
                        // TradingView quotes it or not; bars are on this phone or not.
                        ReplayInstrumentTag(
                            text = if (option.replayOnly) "REPLAY ONLY" else "LIVE + REPLAY",
                            background = if (option.replayOnly) b.ghost else b.violet.copy(alpha = 0.22f),
                            ink = if (option.replayOnly) b.inkSoft else b.ink,
                            border = if (option.replayOnly) b.hairline else b.violet.copy(alpha = 0.45f),
                        )
                        ReplayInstrumentTag(
                            text = if (option.available) "SAVED" else "NO BARS YET",
                            background = if (option.available) b.accent.copy(alpha = 0.18f) else b.ghost,
                            ink = if (option.available) b.accent else b.inkSoft,
                            border = if (option.available) b.accent.copy(alpha = 0.42f) else b.hairline,
                        )
                    }
                }
                if (active) {
                    BentoTickMark(size = 32.dp)
                }
            }
        }
    }
}

/** `b-replay-instrument__tag`: a 9 pt mono pill, tinted by what it says. */
@Composable
internal fun ReplayInstrumentTag(text: String, background: Color, ink: Color, border: Color) {
    val shape = Dossier.corner(999.dp)
    Text(
        text,
        fontFamily = Dossier.fonts.jetbrainsMono,
        fontWeight = FontWeight.Bold,
        fontSize = 9.sp,
        letterSpacing = 1.1.sp,
        color = ink,
        maxLines = 1,
        modifier = Modifier
            .clip(shape)
            .background(background)
            .border(1.dp, border, shape)
            .padding(horizontal = 8.dp, vertical = 2.dp),
    )
}
