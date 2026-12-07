package com.pricealert.dossier.ui.bento

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pricealert.dossier.data.db.JournalFolderEntity
import com.pricealert.dossier.data.db.JournalStrategyEntity
import com.pricealert.dossier.data.db.TradeEntity
import com.pricealert.dossier.ui.common.DossierConfirmDialog
import com.pricealert.dossier.ui.i18n.Text
import com.pricealert.dossier.ui.journal.BentoJournalTradeEditor
import com.pricealert.dossier.ui.journal.ImageLightbox
import com.pricealert.dossier.ui.journal.JOURNAL_PAIRS
import com.pricealert.dossier.ui.journal.JournalBentoCard
import com.pricealert.dossier.ui.journal.JournalBentoDossier
import com.pricealert.dossier.ui.journal.JournalFilters
import com.pricealert.dossier.ui.journal.JournalShareDialog
import com.pricealert.dossier.ui.journal.JournalViewModel
import com.pricealert.dossier.ui.journal.filterJournalTrades
import com.pricealert.dossier.ui.journal.journalRankLabel
import com.pricealert.dossier.ui.journal.journalRanks
import com.pricealert.dossier.ui.journal.journalStrategies
import com.pricealert.dossier.ui.theme.Dossier
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** State owned only by the Bento journal destination. */
private class BentoJournalUiState {
    var editorOpen by mutableStateOf(false)
    var filterSheet by mutableStateOf(false)
    var manageSheet by mutableStateOf(false)
    var workspaceSheet by mutableStateOf(false)
    var detailTrade by mutableStateOf<TradeEntity?>(null)
    var shareTrade by mutableStateOf<TradeEntity?>(null)
    var lightboxSrc by mutableStateOf<String?>(null)
    var pendingDeleteTrade by mutableStateOf<TradeEntity?>(null)
    var pendingDeleteFolder by mutableStateOf<String?>(null)
    var pendingDeleteStrategy by mutableStateOf<String?>(null)
    var editingTrade by mutableStateOf<TradeEntity?>(null)
    var newStrategy by mutableStateOf("")
    var newFolder by mutableStateOf("")
}

@Composable
fun BentoJournalScreen(
    viewModel: JournalViewModel,
    route: String,
    onNavigate: (String) -> Unit,
) {
    val trades by viewModel.trades.collectAsState()
    val strategies by viewModel.strategies.collectAsState()
    val folders by viewModel.folders.collectAsState()
    val filters by viewModel.filters.collectAsState()
    val requestedEditId by viewModel.requestedEditId.collectAsState()
    val ui = remember { BentoJournalUiState() }

    // Bento previously opened on all folders. Only initialise that once, so a
    // filter selected on this page, in Analyze, or in Classic is not discarded.
    LaunchedEffect(viewModel) { viewModel.prepareBentoFilters() }
    LaunchedEffect(route) {
        if ("new" in bentoRouteParts(route)) {
            ui.editingTrade = null
            ui.editorOpen = true
        }
    }
    LaunchedEffect(requestedEditId, trades) {
        requestedEditId?.let { id ->
            trades.firstOrNull { it.id == id }?.let { trade ->
                ui.workspaceSheet = false
                ui.editingTrade = trade
                ui.editorOpen = true
                viewModel.clearRequestedEdit()
            }
        }
    }

    // Share the ViewModel filter state and Classic's search grammar with Analyze.
    val shown = remember(trades, filters) { filterJournalTrades(trades, filters) }
    val ranks = remember(trades) { journalRanks(trades) }
    val pairOptions = remember(trades, filters.pair) {
        (JOURNAL_PAIRS + trades.map { it.pair } + filters.pair)
            .filter(String::isNotBlank).distinct().sortedBy { it.lowercase(Locale.ROOT) }
    }
    val strategyOptions = remember(strategies, trades, filters.strategy) {
        (strategies.map { it.name } + trades.flatMap(::journalStrategies) + filters.strategy)
            .filter(String::isNotBlank).distinct().sortedBy { it.lowercase(Locale.ROOT) }
    }
    val activeFilterCount = listOf(filters.journal, filters.pair, filters.outcome, filters.strategy, filters.search, filters.fromDate, filters.toDate)
        .count(String::isNotBlank)
    val clearFilters: () -> Unit = { viewModel.setFilters(JournalFilters(journal = "")) }
    val dismissEditor: () -> Unit = {
        ui.editorOpen = false
        ui.editingTrade = null
        if ("new" in bentoRouteParts(route)) onNavigate("journal")
    }

    BentoJournalList(
        viewModel = viewModel,
        trades = trades,
        shown = shown,
        ranks = ranks,
        folders = folders,
        filters = filters,
        activeFilterCount = activeFilterCount,
        ui = ui,
        onNavigate = onNavigate,
        onClearFilters = clearFilters,
    )
    BentoJournalOverlays(
        viewModel = viewModel,
        trades = trades,
        strategies = strategies,
        folders = folders,
        filters = filters,
        ranks = ranks,
        pairOptions = pairOptions,
        strategyOptions = strategyOptions,
        shownCount = shown.size,
        ui = ui,
        dismissEditor = dismissEditor,
        clearFilters = clearFilters,
    )
}

@Composable
private fun BentoJournalList(
    viewModel: JournalViewModel,
    trades: List<TradeEntity>,
    shown: List<TradeEntity>,
    ranks: Map<Long, Int>,
    folders: List<JournalFolderEntity>,
    filters: JournalFilters,
    activeFilterCount: Int,
    ui: BentoJournalUiState,
    onNavigate: (String) -> Unit,
    onClearFilters: () -> Unit,
) {
    // Keep actions before the dossiers so they're reachable in a long journal.
    LazyColumn(
        modifier = Modifier.fillMaxSize().imePadding().navigationBarsPadding().padding(horizontal = 18.dp),
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "journal-controls") {
            Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                BentoJournalMenu(viewModel, folders, filters, ui, onNavigate)
                BentoPillButton(
                    if (activeFilterCount > 0) "Filter · $activeFilterCount" else "Filter",
                    { ui.filterSheet = true }, Modifier.fillMaxWidth(), BentoButtonVariant.GHOST, "filter",
                )
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    BentoLabel("${shown.size} of ${trades.size} dossiers", Modifier.weight(1f))
                    if (activeFilterCount > 0) {
                        BentoChip("Clear filters", sm = true, onClick = onClearFilters)
                    }
                }
            }
        }
        if (shown.isEmpty()) {
            item(key = "empty-journal") {
                BentoTileCard(wide = true, pad = BentoPad.LARGE) {
                    BentoLabel(if (trades.isEmpty()) "No trades yet" else "No dossiers match")
                    BentoHint(
                        if (trades.isEmpty()) "Add your first trade above."
                        else "Clear or change the filters to see other trades.",
                    )
                }
            }
        } else {
            // Database IDs are stable and distinct from the string keys above.
            items(shown, key = { it.id }) { trade ->
                JournalBentoCard(
                    trade = trade,
                    rankLabel = journalRankLabel(ranks[trade.id]),
                    onEdit = { ui.editingTrade = trade; ui.editorOpen = true },
                    onDelete = { ui.pendingDeleteTrade = trade },
                    onViewImage = { ui.lightboxSrc = it },
                    onShare = { ui.shareTrade = trade },
                    onOpen = { ui.detailTrade = trade },
                )
            }
        }
    }
}

/** Folder selection and journal actions, kept in one card like the journal menu design. */
@Composable
private fun BentoJournalMenu(
    viewModel: JournalViewModel,
    folders: List<JournalFolderEntity>,
    filters: JournalFilters,
    ui: BentoJournalUiState,
    onNavigate: (String) -> Unit,
) {
    val b = Dossier.bento
    val context = LocalContext.current
    val coroutine = rememberCoroutineScope()
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) coroutine.launch {
            runCatching {
                val json = viewModel.exportJson(filters.journal.ifBlank { "all" })
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray(Charsets.UTF_8)) }
                        ?: error("Could not create the export file")
                }
                "Journal exported"
            }.onFailure { Toast.makeText(context, "Export failed: ${it.message}", Toast.LENGTH_LONG).show() }
                .onSuccess { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() }
        }
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) coroutine.launch {
            runCatching {
                val text = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                        ?: error("Could not read the selected file")
                }
                val result = viewModel.importJson(text)
                "Import: +${result.added} new · ${result.skipped} skipped · ${result.strategiesAdded} strategies"
            }.onFailure { Toast.makeText(context, "Import failed: ${it.message}", Toast.LENGTH_LONG).show() }
                .onSuccess { Toast.makeText(context, it, Toast.LENGTH_LONG).show() }
        }
    }
    BentoTileCard(wide = true, pad = BentoPad.SMALL, radius = 24.dp) {
        Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).background(b.surface2)
                    .horizontalScroll(rememberScrollState()).padding(3.dp), verticalAlignment = Alignment.CenterVertically) {
                    val choices = listOf("" to "All") + folders.map { it.id to it.name }
                    choices.forEach { (id, name) ->
                        val selected = filters.journal == id
                        Box(Modifier.clip(RoundedCornerShape(11.dp))
                            .background(if (selected) Color(0xFF14121C) else Color.Transparent)
                            .semantics { this.selected = selected }
                            .clickable { viewModel.setFilters(filters.copy(journal = id)) }
                            .padding(horizontal = 13.dp, vertical = 9.dp), contentAlignment = Alignment.Center) {
                            Text(name, fontFamily = Dossier.fonts.inter, fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp, color = if (selected) b.accent else b.inkSoft, maxLines = 1)
                        }
                    }
                }
                Box(Modifier.size(42.dp).clip(RoundedCornerShape(14.dp)).drawBehind {
                    drawRoundRect(b.hairlineStrong, cornerRadius = CornerRadius(14.dp.toPx()),
                        style = Stroke(width = 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx()))))
                }
                    .semantics { contentDescription = "Add folder" }.clickable { ui.manageSheet = true }, contentAlignment = Alignment.Center) {
                    BentoGlyph("plus", size = 19.dp, tint = b.ink, decorated = false)
                }
            }
            BentoJournalMenuButton("New trade", "plus", b.accent, b.onAccent) {
                ui.editingTrade = null; ui.editorOpen = true
            }
            BentoJournalMenuButton("Analyze", "journalAnalyze", b.violet, b.onViolet) { onNavigate("analysis") }
            Row(Modifier.fillMaxWidth().height(44.dp).clip(RoundedCornerShape(16.dp))
                .border(1.dp, b.hairline, RoundedCornerShape(16.dp)).clickable { ui.manageSheet = true }
                .padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                BentoGlyph("sliders", size = 18.dp, tint = b.violet, decorated = false)
                Spacer(Modifier.width(11.dp))
                Text("Manage", Modifier.weight(1f), fontFamily = Dossier.fonts.inter, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = b.ink)
                BentoGlyph("chevronRight", size = 18.dp, tint = b.inkDim, decorated = false)
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(b.hairline))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BentoJournalMenuButton("Export JSON", "upload", b.ghost, b.inkSoft, Modifier.weight(1f), 12, 42.dp, 14.dp, 16.dp) { exportLauncher.launch("yildirim-journal.json") }
                BentoJournalMenuButton("Import JSON", "download", b.ghost, b.inkSoft, Modifier.weight(1f), 12, 42.dp, 14.dp, 16.dp) { importLauncher.launch(arrayOf("application/json", "text/plain")) }
            }
        }
    }
}

@Composable
private fun BentoJournalMenuButton(
    text: String,
    glyph: String,
    background: Color,
    ink: Color,
    modifier: Modifier = Modifier.fillMaxWidth(),
    textSize: Int = 14,
    height: Dp = 46.dp,
    cornerRadius: Dp = 16.dp,
    glyphSize: Dp = 18.dp,
    onClick: () -> Unit,
) {
    Row(modifier.height(height).clip(RoundedCornerShape(cornerRadius)).background(background).clickable(onClick = onClick)
        .padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
        BentoGlyph(glyph, size = glyphSize, tint = ink, decorated = false)
        Spacer(Modifier.width(7.dp))
        Text(text, fontFamily = Dossier.fonts.inter, fontWeight = FontWeight.Bold, fontSize = textSize.sp,
            color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun BentoJournalOverlays(
    viewModel: JournalViewModel,
    trades: List<TradeEntity>,
    strategies: List<JournalStrategyEntity>,
    folders: List<JournalFolderEntity>,
    filters: JournalFilters,
    ranks: Map<Long, Int>,
    pairOptions: List<String>,
    strategyOptions: List<String>,
    shownCount: Int,
    ui: BentoJournalUiState,
    dismissEditor: () -> Unit,
    clearFilters: () -> Unit,
) {
    BentoJournalDetailOverlay(viewModel, trades, folders, ranks, ui)
    BentoJournalShareAndImageOverlay(ui)
    BentoJournalEditorOverlay(viewModel, strategies, folders, filters, ui, dismissEditor)
    BentoJournalFilterSheet(
        filters = filters,
        folders = folders,
        pairOptions = pairOptions,
        strategyOptions = strategyOptions,
        shownCount = shownCount,
        tradeCount = trades.size,
        ui = ui,
        clearFilters = clearFilters,
        setFilters = viewModel::setFilters,
    )
    BentoJournalManageSheet(viewModel, strategies, folders, ui)
    BentoJournalWorkspaceSheet(ui)
    BentoJournalDeleteDialogs(viewModel, trades, folders, ui)
}

@Composable
private fun BentoJournalDetailOverlay(
    viewModel: JournalViewModel,
    trades: List<TradeEntity>,
    folders: List<JournalFolderEntity>,
    ranks: Map<Long, Int>,
    ui: BentoJournalUiState,
) {
    ui.detailTrade?.let { selected ->
        val trade = trades.firstOrNull { it.id == selected.id } ?: selected
        val folderName = folders.firstOrNull { it.id == trade.journal }?.name ?: trade.journal
        JournalBentoDossier(
            trade = trade,
            rankLabel = journalRankLabel(ranks[trade.id]),
            folderName = folderName,
            onDismiss = { ui.detailTrade = null },
            onViewImage = { ui.lightboxSrc = it },
            onShare = { ui.shareTrade = trade },
            onEdit = { ui.editingTrade = trade; ui.detailTrade = null; ui.editorOpen = true },
            onDuplicate = { viewModel.duplicateTrade(trade); ui.detailTrade = null },
            onDelete = { ui.pendingDeleteTrade = trade },
        )
    }
}

@Composable
private fun BentoJournalShareAndImageOverlay(ui: BentoJournalUiState) {
    val context = LocalContext.current
    ui.shareTrade?.let { trade ->
        JournalShareDialog(trade = trade, onDismiss = { ui.shareTrade = null })
    }
    ui.lightboxSrc?.let { src ->
        ImageLightbox(
            src = src,
            onDismiss = { ui.lightboxSrc = null },
            onOpenSource = {
                if (src.startsWith("http://", true) || src.startsWith("https://", true)) {
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(src))) }
                }
            },
        )
    }
}

@Composable
private fun BentoJournalEditorOverlay(
    viewModel: JournalViewModel,
    strategies: List<JournalStrategyEntity>,
    folders: List<JournalFolderEntity>,
    filters: JournalFilters,
    ui: BentoJournalUiState,
    dismissEditor: () -> Unit,
) {
    if (ui.editorOpen) {
        // One scroller owns this sheet. `BentoSheet`'s body scrolls, so every
        // field, strategy, image slot and the save button are reachable with a
        // drag; the form grows inside it instead of nesting a second scroll
        // container (the nested pair is what left the trade editor stuck).
        BentoSheet(
            if (ui.editingTrade == null) "New trade" else "Edit trade",
            "Trading Journal",
            dismissEditor,
        ) {
            BentoJournalTradeEditor(
                initial = ui.editingTrade,
                strategies = strategies.map { it.name },
                journals = folders,
                defaultJournal = filters.journal.ifBlank { "live" },
                onAddStrategy = viewModel::addStrategy,
                onStoreImage = { viewModel.storeImage(it) },
                onSave = { trade -> viewModel.saveTrade(trade); dismissEditor() },
                scrollable = false,
                showHeader = false,
            )
        }
    }
}

@Composable
private fun BentoJournalFilterSheet(
    filters: JournalFilters,
    folders: List<JournalFolderEntity>,
    pairOptions: List<String>,
    strategyOptions: List<String>,
    shownCount: Int,
    tradeCount: Int,
    ui: BentoJournalUiState,
    clearFilters: () -> Unit,
    setFilters: (JournalFilters) -> Unit,
) {
    if (!ui.filterSheet) return
    BentoSheet("Filter dossiers", "Search & scope", { ui.filterSheet = false }) {
        BentoInput(filters.search, { setFilters(filters.copy(search = it)) },
            "Search dossiers", placeholder = "Pair, note or tag · tag:breakout -news", compact = true)
        BentoHint("Use field:value, quoted phrases, or -words to exclude results.")
        BentoJournalFolderFilter(filters, folders, setFilters)
        BentoJournalPairFilter(filters, pairOptions, setFilters)
        BentoJournalOutcomeFilter(filters, setFilters)
        BentoJournalStrategyFilter(filters, strategyOptions, setFilters)
        com.pricealert.dossier.ui.journal.JournalDateRange(filters, setFilters)
        BentoHint("$shownCount of $tradeCount dossiers match.")
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BentoPillButton("Clear", clearFilters, Modifier.weight(1f), BentoButtonVariant.GHOST, "close")
            BentoPillButton("Done", { ui.filterSheet = false }, Modifier.weight(1f), BentoButtonVariant.ACTION, "check")
        }
    }
}

@Composable
private fun BentoJournalFolderFilter(
    filters: JournalFilters,
    folders: List<JournalFolderEntity>,
    setFilters: (JournalFilters) -> Unit,
) {
    BentoFilterLabel("Journal", "journal")
    BentoScrollRow {
        BentoChip("All journals", active = filters.journal.isBlank(), sm = true,
            onClick = { setFilters(filters.copy(journal = "")) })
        folders.forEach { entry ->
            BentoChip(entry.name, active = filters.journal == entry.id, sm = true,
                onClick = { setFilters(filters.copy(journal = entry.id)) })
        }
    }
}

@Composable
private fun BentoJournalPairFilter(
    filters: JournalFilters,
    pairOptions: List<String>,
    setFilters: (JournalFilters) -> Unit,
) {
    BentoFilterLabel("Pair", "markets")
    BentoScrollRow {
        BentoChip("All pairs", active = filters.pair.isBlank(), sm = true,
            onClick = { setFilters(filters.copy(pair = "")) })
        pairOptions.forEach { pair ->
            BentoChip(pair, active = filters.pair == pair, sm = true,
                onClick = { setFilters(filters.copy(pair = pair)) })
        }
    }
}

@Composable
private fun BentoJournalOutcomeFilter(
    filters: JournalFilters,
    setFilters: (JournalFilters) -> Unit,
) {
    BentoFilterLabel("Outcome", "tick")
    BentoScrollRow {
        BentoChip("All outcomes", active = filters.outcome.isBlank(), sm = true,
            onClick = { setFilters(filters.copy(outcome = "")) })
        listOf("WIN", "LOSS", "BE", "OPEN", "ANALYSIS").forEach { outcome ->
            BentoChip(outcome, active = filters.outcome.equals(outcome, ignoreCase = true), sm = true,
                onClick = { setFilters(filters.copy(outcome = outcome)) })
        }
    }
}

@Composable
private fun BentoJournalStrategyFilter(
    filters: JournalFilters,
    strategyOptions: List<String>,
    setFilters: (JournalFilters) -> Unit,
) {
    BentoFilterLabel("Strategy", "tag")
    BentoScrollRow {
        BentoChip("All strategies", active = filters.strategy.isBlank(), sm = true,
            onClick = { setFilters(filters.copy(strategy = "")) })
        strategyOptions.forEach { strategy ->
            BentoChip(strategy, active = filters.strategy == strategy, sm = true,
                onClick = { setFilters(filters.copy(strategy = strategy)) })
        }
    }
}

@Composable
private fun BentoJournalManageSheet(
    viewModel: JournalViewModel,
    strategies: List<JournalStrategyEntity>,
    folders: List<JournalFolderEntity>,
    ui: BentoJournalUiState,
) {
    if (!ui.manageSheet) return
    val b = Dossier.bento
    BentoSheet("Manage the journal", "Strategies & folders", { ui.manageSheet = false }) {
        BentoLabel("Strategies")
        BentoInput(ui.newStrategy, { ui.newStrategy = it }, "New strategy", compact = true, trailing = {
            BentoInlineAdd("Add strategy", {
                viewModel.addStrategy(ui.newStrategy.trim())
                ui.newStrategy = ""
            }, enabled = ui.newStrategy.isNotBlank())
        })
        strategies.forEach { entry ->
            BentoListRow {
                Text(
                    entry.name,
                    Modifier.weight(1f),
                    fontFamily = Dossier.fonts.spaceGrotesk,
                    fontSize = 14.sp,
                    color = b.ink,
                )
                BentoCircleButton(
                    "trash",
                    { ui.pendingDeleteStrategy = entry.name },
                    size = 38.dp,
                    variant = BentoCircleVariant.PLAIN,
                )
            }
        }
        BentoLabel("Folders")
        BentoInput(ui.newFolder, { ui.newFolder = it }, "New folder", compact = true, trailing = {
            BentoInlineAdd("Add folder", {
                viewModel.createFolder(ui.newFolder.trim())
                ui.newFolder = ""
            }, enabled = ui.newFolder.isNotBlank())
        })
        folders.forEach { entry ->
            BentoListRow {
                Text(
                    entry.name,
                    Modifier.weight(1f),
                    fontFamily = Dossier.fonts.spaceGrotesk,
                    fontSize = 14.sp,
                    color = b.ink,
                )
                if (entry.builtin == 0) {
                    BentoCircleButton(
                        "trash",
                        { ui.pendingDeleteFolder = entry.id },
                        size = 38.dp,
                        variant = BentoCircleVariant.PLAIN,
                    )
                } else {
                    BentoLabel("Built-in")
                }
            }
        }
    }
}

@Composable
private fun BentoJournalWorkspaceSheet(ui: BentoJournalUiState) {
    if (ui.workspaceSheet) {
        BentoSheet("Manage & backup", "Trading journal", { ui.workspaceSheet = false }) {
            BentoCapabilityWorkspace("journal")
        }
    }
}

@Composable
private fun BentoJournalDeleteDialogs(
    viewModel: JournalViewModel,
    trades: List<TradeEntity>,
    folders: List<JournalFolderEntity>,
    ui: BentoJournalUiState,
) {
    ui.pendingDeleteTrade?.let { trade ->
        DossierConfirmDialog(
            title = "Delete dossier",
            message = "Delete ${trade.pair.ifBlank { "this dossier" }}? This cannot be undone.",
            confirmLabel = "Delete",
            onConfirm = {
                viewModel.deleteTrade(trade)
                if (ui.detailTrade?.id == trade.id) ui.detailTrade = null
                ui.pendingDeleteTrade = null
            },
            onDismiss = { ui.pendingDeleteTrade = null },
        )
    }
    ui.pendingDeleteFolder?.let { id ->
        val name = folders.firstOrNull { it.id == id }?.name ?: "This journal"
        DossierConfirmDialog(
            title = "Delete “$name”?",
            message = "Trades in “$name” move to Live; no entries are deleted.",
            confirmLabel = "Delete journal",
            onConfirm = { viewModel.deleteFolder(id); ui.pendingDeleteFolder = null },
            onDismiss = { ui.pendingDeleteFolder = null },
        )
    }
    ui.pendingDeleteStrategy?.let { name ->
        DossierConfirmDialog(
            title = "Remove this strategy?",
            message = "Trades filed under “$name” keep the name, but it will no longer be offered for new trades.",
            confirmLabel = "Remove",
            onConfirm = { viewModel.deleteStrategy(name); ui.pendingDeleteStrategy = null },
            onDismiss = { ui.pendingDeleteStrategy = null },
        )
    }
}
