package com.pricealert.dossier.ui.markets
import com.pricealert.dossier.ui.theme.corner

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pricealert.dossier.ui.components.DossierButton
import com.pricealert.dossier.ui.components.DossierTextField
import com.pricealert.dossier.ui.theme.Dossier

/** A price label for the panel: the store keeps everything at full precision. */
internal fun replayPrice(value: Double, fixed: Int): String =
    ChartReplayState.formatPrice(value, fixed)

/**
 * The floating replay panel that sits over the live chart.
 *
 * Kept deliberately small and translucent: it must not hide the candles it is
 * driving. It is drawn inside the chart's own `Box`, so it floats above the plot
 * without taking layout space from it. Timeframes come from the chart's top rail,
 * not a second row here.
 */
@Composable
internal fun ReplayOverlay(
    state: ChartReplayState,
    modifier: Modifier = Modifier,
    onSendToJournal: () -> Unit = {},
) {
    val palette = Dossier.colors
    val scope = rememberCoroutineScope()
    // The position toolbar's menu opens in place, under the panel it belongs to.
    var tradeOpen by remember { mutableStateOf(false) }
    Column(
        modifier
            .widthIn(max = 520.dp)
            .clip(Dossier.corner(10.dp))
            .background(palette.bg.copy(alpha = 0.94f))
            .border(1.dp, palette.red.copy(alpha = 0.55f), Dossier.corner(10.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp)
            // The position menu is the only part of the panel that can grow past a
            // short card; the panel scrolls instead of clipping the open trade.
            .verticalScroll(rememberScrollState()),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "REPLAY · ${state.timeframeLabel}",
                fontFamily = Dossier.fonts.jetbrainsMono,
                fontSize = 10.sp,
                color = palette.red,
                modifier = Modifier.weight(1f),
            )
            Text(
                "${(state.progress * 100).toInt()}%",
                fontFamily = Dossier.fonts.jetbrainsMono,
                fontSize = 10.sp,
                color = palette.muted,
            )
        }
        Spacer(Modifier.height(4.dp))
        LinearProgressIndicator(
            progress = { state.progress },
            modifier = Modifier.fillMaxWidth().height(3.dp),
            color = palette.red,
            trackColor = palette.muted.copy(alpha = 0.2f),
        )
        Spacer(Modifier.height(6.dp))
        Text(
            state.lastBar?.let { bar ->
                val local = java.time.Instant.ofEpochMilli(bar.time)
                    .atOffset(java.time.ZoneOffset.ofHours(-5))
                    .format(java.time.format.DateTimeFormatter.ofPattern("MM-dd HH:mm"))
                "through $local UTC−5 · close ${replayPrice(bar.close, state.digits)}"
            } ?: "—",
            fontFamily = Dossier.fonts.jetbrainsMono,
            fontSize = 10.sp,
            color = palette.bone,
        )
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            OverlayButton(
                label = if (state.running) "Pause" else "Play",
                accent = true,
                // Pause must stay tappable throughout playback — that is when it is
                // needed. Only the idle-to-play tap waits for the tape to settle.
                enabled = state.running || !state.busy,
                onClick = { state.togglePlay(scope, state.digits) },
            )
            OverlayButton("+1 candle", enabled = !state.running && !state.busy) { state.next(scope) }
            OverlayButton("Speed ${state.speed}×") { state.cycleSpeed() }
            if (state.pendingGap) {
                OverlayButton("Continue across gap", accent = true) { state.next(scope, allowOpenPositionGap = true) }
            }
            Spacer(Modifier.weight(1f))
            // The journal action the phone puts on the chart rail — reachable from
            // inside the replay without hunting for the rail underneath.
            OverlayButton("Journal", accent = true) { onSendToJournal() }
            OverlayButton("Exit") { state.exit() }
        }
        // The position toolbar — the web's `Simulated position` chips — and the menu
        // behind it. The panel stays four figures and its own controls; the trade
        // controls live one tap below them.
        ReplayTradeToolbar(state, tradeOpen, onToggle = { tradeOpen = !tradeOpen })
        if (tradeOpen) ReplayTradeMenu(state)
        // No second paragraph under the buttons: "Continue across gap" appearing
        // is the whole signal, and the same sentence sat under the controls in the
        // web panel where it was reported as extra text.
        if (state.message.isNotBlank()) {
            Text(state.message, fontSize = 9.sp, color = palette.muted, maxLines = 2, modifier = Modifier.padding(top = 4.dp))
        }
    }
}

@Composable
private fun OverlayButton(
    label: String,
    enabled: Boolean = true,
    accent: Boolean = false,
    onClick: () -> Unit,
) {
    val palette = Dossier.colors
    val background = when {
        !enabled -> palette.muted.copy(alpha = 0.08f)
        accent -> palette.red.copy(alpha = 0.9f)
        else -> palette.bone.copy(alpha = 0.08f)
    }
    Text(
        label,
        fontFamily = Dossier.fonts.jetbrainsMono,
        fontWeight = FontWeight.Medium,
        fontSize = 10.sp,
        color = if (!enabled) palette.muted.copy(alpha = 0.5f) else if (accent) palette.bg else palette.bone,
        modifier = Modifier
            .clip(Dossier.corner(6.dp))
            .background(background)
            .clickable(enabled = enabled) { onClick() }
            .padding(horizontal = 8.dp, vertical = 5.dp),
    )
}

/**
 * The prompt shown before a replay starts: a start date, a start time and the
 * inclusive end date — the same three fields the web panel and the Bento sheet
 * offer. One calendar month of earlier candles is the context.
 *
 * This replaces the old full-screen backtest dialog. Downloading and deleting
 * live in a small dialog; everything after "Start" happens on the main chart.
 */
@Composable
internal fun ReplayStartDialog(
    state: ChartReplayState,
    onDismiss: () -> Unit,
) {
    val palette = Dossier.colors
    val scope = rememberCoroutineScope()
    var confirmDelete by remember { mutableStateOf(false) }
    var instrumentOpen by remember { mutableStateOf(false) }
    // The provider's first day, and whether the typed start sits before it. A line
    // appears only in that case — the prompt itself stays free of standing notes.
    val seriesStartDay = state.seriesStartMs.takeIf { it > 0L }?.let {
        java.time.Instant.ofEpochMilli(it).atOffset(java.time.ZoneOffset.ofHours(-5)).toLocalDate()
    }
    val chosenStartDay = runCatching { java.time.LocalDate.parse(state.startDate) }.getOrNull()
    val startBeforeSeries = seriesStartDay != null && chosenStartDay != null && chosenStartDay.isBefore(seriesStartDay)
    // Keep the prompt's coroutine scope alive until opening succeeds. Closing it
    // immediately after launch cancels the open and also hides validation errors.
    LaunchedEffect(state.active) { if (state.active) onDismiss() }
    // The same window the bento sheet offers: every day the provider has, with
    // Start fetching whatever the chosen session is still missing. Bounding the
    // fields by the phone's cache trapped a one-year store in that year, so older
    // or newer history could never be picked for download.
    LaunchedEffect(state.symbol, state.firstBarMs, state.lastBarMs) { state.boundArchive() }
    // Same rule as the bento sheet: a prompt may always be dismissed. The download
    // belongs to `ChartReplayState` and keeps going; refusing a dismiss is how the
    // sheet froze the screen behind Material's scrim.
    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .clip(Dossier.corner(14.dp))
                .background(palette.bg)
                .border(1.dp, palette.muted.copy(alpha = 0.3f), Dossier.corner(14.dp))
                .padding(16.dp)
                .heightIn(max = 620.dp)
                // The instrument list is bounded, but a small phone still needs the
                // prompt itself to scroll rather than clip the start button.
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("Historical replay · ${state.instrumentTitle}", color = palette.bone, fontSize = 17.sp)
            // The picker is how a market card reaches the 60+ instruments Dukascopy
            // publishes, including every one TradingView does not quote.
            DossierButton(
                // The feed, the code and the picker in one row: dropping the source
                // paragraph must not drop the name of the feed being replayed.
                text = "Instrument · Dukascopy · ${state.symbol}",
                onClick = { instrumentOpen = !instrumentOpen },
                enabled = !state.downloading && !state.busy && !state.active,
            )
            if (instrumentOpen) {
                ReplayInstrumentList(
                    options = state.instrumentOptions,
                    selected = state.symbol,
                    onPick = { code ->
                        state.chooseInstrument(scope, code)
                        instrumentOpen = false
                    },
                )
            }
            if (!state.marketHasSeries) {
                Text(
                    "This market has no Dukascopy series; the replay opens the instrument above.",
                    color = palette.muted, fontSize = 10.sp,
                )
            }
            // No source or download paragraph here, and none in the Bento sheet: the
            // instrument row already names Dukascopy, every date field already says
            // UTC−5, and the line below already explains the download. Two grey
            // paragraphs pushed the date fields below the fold on a phone.
            Text(
                "One calendar month of earlier candles loads automatically; the replay borrows the " +
                    "main chart and its top timeframe rail. Live alerts are not touched.",
                color = palette.muted, fontSize = 11.sp,
            )
            Text(
                "A download keeps running if you close this prompt — reopen it to watch progress; " +
                    "days already saved stay saved.",
                color = palette.muted, fontSize = 10.sp,
            )
            Text(state.message, color = palette.muted, fontSize = 11.sp)
            if (state.lastBarMs > 0L) {
                val reserved = java.time.Instant.ofEpochMilli(state.lastBarMs)
                    .atOffset(java.time.ZoneOffset.ofHours(-5)).toLocalDate()
                Text(
                    "Data through $reserved (UTC−5) — the backtest can start up to ${reserved.minusDays(1)}; the final day stays on the chart.",
                    color = palette.muted, fontSize = 10.sp,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DossierButton(
                    text = if (state.stopping) "Stopping…" else if (state.downloading) "Stop download" else "Download range",
                    onClick = { state.toggleDownload() },
                    enabled = !state.stopping && (!state.busy || state.downloading),
                )
                DossierButton("Delete history", {
                    if (confirmDelete) {
                        state.deleteHistory(scope); confirmDelete = false
                    } else confirmDelete = true
                }, enabled = state.available && !state.downloading && !state.busy)
            }
            if (confirmDelete) {
                Text("Delete every downloaded ${state.symbol} bar from this phone?", color = palette.bone, fontSize = 11.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DossierButton("Confirm delete", { state.deleteHistory(scope); confirmDelete = false })
                    DossierButton("Cancel", { confirmDelete = false })
                }
            }
            DossierTextField(
                value = state.startDate,
                onValueChange = { state.startDate = it },
                label = "Start date (YYYY-MM-DD)",
                placeholder = ChartReplayState.DEFAULT_START,
            )
            DossierTextField(
                value = state.startTime,
                onValueChange = { state.startTime = it },
                label = "Start time (HH:MM, UTC−5)",
                placeholder = "00:00",
            )
            DossierTextField(
                value = state.endDate,
                onValueChange = { state.endDate = it },
                label = "End date (YYYY-MM-DD, UTC−5, inclusive)",
                placeholder = "Newest complete day",
            )
            if (startBeforeSeries && seriesStartDay != null) {
                Text(
                    "Dukascopy's ${state.symbol} series starts " +
                        "${ChartReplayState.replayDayLabel(seriesStartDay)}; the download begins there.",
                    color = palette.red, fontSize = 10.sp,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DossierButton("Start replay", { state.openWithArchive(scope) },
                    enabled = state.available && !state.downloading && !state.busy)
                DossierButton("Close", onDismiss, enabled = !state.downloading && !state.busy)
            }
            Text(
                "Play and +1 candle reveal one candle of the chart's selected timeframe; Speed reveals more candles per tick. " +
                    "Positions still use every M1 bar, and a stop wins when both levels are hit inside one bar. " +
                    "Downloaded periods are skipped on the next run; the newest month is a snapshot.",
                color = palette.muted, fontSize = 9.sp,
            )
        }
    }
}
