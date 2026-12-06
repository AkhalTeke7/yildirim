package com.pricealert.dossier.ui.indicators
import com.pricealert.dossier.ui.theme.corner

import com.pricealert.dossier.ui.components.BentoIcon

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import com.pricealert.dossier.ui.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.text.BasicTextField
import com.pricealert.dossier.data.db.ChartIndicatorEntity
import com.pricealert.dossier.data.db.IndicatorScriptEntity
import com.pricealert.dossier.data.indicators.IndicatorSettings
import com.pricealert.dossier.pine.PineCompatibility
import com.pricealert.dossier.pine.PineInputKind
import com.pricealert.dossier.pine.PineInputSpec
import com.pricealert.dossier.ui.components.ButtonVariant
import com.pricealert.dossier.ui.components.DossierButton
import com.pricealert.dossier.ui.components.DossierCard
import com.pricealert.dossier.ui.components.DossierTextField
import com.pricealert.dossier.ui.components.MonoLabel
import com.pricealert.dossier.ui.theme.Dossier
import kotlinx.coroutines.launch

private enum class IndicatorsTab { CHART, LIBRARY, ADD }

private data class EditorState(
    val title: String,
    val code: String,
    val scriptId: String? = null,
    val attachmentId: String? = null,
)

/**
 * The indicator platform surface: search, the indicators on this chart, adding
 * new ones (paste / `.pine` file / library) and per-instance settings.
 */
@Composable
internal fun IndicatorsPanel(
    viewModel: IndicatorsViewModel,
    symbol: String,
    interval: String,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = Dossier.colors
    val library by viewModel.library.collectAsState()
    val attached by viewModel.attached.collectAsState()
    val runtimes by viewModel.runtimes.collectAsState()
    val status by viewModel.status.collectAsState()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    var tab by remember { mutableStateOf(IndicatorsTab.CHART) }
    var query by remember { mutableStateOf("") }
    var editor by remember { mutableStateOf<EditorState?>(null) }
    var editorError by remember { mutableStateOf<String?>(null) }
    var showCompatibility by remember { mutableStateOf(false) }
    var expanded by remember { mutableStateOf<String?>(null) }

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val text = runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            }.getOrNull()
            if (text.isNullOrBlank()) {
                editorError = "That file could not be read as text."
            } else {
                val name = uri.lastPathSegment?.substringAfterLast('/')?.substringBeforeLast('.')
                    ?: "Imported indicator"
                editor = EditorState(title = name, code = text)
                editorError = null
            }
        }
    }

    val editorState = editor
    val scrim = if (Dossier.bentoMode) Dossier.bento.page.copy(alpha = 0.94f) else Color(0xF2050403)
    // The panel is a page, not a floating card over a live chart: it eats every
    // touch in the window. Without the explicit `clickable` the scrim was only a
    // colour — a tap in it went through to the chart underneath, which then
    // scrolled and dragged the drawings this panel had just changed.
    Box(
        modifier
            .fillMaxSize()
            .background(scrim)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {},
            )
            // A tap alone is not enough: a vertical swipe on a blank part of the
            // panel cancels the click and the drag goes to the page's LazyColumn,
            // so the chart scrolled behind the panel that was covering it. Holding
            // the pointer stream here — the same guard the admin screens use —
            // stops every gesture from reaching what is underneath.
            .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } }
            .semantics { contentDescription = "Indicator settings" },
    ) {
        Column(
            Modifier
                .fillMaxSize()
                // The panel is a full page, so its own header has to clear the
                // status bar and its last row the gesture bar — the page behind it
                // supplies neither once this Box paints over the whole window.
                .windowInsetsPadding(
                    WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top)
                )
                .padding(top = 6.dp),
        ) {
            if (Dossier.bentoMode) {
                com.pricealert.dossier.ui.bento.BentoCornerHeader(
                    onClose = onClose,
                    label = "Close indicator settings",
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    MonoLabel("PINE PLATFORM", palette.red)
                    Text("Indicators", fontFamily = Dossier.fonts.fraunces,
                        fontSize = 22.sp, color = palette.bone)
                }
            } else {
                // header
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    // A real, labelled close control at the top of the panel — the
                    // old bare glyph was both hard to hit and easy to miss.
                    if (!Dossier.bentoMode) {
                        Row(
                            Modifier
                                .clip(Dossier.corner(6.dp))
                                .background(palette.panel2)
                                .border(1.dp, palette.lineStrong, Dossier.corner(6.dp))
                                .clickable { onClose() }
                                .padding(horizontal = 10.dp, vertical = 7.dp)
                                .semantics { contentDescription = "Close indicator settings" },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            BentoIcon(Icons.Filled.Close, contentDescription = null, tint = palette.bone, modifier = Modifier.size(16.dp))
                            Text(
                                "Close",
                                fontFamily = Dossier.fonts.jetbrainsMono,
                                fontSize = 9.5.sp,
                                letterSpacing = 1.sp,
                                color = palette.bone,
                            )
                        }
                    }
                    Column(Modifier.weight(1f)) {
                        MonoLabel("PINE PLATFORM", palette.red)
                        Text(
                            "Indicators",
                            fontFamily = Dossier.fonts.fraunces,
                            fontSize = 22.sp,
                            color = palette.bone,
                        )
                    }
                }
            }
            Text(
                "$symbol · $interval · ${attached.size} on chart",
                Modifier.padding(horizontal = 16.dp),
                fontFamily = Dossier.fonts.jetbrainsMono,
                fontSize = 9.sp,
                color = palette.dim,
            )
            Spacer(Modifier.height(10.dp))

            if (editorState != null) {
                EditorPanel(
                    state = editorState,
                    errorText = editorError,
                    onDismissError = { editorError = null },
                    onCodeChange = { editor = editorState.copy(code = it) },
                    onTitleChange = { editor = editorState.copy(title = it) },
                    onCheck = {
                        scope.launch {
                            val error = viewModel.validate(editorState.code)
                            editorError = error?.pretty ?: "No errors — the script parsed and ran."
                        }
                    },
                    onSaveOnly = {
                        viewModel.saveToLibrary(editorState.title, editorState.code, editorState.scriptId)
                        editor = null
                    },
                    onAddToChart = {
                        val target = editorState.attachmentId
                        if (target != null) {
                            viewModel.updateCodeById(target, editorState.code)
                        } else {
                            viewModel.attachCode(editorState.title, editorState.code, true)
                        }
                        editor = null
                        tab = IndicatorsTab.CHART
                    },
                    onBack = { editor = null; editorError = null },
                    addLabel = if (editorState.attachmentId != null) "Save to chart" else "Add to chart",
                )
                return@Column
            }

            // tabs
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                TabChip("ON CHART", attached.size, tab == IndicatorsTab.CHART) { tab = IndicatorsTab.CHART }
                Spacer(Modifier.width(6.dp))
                TabChip("LIBRARY", library.size, tab == IndicatorsTab.LIBRARY) { tab = IndicatorsTab.LIBRARY }
                Spacer(Modifier.width(6.dp))
                TabChip("ADD", 0, tab == IndicatorsTab.ADD) { tab = IndicatorsTab.ADD }
            }
            Spacer(Modifier.height(10.dp))

            if (status.isNotBlank()) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        status,
                        Modifier.weight(1f),
                        fontFamily = Dossier.fonts.jetbrainsMono,
                        fontSize = 9.sp,
                        color = palette.up,
                    )
                    Text(
                        "DISMISS",
                        Modifier.clickable { viewModel.clearStatus() }.padding(4.dp),
                        fontFamily = Dossier.fonts.jetbrainsMono,
                        fontSize = 8.sp,
                        color = palette.dim,
                    )
                }
            }

            LazyColumn(
                Modifier.fillMaxSize().padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                when (tab) {
                    IndicatorsTab.CHART -> {
                        if (attached.size > 1) {
                            item { SearchField(query) { query = it } }
                        }
                        val shown = attached.filter {
                            query.isBlank() || it.title.contains(query, ignoreCase = true)
                        }
                        if (attached.isEmpty()) {
                            item {
                                EmptyHint(
                                    "No indicators on this chart yet.",
                                    "Open ADD to paste code, load a .pine file, or pick a saved script.",
                                )
                            }
                        }
                        items(shown, key = { it.id }) { item ->
                            val runtime = runtimes.firstOrNull { it.attachment.id == item.id }
                            AttachedRow(
                                item = item,
                                runtime = runtime,
                                expanded = expanded == item.id,
                                onToggleExpand = { expanded = if (expanded == item.id) null else item.id },
                                onVisible = { visible -> viewModel.setVisible(item, visible) },
                                onRemove = { viewModel.detach(item) },
                                onEdit = {
                                    editor = EditorState(item.title, item.code, item.scriptId, item.id)
                                    editorError = null
                                },
                                onSettings = { settings -> viewModel.updateSettings(item, settings) },
                            )
                        }
                    }
                    IndicatorsTab.LIBRARY -> {
                        item {
                            SearchField(query) { query = it }
                        }
                        val filtered = library.filter {
                            query.isBlank() || it.name.contains(query, ignoreCase = true)
                        }
                        if (filtered.isEmpty()) {
                            item {
                                EmptyHint(
                                    if (library.isEmpty()) "The library is empty." else "No script matches \"$query\".",
                                    "Saved and pasted scripts appear here. Charts keep their own copy.",
                                )
                            }
                        }
                        items(filtered, key = { it.id }) { script ->
                            LibraryRow(
                                script = script,
                                onAdd = {
                                    viewModel.attach(script)
                                    tab = IndicatorsTab.CHART
                                },
                                onDelete = { viewModel.deleteScript(script) },
                                onEdit = {
                                    editor = EditorState(script.name, script.code, script.id, null)
                                    editorError = null
                                },
                            )
                        }
                    }
                    IndicatorsTab.ADD -> {
                        item {
                            DossierCard(Modifier.fillMaxWidth()) {
                                MonoLabel("NEW INDICATOR", palette.red)
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    "Paste Pine Script v5/v6 code, load a .pine or .txt file, or add a saved script from the library.",
                                    fontFamily = Dossier.fonts.inter,
                                    fontSize = 12.sp,
                                    color = palette.muted,
                                )
                                Spacer(Modifier.height(12.dp))
                                DossierButton(
                                    "Paste / write code",
                                    onClick = { editor = EditorState("My indicator", starterSnippet()); editorError = null },
                                    variant = ButtonVariant.BONE,
                                    leadingIcon = Icons.Filled.Add,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                Spacer(Modifier.height(8.dp))
                                DossierButton(
                                    "Load .pine / .txt file",
                                    onClick = { filePicker.launch(arrayOf("*/*")) },
                                    variant = ButtonVariant.GHOST,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                        item {
                            DossierCard(Modifier.fillMaxWidth()) {
                                MonoLabel("COMPATIBILITY", palette.red)
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    "Pine Script is proprietary and cannot run as-is. This app ships its own interpreter for the subset below — it is not full Pine.",
                                    fontFamily = Dossier.fonts.inter,
                                    fontSize = 12.sp,
                                    color = palette.muted,
                                )
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    if (showCompatibility) "HIDE DETAIL" else "SHOW SUPPORTED / UNSUPPORTED",
                                    Modifier.clickable { showCompatibility = !showCompatibility },
                                    fontFamily = Dossier.fonts.jetbrainsMono,
                                    fontSize = 9.sp,
                                    color = palette.bone,
                                )
                                if (showCompatibility) {
                                    Spacer(Modifier.height(8.dp))
                                    MonoLabel("SUPPORTED", palette.up)
                                    PineCompatibility.SUPPORTED.forEach { line ->
                                        Text(
                                            "· $line",
                                            fontFamily = Dossier.fonts.jetbrainsMono,
                                            fontSize = 9.5.sp,
                                            lineHeight = 14.sp,
                                            color = palette.muted,
                                        )
                                    }
                                    Spacer(Modifier.height(8.dp))
                                    MonoLabel("NOT SUPPORTED", palette.red)
                                    PineCompatibility.NOT_SUPPORTED.forEach { line ->
                                        Text(
                                            "· $line",
                                            fontFamily = Dossier.fonts.jetbrainsMono,
                                            fontSize = 9.5.sp,
                                            lineHeight = 14.sp,
                                            color = palette.dim,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                item { Spacer(Modifier.height(24.dp)) }
            }
        }
    }
}

@Composable
private fun TabChip(label: String, count: Int, active: Boolean, onClick: () -> Unit) {
    val palette = Dossier.colors
    Row(
        Modifier
            .clip(Dossier.corner(3.dp))
            .background(if (active) palette.bone else Color.Transparent)
            .border(1.dp, if (active) palette.bone else palette.line, Dossier.corner(3.dp))
            .clickable { onClick() }
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            fontFamily = Dossier.fonts.jetbrainsMono,
            fontSize = 9.sp,
            letterSpacing = 1.sp,
            color = if (active) palette.bg else palette.muted,
        )
        if (count > 0) {
            Spacer(Modifier.width(5.dp))
            Text(
                count.toString(),
                fontFamily = Dossier.fonts.jetbrainsMono,
                fontSize = 9.sp,
                color = if (active) palette.bg else palette.red,
            )
        }
    }
}

@Composable
private fun SearchField(query: String, onChange: (String) -> Unit) {
    val palette = Dossier.colors
    Row(
        Modifier.fillMaxWidth()
            .clip(Dossier.corner(4.dp))
            .background(palette.panel)
            .border(1.dp, palette.line, Dossier.corner(4.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BentoIcon(Icons.Filled.Search, contentDescription = null, tint = palette.dim, modifier = Modifier.size(15.dp))
        Spacer(Modifier.width(8.dp))
        BasicTextField(
            value = query,
            onValueChange = onChange,
            singleLine = true,
            textStyle = TextStyle(
                color = palette.bone,
                fontSize = 12.sp,
                fontFamily = Dossier.fonts.jetbrainsMono,
            ),
            cursorBrush = androidx.compose.ui.graphics.SolidColor(palette.bone),
            modifier = Modifier.weight(1f),
            decorationBox = { inner ->
                if (query.isEmpty()) {
                    Text(
                        "Search indicators",
                        fontFamily = Dossier.fonts.jetbrainsMono,
                        fontSize = 11.sp,
                        color = palette.dim,
                    )
                }
                inner()
            },
        )
    }
}

@Composable
private fun EmptyHint(title: String, body: String) {
    val palette = Dossier.colors
    Column(Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
        Text(title, fontFamily = Dossier.fonts.inter, fontSize = 13.sp, color = palette.bone)
        Spacer(Modifier.height(4.dp))
        Text(body, fontFamily = Dossier.fonts.inter, fontSize = 11.5.sp, color = palette.muted)
    }
}

@Composable
private fun LibraryRow(
    script: IndicatorScriptEntity,
    onAdd: () -> Unit,
    onDelete: () -> Unit,
    onEdit: () -> Unit,
) {
    val palette = Dossier.colors
    Column(
        Modifier.fillMaxWidth()
            .clip(Dossier.corner(5.dp))
            .background(palette.panel)
            .border(1.dp, palette.line, Dossier.corner(5.dp))
            .padding(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    script.name,
                    fontFamily = Dossier.fonts.spaceGrotesk,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                    color = palette.bone,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    "v${script.version} · ${script.code.lineSequence().count()} lines" +
                        if (script.builtIn) " · BUNDLED SAMPLE" else "",
                    fontFamily = Dossier.fonts.jetbrainsMono,
                    fontSize = 8.5.sp,
                    color = palette.dim,
                )
            }
            Text(
                "EDIT",
                Modifier.clickable { onEdit() }.padding(6.dp),
                fontFamily = Dossier.fonts.jetbrainsMono,
                fontSize = 8.5.sp,
                color = palette.muted,
            )
            BentoIcon(
                Icons.Filled.Delete,
                contentDescription = "Delete from library",
                tint = palette.dim,
                modifier = Modifier.size(16.dp).clickable { onDelete() },
            )
        }
        Spacer(Modifier.height(8.dp))
        DossierButton("ADD TO CHART", onClick = onAdd, variant = ButtonVariant.GHOST, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun AttachedRow(
    item: ChartIndicatorEntity,
    runtime: IndicatorRuntime?,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    onVisible: (Boolean) -> Unit,
    onRemove: () -> Unit,
    onEdit: () -> Unit,
    onSettings: (Map<String, String>) -> Unit,
) {
    val palette = Dossier.colors
    val settings = remember(item.settingsJson) { IndicatorSettings.decode(item.settingsJson) }
    var draft by remember(item.settingsJson) { mutableStateOf(settings) }

    Column(
        Modifier.fillMaxWidth()
            .clip(Dossier.corner(5.dp))
            .background(palette.panel)
            .border(1.dp, palette.line, Dossier.corner(5.dp))
            .padding(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    runtime?.title?.ifBlank { item.title } ?: item.title,
                    fontFamily = Dossier.fonts.spaceGrotesk,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                    color = if (item.visible) palette.bone else palette.dim,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    buildString {
                        append("v${runtime?.version ?: 5}")
                        append(" · ")
                        append(if (runtime?.overlay == true) "overlay" else "pane")
                        append(" · ")
                        append(when {
                            runtime == null -> "queued"
                            runtime.hasError -> "error"
                            else -> "${runtime.drawings.boxes.size} boxes · ${runtime.drawings.plots.size} plots"
                        })
                    },
                    fontFamily = Dossier.fonts.jetbrainsMono,
                    fontSize = 8.5.sp,
                    color = if (runtime?.hasError == true) palette.red else palette.dim,
                )
            }
            Switch(checked = item.visible, onCheckedChange = onVisible)
            if ((runtime?.inputs?.size ?: 0) > 0) {
                // A 17 dp glyph next to the switch read as a stray icon: no target
                // ring, no label, wedged against the switch's own padding. The
                // settings control is now its own bordered button with a proper
                // 32 dp hit area and a caret that says it opens something.
                Spacer(Modifier.width(8.dp))
                Row(
                    Modifier
                        .clip(Dossier.corner(6.dp))
                        .background(if (expanded) palette.panel2 else Color.Transparent)
                        .border(1.dp, if (expanded) palette.lineStrong else palette.line, Dossier.corner(6.dp))
                        .clickable { onToggleExpand() }
                        .padding(horizontal = 8.dp, vertical = 6.dp)
                        .semantics { contentDescription = if (expanded) "Hide input settings" else "Show input settings" },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    BentoIcon(
                        Icons.Filled.Settings,
                        contentDescription = null,
                        tint = if (expanded) palette.bone else palette.muted,
                        modifier = Modifier.size(15.dp),
                    )
                    Text(
                        "INPUTS",
                        fontFamily = Dossier.fonts.jetbrainsMono,
                        fontSize = 8.sp,
                        letterSpacing = 0.8.sp,
                        color = if (expanded) palette.bone else palette.muted,
                    )
                }
                Spacer(Modifier.width(8.dp))
            }
            // The remove control keeps its own separated target for the same
            // reason — next to a switch, a bare glyph is an accidental tap.
            Box(
                Modifier
                    .size(32.dp)
                    .clip(Dossier.corner(6.dp))
                    .clickable { onRemove() }
                    .semantics { contentDescription = "Remove from chart" },
                contentAlignment = Alignment.Center,
            ) {
                BentoIcon(Icons.Filled.Delete, contentDescription = null, tint = palette.muted, modifier = Modifier.size(16.dp))
            }
        }

        runtime?.let { run ->
            if (run.hasError) {
                Spacer(Modifier.height(8.dp))
                ErrorCard(
                    line = run.errorLine,
                    column = run.errorColumn,
                    message = run.errorMessage,
                    hint = run.errorHint,
                )
            }
            if (run.warnings.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                run.warnings.take(2).forEach { warning ->
                    Text(
                        "! $warning",
                        fontFamily = Dossier.fonts.jetbrainsMono,
                        fontSize = 8.5.sp,
                        lineHeight = 12.sp,
                        color = palette.muted,
                    )
                }
            }
        }

        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "EDIT CODE",
                Modifier.clickable { onEdit() }.padding(vertical = 4.dp, horizontal = 2.dp),
                fontFamily = Dossier.fonts.jetbrainsMono,
                fontSize = 8.5.sp,
                letterSpacing = 1.sp,
                color = palette.muted,
            )
            Spacer(Modifier.weight(1f))
            Text(
                if (expanded) "HIDE SETTINGS" else "SETTINGS",
                Modifier.clickable { onToggleExpand() }.padding(vertical = 4.dp, horizontal = 2.dp),
                fontFamily = Dossier.fonts.jetbrainsMono,
                fontSize = 8.5.sp,
                letterSpacing = 1.sp,
                color = palette.bone,
            )
        }

        if (expanded) {
            val inputs = runtime?.inputs ?: emptyList()
            Spacer(Modifier.height(6.dp))
            if (inputs.isEmpty()) {
                Text(
                    "This indicator has no adjustable settings.",
                    fontFamily = Dossier.fonts.jetbrainsMono,
                    fontSize = 9.sp,
                    color = palette.dim,
                )
            }
            inputs.groupBy { it.group }.forEach { (group, specs) ->
                val bento = if (Dossier.bentoMode) Dossier.bento else null
                val shape = Dossier.corner(if (bento != null) 20.dp else 12.dp)
                Spacer(Modifier.height(16.dp))
                Column(
                    Modifier.fillMaxWidth().clip(shape)
                        .background(bento?.surface2 ?: palette.panel2)
                        .border(1.dp, bento?.hairline ?: palette.line, shape)
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    MonoLabel(group.ifBlank { "Inputs" }, bento?.inkSoft ?: palette.muted)
                    specs.forEach { spec ->
                        InputControl(
                            spec = spec,
                            value = draft[spec.id] ?: spec.defaultValue,
                            onChange = { value ->
                                draft = draft.toMutableMap().apply { put(spec.id, value) }
                                onSettings(draft)
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ErrorCard(line: Int, column: Int, message: String, hint: String) {
    val palette = Dossier.colors
    Column(
        Modifier.fillMaxWidth()
            .clip(Dossier.corner(4.dp))
            .background(palette.red.copy(alpha = 0.10f))
            .border(1.dp, palette.red.copy(alpha = 0.45f), Dossier.corner(4.dp))
            .padding(10.dp),
    ) {
        Text(
            "ERROR · LINE $line" + if (column > 0) " · COL $column" else "",
            fontFamily = Dossier.fonts.jetbrainsMono,
            fontSize = 9.sp,
            letterSpacing = 1.sp,
            color = palette.red,
        )
        Spacer(Modifier.height(4.dp))
        Text(message, fontFamily = Dossier.fonts.inter, fontSize = 11.5.sp, color = palette.bone)
        if (hint.isNotBlank()) {
            Spacer(Modifier.height(3.dp))
            Text(hint, fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 9.sp, lineHeight = 13.sp, color = palette.muted)
        }
    }
}

@Composable
private fun InputControl(spec: PineInputSpec, value: String, onChange: (String) -> Unit) {
    val palette = Dossier.colors
    val simpleTitle = simpleIndicatorTitle(spec.title)
    var helpOpen by remember(spec.id) { mutableStateOf(false) }
    val help = listOf(
        if (simpleTitle != spec.title) "Script name: ${spec.title}." else "",
        spec.tooltip,
    ).filter { it.isNotBlank() }.joinToString(" ")
    val swatchFallback = if (Dossier.bentoMode) Dossier.bento.inkDim else Color(0xFF787B86L.toInt())
    Column(
        Modifier.fillMaxWidth().padding(vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                simpleTitle,
                Modifier.weight(1f),
                fontFamily = Dossier.fonts.inter,
                fontSize = 13.sp,
                color = palette.bone,
            )
            if (help.isNotBlank()) Box {
                Text("?", Modifier.clickable { helpOpen = !helpOpen }.padding(10.dp)
                    .semantics { contentDescription = "About $simpleTitle" }, color = palette.muted)
                androidx.compose.material3.DropdownMenu(expanded = helpOpen, onDismissRequest = { helpOpen = false }) {
                    Text(help, Modifier.fillMaxWidth(0.8f).padding(16.dp), fontSize = 13.sp)
                }
            }
            when (spec.kind) {
                PineInputKind.BOOL -> Switch(
                    checked = value.equals("true", ignoreCase = true),
                    onCheckedChange = { onChange(if (it) "true" else "false") },
                )
                else -> Unit
            }
        }
        when (spec.kind) {
            PineInputKind.BOOL -> Unit
            PineInputKind.COLOR -> {
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
                    COLOR_SWATCHES.forEach { hex ->
                        val selected = value.equals(hex, ignoreCase = true)
                        Box(
                            Modifier.padding(end = 6.dp).size(20.dp)
                                .clip(Dossier.corner(3.dp))
                                .background(parseHexColor(hex, swatchFallback))
                                .border(
                                    if (selected) 2.dp else 1.dp,
                                    if (selected) palette.bone else palette.line,
                                    Dossier.corner(3.dp),
                                )
                                .clickable { onChange(hex) },
                        )
                    }
                    Spacer(Modifier.width(4.dp))
                    Text(
                        value,
                        fontFamily = Dossier.fonts.jetbrainsMono,
                        fontSize = 9.sp,
                        color = palette.dim,
                    )
                }
            }
            PineInputKind.TIMEFRAME -> {
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
                    listOf("1", "5", "15", "60", "240", "1D", "1W").forEach { tf ->
                        val selected = value == tf
                        Text(
                            tf,
                            Modifier.padding(end = 6.dp)
                                .clip(Dossier.corner(3.dp))
                                .background(if (selected) palette.bone else palette.panel2)
                                .clickable { onChange(tf) }
                                .padding(horizontal = 8.dp, vertical = 3.dp),
                            fontFamily = Dossier.fonts.jetbrainsMono,
                            fontSize = 9.sp,
                            color = if (selected) palette.bg else palette.muted,
                        )
                    }
                }
            }
            PineInputKind.STRING, PineInputKind.SOURCE -> {
                Spacer(Modifier.height(4.dp))
                if (spec.options.isNotEmpty()) {
                    // `input.string(..., options = [...])` is a picker in Pine, so it
                    // is a picker here too instead of a free-text field.
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
                        spec.options.forEach { option ->
                            val selected = value == option
                            Text(
                                option,
                                Modifier.padding(end = 6.dp)
                                    .clip(Dossier.corner(3.dp))
                                    .background(if (selected) palette.bone else palette.panel2)
                                    .border(1.dp, if (selected) palette.bone else palette.line, Dossier.corner(3.dp))
                                    .clickable { onChange(option) }
                                    .padding(horizontal = 9.dp, vertical = 4.dp),
                                fontFamily = Dossier.fonts.jetbrainsMono,
                                fontSize = 9.sp,
                                color = if (selected) palette.bg else palette.muted,
                            )
                        }
                    }
                } else {
                    DossierTextField(value = value, onValueChange = onChange, label = spec.title)
                }
            }
            PineInputKind.INT, PineInputKind.FLOAT -> {
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    DossierTextField(
                        value = value,
                        onValueChange = { text -> onChange(normalizeNumeric(text, spec.kind == PineInputKind.INT)) },
                        label = spec.title,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(6.dp))
                    listOf("-", "+").forEach { symbol ->
                        Text(
                            symbol,
                            Modifier
                                .clip(Dossier.corner(3.dp))
                                .background(palette.panel2)
                                .clickable {
                                    onChange(stepValue(value, symbol, spec, spec.kind == PineInputKind.INT))
                                }
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            fontFamily = Dossier.fonts.jetbrainsMono,
                            fontSize = 12.sp,
                            color = palette.bone,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EditorPanel(
    state: EditorState,
    errorText: String?,
    onDismissError: () -> Unit,
    onCodeChange: (String) -> Unit,
    onTitleChange: (String) -> Unit,
    onCheck: () -> Unit,
    onSaveOnly: () -> Unit,
    onAddToChart: () -> Unit,
    onBack: () -> Unit,
    addLabel: String,
) {
    val palette = Dossier.colors
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "← BACK",
                Modifier.clickable { onBack() }.padding(vertical = 6.dp, horizontal = 2.dp),
                fontFamily = Dossier.fonts.jetbrainsMono,
                fontSize = 9.sp,
                letterSpacing = 1.sp,
                color = palette.muted,
            )
            Spacer(Modifier.weight(1f))
            MonoLabel("PINE v5 / v6", palette.red)
        }
        Spacer(Modifier.height(6.dp))
        DossierTextField(
            value = state.title,
            onValueChange = onTitleChange,
            label = "Indicator name",
        )
        Spacer(Modifier.height(8.dp))
        Box(
            Modifier.fillMaxWidth().heightIn(min = 180.dp, max = 330.dp)
                .clip(Dossier.corner(4.dp))
                .background(palette.panel2)
                .border(1.dp, palette.line, Dossier.corner(4.dp))
                .padding(8.dp),
        ) {
            BasicTextField(
                value = state.code,
                onValueChange = onCodeChange,
                textStyle = TextStyle(
                    color = palette.bone,
                    fontSize = 10.5.sp,
                    lineHeight = 14.sp,
                    fontFamily = Dossier.fonts.jetbrainsMono,
                ),
                cursorBrush = androidx.compose.ui.graphics.SolidColor(palette.bone),
                modifier = Modifier.fillMaxSize(),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Default),
            )
        }
        Spacer(Modifier.height(8.dp))
        if (errorText != null) {
            Row(verticalAlignment = Alignment.Top) {
                Box(Modifier.weight(1f)) {
                    ErrorCard(
                        line = errorLineOf(errorText),
                        column = 0,
                        message = errorText,
                        hint = "",
                    )
                }
                Text(
                    "×",
                    Modifier.clickable { onDismissError() }.padding(8.dp),
                    fontFamily = Dossier.fonts.jetbrainsMono,
                    fontSize = 14.sp,
                    color = palette.muted,
                )
            }
            Spacer(Modifier.height(8.dp))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            DossierButton(
                "Check",
                onClick = onCheck,
                variant = ButtonVariant.GHOST,
                leadingIcon = Icons.Filled.Check,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            DossierButton(
                "Save",
                onClick = onSaveOnly,
                variant = ButtonVariant.GHOST,
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(8.dp))
        DossierButton(
            addLabel,
            onClick = onAddToChart,
            variant = ButtonVariant.BONE,
            leadingIcon = Icons.Filled.Add,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(10.dp))
        Text(
            "Execution is sandboxed: scripts can only see the chart data they are given, and every run is step-limited.",
            fontFamily = Dossier.fonts.jetbrainsMono,
            fontSize = 8.5.sp,
            lineHeight = 12.sp,
            color = palette.dim,
        )
    }
}

private val COLOR_SWATCHES = listOf(
    "#26a69a", "#ef5350", "#2962ff", "#ff9800", "#e8e4da", "#787b86", "#9c27b0", "#00bcd4",
)

private fun parseHexColor(value: String, fallback: Color = Color(0xFF787B86L.toInt())): Color {
    val body = value.removePrefix("#").trim()
    return runCatching {
        when (body.length) {
            6 -> Color((0xFF000000L or body.toLong(16)).toInt())
            8 -> Color(body.toLong(16).toInt())
            else -> fallback
        }
    }.getOrDefault(fallback)
}

private fun normalizeNumeric(text: String, integer: Boolean): String {
    val filtered = text.filterIndexed { index, c ->
        c.isDigit() || c == '-' && index == 0 || (!integer && c == '.') || (!integer && (c == 'e' || c == 'E'))
    }
    return filtered
}

private fun stepValue(current: String, symbol: String, spec: PineInputSpec, integer: Boolean): String {
    val step = spec.step ?: if (integer) 1.0 else 0.1
    val base = current.toDoubleOrNull() ?: spec.defaultValue.toDoubleOrNull() ?: 0.0
    var next = if (symbol == "+") base + step else base - step
    spec.min?.let { if (next < it) next = it }
    spec.max?.let { if (next > it) next = it }
    return if (integer || next == next.toLong().toDouble()) next.toLong().toString() else next.toString()
}

private fun errorLineOf(text: String): Int {
    val match = Regex("line\\s+(\\d+)").find(text)
    return match?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
}

private fun starterSnippet(): String = """
//@version=6
indicator("My indicator", overlay = true)

length = input.int(20, "Length", minval = 1)
basis  = ta.sma(close, length)
color1 = input.color(#2962ff, "Line colour")

plot(basis, "Basis", color = color1, linewidth = 2)
plotshape(ta.crossover(close, basis), "Cross up", style = shape.triangleup, location = location.belowbar, color = #26a69a)
""".trimIndent()

/** Human-readable aliases only; script IDs, values and custom titles are unchanged. */
private fun simpleIndicatorTitle(title: String): String = when (title.lowercase(java.util.Locale.ROOT)) {
    "length" -> "Number of candles"
    "source" -> "Price to use"
    "timeframe" -> "Calculation timeframe"
    "offset" -> "Shift on chart"
    "overlay" -> "Show on price chart"
    "line width" -> "Line thickness"
    "show labels" -> "Show text labels"
    else -> title
}
