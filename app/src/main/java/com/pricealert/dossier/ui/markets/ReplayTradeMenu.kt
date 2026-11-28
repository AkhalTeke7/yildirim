package com.pricealert.dossier.ui.markets

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pricealert.dossier.backtest.SimSide
import com.pricealert.dossier.ui.components.ButtonVariant
import com.pricealert.dossier.ui.components.DossierButton
import com.pricealert.dossier.ui.components.DossierTextField
import com.pricealert.dossier.ui.theme.Dossier
import com.pricealert.dossier.ui.theme.corner
import java.util.Locale

/**
 * The replay's position toolbar and the floating menu it opens.
 *
 * The web replay keeps its order entry in a `Simulated position` card — five
 * fields (size, stop, target, spread, fee), `Open long` / `Open short`, then
 * `Close now` / `Move levels` once something is open — and reports the position as
 * a chip on the floating panel. The phone had every one of those functions in
 * [ChartReplayState] (`openTrade`, `closeTrade`) and no way to reach them, so a
 * phone replay could reveal history and never take a simulated trade.
 *
 * This is only the toolbar and its menu, as asked: one chip on the panel that is
 * already floating over the chart, and a small card that opens beneath it. No new
 * screen, no sheet over the chart, and the same words the web uses.
 */
@Composable
internal fun ReplayTradeToolbar(
    state: ChartReplayState,
    open: Boolean,
    onToggle: () -> Unit,
) {
    val palette = Dossier.colors
    val position = state.position
    val last = state.trades.lastOrNull()
    // The chip's label *is* the state, the way the web's position tile is: "Trade"
    // says nothing is open, "LONG"/"SHORT" says what is.
    val label = position?.let { if (it.side == SimSide.LONG) "LONG" else "SHORT" } ?: "Trade"
    val stamp = when {
        position != null -> "entry ${replayPrice(position.entry, state.digits)}" +
            (position.stop?.let { " · stop ${replayPrice(it, state.digits)}" } ?: "") +
            (position.target?.let { " · target ${replayPrice(it, state.digits)}" } ?: "")
        last != null -> "${last.reason.name} · ${netQuote(last.netQuote)}"
        else -> "simulated only"
    }
    Row(
        Modifier.fillMaxWidth().padding(top = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ReplayChip(label, accent = position != null, selected = open,
            enabled = !state.busy && state.lastBar != null, onClick = onToggle)
        Text(
            stamp,
            fontFamily = Dossier.fonts.jetbrainsMono,
            fontSize = 9.sp,
            color = palette.muted,
            maxLines = 1,
            modifier = Modifier.weight(1f),
        )
        // Closing never needs the menu: it is one tap, exactly like the web's
        // `Close now` beside the readout.
        if (position != null) {
            ReplayChip("Close", accent = true, enabled = !state.busy) { state.closeTrade() }
        }
    }
}

/**
 * The floating menu behind that chip: the web's `Simulated position` card, in the
 * same order and with the same labels, drawn under the panel it belongs to.
 */
@Composable
internal fun ReplayTradeMenu(state: ChartReplayState) {
    val palette = Dossier.colors
    val position = state.position
    Column(
        Modifier
            .fillMaxWidth()
            .padding(top = 6.dp)
            .clip(Dossier.corner(8.dp))
            .background(palette.bone.copy(alpha = 0.05f))
            .border(1.dp, palette.muted.copy(alpha = 0.3f), Dossier.corner(8.dp))
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            "SIMULATED POSITION · NOTHING IS SENT TO A BROKER",
            fontFamily = Dossier.fonts.jetbrainsMono,
            fontSize = 9.sp,
            color = palette.muted,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            DossierTextField(state.quantity, { state.quantity = it }, label = "Simulated quantity",
                modifier = Modifier.weight(1f))
            DossierTextField(state.spread, { state.spread = it }, label = "Simulated spread",
                modifier = Modifier.weight(1f))
            DossierTextField(state.fee, { state.fee = it }, label = "Simulated fee",
                modifier = Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            DossierTextField(state.stop, { state.stop = it }, label = "Simulated stop",
                modifier = Modifier.weight(1f), placeholder = "optional")
            DossierTextField(state.target, { state.target = it }, label = "Simulated target",
                modifier = Modifier.weight(1f), placeholder = "optional")
        }
        if (position != null) {
            Text(
                "entry ${replayPrice(position.entry, state.digits)} · " +
                    "stop ${position.stop?.let { replayPrice(it, state.digits) } ?: "—"} · " +
                    "target ${position.target?.let { replayPrice(it, state.digits) } ?: "—"}",
                fontFamily = Dossier.fonts.jetbrainsMono,
                fontSize = 9.sp,
                color = palette.bone,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                DossierButton("Close now", { state.closeTrade() }, enabled = !state.busy)
                DossierButton("Move levels", { state.moveLevels() }, variant = ButtonVariant.GHOST,
                    enabled = !state.busy)
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                DossierButton("Open long", { state.openTrade(SimSide.LONG, state.digits) },
                    enabled = !state.busy && state.lastBar != null)
                DossierButton("Open short", { state.openTrade(SimSide.SHORT, state.digits) },
                    variant = ButtonVariant.GHOST, enabled = !state.busy && state.lastBar != null)
            }
        }
        Text(
            "Fills use every revealed M1 bar. A stop wins when both levels are hit inside one bar, " +
                "and a gap while a position is open is never assumed away.",
            fontSize = 9.sp,
            color = palette.muted,
        )
    }
}

/** One chip on the replay panel — the same shape as the controls beside it. */
@Composable
private fun ReplayChip(
    label: String,
    accent: Boolean = false,
    selected: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val palette = Dossier.colors
    val background = when {
        !enabled -> palette.muted.copy(alpha = 0.08f)
        accent -> palette.red.copy(alpha = 0.9f)
        selected -> palette.bone.copy(alpha = 0.18f)
        else -> palette.bone.copy(alpha = 0.08f)
    }
    Text(
        label,
        fontFamily = Dossier.fonts.jetbrainsMono,
        fontWeight = FontWeight.Medium,
        fontSize = 10.sp,
        color = when {
            !enabled -> palette.muted.copy(alpha = 0.5f)
            accent -> palette.bg
            else -> palette.bone
        },
        modifier = Modifier
            .clip(Dossier.corner(6.dp))
            .background(background)
            .clickable(enabled = enabled) { onClick() }
            .padding(horizontal = 8.dp, vertical = 5.dp),
    )
}

private fun netQuote(value: Double): String =
    (if (value >= 0) "+" else "") + String.format(Locale.US, "%.2f", value)
