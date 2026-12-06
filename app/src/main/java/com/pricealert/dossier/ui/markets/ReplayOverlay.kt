package com.pricealert.dossier.ui.markets
import com.pricealert.dossier.ui.theme.corner

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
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
 * Compact transport placed in a separate footer BELOW the chart and time axis.
 * Metadata and actions occupy two short rows; details expand in layout space,
 * never over candles or drawing controls.
 * Timeframe selection stays on the chart rail.
 */
@Composable
internal fun ReplayOverlay(
    state: ChartReplayState,
    modifier: Modifier = Modifier,
    onSendToJournal: () -> Unit = {},
) {
    val palette = Dossier.colors
    val scope = rememberCoroutineScope()
    var tradeOpen by remember { mutableStateOf(false) }
    var statusOpen by remember { mutableStateOf(false) }
    Column(modifier.fillMaxWidth().widthIn(max = 900.dp)
        .clip(Dossier.corner(10.dp)).background(palette.bg.copy(alpha = .94f))
        .border(1.dp, palette.red.copy(alpha = .55f), Dossier.corner(10.dp))
        .padding(horizontal = 8.dp, vertical = 5.dp)) {
        if (tradeOpen) {
            Column(Modifier.heightIn(max = 220.dp).verticalScroll(rememberScrollState())) {
                ReplayTradeToolbar(state, true, onToggle = { tradeOpen = false })
                ReplayTradeMenu(state)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("REPLAY · ${state.timeframeLabel} · ${(state.progress * 100).toInt()}%", color = palette.red, fontSize = 9.sp)
            Text(state.lastBar?.let { bar ->
                java.time.Instant.ofEpochMilli(bar.time).atOffset(java.time.ZoneOffset.ofHours(-5))
                    .format(java.time.format.DateTimeFormatter.ofPattern("MM-dd HH:mm")) + " · " + replayPrice(bar.close, state.digits)
            } ?: state.message, modifier = Modifier.weight(1f), maxLines = 1, color = palette.muted, fontSize = 9.sp)
        }
        LinearProgressIndicator(progress = { state.progress }, modifier = Modifier.fillMaxWidth().height(2.dp),
            color = palette.red, trackColor = palette.muted.copy(alpha = .2f))
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
            OverlayButton(if (state.running) "Pause" else "Play", accent = true, enabled = state.running || !state.busy) { state.togglePlay(scope, state.digits) }
            OverlayButton("+1", enabled = !state.running && !state.busy) { state.next(scope) }
            OverlayButton("${state.speed}×") { state.cycleSpeed() }
            if (state.pendingGap) OverlayButton("Continue gap", accent = true) { state.next(scope, allowOpenPositionGap = true) }
            OverlayButton("Trade", accent = tradeOpen) { tradeOpen = !tradeOpen }
            OverlayButton("Journal") { onSendToJournal() }
            OverlayButton("Status") { statusOpen = !statusOpen }
            OverlayButton("Exit") { state.exit() }
        }
        if (statusOpen || state.pendingGap || state.busy) Text(state.message, color = palette.muted, fontSize = 9.sp, maxLines = if (statusOpen) 3 else 1)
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
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (state.downloading) ReplayDownloadRing(state.downloadProgress, palette.accent)
                Text(state.message, color = palette.muted, fontSize = 11.sp, modifier = Modifier.weight(1f))
            }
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

/** Progress is completed days, not bytes or an invented time estimate. */
@Composable
internal fun ReplayDownloadRing(progress: Float?, color: androidx.compose.ui.graphics.Color) {
    Box(Modifier.size(42.dp), contentAlignment = Alignment.Center) {
        if (progress == null) androidx.compose.material3.CircularProgressIndicator(
            modifier = Modifier.fillMaxSize(), color = color, strokeWidth = 2.dp)
        else androidx.compose.material3.CircularProgressIndicator(
            progress = { progress.coerceIn(0f, 1f) }, modifier = Modifier.fillMaxSize(), color = color,
            strokeWidth = 3.dp, trackColor = color.copy(alpha = 0.15f))
        Text(progress?.let { "${(it.coerceIn(0f, 1f) * 100).toInt()}%" } ?: "…",
            fontSize = 9.sp, color = color)
    }
}
