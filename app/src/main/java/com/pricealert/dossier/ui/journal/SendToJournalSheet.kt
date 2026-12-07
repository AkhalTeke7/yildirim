package com.pricealert.dossier.ui.journal
import com.pricealert.dossier.ui.theme.corner

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import com.pricealert.dossier.data.TRACKED_PAIRS
import com.pricealert.dossier.data.journal.DEFAULT_JOURNAL_STRATEGIES
import com.pricealert.dossier.data.journal.JournalRepository
import com.pricealert.dossier.data.local.Candle
import com.pricealert.dossier.data.db.JournalFolderEntity
import com.pricealert.dossier.journal.JournalChartStyle
import com.pricealert.dossier.journal.hasLevels
import com.pricealert.dossier.journal.isPositionTool
import com.pricealert.dossier.journal.JournalPositionGroup
import com.pricealert.dossier.journal.journalPositionGroup
import com.pricealert.dossier.journal.tradePlan
import com.pricealert.dossier.ui.markets.ChartDrawing
import com.pricealert.dossier.ui.markets.PositionOutcome
import com.pricealert.dossier.ui.markets.positionBarIntervalMs
import com.pricealert.dossier.ui.markets.positionTrace
import com.pricealert.dossier.ui.components.DossierButton
import com.pricealert.dossier.ui.components.MonoLabel
import com.pricealert.dossier.ui.components.LineIcon
import com.pricealert.dossier.ui.components.ButtonVariant
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import com.pricealert.dossier.ui.bento.BentoButtonVariant
import com.pricealert.dossier.ui.bento.BentoGlyph
import com.pricealert.dossier.ui.bento.BentoPillButton
import com.pricealert.dossier.ui.bento.BentoTone
import com.pricealert.dossier.ui.bento.bentoToneInk
import com.pricealert.dossier.ui.bento.bentoToneSurface
import com.pricealert.dossier.ui.components.clipboardImageUri
import com.pricealert.dossier.ui.theme.Dossier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

/** One selectable "ALSO CAPTURE" timeframe in the send sheet. */
data class JournalTimeframeOption(val interval: String, val label: String)

/**
 * The "Send to journal" page — a full-screen sheet shown before the chart is
 * filed. The user sees the snapshot that will be stored, can type the note,
 * pick one or more strategies (synced with the journal's own list, the same
 * one the web uses), ask for automatic captures of other timeframes — drawn
 * with the very tools on the chart, no manual screenshots — and attach extra
 * photos.
 *
 * Silent-save was the old behaviour and it is deliberately gone: nothing is
 * filed until the trader presses SEND.
 */
@Composable
internal fun SendToJournalSheet(
    symbol: String,
    pair: String,
    timeframeLabel: String,
    /** Bars per candle — the same number the capture stores as `tf:` and reads its clock from. */
    timeframeMinutes: Int,
    candles: List<Candle>,
    drawings: List<ChartDrawing>,
    repository: JournalRepository,
    sending: Boolean,
    onDismiss: () -> Unit,
    onSend: (note: String, strategies: List<String>, extraUris: List<String>, journal: String, timeframes: List<JournalTimeframeOption>) -> Unit,
    /** Pre-selected journal: backtest in a replay, live on the main chart. */
    defaultJournal: String = "live",
    /** Timeframes offered under ALSO CAPTURE — every chart timeframe but the one on screen. */
    timeframeOptions: List<JournalTimeframeOption> = emptyList(),
    /** Exact on-screen chart crop captured immediately before this sheet opened. */
    chartSnapshot: Bitmap? = null,
    viewLabels: List<String> = emptyList(),
    captureViews: (@Composable (remaining: Int) -> Unit)? = null,
    /** User palette for the preview fallback and extra-timeframe images. */
    chartStyle: JournalChartStyle = JournalChartStyle(),
) {
    // One entry point, two presentations. The design the trader approved for
    // this screen is a numbered grid of tinted cards, and the web dashboard
    // already renders it (bento/flows.js -> b-send-card). The phone was still
    // drawing the Classic stack of mono labels whenever Bento was selected, so
    // the same button looked like a different product on the two surfaces.
    if (Dossier.bentoMode) {
        BentoSendToJournalSheet(
            symbol = symbol,
            pair = pair,
            timeframeLabel = timeframeLabel,
            timeframeMinutes = timeframeMinutes,
            candles = candles,
            drawings = drawings,
            repository = repository,
            sending = sending,
            onDismiss = onDismiss,
            onSend = onSend,
            defaultJournal = defaultJournal,
            timeframeOptions = timeframeOptions,
            chartSnapshot = chartSnapshot,
            viewLabels = viewLabels,
            captureViews = captureViews,
            chartStyle = chartStyle,
        )
        return
    }
    val palette = Dossier.colors
    val context = LocalContext.current
    var note by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf(setOf<String>()) }
    val reservedSlots = viewLabels.size
    val extras = remember { mutableStateListOf<Pair<android.net.Uri, Int>>() }
    var tfPicked by remember { mutableStateOf(setOf<String>()) }
    var attachNotice by remember { mutableStateOf("") }
    var attachmentMenuExpanded by remember { mutableStateOf(false) }
    var strategyError by remember { mutableStateOf("") }
    var folders by remember { mutableStateOf(emptyList<JournalFolderEntity>()) }
    var journalSel by remember { mutableStateOf(defaultJournal) }
    LaunchedEffect(Unit) {
        folders = runCatching { repository.foldersOnce() }.getOrDefault(emptyList())
    }
    LaunchedEffect(folders) {
        if (folders.isNotEmpty() && folders.none { it.id == journalSel }) journalSel = "live"
    }

    val position = rememberedPosition(drawings)
    val bareSymbol = symbol.substringAfter(':')
    val precision = TRACKED_PAIRS.firstOrNull {
        it.symbol == symbol ||
            it.symbol.substringAfter(':').equals(bareSymbol, ignoreCase = true) ||
            it.pair.equals(pair, ignoreCase = true)
    }?.fixed ?: 2
    val isReplay = journalSel.equals("backtest", ignoreCase = true) ||
        defaultJournal.equals("backtest", ignoreCase = true) ||
        timeframeLabel.contains("REPLAY", ignoreCase = true)
    // The same clock the chart draws and the capture service files: entry at `t1`,
    // exit inside the box, mark at `t2` on static charts, or open-ended across all
    // revealed replay bars during a backtest so SL/TP is detected past 14 bars.
    val group = remember(drawings, candles, timeframeLabel, timeframeMinutes, isReplay) {
        // The bar length the chart itself reads, not the capture's whole-minute
        // record: on a seconds chart (`5S`) that record is `1`, and a one-minute
        // bar made the box's last 55 seconds the candle straddling the right
        // edge, so a target reached there read as an expiry at the wrong price.
        val intervalMs = positionBarIntervalMs(timeframeLabel, timeframeMinutes, candles)
        val boxes = drawings.filter { it.isPositionTool() }
        when {
            boxes.isNotEmpty() -> journalPositionGroup(drawings, candles, intervalMs, isReplay)
            isReplay && position != null && position.entry > 0.0 &&
                position.target > 0.0 && position.stop != null -> {
                val planStart = drawings
                    .filter { it.note.isNotBlank() }
                    .minOfOrNull { minOf(it.t1, it.t2) }
                    ?: candles.firstOrNull()?.time
                    ?: return@remember null
                positionTrace(
                    candles = candles,
                    startTime = planStart,
                    entry = position.entry,
                    target = position.target,
                    stop = position.stop,
                    intervalMs = intervalMs,
                )?.let { JournalPositionGroup(it, emptyList()) }
            }
            else -> null
        }
    }
    val verdict = group?.trace

    // Show exactly the image that will be filed. If window capture was unavailable,
    // render a styled fallback once; live ticks do not restart that work.
    val capturedPreview = remember(chartSnapshot) { chartSnapshot?.asImageBitmap() }
    val preview = if (capturedPreview != null) {
        SnapshotPreview(image = capturedPreview, settled = true)
    } else {
        rememberSnapshotPreview(
            context = context,
            symbol = symbol,
            timeframeLabel = timeframeLabel,
            candles = candles,
            drawings = drawings,
            replay = isReplay,
            style = chartStyle,
        )
    }

    // The strategy list is the journal's own — same source of truth as the web
    // sheet and the Analyze page. Seeded defaults cover a fresh install.
    val knownStrategies by produceState(emptyList<String>()) {
        value = withContext(Dispatchers.IO) {
            runCatching { repository.strategiesOnce().map { it.name } }.getOrDefault(emptyList())
                .ifEmpty { DEFAULT_JOURNAL_STRATEGIES }
        }
    }

    val pickMedia = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null && extras.size + tfPicked.size + reservedSlots < 5) {
            extras += uri to extras.size
            attachNotice = ""
        } else if (uri != null) {
            attachNotice = "Up to 5 extra photos and timeframes."
        }
    }

    // Timeframe captures share the five-extra-photo budget with attachments:
    // together they still fit one entry's gallery.
    fun toggleTimeframe(option: JournalTimeframeOption) {
        if (option.interval in tfPicked) {
            tfPicked = tfPicked - option.interval
            attachNotice = ""
        } else if (extras.size + tfPicked.size + reservedSlots < 5) {
            tfPicked = tfPicked + option.interval
            attachNotice = ""
        } else {
            attachNotice = "Up to 5 extra photos and timeframes."
        }
    }

    // Screenshots ride the clipboard in the same way they ride the file picker.
    // The helper copies the bytes into our cache, so the URI it hands back is a
    // plain file the rest of the pipeline already understands.
    fun pasteIntoExtras() {
        if (extras.size + tfPicked.size + reservedSlots >= 5) {
            attachNotice = "Up to 5 extra photos and timeframes."
            return
        }
        val pasted = clipboardImageUri(context)
        if (pasted == null) {
            attachNotice = "No readable image on the clipboard — save the screenshot first, or choose a photo."
            return
        }
        extras += pasted to extras.size
        attachNotice = ""
    }

    Dialog(onDismissRequest = { if (!sending) onDismiss() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(palette.bg)) {
            Column(Modifier.fillMaxSize()) {
                // Header
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .padding(top = 12.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        MonoLabel("SEND TO JOURNAL", palette.red)
                        Text(
                            "$pair · $timeframeLabel",
                            color = palette.muted,
                            fontFamily = Dossier.fonts.jetbrainsMono,
                            fontSize = 10.sp,
                        )
                    }
                    DossierButton("Cancel", onDismiss, enabled = !sending, variant = ButtonVariant.GHOST)
                }
                Spacer(Modifier.height(1.dp).fillMaxWidth().background(palette.line))

                // Scrollable body
                Column(
                    Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp)
                        .padding(top = 12.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    // Snapshot preview + levels
                    MonoLabel("SNAPSHOT", palette.red)
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 160.dp, max = 280.dp)
                            .clip(Dossier.corner(10.dp))
                            .background(palette.panel)
                            .border(1.dp, palette.line, Dossier.corner(10.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        val bmp = preview.image
                        if (bmp != null) {
                            Image(
                                bmp,
                                contentDescription = "Chart snapshot preview",
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Fit,
                            )
                        } else {
                            // "Rendering…" is a promise that a picture is coming. Once the
                            // pass has ended without one, say what will be filed instead —
                            // the same sentence the web sheet uses.
                            Text(
                                if (preview.settled) "The chart is not paintable right now — the note alone will be filed."
                                else "Rendering…",
                                modifier = Modifier.padding(horizontal = 16.dp),
                                color = palette.dim,
                                fontFamily = Dossier.fonts.jetbrainsMono,
                                fontSize = 11.sp,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                    if (position != null && position.hasLevels()) {
                        Row(
                            Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            LevelChip(position.direction, if (position.direction == "Long") palette.up else palette.red)
                            if (position.entry != 0.0) LevelChip("Entry ${formatPrice(position.entry, precision)}", palette.bone)
                            if (position.target != 0.0) LevelChip("Target ${formatPrice(position.target, precision)}", palette.up)
                            position.stop?.let { LevelChip("Stop ${formatPrice(it, precision)}", palette.red) }
                            position.riskReward?.let { LevelChip(String.format(Locale.US, "R:R 1:%.2f", it), palette.muted) }
                        }
                    } else {
                        // Say why the card is empty instead of leaving the trader to
                        // guess: the levels come from a position tool or from lines
                        // noted TP / SL, and the entry is filed as analysis.
                        Text(
                            "No entry, target or stop on the chart — filed as analysis. Draw a position tool, or note a line TP / SL.",
                            color = palette.dim, fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 10.sp,
                        )
                    }
                    // What the chart already decided, stated before the trader
                    // commits: a box whose clock ran out has an answer, and filing
                    // it as OPEN is exactly the "it still says open" complaint.
                    verdict?.let { decided ->
                        val tone = when (decided.outcome) {
                            PositionOutcome.STOP -> palette.red
                            PositionOutcome.TARGET -> palette.up
                            PositionOutcome.EXPIRED -> when {
                                (decided.rMultiple ?: 0.0) < 0.0 -> palette.red
                                (decided.rMultiple ?: 0.0) > 0.0 -> palette.up
                                else -> palette.muted
                            }
                            PositionOutcome.OPEN -> palette.dim
                        }
                        Text(
                            when (decided.outcome) {
                                PositionOutcome.STOP -> "STOPPED @ ${formatPrice(decided.price, precision)}"
                                PositionOutcome.TARGET -> "TARGET HIT @ ${formatPrice(decided.price, precision)}"
                                PositionOutcome.EXPIRED -> if (decided.price.isFinite()) "CLOSED @ ${formatPrice(decided.price, precision)}" else "COMBINED RESULT"
                                PositionOutcome.OPEN -> "STILL OPEN — the box has not ended"
                            } + (decided.rMultiple?.takeIf { group?.partial != true }
                                ?.let { value -> String.format(Locale.US, " · %+.2fR", value) } ?: ""),
                            color = tone, fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 10.sp,
                        )
                    }
                    // Several boxes, some already decided: say what they earned
                    // instead of letting a stopped box vanish behind an open one.
                    group?.takeIf { it.partial }?.let { partial ->
                        val realised = partial.realisedR ?: 0.0
                        Text(
                            "${partial.closedCount} of ${partial.boxes.size} boxes closed · " +
                                String.format(Locale.US, "%+.2fR", realised) +
                                " so far — files as OPEN until the rest close.",
                            color = if (realised < 0.0) palette.red else palette.up,
                            fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 10.sp,
                        )
                    }

                    // Also capture — the asked-for timeframes are rendered at
                    // send time with the very tools on the chart; no manual
                    // screenshots, no bare candles.
                    if (timeframeOptions.isNotEmpty()) {
                        MonoLabel("ALSO CAPTURE · TIMEFRAMES", palette.red)
                        Text(
                            "Rendered automatically with your tools — no screenshots to take by hand.",
                            color = palette.dim, fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 9.5.sp,
                        )
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            timeframeOptions.forEach { option ->
                                val chosen = option.interval in tfPicked
                                Box(
                                    Modifier
                                        .clip(Dossier.corner(999.dp))
                                        .background(if (chosen) palette.filled else palette.panel2)
                                        .border(1.dp, if (chosen) palette.lineStrong else palette.line, Dossier.corner(999.dp))
                                        .clickable { toggleTimeframe(option) }
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                ) {
                                    Text(
                                        option.label,
                                        color = if (chosen) palette.onFilled else palette.bone,
                                        fontSize = 11.sp,
                                        fontFamily = Dossier.fonts.jetbrainsMono,
                                    )
                                }
                            }
                        }
                    }

                    captureViews?.invoke(if (sending) -1 else 5 - reservedSlots - extras.size - tfPicked.size)

                    // Journals — one folder per book; Backtest/Live are built in.
                    MonoLabel("SEND JOURNAL TO?", palette.red)
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        folders.forEach { folder ->
                            val chosen = folder.id == journalSel
                            Box(
                                Modifier
                                    .clip(Dossier.corner(999.dp))
                                    .background(if (chosen) palette.filled else palette.panel2)
                                    .border(1.dp, if (chosen) palette.lineStrong else palette.line, Dossier.corner(999.dp))
                                    .clickable { journalSel = folder.id }
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                            ) {
                                Text(
                                    folder.name,
                                    color = if (chosen) palette.onFilled else palette.bone,
                                    fontSize = 11.sp,
                                    fontFamily = Dossier.fonts.jetbrainsMono,
                                )
                            }
                        }
                    }
                    // Strategies
                    MonoLabel("STRATEGIES · PICK ONE OR MORE", palette.red)
                    if (knownStrategies.isEmpty()) {
                        Text("Loading strategies…", color = palette.dim, fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 10.sp)
                    } else {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            knownStrategies.forEach { name ->
                                val chosen = name in selected
                                Box(
                                    Modifier
                                        .clip(Dossier.corner(999.dp))
                                        .background(if (chosen) palette.filled else palette.panel2)
                                        .border(1.dp, if (chosen) palette.lineStrong else palette.line, Dossier.corner(999.dp))
                                        .clickable {
                                            selected = if (chosen) selected - name else selected + name
                                            strategyError = ""
                                        }
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                ) {
                                    Text(
                                        name,
                                        color = if (chosen) palette.onFilled else palette.bone,
                                        fontSize = 11.sp,
                                        fontFamily = Dossier.fonts.jetbrainsMono,
                                    )
                                }
                            }
                        }
                    }
                    if (strategyError.isNotBlank()) {
                        Spacer(Modifier.height(4.dp))
                        Text(strategyError, color = palette.red, fontFamily = Dossier.fonts.inter, fontSize = 10.sp)
                    }

                    // Note — the section label is the only label; the editor itself
                    // stays free of an icon or a repeated "Note" title.
                    MonoLabel("NOTE", palette.red)
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .drawBehind {
                                drawRoundRect(
                                    color = palette.lineStrong.copy(alpha = 0.8f),
                                    cornerRadius = CornerRadius(18.dp.toPx()),
                                    style = Stroke(
                                        width = 2.dp.toPx(),
                                        pathEffect = PathEffect.dashPathEffect(
                                            floatArrayOf(8.dp.toPx(), 6.dp.toPx()), 0f,
                                        ),
                                    ),
                                )
                            },
                    ) {
                        OutlinedTextField(
                            value = note,
                            onValueChange = { note = it },
                            modifier = Modifier.fillMaxWidth().padding(2.dp),
                            placeholder = {
                                Text(
                                    "Plan, execution, mistake, lesson…",
                                    color = palette.dim,
                                    fontFamily = Dossier.fonts.inter,
                                    fontSize = 13.sp,
                                )
                            },
                            singleLine = false,
                            minLines = 4,
                            textStyle = TextStyle(
                                textDirection = TextDirection.Content,
                                color = palette.bone,
                                fontFamily = Dossier.fonts.vazirmatn,
                                fontSize = 13.sp,
                            ),
                            shape = Dossier.corner(16.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = Color.Transparent,
                                unfocusedBorderColor = Color.Transparent,
                                focusedContainerColor = Color.Transparent,
                                unfocusedContainerColor = Color.Transparent,
                                cursorColor = palette.bone,
                                focusedTextColor = palette.bone,
                                unfocusedTextColor = palette.bone,
                            ),
                        )
                    }

                    // Extra attachments
                    MonoLabel("ATTACHMENTS · ${extras.size + tfPicked.size + reservedSlots}/5", palette.red)
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        extras.forEachIndexed { index, (uri, _) ->
                            Box(
                                Modifier
                                    .size(120.dp, 96.dp)
                                    .clip(Dossier.corner(8.dp))
                                    .border(1.dp, palette.line, Dossier.corner(8.dp)),
                            ) {
                                AttachmentThumb(context = context, uri = uri, modifier = Modifier.fillMaxSize())
                                Box(
                                    Modifier
                                        .padding(4.dp)
                                        .size(22.dp)
                                        .clip(Dossier.corner(999.dp))
                                        .background(palette.bg.copy(alpha = 0.75f))
                                        .align(Alignment.TopEnd)
                                        .clickable { extras.removeAt(index) },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    LineIcon("close", size = 12.dp, tint = palette.bone)
                                }
                            }
                        }
                        if (extras.size + tfPicked.size + reservedSlots < 5) {
                            Box {
                                Box(
                                    Modifier
                                        .size(52.dp)
                                        .clip(Dossier.corner(11.dp))
                                        .background(palette.panel)
                                        .border(1.dp, palette.lineStrong, Dossier.corner(11.dp))
                                        .clickable(onClickLabel = "Add a photo") { attachmentMenuExpanded = true },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    LineIcon("plus", size = 23.dp, tint = palette.bone)
                                }
                                DropdownMenu(
                                    expanded = attachmentMenuExpanded,
                                    onDismissRequest = { attachmentMenuExpanded = false },
                                ) {
                                    DropdownMenuItem(
                                        text = { Text("Paste from clipboard") },
                                        onClick = {
                                            attachmentMenuExpanded = false
                                            pasteIntoExtras()
                                        },
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Choose photo") },
                                        onClick = {
                                            attachmentMenuExpanded = false
                                            pickMedia.launch(
                                                androidx.activity.result.PickVisualMediaRequest(
                                                    ActivityResultContracts.PickVisualMedia.ImageOnly,
                                                ),
                                            )
                                        },
                                    )
                                }
                            }
                        }
                    }
                    if (attachNotice.isNotBlank()) {
                        Spacer(Modifier.height(6.dp))
                        Text(attachNotice, color = palette.dim, fontSize = 8.5.sp, fontFamily = Dossier.fonts.jetbrainsMono)
                    }
                }

                // Footer actions
                Spacer(Modifier.height(1.dp).fillMaxWidth().background(palette.line))
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 14.dp, top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(Modifier.weight(1f)) {
                        DossierButton("Cancel", onDismiss, enabled = !sending, variant = ButtonVariant.GHOST, modifier = Modifier.fillMaxWidth())
                    }
                    Box(Modifier.weight(1.4f)) {
                        DossierButton(
                            if (sending) "SAVING…" else "SEND TO JOURNAL",
                            {
                                if (selected.isEmpty()) {
                                    strategyError = "Choose at least one strategy before sending."
                                } else {
                                    onSend(
                                        note.trim(),
                                        selected.toList(),
                                        extras.map { (uri, _) -> uri.toString() },
                                        journalSel,
                                        timeframeOptions.filter { it.interval in tfPicked },
                                    )
                                }
                            },
                            enabled = !sending,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
    }
}

/* ------------------------------------------------------------------ Bento */

/**
 * The same sheet in the design's own language: numbered, coloured Bento cards
 * on a dark page, a scalloped badge per card, and one sticky action bar.
 *
 * The Classic sheet above is a stack of mono labels over panels. That is the
 * dossier's voice, but the approved design for this screen is a grid of eight
 * tinted tiles — 01 the snapshot, 02 the setup, 03 the result, 04 the extra
 * timeframes, 05 the destination, 06 the strategies, 07 the note, 08 the
 * attachments — and the phone was still rendering the Classic sheet even with
 * Bento selected. Everything below only changes what the sheet *looks* like:
 * the state, the validation and the [onSend] payload are the ones the Classic
 * branch already used, so nothing files differently in the two interfaces.
 */
@Composable
internal fun BentoGradientCard(
    tone: BentoTone,
    number: String,
    glyph: String,
    title: String,
    wide: Boolean = false,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = Dossier.corner(if (wide) 24.dp else 22.dp)
    val ink = bentoToneInk(tone)
    val base = bentoToneSurface(tone)
    Column(
        modifier
            .then(if (wide) Modifier.fillMaxWidth() else Modifier)
            .clip(shape)
            .background(
                Brush.linearGradient(
                    listOf(lerp(base, Color.White, 0.07f), lerp(base, Color.Black, 0.10f)),
                )
            )
            .border(1.dp, Color.White.copy(alpha = if (tone == BentoTone.NAVY) 0.10f else 0.06f), shape)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(11.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
            BentoGlyph(
                glyph,
                size = 34.dp,
                decorated = true,
                flower = if (tone == BentoTone.INK || tone == BentoTone.LIME) Color(0xFF101014) else Color(0xFFF4F6FF),
                flowerInk = if (tone == BentoTone.INK || tone == BentoTone.LIME) Color(0xFFC9F53A) else Color(0xFF2D2350),
            )
            Spacer(Modifier.weight(1f))
            Text(
                number,
                fontFamily = Dossier.fonts.jetbrainsMono,
                fontWeight = FontWeight.SemiBold,
                fontSize = 11.sp,
                letterSpacing = 0.8.sp,
                color = ink.copy(alpha = 0.34f),
            )
        }
        if (title.isNotBlank()) {
            Text(
                title.uppercase(),
                fontFamily = Dossier.fonts.jetbrainsMono,
                fontWeight = FontWeight.SemiBold,
                fontSize = 10.sp,
                letterSpacing = 1.5.sp,
                color = ink.copy(alpha = 0.62f),
            )
        }
        content()
    }
}

/** One labelled stat inside the setup card's translucent panel. */
@Composable
private fun RowScope.BentoStatChip(label: String, value: String, tone: Color) {
    Column(
        Modifier
            .weight(1f)
            .clip(Dossier.corner(10.dp))
            .background(Color.Black.copy(alpha = 0.18f))
            .border(1.dp, Color.White.copy(alpha = 0.10f), Dossier.corner(10.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            label.uppercase(),
            fontFamily = Dossier.fonts.jetbrainsMono,
            fontWeight = FontWeight.Bold,
            fontSize = 9.sp,
            letterSpacing = 1.1.sp,
            color = Color.White.copy(alpha = 0.55f),
            maxLines = 1,
        )
        Text(
            value,
            fontFamily = Dossier.fonts.inter,
            fontWeight = FontWeight.SemiBold,
            fontSize = 14.sp,
            color = tone,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun BentoGlassChip(
    text: String,
    active: Boolean,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .clip(Dossier.corner(999.dp))
            .background(if (active) Color.White else Color.Black.copy(alpha = 0.20f))
            .border(
                1.dp,
                if (active) Color.Transparent else Color.White.copy(alpha = 0.20f),
                Dossier.corner(999.dp),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text,
            fontFamily = Dossier.fonts.inter,
            fontWeight = if (active) FontWeight.Bold else FontWeight.SemiBold,
            fontSize = 11.sp,
            color = if (active) Color(0xFF141806) else Color.White,
            maxLines = 1,
        )
    }
}

/**
 * The Bento send sheet. Same contract as [SendToJournalSheet]; the caller picks
 * this branch when the phone is in Bento.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun BentoSendToJournalSheet(
    symbol: String,
    pair: String,
    timeframeLabel: String,
    timeframeMinutes: Int,
    candles: List<Candle>,
    drawings: List<ChartDrawing>,
    repository: JournalRepository,
    sending: Boolean,
    onDismiss: () -> Unit,
    onSend: (note: String, strategies: List<String>, extraUris: List<String>, journal: String, timeframes: List<JournalTimeframeOption>) -> Unit,
    defaultJournal: String = "live",
    timeframeOptions: List<JournalTimeframeOption> = emptyList(),
    chartSnapshot: Bitmap? = null,
    viewLabels: List<String> = emptyList(),
    captureViews: (@Composable (remaining: Int) -> Unit)? = null,
    chartStyle: JournalChartStyle = JournalChartStyle(),
) {
    val b = Dossier.bento
    val context = LocalContext.current
    val page = if (b.dark) Color(0xFF08080C) else b.page
    var note by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf(setOf<String>()) }
    val reservedSlots = viewLabels.size
    val extras = remember { mutableStateListOf<Pair<android.net.Uri, Int>>() }
    var tfPicked by remember { mutableStateOf(setOf<String>()) }
    var attachNotice by remember { mutableStateOf("") }
    var attachmentMenuExpanded by remember { mutableStateOf(false) }
    var strategyError by remember { mutableStateOf("") }
    var folders by remember { mutableStateOf(emptyList<JournalFolderEntity>()) }
    var journalSel by remember { mutableStateOf(defaultJournal) }
    LaunchedEffect(Unit) {
        folders = runCatching { repository.foldersOnce() }.getOrDefault(emptyList())
    }
    LaunchedEffect(folders) {
        if (folders.isNotEmpty() && folders.none { it.id == journalSel }) journalSel = "live"
    }

    val position = rememberedPosition(drawings)
    val bareSymbol = symbol.substringAfter(':')
    val precision = TRACKED_PAIRS.firstOrNull {
        it.symbol == symbol ||
            it.symbol.substringAfter(':').equals(bareSymbol, ignoreCase = true) ||
            it.pair.equals(pair, ignoreCase = true)
    }?.fixed ?: 2
    val isReplay = journalSel.equals("backtest", ignoreCase = true) ||
        defaultJournal.equals("backtest", ignoreCase = true) ||
        timeframeLabel.contains("REPLAY", ignoreCase = true)
    // The chart's own verdict, read exactly as the Classic sheet reads it.
    val group = remember(drawings, candles, timeframeLabel, timeframeMinutes, isReplay) {
        // Same bar length as the Classic sheet and the capture: the label first,
        // because the whole-minute record cannot describe a seconds chart.
        val intervalMs = positionBarIntervalMs(timeframeLabel, timeframeMinutes, candles)
        val boxes = drawings.filter { it.isPositionTool() }
        when {
            boxes.isNotEmpty() -> journalPositionGroup(drawings, candles, intervalMs, isReplay)
            isReplay && position != null && position.entry > 0.0 &&
                position.target > 0.0 && position.stop != null -> {
                val planStart = drawings
                    .filter { it.note.isNotBlank() }
                    .minOfOrNull { minOf(it.t1, it.t2) }
                    ?: candles.firstOrNull()?.time
                    ?: return@remember null
                positionTrace(
                    candles = candles,
                    startTime = planStart,
                    entry = position.entry,
                    target = position.target,
                    stop = position.stop,
                    intervalMs = intervalMs,
                )?.let { JournalPositionGroup(it, emptyList()) }
            }
            else -> null
        }
    }
    val verdict = group?.trace

    val capturedPreview = remember(chartSnapshot) { chartSnapshot?.asImageBitmap() }
    val preview = if (capturedPreview != null) {
        SnapshotPreview(image = capturedPreview, settled = true)
    } else {
        rememberSnapshotPreview(
            context = context,
            symbol = symbol,
            timeframeLabel = timeframeLabel,
            candles = candles,
            drawings = drawings,
            replay = isReplay,
            style = chartStyle,
        )
    }

    val knownStrategies by produceState(emptyList<String>()) {
        value = withContext(Dispatchers.IO) {
            runCatching { repository.strategiesOnce().map { it.name } }.getOrDefault(emptyList())
                .ifEmpty { DEFAULT_JOURNAL_STRATEGIES }
        }
    }

    val pickMedia = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null && extras.size + tfPicked.size + reservedSlots < 5) {
            extras += uri to extras.size
            attachNotice = ""
        } else if (uri != null) {
            attachNotice = "Up to 5 extra photos and timeframes."
        }
    }

    fun toggleTimeframe(option: JournalTimeframeOption) {
        if (option.interval in tfPicked) {
            tfPicked = tfPicked - option.interval
            attachNotice = ""
        } else if (extras.size + tfPicked.size + reservedSlots < 5) {
            tfPicked = tfPicked + option.interval
            attachNotice = ""
        } else {
            attachNotice = "Up to 5 extra photos and timeframes."
        }
    }

    fun pasteIntoExtras() {
        if (extras.size + tfPicked.size + reservedSlots >= 5) {
            attachNotice = "Up to 5 extra photos and timeframes."
            return
        }
        val pasted = clipboardImageUri(context)
        if (pasted == null) {
            attachNotice = "No readable image on the clipboard — save the screenshot first, or choose a photo."
            return
        }
        extras += pasted to extras.size
        attachNotice = ""
    }

    val hasPlan = position != null && position.hasLevels()
    val number = { value: Double -> formatPrice(value, precision) }
    val rMultiple = verdict?.takeIf { it.closed }?.rMultiple
    // Several boxes, some already decided: the closed ones keep their R and the
    // entry stays open until the rest close.
    val partial = group?.takeIf { it.partial }
    val partialR = partial?.realisedR ?: 0.0
    val resultText = when {
        rMultiple != null -> String.format(Locale.US, "%+.2fR", rMultiple)
        partial != null -> String.format(Locale.US, "%+.2fR so far", partialR)
        hasPlan && verdict != null -> "—"
        hasPlan -> "OPEN"
        else -> "ANALYSIS"
    }
    val resultDetail = when {
        verdict == null && !hasPlan -> "No trade plan detected — the snapshot is filed as analysis."
        verdict == null -> "Session and time are filled in when you save."
        partial != null ->
            "${partial.closedCount} of ${partial.boxes.size} boxes closed — files as OPEN until the rest reach their stop, target or right edge."
        verdict.outcome == PositionOutcome.OPEN ->
            "Files as OPEN until the box reaches its stop, its target or its right edge."
        else -> "The chart decided this trade inside the box; it files as a result."
    }
    val resultTone = when {
        rMultiple == null && partial == null -> Color.White
        (rMultiple ?: partialR) >= 0.0 -> Color(0xFF8BE9A8)
        else -> Color(0xFFFF8B78)
    }

    Dialog(onDismissRequest = { if (!sending) onDismiss() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(
            Modifier
                .fillMaxSize()
                .background(page)
                .windowInsetsPadding(WindowInsets.safeDrawing),
        ) {
            Column(Modifier.fillMaxSize()) {
                // ── top bar: the sheet's name, the instrument, Cancel ──────────
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp)
                        .padding(top = 12.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        "SEND TO JOURNAL",
                        fontFamily = Dossier.fonts.inter,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                        letterSpacing = 1.1.sp,
                        color = Color(0xFFFF7A5C),
                        modifier = Modifier
                            .clip(Dossier.corner(999.dp))
                            .background(Color(0xFFFF7A5C).copy(alpha = 0.08f))
                            .border(1.dp, Color(0xFFFF7A5C).copy(alpha = 0.22f), Dossier.corner(999.dp))
                            .padding(horizontal = 13.dp, vertical = 9.dp),
                    )
                    Text(
                        "$pair · $timeframeLabel",
                        fontFamily = Dossier.fonts.inter,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.sp,
                        color = b.accent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    BentoPillButton("Cancel", onDismiss, variant = BentoButtonVariant.GHOST, enabled = !sending)
                }

                // ── the eight cards ────────────────────────────────────────────
                Column(
                    Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 18.dp)
                        .padding(top = 4.dp, bottom = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    // 01 · snapshot — the picture that will be filed
                    BentoGradientCard(BentoTone.NAVY, "01", "image", "", wide = true) {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .heightIn(min = 150.dp, max = 300.dp)
                                .clip(Dossier.corner(10.dp))
                                .background(Color(0xFFD7DADE)),
                            contentAlignment = Alignment.Center,
                        ) {
                            val bitmap = preview.image
                            if (bitmap != null) {
                                Image(
                                    bitmap,
                                    contentDescription = "Chart snapshot preview",
                                    modifier = Modifier.fillMaxSize(),
                                    contentScale = ContentScale.Fit,
                                )
                            } else {
                                Text(
                                    if (preview.settled) "The chart is not paintable right now — the note alone will be filed."
                                    else "Rendering…",
                                    modifier = Modifier.padding(horizontal = 16.dp),
                                    color = Color(0xFF4A4F57),
                                    fontFamily = Dossier.fonts.jetbrainsMono,
                                    fontSize = 11.sp,
                                    textAlign = TextAlign.Center,
                                    lineHeight = 16.sp,
                                )
                            }
                        }
                    }

                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        // 02 · trade setup
                        BentoGradientCard(
                            BentoTone.VIOLET, "02", "trendUp", "Trade setup",
                            modifier = Modifier.weight(1f),
                        ) {
                            if (hasPlan && position != null) {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        BentoStatChip(
                                            "Side",
                                            position.direction,
                                            if (position.direction == "Long") Color(0xFF8BE9A8) else Color(0xFFFF8B78),
                                        )
                                        BentoStatChip("Entry", if (position.entry != 0.0) number(position.entry) else "—", Color.White)
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        BentoStatChip(
                                            "Target",
                                            if (position.target != 0.0) number(position.target) else "—",
                                            Color(0xFF8BE9A8),
                                        )
                                        BentoStatChip(
                                            "Stop",
                                            position.stop?.let { number(it) } ?: "—",
                                            Color(0xFFFF8B78),
                                        )
                                    }
                                    position.riskReward?.let { ratio ->
                                        Text(
                                            String.format(Locale.US, "R:R 1:%.2f", ratio),
                                            fontFamily = Dossier.fonts.jetbrainsMono,
                                            fontSize = 10.sp,
                                            color = Color.White.copy(alpha = 0.72f),
                                        )
                                    }
                                }
                            } else {
                                Text(
                                    "No levels on the chart. Draw a position tool, or note a line TP / SL.",
                                    fontFamily = Dossier.fonts.inter,
                                    fontSize = 11.sp,
                                    lineHeight = 16.sp,
                                    color = Color.White.copy(alpha = 0.75f),
                                )
                            }
                        }
                        // 03 · result
                        BentoGradientCard(
                            if (hasPlan) BentoTone.TEAL else BentoTone.SLATE,
                            "03", "check", "Result",
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(
                                resultText,
                                fontFamily = Dossier.fonts.spaceGrotesk,
                                fontWeight = FontWeight.Bold,
                                fontSize = 27.sp,
                                letterSpacing = (-0.9).sp,
                                color = resultTone,
                            )
                            Text(
                                resultDetail,
                                fontFamily = Dossier.fonts.inter,
                                fontSize = 11.sp,
                                lineHeight = 16.sp,
                                color = Color.White.copy(alpha = 0.75f),
                            )
                        }
                    }

                    // 04 · also capture
                    if (timeframeOptions.isNotEmpty() || captureViews != null) {
                        BentoGradientCard(BentoTone.LIME, "04", "clock", "Also capture · timeframes", wide = true) {
                            Text(
                                "Rendered automatically with your tools — no screenshots to take by hand.",
                                fontFamily = Dossier.fonts.inter,
                                fontSize = 11.sp,
                                lineHeight = 16.sp,
                                color = Color(0xFF141806).copy(alpha = 0.68f),
                            )
                            androidx.compose.foundation.layout.FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(7.dp),
                                verticalArrangement = Arrangement.spacedBy(7.dp),
                            ) {
                                timeframeOptions.forEach { option ->
                                    LimeChip(
                                        text = option.label,
                                        active = option.interval in tfPicked,
                                    ) { toggleTimeframe(option) }
                                }
                            }
                            captureViews?.invoke(if (sending) -1 else 5 - reservedSlots - extras.size - tfPicked.size)
                        }
                    }

                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        // 05 · destination
                        BentoGradientCard(
                            BentoTone.ROSE, "05", "send", "Send journal to",
                            modifier = Modifier.weight(1f),
                        ) {
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                val list = folders.ifEmpty {
                                    listOf(JournalFolderEntity(id = "live", name = "Live"), JournalFolderEntity(id = "backtest", name = "Backtest"))
                                }
                                list.forEach { folder ->
                                    BentoGlassChip(folder.name, folder.id == journalSel, onClick = { journalSel = folder.id })
                                }
                            }
                        }
                        // 06 · strategies
                        BentoGradientCard(
                            BentoTone.PLUM, "06", "dossierStrategy", "Strategies",
                            modifier = Modifier.weight(1f),
                        ) {
                            if (knownStrategies.isEmpty()) {
                                Text(
                                    "Loading strategies…",
                                    fontFamily = Dossier.fonts.inter,
                                    fontSize = 11.sp,
                                    color = Color.White.copy(alpha = 0.7f),
                                )
                            } else {
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    knownStrategies.forEach { name ->
                                        BentoGlassChip(
                                            text = name,
                                            active = name in selected,
                                            onClick = {
                                                selected = if (name in selected) selected - name else selected + name
                                                strategyError = ""
                                            },
                                        )
                                    }
                                }
                                Text(
                                    "At least one is needed for Analyze.",
                                    fontFamily = Dossier.fonts.inter,
                                    fontSize = 10.sp,
                                    lineHeight = 14.sp,
                                    color = Color.White.copy(alpha = 0.62f),
                                )
                            }
                        }
                    }

                    // 07 · note
                    BentoGradientCard(BentoTone.INK, "07", "dossierNote", "Note", wide = true) {
                        BasicTextField(
                            value = note,
                            onValueChange = { note = it },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 104.dp)
                                .drawBehind {
                                    drawRoundRect(
                                        color = Color.White.copy(alpha = 0.42f),
                                        cornerRadius = CornerRadius(18.dp.toPx()),
                                        style = Stroke(
                                            width = 2.dp.toPx(),
                                            pathEffect = PathEffect.dashPathEffect(
                                                floatArrayOf(8.dp.toPx(), 6.dp.toPx()), 0f,
                                            ),
                                        ),
                                    )
                                }
                                .padding(14.dp),
                            textStyle = TextStyle(
                                textDirection = TextDirection.Content,
                                color = Color.White,
                                fontFamily = Dossier.fonts.vazirmatn,
                                fontSize = 14.sp,
                                lineHeight = 21.sp,
                            ),
                            cursorBrush = SolidColor(Color.White),
                            decorationBox = { inner ->
                                Box {
                                    if (note.isBlank()) {
                                        Text(
                                            "Plan, execution, mistake, lesson…",
                                            fontFamily = Dossier.fonts.inter,
                                            fontSize = 14.sp,
                                            color = Color.White.copy(alpha = 0.42f),
                                        )
                                    }
                                    inner()
                                }
                            },
                        )
                    }

                    // 08 · attachments
                    BentoGradientCard(
                        BentoTone.RUST, "08", "share",
                        "Attachments · ${extras.size + tfPicked.size + reservedSlots}/5", wide = true,
                    ) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            extras.forEachIndexed { index, (uri, _) ->
                                Box(
                                    Modifier
                                        .size(120.dp, 92.dp)
                                        .clip(Dossier.corner(12.dp))
                                        .border(1.dp, Color.White.copy(alpha = 0.18f), Dossier.corner(12.dp)),
                                ) {
                                    AttachmentThumb(context = context, uri = uri, modifier = Modifier.fillMaxSize())
                                    Box(
                                        Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(4.dp)
                                            .size(22.dp)
                                            .clip(Dossier.corner(999.dp))
                                            .background(Color.Black.copy(alpha = 0.65f))
                                            .clickable { extras.removeAt(index) },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        LineIcon("close", size = 12.dp, tint = Color.White)
                                    }
                                }
                            }
                            if (extras.size + tfPicked.size + reservedSlots < 5) {
                                Box {
                                    Column(
                                        Modifier
                                            .size(120.dp, 92.dp)
                                            .clip(Dossier.corner(12.dp))
                                            .background(Color.Black.copy(alpha = 0.16f))
                                            .border(1.dp, Color.White.copy(alpha = 0.28f), Dossier.corner(12.dp))
                                            .clickable(onClickLabel = "Add a photo") { attachmentMenuExpanded = true },
                                        verticalArrangement = Arrangement.Center,
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                    ) {
                                        BentoGlyph("plus", size = 18.dp, decorated = false, tint = Color(0xD9FFFFFF))
                                        Spacer(Modifier.height(6.dp))
                                        Text(
                                            "ADD",
                                            fontFamily = Dossier.fonts.jetbrainsMono,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 10.sp,
                                            letterSpacing = 1.2.sp,
                                            color = Color.White.copy(alpha = 0.82f),
                                        )
                                    }
                                    DropdownMenu(
                                        expanded = attachmentMenuExpanded,
                                        onDismissRequest = { attachmentMenuExpanded = false },
                                    ) {
                                        DropdownMenuItem(
                                            text = { Text("Paste from clipboard") },
                                            onClick = {
                                                attachmentMenuExpanded = false
                                                pasteIntoExtras()
                                            },
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Choose photo") },
                                            onClick = {
                                                attachmentMenuExpanded = false
                                                pickMedia.launch(
                                                    androidx.activity.result.PickVisualMediaRequest(
                                                        ActivityResultContracts.PickVisualMedia.ImageOnly,
                                                    ),
                                                )
                                            },
                                        )
                                    }
                                }
                            }
                        }
                        if (attachNotice.isNotBlank()) {
                            Text(
                                attachNotice,
                                fontFamily = Dossier.fonts.inter,
                                fontSize = 10.sp,
                                lineHeight = 14.sp,
                                color = Color.White.copy(alpha = 0.72f),
                            )
                        }
                    }

                    // The strategy rule is the only thing that blocks a send, so
                    // it says so where the button is, not three cards up.
                    if (strategyError.isNotBlank()) {
                        Text(
                            strategyError,
                            fontFamily = Dossier.fonts.inter,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 11.sp,
                            color = Color(0xFFFF8B78),
                        )
                    }
                }

                // ── sticky action bar ─────────────────────────────────────────
                Row(
                    Modifier
                        .fillMaxWidth()
                        .background(page)
                        .padding(horizontal = 18.dp)
                        .padding(top = 10.dp, bottom = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(Modifier.weight(0.62f)) {
                        BentoPillButton(
                            "Cancel",
                            onDismiss,
                            variant = BentoButtonVariant.GHOST,
                            enabled = !sending,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    Box(Modifier.weight(1f)) {
                        BentoPillButton(
                            if (sending) "Saving…" else "Pin to journal",
                            {
                                if (selected.isEmpty()) {
                                    strategyError = "Choose at least one strategy before sending."
                                } else {
                                    strategyError = ""
                                    onSend(
                                        note.trim(),
                                        selected.toList(),
                                        extras.map { (uri, _) -> uri.toString() },
                                        journalSel,
                                        timeframeOptions.filter { it.interval in tfPicked },
                                    )
                                }
                            },
                            leadingIcon = "check",
                            enabled = !sending,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
    }
}

/** A chip on the lime card: dark ink in both states, the way the design prints it. */
@Composable
internal fun LimeChip(
    text: String,
    active: Boolean,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Box(
        modifier
            .clip(Dossier.corner(999.dp))
            .background(if (active) Color(0xFF141806) else Color.Black.copy(alpha = 0.08f))
            .border(
                1.dp,
                if (active) Color.Transparent else Color(0xFF141806).copy(alpha = 0.24f),
                Dossier.corner(999.dp),
            )
            .alpha(if (enabled) 1f else 0.48f)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 8.dp),
    ) {
        Text(
            text,
            fontFamily = Dossier.fonts.inter,
            fontWeight = FontWeight.SemiBold,
            fontSize = 11.sp,
            color = if (active) Color(0xFFCDFF57) else Color(0xFF141806),
            maxLines = 1,
        )
    }
}

@Composable
private fun rememberedPosition(drawings: List<ChartDrawing>) = remember(drawings) {
    // A position tool first, then the TP/SL levels drawn as labelled lines — the
    // same rule the capture service files with, so the preview and the stored row
    // can never disagree.
    tradePlan(drawings)?.takeIf { it.hasLevels() }
}

@Composable
private fun LevelChip(text: String, color: androidx.compose.ui.graphics.Color) {
    val palette = Dossier.colors
    Box(
        Modifier
            .clip(Dossier.corner(6.dp))
            .background(palette.panel2)
            .border(1.dp, palette.line, Dossier.corner(6.dp))
            .padding(horizontal = 10.dp, vertical = 6.dp),
    ) {
        Text(text, color = color, fontSize = 10.sp, fontFamily = Dossier.fonts.jetbrainsMono)
    }
}

@Composable
private fun AttachmentThumb(context: Context, uri: android.net.Uri, modifier: Modifier = Modifier) {
    val bitmap by produceState<androidx.compose.ui.graphics.ImageBitmap?>(initialValue = null, uri) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it)?.asImageBitmap() }
            }.getOrNull()
        }
    }
    val bmp = bitmap
    if (bmp != null) {
        Image(bmp, contentDescription = "Attachment", modifier = modifier, contentScale = ContentScale.Crop)
    } else {
        Box(modifier, contentAlignment = Alignment.Center) {
            Text("…", color = Dossier.colors.dim, fontFamily = Dossier.fonts.jetbrainsMono)
        }
    }
}

private fun formatPrice(value: Double, precision: Int): String =
    String.format(Locale.US, "%.${precision.coerceIn(0, 8)}f", value)
