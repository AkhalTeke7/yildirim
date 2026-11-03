package com.pricealert.dossier.ui.checklist

import android.app.Application
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import com.pricealert.dossier.ui.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.pricealert.dossier.PriceAlertApp
import com.pricealert.dossier.data.AppSettings
import com.pricealert.dossier.data.TRACKED_PAIRS
import com.pricealert.dossier.data.checklist.ChecklistItem
import com.pricealert.dossier.data.checklist.ChecklistState
import com.pricealert.dossier.data.checklist.PreTradeChecklist
import com.pricealert.dossier.ui.components.ButtonVariant
import com.pricealert.dossier.ui.components.DossierCard
import com.pricealert.dossier.ui.components.DossierTextField
import com.pricealert.dossier.ui.components.LineIcon
import com.pricealert.dossier.ui.components.MonoLabel
import com.pricealert.dossier.ui.components.SectionLabel
import com.pricealert.dossier.ui.theme.Dossier
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * The pre-trade sheet, saved in settings so the browser sees the same answers.
 *
 * A tick is written straight through: there is no "save" button, because the point
 * of the list is that it is answered while the trade is being planned.
 */
class ChecklistViewModel(app: Application) : AndroidViewModel(app) {
    private val container = app as PriceAlertApp

    val settings: StateFlow<AppSettings> = container.settings.settings
        .stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())

    val sheet: StateFlow<ChecklistState> = container.settings.settings
        .map { ChecklistState.decode(it.checklist, TRACKED_PAIRS.firstOrNull()?.pair.orEmpty()) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, ChecklistState(pair = TRACKED_PAIRS.firstOrNull()?.pair.orEmpty()))

    val setups: StateFlow<List<String>> = container.db.journalStrategyDao().observeAll()
        .map { rows -> rows.map { it.name } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private fun write(next: ChecklistState) = viewModelScope.launch {
        container.settings.setChecklist(next.encode())
    }

    fun toggle(itemId: String) = write(sheet.value.toggle(itemId))

    fun addItem(group: String, label: String) = write(sheet.value.addItem(group, label))

    fun renameItem(itemId: String, label: String) = write(sheet.value.renameItem(itemId, label))

    fun removeItem(itemId: String) = write(sheet.value.removeItem(itemId))

    /** UNDO: the question goes back in the slot it was taken from. */
    fun restoreItem(item: ChecklistItem, index: Int) = write(sheet.value.insertItem(item, index))

    /** The questions the sheet does not ask yet — the add section's bank. */
    fun suggestions(existing: List<ChecklistItem>): List<ChecklistItem> = PreTradeChecklist.suggestions(existing)

    fun restoreDefaults() = write(sheet.value.restoreDefaults())

    /** Saves the whole edited list in one write, exactly like the web editor. */
    fun replaceItems(items: List<ChecklistItem>) = write(sheet.value.withItems(items))

    fun setPair(pair: String) = write(sheet.value.copy(pair = pair))

    fun setSetup(setup: String) = write(sheet.value.copy(setup = setup))

    fun setTimeframe(timeframe: String) = write(sheet.value.copy(timeframe = timeframe))

    /** Clears the ticks and keeps the plan: the same reset the browser offers. */
    fun reset() = write(sheet.value.copy(checked = emptySet()))
}

/**
 * The pre-trade sheet as a *section*: no scroll container of its own and, when the
 * Markets page prints the heading, no page title either.
 *
 * The sheet is the user's, and the screen has to say so. Editing used to hide behind a
 * 9.5sp "EDIT" written in the muted colour — it looked like part of the label, so
 * nobody found it, and the only way to add a question was to find that word first and
 * then a per-group "+ Add a question" underneath it. Now:
 *
 *  * **Add** is a card of its own under the score, open all the time — a field, a group
 *    to file the question under, and a bank of eleven suggestions a tap away.
 *  * **Edit** is a bordered button beside the title. While it is on, every question
 *    carries a pencil and a red bin, and the labels are no longer just labels.
 *  * **Remove** is immediate — and undoable, because a list you cannot get back is a
 *    list you are afraid to prune.
 */
@Composable
fun ChecklistSection(viewModel: ChecklistViewModel = viewModel(), showHeader: Boolean = true) {
    val palette = Dossier.colors
    val state by viewModel.sheet.collectAsStateCompat()
    val setups by viewModel.setups.collectAsStateCompat()
    val pairFallback = TRACKED_PAIRS.firstOrNull()?.pair.orEmpty()
    val view = PreTradeChecklist.view(state, pairFallback)

    var pairOpen by remember { mutableStateOf(false) }
    var planOpen by remember { mutableStateOf(false) }
    var setupDraft by remember(state.setup) { mutableStateOf(state.setup) }

    // The editor's own state: the mode, the question being renamed, what can be put
    // back, and the draft that is about to become a question.
    var editorOpen by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (showHeader) {
                    SectionLabel(rune = "𐰔", text = "Pre-trade checklist", modifier = Modifier.weight(1f))
                } else {
                    Spacer(Modifier.weight(1f))
                }
                SheetAction(label = "EDIT LIST", icon = "pencil", active = editorOpen) {
                    editorOpen = true
                }
                Spacer(Modifier.width(6.dp))
                SheetAction(label = "RESET", icon = "refresh", active = false) { viewModel.reset() }
            }
            if (showHeader) {
                Text(
                    "Before you enter",
                    fontFamily = Dossier.fonts.fraunces,
                    fontWeight = FontWeight.Bold,
                    fontSize = 27.sp,
                    color = palette.bone,
                )
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box {
                    Chip(view.pairLabel) { pairOpen = true }
                    DropdownMenu(expanded = pairOpen, onDismissRequest = { pairOpen = false }) {
                        TRACKED_PAIRS.forEach { meta ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        meta.pair,
                                        fontFamily = Dossier.fonts.jetbrainsMono,
                                        fontSize = 12.sp,
                                        color = palette.bone,
                                    )
                                },
                                onClick = { viewModel.setPair(meta.pair); pairOpen = false },
                            )
                        }
                    }
                }
                Box {
                    Chip(view.setupLabel) { planOpen = true }
                    DropdownMenu(expanded = planOpen, onDismissRequest = { planOpen = false }) {
                        setups.forEach { name ->
                            DropdownMenuItem(
                                text = {
                                    Text(name, fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 12.sp, color = palette.bone)
                                },
                                onClick = { viewModel.setSetup(name); setupDraft = name; planOpen = false },
                            )
                        }
                        PreTradeChecklist.TIMEFRAMES.forEach { timeframe ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        timeframe,
                                        fontFamily = Dossier.fonts.jetbrainsMono,
                                        fontSize = 12.sp,
                                        color = palette.muted,
                                    )
                                },
                                onClick = { viewModel.setTimeframe(timeframe); planOpen = false },
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            DossierTextField(
                value = setupDraft,
                onValueChange = { value -> setupDraft = value; viewModel.setSetup(value.take(40)) },
                label = "Setup",
                placeholder = "e.g. BOS retest",
            )
            Spacer(Modifier.height(12.dp))
            ScoreCard(done = view.done, total = view.total, ready = view.ready)
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            view.groups.forEach { group ->
                DossierCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        MonoLabel(group.title, palette.dim, Modifier.weight(1f))
                        Text(
                            "${group.done} / ${group.items.size}",
                            fontFamily = Dossier.fonts.jetbrainsMono,
                            fontSize = 9.5.sp,
                            color = palette.muted,
                        )
                    }
                    group.items.forEach { item ->
                        CheckRow(
                            label = item.label,
                            checked = item.id in group.checked,
                            onToggle = { viewModel.toggle(item.id) },
                        )
                    }
                    if (group.items.isEmpty()) {
                        Text(
                            "No questions in this group yet.",
                            fontFamily = Dossier.fonts.inter,
                            fontSize = 12.sp,
                            color = palette.dim,
                            modifier = Modifier.padding(vertical = 6.dp),
                        )
                    }
                }
            }
        }

        if (!state.isDefault) {
            Text(
                "Restore the default nine",
                Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .border(1.dp, palette.lineStrong, RoundedCornerShape(6.dp))
                    .clickable { viewModel.restoreDefaults() }
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                fontFamily = Dossier.fonts.jetbrainsMono,
                fontSize = 9.5.sp,
                letterSpacing = 0.6.sp,
                color = palette.bone,
            )
        }

        if (editorOpen) {
            ChecklistEditorDialog(
                state = state,
                onDismiss = { editorOpen = false },
                onSave = { items ->
                    viewModel.replaceItems(items)
                    editorOpen = false
                },
                onRestore = {
                    viewModel.restoreDefaults()
                    editorOpen = false
                },
            )
        }

        Column {
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(palette.line.copy(alpha = 0.45f))
                    .padding(vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    if (view.remaining == 0) "SHEET COMPLETE"
                    else "${view.remaining} LEFT TO CHECK",
                    fontFamily = Dossier.fonts.jetbrainsMono,
                    fontSize = 10.sp,
                    letterSpacing = 1.6.sp,
                    // A wash needs a colour that survives it, not `muted` on `line`.
                    color = palette.bone,
                )
            }
            Spacer(Modifier.height(18.dp))
        }
    }
}

/** A question that was just removed, and where it came from. */

/** One control in the sheet's header: a drawn icon and a word, inside a real border. */
@Composable
private fun SheetAction(label: String, icon: String, active: Boolean, onClick: () -> Unit) {
    val palette = Dossier.colors
    Row(
        Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(if (active) palette.accent.copy(alpha = 0.16f) else Color.Transparent)
            .border(1.dp, if (active) palette.accent else palette.lineStrong, RoundedCornerShape(6.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LineIcon(icon, size = 12.dp, tint = if (active) palette.accent else palette.muted)
        Spacer(Modifier.width(5.dp))
        Text(
            label,
            fontFamily = Dossier.fonts.jetbrainsMono,
            fontSize = 9.sp,
            letterSpacing = 1.sp,
            color = if (active) palette.bone else palette.muted,
            maxLines = 1,
        )
    }
}

/** The add section's commit button: filled when it can be pressed, quiet when not. */
@Composable
private fun AddButton(enabled: Boolean, onClick: () -> Unit) {
    val palette = Dossier.colors
    Row(
        Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(if (enabled) palette.up else palette.line.copy(alpha = 0.5f))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LineIcon("plus", size = 13.dp, tint = if (enabled) palette.bg else palette.muted)
        Spacer(Modifier.width(6.dp))
        Text(
            "ADD",
            fontFamily = Dossier.fonts.jetbrainsMono,
            fontSize = 9.5.sp,
            letterSpacing = 1.sp,
            color = if (enabled) palette.bg else palette.muted,
        )
    }
}

/**
 * One question. Ticking it fills the box, fades the label and draws a red line
 * *through* the text — the line grows from left to right over 240 ms so the eye
 * follows which row was just answered.
 *
 * In edit mode the same row carries its own pencil and bin, and the label becomes a
 * field in place: the question is reworded where it stands, not in a dialog that has
 * to be dismissed before you can see the result.
 */
@Composable
private fun CheckRow(
    label: String,
    checked: Boolean,
    onToggle: () -> Unit,
) {
    val palette = Dossier.colors
    val tick by animateFloatAsState(
        targetValue = if (checked) 1f else 0f,
        animationSpec = tween(durationMillis = 240),
        label = "tick",
    )
    val boxColor by animateColorAsState(
        targetValue = if (checked) palette.up else Color.Transparent,
        animationSpec = tween(durationMillis = 200),
        label = "box",
    )
    val borderColor by animateColorAsState(
        targetValue = if (checked) palette.up else palette.lineStrong,
        animationSpec = tween(durationMillis = 200),
        label = "border",
    )
    val labelColor by animateColorAsState(
        targetValue = if (checked) palette.muted else palette.bone,
        animationSpec = tween(durationMillis = 240),
        label = "label",
    )
    val strike = palette.red
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(4.dp))
            .clickable(onClick = onToggle)
            .padding(vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(20.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(boxColor)
                .border(1.dp, borderColor, RoundedCornerShape(6.dp)),
            contentAlignment = Alignment.Center,
        ) {
            if (tick > 0.01f) {
                Icon(
                    Icons.Filled.Check,
                    contentDescription = null,
                    tint = palette.bg,
                    modifier = Modifier.size(14.dp),
                )
            }
        }
        Spacer(Modifier.width(10.dp))
        Text(
            label,
            fontFamily = Dossier.fonts.inter,
            fontSize = 13.sp,
            lineHeight = 18.sp,
            color = labelColor,
            modifier = Modifier
                .weight(1f)
                .drawWithContent {
                    drawContent()
                    if (tick > 0.01f) {
                        val y = size.height / 2f
                        drawLine(
                            color = strike,
                            start = Offset(0f, y),
                            end = Offset(size.width * tick, y),
                            strokeWidth = 1.5.dp.toPx(),
                        )
                    }
                },
        )
    }
}

/**
 * The list editor — same structure as the web dialog: every group, every question
 * as a field with a bin, a new-question line per group, and one Save for the lot.
 */
@Composable
private fun ChecklistEditorDialog(
    state: ChecklistState,
    onDismiss: () -> Unit,
    onSave: (List<ChecklistItem>) -> Unit,
    onRestore: () -> Unit,
) {
    val palette = Dossier.colors
    val groups = remember(state) {
        PreTradeChecklist.GROUPS.map { group ->
            group.id to state.items.filter { it.group == group.id }.toMutableList()
        }.toMap()
    }
    var revision by remember { mutableStateOf(0) }
    val drafts = remember { PreTradeChecklist.GROUP_IDS.associateWith { "" }.toMutableMap() }
    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(palette.panel)
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SectionLabel(rune = "𐰔", text = "The questions on this sheet")
            PreTradeChecklist.GROUPS.forEach { group ->
                val items = if (revision >= 0) groups[group.id].orEmpty() else emptyList()
                MonoLabel(group.title, palette.dim)
                items.forEachIndexed { index, item ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) {
                            DossierTextField(
                                value = item.label,
                                onValueChange = { value ->
                                    items[index] = item.copy(label = value.take(PreTradeChecklist.MAX_LABEL))
                                    revision++
                                },
                                label = "Question",
                            )
                        }
                        Spacer(Modifier.width(6.dp))
                        RowIcon("trash", "Remove this question", palette.red) {
                            items.removeAt(index)
                            revision++
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) {
                        DossierTextField(
                            value = drafts[group.id].orEmpty(),
                            onValueChange = { drafts[group.id] = it.take(PreTradeChecklist.MAX_LABEL); revision++ },
                            label = "New question",
                            placeholder = "e.g. Volume agrees with the break",
                        )
                    }
                    Spacer(Modifier.width(6.dp))
                    RowIcon("plus", "Add this question", palette.up) {
                        val label = drafts[group.id].orEmpty().trim()
                        if (label.isNotBlank()) {
                            items.add(ChecklistItem(ChecklistState.newItemId(state.items + items), label, group.id))
                            drafts[group.id] = ""
                            revision++
                        }
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DossierButton("Cancel", onDismiss, variant = ButtonVariant.GHOST, modifier = Modifier.weight(1f))
                DossierButton("Restore defaults", onRestore, variant = ButtonVariant.GHOST, modifier = Modifier.weight(1f))
                DossierButton("Save list", {
                    revision
                    onSave(PreTradeChecklist.GROUP_IDS.flatMap { groups[it].orEmpty() })
                }, modifier = Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun RowIcon(name: String, description: String, tint: Color, onClick: () -> Unit) {
    Box(
        Modifier
            .size(32.dp)
            .clip(RoundedCornerShape(6.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        LineIcon(name, size = 15.dp, tint = tint, modifier = Modifier.semanticsDescription(description))
    }
}

/** Spoken label for an icon-only control: a drawing has no text for a screen reader. */
private fun Modifier.semanticsDescription(description: String): Modifier =
    this.then(Modifier.semantics { contentDescription = description })

@Composable
private fun <T> kotlinx.coroutines.flow.StateFlow<T>.collectAsStateCompat() = this.collectAsState()

/** The score, the verdict pill and the progress bar. */
@Composable
private fun ScoreCard(done: Int, total: Int, ready: Boolean) {
    val palette = Dossier.colors
    DossierCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "$done",
                fontFamily = Dossier.fonts.fraunces,
                fontWeight = FontWeight.Bold,
                fontSize = 34.sp,
                color = palette.bone,
            )
            Spacer(Modifier.width(4.dp))
            Text(
                "/ $total",
                fontFamily = Dossier.fonts.jetbrainsMono,
                fontSize = 15.sp,
                color = palette.muted,
                modifier = Modifier.weight(1f),
            )
            Row(
                Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(if (ready) palette.up.copy(alpha = 0.2f) else palette.line.copy(alpha = 0.6f))
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .size(5.dp)
                        .clip(CircleShape)
                        .background(if (ready) palette.up else palette.muted)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    if (ready) "READY" else "NOT READY",
                    fontFamily = Dossier.fonts.jetbrainsMono,
                    fontSize = 9.sp,
                    letterSpacing = 1.2.sp,
                    color = if (ready) palette.bone else palette.muted,
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(palette.line.copy(alpha = 0.6f))
        ) {
            Box(
                Modifier
                    .fillMaxWidth(fraction = if (total == 0) 0f else done.toFloat() / total)
                    .height(6.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(if (ready) palette.up else palette.bone)
            )
        }
    }
}

/** The pair / plan chips under the title. */
@Composable
private fun Chip(text: String, onClick: () -> Unit) {
    val palette = Dossier.colors
    Box(
        Modifier
            .clip(RoundedCornerShape(999.dp))
            .border(1.dp, palette.lineStrong, RoundedCornerShape(999.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
    ) {
        Text(
            text,
            fontFamily = Dossier.fonts.jetbrainsMono,
            fontSize = 11.sp,
            color = palette.bone,
        )
    }
}
