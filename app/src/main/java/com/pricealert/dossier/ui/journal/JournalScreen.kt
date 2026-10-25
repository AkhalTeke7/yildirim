package com.pricealert.dossier.ui.journal

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.pricealert.dossier.PriceAlertApp
import com.pricealert.dossier.data.TRACKED_PAIRS
import com.pricealert.dossier.data.db.JournalStrategyEntity
import com.pricealert.dossier.data.db.TradeEntity
import com.pricealert.dossier.ui.components.ButtonVariant
import com.pricealert.dossier.ui.components.DossierButton
import com.pricealert.dossier.ui.components.DossierCard
import com.pricealert.dossier.ui.components.DossierTextField
import com.pricealert.dossier.ui.components.FadeUp
import com.pricealert.dossier.ui.components.MonoLabel
import com.pricealert.dossier.ui.components.SectionLabel
import com.pricealert.dossier.ui.theme.Dossier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class JournalViewModel(app: Application) : AndroidViewModel(app) {
    private val container = app as PriceAlertApp
    private val dao = container.db.tradeDao()

    val trades = dao.observeAll().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val strategies = container.db.journalStrategyDao()
        .observeAll().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    init {
        viewModelScope.launch(Dispatchers.IO) {
            val strategyDao = container.db.journalStrategyDao()
            val known = strategyDao.allOnce().map { it.name.lowercase(Locale.ROOT) }.toMutableSet()
            dao.allOnce().map { it.strategy.trim() }.filter { it.isNotBlank() }
                .distinctBy { it.lowercase(Locale.ROOT) }
                .filter { known.add(it.lowercase(Locale.ROOT)) }
                .forEach { name ->
                    strategyDao.upsert(JournalStrategyEntity(
                        id = "legacy-${UUID.randomUUID()}", name = name, description = "Imported from existing trade records",
                        entryRules = "", exitRules = "", createdAt = System.currentTimeMillis(),
                    ))
                }
        }
    }

    fun upsert(trade: TradeEntity) = viewModelScope.launch(Dispatchers.IO) {
        val previous = if (trade.id == 0L) null else dao.byId(trade.id)
        dao.upsert(trade)
        if (previous?.imagePath != null && previous.imagePath != trade.imagePath) {
            runCatching { File(previous.imagePath).delete() }
        }
    }
    fun saveStrategy(strategy: JournalStrategyEntity, oldName: String? = null) = viewModelScope.launch {
        if (!oldName.isNullOrBlank() && oldName != strategy.name) dao.renameStrategy(oldName, strategy.name)
        container.db.journalStrategyDao().upsert(strategy)
    }
    fun deleteStrategy(strategy: JournalStrategyEntity) = viewModelScope.launch {
        container.db.journalStrategyDao().delete(strategy.id)
    }
    fun delete(trade: TradeEntity) = viewModelScope.launch {
        trade.imagePath?.let { runCatching { File(it).delete() } }
        dao.delete(trade)
    }

    /** Compresses a picked image on-device into internal storage, same spirit as the web's canvas compression. */
    suspend fun storeImage(uri: Uri): String? = withContext(Dispatchers.IO) {
        val context = getApplication<Application>()
        runCatching {
            val dir = File(context.filesDir, "journal").apply { mkdirs() }
            val target = File(dir, "j_${System.currentTimeMillis()}.jpg")
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            var sample = 1
            var maxDim = maxOf(bounds.outWidth, bounds.outHeight)
            while (maxDim / sample > 720) sample *= 2
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            val bmp = context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, opts)
            } ?: return@runCatching null
            target.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 72, it) }
            target.absolutePath
        }.getOrNull()
    }

    fun exportJson(): String {
        val list = trades.value
        val arr = JSONArray()
        list.forEach { t ->
            arr.put(
                JSONObject()
                    .put("pair", t.pair)
                    .put("direction", t.direction)
                    .put("strategy", t.strategy)
                    .put("entry", t.entry)
                    .put("exit", t.exit)
                    .put("pnl", t.pnl)
                    .put("result", t.result)
                    .put("note", t.note)
                    .put("createdAt", t.createdAt)
                    .put("timeframe", t.timeframe)
                    .put("risk", t.risk)
                    .put("entryReason", t.entryReason)
                    .put("exitReason", t.exitReason)
                    .put("emotion", t.emotion)
                    .put("mistake", t.mistake)
            )
        }
        val strategyArray = JSONArray()
        strategies.value.forEach { strategy ->
            strategyArray.put(JSONObject()
                .put("id", strategy.id)
                .put("name", strategy.name)
                .put("description", strategy.description)
                .put("entryRules", strategy.entryRules)
                .put("exitRules", strategy.exitRules)
                .put("createdAt", strategy.createdAt))
        }
        return JSONObject().put("version", 2).put("trades", arr).put("strategies", strategyArray).toString(2)
    }

    fun importJson(text: String) = viewModelScope.launch {
        val root = runCatching { JSONObject(text) }.getOrNull()
        val arr = root?.optJSONArray("trades") ?: runCatching { JSONArray(text) }.getOrNull() ?: return@launch
        root?.optJSONArray("strategies")?.let { strategyArray ->
            for (i in 0 until strategyArray.length()) {
                val item = runCatching { strategyArray.getJSONObject(i) }.getOrNull() ?: continue
                val name = item.optString("name").trim()
                if (name.isBlank()) continue
                runCatching {
                    container.db.journalStrategyDao().upsert(JournalStrategyEntity(
                        id = item.optString("id").ifBlank { "journal-${UUID.randomUUID()}" },
                        name = name,
                        description = item.optString("description"),
                        entryRules = item.optString("entryRules"),
                        exitRules = item.optString("exitRules"),
                        createdAt = item.optLong("createdAt", System.currentTimeMillis()),
                    ))
                }
            }
        }
        for (i in 0 until arr.length()) {
            // Skip malformed entries instead of aborting the whole import.
            val o = runCatching { arr.getJSONObject(i) }.getOrNull() ?: continue
            runCatching {
                dao.upsert(
                    TradeEntity(
                        pair = o.optString("pair", TRACKED_PAIRS.first().pair),
                        direction = o.optString("direction", "Long"),
                        strategy = o.optString("strategy"),
                        entry = o.optString("entry"),
                        exit = o.optString("exit"),
                        pnl = o.optString("pnl"),
                        result = o.optString("result", "breakeven"),
                        note = o.optString("note"),
                        imagePath = null,
                        createdAt = o.optLong("createdAt", System.currentTimeMillis()),
                        timeframe = o.optString("timeframe"),
                        risk = o.optString("risk"),
                        entryReason = o.optString("entryReason"),
                        exitReason = o.optString("exitReason"),
                        emotion = o.optString("emotion"),
                        mistake = o.optString("mistake"),
                    )
                )
            }
        }
    }
}

private enum class JournalTab(val label: String) {
    OVERVIEW("Overview"), TRADES("Trades"), STRATEGIES("Strategies"), ANALYSIS("Analysis")
}

private data class Performance(
    val count: Int,
    val wins: Int,
    val losses: Int,
    val breakeven: Int,
    val net: Double,
    val grossWin: Double,
    val grossLoss: Double,
    val averageWin: Double,
    val averageLoss: Double,
    val expectancy: Double,
    val profitFactor: Double?,
    val maxDrawdown: Double,
)

private fun tradePnl(trade: TradeEntity): Double? =
    (trade.pnl.toDoubleOrNull() ?: com.pricealert.dossier.data.normalizeNumber(trade.pnl).toDoubleOrNull())
        ?.takeIf { it.isFinite() }

private fun performance(trades: List<TradeEntity>): Performance {
    val valued = trades.mapNotNull { trade -> tradePnl(trade)?.let { trade to it } }
    val wins = valued.filter { it.second > 0.0 }
    val losses = valued.filter { it.second < 0.0 }
    val net = valued.sumOf { it.second }
    var equity = 0.0
    var peak = 0.0
    var drawdown = 0.0
    valued.sortedBy { it.first.createdAt }.forEach { (_, pnl) ->
        equity += pnl
        peak = maxOf(peak, equity)
        drawdown = maxOf(drawdown, peak - equity)
    }
    return Performance(
        count = trades.size,
        wins = wins.size,
        losses = losses.size,
        breakeven = valued.count { it.second == 0.0 },
        net = net,
        grossWin = wins.sumOf { it.second },
        grossLoss = -losses.sumOf { it.second },
        averageWin = wins.map { it.second }.average().takeIf { it.isFinite() } ?: 0.0,
        averageLoss = losses.map { it.second }.average().takeIf { it.isFinite() } ?: 0.0,
        expectancy = if (valued.isEmpty()) 0.0 else net / valued.size,
        profitFactor = when {
            losses.isEmpty() && wins.isNotEmpty() -> null
            losses.isEmpty() -> 0.0
            else -> wins.sumOf { it.second } / -losses.sumOf { it.second }
        },
        maxDrawdown = drawdown,
    )
}

private fun money(value: Double): String = String.format(Locale.US, "%+.2f", value)

private fun compactMoney(value: Double): String {
    val magnitude = kotlin.math.abs(value)
    val suffix = when {
        magnitude >= 1_000_000 -> String.format(Locale.US, "%.1fM", magnitude / 1_000_000)
        magnitude >= 10_000 -> String.format(Locale.US, "%.1fK", magnitude / 1_000)
        magnitude >= 1_000 -> String.format(Locale.US, "%.2fK", magnitude / 1_000)
        else -> String.format(Locale.US, "%.2f", magnitude)
    }
    return (if (value > 0) "+" else if (value < 0) "-" else "") + suffix
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun JournalScreen(viewModel: JournalViewModel = androidx.lifecycle.viewmodel.compose.viewModel()) {
    val palette = Dossier.colors
    val trades by viewModel.trades.collectAsState()
    val strategies by viewModel.strategies.collectAsState()
    var tab by remember { mutableStateOf(JournalTab.OVERVIEW) }
    var sheetOpen by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<TradeEntity?>(null) }
    var strategySheetOpen by remember { mutableStateOf(false) }
    var editingStrategy by remember { mutableStateOf<JournalStrategyEntity?>(null) }
    var pendingDeleteStrategy by remember { mutableStateOf<JournalStrategyEntity?>(null) }
    var range by remember { mutableStateOf("All time") }
    var tradeSearch by remember { mutableStateOf("") }
    var outcomeFilter by remember { mutableStateOf("All") }
    val context = LocalContext.current

    val createDoc = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) context.contentResolver.openOutputStream(uri)?.use {
            it.write(viewModel.exportJson().toByteArray())
        }
    }
    val openDoc = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val text = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            if (!text.isNullOrBlank()) viewModel.importJson(text)
        }
    }

    val filteredTrades = remember(trades, range) {
        val days = when (range) { "30 days" -> 30; "90 days" -> 90; "1 year" -> 365; else -> 0 }
        if (days == 0) trades else {
            val since = System.currentTimeMillis() - days * 86_400_000L
            trades.filter { it.createdAt >= since }
        }
    }
    val summary = remember(filteredTrades) { performance(filteredTrades) }
    val visibleTrades = remember(trades, tradeSearch, outcomeFilter) {
        trades.filter { trade ->
            val matchesSearch = tradeSearch.isBlank() || listOf(
                trade.pair, trade.strategy, trade.note, trade.entryReason, trade.exitReason,
                trade.emotion, trade.mistake, trade.timeframe,
            ).any { it.contains(tradeSearch, ignoreCase = true) }
            val matchesOutcome = when (outcomeFilter) {
                "Wins" -> trade.result.equals("win", true)
                "Losses" -> trade.result.equals("loss", true)
                "Flat" -> trade.result.equals("breakeven", true)
                else -> true
            }
            matchesSearch && matchesOutcome
        }
    }

    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            SectionLabel(rune = "𐰴", text = "Journal")
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Trading journal", fontFamily = Dossier.fonts.fraunces,
                        fontSize = 24.sp, color = palette.bone)
                    Text("Review · learn · improve", fontFamily = Dossier.fonts.inter,
                        fontSize = 11.sp, color = palette.muted)
                }
                DossierButton("New trade", { editing = null; sheetOpen = true }, leadingIcon = Icons.Filled.Add)
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                JournalTab.entries.forEach { item ->
                    Box(
                        Modifier.weight(1f)
                            .clip(RoundedCornerShape(5.dp))
                            .background(if (tab == item) palette.bone else palette.panel)
                            .border(1.dp, if (tab == item) palette.bone else palette.line, RoundedCornerShape(5.dp))
                            .clickable { tab = item }
                            .padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(item.label, fontFamily = Dossier.fonts.jetbrainsMono,
                            fontSize = 9.sp, color = if (tab == item) palette.bg else palette.muted)
                    }
                }
            }
        }

        when (tab) {
            JournalTab.OVERVIEW -> {
                item { OverviewContent(trades, summary, onOpenTrades = { tab = JournalTab.TRADES }) }
            }
            JournalTab.TRADES -> {
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        DossierButton("Export", {
                            createDoc.launch("price_alert_journal_${SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())}.json")
                        }, variant = ButtonVariant.GHOST, modifier = Modifier.weight(1f))
                        DossierButton("Import", {
                            openDoc.launch(arrayOf("application/json", "text/*", "*/*"))
                        }, variant = ButtonVariant.GHOST, modifier = Modifier.weight(1f))
                    }
                    Spacer(Modifier.height(10.dp))
                    DossierTextField(tradeSearch, { tradeSearch = it }, "Search trades", placeholder = "market, strategy, notes…")
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("All", "Wins", "Losses", "Flat").forEach { filter ->
                            FilterChip(label = filter, selected = outcomeFilter == filter,
                                onClick = { outcomeFilter = filter }, modifier = Modifier.weight(1f))
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text("Showing ${visibleTrades.size} of ${trades.size} trades · newest first", fontFamily = Dossier.fonts.jetbrainsMono,
                        fontSize = 10.sp, color = palette.dim)
                }
                if (trades.isEmpty()) item { EmptyHint("No trades yet — add your first trade to start tracking performance.") }
                else if (visibleTrades.isEmpty()) item { EmptyHint("No trades match these filters.") }
                items(visibleTrades, key = { it.id }) { trade ->
                    FadeUp { TradeRow(trade, onEdit = { editing = trade; sheetOpen = true }, onDelete = { viewModel.delete(trade) }) }
                }
            }
            JournalTab.STRATEGIES -> {
                item {
                    DossierCard {
                        MonoLabel("BUILD YOUR PLAYBOOK", palette.red)
                        Spacer(Modifier.height(8.dp))
                        Text("Save setup rules once, then attach a strategy to each trade. Results are grouped by strategy in Analysis.",
                            fontFamily = Dossier.fonts.inter, fontSize = 12.sp, color = palette.muted)
                        Spacer(Modifier.height(12.dp))
                        DossierButton("Add strategy", { editingStrategy = null; strategySheetOpen = true },
                            leadingIcon = Icons.Filled.Add, modifier = Modifier.fillMaxWidth())
                    }
                }
                if (strategies.isEmpty()) item { EmptyHint("No saved strategies yet. Create your first playbook here.") }
                items(strategies, key = { it.id }) { strategy ->
                    StrategyCard(
                        strategy = strategy,
                        trades = trades.filter { it.strategy.equals(strategy.name, ignoreCase = true) },
                        onEdit = { editingStrategy = strategy; strategySheetOpen = true },
                        onDelete = { pendingDeleteStrategy = strategy },
                    )
                }
            }
            JournalTab.ANALYSIS -> {
                item {
                    RangeSelector(selected = range, onSelect = { range = it })
                    Spacer(Modifier.height(10.dp))
                    AnalysisContent(filteredTrades, summary)
                }
            }
        }
        item { Spacer(Modifier.height(16.dp)) }
    }

    if (sheetOpen) {
        ModalBottomSheet(
            onDismissRequest = { sheetOpen = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = palette.panel, contentColor = palette.bone,
        ) {
            TradeForm(
                initial = editing,
                strategies = strategies,
                onStoreImage = { viewModel.storeImage(it) },
                onSave = { entity -> viewModel.upsert(entity); sheetOpen = false },
            )
        }
    }
    if (strategySheetOpen) {
        ModalBottomSheet(
            onDismissRequest = { strategySheetOpen = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = palette.panel, contentColor = palette.bone,
        ) {
            StrategyForm(
                initial = editingStrategy,
                existing = strategies,
                onSave = { strategy, oldName ->
                    viewModel.saveStrategy(strategy, oldName)
                    strategySheetOpen = false
                },
            )
        }
    }
    pendingDeleteStrategy?.let { strategy ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { pendingDeleteStrategy = null },
            title = { Text("Delete ${strategy.name}?") },
            text = { Text("Past trades keep the strategy label, but the playbook will be removed.") },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    viewModel.deleteStrategy(strategy)
                    pendingDeleteStrategy = null
                }) { Text("Delete") }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { pendingDeleteStrategy = null }) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun OverviewContent(trades: List<TradeEntity>, summary: Performance, onOpenTrades: () -> Unit) {
    val palette = Dossier.colors
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatCard("Trades", summary.count.toString(), Modifier.weight(1f))
            StatCard("Win rate", "${if (summary.wins + summary.losses == 0) 0 else summary.wins * 100 / (summary.wins + summary.losses)}%",
                Modifier.weight(1f), accent = palette.up)
            StatCard("Net P/L", compactMoney(summary.net), Modifier.weight(1f), accent = if (summary.net >= 0) palette.up else palette.red)
        }
        DossierCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    MonoLabel("EQUITY CURVE", palette.red)
                    Spacer(Modifier.height(4.dp))
                    Text("Cumulative realized P/L", fontFamily = Dossier.fonts.inter, fontSize = 11.sp, color = palette.muted)
                }
                Text(money(summary.net), fontFamily = Dossier.fonts.jetbrainsMono, color = if (summary.net >= 0) palette.up else palette.red)
            }
            Spacer(Modifier.height(12.dp))
            EquityCurve(trades)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatCard("Expectancy", money(summary.expectancy), Modifier.weight(1f), accent = if (summary.expectancy >= 0) palette.up else palette.red)
            StatCard("Profit factor", summary.profitFactor?.let { String.format(Locale.US, "%.2f", it) } ?: "∞",
                Modifier.weight(1f), accent = palette.bone)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            MonoLabel("RECENT TRADES", palette.red)
            Spacer(Modifier.weight(1f))
            Text("View all →", Modifier.clickable(onClick = onOpenTrades), fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 10.sp, color = palette.muted)
        }
        if (trades.isEmpty()) EmptyHint("Your performance dashboard will appear after your first trade.")
        else trades.take(3).forEach { RecentTradeRow(it, onOpenTrades) }
    }
}

@Composable
private fun RecentTradeRow(trade: TradeEntity, onClick: () -> Unit) {
    val palette = Dossier.colors
    val pnl = tradePnl(trade)
    DossierCard(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(trade.pair, fontFamily = Dossier.fonts.spaceGrotesk, color = palette.bone, fontSize = 13.sp)
                Text(listOf(trade.direction, trade.strategy).filter { it.isNotBlank() }.joinToString(" · "),
                    fontFamily = Dossier.fonts.jetbrainsMono, color = palette.dim, fontSize = 9.sp)
            }
            Text(trade.pnl.ifBlank { "—" }, fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 12.sp,
                color = when { pnl == null || pnl == 0.0 -> palette.muted; pnl > 0 -> palette.up; else -> palette.red })
        }
    }
}

@Composable
private fun AnalysisContent(trades: List<TradeEntity>, stats: Performance) {
    val palette = Dossier.colors
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatCard("Wins / losses", "${stats.wins} / ${stats.losses}", Modifier.weight(1f), accent = palette.up)
            StatCard("Breakeven", stats.breakeven.toString(), Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatCard("Avg win", money(stats.averageWin), Modifier.weight(1f), accent = palette.up)
            StatCard("Avg loss", money(stats.averageLoss), Modifier.weight(1f), accent = palette.red)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatCard("Gross profit", money(stats.grossWin), Modifier.weight(1f), accent = palette.up)
            StatCard("Max drawdown", String.format(Locale.US, "-%.2f", stats.maxDrawdown), Modifier.weight(1f), accent = palette.red)
        }
        val averageR = trades.mapNotNull { trade ->
            val risk = com.pricealert.dossier.data.normalizeNumber(trade.risk).toDoubleOrNull()?.takeIf { it.isFinite() && it > 0.0 }
            val pnl = tradePnl(trade)
            if (risk == null || pnl == null) null else pnl / risk
        }.average().takeIf { it.isFinite() }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatCard("Average R", averageR?.let { String.format(Locale.US, "%+.2f R", it) } ?: "—",
                Modifier.weight(1f), accent = averageR?.let { if (it >= 0) palette.up else palette.red } ?: palette.muted)
            StatCard("Expectancy", money(stats.expectancy), Modifier.weight(1f), accent = if (stats.expectancy >= 0) palette.up else palette.red)
        }
        DossierCard {
            MonoLabel("OUTCOME DISTRIBUTION", palette.red)
            Spacer(Modifier.height(10.dp))
            val decided = stats.wins + stats.losses + stats.breakeven
            val winPct = if (decided == 0) 0 else stats.wins * 100 / decided
            val lossPct = if (decided == 0) 0 else stats.losses * 100 / decided
            Text("Wins $winPct%    Losses $lossPct%    Flat ${100 - winPct - lossPct}%",
                fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 11.sp, color = palette.muted)
            Spacer(Modifier.height(8.dp))
            androidx.compose.material3.LinearProgressIndicator(
                progress = { (winPct / 100f).coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(99.dp)),
                color = palette.up, trackColor = palette.panel2,
            )
        }
        BreakdownCard(
            title = "BY STRATEGY",
            rows = trades.groupBy { it.strategy.ifBlank { "Unassigned" } }
                .map { (name, rows) -> name to performance(rows) }
                .sortedByDescending { it.second.net },
        )
        BreakdownCard(
            title = "BY MARKET",
            rows = trades.groupBy { it.pair }
                .map { (name, rows) -> name to performance(rows) }
                .sortedByDescending { it.second.net },
        )
        val emotionRows = trades.filter { it.emotion.isNotBlank() }.groupBy { it.emotion.trim() }
            .map { (name, rows) -> name to performance(rows) }.sortedByDescending { it.second.net }
        BreakdownCard(title = "BY EMOTION", rows = emotionRows)
        val mistakeCount = trades.count { it.mistake.isNotBlank() }
        DossierCard {
            MonoLabel("REVIEW HABITS", palette.red)
            Spacer(Modifier.height(8.dp))
            Text("${trades.count { it.entryReason.isNotBlank() }} trades have an entry thesis; ${trades.count { it.exitReason.isNotBlank() }} record an exit reason; $mistakeCount log a mistake or lesson.",
                fontFamily = Dossier.fonts.inter, fontSize = 12.sp, color = palette.muted)
        }
    }
}

@Composable
private fun BreakdownCard(title: String, rows: List<Pair<String, Performance>>) {
    val palette = Dossier.colors
    DossierCard {
        MonoLabel(title, palette.red)
        Spacer(Modifier.height(8.dp))
        if (rows.isEmpty()) {
            Text("No data in this period", fontFamily = Dossier.fonts.inter, fontSize = 11.sp, color = palette.dim)
        } else rows.take(8).forEach { (name, stats) ->
            Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(name, fontFamily = Dossier.fonts.spaceGrotesk, fontSize = 13.sp, color = palette.bone, maxLines = 1)
            val decided = stats.wins + stats.losses
            Text("${stats.count} trades · ${if (decided == 0) 0 else stats.wins * 100 / decided}% win rate",
                fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 9.sp, color = palette.dim)
                }
                Text(money(stats.net), fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 12.sp,
                    color = if (stats.net >= 0) palette.up else palette.red)
            }
        }
    }
}

@Composable
private fun FilterChip(label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val palette = Dossier.colors
    Box(modifier.clip(RoundedCornerShape(999.dp))
        .background(if (selected) palette.panel2 else palette.panel)
        .border(1.dp, if (selected) palette.red else palette.line, RoundedCornerShape(999.dp))
        .clickable(onClick = onClick).padding(horizontal = 8.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center) {
        Text(label, fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 8.5.sp,
            color = if (selected) palette.bone else palette.dim, maxLines = 1)
    }
}

@Composable
private fun RangeSelector(selected: String, onSelect: (String) -> Unit) {
    val palette = Dossier.colors
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf("All time", "30 days", "90 days", "1 year").forEach { range ->
            Box(Modifier.weight(1f).clip(RoundedCornerShape(4.dp))
                .background(if (range == selected) palette.panel2 else palette.panel)
                .border(1.dp, if (range == selected) palette.red else palette.line, RoundedCornerShape(4.dp))
                .clickable { onSelect(range) }.padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                Text(range, fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 8.5.sp,
                    color = if (range == selected) palette.bone else palette.dim)
            }
        }
    }
}

@Composable
private fun EquityCurve(trades: List<TradeEntity>) {
    val palette = Dossier.colors
    val values = remember(trades) {
        var total = 0.0
        trades.sortedBy { it.createdAt }.mapNotNull { trade -> tradePnl(trade)?.let { total += it; total } }
    }
    if (values.size < 2) {
        Box(Modifier.fillMaxWidth().height(100.dp), contentAlignment = Alignment.Center) {
            Text(if (values.isEmpty()) "Add closed trades to plot your equity" else "Add another trade to see the curve",
                fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 9.5.sp, color = palette.dim)
        }
    } else {
        androidx.compose.foundation.Canvas(Modifier.fillMaxWidth().height(100.dp)) {
            val low = values.minOrNull() ?: 0.0
            val high = values.maxOrNull() ?: 1.0
            val spread = (high - low).takeIf { it > 0.000001 } ?: 1.0
            val path = androidx.compose.ui.graphics.Path()
            values.forEachIndexed { index, value ->
                val x = size.width * index / (values.lastIndex.coerceAtLeast(1))
                val y = size.height - (((value - low) / spread).toFloat() * (size.height - 8f)) - 4f
                if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            drawPath(path, if ((values.lastOrNull() ?: 0.0) >= 0) palette.up else palette.red,
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = 3f))
        }
    }
}

@Composable
private fun StrategyCard(
    strategy: JournalStrategyEntity,
    trades: List<TradeEntity>,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val palette = Dossier.colors
    val stats = remember(trades) { performance(trades) }
    DossierCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(strategy.name, fontFamily = Dossier.fonts.spaceGrotesk, fontWeight = FontWeight.SemiBold,
                    fontSize = 17.sp, color = palette.bone)
                Text("${trades.size} linked trades · ${money(stats.net)} P/L", fontFamily = Dossier.fonts.jetbrainsMono,
                    fontSize = 9.5.sp, color = if (stats.net >= 0) palette.up else palette.red)
            }
            androidx.compose.material3.IconButton(onClick = onEdit) { Icon(Icons.Filled.Edit, "Edit strategy", tint = palette.muted) }
            androidx.compose.material3.IconButton(onClick = onDelete) { Icon(Icons.Filled.Delete, "Delete strategy", tint = palette.red) }
        }
        if (strategy.description.isNotBlank()) Text(strategy.description, fontFamily = Dossier.fonts.inter, fontSize = 12.sp, color = palette.muted)
        if (strategy.entryRules.isNotBlank()) {
            Spacer(Modifier.height(8.dp)); MonoLabel("ENTRY RULES", palette.dim)
            Text(strategy.entryRules, fontFamily = Dossier.fonts.inter, fontSize = 11.sp, color = palette.muted)
        }
        if (strategy.exitRules.isNotBlank()) {
            Spacer(Modifier.height(6.dp)); MonoLabel("EXIT RULES", palette.dim)
            Text(strategy.exitRules, fontFamily = Dossier.fonts.inter, fontSize = 11.sp, color = palette.muted)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StrategyForm(
    initial: JournalStrategyEntity?,
    existing: List<JournalStrategyEntity>,
    onSave: (JournalStrategyEntity, String?) -> Unit,
) {
    val palette = Dossier.colors
    var name by remember(initial?.id) { mutableStateOf(initial?.name.orEmpty()) }
    var description by remember(initial?.id) { mutableStateOf(initial?.description.orEmpty()) }
    var entryRules by remember(initial?.id) { mutableStateOf(initial?.entryRules.orEmpty()) }
    var exitRules by remember(initial?.id) { mutableStateOf(initial?.exitRules.orEmpty()) }
    var error by remember { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxWidth().heightIn(max = 680.dp).verticalScroll(rememberScrollState())
        .padding(horizontal = 18.dp).padding(bottom = 28.dp)) {
        MonoLabel(if (initial == null) "NEW PLAYBOOK" else "EDIT PLAYBOOK", palette.red)
        Spacer(Modifier.height(12.dp))
        DossierTextField(name, { name = it; error = null }, "Strategy name", placeholder = "e.g. London breakout")
        Spacer(Modifier.height(10.dp))
        DossierTextField(description, { description = it }, "Thesis / when to use", singleLine = false, minLines = 2)
        Spacer(Modifier.height(10.dp))
        DossierTextField(entryRules, { entryRules = it }, "Entry checklist", singleLine = false, minLines = 3)
        Spacer(Modifier.height(10.dp))
        DossierTextField(exitRules, { exitRules = it }, "Exit / invalidation rules", singleLine = false, minLines = 3)
        error?.let { Text(it, color = palette.red, fontFamily = Dossier.fonts.inter, fontSize = 11.sp) }
        Spacer(Modifier.height(14.dp))
        DossierButton("Save strategy", onClick = {
            val normalizedName = name.trim()
            val duplicate = existing.any {
                it.id != initial?.id && it.name.equals(normalizedName, ignoreCase = true)
            }
            when {
                normalizedName.isBlank() -> error = "Enter a strategy name"
                duplicate -> error = "A strategy with this name already exists"
                else -> onSave(JournalStrategyEntity(
                    id = initial?.id ?: "journal-${UUID.randomUUID()}",
                    name = normalizedName, description = description.trim(),
                    entryRules = entryRules.trim(), exitRules = exitRules.trim(),
                    createdAt = initial?.createdAt ?: System.currentTimeMillis(),
                ), initial?.name)
            }
        }, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun StatCard(label: String, value: String, modifier: Modifier = Modifier, accent: androidx.compose.ui.graphics.Color = Dossier.colors.bone) {
    val palette = Dossier.colors
    Column(
        modifier
            .clip(RoundedCornerShape(6.dp))
            .background(palette.panel)
            .border(1.dp, palette.line, RoundedCornerShape(6.dp))
            .padding(14.dp)
    ) {
        MonoLabel(label)
        Spacer(Modifier.height(6.dp))
        Text(
            value,
            fontFamily = Dossier.fonts.jetbrainsMono,
            fontWeight = FontWeight.Medium,
            fontSize = if (value.length > 8) 14.sp else 19.sp,
            maxLines = 1,
            color = accent,
        )
    }
}

@Composable
private fun TradeRow(trade: TradeEntity, onEdit: () -> Unit, onDelete: () -> Unit) {
    val palette = Dossier.colors
    val pnl = tradePnl(trade)
    var expanded by remember(trade.id) { mutableStateOf(false) }
    val pnlColor = when {
        pnl == null || pnl == 0.0 -> palette.muted
        pnl > 0 -> palette.up
        else -> palette.red
    }
    DossierCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(palette.panel2)
                    .border(1.dp, palette.line, RoundedCornerShape(6.dp))
                    .padding(horizontal = 9.dp, vertical = 5.dp),
            ) {
                Text(
                    trade.direction.uppercase().take(1),
                    fontFamily = Dossier.fonts.jetbrainsMono,
                    fontSize = 11.sp,
                    color = if (trade.direction.equals("short", true)) palette.red else palette.up,
                )
            }
            Spacer(Modifier.size(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    trade.pair,
                    fontFamily = Dossier.fonts.spaceGrotesk,
                    fontWeight = FontWeight.Medium,
                    fontSize = 14.5.sp,
                    color = palette.bone,
                )
                Text(
                    listOf(trade.strategy, trade.timeframe, trade.note).filter { it.isNotBlank() }.joinToString(" · "),
                    fontFamily = Dossier.fonts.inter,
                    fontSize = 11.5.sp,
                    color = palette.muted,
                    maxLines = 1,
                )
            }
            Text(
                trade.pnl.ifBlank { "—" },
                fontFamily = Dossier.fonts.jetbrainsMono,
                fontWeight = FontWeight.Medium,
                fontSize = 15.sp,
                color = pnlColor,
            )
            IconButton(onClick = onEdit) {
                Icon(Icons.Filled.Edit, "Edit", tint = palette.muted, modifier = Modifier.size(17.dp))
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Filled.Delete, "Delete", tint = palette.red, modifier = Modifier.size(17.dp))
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            MonoLabel("Entry ${trade.entry.ifBlank { "—" }}", palette.dim)
            MonoLabel("Exit ${trade.exit.ifBlank { "—" }}", palette.dim)
            Spacer(Modifier.weight(1f))
            MonoLabel(
                SimpleDateFormat("MMM d · HH:mm", Locale.US).format(Date(trade.createdAt)),
                palette.dim,
            )
        }
        val hasReview = listOf(trade.risk, trade.entryReason, trade.exitReason, trade.emotion, trade.mistake, trade.note)
            .any { it.isNotBlank() }
        if (hasReview) {
            Spacer(Modifier.height(6.dp))
            Text(
                if (expanded) "Hide trade review" else "Open trade review →",
                modifier = Modifier.clickable { expanded = !expanded },
                fontFamily = Dossier.fonts.jetbrainsMono,
                fontSize = 9.5.sp,
                color = palette.dim,
            )
            if (expanded) {
                Spacer(Modifier.height(8.dp))
                listOf(
                    "Risk" to trade.risk,
                    "Entry thesis" to trade.entryReason,
                    "Exit reason" to trade.exitReason,
                    "Emotion" to trade.emotion,
                    "Mistake / lesson" to trade.mistake,
                    "Notes" to trade.note,
                ).filter { it.second.isNotBlank() }.forEach { (label, value) ->
                    Spacer(Modifier.height(5.dp))
                    MonoLabel(label.uppercase(), palette.dim)
                    Text(value, fontFamily = Dossier.fonts.inter, fontSize = 12.sp, color = palette.muted)
                }
            }
        }
        trade.imagePath?.let { path ->
            Spacer(Modifier.height(10.dp))
            FileImage(path)
        }
    }
}

@Composable
private fun FileImage(path: String) {
    val palette = Dossier.colors
    var bmp by remember { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(path) {
        bmp = withContext(Dispatchers.IO) {
            runCatching {
                BitmapFactory.Options().let { opts ->
                    opts.inSampleSize = 2
                    BitmapFactory.decodeFile(path, opts)
                }
            }.getOrNull()
        }
    }
    bmp?.let {
        Image(
            it.asImageBitmap(),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxWidth()
                .height(150.dp)
                .clip(RoundedCornerShape(6.dp))
                .border(1.dp, palette.line, RoundedCornerShape(6.dp)),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TradeForm(
    initial: TradeEntity?,
    strategies: List<JournalStrategyEntity>,
    onStoreImage: suspend (Uri) -> String?,
    onSave: (TradeEntity) -> Unit,
) {
    val palette = Dossier.colors
    var pair by remember { mutableStateOf(initial?.pair ?: TRACKED_PAIRS.first().pair) }
    var direction by remember { mutableStateOf(initial?.direction ?: "Long") }
    var strategy by remember { mutableStateOf(initial?.strategy ?: "") }
    var entry by remember { mutableStateOf(initial?.entry ?: "") }
    var exit by remember { mutableStateOf(initial?.exit ?: "") }
    var pnl by remember { mutableStateOf(initial?.pnl ?: "") }
    var risk by remember { mutableStateOf(initial?.risk ?: "") }
    var timeframe by remember { mutableStateOf(initial?.timeframe ?: "") }
    var entryReason by remember { mutableStateOf(initial?.entryReason ?: "") }
    var exitReason by remember { mutableStateOf(initial?.exitReason ?: "") }
    var emotion by remember { mutableStateOf(initial?.emotion ?: "") }
    var mistake by remember { mutableStateOf(initial?.mistake ?: "") }
    var note by remember { mutableStateOf(initial?.note ?: "") }
    var imagePath by remember { mutableStateOf(initial?.imagePath) }
    var pairExpanded by remember { mutableStateOf(false) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()

    val pickMedia = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) scope.launch { imagePath = onStoreImage(uri) }
    }

    Column(
        Modifier.fillMaxWidth().heightIn(max = 680.dp).verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp).padding(bottom = 26.dp)
    ) {
        MonoLabel(if (initial == null) "New trade" else "Edit trade", palette.red)
        Spacer(Modifier.height(12.dp))

        androidx.compose.material3.ExposedDropdownMenuBox(
            expanded = pairExpanded,
            onExpandedChange = { pairExpanded = it },
        ) {
            OutlinedLike(
                value = pair,
                label = "Pair",
                modifier = Modifier.menuAnchor().fillMaxWidth(),
            )
            ExposedDropdownMenu(
                expanded = pairExpanded,
                onDismissRequest = { pairExpanded = false },
            ) {
                TRACKED_PAIRS.forEach { m ->
                    androidx.compose.material3.DropdownMenuItem(
                        text = { Text(m.pair, fontFamily = Dossier.fonts.inter, fontSize = 13.5.sp) },
                        onClick = { pair = m.pair; pairExpanded = false },
                    )
                }
            }
        }

        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            listOf("Long", "Short").forEach { d ->
                Box(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(999.dp))
                        .background(if (direction == d) palette.bone else palette.panel)
                        .border(1.dp, if (direction == d) palette.bone else palette.lineStrong, RoundedCornerShape(999.dp))
                        .clickable { direction = d }
                        .padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        d,
                        fontFamily = Dossier.fonts.jetbrainsMono,
                        fontSize = 11.sp,
                        color = if (direction == d) palette.bg else palette.muted,
                    )
                }
            }
        }

        Spacer(Modifier.height(10.dp))
        DossierTextField(strategy, { strategy = it }, "Strategy", placeholder = "Choose a playbook or enter a name")
        if (strategies.isNotEmpty()) {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                strategies.forEach { saved ->
                    Box(Modifier.clip(RoundedCornerShape(999.dp)).background(palette.panel2)
                        .clickable { strategy = saved.name }.padding(horizontal = 11.dp, vertical = 7.dp)) {
                        Text(saved.name, fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 9.sp, color = palette.bone)
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            DossierTextField(entry, { entry = it }, "Entry price", modifier = Modifier.weight(1f))
            DossierTextField(exit, { exit = it }, "Exit price", modifier = Modifier.weight(1f))
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            DossierTextField(pnl, { pnl = it }, "Net P/L", modifier = Modifier.weight(1f), placeholder = "e.g. 120.5 or -40")
            DossierTextField(risk, { risk = it }, "Risk amount", modifier = Modifier.weight(1f), placeholder = "e.g. 50")
        }
        Spacer(Modifier.height(10.dp))
        DossierTextField(timeframe, { timeframe = it }, "Timeframe / session", placeholder = "e.g. 15m · London")
        Spacer(Modifier.height(10.dp))
        DossierTextField(entryReason, { entryReason = it }, "Entry thesis", singleLine = false, minLines = 2)
        Spacer(Modifier.height(10.dp))
        DossierTextField(exitReason, { exitReason = it }, "Exit reason", singleLine = false, minLines = 2)
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            DossierTextField(emotion, { emotion = it }, "Emotion", modifier = Modifier.weight(1f), placeholder = "calm / FOMO")
            DossierTextField(mistake, { mistake = it }, "Mistake / lesson", modifier = Modifier.weight(1f), placeholder = "optional")
        }
        Spacer(Modifier.height(10.dp))
        DossierTextField(note, { note = it }, "Additional notes", singleLine = false, minLines = 2)

        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            DossierButton(
                text = if (imagePath == null) "Attach image" else "Image attached",
                onClick = {
                    pickMedia.launch(
                        androidx.activity.result.PickVisualMediaRequest(
                            androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly
                        )
                    )
                },
                variant = ButtonVariant.GHOST,
                leadingIcon = Icons.Filled.Image,
                modifier = Modifier.weight(1f),
            )
            imagePath?.let {
                IconButton(onClick = { imagePath = null }) {
                    Icon(Icons.Filled.Delete, "Remove image", tint = palette.red)
                }
            }
        }
        imagePath?.let {
            Spacer(Modifier.height(10.dp))
            FileImage(it)
        }

        Spacer(Modifier.height(18.dp))
        DossierButton("Save trade", onClick = {
            val pnlDouble = com.pricealert.dossier.data.normalizeNumber(pnl).toDoubleOrNull()?.takeIf { it.isFinite() }
            val result = when {
                pnlDouble == null || pnlDouble == 0.0 -> "breakeven"
                pnlDouble > 0 -> "win"
                else -> "loss"
            }
            onSave(
                (initial ?: TradeEntity(
                    pair = pair, direction = direction, strategy = strategy,
                    entry = entry, exit = exit, pnl = pnl, result = result,
                    note = note, imagePath = imagePath, createdAt = System.currentTimeMillis(),
                    timeframe = timeframe, risk = risk, entryReason = entryReason,
                    exitReason = exitReason, emotion = emotion, mistake = mistake,
                )).copy(
                    pair = pair, direction = direction, strategy = strategy,
                    entry = entry, exit = exit, pnl = pnl, result = result,
                    note = note, imagePath = imagePath, timeframe = timeframe, risk = risk,
                    entryReason = entryReason, exitReason = exitReason,
                    emotion = emotion, mistake = mistake,
                )
            )
        }, modifier = Modifier.fillMaxWidth())
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OutlinedLike(value: String, label: String, modifier: Modifier) {
    val palette = Dossier.colors
    androidx.compose.material3.OutlinedTextField(
        value = value,
        onValueChange = {},
        readOnly = true,
        label = { Text(label, fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 10.5.sp) },
        trailingIcon = { Icon(Icons.Filled.SwapHoriz, null, tint = palette.muted) },
        modifier = modifier,
        shape = RoundedCornerShape(4.dp),
        colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
            focusedBorderColor = palette.lineStrong,
            unfocusedBorderColor = palette.line,
            focusedTextColor = palette.bone,
            unfocusedTextColor = palette.bone,
            focusedContainerColor = palette.panel2,
            unfocusedContainerColor = palette.panel,
        ),
    )
}

@Composable
private fun EmptyHint(text: String) {
    val palette = Dossier.colors
    Box(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(6.dp))
            .border(1.dp, palette.line, RoundedCornerShape(6.dp))
            .padding(22.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            fontFamily = Dossier.fonts.jetbrainsMono,
            fontSize = 11.sp,
            color = palette.dim,
        )
    }
}
