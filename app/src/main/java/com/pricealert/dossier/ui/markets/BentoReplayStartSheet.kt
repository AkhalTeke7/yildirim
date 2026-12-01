package com.pricealert.dossier.ui.markets

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.pricealert.dossier.backtest.ReplayClock
import com.pricealert.dossier.ui.bento.BentoButtonVariant
import com.pricealert.dossier.ui.bento.BentoChip
import com.pricealert.dossier.ui.bento.BentoGlyph
import com.pricealert.dossier.ui.bento.BentoHint
import com.pricealert.dossier.ui.bento.BentoInput
import com.pricealert.dossier.ui.bento.BentoLabel
import com.pricealert.dossier.ui.bento.BentoMono
import com.pricealert.dossier.ui.bento.BentoPillButton
import com.pricealert.dossier.ui.bento.BentoSheet
import com.pricealert.dossier.ui.theme.Dossier
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

private val replayZone = ZoneOffset.ofHours(-5)
private val replayDateLabel = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.US)
private val replayMonthLabel = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.US)

private fun replayDate(milliseconds: Long): LocalDate = Instant.ofEpochMilli(milliseconds).atOffset(replayZone).toLocalDate()

/**
 * Bento's replay prompt; selections are always in Dukascopy's fixed UTC−5 clock.
 *
 * It offers exactly what the web panel offers — **start date**, **start time** and
 * the inclusive **end date** — and automatically includes one calendar month of
 * earlier candles as context ([ReplayClock.LOOKBACK_MONTHS]); there is no months
 * selector on either surface.
 */
@Composable
internal fun BentoReplayStartSheet(state: ChartReplayState, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    val b = Dossier.bento
    var expanded by remember { mutableStateOf("") }
    var helpOpen by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    // The calendar can never offer a day the provider does not have. With an empty
    // archive the floor used to be *nothing*, so a trader could pick 1 Jan 2000 for
    // a series that starts in 2003 and get "Invalid history period 200001" back.
    val storeFloor = state.firstBarMs.takeIf { it > 0L }
        ?.let { replayDate(ReplayClock.earliestStartWithLookback(it, ReplayClock.LOOKBACK_MONTHS)) }
    val seriesFloor = state.seriesStartMs.takeIf { it > 0L }?.let { replayDate(it) }
    val earliest = listOfNotNull(storeFloor, seriesFloor).maxOrNull()
    val latest = state.lastBarMs.takeIf { it > 0L }?.let { replayDate(ReplayClock.maxStartMillis(it)) }
    val hasRange = earliest != null && latest != null && earliest <= latest
    val chosen = runCatching { LocalDate.parse(state.startDate) }.getOrNull()
    val chosenEnd = runCatching { LocalDate.parse(state.endDate) }.getOrNull()
    val endOrdered = chosen != null && chosenEnd != null && chosenEnd >= chosen
    val time = runCatching { LocalTime.parse(state.startTime) }.getOrDefault(LocalTime.MIDNIGHT)
    var hourDraft by remember { mutableStateOf("%02d".format(Locale.US, time.hour)) }
    var minuteDraft by remember { mutableStateOf("%02d".format(Locale.US, time.minute)) }
    val hour = hourDraft.toIntOrNull()
    val minute = minuteDraft.toIntOrNull()
    val validTime = hour != null && hour in 0..23 && minute != null && minute in 0..59

    // Bound both dates to what the archive can serve: the earliest start still
    // carries the context month, the latest is the day before the reserved one.
    LaunchedEffect(earliest, latest) {
        // Seeded even on an empty archive: `boundChoice` falls back to the newest
        // complete day, so the sheet opens on a real date instead of two blanks.
        if (earliest != null && (latest == null || earliest <= latest)) state.boundChoice()
    }
    // The end date can never sit before the chosen start.
    LaunchedEffect(chosen) {
        val end = runCatching { LocalDate.parse(state.endDate) }.getOrNull()
        if (chosen != null && (end == null || end < chosen) && (latest == null || chosen <= latest)) {
            state.endDate = chosen.toString()
        }
    }
    // Do not dispose the scope while state.open is still loading: on success the
    // chart takes over; on failure the message remains visible in this sheet.
    LaunchedEffect(state.active) { if (state.active) onDismiss() }

    // Dismissal is never refused. A modal sheet that is asked to close and does
    // not leaves Material's scrim over a sheet it has already animated away: the
    // screen looks alive and eats every tap. The download runs on the state's own
    // scope (see `ChartReplayState.workScope`), so closing costs nothing.
    BentoSheet("Historical replay", state.instrumentTitle, onDismiss) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            BentoMono("DUKASCOPY M1 · UTC−5", color = b.inkDim)
            Box(
                Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(b.surface2)
                    .border(1.dp, b.hairline, CircleShape)
                    .clickable(role = Role.Button) { helpOpen = !helpOpen }
                    .semantics { contentDescription = "Replay guide" },
                contentAlignment = Alignment.Center,
            ) {
                Text("?", fontFamily = Dossier.fonts.spaceGrotesk, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = b.accent)
            }
        }
        // The picker is how a market card reaches the 60+ instruments Dukascopy
        // publishes, including every one TradingView does not quote.
        ReplayChoice("Instrument · Dukascopy", state.instrumentTitle, "markets") {
            expanded = if (expanded == "instrument") "" else "instrument"
        }
        if (expanded == "instrument") {
            Dialog(onDismissRequest = { expanded = "" }) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(26.dp))
                        .background(b.surface)
                        .border(1.dp, b.hairline, RoundedCornerShape(26.dp))
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Column {
                            BentoMono("DUKASCOPY CATALOGUE", color = b.inkDim)
                            Text("Select instrument", fontFamily = Dossier.fonts.spaceGrotesk, fontWeight = FontWeight.Bold, fontSize = 18.sp, color = b.ink)
                        }
                        BentoChip("×", sm = true, onClick = { expanded = "" })
                    }
                    ReplayInstrumentList(
                        options = state.instrumentOptions,
                        selected = state.symbol,
                        onPick = { code ->
                            state.chooseInstrument(scope, code)
                            expanded = ""
                        },
                    )
                }
            }
        }
        if (helpOpen) {
            Dialog(onDismissRequest = { helpOpen = false }) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(26.dp))
                        .background(b.surface)
                        .border(1.dp, b.hairline, RoundedCornerShape(26.dp))
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        BentoMono("REPLAY GUIDE · UTC−5", color = b.accent)
                        BentoChip("×", sm = true, onClick = { helpOpen = false })
                    }
                    if (!state.marketHasSeries) {
                        BentoHint("This market has no Dukascopy series; the replay opens the instrument above.")
                    }
                    if (state.differentFeed) {
                        BentoHint("This index CFD is from a different provider than the live chart; quotes and contract details differ.")
                    }
                    BentoHint(state.message)
                    if (latest != null) {
                        val from = earliest?.takeIf { it <= latest }?.format(replayDateLabel)
                        BentoHint(
                            if (from == null) "Not enough history for one month of context. Download more history."
                            else "Data through ${latest.format(replayDateLabel)} (UTC−5) — pick a start between " +
                                "$from and ${latest.format(replayDateLabel)}. The final day stays on the chart.",
                        )
                    }
                    BentoHint("A download keeps running if you close this sheet — reopen it to watch progress; days already saved stay saved. The newest downloaded day stays on the live chart.")
                }
            }
        }
        ReplayDateChoice(
            "Start date · UTC−5", chosen, earliest, latest,
            key = "date", expanded = expanded, onExpand = { expanded = it },
        ) { state.startDate = it.toString(); expanded = "" }
        ReplayChoice("Start time · UTC−5", "${state.startTime} · UTC−5", "clock") {
            expanded = if (expanded == "time") "" else "time"
        }
        if (expanded == "time") {
            Dialog(onDismissRequest = { expanded = "" }) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(26.dp))
                        .background(b.surface)
                        .border(1.dp, b.hairline, RoundedCornerShape(26.dp))
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Column {
                            BentoMono("DUKASCOPY · UTC−5", color = b.inkDim)
                            Text("Start time", fontFamily = Dossier.fonts.spaceGrotesk, fontWeight = FontWeight.Bold, fontSize = 18.sp, color = b.ink)
                        }
                        BentoChip("×", sm = true, onClick = { expanded = "" })
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        BentoInput(hourDraft, { hourDraft = it.filter(Char::isDigit).take(2) }, "Hour · 00–23",
                            Modifier.weight(1f), keyboardType = KeyboardType.Number, compact = true, error = hourDraft.isNotEmpty() && (hour == null || hour !in 0..23))
                        BentoInput(minuteDraft, { minuteDraft = it.filter(Char::isDigit).take(2) }, "Minute · 00–59",
                            Modifier.weight(1f), keyboardType = KeyboardType.Number, compact = true, error = minuteDraft.isNotEmpty() && (minute == null || minute !in 0..59))
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        listOf(0, 15, 30, 45).forEach { value ->
                            BentoChip(":%02d".format(Locale.US, value), sm = true, onClick = { minuteDraft = "%02d".format(Locale.US, value) })
                        }
                    }
                    BentoPillButton("Set time", {
                        state.startTime = "%02d:%02d".format(Locale.US, hour, minute)
                        expanded = ""
                    }, Modifier.fillMaxWidth(), BentoButtonVariant.ACTION, enabled = validTime)
                }
            }
        }
        ReplayDateChoice(
            "End date · UTC−5", chosenEnd, earliest, latest,
            key = "end", expanded = expanded, onExpand = { expanded = it },
        ) { state.endDate = it.toString(); expanded = "" }
        if (state.downloading) {
            BentoHint(state.message)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            BentoPillButton(
                if (state.stopping) "Stopping…" else if (state.downloading) "Stop download" else "Download range",
                { state.toggleDownload() }, Modifier.weight(1f), BentoButtonVariant.GHOST, "download",
                enabled = !state.stopping && (!state.busy || state.downloading),
            )
            BentoPillButton("Open replay", { state.open(scope) }, Modifier.weight(1f), BentoButtonVariant.ACTION, "play",
                enabled = state.available && hasRange && endOrdered && validTime && !state.downloading && !state.busy && expanded != "time")
        }
        if (state.available && !confirmDelete) {
            BentoPillButton("Delete history", { confirmDelete = true }, Modifier.fillMaxWidth(), BentoButtonVariant.QUIET,
                enabled = !state.downloading && !state.busy)
        }
        if (confirmDelete) {
            BentoHint("Delete every downloaded ${state.symbol} bar from this phone?")
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BentoPillButton("Cancel", { confirmDelete = false }, Modifier.weight(1f), BentoButtonVariant.GHOST,
                    enabled = !state.busy)
                BentoPillButton("Delete", { state.deleteHistory(scope); confirmDelete = false }, Modifier.weight(1f), BentoButtonVariant.ROSE,
                    enabled = !state.busy && !state.downloading)
            }
        }
    }
}

/**
 * One date field and its calendar, shared by the start and the end picker: the
 * same three-field layout the web prompt uses. The month shown while browsing is
 * local state, so a pick is committed only when the user taps a day.
 */
@Composable
private fun ReplayDateChoice(
    label: String,
    value: LocalDate?,
    earliest: LocalDate?,
    latest: LocalDate?,
    key: String,
    expanded: String,
    onExpand: (String) -> Unit,
    onPick: (LocalDate) -> Unit,
) {
    ReplayChoice(label, value?.format(replayDateLabel) ?: "Choose a date", "calendar") {
        onExpand(if (expanded == key) "" else key)
    }
    if (expanded != key) return
    val b = Dossier.bento
    var month by remember(value) { mutableStateOf(YearMonth.from(value ?: earliest ?: LocalDate.of(2020, 1, 1))) }
    var yearDraft by remember(month.year) { mutableStateOf(month.year.toString()) }
    Dialog(onDismissRequest = { onExpand("") }) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(26.dp))
                .background(b.surface)
                .border(1.dp, b.hairline, RoundedCornerShape(26.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Column {
                    BentoMono("DUKASCOPY · UTC−5", color = b.inkDim)
                    Text(label.substringBefore(" ·"), fontFamily = Dossier.fonts.spaceGrotesk, fontWeight = FontWeight.Bold, fontSize = 18.sp, color = b.ink)
                }
                BentoChip("×", sm = true, onClick = { onExpand("") })
            }
            ReplayCalendar(
                month = month, selectedDate = value, earliest = earliest, latest = latest,
                yearDraft = yearDraft,
                onYear = { input ->
                    yearDraft = input.filter(Char::isDigit).take(4)
                    val year = yearDraft.toIntOrNull()
                    if (yearDraft.length == 4 && year != null && year in 1900..9999) {
                        val requested = YearMonth.of(year, month.monthValue)
                        val minMonth = earliest?.let(YearMonth::from)
                        val maxMonth = latest?.let(YearMonth::from)
                        month = when {
                            minMonth != null && maxMonth != null && minMonth > maxMonth -> requested
                            minMonth != null && requested < minMonth -> minMonth
                            maxMonth != null && requested > maxMonth -> maxMonth
                            else -> requested
                        }
                    }
                },
                onMonth = { month = it },
                onDate = onPick,
            )
        }
    }
}

@Composable
private fun ReplayChoice(label: String, value: String, glyph: String, onClick: () -> Unit) {
    val b = Dossier.bento
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(b.surface)
            .border(1.dp, b.hairline, RoundedCornerShape(24.dp)).clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        BentoGlyph(glyph, size = 34.dp, tint = b.ink)
        Column(Modifier.weight(1f)) {
            BentoLabel(label)
            Text(value, fontFamily = Dossier.fonts.spaceGrotesk, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = b.ink)
        }
        BentoGlyph("chevronDown", size = 18.dp, tint = b.inkDim, decorated = false)
    }
}

@Composable
private fun ReplayCalendar(
    month: YearMonth,
    selectedDate: LocalDate?,
    earliest: LocalDate?,
    latest: LocalDate?,
    yearDraft: String,
    onYear: (String) -> Unit,
    onMonth: (YearMonth) -> Unit,
    onDate: (LocalDate) -> Unit,
) {
    val b = Dossier.bento
    val minMonth = earliest?.let(YearMonth::from)
    val maxMonth = latest?.let(YearMonth::from)
    val rangeValid = minMonth == null || maxMonth == null || minMonth <= maxMonth
    val previous = month.minusMonths(1)
    val next = month.plusMonths(1)
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(b.surface).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            ReplayMonthArrow("Previous month", "‹", rangeValid && (minMonth == null || previous >= minMonth)) { onMonth(previous) }
            Text(month.format(replayMonthLabel), Modifier.weight(1f), fontFamily = Dossier.fonts.spaceGrotesk,
                fontWeight = FontWeight.Bold, fontSize = 16.sp, textAlign = TextAlign.Center, color = b.ink)
            ReplayMonthArrow("Next month", "›", rangeValid && (maxMonth == null || next <= maxMonth)) { onMonth(next) }
        }
        BentoInput(yearDraft, onYear, "Jump to year", keyboardType = KeyboardType.Number, compact = true)
        Row(Modifier.fillMaxWidth()) {
            listOf("S", "M", "T", "W", "T", "F", "S").forEach { day ->
                Text(day, Modifier.weight(1f), textAlign = TextAlign.Center, fontSize = 11.sp, color = b.inkDim)
            }
        }
        val leading = month.atDay(1).dayOfWeek.value % 7
        val days: List<LocalDate?> = List(leading) { null } + (1..month.lengthOfMonth()).map { month.atDay(it) }
        days.chunked(7).forEach { week ->
            Row(Modifier.fillMaxWidth()) {
                repeat(7) { index ->
                    val day = week.getOrNull(index)
                    val allowed = day != null && (earliest == null || day >= earliest) && (latest == null || day <= latest)
                    val isSelected = day != null && day == selectedDate
                    Box(
                        Modifier.weight(1f).aspectRatio(1f).padding(2.dp).clip(CircleShape)
                            .background(if (isSelected) b.accent else Color.Transparent)
                            .then(if (day == null) Modifier else Modifier
                                .clickable(enabled = allowed, role = Role.Button) { onDate(day) }
                                .semantics { contentDescription = day.toString(); selected = isSelected }),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (day != null) Text(day.dayOfMonth.toString(), fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                            color = if (isSelected) b.onAccent else if (allowed) b.ink else b.inkDim.copy(alpha = 0.4f))
                    }
                }
            }
        }
        BentoLabel("Dukascopy · fixed UTC−5")
    }
}

@Composable
private fun ReplayMonthArrow(label: String, glyph: String, enabled: Boolean, onClick: () -> Unit) {
    val b = Dossier.bento
    Box(
        Modifier.size(40.dp).clip(CircleShape).background(b.page)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Text(glyph, fontSize = 23.sp, color = if (enabled) b.ink else b.inkDim.copy(alpha = 0.4f))
    }
}
