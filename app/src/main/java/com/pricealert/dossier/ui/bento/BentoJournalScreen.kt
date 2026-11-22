package com.pricealert.dossier.ui.bento

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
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
    val activeFilterCount = listOf(filters.journal, filters.pair, filters.outcome, filters.strategy, filters.search)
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
    activeFilterCount: Int,
    ui: BentoJournalUiState,
    onNavigate: (String) -> Unit,
    onClearFilters: () -> Unit,
) {
    // Keep actions before the dossiers so they're reachable in a long journal.
    LazyColumn(
        modifier = Modifier.fillMaxSize().imePadding().navigationBarsPadding().padding(horizontal = 18.dp),
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(13.dp),
    ) {
        item(key = "journal-controls") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BentoPillButton("New trade", {
                        ui.editingTrade = null
                        ui.editorOpen = true
                    }, Modifier.weight(1.1f), BentoButtonVariant.ACTION, "plus")
                    BentoPillButton(
                        if (activeFilterCount > 0) "Filter · $activeFilterCount" else "Filter",
                        { ui.filterSheet = true }, Modifier.weight(0.9f), BentoButtonVariant.GHOST, "filter",
                    )
                }
                BentoScrollRow {
                    BentoChip("Manage", sm = true, onClick = { ui.manageSheet = true })
                    BentoChip("Import / export", sm = true, onClick = { ui.workspaceSheet = true })
                    BentoChip("Analyze", sm = true, onClick = { onNavigate("analysis") })
                }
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
                    onDuplicate = { viewModel.duplicateTrade(trade) },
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
            onDuplicate = { viewModel.duplicateTrade(trade); ui.detailTrade = null },
            onEdit = { ui.editingTrade = trade; ui.detailTrade = null; ui.editorOpen = true },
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
        BentoWorkspaceSheet(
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
