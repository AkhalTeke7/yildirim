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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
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
import com.pricealert.dossier.data.checklist.ChecklistState
import com.pricealert.dossier.data.checklist.PreTradeChecklist
import com.pricealert.dossier.ui.components.DossierCard
import com.pricealert.dossier.ui.components.DossierTextField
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

    fun removeItem(itemId: String) = write(sheet.value.removeItem(itemId))

    fun restoreDefaults() = write(sheet.value.restoreDefaults())

    fun setPair(pair: String) = write(sheet.value.copy(pair = pair))

    fun setSetup(setup: String) = write(sheet.value.copy(setup = setup))

    fun setTimeframe(timeframe: String) = write(sheet.value.copy(timeframe = timeframe))

    /** Clears the ticks and keeps the plan: the same reset the browser offers. */
    fun reset() = write(sheet.value.copy(checked = emptySet()))
}

/**
 * The pre-trade sheet as a *section*: no scroll container of its own and, when the
 * Markets page prints the heading, no page title either. The edit controls stay
 * visible either way — they are actions, not a heading.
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
    // Editing the sheet's own questions: which group is taking a new one, and the
    // half-typed label. Nothing here is saved until the tick of a button.
    var editing by remember { mutableStateOf(false) }
    var addingTo by remember { mutableStateOf<String?>(null) }
    var addDraft by remember { mutableStateOf("") }

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (showHeader) {
                    SectionLabel(rune = "𐰔", text = "Pre-trade checklist", modifier = Modifier.weight(1f))
                } else {
                    Spacer(Modifier.weight(1f))
                }
                Text(
                    if (editing) "DONE" else "EDIT",
                    Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .clickable {
                            editing = !editing
                            addingTo = null
                            addDraft = ""
                        }
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    fontFamily = Dossier.fonts.jetbrainsMono,
                    fontSize = 9.5.sp,
                    letterSpacing = 1.sp,
                    color = if (editing) palette.bone else palette.muted,
                )
                Text(
                    "RESET",
                    Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .clickable { viewModel.reset() }
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    fontFamily = Dossier.fonts.jetbrainsMono,
                    fontSize = 9.5.sp,
                    letterSpacing = 1.sp,
                    color = palette.muted,
                )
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

        Column {
            view.groups.forEach { group ->
                DossierCard(Modifier.padding(bottom = 10.dp)) {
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
                            editing = editing,
                            onToggle = { viewModel.toggle(item.id) },
                            onRemove = { viewModel.removeItem(item.id) },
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
                    if (editing) {
                        if (addingTo == group.id) {
                            Row(
                                Modifier.fillMaxWidth().padding(top = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(Modifier.weight(1f)) {
                                    DossierTextField(
                                        value = addDraft,
                                        onValueChange = { addDraft = it.take(PreTradeChecklist.MAX_LABEL) },
                                        label = "New question",
                                        placeholder = "e.g. Volume agrees with the break",
                                    )
                                }
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    "ADD",
                                    Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(palette.up)
                                        .clickable {
                                            if (addDraft.isNotBlank()) {
                                                viewModel.addItem(group.id, addDraft)
                                                addDraft = ""
                                                addingTo = null
                                            }
                                        }
                                        .padding(horizontal = 12.dp, vertical = 9.dp),
                                    fontFamily = Dossier.fonts.jetbrainsMono,
                                    fontSize = 9.5.sp,
                                    letterSpacing = 1.sp,
                                    color = palette.bg,
                                )
                            }
                        } else {
                            Text(
                                "+ Add a question",
                                Modifier
                                    .clip(RoundedCornerShape(4.dp))
                                    .clickable {
                                        addingTo = group.id
                                        addDraft = ""
                                    }
                                    .padding(vertical = 8.dp),
                                fontFamily = Dossier.fonts.jetbrainsMono,
                                fontSize = 10.sp,
                                letterSpacing = 0.6.sp,
                                color = palette.muted,
                            )
                        }
                    }
                }
            }
            if (editing && view.total < PreTradeChecklist.MAX_ITEMS) {
                Text(
                    "${view.total} of ${view.limit} questions",
                    fontFamily = Dossier.fonts.jetbrainsMono,
                    fontSize = 9.5.sp,
                    color = palette.dim,
                )
            }
            if (editing && !state.isDefault) {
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
                    color = palette.muted,
                )
            }
            Spacer(Modifier.height(18.dp))
        }
    }
}

/**
 * One question. Ticking it fills the box, fades the label and draws a red line
 * *through* the text — the line grows from left to right over 240 ms so the eye
 * follows which row was just answered.
 */
@Composable
private fun CheckRow(
    label: String,
    checked: Boolean,
    editing: Boolean,
    onToggle: () -> Unit,
    onRemove: () -> Unit,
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
                    tint = palette.bg.copy(alpha = tick.coerceIn(0f, 1f)),
                    modifier = Modifier.size(13.dp),
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Text(
            label,
            modifier = Modifier.weight(1f).drawWithContent {
                drawContent()
                if (tick > 0f) {
                    val y = size.height * 0.55f
                    drawLine(
                        color = strike.copy(alpha = tick.coerceIn(0f, 1f)),
                        start = Offset(0f, y),
                        end = Offset(size.width * tick.coerceIn(0f, 1f), y),
                        strokeWidth = 1.6.dp.toPx(),
                    )
                }
            },
            fontFamily = Dossier.fonts.inter,
            fontSize = 13.sp,
            lineHeight = 18.sp,
            color = labelColor,
        )
        if (editing) {
            Spacer(Modifier.width(8.dp))
            Box(
                Modifier
                    .size(26.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(onClick = onRemove),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Filled.Close,
                    contentDescription = "Remove question",
                    tint = palette.red,
                    modifier = Modifier.size(14.dp),
                )
            }
        }
    }
}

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
