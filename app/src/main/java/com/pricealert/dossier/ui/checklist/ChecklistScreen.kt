package com.pricealert.dossier.ui.checklist
import com.pricealert.dossier.ui.theme.corner

import com.pricealert.dossier.ui.components.BentoIcon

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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import com.pricealert.dossier.ui.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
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
import androidx.compose.ui.platform.LocalFocusManager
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
import com.pricealert.dossier.data.checklist.ChecklistCategory
import com.pricealert.dossier.data.checklist.ChecklistState
import com.pricealert.dossier.data.checklist.PreTradeChecklist
import com.pricealert.dossier.ui.components.ButtonVariant
import com.pricealert.dossier.ui.components.DossierButton
import com.pricealert.dossier.ui.components.DossierCard
import com.pricealert.dossier.ui.components.DossierTextField
import com.pricealert.dossier.ui.components.LineIcon
import com.pricealert.dossier.ui.components.MonoLabel
import com.pricealert.dossier.ui.components.SectionLabel
import com.pricealert.dossier.ui.components.SpotlightDropdownMenuItem
import com.pricealert.dossier.ui.theme.Dossier
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * The pre-trade sheet, saved in settings so the browser sees the same answers.
 *
 * A tick is written straight through: there is no "save" button, because the point
 * of the list is that it is answered while the trade is being planned.
 */
class ChecklistViewModel(app: Application) : AndroidViewModel(app) {
    private val container = app as PriceAlertApp
    private val pairFallback = TRACKED_PAIRS.firstOrNull()?.pair.orEmpty()

    /**
     * A tick paints from here until the store confirms it.
     *
     * DataStore is fast, but it is still a write and a re-emit, and the sheet is
     * the one screen where a tap has to feel like a tap. The mode holds the
     * checked set the user just asked for; [sheet] prefers it while it differs
     * from what is stored, then drops it once the write lands.
     */
    private val quickChecks = MutableStateFlow<Set<String>?>(null)
    private var writeToken = 0
    private val checklistWrites = Mutex()

    val settings: StateFlow<AppSettings> = container.settings.settings
        .stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())

    val sheet: StateFlow<ChecklistState> =
        combine(settings, quickChecks) { stored, quick ->
            val decoded = ChecklistState.decode(stored.checklist, pairFallback)
            if (quick == null || quick == decoded.checked) decoded else decoded.copy(checked = quick)
        }.stateIn(viewModelScope, SharingStarted.Eagerly, ChecklistState(pair = pairFallback))

    val setups: StateFlow<List<String>> = container.db.journalStrategyDao().observeAll()
        .map { rows -> rows.map { it.name } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private suspend fun update(transform: (ChecklistState) -> ChecklistState): String {
        var committed = ""
        checklistWrites.withLock {
            container.settings.updateChecklist { raw ->
                transform(ChecklistState.decode(raw, pairFallback)).encode().also { committed = it }
            }
        }
        return committed
    }

    private fun write(transform: (ChecklistState) -> ChecklistState) = viewModelScope.launch { update(transform) }

    private fun writeChecks(next: Set<String>, transform: (ChecklistState) -> ChecklistState) {
        val token = ++writeToken
        quickChecks.value = next
        viewModelScope.launch {
            val committed = runCatching { update(transform) }.getOrNull()
            // DataStore's eager StateFlow may lag the completed edit. Keep the
            // optimistic value until it has observed this commit; a bounded wait
            // also permits a newer browser write that overtakes this emission.
            if (committed != null) withTimeoutOrNull(500) {
                settings.first { it.checklist == committed }
            }
            if (token == writeToken) quickChecks.value = null
        }
    }

    /** Paint immediately, while transactions preserve the order of rapid taps. */
    fun toggle(itemId: String) {
        val current = quickChecks.value ?: sheet.value.checked
        val next = if (itemId in current) current - itemId else current + itemId
        writeChecks(next) { state ->
            state.copy(checked = if (itemId in next) state.checked + itemId else state.checked - itemId)
        }
    }
    fun restoreDefaults() = write { it.restoreDefaults() }
    fun replaceSheet(groups: List<ChecklistCategory>, items: List<ChecklistItem>) = write { it.withSheet(groups, items) }
    fun setPlan(pair: String, setup: String, timeframe: String) = write { it.copy(pair = pair, setup = setup, timeframe = timeframe) }
    fun setPair(pair: String) = write { it.copy(pair = pair) }
    fun setSetup(setup: String) = write { it.copy(setup = setup) }
    fun setTimeframe(timeframe: String) = write { it.copy(timeframe = timeframe) }
    fun reset() = writeChecks(emptySet()) { it.copy(checked = emptySet()) }
}

/**
 * The pre-trade sheet as a *section*: no scroll container of its own and, when the
 * Markets page prints the heading, no page title either.
 *
 * The sheet is the user's. **Edit list** opens one dialog with the same structure
 * as the web editor: every group, every question as a field with a bin, a new-question
 * line per group, and one **Save list** for the whole sheet. There is no external
 * add-question card and no inline rename mode.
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
                    Chip(view.pairLabel) { pairOpen = !pairOpen }
                    DropdownMenu(expanded = pairOpen, onDismissRequest = { pairOpen = false }) {
                        val spotlight = remember { mutableStateOf(-1) }
                        TRACKED_PAIRS.forEachIndexed { index, meta ->
                            SpotlightDropdownMenuItem(
                                index = index,
                                spotlight = spotlight,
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
                    Chip(view.setupLabel) { planOpen = !planOpen }
                    DropdownMenu(expanded = planOpen, onDismissRequest = { planOpen = false }) {
                        val spotlight = remember { mutableStateOf(-1) }
                        setups.forEachIndexed { index, name ->
                            SpotlightDropdownMenuItem(
                                index = index,
                                spotlight = spotlight,
                                text = { Text(name, fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 12.sp, color = palette.bone) },
                                onClick = { viewModel.setSetup(name); setupDraft = name; planOpen = false },
                            )
                        }
                        PreTradeChecklist.TIMEFRAMES.forEachIndexed { index, timeframe ->
                            SpotlightDropdownMenuItem(
                                index = setups.size + index,
                                spotlight = spotlight,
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
            view.groups.forEach { group -> key(group.id) {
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
                    group.items.forEach { item -> key(item.id) {
                        CheckRow(
                            label = item.label,
                            checked = item.id in group.checked,
                            onToggle = { viewModel.toggle(item.id) },
                        )
                    } }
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
            } }
        }

        if (!state.isDefault) {
            Text(
                "Restore the default nine",
                Modifier
                    .clip(Dossier.corner(6.dp))
                    .border(1.dp, palette.lineStrong, Dossier.corner(6.dp))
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
                onSave = { groups, items ->
                    viewModel.replaceSheet(groups, items)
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
                    .clip(Dossier.corner(8.dp))
                    .background(palette.line.copy(alpha = 0.45f))
                    .padding(vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    if (view.ready) "SHEET COMPLETE"
                    else if (view.total == 0) "NO QUESTIONS"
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

/** One control in the sheet's header: a drawn icon and a word, inside a real border. */
@Composable
private fun SheetAction(label: String, icon: String, active: Boolean, onClick: () -> Unit) {
    val palette = Dossier.colors
    Row(
        Modifier
            .clip(Dossier.corner(6.dp))
            .background(if (active) palette.accent.copy(alpha = 0.16f) else Color.Transparent)
            .border(1.dp, if (active) palette.accent else palette.lineStrong, Dossier.corner(6.dp))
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
            .clip(Dossier.corner(4.dp))
            .clickable(onClick = onToggle)
            .padding(vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(20.dp)
                .clip(Dossier.corner(6.dp))
                .background(boxColor)
                .border(1.dp, borderColor, Dossier.corner(6.dp)),
            contentAlignment = Alignment.Center,
        ) {
            if (tick > 0.01f) {
                BentoIcon(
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
private data class ChecklistEditorGroup(
    val id: String,
    val title: String,
    val items: List<ChecklistItem>,
    val draft: String = "",
)

@Composable
private fun ChecklistEditorDialog(
    state: ChecklistState,
    onDismiss: () -> Unit,
    onSave: (List<ChecklistCategory>, List<ChecklistItem>) -> Unit,
    onRestore: () -> Unit,
) {
    val palette = Dossier.colors
    val focusManager = LocalFocusManager.current
    val scroll = rememberScrollState()
    var groups by remember {
        mutableStateOf(state.groups.map { group ->
            ChecklistEditorGroup(group.id, group.title, state.items.filter { it.group == group.id })
        })
    }
    var newGroup by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var pendingDelete by remember { mutableStateOf<ChecklistEditorGroup?>(null) }
    val allItems = groups.flatMap { it.items }

    fun replace(group: ChecklistEditorGroup) {
        groups = groups.map { if (it.id == group.id) group else it }
    }

    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier.fillMaxWidth().clip(Dossier.corner(12.dp)).background(palette.panel)
                .verticalScroll(scroll).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SectionLabel(rune = "𐰔", text = "Edit plan")
            groups.forEach { group -> key(group.id) {
                var expanded by remember { mutableStateOf(group.id == state.groups.firstOrNull()?.id || group.items.isEmpty()) }
                Column(Modifier.fillMaxWidth().border(1.dp, palette.line, Dossier.corner(10.dp)).padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(Modifier.fillMaxWidth().clickable { expanded = !expanded }.padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(group.title.ifBlank { "Untitled group" }, modifier = Modifier.weight(1f),
                        fontFamily = Dossier.fonts.inter, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = palette.bone)
                    Text("${group.items.size} checks  ${if (expanded) "−" else "+"}", fontSize = 12.sp, color = palette.dim)
                }
                if (expanded) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) {
                        DossierTextField(
                            value = group.title,
                            onValueChange = { replace(group.copy(title = it.take(PreTradeChecklist.MAX_LABEL))); error = null },
                            label = "Group name",
                        )
                    }
                    Spacer(Modifier.width(6.dp))
                    RowIcon("trash", "Remove group", palette.red) {
                        focusManager.clearFocus()
                        pendingDelete = group
                    }
                }
                group.items.forEach { item -> key(item.id) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) {
                            DossierTextField(
                                value = item.label,
                                onValueChange = { value -> replace(group.copy(items = group.items.map {
                                    if (it.id == item.id) it.copy(label = value.take(PreTradeChecklist.MAX_LABEL)) else it
                                })) },
                                label = "Question",
                            )
                        }
                        Spacer(Modifier.width(6.dp))
                        RowIcon("trash", "Remove this question", palette.red) {
                            focusManager.clearFocus()
                            replace(group.copy(items = group.items.filterNot { it.id == item.id }))
                        }
                    }
                } }
                if (group.items.isEmpty()) Text("No questions in this group yet.", fontFamily = Dossier.fonts.inter,
                    fontSize = 12.sp, color = palette.dim)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) {
                        DossierTextField(
                            value = group.draft,
                            onValueChange = { replace(group.copy(draft = it.take(PreTradeChecklist.MAX_LABEL))) },
                            label = "New question", placeholder = "e.g. Volume agrees with the break",
                        )
                    }
                    Spacer(Modifier.width(6.dp))
                    RowIcon("plus", "Add this question", palette.up) {
                        val label = group.draft.trim()
                        if (label.isNotBlank() && allItems.size < PreTradeChecklist.MAX_ITEMS) {
                            val item = ChecklistItem(ChecklistState.newItemId(allItems), label, group.id)
                            replace(group.copy(items = group.items + item, draft = ""))
                            focusManager.clearFocus()
                        }
                    }
                }
                }
                }
            } }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) {
                    DossierTextField(value = newGroup, onValueChange = { newGroup = it.take(PreTradeChecklist.MAX_LABEL) },
                        label = "New group", placeholder = "e.g. Psychology")
                }
                Spacer(Modifier.width(6.dp))
                RowIcon("plus", "Add group", palette.up) {
                    val title = newGroup.trim()
                    if (title.isNotEmpty() && groups.size < PreTradeChecklist.MAX_GROUPS) {
                        val id = "g" + java.util.UUID.randomUUID().toString().replace("-", "")
                        groups = groups + ChecklistEditorGroup(id, title, emptyList())
                        newGroup = ""
                        focusManager.clearFocus()
                    }
                }
            }
            if (allItems.size >= PreTradeChecklist.MAX_ITEMS) Text("The sheet is full — remove a question to add another.",
                fontFamily = Dossier.fonts.inter, fontSize = 11.5.sp, color = palette.muted)
            if (groups.size >= PreTradeChecklist.MAX_GROUPS) Text("Maximum number of groups reached.",
                fontFamily = Dossier.fonts.inter, fontSize = 11.5.sp, color = palette.muted)
            error?.let { Text(it, fontFamily = Dossier.fonts.inter, fontSize = 11.5.sp, color = palette.red) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DossierButton("Cancel", onDismiss, variant = ButtonVariant.GHOST, modifier = Modifier.weight(1f))
                DossierButton("Restore defaults", onRestore, variant = ButtonVariant.GHOST, modifier = Modifier.weight(1f))
            }
            DossierButton("Save list", {
                    if (groups.any { it.title.isBlank() }) error = "Every group needs a name."
                    else onSave(groups.map { ChecklistCategory(it.id, it.title.trim()) }, allItems.filter { it.label.isNotBlank() })
                }, modifier = Modifier.fillMaxWidth())
        }
        pendingDelete?.let { group ->
            AlertDialog(
                onDismissRequest = { pendingDelete = null },
                title = { Text("Remove group?") },
                text = { Text("Remove ${group.title} and its ${group.items.size} question(s)? Their ticks will also be removed when you save.") },
                confirmButton = { TextButton(onClick = {
                    groups = groups.filterNot { it.id == group.id }
                    pendingDelete = null
                }) { Text("Remove") } },
                dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text("Cancel") } },
            )
        }
    }
}

@Composable
private fun RowIcon(name: String, description: String, tint: Color, onClick: () -> Unit) {
    Box(
        Modifier
            .size(32.dp)
            .clip(Dossier.corner(6.dp))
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
                    .clip(Dossier.corner(999.dp))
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
                .clip(Dossier.corner(999.dp))
                .background(palette.line.copy(alpha = 0.6f))
        ) {
            Box(
                Modifier
                    .fillMaxWidth(fraction = if (total == 0) 0f else done.toFloat() / total)
                    .height(6.dp)
                    .clip(Dossier.corner(999.dp))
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
            .clip(Dossier.corner(999.dp))
            .border(1.dp, palette.lineStrong, Dossier.corner(999.dp))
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
