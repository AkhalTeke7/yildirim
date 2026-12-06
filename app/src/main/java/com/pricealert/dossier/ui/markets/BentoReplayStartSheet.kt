package com.pricealert.dossier.ui.markets

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.pricealert.dossier.backtest.DukascopyProtocol
import com.pricealert.dossier.ui.bento.BentoBadgeShape
import com.pricealert.dossier.ui.bento.BentoButtonVariant
import com.pricealert.dossier.ui.bento.BentoChip
import com.pricealert.dossier.ui.bento.BentoFlowerMark
import com.pricealert.dossier.ui.bento.BentoGlyph
import com.pricealert.dossier.ui.bento.BentoHint
import com.pricealert.dossier.ui.bento.BentoInput
import com.pricealert.dossier.ui.bento.BentoLabel
import com.pricealert.dossier.ui.bento.BentoMono
import com.pricealert.dossier.ui.bento.BentoPillButton
import com.pricealert.dossier.ui.bento.BentoSheet
import com.pricealert.dossier.ui.bento.BentoTickMark
import com.pricealert.dossier.ui.theme.Dossier
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.Month
import java.time.YearMonth
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle as JavaTextStyle
import java.util.Locale

private val replayZone = ZoneOffset.ofHours(-5)
private val replayDateLabel = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.US)
private val replayWeekdays = listOf("Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat")
private val replayMonthNames = Month.values().map { it.getDisplayName(JavaTextStyle.FULL, Locale.US) }

private fun replayDate(milliseconds: Long): LocalDate = Instant.ofEpochMilli(milliseconds).atOffset(replayZone).toLocalDate()

/** The four filters the dashboard's picker offers, in its order. */
private enum class ReplayInstrumentFilter(val label: String) {
    ALL("All"), SAVED("Saved"), LIVE("Live + Replay"), REPLAY("Replay only")
}

/**
 * Bento's replay prompt; selections are always in Dukascopy's fixed UTC−5 clock.
 *
 * It offers exactly what the web panel offers — the instrument, **start date**,
 * **start time** and the inclusive **end date** — and automatically includes one
 * calendar month of earlier candles as context. The calendar spans the provider's
 * whole archive rather than the phone's cache, so Open replay fetches whatever the
 * chosen range is still missing before it opens: the same promise the dashboard's
 * prompt makes.
 */
@Composable
internal fun BentoReplayStartSheet(state: ChartReplayState, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    val b = Dossier.bento
    var expanded by remember { mutableStateOf("") }
    var helpOpen by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    // The calendar can never offer a day the provider does not have, and it is not
    // limited to what is already stored: this sheet is an archive downloader as much
    // as a replay picker, so a one-year cache must not trap the choice in that year.
    val earliest = state.seriesStartMs.takeIf { it > 0L }?.let { replayDate(it) }
        ?: state.firstBarMs.takeIf { it > 0L }?.let { replayDate(it) }
        ?: LocalDate.of(2000, 1, 1)
    val latest = DukascopyProtocol.lastCompleteDay()
    val hasRange = earliest <= latest
    val chosen = runCatching { LocalDate.parse(state.startDate) }.getOrNull()
    val chosenEnd = runCatching { LocalDate.parse(state.endDate) }.getOrNull()
    val endOrdered = chosen != null && chosenEnd != null && chosenEnd >= chosen
    val time = runCatching { LocalTime.parse(state.startTime) }.getOrDefault(LocalTime.MIDNIGHT)
    var hourDraft by remember { mutableStateOf("%02d".format(Locale.US, time.hour)) }
    var minuteDraft by remember { mutableStateOf("%02d".format(Locale.US, time.minute)) }
    val hour = hourDraft.toIntOrNull()
    val minute = minuteDraft.toIntOrNull()
    val validTime = hour != null && hour in 0..23 && minute != null && minute in 0..59
    val current = state.instrumentOptions.firstOrNull { it.code == state.symbol }

    // Bound both dates to the archive's lifetime, seeded even on an empty archive so
    // the sheet opens on a real date instead of two blanks.
    LaunchedEffect(state.symbol, state.firstBarMs, state.lastBarMs) { state.boundArchive() }
    // The end date can never sit before the chosen start.
    LaunchedEffect(chosen) {
        val end = runCatching { LocalDate.parse(state.endDate) }.getOrNull()
        if (chosen != null && (end == null || end < chosen) && chosen <= latest) {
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
        ReplayInstrumentTrigger(
            option = current,
            title = state.instrumentTitle,
            code = state.symbol,
            available = state.available,
            enabled = !state.downloading && !state.busy,
            onClick = { expanded = if (expanded == "instrument") "" else "instrument" },
        )
        if (expanded == "instrument") {
            BentoReplayInstrumentModal(
                options = state.instrumentOptions,
                selected = state.symbol,
                onPick = { code ->
                    state.chooseInstrument(scope, code)
                    expanded = ""
                },
                onDismiss = { expanded = "" },
            )
        }
        if (helpOpen) {
            Dialog(onDismissRequest = { helpOpen = false }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
                ReplayModalPanel(Modifier.widthIn(max = 460.dp)) {
                    ReplayModalHead("REPLAY GUIDE · UTC−5", "Replay guide") { helpOpen = false }
                    if (!state.marketHasSeries) {
                        BentoHint("This market has no Dukascopy series; the replay opens the instrument above.")
                    }
                    if (state.differentFeed) {
                        BentoHint("This index CFD is from a different provider than the live chart; quotes and contract details differ.")
                    }
                    BentoHint(state.message)
                    BentoHint(
                        "Dukascopy dates $earliest–$latest (UTC−5). Saved history through " +
                            (state.lastBarMs.takeIf { it > 0L }?.let { replayDate(it) } ?: "none") +
                            "; download any missing range before opening replay.",
                    )
                    BentoHint("A download keeps running if you close this sheet — reopen it to watch progress; days already saved stay saved. The newest downloaded day stays on the live chart.")
                }
            }
        }
        ReplayDateChoice(
            "Start date · UTC−5", "Start date", chosen, earliest, latest,
            key = "date", expanded = expanded, onExpand = { expanded = it },
        ) { state.startDate = it.toString(); expanded = "" }
        ReplayPickerField("Start time · UTC−5", "${state.startTime} · UTC−5", "clock") {
            expanded = if (expanded == "time") "" else "time"
        }
        if (expanded == "time") {
            Dialog(onDismissRequest = { expanded = "" }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
                ReplayModalPanel(Modifier.widthIn(max = 400.dp)) {
                    ReplayModalHead("DUKASCOPY · UTC−5", "Start time") { expanded = "" }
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
            "End date · UTC−5", "End date", chosenEnd, earliest, latest,
            key = "end", expanded = expanded, onExpand = { expanded = it },
        ) { state.endDate = it.toString(); expanded = "" }
        if (state.downloading) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(b.surface2)
                    .border(1.dp, b.hairline, RoundedCornerShape(14.dp))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ReplayDownloadRing(state.downloadProgress, b.accent)
                Spacer(Modifier.size(10.dp))
                Column(Modifier.weight(1f)) { BentoMono(state.message, color = b.accent) }
            }
        }
        // Two full-width tiles, stacked: at a phone's width the dashboard's own
        // `.b-replay-actions` is one column, and a half-width pill clipped
        // "Download range" to "Downloa…".
        ReplayActionButton(
            text = if (state.stopping) "Stopping…" else if (state.downloading) "Stop download" else "Download range",
            glyph = "download",
            filled = false,
            enabled = !state.stopping && (!state.busy || state.downloading),
            onClick = { state.toggleDownload() },
        )
        // The dashboard's rule (`openButton.disabled = !available || …`): Open waits
        // for at least one stored day, and fetches whatever else the chosen range
        // still needs. A fresh instrument is Download range first, then Open.
        ReplayActionButton(
            text = "Open replay",
            glyph = "play",
            filled = true,
            enabled = state.available && hasRange && endOrdered && validTime &&
                !state.downloading && !state.busy && expanded != "time",
            onClick = { state.openWithArchive(scope) },
        )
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
 * The instrument row: the dashboard's `b-replay-instrument__trigger` — a letter
 * mark, the archive it comes from, the name, the code, and what is stored.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReplayInstrumentTrigger(
    option: ReplayInstrumentOption?,
    title: String,
    code: String,
    available: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val b = Dossier.bento
    val shape = RoundedCornerShape(24.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 76.dp)
            .clip(shape)
            .background(b.surface2)
            .border(1.dp, b.hairlineStrong, shape)
            .alpha(if (enabled) 1f else 0.45f)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = "Instrument · Dukascopy · $title" }
            .padding(start = 12.dp, end = 16.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        BentoFlowerMark(
            size = 46.dp,
            color = b.violet,
            glyph = replayInstrumentLetter(option?.label.orEmpty(), code),
            glyphColor = b.onViolet,
            shape = BentoBadgeShape.SQUIRCLE,
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                "DUKASCOPY M1 ARCHIVE",
                fontFamily = Dossier.fonts.jetbrainsMono,
                fontWeight = FontWeight.SemiBold,
                fontSize = 9.sp,
                letterSpacing = 1.6.sp,
                color = b.inkDim,
                maxLines = 1,
            )
            Text(
                title,
                fontFamily = Dossier.fonts.spaceGrotesk,
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp,
                color = b.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(code, fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 11.sp, color = b.inkSoft, maxLines = 1)
                val live = option?.let { !it.replayOnly }
                ReplayInstrumentTag(
                    text = when (live) {
                        null -> "DUKASCOPY"
                        true -> "LIVE + REPLAY"
                        false -> "REPLAY ONLY"
                    },
                    background = if (live == true) b.violet.copy(alpha = 0.22f) else b.ghost,
                    ink = if (live == true) b.ink else b.inkSoft,
                    border = if (live == true) b.violet.copy(alpha = 0.45f) else b.hairline,
                )
                val saved = option?.available ?: available
                ReplayInstrumentTag(
                    text = if (saved) "SAVED" else "NO BARS YET",
                    background = if (saved) b.accent.copy(alpha = 0.18f) else b.ghost,
                    ink = if (saved) b.accent else b.inkSoft,
                    border = if (saved) b.accent.copy(alpha = 0.42f) else b.hairline,
                )
            }
        }
        BentoGlyph("chevronDown", size = 28.dp, tint = b.inkDim, decorated = false)
    }
}

/**
 * The instrument picker: the dashboard's `b-replay-instrument-modal` — a search
 * field, the four filters and the shared list in its Bento skin.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BentoReplayInstrumentModal(
    options: List<ReplayInstrumentOption>,
    selected: String,
    onPick: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf(ReplayInstrumentFilter.ALL) }
    val needle = query.trim().lowercase(Locale.US)
    val rows = options.filter { option ->
        when (filter) {
            ReplayInstrumentFilter.SAVED -> option.available
            ReplayInstrumentFilter.LIVE -> !option.replayOnly
            ReplayInstrumentFilter.REPLAY -> option.replayOnly
            ReplayInstrumentFilter.ALL -> true
        } && (needle.isEmpty() || "${option.label} ${option.code}".lowercase(Locale.US).contains(needle))
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        ReplayModalPanel(Modifier.widthIn(max = 460.dp)) {
            ReplayModalHead("DUKASCOPY CATALOGUE", "Select instrument", closeLabel = "Close instrument picker", onClose = onDismiss)
            ReplayInstrumentSearch(query) { query = it }
            FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                ReplayInstrumentFilter.entries.forEach { entry ->
                    BentoChip(entry.label, sm = true, active = filter == entry, onClick = { filter = entry })
                }
            }
            ReplayInstrumentList(
                options = rows,
                selected = selected,
                onPick = onPick,
                maxHeight = 360.dp,
                style = ReplayInstrumentListStyle.BENTO,
                rowShape = RoundedCornerShape(20.dp),
                emptyLabel = if (options.isEmpty()) "Loading instruments…" else "No matching instruments.",
            )
        }
    }
}

/** `b-replay-instrument-modal__search`: a 14 pt field with a search badge. */
@Composable
private fun ReplayInstrumentSearch(value: String, onValueChange: (String) -> Unit) {
    val b = Dossier.bento
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(18.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(b.surface2)
            .border(1.dp, if (focused) b.accent else b.hairlineStrong, shape)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        BentoGlyph("search", size = 21.dp, tint = b.ink)
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) {
                Text(
                    "Search instrument or code (e.g. Gold, XAUUSD, EURUSD)…",
                    fontFamily = Dossier.fonts.inter,
                    fontSize = 14.sp,
                    color = b.inkDim,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                interactionSource = interaction,
                textStyle = TextStyle(fontFamily = Dossier.fonts.inter, fontSize = 14.sp, color = b.ink),
                cursorBrush = SolidColor(b.accent),
            )
        }
    }
}

/** `b-replay-picker__dialog`: a 26 dp panel on a blurred scrim, 16 dp inset. */
@Composable
private fun ReplayModalPanel(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val b = Dossier.bento
    Column(
        modifier
            .fillMaxWidth()
            .padding(16.dp)
            .clip(RoundedCornerShape(26.dp))
            .background(b.surface)
            .border(1.dp, b.hairlineStrong, RoundedCornerShape(26.dp))
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        content()
    }
}

/** `b-replay-picker__modal-head`: the kicker, the title and the close button. */
@Composable
private fun ReplayModalHead(kicker: String, title: String, closeLabel: String = "Close picker", onClose: () -> Unit) {
    val b = Dossier.bento
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                BentoMono(kicker, color = b.inkDim)
                Text(title, fontFamily = Dossier.fonts.spaceGrotesk, fontWeight = FontWeight.Bold, fontSize = 19.sp, color = b.ink)
            }
            ReplayModalClose(onClose, closeLabel)
        }
        Spacer(Modifier.height(6.dp))
        Spacer(Modifier.fillMaxWidth().height(1.dp).background(b.hairline))
    }
}

/**
 * `b-replay-picker__modal-close`: the dashboard's 36 px rounded square with a pure
 * stroke X. A chip's "×" is not a close control — it sat on the dialog's edge and
 * was clipped by it.
 */
@Composable
private fun ReplayModalClose(onClick: () -> Unit, label: String = "Close picker") {
    val b = Dossier.bento
    Box(
        Modifier
            .size(36.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(b.surface2)
            .border(1.dp, b.hairline, RoundedCornerShape(12.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        BentoGlyph("close", size = 20.dp, tint = b.ink, decorated = false, plain = true)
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
    title: String,
    value: LocalDate?,
    earliest: LocalDate,
    latest: LocalDate,
    key: String,
    expanded: String,
    onExpand: (String) -> Unit,
    onPick: (LocalDate) -> Unit,
) {
    ReplayPickerField(label, value?.format(replayDateLabel) ?: "Choose a date", "calendar") {
        onExpand(if (expanded == key) "" else key)
    }
    if (expanded != key) return
    // The calendar opens on the month of the chosen day, every time it opens.
    var month by remember(value, expanded == key) { mutableStateOf(YearMonth.from(value ?: latest)) }
    Dialog(onDismissRequest = { onExpand("") }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        ReplayModalPanel(Modifier.widthIn(max = 400.dp)) {
            ReplayModalHead("DUKASCOPY · UTC−5", title) { onExpand("") }
            ReplayCalendar(
                month = month,
                selectedDate = value,
                earliest = earliest,
                latest = latest,
                onMonth = { month = it },
                onDate = { onPick(it) },
            )
        }
    }
}

/** `b-replay-picker__field`: a 72 dp tile with a badge, the label and the value. */
@Composable
private fun ReplayPickerField(label: String, value: String, glyph: String, onClick: () -> Unit) {
    val b = Dossier.bento
    val shape = RoundedCornerShape(22.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 72.dp)
            .clip(shape)
            .background(b.surface2)
            .border(1.dp, b.hairline, shape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(start = 12.dp, end = 14.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        BentoGlyph(glyph, size = 28.dp, tint = b.ink)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            BentoLabel(label)
            Text(
                value,
                fontFamily = Dossier.fonts.spaceGrotesk,
                fontWeight = FontWeight.Bold,
                fontSize = 16.sp,
                color = b.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        BentoGlyph("chevronDown", size = 28.dp, tint = b.inkDim, decorated = false)
    }
}

/** `b-replay-btn`: a 60 dp tile, left-aligned, with a 38 dp icon badge. */
@Composable
private fun ReplayActionButton(
    text: String,
    glyph: String,
    filled: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val b = Dossier.bento
    val shape = RoundedCornerShape(22.dp)
    val ink = if (filled) b.onAccent else b.ink
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 60.dp)
            .clip(shape)
            .background(if (filled) b.accent else b.surface2)
            .border(1.dp, if (filled) Color.Transparent else b.hairlineStrong, shape)
            .alpha(if (enabled) 1f else 0.45f)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(start = 12.dp, end = 18.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        BentoGlyph(
            glyph,
            size = 28.dp,
            tint = ink,
            flower = if (filled) b.onAccent.copy(alpha = 0.16f) else null,
            flowerInk = if (filled) b.onAccent else null,
        )
        Text(
            text,
            fontFamily = Dossier.fonts.spaceGrotesk,
            fontWeight = FontWeight.Bold,
            fontSize = 15.sp,
            color = ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * `b-replay-calendar`: month and year selects between two arrows, the weekday row
 * and the day grid. A day outside the archive's lifetime is dimmed, never hidden.
 */
@Composable
private fun ReplayCalendar(
    month: YearMonth,
    selectedDate: LocalDate?,
    earliest: LocalDate,
    latest: LocalDate,
    onMonth: (YearMonth) -> Unit,
    onDate: (LocalDate) -> Unit,
) {
    val b = Dossier.bento
    val minMonth = YearMonth.from(earliest)
    val maxMonth = YearMonth.from(latest)
    val previous = month.minusMonths(1)
    val next = month.plusMonths(1)
    // The year list always holds the chosen year, and every year the archive spans.
    val lowerYear = minOf(month.year, earliest.year)
    val upperYear = maxOf(month.year, latest.year)
    val years = (lowerYear..upperYear.coerceAtMost(lowerYear + 500)).map { it.toString() }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            ReplayCalendarArrow("Previous month", "chevronLeft", previous >= minMonth) { onMonth(previous) }
            ReplayPickerSelect(
                label = "Month",
                value = month.month.getDisplayName(JavaTextStyle.FULL, Locale.US),
                options = replayMonthNames,
                onSelect = { name -> onMonth(YearMonth.of(month.year, Month.valueOf(name.uppercase(Locale.US)))) },
                modifier = Modifier.weight(1f),
            )
            ReplayPickerSelect(
                label = "Year",
                value = month.year.toString(),
                options = years,
                onSelect = { year -> onMonth(YearMonth.of(year.toInt(), month.monthValue)) },
                modifier = Modifier.weight(1f),
            )
            ReplayCalendarArrow("Next month", "chevronRight", next <= maxMonth) { onMonth(next) }
        }
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                replayWeekdays.forEach { day ->
                    Text(
                        day,
                        Modifier.weight(1f).padding(vertical = 6.dp),
                        textAlign = TextAlign.Center,
                        fontFamily = Dossier.fonts.jetbrainsMono,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 10.sp,
                        color = b.inkDim,
                    )
                }
            }
            val leading = month.atDay(1).dayOfWeek.value % 7
            val days: List<LocalDate?> = List(leading) { null } + (1..month.lengthOfMonth()).map { month.atDay(it) }
            days.chunked(7).forEach { week ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    repeat(7) { index ->
                        val day = week.getOrNull(index)
                        if (day == null) {
                            Spacer(Modifier.weight(1f).heightIn(min = 36.dp))
                        } else {
                            val allowed = day >= earliest && day <= latest
                            val isSelected = day == selectedDate
                            Box(
                                Modifier
                                    .weight(1f)
                                    .heightIn(min = 36.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (isSelected) b.accent else Color.Transparent)
                                    .alpha(if (allowed) 1f else 0.25f)
                                    .clickable(enabled = allowed, role = Role.Button) { onDate(day) }
                                    .semantics { contentDescription = day.toString(); selected = isSelected },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    day.dayOfMonth.toString(),
                                    fontFamily = Dossier.fonts.inter,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 13.sp,
                                    color = if (isSelected) b.onAccent else b.ink,
                                )
                            }
                        }
                    }
                }
            }
        }
        BentoMono("DUKASCOPY · FIXED UTC−5", color = b.inkDim)
    }
}

@Composable
private fun ReplayCalendarArrow(label: String, glyph: String, enabled: Boolean, onClick: () -> Unit) {
    val b = Dossier.bento
    Box(
        Modifier
            .size(36.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(b.ghost)
            .alpha(if (enabled) 1f else 0.25f)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        BentoGlyph(glyph, size = 18.dp, tint = b.ink, decorated = false, plain = true)
    }
}

/** `b-replay-calendar__head .b-field`: the compact month and year selects. */
@Composable
private fun ReplayPickerSelect(
    label: String,
    value: String,
    options: List<String>,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val b = Dossier.bento
    var open by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(16.dp)
    Box(modifier) {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .clip(shape)
                .background(if (open) b.fieldFocus else b.field)
                .border(1.dp, if (open) b.accent else b.hairline, shape)
                .clickable(role = Role.Button) { open = true }
                .padding(7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            BentoGlyph("calendar", size = 16.dp, tint = b.ink)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(
                    label.uppercase(Locale.US),
                    fontFamily = Dossier.fonts.jetbrainsMono,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 8.sp,
                    letterSpacing = 0.5.sp,
                    color = b.inkDim,
                    maxLines = 1,
                )
                Text(
                    value,
                    fontFamily = Dossier.fonts.spaceGrotesk,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    color = b.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            BentoGlyph("chevronDown", size = 16.dp, tint = b.inkDim, decorated = false)
        }
        DropdownMenu(
            expanded = open,
            onDismissRequest = { open = false },
            modifier = Modifier.background(b.surface),
        ) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(option, color = b.ink, fontFamily = Dossier.fonts.inter) },
                    trailingIcon = if (option == value) ({ BentoTickMark(size = 24.dp) }) else null,
                    onClick = {
                        open = false
                        onSelect(option)
                    },
                )
            }
        }
    }
}
