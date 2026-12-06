package com.pricealert.dossier.ui.journal
import com.pricealert.dossier.ui.theme.corner
import com.pricealert.dossier.data.TRACKED_PAIRS

import com.pricealert.dossier.ui.components.BentoIcon
import com.pricealert.dossier.ui.bento.bentoPercent
import com.pricealert.dossier.ui.bento.bentoEquityModel
import com.pricealert.dossier.ui.bento.BentoEquityPoint
import com.pricealert.dossier.ui.bento.BentoEquityModel
import com.pricealert.dossier.ui.bento.BentoCornerClose
import com.pricealert.dossier.ui.bento.BentoChip
import com.pricealert.dossier.ui.bento.BentoInput
import com.pricealert.dossier.ui.bento.BentoLabel
import com.pricealert.dossier.ui.bento.BentoNumberTile
import com.pricealert.dossier.ui.bento.BentoPillButton
import com.pricealert.dossier.ui.bento.BentoSelectField
import com.pricealert.dossier.ui.bento.BentoTint
import com.pricealert.dossier.ui.bento.BentoTone
import com.pricealert.dossier.ui.bento.BentoButtonVariant
import com.pricealert.dossier.ui.bento.BentoGlyph
import com.pricealert.dossier.ui.bento.calendarCellPnl

import android.app.Application
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import android.util.LruCache
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.IosShare
import androidx.compose.material.icons.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.TrendingDown
import androidx.compose.material.icons.filled.TrendingUp
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.pricealert.dossier.ui.common.DossierConfirmDialog
import com.pricealert.dossier.ui.i18n.Text
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.pricealert.dossier.data.journal.JOURNAL_DETAIL_DIMENSION
import com.pricealert.dossier.data.journal.JOURNAL_PREVIEW_DIMENSION
import com.pricealert.dossier.data.journal.journalImageDecodeOptions
import com.pricealert.dossier.PriceAlertApp
import com.pricealert.dossier.data.db.JournalFolderEntity
import com.pricealert.dossier.data.db.JournalStrategyEntity
import com.pricealert.dossier.data.db.TradeEntity
import com.pricealert.dossier.ui.components.ButtonVariant
import com.pricealert.dossier.ui.components.DossierButton
import com.pricealert.dossier.ui.components.DossierCard
import com.pricealert.dossier.ui.components.DossierTextField
import com.pricealert.dossier.ui.components.clipboardImageUri
import com.pricealert.dossier.ui.components.FadeUp
import com.pricealert.dossier.ui.components.MonoLabel
import com.pricealert.dossier.ui.components.SpotlightDropdownMenuItem
import com.pricealert.dossier.ui.components.SectionLabel
import com.pricealert.dossier.ui.theme.Dossier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.YearMonth
import java.util.Date
import java.util.Locale
import java.util.UUID

/** Pairs offered by the journal form; `internal` because the repository imports them too. */
internal val JOURNAL_PAIRS = listOf(
    "Gold / USD", "EUR / USD", "BTC / USD", "GBP / USD", "NASDAQ / USD", "S&P 500 / USD",
)

data class JournalImportResult(val added: Int, val skipped: Int, val strategiesAdded: Int)

private const val MAX_JOURNAL_REMOTE_IMAGE_BYTES = 20 * 1024 * 1024
private const val MAX_JOURNAL_IMAGE_CACHE_BYTES = 128L * 1024L * 1024L

private val journalImageMemoryCache = object : LruCache<String, Bitmap>(24 * 1024) {
    override fun sizeOf(key: String, value: Bitmap): Int = (value.byteCount / 1024).coerceAtLeast(1)
}

/** A bounded memory + disk cache for journal previews; remote images are reused across visits. */
internal fun loadCachedJournalImage(context: Context, src: String, highResolution: Boolean = false): Bitmap? {
    // Do not read/write the thumbnail bitmap cache for a full-screen zoom session.
    if (highResolution) return decodeJournalImage(src, File(context.cacheDir, "journal_remote_images"), JOURNAL_DETAIL_DIMENSION)
    journalImageMemoryCache.get(src)?.takeUnless { it.isRecycled }?.let { return it }
    val bitmap = decodeJournalImage(src, File(context.cacheDir, "journal_remote_images")) ?: return null
    if (!bitmap.isRecycled) journalImageMemoryCache.put(src, bitmap)
    return bitmap
}

/** Drops both caches for one source so the next decode asks the network again. */
internal fun reloadJournalImage(context: Context, src: String) {
    journalImageMemoryCache.remove(src)
    runCatching {
        val digest = MessageDigest.getInstance("SHA-256").digest(src.toByteArray(Charsets.UTF_8))
        val name = digest.joinToString("") { byte -> "%02x".format(Locale.ROOT, byte) } + ".bin"
        File(File(context.cacheDir, "journal_remote_images"), name).delete()
    }
}

/** Decode local, data-URL, remote image URLs, and common share pages used as image links. */
internal fun decodeJournalImage(
    src: String, remoteCacheDir: File? = null, maxDimension: Int = JOURNAL_PREVIEW_DIMENSION,
): Bitmap? = runCatching {
    fun bitmapFromBytes(bytes: ByteArray): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, journalImageDecodeOptions(bounds.outWidth, bounds.outHeight, maxDimension))
    }

    fun bitmapFromFile(file: File): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        return BitmapFactory.decodeFile(file.absolutePath, journalImageDecodeOptions(bounds.outWidth, bounds.outHeight, maxDimension))
    }

    fun cacheFile(urlText: String): File? {
        val dir = remoteCacheDir ?: return null
        val digest = MessageDigest.getInstance("SHA-256").digest(urlText.toByteArray(Charsets.UTF_8))
        val name = digest.joinToString("") { byte -> "%02x".format(Locale.ROOT, byte) } + ".bin"
        return File(dir, name)
    }

    fun writeCache(file: File?, bytes: ByteArray) {
        if (file == null) return
        runCatching {
            file.parentFile?.mkdirs()
            val temp = File(file.parentFile, "${file.name}.tmp")
            temp.writeBytes(bytes)
            if (!temp.renameTo(file)) {
                file.writeBytes(bytes)
                temp.delete()
            }
            val files = file.parentFile?.listFiles()?.filter { it.extension == "bin" }.orEmpty()
            var total = files.sumOf { it.length() }
            if (total > MAX_JOURNAL_IMAGE_CACHE_BYTES) {
                files.sortedBy { it.lastModified() }.forEach { cached ->
                    if (total <= MAX_JOURNAL_IMAGE_CACHE_BYTES) return@forEach
                    total -= cached.length()
                    cached.delete()
                }
            }
        }
    }

    fun readRemote(urlText: String): Pair<ByteArray, String?>? {
        val connection = (URL(urlText).openConnection() as? HttpURLConnection) ?: return null
        return try {
            connection.instanceFollowRedirects = true
            connection.connectTimeout = 15_000
            connection.readTimeout = 20_000
            connection.requestMethod = "GET"
            connection.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/131.0 Mobile Safari/537.36")
            connection.setRequestProperty("Accept", "image/avif,image/webp,image/apng,image/png,image/jpeg,image/gif,image/*,*/*;q=0.8")
            connection.setRequestProperty("Accept-Encoding", "identity")
            val host = URL(urlText).host.lowercase(Locale.ROOT)
            if (host == "tradingview.com" || host.endsWith(".tradingview.com")) {
                connection.setRequestProperty("Referer", "https://www.tradingview.com/")
            }
            if (connection.responseCode !in 200..299) return null
            val bytes = connection.inputStream.use { input ->
                val output = ByteArrayOutputStream()
                val buffer = ByteArray(8 * 1024)
                var total = 0
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    total += count
                    if (total > MAX_JOURNAL_REMOTE_IMAGE_BYTES) return null
                    output.write(buffer, 0, count)
                }
                output.toByteArray()
            }
            bytes to connection.contentType
        } finally {
            connection.disconnect()
        }
    }

    fun openGraphImage(html: String, pageUrl: String): String? {
        val tags = Regex("(?is)<meta\\b[^>]*>").findAll(html)
        for (tag in tags) {
            val markup = tag.value
            val property = Regex("(?is)(?:property|name)\\s*=\\s*['\"]([^'\"]+)['\"]").find(markup)
                ?.groupValues?.get(1)?.lowercase(Locale.ROOT) ?: continue
            if (property !in setOf("og:image", "og:image:url", "twitter:image", "twitter:image:src")) continue
            val raw = Regex("(?is)content\\s*=\\s*['\"]([^'\"]+)['\"]").find(markup)
                ?.groupValues?.get(1)?.replace("&amp;", "&") ?: continue
            return runCatching { URL(URL(pageUrl), raw).toString() }.getOrNull()
        }
        return null
    }

    fun remoteBitmap(urlText: String, depth: Int = 0): Bitmap? {
        val cached = cacheFile(urlText)
        val savedBytes = cached?.takeIf { it.isFile && it.length() in 1L..MAX_JOURNAL_REMOTE_IMAGE_BYTES.toLong() }
            ?.let { runCatching { it.readBytes() }.getOrNull() }
        val response = if (savedBytes != null) savedBytes to null else readRemote(urlText) ?: return null
        val (bytes, contentType) = response
        bitmapFromBytes(bytes)?.let { bitmap ->
            if (savedBytes == null) writeCache(cached, bytes)
            return bitmap
        }
        if (savedBytes != null) cached?.delete()
        val htmlBody = contentType?.substringBefore(';')?.trim()?.lowercase(Locale.ROOT) in setOf("text/html", "application/xhtml+xml") ||
            String(bytes, Charsets.UTF_8).take(512).contains("<html", ignoreCase = true)
        if (depth >= 1 || !htmlBody) return null
        val imageUrl = openGraphImage(String(bytes, Charsets.UTF_8), urlText) ?: return null
        if (imageUrl == urlText) return null
        return remoteBitmap(imageUrl, depth + 1)
    }

    when {
        src.startsWith("data:image/", ignoreCase = true) -> {
            val bytes = Base64.decode(src.substringAfter(',', ""), Base64.DEFAULT)
            bitmapFromBytes(bytes)
        }
        src.startsWith("http://", ignoreCase = true) || src.startsWith("https://", ignoreCase = true) -> remoteBitmap(src)
        else -> {
            val file = File(src)
            if (!file.isFile) null else bitmapFromFile(file)
        }
    }
}.getOrNull()

/**
 * Thin UI state for the journal screen.
 *
 * Every mutation now lives in [JournalRepository] — the same instance the Remote
 * Access web server writes through — so a trade saved from a browser and a trade
 * saved from this screen go through one code path, one table and one image
 * folder. What is left here is only what the screen itself owns: filters and the
 * "edit this row" request.
 */
class JournalViewModel(app: Application) : AndroidViewModel(app) {
    private val container = app as PriceAlertApp
    private val repository = container.journal

    val trades = repository.observeTrades()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val strategies = repository.observeStrategies()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val folders = repository.observeFolders()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val _filters = MutableStateFlow(JournalFilters())
    val filters = _filters.asStateFlow()
    private var filtersChosen = false

    @Synchronized
    fun setFilters(value: JournalFilters) {
        filtersChosen = true
        _filters.value = value
    }

    /** Bento used to start with every folder visible. Preserve that on first
     * entry, without overwriting a scope already chosen in Classic or Analyze. */
    @Synchronized
    fun prepareBentoFilters() {
        if (!filtersChosen) {
            _filters.value = _filters.value.copy(journal = "")
            filtersChosen = true
        }
    }

    private val _requestedEditId = MutableStateFlow<Long?>(null)
    val requestedEditId = _requestedEditId.asStateFlow()
    fun requestEdit(id: Long) { _requestedEditId.value = id }
    fun clearRequestedEdit() { _requestedEditId.value = null }

    init {
        viewModelScope.launch(Dispatchers.IO) { repository.seedDefaults() }
    }

    fun addStrategy(name: String) = viewModelScope.launch { repository.addStrategy(name) }

    fun deleteStrategy(name: String) = viewModelScope.launch { repository.deleteStrategy(name) }

    suspend fun storeImage(uri: Uri): String? = repository.storeImage(uri)

    fun saveTrade(trade: TradeEntity) =
        viewModelScope.launch(Dispatchers.IO) { repository.saveTrade(trade) }

    fun deleteTrade(trade: TradeEntity) =
        viewModelScope.launch(Dispatchers.IO) { repository.deleteTrade(trade) }

    fun duplicateTrade(trade: TradeEntity) =
        viewModelScope.launch(Dispatchers.IO) { repository.duplicateTrade(trade) }

    fun clearAll() = viewModelScope.launch(Dispatchers.IO) { repository.clearAll() }

    fun createFolder(name: String) = viewModelScope.launch(Dispatchers.IO) {
        val created = repository.createFolder(name)
        if (created != null) setFilters(filters.value.copy(journal = created.id))
    }

    fun deleteFolder(id: String) = viewModelScope.launch(Dispatchers.IO) {
        repository.deleteFolder(id)
        if (filters.value.journal == id) setFilters(filters.value.copy(journal = "live"))
    }

    suspend fun exportJson(scope: String = "all"): String = repository.exportJson(scope)

    suspend fun importJson(text: String): JournalImportResult = repository.importJson(text)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun JournalScreen(
    viewModel: JournalViewModel = androidx.lifecycle.viewmodel.compose.viewModel(),
    onAnalyze: () -> Unit = {},
) {
    val palette = Dossier.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val trades by viewModel.trades.collectAsState()
    val strategyEntities by viewModel.strategies.collectAsState()
    val strategies = remember(strategyEntities) { strategyEntities.map { it.name } }
    val folders by viewModel.folders.collectAsState()

    var tradeSheetOpen by remember { mutableStateOf(false) }
    var pendingDeleteFolder by remember { mutableStateOf<String?>(null) }
    var editingTrade by remember { mutableStateOf<TradeEntity?>(null) }
    var pendingDeleteTrade by remember { mutableStateOf<TradeEntity?>(null) }
    var pendingDeleteStrategy by remember { mutableStateOf<String?>(null) }
    var clearDialog by remember { mutableStateOf(false) }
    var lightboxSrc by remember { mutableStateOf<String?>(null) }
    var strategyInput by remember { mutableStateOf("") }
    var strategyManagerOpen by remember { mutableStateOf(false) }
    val filters by viewModel.filters.collectAsState()
    var shareTrade by remember { mutableStateOf<TradeEntity?>(null) }
    var detailTradeId by remember { mutableStateOf<Long?>(null) }
    val requestedEditId by viewModel.requestedEditId.collectAsState()

    LaunchedEffect(requestedEditId, trades) {
        requestedEditId?.let { id ->
            trades.firstOrNull { it.id == id }?.let {
                editingTrade = it
                tradeSheetOpen = true
                viewModel.clearRequestedEdit()
            }
        }
    }
    var message by remember { mutableStateOf("") }
    var exportMeta by remember { mutableStateOf("") }
    var exportScope by remember { mutableStateOf("all") }
    var exportScopeDialog by remember { mutableStateOf(false) }

    val createDocument = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri != null) scope.launch {
            runCatching {
                val json = viewModel.exportJson(exportScope)
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray(Charsets.UTF_8)) }
                        ?: error("Could not create the export file")
                }
                val scopedTrades = if (exportScope == "all") trades else trades.filter { it.journal == exportScope }
                val images = scopedTrades.sumOf { journalImages(it).count { image -> image != null } }
                val scopeName = if (exportScope == "all") "All journals"
                    else folders.firstOrNull { it.id == exportScope }?.name ?: exportScope
                exportMeta = "${scopedTrades.size} trades · $images images · $scopeName"
                message = "Exported yildirim-journal.json ✓"
            }.onFailure { message = "Export failed: ${it.message ?: "unknown error"}" }
        }
    }
    val openDocument = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) scope.launch {
            runCatching {
                val text = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                        ?: error("Could not read the selected file")
                }
                val result = viewModel.importJson(text)
                message = "Import: +${result.added} new · ${result.skipped} skipped · ${result.strategiesAdded} strategies ✓"
            }.onFailure { message = "Import failed: ${it.message ?: "invalid backup"}" }
        }
    }

    val journalScopedTrades = remember(trades, filters.journal) {
        trades.filter { filters.journal.isBlank() || it.journal == filters.journal }
    }
    val allStats = remember(journalScopedTrades) { analyzeJournal(journalScopedTrades) }
    val filteredTrades = remember(journalScopedTrades, filters) {
        journalScopedTrades.asSequence()
            .sortedByDescending(::journalTradeDate)
            .filter(filters::includesDate)
            .filter { filters.pair.isBlank() || it.pair == filters.pair }
            .filter { filters.outcome.isBlank() || journalOutcome(it) == filters.outcome }
            .filter { filters.strategy.isBlank() || filters.strategy in journalStrategies(it) }
            .filter { journalMatchesSearch(it, filters.search) }
            .toList()
    }
    val filteredStats = remember(filteredTrades) { analyzeJournal(filteredTrades) }
    // Dossier numbers come from the whole journal, so a filter never renumbers a trade.
    val ranks = remember(trades) { journalRanks(trades) }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            JournalTopBar(
                onExport = { exportScopeDialog = true },
                onImport = { openDocument.launch(arrayOf("application/json", "text/*", "*/*")) },
                onClearAll = { clearDialog = true },
            )
            if (message.isNotBlank() || exportMeta.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    listOf(message, exportMeta).filter(String::isNotBlank).joinToString(" · "),
                    fontFamily = Dossier.fonts.jetbrainsMono,
                    fontSize = 9.sp,
                    color = if (message.contains("✓")) palette.up else palette.dim,
                )
            }
            Spacer(Modifier.height(4.dp))
            var showCreate by remember { mutableStateOf(false) }
            var newJournalName by remember { mutableStateOf("") }
            val selectedIsCustom = folders.firstOrNull { it.id == filters.journal }?.builtin == 0
            Text(
                "Trade dossiers",
                fontFamily = Dossier.fonts.fraunces,
                fontWeight = FontWeight.Bold,
                fontSize = 30.sp,
                color = palette.bone,
            )
            Spacer(Modifier.height(12.dp))
            // Placed on its own full-width row between "Trade dossiers" and the
            // NET RESULT card so "+ New" and every journal folder remain visible.
            JournalScopeChips(
                folders = folders,
                selected = filters.journal,
                onSelect = { viewModel.setFilters(filters.copy(journal = it)) },
                leadingContent = {
                    StrategyFilterChip("+ New", showCreate) { showCreate = !showCreate }
                },
                trailingContent = {
                    if (selectedIsCustom) {
                        StrategyFilterChip("Delete", false) { pendingDeleteFolder = filters.journal }
                    }
                },
            )
            if (showCreate) {
                Spacer(Modifier.height(9.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DossierTextField(newJournalName, { newJournalName = it }, "Journal name",
                        placeholder = "e.g. Scalp live", modifier = Modifier.weight(1f))
                    Text("ADD", Modifier.clip(Dossier.corner(8.dp)).clickable {
                        val clean = newJournalName.trim()
                        if (clean.isNotBlank()) {
                            viewModel.createFolder(clean)
                            newJournalName = ""
                            showCreate = false
                        }
                    }.padding(horizontal = 12.dp, vertical = 12.dp),
                        fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 10.sp,
                        letterSpacing = 1.6.sp, color = palette.red)
                }
            }
        }
        item { JournalStatsCard(allStats, journalScopedTrades.size) }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                DossierButton(
                    "New trade",
                    { editingTrade = null; tradeSheetOpen = true },
                    leadingIcon = Icons.Filled.Add,
                    modifier = Modifier.weight(1.5f),
                )
                DossierButton("Analyze", onAnalyze, variant = ButtonVariant.GHOST,
                    leadingIcon = Icons.Filled.TrendingUp, modifier = Modifier.weight(1f))
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("STRATEGIES · ${strategies.size}", fontFamily = Dossier.fonts.jetbrainsMono,
                    fontSize = 9.5.sp, letterSpacing = 1.6.sp, color = palette.dim)
                Spacer(Modifier.weight(1f))
                Text(
                    "MANAGE",
                    Modifier.clip(Dossier.corner(6.dp)).clickable { strategyManagerOpen = true }
                        .padding(horizontal = 4.dp, vertical = 3.dp),
                    fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 9.5.sp,
                    letterSpacing = 1.6.sp, color = palette.red,
                )
            }
            Spacer(Modifier.height(9.dp))
            if (strategies.isEmpty()) {
                Text("No strategies yet — MANAGE adds the first one.",
                    fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 9.5.sp, color = palette.dim)
            } else {
                StrategyChipRow(strategies, filters.strategy) { chosen ->
                    viewModel.setFilters(filters.copy(strategy = chosen))
                }
            }
        }
        item {
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.Bottom) {
                Text("Trades", Modifier.weight(1f), fontFamily = Dossier.fonts.fraunces,
                    fontWeight = FontWeight.Bold, fontSize = 23.sp, color = palette.bone)
                Text("${filteredTrades.size} total", fontFamily = Dossier.fonts.jetbrainsMono,
                    fontSize = 10.sp, color = palette.dim, modifier = Modifier.padding(bottom = 5.dp))
            }
            Spacer(Modifier.height(11.dp))
            JournalFilterBar(
                pair = filters.pair, outcome = filters.outcome, strategy = filters.strategy,
                search = filters.search, strategies = strategies,
                onPair = { viewModel.setFilters(filters.copy(pair = it)) },
                onOutcome = { viewModel.setFilters(filters.copy(outcome = it)) },
                onStrategy = { viewModel.setFilters(filters.copy(strategy = it)) },
                onSearch = { viewModel.setFilters(filters.copy(search = it)) },
            )
            JournalDateRange(filters, viewModel::setFilters)
            if (filters != JournalFilters(journal = filters.journal)) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                androidx.compose.material3.TextButton(onClick = { viewModel.setFilters(JournalFilters(journal = filters.journal)) }) { Text("Clear filters", color = palette.muted) }
            }
        }
        if (filteredTrades.isEmpty()) {
            item { EmptyHint("No dossiers in filter — add a trade or clear filters.") }
        } else {
            items(filteredTrades, key = { it.externalId.ifBlank { "trade-${it.id}" } }) { trade ->
                FadeUp {
                    JournalTradeCard(
                        trade = trade,
                        rank = ranks[trade.id],
                        onDuplicate = { viewModel.duplicateTrade(trade) },
                        onEdit = { editingTrade = trade; tradeSheetOpen = true },
                        onDelete = { pendingDeleteTrade = trade },
                        onViewImage = { lightboxSrc = it },
                        onShare = { shareTrade = trade },
                        onOpen = { detailTradeId = trade.id },
                    )
                }
            }
        }
        item { Spacer(Modifier.height(16.dp)) }
    }

    if (tradeSheetOpen) {
        ModalBottomSheet(
            onDismissRequest = { tradeSheetOpen = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = palette.panel, contentColor = palette.bone,
        ) {
            JournalTradeForm(
                initial = editingTrade,
                strategies = strategies,
                journals = folders,
                defaultJournal = filters.journal.ifBlank { "live" },
                onAddStrategy = viewModel::addStrategy,
                onStoreImage = { viewModel.storeImage(it) },
                onSave = { trade -> viewModel.saveTrade(trade); tradeSheetOpen = false },
            )
        }
    }
    pendingDeleteTrade?.let { trade ->
        DossierConfirmDialog(
            title = "Delete this trade?",
            message = "This trade and its locally stored images will be removed. This cannot be undone.",
            confirmLabel = "Delete",
            onConfirm = { viewModel.deleteTrade(trade); pendingDeleteTrade = null },
            onDismiss = { pendingDeleteTrade = null },
        )
    }
    pendingDeleteFolder?.let { id ->
        val name = folders.firstOrNull { it.id == id }?.name ?: "This journal"
        DossierConfirmDialog(
            title = "Delete “$name”?",
            message = "Trades filed in “$name” move to Live — no entries are deleted.",
            confirmLabel = "Delete journal",
            onConfirm = { viewModel.deleteFolder(id); pendingDeleteFolder = null },
            onDismiss = { pendingDeleteFolder = null },
        )
    }
    pendingDeleteStrategy?.let { name ->
        DossierConfirmDialog(
            title = "Remove this strategy?",
            message = "Trades filed under “$name” keep the name — the list just stops offering it, just like the website.",
            confirmLabel = "Remove",
            onConfirm = { viewModel.deleteStrategy(name); pendingDeleteStrategy = null },
            onDismiss = { pendingDeleteStrategy = null },
        )
    }
    if (exportScopeDialog) {
        ExportJournalDialog(
            folders = folders,
            tradesByJournal = trades.groupingBy { it.journal }.eachCount(),
            onPick = { scope ->
                exportScope = scope
                exportScopeDialog = false
                val tag = if (scope == "all") "" else "-$scope"
                createDocument.launch("yildirim-journal$tag.json")
            },
            onDismiss = { exportScopeDialog = false },
        )
    }
    if (clearDialog) {
        DossierConfirmDialog(
            title = "Clear all dossiers?",
            message = "This removes every local trade and its images. This cannot be undone.",
            confirmLabel = "Clear all",
            onConfirm = { viewModel.clearAll(); clearDialog = false },
            onDismiss = { clearDialog = false },
        )
    }
    lightboxSrc?.let { src ->
        ImageLightbox(
            src = src,
            onDismiss = { lightboxSrc = null },
            onOpenSource = {
                if (src.startsWith("http://", true) || src.startsWith("https://", true)) {
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(src))) }
                }
            },
        )
    }
    shareTrade?.let { trade ->
        JournalShareDialog(
            trade = trade,
            onDismiss = { shareTrade = null },
        )
    }
    trades.firstOrNull { it.id == detailTradeId }?.let { trade ->
        val folderName = folders.firstOrNull { it.id == trade.journal }?.name ?: trade.journal
        TradeDossierDialog(
            trade = trade,
            rank = ranks[trade.id],
            folderName = folderName,
            onDismiss = { detailTradeId = null },
            onViewImage = { lightboxSrc = it },
            onShare = { shareTrade = trade },
            onDuplicate = { viewModel.duplicateTrade(trade) },
            onEdit = { detailTradeId = null; editingTrade = trade; tradeSheetOpen = true },
            onDelete = { detailTradeId = null; pendingDeleteTrade = trade },
        )
    }
    if (strategyManagerOpen) {
        StrategyManagerSheet(
            strategies = strategies,
            value = strategyInput,
            onValue = { strategyInput = it },
            onAdd = {
                val clean = strategyInput.trim()
                if (clean.isNotBlank()) {
                    viewModel.addStrategy(clean)
                    strategyInput = ""
                }
            },
            onDelete = { pendingDeleteStrategy = it },
            onDismiss = { strategyManagerOpen = false },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun JournalAnalysisScreen(
    viewModel: JournalViewModel,
    onBack: () -> Unit,
) {
    val palette = Dossier.colors
    val context = LocalContext.current
    val trades by viewModel.trades.collectAsState()
    val strategyEntities by viewModel.strategies.collectAsState()
    val strategies = remember(strategyEntities) { strategyEntities.map { it.name } }
    val folders by viewModel.folders.collectAsState()
    val filters by viewModel.filters.collectAsState()
    var page by remember { mutableStateOf(JournalAnalyzePage.OVERVIEW) }
    var calendarMonth by remember { mutableStateOf(YearMonth.now()) }
    var calendarDay by remember { mutableStateOf<String?>(null) }
    var calendarDaySheet by remember { mutableStateOf<String?>(null) }
    var detailTradeId by remember { mutableStateOf<Long?>(null) }
    var editingTrade by remember { mutableStateOf<TradeEntity?>(null) }
    var tradeSheetOpen by remember { mutableStateOf(false) }
    var shareTrade by remember { mutableStateOf<TradeEntity?>(null) }
    var lightboxSrc by remember { mutableStateOf<String?>(null) }
    var deleteTrade by remember { mutableStateOf<TradeEntity?>(null) }
    val ranks = remember(trades) { journalRanks(trades) }
    val journalScopedTrades = remember(trades, filters.journal) {
        trades.filter { filters.journal.isBlank() || it.journal == filters.journal }
    }
    val filteredTrades = remember(journalScopedTrades, filters) {
        journalScopedTrades.asSequence().sortedByDescending(::journalTradeDate)
            .filter(filters::includesDate)
            .filter { filters.pair.isBlank() || it.pair == filters.pair }
            .filter { filters.outcome.isBlank() || journalOutcome(it) == filters.outcome }
            .filter { filters.strategy.isBlank() || filters.strategy in journalStrategies(it) }
            .filter { trade -> journalMatchesSearch(trade, filters.search) }
            .toList()
    }
    val stats = remember(filteredTrades) { analyzeJournal(filteredTrades) }
    // The overview's curve is the journal itself: one node per record, so a tap on
    // the curve can hand back the trades behind a point — the Bento analysis'
    // behaviour, drawn in Classic ink. Ranks come from every trade so a filtered
    // view still prints each dossier's own number.
    var equityPick by remember { mutableIntStateOf(-1) }
    val equity = remember(filteredTrades, trades) { bentoEquityModel(filteredTrades, trades) }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { BentoIcon(Icons.Filled.KeyboardArrowLeft, "Back to journal", tint = palette.bone) }
                Column(Modifier.weight(1f)) {
                    MonoLabel("JOURNAL", palette.muted)
                    Text("Analyze", fontFamily = Dossier.fonts.fraunces, fontWeight = FontWeight.Bold, fontSize = 34.sp, color = palette.bone)
                }
                Text("${filteredTrades.size} trades", Modifier.clip(Dossier.corner(999.dp)).background(palette.panel)
                    .border(1.dp, palette.line, Dossier.corner(999.dp)).padding(horizontal = 12.dp, vertical = 8.dp),
                    fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 10.sp, color = palette.muted)
            }
        }
        item {
            JournalScopeChips(
                folders = folders,
                selected = filters.journal,
                onSelect = { viewModel.setFilters(filters.copy(journal = it)) },
            )
        }
        item { AnalysisNavigation(selected = page, onSelect = { page = it; calendarDay = null; calendarDaySheet = null }) }
        item {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PillSelect(filters.pair.ifBlank { "All pairs" }, listOf("") + JOURNAL_PAIRS, { it.ifBlank { "All pairs" } }, { viewModel.setFilters(filters.copy(pair = it)) })
                PillSelect(filters.outcome.ifBlank { "All outcomes" }, listOf("", "WIN", "LOSS", "BE"), { it.ifBlank { "All outcomes" } }, { viewModel.setFilters(filters.copy(outcome = it)) })
                PillSelect(filters.strategy.ifBlank { "All strategies" }, listOf("") + strategies, { it.ifBlank { "All strategies" } }, { viewModel.setFilters(filters.copy(strategy = it)) })
            }
            JournalDateRange(filters, viewModel::setFilters)
            var searchOpen by remember { mutableStateOf(filters.search.isNotBlank()) }
            Text("Search notes / tags", Modifier.clickable { searchOpen = !searchOpen }.padding(top = 8.dp), fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 9.sp, color = palette.muted)
            if (searchOpen) JournalSearchField(filters.search) { viewModel.setFilters(filters.copy(search = it)) }
        }
        item {
            when (page) {
                JournalAnalyzePage.OVERVIEW -> OverviewAnalysis(
                    trades = filteredTrades,
                    stats = stats,
                    equity = equity,
                    selectedIndex = equityPick.takeIf { it >= 0 },
                    onSelect = { equityPick = it },
                    onOpenTrade = { detailTradeId = it.id },
                )
                JournalAnalyzePage.STRATEGY -> StrategyAnalysis(filteredTrades, stats)
                JournalAnalyzePage.CALENDAR -> CalendarAnalysis(
                    trades = filteredTrades,
                    ranks = ranks,
                    month = calendarMonth,
                    selectedDay = calendarDay,
                    onMonth = { calendarMonth = it; calendarDay = null; calendarDaySheet = null },
                    onDay = { day ->
                        calendarDay = day
                        calendarDaySheet = day
                    },
                    onClearDay = { calendarDay = null },
                    onOpen = { detailTradeId = it.id },
                    onShare = { shareTrade = it },
                    onEdit = { editingTrade = it; tradeSheetOpen = true },
                    onDelete = { deleteTrade = it },
                    onDuplicate = viewModel::duplicateTrade,
                    onViewImage = { lightboxSrc = it },
                )
            }
        }
        item { Spacer(Modifier.height(18.dp)) }
    }
    deleteTrade?.let { trade ->
        DossierConfirmDialog(
            title = "Delete this trade?",
            message = "This trade and its locally stored images will be removed. This cannot be undone.",
            confirmLabel = "Delete",
            onConfirm = { viewModel.deleteTrade(trade); deleteTrade = null },
            onDismiss = { deleteTrade = null },
        )
    }
    calendarDaySheet?.let { day ->
        val dayTrades = remember(filteredTrades, day) {
            filteredTrades
                .filter { journalTradeDate(it) == day }
                .sortedWith(
                    compareByDescending<TradeEntity> { journalTradeDate(it) }
                        .thenByDescending { it.createdAt }
                        .thenByDescending { it.id },
                )
        }
        CalendarDayTradesDialog(
            date = day,
            trades = dayTrades,
            ranks = ranks,
            onDismiss = { calendarDaySheet = null },
            onOpen = { detailTradeId = it.id },
            onShare = { shareTrade = it },
            onDuplicate = viewModel::duplicateTrade,
            onEdit = { editingTrade = it; tradeSheetOpen = true },
            onDelete = { deleteTrade = it },
            onViewImage = { lightboxSrc = it },
        )
    }
    trades.firstOrNull { it.id == detailTradeId }?.let { trade ->
        val folderName = folders.firstOrNull { it.id == trade.journal }?.name ?: trade.journal
        TradeDossierDialog(
            trade = trade,
            rank = ranks[trade.id],
            folderName = folderName,
            onDismiss = { detailTradeId = null },
            onViewImage = { lightboxSrc = it },
            onShare = { shareTrade = trade },
            onDuplicate = { viewModel.duplicateTrade(trade) },
            onEdit = { detailTradeId = null; editingTrade = trade; tradeSheetOpen = true },
            onDelete = { detailTradeId = null; deleteTrade = trade },
        )
    }
    if (tradeSheetOpen) {
        ModalBottomSheet(
            onDismissRequest = { tradeSheetOpen = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = palette.panel, contentColor = palette.bone,
        ) {
            JournalTradeForm(
                initial = editingTrade,
                strategies = strategies,
                journals = folders,
                defaultJournal = filters.journal.ifBlank { "live" },
                onAddStrategy = viewModel::addStrategy,
                onStoreImage = { viewModel.storeImage(it) },
                onSave = { trade -> viewModel.saveTrade(trade); tradeSheetOpen = false },
            )
        }
    }
    shareTrade?.let { trade ->
        JournalShareDialog(
            trade = trade,
            onDismiss = { shareTrade = null },
        )
    }
    lightboxSrc?.let { src ->
        ImageLightbox(
            src = src,
            onDismiss = { lightboxSrc = null },
            onOpenSource = {
                if (src.startsWith("http://", true) || src.startsWith("https://", true)) {
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(src))) }
                }
            },
        )
    }
}

/**
 * The journal's header row: the `— JOURNAL` eyebrow on the left and the
 * overflow menu (`Export JSON`, `Import JSON`, `Clear all dossiers`) on the right.
 */
@Composable
private fun JournalTopBar(onExport: () -> Unit, onImport: () -> Unit, onClearAll: () -> Unit) {
    val palette = Dossier.colors
    var menu by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(16.dp).height(2.dp).background(palette.red))
        Spacer(Modifier.width(9.dp))
        Text("JOURNAL", fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 10.sp,
            letterSpacing = 2.2.sp, color = palette.muted)
        Spacer(Modifier.weight(1f))
        Box {
            IconButton(onClick = { menu = true }) {
                BentoIcon(Icons.Filled.MoreVert, "Journal options", tint = palette.bone)
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(
                    text = { Text("Export JSON") },
                    leadingIcon = { BentoIcon(Icons.Filled.FileDownload, null) },
                    onClick = { menu = false; onExport() },
                )
                DropdownMenuItem(
                    text = { Text("Import JSON") },
                    leadingIcon = { BentoIcon(Icons.Filled.FileUpload, null) },
                    onClick = { menu = false; onImport() },
                )
                DropdownMenuItem(
                    text = { Text("Clear all dossiers", color = Dossier.colors.red) },
                    leadingIcon = { BentoIcon(Icons.Filled.Delete, null, tint = Dossier.colors.red) },
                    onClick = { menu = false; onClearAll() },
                )
            }
        }
    }
}

/**
 * Performance card uses an explicit themed surface/foreground pair, never an
 * inversion of the body text colour. Semantic PnL colours are tested on it.
 */
@Composable
private fun JournalStatsCard(stats: JournalStats, count: Int) {
    val palette = Dossier.colors
    val card = palette.feature
    val onCard = palette.onFeature
    val onCardDim = palette.onFeature.copy(alpha = .75f)
    val hairline = palette.onFeature.copy(alpha = .14f)
    val accent = if (stats.net < 0) palette.featureDown else palette.featureUp
    val decided = stats.wins + stats.losses
    val winRate = journalWinRate(stats.wins, stats.losses)
    val hasPnl = stats.pnlTrades.isNotEmpty()
    Column(Modifier.fillMaxWidth().clip(Dossier.corner(20.dp)).background(card).padding(20.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "NET RESULT · $count ${if (count == 1) "TRADE" else "TRADES"}",
                fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 9.5.sp,
                letterSpacing = 1.6.sp, color = onCardDim,
            )
            Spacer(Modifier.weight(1f))
            Text("ALL TIME", fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 9.5.sp,
                letterSpacing = 1.6.sp, color = onCardDim)
        }
        Spacer(Modifier.height(14.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                if (hasPnl) "${if (stats.net >= 0) "+" else "-"}${String.format(Locale.US, "%.2f", kotlin.math.abs(stats.net))}" else "—",
                fontFamily = Dossier.fonts.fraunces, fontWeight = FontWeight.Bold,
                fontSize = 46.sp, lineHeight = 46.sp,
                color = if (hasPnl) accent else onCardDim,
            )
            if (hasPnl) {
                Spacer(Modifier.width(8.dp))
                Text("%", Modifier.padding(bottom = 7.dp), fontFamily = Dossier.fonts.jetbrainsMono,
                    fontSize = 11.sp, letterSpacing = 1.sp, color = onCardDim)
            }
        }
        Spacer(Modifier.height(16.dp))
        Box(Modifier.fillMaxWidth().height(6.dp).clip(Dossier.corner(999.dp)).background(hairline)) {
            if (winRate != null) {
                Box(Modifier.fillMaxWidth((winRate / 100f).coerceIn(.02f, 1f)).height(6.dp)
                    .clip(Dossier.corner(999.dp)).background(accent))
            }
        }
        Spacer(Modifier.height(18.dp))
        Box(Modifier.fillMaxWidth().height(1.dp).background(hairline))
        Spacer(Modifier.height(14.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            JournalStatCell("TRADES", count.toString(), onCard, onCardDim, Modifier.weight(1f))
            Box(Modifier.width(1.dp).height(42.dp).background(hairline))
            JournalStatCell("WIN RATE", winRate?.let { "$it%" } ?: "—", onCard, onCardDim, Modifier.weight(1f))
            Box(Modifier.width(1.dp).height(42.dp).background(hairline))
            JournalStatCell("W / L / BE", "${stats.wins} / ${stats.losses} / ${stats.breakeven}",
                onCard, onCardDim, Modifier.weight(1.2f))
        }
    }
}

@Composable
private fun JournalStatCell(label: String, value: String, onCard: Color, dim: Color, modifier: Modifier) {
    Column(modifier) {
        Text(label, fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 9.sp,
            letterSpacing = 1.4.sp, color = dim, maxLines = 1)
        Spacer(Modifier.height(7.dp))
        Text(value, fontFamily = Dossier.fonts.fraunces, fontWeight = FontWeight.SemiBold,
            fontSize = 21.sp, color = onCard, maxLines = 1)
    }
}

/** The mockup's strategy row: "All" plus one chip per strategy, as a filter. */
@Composable
private fun StrategyChipRow(strategies: List<String>, selected: String, onSelect: (String) -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        StrategyFilterChip("All", selected.isBlank()) { onSelect("") }
        strategies.forEach { name ->
            StrategyFilterChip(name, selected == name) { onSelect(if (selected == name) "" else name) }
        }
    }
}

@Composable
private fun StrategyFilterChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val palette = Dossier.colors
    Box(
        Modifier.clip(Dossier.corner(999.dp))
            .background(if (selected) palette.filled else palette.panel2)
            .border(1.dp, if (selected) palette.filled else palette.line, Dossier.corner(999.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 11.dp),
    ) {
        Text(label, fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 10.sp,
            color = if (selected) palette.onFilled else palette.bone, maxLines = 1)
    }
}

/**
 * Add / remove strategies — the part of the old inline bar the mockup hides
 * behind "MANAGE". Trades keep the names they were saved with, so removing a
 * strategy never touches a dossier.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StrategyManagerSheet(
    strategies: List<String>,
    value: String,
    onValue: (String) -> Unit,
    onAdd: () -> Unit,
    onDelete: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = Dossier.colors
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = palette.panel,
        contentColor = palette.bone,
    ) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 18.dp).padding(bottom = 26.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            MonoLabel("MANAGE STRATEGIES", palette.red)
            Text(
                "Strategies are the journal's filing system. Removing one leaves the dossiers that used it untouched.",
                fontFamily = Dossier.fonts.inter, fontSize = 10.5.sp, lineHeight = 16.sp, color = palette.dim,
            )
            if (strategies.isEmpty()) EmptyHint("No strategies yet — add the first one below.")
            strategies.forEach { name ->
                Row(
                    Modifier.fillMaxWidth().clip(Dossier.corner(10.dp)).background(palette.panel2)
                        .border(1.dp, palette.line, Dossier.corner(10.dp))
                        .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(name, Modifier.weight(1f), fontFamily = Dossier.fonts.jetbrainsMono,
                        fontSize = 10.5.sp, color = palette.bone, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    IconButton(onClick = { onDelete(name) }, modifier = Modifier.size(32.dp)) {
                        BentoIcon(Icons.Filled.Close, "Remove $name", tint = palette.dim, modifier = Modifier.size(15.dp))
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                DossierTextField(value, onValue, "New strategy", modifier = Modifier.weight(1f),
                    placeholder = "e.g. BOS retest 15m")
                DossierButton("+ Add", onAdd, variant = ButtonVariant.GHOST)
            }
        }
    }
}

@Composable
private fun AnalysisNavigation(selected: JournalAnalyzePage, onSelect: (JournalAnalyzePage) -> Unit) {
    val palette = Dossier.colors
    Row(Modifier.fillMaxWidth().border(1.dp, palette.line), horizontalArrangement = Arrangement.spacedBy(0.dp)) {
        JournalAnalyzePage.entries.forEach { page ->
            Column(Modifier.weight(1f).clickable { onSelect(page) }, horizontalAlignment = Alignment.CenterHorizontally) {
                Text(page.label, Modifier.padding(vertical = 16.dp), fontFamily = Dossier.fonts.jetbrainsMono,
                    fontSize = 11.sp, color = if (selected == page) palette.bone else palette.muted)
                Box(Modifier.fillMaxWidth().height(2.dp).background(if (selected == page) palette.red else Color.Transparent))
            }
        }
    }
}

@Composable
private fun JournalFilterBar(
    pair: String, outcome: String, strategy: String, search: String, strategies: List<String>,
    onPair: (String) -> Unit, onOutcome: (String) -> Unit, onStrategy: (String) -> Unit, onSearch: (String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        JournalSearchField(search, onSearch)
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PillSelect(pair.ifBlank { "All pairs" }, listOf("") + JOURNAL_PAIRS,
                { it.ifBlank { "All pairs" } }, onPair)
            PillSelect(outcome.ifBlank { "All outcomes" }, listOf("", "WIN", "LOSS", "BE"),
                { it.ifBlank { "All outcomes" } }, onOutcome)
            PillSelect(strategy.ifBlank { "All strategies" }, listOf("") + strategies,
                { it.ifBlank { "All strategies" } }, onStrategy)
        }
    }
}

/** The mockup's rounded search box: icon, mono placeholder, no outlined label. */
@Composable
private fun JournalSearchField(value: String, onValue: (String) -> Unit) {
    val palette = Dossier.colors
    Row(
        Modifier.fillMaxWidth().clip(Dossier.corner(14.dp)).background(palette.panel2)
            .border(1.dp, palette.line, Dossier.corner(14.dp))
            .padding(horizontal = 14.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BentoIcon(Icons.Filled.Search, "Search dossiers", tint = palette.dim, modifier = Modifier.size(17.dp))
        Spacer(Modifier.width(10.dp))
        BasicTextField(
            value = value,
            onValueChange = onValue,
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            textStyle = androidx.compose.ui.text.TextStyle(
                fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 11.sp, color = palette.bone,
            ),
            cursorBrush = androidx.compose.ui.graphics.SolidColor(palette.bone),
            decorationBox = { inner ->
                if (value.isEmpty()) {
                    Text("Search pair, note, tag — try tag:breakout -news", fontFamily = Dossier.fonts.jetbrainsMono,
                        fontSize = 11.sp, color = palette.dim)
                }
                inner()
            },
        )
    }
}

/** Stadium dropdown chip — "All pairs ⌄" in the mockup. */
@Composable
private fun PillSelect(selected: String, options: List<String>, labelOf: (String) -> String, onSelect: (String) -> Unit) {
    val palette = Dossier.colors
    var expanded by remember { mutableStateOf(false) }
    Box {
        Row(
            Modifier.clip(Dossier.corner(999.dp)).background(palette.panel2)
                .border(1.dp, palette.line, Dossier.corner(999.dp))
                .clickable { expanded = !expanded }
                .padding(horizontal = 14.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(selected, fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 10.sp,
                color = palette.bone, maxLines = 1)
            Spacer(Modifier.width(4.dp))
            BentoIcon(Icons.Filled.ArrowDropDown, null, tint = palette.bone, modifier = Modifier.size(17.dp))
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            val spotlight = remember { mutableStateOf(-1) }
            options.forEachIndexed { index, option ->
                SpotlightDropdownMenuItem(index, spotlight, text = { Text(labelOf(option)) },
                    onClick = { onSelect(option); expanded = false })
            }
        }
    }
}

@Composable
private fun MenuSelect(label: String, selected: String, options: List<String>, onSelect: (String) -> Unit) {
    val palette = Dossier.colors
    var expanded by remember { mutableStateOf(false) }
    Box {
        Row(Modifier.clip(Dossier.corner(5.dp)).background(palette.panel).border(1.dp, palette.line, Dossier.corner(5.dp))
            .clickable { expanded = !expanded }.padding(horizontal = 10.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
            Column {
                MonoLabel(label.uppercase(), palette.dim)
                Text(selected, fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 10.sp, color = palette.bone, maxLines = 1)
            }
            Spacer(Modifier.width(5.dp))
            BentoIcon(Icons.Filled.SwapHoriz, null, tint = palette.muted, modifier = Modifier.size(15.dp))
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            val spotlight = remember { mutableStateOf(-1) }
            options.forEachIndexed { index, option ->
                val text = when {
                    option.isBlank() && label == "Pair" -> "All pairs"
                    option.isBlank() && label == "Outcome" -> "All outcomes"
                    option.isBlank() -> "All strategies"
                    else -> option
                }
                SpotlightDropdownMenuItem(index, spotlight, text = { Text(text) },
                    onClick = { onSelect(option); expanded = false })
            }
        }
    }
}

@Composable
private fun AnalysisPanel(content: @Composable ColumnScope.() -> Unit) {
    val palette = Dossier.colors
    Column(Modifier.fillMaxWidth().clip(Dossier.corner(22.dp)).background(palette.panel)
        .border(1.dp, palette.line, Dossier.corner(22.dp)).padding(18.dp), content = content)
}

@Composable
private fun OverviewAnalysis(
    trades: List<TradeEntity>,
    stats: JournalStats,
    equity: BentoEquityModel,
    selectedIndex: Int?,
    onSelect: (Int) -> Unit,
    onOpenTrade: (TradeEntity) -> Unit,
) {
    val palette = Dossier.colors
    val picked = selectedIndex?.takeIf { it in equity.points.indices }?.let { equity.points[it] }
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Column(Modifier.fillMaxWidth().clip(Dossier.corner(24.dp)).background(palette.feature).padding(22.dp)) {
            MonoLabel("NET RESULT · ALL TIME", palette.onFeature.copy(alpha = .75f))
            Spacer(Modifier.height(14.dp))
            Text(String.format(Locale.US, "%+.2f", stats.net) + " %", fontFamily = Dossier.fonts.fraunces,
                fontSize = 40.sp, fontWeight = FontWeight.Bold, color = if (stats.net < 0) palette.featureDown else palette.featureUp)
            Spacer(Modifier.height(14.dp))
            ClassicEquityNodes(equity, selectedIndex, onSelect)
            Spacer(Modifier.height(8.dp))
            MonoLabel("EQUITY CURVE · ONE NODE PER TRADE · OLDEST TO NEWEST", palette.onFeature.copy(alpha = .75f))
        }
        if (picked != null) {
            ClassicEquityDayPanel(equity, picked, onOpenTrade)
        } else if (equity.hasPoints) {
            MonoLabel("TAP A NODE ON THE CURVE TO SEE THAT DAY'S TRADES", palette.muted)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            AnalysisKpi("WIN RATE", journalWinRate(stats.wins, stats.losses)?.let { "$it%" } ?: "—", Modifier.weight(1f), "${stats.wins}W · ${stats.losses}L · ${stats.breakeven}BE")
            AnalysisKpi("PROFIT FACTOR", stats.profitFactor?.let { String.format(Locale.US, "%.2f", it) } ?: if (stats.grossProfit > 0) "∞" else "—", Modifier.weight(1f), String.format(Locale.US, "+%.0f%% won · %.0f%% lost", stats.grossProfit, -stats.grossLoss))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            AnalysisKpi("EXPECTANCY", stats.expectancy?.let { String.format(Locale.US, "%+.2f%%", it) } ?: "—", Modifier.weight(1f), "% per trade")
            AnalysisKpi("AVG WIN / LOSS", if (stats.averageWin != null && stats.averageLoss != null && stats.averageLoss != 0.0) String.format(Locale.US, "%.1f×", kotlin.math.abs(stats.averageWin / stats.averageLoss)) else "—", Modifier.weight(1f), "${stats.averageWin?.let { String.format(Locale.US, "%+.2f%%", it) } ?: "—"} / ${stats.averageLoss?.let { String.format(Locale.US, "%+.2f%%", it) } ?: "—"}")
        }
        AnalysisPanel { MonoLabel("OUTCOMES", palette.muted); Spacer(Modifier.height(12.dp)); OutcomeDonut(stats) }
        AnalysisPanel {
            MonoLabel("LONG / SHORT", palette.muted)
            listOf(Triple("Long", stats.longCount, stats.longWinRate), Triple("Short", stats.shortCount, stats.shortWinRate)).forEach { (label, count, rate) ->
                Spacer(Modifier.height(14.dp))
                Row { MonoLabel("$label · $count trades", palette.bone, Modifier.weight(1f)); MonoLabel("${rate?.let { "$it%" } ?: "—"} win", palette.up) }
                Spacer(Modifier.height(7.dp))
                Box(Modifier.fillMaxWidth().height(7.dp).clip(Dossier.corner(99.dp)).background(palette.panel2)) {
                    Box(Modifier.fillMaxWidth(((rate ?: 0) / 100f).coerceIn(0f, 1f)).height(7.dp).background(palette.up))
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            AnalysisKpi("BEST TRADE", stats.best?.second?.let { String.format(Locale.US, "%+.2f%%", it) } ?: "—", Modifier.weight(1f), stats.best?.first?.let { "${it.pair} · ${journalTradeDate(it)}" } ?: "No trades")
            AnalysisKpi("WORST TRADE", stats.worst?.second?.let { String.format(Locale.US, "%+.2f%%", it) } ?: "—", Modifier.weight(1f), stats.worst?.first?.let { "${it.pair} · ${journalTradeDate(it)}" } ?: "No trades")
        }
    }
}

@Composable
private fun AnalysisKpi(title: String, value: String, modifier: Modifier, detail: String = "") {
    val palette = Dossier.colors
    Column(modifier.clip(Dossier.corner(20.dp)).background(palette.panel).border(1.dp, palette.line, Dossier.corner(20.dp)).padding(14.dp)) {
        Text(title, fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 9.sp, letterSpacing = 1.sp, color = palette.muted)
        Spacer(Modifier.height(10.dp))
        Text(value, fontFamily = Dossier.fonts.fraunces, fontWeight = FontWeight.Bold, fontSize = 29.sp,
            color = if (value.startsWith("+")) palette.up else if (value.startsWith("-")) palette.red else palette.bone)
        Spacer(Modifier.height(5.dp))
        Text(detail, fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 8.sp, color = palette.muted)
    }
}

@Composable
private fun OutcomeDonut(stats: JournalStats) {
    val palette = Dossier.colors
    val total = stats.wins + stats.losses + stats.breakeven
    val decided = stats.wins + stats.losses
    val wr = journalWinRate(stats.wins, stats.losses) ?: 0
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.dp)) {
        Box(Modifier.size(124.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize().padding(7.dp)) {
                val stroke = 15.dp.toPx()
                drawArc(palette.line, -90f, 360f, false, style = Stroke(stroke))
                if (total > 0) {
                    val winSweep = 360f * stats.wins / total
                    val lossSweep = 360f * stats.losses / total
                    val beSweep = 360f * stats.breakeven / total
                    var angle = -90f
                    if (winSweep > 0) { drawArc(palette.up, angle, winSweep, false, style = Stroke(stroke)); angle += winSweep }
                    if (lossSweep > 0) { drawArc(palette.red, angle, lossSweep, false, style = Stroke(stroke)); angle += lossSweep }
                    if (beSweep > 0) drawArc(palette.bone.copy(alpha = .55f), angle, beSweep, false, style = Stroke(stroke))
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(total.toString(), fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 18.sp, color = palette.bone)
                // The ring splits decided results only. An idea still open on the
                // chart is not a breakeven close, so calling this "TRADES" would
                // overstate what the ring covers.
                MonoLabel("DECIDED", palette.dim)
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            LegendRow("WIN", stats.wins, palette.up, if (total == 0) 0 else stats.wins * 100 / total)
            LegendRow("LOSS", stats.losses, palette.red, if (total == 0) 0 else stats.losses * 100 / total)
            LegendRow("BE", stats.breakeven, palette.bone, if (total == 0) 0 else stats.breakeven * 100 / total)
        }
    }
}

@Composable
private fun LegendRow(label: String, count: Int, color: androidx.compose.ui.graphics.Color, percent: Int) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(9.dp).background(color))
        Spacer(Modifier.width(7.dp))
        Text("$label  $count · $percent%", fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 10.sp, color = Dossier.colors.muted)
    }
}

@Composable
private fun PnlHistogram(values: List<Double>) {
    val palette = Dossier.colors
    if (values.isEmpty()) {
        Box(Modifier.fillMaxWidth().height(120.dp), contentAlignment = Alignment.Center) {
            Text("No PnL yet — add PnL per trade", fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 10.sp, color = palette.dim)
        }
        return
    }
    val bins = remember(values) {
        val min = values.minOrNull() ?: 0.0
        val max = values.maxOrNull() ?: min
        val step = (max - min).takeIf { it > 0.0 }?.div(8) ?: 1.0
        val counts = MutableList(8) { 0 }
        values.forEach { counts[(((it - min) / step).toInt()).coerceIn(0, 7)]++ }
        Triple(min, step, counts)
    }
    Row(Modifier.fillMaxWidth().height(130.dp), horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.Bottom) {
        bins.third.forEachIndexed { index, count ->
            Column(Modifier.weight(1f).fillMaxSize(), verticalArrangement = Arrangement.Bottom, horizontalAlignment = Alignment.CenterHorizontally) {
                if (count > 0) Text(count.toString(), fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 8.sp, color = palette.muted)
                val fraction = count.toFloat() / (bins.third.maxOrNull()?.coerceAtLeast(1) ?: 1)
                Box(Modifier.fillMaxWidth(.78f).height((fraction * 82f).dp.coerceAtLeast(if (count > 0) 4.dp else 1.dp))
                    .background(if (bins.first + bins.second * (index + .5) >= 0) palette.up else palette.red))
                Text(String.format(Locale.US, "%.0f%%", bins.first + bins.second * index),
                    fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 7.sp, color = palette.dim, maxLines = 1)
            }
        }
    }
}

@Composable
private fun EquityCurve(values: List<Double>, inverted: Boolean = false) {
    val palette = Dossier.colors
    if (values.size < 2) {
        Box(Modifier.fillMaxWidth().height(120.dp), contentAlignment = Alignment.Center) {
            Text("No PnL yet", fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 10.sp, color = if (inverted) palette.onFeature.copy(alpha = .75f) else palette.dim)
        }
        return
    }
    Canvas(Modifier.fillMaxWidth().height(150.dp).background(if (inverted) palette.feature else palette.bg)) {
        val min = minOf(values.minOrNull() ?: 0.0, 0.0)
        val max = maxOf(values.maxOrNull() ?: 0.0, 0.0)
        val span = (max - min).takeIf { it > 0.0 } ?: 1.0
        val pad = 10f
        val path = Path()
        values.forEachIndexed { i, value ->
            val x = pad + (i.toFloat() / (values.lastIndex.coerceAtLeast(1))) * (size.width - pad * 2)
            val y = pad + (1f - ((value - min) / span).toFloat()) * (size.height - pad * 2)
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        val zeroY = pad + (1f - ((0.0 - min) / span).toFloat()) * (size.height - pad * 2)
        drawLine(if (inverted) palette.onFeature.copy(alpha = .2f) else palette.lineStrong, androidx.compose.ui.geometry.Offset(pad, zeroY), androidx.compose.ui.geometry.Offset(size.width - pad, zeroY), 1f)
        val curveColor = if (inverted) (if (values.last() >= values.first()) palette.featureUp else palette.featureDown) else if (values.last() >= values.first()) palette.up else palette.red
        val area = Path().apply { addPath(path); lineTo(size.width - pad, size.height - pad); lineTo(pad, size.height - pad); close() }
        drawPath(area, androidx.compose.ui.graphics.Brush.verticalGradient(listOf(curveColor.copy(alpha = .25f), Color.Transparent)))
        drawPath(path, curveColor, style = Stroke(width = 2.2f))
    }
}

/**
 * The Classic take on the Bento equity hero: the curve is built from the trades
 * themselves — one node per journal record, wins as circles and losses as
 * squares, the web's marker language — and a tap picks the nearest node so the
 * day panel under the hero can hand back the trades behind it. Same geometry as
 * `BentoRealisedChart`, drawn in the Classic palette on the feature card.
 */
@Composable
private fun ClassicEquityNodes(model: BentoEquityModel, selectedIndex: Int?, onSelect: (Int) -> Unit) {
    val palette = Dossier.colors
    val points = model.points
    if (points.size < 2) {
        Box(Modifier.fillMaxWidth().height(120.dp), contentAlignment = Alignment.Center) {
            Text("No PnL yet", fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 10.sp,
                color = palette.onFeature.copy(alpha = .75f))
        }
        return
    }
    val active = selectedIndex?.takeIf { it in points.indices }
    val axisIndices = listOf(0, (points.size - 1) / 3, (points.size - 1) * 2 / 3, points.lastIndex).distinct()
    val lineColor = if (points.last().cumulative >= points.first().cumulative) palette.featureUp else palette.featureDown
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            MonoLabel("CUMULATIVE REALISED P&L", palette.onFeature.copy(alpha = .75f), Modifier.weight(1f))
            MonoLabel(if (active == null) "TAP A NODE" else "${active + 1} / ${points.size}",
                palette.onFeature.copy(alpha = .6f))
        }
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(150.dp)
                .semantics {
                    contentDescription =
                        "Cumulative realised profit and loss in percentage points over ${points.size} journal records. " +
                            "Tap a node to see that day's trades."
                }
                .pointerInput(points) {
                    detectTapGestures { offset ->
                        val index = classicNearestNode(points.size, offset.x, size.width.toFloat())
                        if (index >= 0) onSelect(index)
                    }
                },
        ) {
            val pad = 10f
            val values = points.map { it.cumulative }
            val low = minOf(0.0, values.minOrNull() ?: 0.0)
            val high = maxOf(0.0, values.maxOrNull() ?: 0.0)
            val span = (high - low).takeIf { it > 0.0 } ?: 1.0
            fun xOf(index: Int): Float = pad + index.toFloat() / (points.size - 1).toFloat() * (size.width - pad * 2)
            fun yOf(value: Double): Float = pad + (1f - ((value - low) / span).toFloat()) * (size.height - pad * 2)
            val zeroY = yOf(0.0)
            drawLine(palette.onFeature.copy(alpha = .2f), Offset(pad, zeroY), Offset(size.width - pad, zeroY), 1f)
            val line = Path()
            points.forEachIndexed { index, point ->
                if (index == 0) line.moveTo(xOf(index), yOf(point.cumulative)) else line.lineTo(xOf(index), yOf(point.cumulative))
            }
            val area = Path().apply {
                addPath(line)
                lineTo(size.width - pad, size.height - pad)
                lineTo(pad, size.height - pad)
                close()
            }
            drawPath(area, androidx.compose.ui.graphics.Brush.verticalGradient(listOf(lineColor.copy(alpha = .25f), Color.Transparent)))
            drawPath(line, lineColor, style = Stroke(width = 2.2f))
            if (active != null) {
                val guideX = xOf(active)
                drawLine(palette.onFeature.copy(alpha = .35f), Offset(guideX, pad), Offset(guideX, size.height - pad), 1f)
            }
            points.forEachIndexed { index, point ->
                val center = Offset(xOf(index), yOf(point.cumulative))
                val isActive = index == active
                val color = when {
                    point.lost -> palette.featureDown
                    point.won -> palette.featureUp
                    else -> palette.onFeature.copy(alpha = .55f)
                }
                if (isActive) drawCircle(color.copy(alpha = .22f), radius = 11.dp.toPx(), center = center)
                if (point.lost) {
                    val side = (if (isActive) 8.dp else 6.dp).toPx()
                    drawRect(color, topLeft = Offset(center.x - side / 2f, center.y - side / 2f), size = Size(side, side))
                } else {
                    drawCircle(color, radius = (if (isActive) 5.5.dp else 4.dp).toPx(), center = center)
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            axisIndices.forEach { index ->
                Text(points[index].date.takeLast(5), fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 8.5.sp,
                    color = palette.onFeature.copy(alpha = .6f))
            }
        }
    }
}

/** Nearest node to a tap, in the same padded space the curve is drawn in. */
private fun classicNearestNode(count: Int, tapX: Float, width: Float, paddingPx: Float = 10f): Int {
    if (count <= 0) return -1
    if (count == 1) return 0
    if (width <= 0f) return -1
    val usable = (width - paddingPx * 2f).coerceAtLeast(1f)
    var best = -1
    var bestDistance = Float.MAX_VALUE
    for (index in 0 until count) {
        val x = paddingPx + index.toFloat() / (count - 1).toFloat() * usable
        val distance = kotlin.math.abs(x - tapX)
        if (distance < bestDistance) {
            bestDistance = distance
            best = index
        }
    }
    return best
}

/**
 * The day behind the selected node, in a Classic panel: every trade of that date
 * with its outcome, pair, rank, direction and realised result, then the day and
 * running totals. A row opens the same dossier the journal list opens.
 */
@Composable
private fun ClassicEquityDayPanel(model: BentoEquityModel, point: BentoEquityPoint, onOpenTrade: (TradeEntity) -> Unit) {
    val palette = Dossier.colors
    val day = model.dayOf(point)
    val shown = if (day.size <= 5) day else {
        val firstFour = day.take(4)
        if (point in firstFour) day.take(5) else firstFour + point
    }
    Column(
        Modifier.fillMaxWidth().clip(Dossier.corner(20.dp)).background(palette.panel)
            .border(1.dp, palette.line, Dossier.corner(20.dp)).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            MonoLabel(point.date.ifBlank { "DATE UNAVAILABLE" }, palette.bone, Modifier.weight(1f))
            MonoLabel("${day.size} ${if (day.size == 1) "TRADE" else "TRADES"}", palette.muted)
        }
        shown.forEach { entry ->
            val resultColor = when {
                entry.won -> palette.up
                entry.lost -> palette.red
                else -> palette.muted
            }
            Row(
                Modifier.fillMaxWidth()
                    .clip(Dossier.corner(12.dp))
                    .background(if (entry.trade.id == point.trade.id) palette.panel2 else Color.Transparent)
                    .clickable { onOpenTrade(entry.trade) }
                    .padding(horizontal = 8.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    when {
                        entry.won -> "WIN"
                        entry.lost -> "LOSS"
                        else -> "—"
                    },
                    fontFamily = Dossier.fonts.jetbrainsMono, fontWeight = FontWeight.SemiBold,
                    fontSize = 9.sp, letterSpacing = 1.sp, color = resultColor,
                    modifier = Modifier.width(40.dp),
                )
                Column(Modifier.weight(1f)) {
                    Text(entry.trade.pair.ifBlank { "—" }, fontFamily = Dossier.fonts.inter, fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp, color = palette.bone, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${journalRankLabel(entry.rank)} · ${entry.trade.direction.ifBlank { "—" }.uppercase(Locale.ROOT)}",
                        fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 9.sp, color = palette.muted,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text(bentoPercent(entry.value), fontFamily = Dossier.fonts.jetbrainsMono, fontWeight = FontWeight.SemiBold,
                    fontSize = 11.sp, color = resultColor)
            }
        }
        if (day.size > shown.size) {
            MonoLabel("+${day.size - shown.size} MORE", palette.muted)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            MonoLabel("DAY ${bentoPercent(model.dayTotal(point))}", palette.muted)
            MonoLabel("TOTAL ${bentoPercent(day.lastOrNull()?.cumulative ?: point.cumulative)}", palette.muted)
        }
    }
}

@Composable
private fun StrategyAnalysis(trades: List<TradeEntity>, stats: JournalStats) {
    val palette = Dossier.colors
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        AnalysisPanel { MonoLabel("PNL BY STRATEGY", palette.muted); Spacer(Modifier.height(14.dp)); HorizontalPnlBars(stats.strategyBuckets) }
        AnalysisPanel { MonoLabel("PNL BY PAIR", palette.muted); Spacer(Modifier.height(14.dp)); HorizontalPnlBars(stats.pairBuckets) }
        AnalysisPanel {
            Row { MonoLabel("WEEKDAY EDGE", palette.muted, Modifier.weight(1f)); stats.weekdayBuckets.filter { it.count > 0 }.maxByOrNull { it.pnl }?.let { MonoLabel("Best: ${it.label} ${String.format(Locale.US, "%+.0f%%", it.pnl)}", palette.up) } }
            Spacer(Modifier.height(12.dp)); WeekdayBars(stats.weekdayBuckets)
        }
        AnalysisPanel { MonoLabel("PNL DISTRIBUTION · PER TRADE", palette.muted); Spacer(Modifier.height(14.dp)); PnlHistogram(stats.pnlTrades.map { it.second }) }
        AnalysisPanel {
            MonoLabel("PNL STREAKS · OLDEST TO NEWEST", palette.muted); Spacer(Modifier.height(14.dp)); StreakSequence(stats.outcomeStreaks)
            Spacer(Modifier.height(14.dp)); Text("CURRENT ${stats.currentStreak} · BEST WIN RUN ${stats.bestWinStreak} · WORST LOSS RUN ${stats.worstLossStreak}", fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 9.sp, color = palette.muted)
        }
        // Retain the detailed numeric tables as well as the redesigned charts.
        JournalBucketTable("DETAIL · STRATEGY", stats.strategyBuckets)
        JournalBucketTable("DETAIL · PAIR", stats.pairBuckets)
    }
}

@Composable
private fun JournalBucketTable(title: String, buckets: List<JournalBucket>) {
    val palette = Dossier.colors
    DossierCard {
        MonoLabel(title, palette.red)
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth().padding(bottom = 5.dp), verticalAlignment = Alignment.CenterVertically) {
            MonoLabel("Name", palette.dim, Modifier.weight(1.5f))
            MonoLabel("Trades", palette.dim, Modifier.weight(.7f))
            MonoLabel("WR", palette.dim, Modifier.weight(.5f))
            MonoLabel("PnL", palette.dim, Modifier.weight(.8f))
        }
        if (buckets.isEmpty()) Text("No trades in filter", fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 10.sp, color = palette.dim)
        buckets.sortedByDescending { it.count }.forEach { bucket ->
            val decided = bucket.wins + bucket.losses
            Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(bucket.label, Modifier.weight(1.5f), fontFamily = Dossier.fonts.inter, fontSize = 11.sp, color = palette.bone, maxLines = 1)
                Text(bucket.count.toString(), Modifier.weight(.7f), fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 10.sp, color = palette.muted)
                Text(if (decided == 0) "—" else "${journalWinRate(bucket.wins, bucket.losses)}%", Modifier.weight(.5f), fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 10.sp, color = palette.muted)
                Text(String.format(Locale.US, "%+.2f%%", bucket.pnl), Modifier.weight(.8f), fontFamily = Dossier.fonts.jetbrainsMono,
                    fontSize = 10.sp, color = if (bucket.pnl >= 0) palette.up else palette.red, textAlign = TextAlign.End)
            }
        }
    }
}

@Composable
private fun HorizontalPnlBars(buckets: List<JournalBucket>) {
    val palette = Dossier.colors
    if (buckets.isEmpty()) { Text("No data", fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 10.sp, color = palette.dim); return }
    val sorted = buckets.sortedByDescending { it.pnl }
    val max = sorted.maxOf { kotlin.math.abs(it.pnl) }.coerceAtLeast(1.0)
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        sorted.forEach { bucket ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("${bucket.label} · ${bucket.count} trades · ${bucket.wins}W ${bucket.losses}L", Modifier.weight(1f), fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 10.sp, color = palette.muted)
                Spacer(Modifier.width(8.dp))
                Text(String.format(Locale.US, "%+.2f%%", bucket.pnl), fontFamily = Dossier.fonts.fraunces, fontWeight = FontWeight.Bold, fontSize = 18.sp, color = if (bucket.pnl >= 0) palette.up else palette.red)
            }
            Canvas(Modifier.fillMaxWidth().height(7.dp)) {
                drawRoundRect(palette.panel2, cornerRadius = CornerRadius(6.dp.toPx()))
                val w = (kotlin.math.abs(bucket.pnl) / max * size.width / 2).toFloat()
                drawRoundRect(if (bucket.pnl >= 0) palette.up else palette.red,
                    topLeft = androidx.compose.ui.geometry.Offset(if (bucket.pnl >= 0) size.width / 2 else size.width / 2 - w, 0f),
                    size = androidx.compose.ui.geometry.Size(w, size.height), cornerRadius = CornerRadius(6.dp.toPx()))
            }
        }
    }
}

@Composable
private fun WeekdayBars(buckets: List<JournalBucket>) {
    val palette = Dossier.colors
    val max = buckets.maxOfOrNull { kotlin.math.abs(it.pnl) }?.coerceAtLeast(1.0) ?: 1.0
    Row(Modifier.fillMaxWidth().height(148.dp), horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.Bottom) {
        buckets.forEach { bucket ->
            Column(Modifier.weight(1f).fillMaxSize(), verticalArrangement = Arrangement.Bottom, horizontalAlignment = Alignment.CenterHorizontally) {
                Text(if (bucket.count == 0) "—" else String.format(Locale.US, "%+.0f%%", bucket.pnl),
                    fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 7.sp, color = palette.dim, maxLines = 1)
                val h = if (bucket.count == 0) 3.dp else (kotlin.math.abs(bucket.pnl) / max * 70).dp.coerceAtLeast(4.dp)
                Box(Modifier.width(18.dp).height(h).background(if (bucket.pnl >= 0) palette.up else palette.red))
                Text(bucket.label, fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 8.sp, color = palette.muted)
                Text("${bucket.count} tr", fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 7.sp, color = palette.dim)
            }
        }
    }
}

@Composable
private fun StreakSequence(streaks: List<JournalStreak>) {
    val palette = Dossier.colors
    if (streaks.isEmpty()) { Text("—", fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 10.sp, color = palette.dim); return }
    val codes = streaks.flatMap { streak -> List(streak.count.coerceAtMost(120)) { streak.code } }.takeLast(120)
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        if (streaks.sumOf { it.count } > 120) MonoLabel("Latest 120 trades", palette.muted)
        codes.chunked(12).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                row.forEach { code ->
                    val color = when (code) { "W" -> palette.up; "L" -> palette.red; else -> palette.dim }
                    Box(Modifier.size(21.dp).clip(Dossier.corner(5.dp)).background(color.copy(alpha = .2f)), contentAlignment = Alignment.Center) {
                        Text(code, fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 9.sp, color = color)
                    }
                }
            }
        }
    }
}

@Composable
private fun CalendarAnalysis(
    trades: List<TradeEntity>, ranks: Map<Long, Int>, month: YearMonth, selectedDay: String?,
    onMonth: (YearMonth) -> Unit, onDay: (String) -> Unit, onClearDay: () -> Unit = {},
    onOpen: (TradeEntity) -> Unit = {}, onShare: (TradeEntity) -> Unit = {},
    onEdit: (TradeEntity) -> Unit, onDelete: (TradeEntity) -> Unit,
    onDuplicate: (TradeEntity) -> Unit, onViewImage: (String) -> Unit,
) {
    val palette = Dossier.colors
    val dailyStats = remember(trades) { analyzeJournal(trades).daily }
    val displayedTrades = remember(trades, selectedDay, month) {
        val sorted = trades.sortedByDescending(::journalTradeDate)
        if (selectedDay == null) sorted.filter { journalTradeDate(it).startsWith(month.toString()) } else sorted.filter { journalTradeDate(it) == selectedDay }
    }
    val equityStats = remember(displayedTrades) { analyzeJournal(displayedTrades) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        AnalysisPanel {
            Row(verticalAlignment = Alignment.CenterVertically) {

                IconButton(onClick = { onMonth(month.minusMonths(1)) }) { BentoIcon(Icons.Filled.KeyboardArrowLeft, "Previous month", tint = palette.bone) }
                Text(month.atDay(1).format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.US)), Modifier.weight(1f), textAlign = TextAlign.Center,
                    fontFamily = Dossier.fonts.fraunces, fontWeight = FontWeight.Bold, fontSize = 22.sp, color = palette.bone)
                IconButton(onClick = { onMonth(month.plusMonths(1)) }) { BentoIcon(Icons.Filled.KeyboardArrowRight, "Next month", tint = palette.bone) }

            }
            Text("Today", Modifier.clickable { onMonth(YearMonth.now()) }.padding(5.dp), fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 9.sp, color = palette.muted)
            if (selectedDay != null) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Selected: $selectedDay · tap to view cards", Modifier.clickable { onDay(selectedDay) },
                        fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 9.sp, color = palette.bone)
                    Text("Clear", Modifier.clickable { onClearDay() },
                        fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 9.sp, color = palette.red)
                }
            }
            val monthDays = dailyStats.values.filter { it.date.startsWith(month.toString()) }
            BoxWithConstraints(Modifier.fillMaxWidth().clip(Dossier.corner(18.dp)).background(palette.feature).padding(14.dp)) {
                // Four equal columns leave NET too narrow on phones. At very large
                // accessibility font sizes even two columns can be too narrow.
                val effectiveWidth = maxWidth / LocalDensity.current.fontScale
                val columns = when {
                    effectiveWidth < 200.dp -> 1
                    effectiveWidth < 360.dp -> 2
                    else -> 4
                }
                val metrics = listOf(
                    "NET" to String.format(Locale.US, "%+.2f%%", monthDays.sumOf { it.pnl }),
                    "GREEN" to monthDays.count { it.pnl > 0 }.toString(),
                    "RED" to monthDays.count { it.pnl < 0 }.toString(),
                    "BEST DAY" to (monthDays.maxByOrNull { it.pnl }?.date?.takeLast(2) ?: "—"),
                )
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    metrics.chunked(columns).forEach { row ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            row.forEach { (label, value) ->
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(label, fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 7.sp,
                                        color = palette.onFeature.copy(alpha = .75f), maxLines = 1)
                                    Text(value, fontFamily = Dossier.fonts.fraunces, fontWeight = FontWeight.Bold,
                                        fontSize = 20.sp, color = palette.onFeature, maxLines = 1,
                                        softWrap = false, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            CalendarGrid(month, dailyStats, selectedDay, onDay)
            Spacer(Modifier.height(6.dp))
            Text("Tap a day with trades to open that day's journal dossiers.", fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 8.5.sp, color = palette.dim)
        }
        AnalysisPanel {
            Row(verticalAlignment = Alignment.CenterVertically) {
                MonoLabel("EQUITY CURVE", palette.red)
                Spacer(Modifier.weight(1f))
                MonoLabel("NET ${String.format(Locale.US, "%+.2f%%", equityStats.net)}", palette.muted)
            }
            Spacer(Modifier.height(8.dp))
            EquityCurve(equityStats.equity)
        }
        Text(if (selectedDay == null) "${displayedTrades.size} dossiers in filter" else "${displayedTrades.size} dossiers · $selectedDay",
            fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 10.sp, color = palette.dim)
        if (displayedTrades.isEmpty()) EmptyHint("${if (selectedDay != null) "No dossiers for $selectedDay" else "No dossiers in filter"}")
        else displayedTrades.forEach { trade ->
            var expanded by remember(trade.id) { mutableStateOf(false) }
            AnalysisPanel {
                Row(Modifier.fillMaxWidth().clickable { expanded = !expanded }, verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(trade.pair, fontFamily = Dossier.fonts.fraunces, fontWeight = FontWeight.Bold, fontSize = 22.sp, color = palette.bone)
                        Text("${trade.direction} · ${journalStrategies(trade).joinToString(" · ")}", fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 9.sp, color = palette.muted)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        val rowOutcome = journalOutcome(trade)
                        val pnl = journalPnl(trade.pnl).takeIf { rowOutcome in DECIDED_OUTCOMES }
                        Text(pnl?.let { String.format(Locale.US, "%+.2f%%", it) } ?: "—", fontFamily = Dossier.fonts.fraunces, fontWeight = FontWeight.Bold, fontSize = 22.sp, color = if ((pnl ?: 0.0) < 0) palette.red else palette.up)
                        Text(
                            journalOutcome(trade) +
                                (journalPartial(trade)?.let { " · ${journalPartialText(it)}" } ?: ""),
                            fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 9.sp, color = palette.muted,
                        )
                    }
                }
                if (expanded) {
                    Spacer(Modifier.height(12.dp))
                    JournalTradeCard(
                        trade = trade,
                        onDuplicate = { onDuplicate(trade) },
                        onEdit = { onEdit(trade) },
                        onDelete = { onDelete(trade) },
                        onViewImage = onViewImage,
                        onShare = { onShare(trade) },
                        onOpen = { onOpen(trade) },
                        rank = ranks[trade.id],
                    )
                }
            }
        }
    }
}

/**
 * Full-screen slide-up page opened when tapping a day with trades in the Analyze
 * calendar: displays only that day's trades using the exact same [JournalTradeCard]s
 * as the Journal screen, with tap-to-open full dossier view, image lightbox, share,
 * duplicate, edit and delete.
 */
@Composable
private fun CalendarDayTradesDialog(
    date: String,
    trades: List<TradeEntity>,
    ranks: Map<Long, Int>,
    onDismiss: () -> Unit,
    onOpen: (TradeEntity) -> Unit,
    onShare: (TradeEntity) -> Unit,
    onDuplicate: (TradeEntity) -> Unit,
    onEdit: (TradeEntity) -> Unit,
    onDelete: (TradeEntity) -> Unit,
    onViewImage: (String) -> Unit,
) {
    val palette = Dossier.colors
    val slide = remember { Animatable(1f) }
    LaunchedEffect(Unit) {
        slide.animateTo(0f, tween(durationMillis = 260, easing = FastOutSlowInEasing))
    }
    val formattedDate = remember(date) {
        runCatching {
            LocalDate.parse(date).format(DateTimeFormatter.ofPattern("MMMM d, yyyy", Locale.US))
        }.getOrDefault(date)
    }
    val dayStats = remember(trades) { analyzeJournal(trades) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .background(palette.bg)
                .graphicsLayer {
                    translationY = slide.value * size.height * 0.14f
                    alpha = 1f - slide.value * 0.25f
                },
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item {
                    Spacer(Modifier.height(6.dp))
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            MonoLabel("CALENDAR · $date", palette.red)
                            Text(
                                formattedDate,
                                fontFamily = Dossier.fonts.fraunces,
                                fontWeight = FontWeight.Bold,
                                fontSize = 26.sp,
                                color = palette.bone,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (Dossier.bentoMode) {
                            BentoCornerClose(onDismiss, label = "Close day dossiers")
                        } else {
                            Box(
                                Modifier
                                    .size(40.dp)
                                    .clip(Dossier.corner(999.dp))
                                    .background(palette.panel2)
                                    .border(1.dp, palette.line, Dossier.corner(999.dp))
                                    .clickable(onClick = onDismiss),
                                contentAlignment = Alignment.Center,
                            ) {
                                BentoIcon(Icons.Filled.Close, contentDescription = "Close day dossiers", tint = palette.bone, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
                item {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(Dossier.corner(16.dp))
                            .background(palette.feature)
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text("DAY NET", fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 7.5.sp, color = palette.onFeature.copy(alpha = 0.75f))
                            Text(
                                String.format(Locale.US, "%+.2f%%", dayStats.net),
                                fontFamily = Dossier.fonts.fraunces,
                                fontWeight = FontWeight.Bold,
                                fontSize = 20.sp,
                                color = palette.onFeature,
                                maxLines = 1,
                            )
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text("DOSSIERS", fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 7.5.sp, color = palette.onFeature.copy(alpha = 0.75f))
                            Text(
                                trades.size.toString(),
                                fontFamily = Dossier.fonts.fraunces,
                                fontWeight = FontWeight.Bold,
                                fontSize = 20.sp,
                                color = palette.onFeature,
                                maxLines = 1,
                            )
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text("W / L / BE", fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 7.5.sp, color = palette.onFeature.copy(alpha = 0.75f))
                            Text(
                                "${dayStats.wins} / ${dayStats.losses} / ${dayStats.breakeven}",
                                fontFamily = Dossier.fonts.fraunces,
                                fontWeight = FontWeight.Bold,
                                fontSize = 20.sp,
                                color = palette.onFeature,
                                maxLines = 1,
                            )
                        }
                    }
                }
                if (trades.isEmpty()) {
                    item {
                        EmptyHint("No dossiers remaining for $date.")
                        Spacer(Modifier.height(10.dp))
                        DossierButton("Back to calendar", onDismiss, variant = ButtonVariant.GHOST, modifier = Modifier.fillMaxWidth())
                    }
                } else {
                    items(trades, key = { it.externalId.ifBlank { "day-trade-${it.id}" } }) { trade ->
                        JournalTradeCard(
                            trade = trade,
                            rank = ranks[trade.id],
                            onDuplicate = { onDuplicate(trade) },
                            onEdit = { onEdit(trade) },
                            onDelete = { onDelete(trade) },
                            onViewImage = onViewImage,
                            onShare = { onShare(trade) },
                            onOpen = { onOpen(trade) },
                        )
                    }
                }
                item { Spacer(Modifier.height(20.dp)) }
            }
        }
    }
}

/**
 * Full trade dossier detail dialog — the phone counterpart of the web's `View dossier`
 * modal, showing levels (Entry, Stop, Target/Exit, Risk), strategies, tags, full notes,
 * and full-width high-resolution chart attachments.
 */
@Composable
private fun TradeDossierDialog(
    trade: TradeEntity,
    rank: Int?,
    folderName: String,
    onDismiss: () -> Unit,
    onViewImage: (String) -> Unit,
    onShare: () -> Unit,
    onDuplicate: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val palette = Dossier.colors
    val outcome = journalOutcome(trade)
    val decided = outcome in DECIDED_OUTCOMES
    val pnl = journalPnl(trade.pnl).takeIf { decided }
    val strategies = journalStrategies(trade)
    val images = remember(trade.imagesJson, trade.imagePath) { journalImageSlots(trade) }
    val names = listOf("1 MIN", "15 MIN", "1 H")
    val slide = remember { Animatable(1f) }
    LaunchedEffect(Unit) {
        slide.animateTo(0f, tween(durationMillis = 240, easing = FastOutSlowInEasing))
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .background(palette.bg)
                .graphicsLayer {
                    translationY = slide.value * size.height * 0.12f
                    alpha = 1f - slide.value * 0.25f
                },
        ) {
            Column(
                Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        MonoLabel("DOSSIER · ${journalRankLabel(rank)} · ${folderName.uppercase(Locale.ROOT)}", palette.red)
                        Text(
                            "${trade.pair.singleLineDisplay()} · ${trade.direction}",
                            fontFamily = Dossier.fonts.fraunces,
                            fontWeight = FontWeight.Bold,
                            fontSize = 25.sp,
                            color = palette.bone,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (Dossier.bentoMode) {
                        BentoCornerClose(onDismiss, label = "Close dossier")
                    } else {
                        Box(
                            Modifier
                                .size(40.dp)
                                .clip(Dossier.corner(999.dp))
                                .background(palette.panel2)
                                .border(1.dp, palette.line, Dossier.corner(999.dp))
                                .clickable(onClick = onDismiss),
                            contentAlignment = Alignment.Center,
                        ) {
                            BentoIcon(Icons.Filled.Close, contentDescription = "Close dossier", tint = palette.bone, modifier = Modifier.size(18.dp))
                        }
                    }
                }

                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(Dossier.corner(18.dp))
                        .background(palette.panel2)
                        .border(1.dp, palette.line, Dossier.corner(18.dp))
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutcomeTag(outcome)
                        DirectionTag(trade.direction)
                        // A partly closed group of boxes: what the closed ones earned.
                        journalPartial(trade)?.let { partial ->
                            Text(
                                journalPartialText(partial),
                                fontFamily = Dossier.fonts.jetbrainsMono,
                                fontSize = 10.sp,
                                color = if (partial.rMultiple < 0) palette.red else palette.up,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Spacer(Modifier.weight(1f))
                        Text(
                            pnl?.let { String.format(Locale.US, "%+.2f%%", it) } ?: "—",
                            fontFamily = Dossier.fonts.fraunces,
                            fontWeight = FontWeight.Bold,
                            fontSize = 26.sp,
                            color = when {
                                pnl == null -> palette.dim
                                pnl > 0 -> palette.up
                                pnl < 0 -> palette.red
                                else -> palette.muted
                            },
                        )
                    }

                    val fields = listOf(
                        "Date" to journalTradeDate(trade),
                        "Timeframe" to trade.timeframe.ifBlank { "—" },
                        "Entry" to trade.entry.ifBlank { "—" },
                        "Stop" to trade.stop.ifBlank { "—" },
                        (if (decided) "Exit" else "Target") to (if (decided) trade.exit else trade.target).ifBlank { "—" },
                        "Risk" to trade.risk.ifBlank { "—" },
                        "Strategies" to strategies.joinToString(" · ").ifBlank { "—" },
                        "Tags" to trade.tags.singleLineDisplay().ifBlank { "—" },
                    )
                    fields.chunked(2).forEach { pairRow ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            pairRow.forEach { (k, v) ->
                                Column(
                                    Modifier
                                        .weight(1f)
                                        .clip(Dossier.corner(10.dp))
                                        .background(palette.bg)
                                        .border(1.dp, palette.line, Dossier.corner(10.dp))
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Text(k.uppercase(Locale.ROOT), fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 8.5.sp, letterSpacing = 1.sp, color = palette.dim)
                                    Text(v, fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 11.5.sp, color = palette.bone)
                                }
                            }
                        }
                    }

                    val attached = images.mapIndexedNotNull { idx, img -> img?.let { idx to it } }
                    Text("CHARTS · ${attached.size}", fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 9.5.sp, letterSpacing = 1.6.sp, color = palette.dim)
                    if (attached.isEmpty()) {
                        EmptyHint("No charts attached to this dossier.")
                    } else {
                        attached.forEach { (slotIdx, image) ->
                            val label = if (slotIdx in 0..2) "0${slotIdx + 1} · ${names[slotIdx]}" else "0${slotIdx + 1} · CHART"
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(label, fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 9.sp, letterSpacing = 1.2.sp, color = palette.muted)
                                Box(
                                    Modifier
                                        .fillMaxWidth()
                                        .height(210.dp)
                                        .clip(Dossier.corner(12.dp))
                                        .border(1.dp, palette.line, Dossier.corner(12.dp)),
                                ) {
                                    JournalImagePreview(image.src, Modifier.fillMaxSize(), highResolution = true) { onViewImage(image.src) }
                                    Box(
                                        Modifier
                                            .align(Alignment.BottomEnd)
                                            .padding(8.dp)
                                            .size(30.dp)
                                            .clip(Dossier.corner(8.dp))
                                            .background(palette.panel)
                                            .border(1.dp, palette.line, Dossier.corner(8.dp))
                                            .clickable { onViewImage(image.src) },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        BentoIcon(Icons.Filled.Fullscreen, "Open image full screen", tint = palette.bone, modifier = Modifier.size(16.dp))
                                    }
                                }
                                if (image.caption.isNotBlank()) {
                                    Text(image.caption, fontFamily = Dossier.fonts.inter, fontSize = 11.sp, color = palette.muted)
                                }
                            }
                        }
                    }

                    Text("NOTES", fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 9.5.sp, letterSpacing = 1.6.sp, color = palette.dim)
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .clip(Dossier.corner(10.dp))
                            .background(Color(0xFF202226))
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                    ) {
                        Text(
                            trade.note.ifBlank { "—" },
                            Modifier.fillMaxWidth(),
                            fontFamily = Dossier.fonts.vazirmatn,
                            fontSize = 13.sp,
                            lineHeight = 20.sp,
                            color = Color.White,
                            textAlign = if (isRtlText(trade.note)) TextAlign.Right else TextAlign.Left,
                        )
                    }

                    JournalActionButton("Share result", Icons.Filled.IosShare, palette.onFilled, palette.filled, onShare, Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        JournalActionButton("Edit", Icons.Filled.Edit, palette.bone, palette.panel2, onEdit, Modifier.weight(1f))
                        JournalActionButton("Delete", Icons.Filled.Delete, palette.red, palette.panel2, onDelete, Modifier.weight(1f))
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun CalendarGrid(
    month: YearMonth, daily: Map<String, JournalDay>, selectedDay: String?, onDay: (String) -> Unit,
) {
    val palette = Dossier.colors
    val density = LocalDensity.current
    val offset = (month.atDay(1).dayOfWeek.value - 1).coerceIn(0, 6)
    val cells = buildList<Pair<Int?, JournalDay?>> {
        repeat(offset) { add(null to null) }
        for (day in 1..month.lengthOfMonth()) {
            val key = month.atDay(day).toString()
            add(day to daily[key])
        }
    }
    val padded = cells + List(((7 - cells.size % 7) % 7)) { null to null }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val gap = 3.dp
        val cellWidth = (maxWidth - gap * 6) / 7
        val names = if (cellWidth / density.fontScale < 30.dp)
            listOf("Mo", "Tu", "We", "Th", "Fr", "Sa", "Su")
        else listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
        // Three separate lines, with height for the user's accessibility font scale.
        val cellHeight = maxOf(54.dp, with(density) { 11.sp.toDp() + 10.sp.toDp() + 10.sp.toDp() + 10.dp })
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(gap)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                names.forEach { name ->
                    Text(name, Modifier.weight(1f), fontFamily = Dossier.fonts.jetbrainsMono,
                        fontSize = 7.5.sp, lineHeight = 10.sp, color = palette.dim, textAlign = TextAlign.Center,
                        maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                }
            }
            padded.chunked(7).forEach { week ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                    week.forEach { (day, data) ->
                        if (day == null) Box(Modifier.weight(1f).height(cellHeight))
                        else {
                            val key = month.atDay(day).toString()
                            val chosen = selectedDay == key
                            val bg = when {
                                data != null && data.pnl > 0 -> palette.up.copy(alpha = .25f)
                                data != null && data.pnl < 0 -> palette.red.copy(alpha = .25f)
                                else -> palette.panel
                            }
                            val description = if (data == null) "$key, no trades"
                                else "$key, ${data.count} trades, ${String.format(Locale.US, "%+.2f", data.pnl)} percent"
                            Column(Modifier.weight(1f).height(cellHeight).clip(Dossier.corner(11.dp))
                                .background(bg).border(1.dp, if (chosen) palette.bone else if (key == LocalDate.now().toString()) palette.red else Color.Transparent, Dossier.corner(11.dp))
                                .clickable(enabled = data != null) { onDay(key) }
                                .semantics(mergeDescendants = true) { contentDescription = description }.padding(3.dp),
                                verticalArrangement = Arrangement.SpaceBetween) {
                                Text(day.toString(), fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 8.sp, lineHeight = 11.sp,
                                    color = palette.muted, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                                if (data != null) {
                                    Text(calendarCellPnl(data.pnl), fontFamily = Dossier.fonts.jetbrainsMono,
                                        fontSize = 7.sp, lineHeight = 10.sp, color = if (data.pnl >= 0) palette.up else palette.red,
                                        maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                                    Text("${data.count} tr", fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 7.sp, lineHeight = 10.sp,
                                        color = palette.dim, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                                } else Text("—", fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 7.sp, lineHeight = 10.sp,
                                    color = palette.dim, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * The same complete editor and image/validation contract, in a Bento sheet.
 *
 * [scrollable] is false when the host sheet already owns a vertical scroller
 * (`BentoSheet`'s body): two same-direction scrollers nested inside one bottom
 * sheet leave the drag owned by the outer one, and the form stops moving. The
 * sheet keeps the scroller, the form keeps its full height.
 */
@Composable
internal fun BentoJournalTradeEditor(
    initial: TradeEntity?,
    strategies: List<String>,
    journals: List<JournalFolderEntity>,
    defaultJournal: String,
    onAddStrategy: (String) -> Unit,
    onStoreImage: suspend (Uri) -> String?,
    onSave: (TradeEntity) -> Unit,
    scrollable: Boolean = true,
    showHeader: Boolean = true,
) {
    JournalTradeForm(
        initial = initial,
        strategies = strategies,
        journals = journals,
        defaultJournal = defaultJournal,
        onAddStrategy = onAddStrategy,
        onStoreImage = onStoreImage,
        onSave = onSave,
        includeBentoFields = true,
        scrollable = scrollable,
        showHeader = showHeader,
    )
}

/**
 * Every Bento trade editor — new **and** edit — uses the same numbered cards as
 * the Send to journal sheet. Classic keeps its flat form: [enabled] is false
 * there, so the fields render without a card around them.
 */
@Composable
private fun ColumnScope.JournalEditorCard(enabled: Boolean, tone: BentoTone, number: String, glyph: String, title: String,
    content: @Composable ColumnScope.() -> Unit) {
    if (enabled) BentoGradientCard(tone, number, glyph, title, wide = true, content = content)
    else content()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun JournalTradeForm(
    initial: TradeEntity?, strategies: List<String>,
    journals: List<JournalFolderEntity> = emptyList(),
    defaultJournal: String = "live",
    onAddStrategy: (String) -> Unit,
    onStoreImage: suspend (Uri) -> String?,
    onSave: (TradeEntity) -> Unit,
    includeBentoFields: Boolean = false,
    /** False when the host sheet scrolls; the form then grows inside it. */
    scrollable: Boolean = true,
    showHeader: Boolean = true,
) {
    val palette = Dossier.colors
    val context = LocalContext.current
    val initialImages = remember(initial?.id) { stableJournalImageSlots(journalImageSlots(initial ?: emptyTrade())) }
    val imageLimit = 6
    val overflowImages = remember(initial?.id, imageLimit) { initialImages.drop(imageLimit) }
    var pair by remember(initial?.id) { mutableStateOf(initial?.pair ?: JOURNAL_PAIRS.first()) }
    var tradeDate by remember(initial?.id) { mutableStateOf(initial?.let(::journalTradeDate) ?: SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())) }
    var direction by remember(initial?.id) { mutableStateOf(initial?.direction ?: "Long") }
    // A new entry is undecided, not a win. This defaulted to "WIN", so every
    // trade typed by hand — and every one whose result was never touched — was
    // filed as a profit the moment it was saved, which is what made the win rate
    // read as 100%.
    var outcome by remember(initial?.id) { mutableStateOf(initial?.let(::journalOutcome) ?: "OPEN") }
    var selectedStrategies by remember(initial?.id) { mutableStateOf(initial?.let(::journalStrategies)?.toSet() ?: strategies.firstOrNull()?.let(::setOf).orEmpty()) }
    var journalSel by remember(initial?.id) { mutableStateOf(initial?.journal?.takeIf(String::isNotBlank) ?: defaultJournal) }
    // Entry / stop / exit / risk are what a position tool carries, so a trade sent
    // from the chart has them and one typed by hand can add them. PnL stays free
    // text because it may be a currency amount or a planned percentage.
    var entry by remember(initial?.id) { mutableStateOf(initial?.entry.orEmpty()) }
    var stop by remember(initial?.id) { mutableStateOf(initial?.stop.orEmpty()) }
    // The plan's target, kept apart from the fill below it. An entry that has not
    // closed is aiming at a number; it has not reached it.
    var target by remember(initial?.id) { mutableStateOf(initial?.target.orEmpty()) }
    var exit by remember(initial?.id) { mutableStateOf(initial?.exit.orEmpty()) }
    var risk by remember(initial?.id) { mutableStateOf(initial?.risk.orEmpty()) }
    var pnl by remember(initial?.id) { mutableStateOf(initial?.pnl.orEmpty()) }
    var tags by remember(initial?.id) { mutableStateOf(initial?.tags.orEmpty()) }
    var notes by remember(initial?.id) { mutableStateOf(initial?.note.orEmpty()) }
    // Bento's existing editor also exposed these fields. Preserve them while
    // sharing Classic's complete strategy, image and validation behaviour.
    var timeframe by remember(initial?.id) { mutableStateOf(initial?.timeframe.orEmpty()) }
    var entryReason by remember(initial?.id) { mutableStateOf(initial?.entryReason.orEmpty()) }
    var exitReason by remember(initial?.id) { mutableStateOf(initial?.exitReason.orEmpty()) }
    var emotion by remember(initial?.id) { mutableStateOf(initial?.emotion.orEmpty()) }
    var mistake by remember(initial?.id) { mutableStateOf(initial?.mistake.orEmpty()) }
    var showBentoExtras by remember(initial?.id) { mutableStateOf(false) }
    var quickStrategy by remember { mutableStateOf("") }
    var pairExpanded by remember { mutableStateOf(false) }
    var quickStrategyError by remember { mutableStateOf("") }
    val images = remember(initial?.id, imageLimit) { mutableStateListOf<JournalImageRef?>().apply {
        addAll(initialImages.take(imageLimit) + List((imageLimit - initialImages.size).coerceAtLeast(0)) { null })
    } }
    val imageUrls = remember(initial?.id, imageLimit) { mutableStateListOf<String>().apply { addAll(images.map { image -> image?.src?.takeIf { it.startsWith("http://", true) || it.startsWith("https://", true) }.orEmpty() }) } }
    val captions = remember(initial?.id, imageLimit) { mutableStateListOf<String>().apply { addAll(images.map { it?.caption.orEmpty() }) } }
    var activeImageSlot by remember { mutableStateOf(0) }
    val scope = rememberCoroutineScope()
    val pickMedia = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) scope.launch {
            onStoreImage(uri)?.let { path ->
                images[activeImageSlot] = JournalImageRef(path, captions[activeImageSlot], activeImageSlot)
                imageUrls[activeImageSlot] = ""
            }
        }
    }

    Column(
        (if (scrollable) Modifier.fillMaxWidth().heightIn(max = 720.dp).verticalScroll(rememberScrollState())
        else Modifier.fillMaxWidth())
            .padding(horizontal = if (includeBentoFields) 0.dp else 18.dp).padding(bottom = 28.dp),
    ) {
        if (showHeader) Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                if (includeBentoFields) BentoLabel(if (initial == null) "New trade dossier" else "Edit trade dossier")
                else MonoLabel(if (initial == null) "NEW TRADE DOSSIER" else "EDIT TRADE DOSSIER", palette.red)
                Text("Images optional · saved locally", fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 9.sp,
                    color = if (includeBentoFields) Dossier.bento.inkDim else palette.dim)
            }
        }
        if (includeBentoFields) {
            val fieldIconSize = 24.dp // 24 × the Bento badge factor matches web's 32px Entry badge.
            val currentJournalName = journals.firstOrNull { it.id == journalSel }?.name
                ?: if (journalSel.equals("backtest", true)) "Backtest" else "Live"
            val journalOptions = (listOf("Live", "Backtest") + journals.map { it.name } + currentJournalName).distinct()
            val directionOptions = (listOf("Long", "Short", "Analysis") + direction.takeIf(String::isNotBlank).orEmpty()).distinct()
            val outcomeOptions = (listOf("WIN", "LOSS", "BE", "OPEN", "ANALYSIS") + outcome.takeIf(String::isNotBlank).orEmpty()).distinct()
            fun stepped(value: String, delta: Double): String =
                String.format(Locale.US, "%.2f", (value.toDoubleOrNull() ?: 0.0) + delta)

            val instrumentOptions = (TRACKED_PAIRS.map { it.pair } + pair).distinct()
            JournalEditorCard(includeBentoFields, BentoTone.VIOLET, "01", "trendUp", "Trade setup") {
            BentoSelectField(
                "Instrument", pair, instrumentOptions, onSelect = { pair = it },
                icon = "markets", iconSize = fieldIconSize, chevronSize = 22.dp,
                modifier = Modifier.heightIn(min = 68.dp),
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                BentoInput(
                    tradeDate, { tradeDate = it }, "Date", placeholder = "YYYY-MM-DD", icon = "cal",
                    iconSize = fieldIconSize, modifier = Modifier.weight(1f).heightIn(min = 68.dp),
                )
                BentoSelectField(
                    "Journal", currentJournalName, journalOptions,
                    onSelect = { name ->
                        journalSel = journals.firstOrNull { it.name == name }?.id
                            ?: if (name.equals("Backtest", true)) "backtest" else "live"
                    },
                    icon = "journal", iconSize = fieldIconSize, chevronSize = 22.dp,
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BentoSelectField(
                    "Direction", direction, directionOptions, { direction = it },
                    icon = "posup", iconSize = fieldIconSize, chevronSize = 22.dp, modifier = Modifier.weight(1f),
                )
                BentoSelectField(
                    "Outcome", outcome, outcomeOptions, { outcome = it },
                    icon = "tick", iconSize = fieldIconSize, chevronSize = 22.dp, modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(8.dp))
            BentoInput(
                timeframe, { timeframe = it }, "Timeframe", placeholder = "15M",
                icon = "timer", iconSize = fieldIconSize, modifier = Modifier.heightIn(min = 68.dp),
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BentoNumberTile(
                    "Entry", entry, { entry = it }, Modifier.weight(1f), icon = "entry",
                    tint = BentoTint.SKY, iconSize = 24.dp, placeholder = "4140.25",
                    onStep = { entry = stepped(entry, it) },
                )
                BentoNumberTile(
                    "Stop", stop, { stop = it }, Modifier.weight(1f), icon = "stop",
                    tint = BentoTint.ROSE, iconSize = 24.dp, placeholder = "4130.00",
                    onStep = { stop = stepped(stop, it) }
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BentoNumberTile(
                    "Target", target, { target = it }, Modifier.weight(1f), icon = "target",
                    tint = BentoTint.MINT, iconSize = 24.dp, placeholder = "4162.50",
                    onStep = { target = stepped(target, it) }
                )
                BentoNumberTile(
                    "Exit", exit, { exit = it }, Modifier.weight(1f), icon = "exit",
                    tint = BentoTint.LILAC, iconSize = 24.dp, placeholder = "4162.50",
                    onStep = { exit = stepped(exit, it) }
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BentoInput(
                    risk, { risk = it }, "Risk", placeholder = "1:2", icon = "stop",
                    iconSize = fieldIconSize, modifier = Modifier.weight(1f).heightIn(min = 68.dp),
                )
                BentoInput(
                    pnl, { pnl = it }, "P&L", placeholder = "+2, -1.5", icon = "tick",
                    iconSize = fieldIconSize, modifier = Modifier.weight(1f).heightIn(min = 68.dp),
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                "OPEN trades settle automatically at their stop or target. Entry and stop are needed to calculate risk.",
                color = Dossier.bento.inkDim, fontFamily = Dossier.fonts.inter, fontSize = 10.sp,
            )
            }
            Spacer(Modifier.height(12.dp))
            JournalEditorCard(includeBentoFields, BentoTone.TEAL, "02", "dossierStrategy", "Strategies · pick one or more") {
            BentoLabel("Strategies · one or more")
            Spacer(Modifier.height(6.dp))
            if (strategies.isEmpty()) Text(
                "No strategies yet — add one below", fontFamily = Dossier.fonts.jetbrainsMono,
                fontSize = 9.sp, color = Dossier.bento.inkDim,
            )
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                (strategies + selectedStrategies).distinct().forEach { name ->
                    BentoChip(name, active = name in selectedStrategies, sm = true, onClick = {
                        selectedStrategies = if (name in selectedStrategies) selectedStrategies - name else selectedStrategies + name
                    })
                }
            }
            Text("Tap to select multiple — at least one required.", fontFamily = Dossier.fonts.jetbrainsMono,
                fontSize = 8.5.sp, color = Dossier.bento.inkDim)
            Spacer(Modifier.height(7.dp))
            BentoInput(
                quickStrategy, { quickStrategy = it; quickStrategyError = "" }, "Quick add strategy",
                placeholder = "Breakout", icon = "tag", iconSize = fieldIconSize,
                modifier = Modifier.heightIn(min = 68.dp),
                trailing = {
                    BentoPillButton("Add", {
                        val clean = quickStrategy.trim()
                        if (clean.isNotBlank()) {
                            onAddStrategy(clean)
                            selectedStrategies = selectedStrategies + clean
                            quickStrategy = ""
                            quickStrategyError = ""
                        }
                    }, variant = BentoButtonVariant.GHOST, leadingIcon = "plus")
                },
            )
            if (quickStrategyError.isNotBlank()) Text(quickStrategyError, color = Dossier.bento.rose,
                fontFamily = Dossier.fonts.inter, fontSize = 10.sp)
            }
            Spacer(Modifier.height(12.dp))
            JournalEditorCard(includeBentoFields, BentoTone.INK, "03", "dossierNote", "Note") {
            BentoInput(
                tags, { tags = it }, "Tags", placeholder = "breakout, london, retest",
                icon = "tag", iconSize = fieldIconSize, modifier = Modifier.heightIn(min = 68.dp),
            )
            Spacer(Modifier.height(8.dp))
            BentoInput(
                notes, { notes = it }, "Notes", singleLine = false, minLines = 3,
                placeholder = "Plan, execution, mistake, lesson… text-only trades need notes",
                icon = "note", iconSize = fieldIconSize, modifier = Modifier.heightIn(min = 120.dp),
            )
            Spacer(Modifier.height(10.dp))
            BentoPillButton(
                if (showBentoExtras) "Hide extra details" else "More trade details",
                { showBentoExtras = !showBentoExtras },
                modifier = Modifier.fillMaxWidth(), variant = BentoButtonVariant.GHOST,
                leadingIcon = if (showBentoExtras) "chevd" else "chevr",
            )
            if (showBentoExtras) {
                Spacer(Modifier.height(8.dp))
                BentoInput(entryReason, { entryReason = it }, "Entry reason", singleLine = false,
                    minLines = 2, icon = "entry", iconSize = fieldIconSize)
                Spacer(Modifier.height(8.dp))
                BentoInput(exitReason, { exitReason = it }, "Exit reason", singleLine = false,
                    minLines = 2, icon = "exit", iconSize = fieldIconSize)
                Spacer(Modifier.height(8.dp))
                BentoInput(emotion, { emotion = it }, "Emotion", icon = "journal", iconSize = fieldIconSize)
                Spacer(Modifier.height(8.dp))
                BentoInput(mistake, { mistake = it }, "Lesson / mistake", singleLine = false,
                    minLines = 2, icon = "warn", iconSize = fieldIconSize)
            }
            }
        } else {
        Spacer(Modifier.height(12.dp))
        MenuSelect("Pair", pair, (TRACKED_PAIRS.map { it.pair } + pair).distinct(), { pair = it })
        Spacer(Modifier.height(10.dp))
        val currentJournal = journals.firstOrNull { it.id == journalSel }?.name
            ?: if (journalSel.equals("backtest", true)) "Backtest" else "Live"
        val journalOptions = (listOf("Live", "Backtest") + journals.map { it.name } + currentJournal).distinct()
        MenuSelect("Journal", currentJournal, journalOptions) { name ->
            journalSel = journals.firstOrNull { it.name == name }?.id
                ?: if (name.equals("Backtest", true)) "backtest" else "live"
        }
        Spacer(Modifier.height(10.dp))
        DossierTextField(tradeDate, { tradeDate = it }, "Date", placeholder = "YYYY-MM-DD")
        Spacer(Modifier.height(10.dp))
        DossierTextField(timeframe, { timeframe = it }, "Timeframe", placeholder = "15M")
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Long", "Short").forEach { item ->
                ChoiceChip(item, direction.equals(item, ignoreCase = true), { direction = item }, Modifier.weight(1f))
            }
        }
        // A snapshot without a position has an Analysis direction. Keep that
        // choice visible in both editors. Unknown legacy values also remain explicit.
        Spacer(Modifier.height(8.dp))
        ChoiceChip("Analysis", direction.equals("Analysis", ignoreCase = true), { direction = "Analysis" })
        if (direction.isNotBlank() && listOf("Long", "Short", "Analysis").none { it.equals(direction, ignoreCase = true) }) {
            Spacer(Modifier.height(6.dp))
            Text("Saved direction: ${direction.singleLineDisplay()}", fontFamily = Dossier.fonts.jetbrainsMono,
                fontSize = 9.sp, color = palette.dim)
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            // OPEN and ANALYSIS are real outcomes: the first is a plan still on the
            // chart, the second a snapshot with no levels. Without them the only way
            // to leave a trade undecided was to pick BE, which is a flat *close* and
            // was making every open idea count as a breakeven trade.
            listOf("WIN", "LOSS", "BE", "OPEN").forEach { item ->
                ChoiceChip(
                    item, outcome == item, { outcome = item }, Modifier.weight(1f),
                    accent = when (item) {
                        "WIN" -> palette.up
                        "LOSS" -> palette.red
                        "OPEN" -> palette.red
                        else -> palette.bone
                    },
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        ChoiceChip("ANALYSIS", outcome == "ANALYSIS", { outcome = "ANALYSIS" })
        Spacer(Modifier.height(12.dp))
        MonoLabel("STRATEGIES · PICK ONE OR MORE", palette.red)
        Spacer(Modifier.height(6.dp))
        if (strategies.isEmpty()) Text("No strategies yet — add one below", fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 9.sp, color = palette.dim)
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            // A strategy removed from the catalog can still be stored on this
            // trade; keep it visible so it can be retained or deselected.
            (strategies + selectedStrategies).distinct().forEach { name -> ChoiceChip(name, name in selectedStrategies, {
                selectedStrategies = if (name in selectedStrategies) selectedStrategies - name else selectedStrategies + name
            }) }
        }
        Text("Tap to select multiple — at least one required.", fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 8.5.sp, color = palette.dim)
        Row(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
            DossierTextField(quickStrategy, { quickStrategy = it; quickStrategyError = "" }, "Quick add strategy", modifier = Modifier.weight(1f), placeholder = "e.g. Supply zone")
            DossierButton("+ Add", {
                val clean = quickStrategy.trim()
                if (clean.isNotBlank()) {
                    onAddStrategy(clean)
                    selectedStrategies = selectedStrategies + clean
                    quickStrategy = ""
                    quickStrategyError = ""
                }
            }, variant = ButtonVariant.GHOST)
        }
        if (quickStrategyError.isNotBlank()) Text(quickStrategyError, color = palette.red, fontFamily = Dossier.fonts.inter, fontSize = 10.sp)
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DossierTextField(entry, { entry = it }, "Entry", modifier = Modifier.weight(1f), placeholder = "4140.25")
            DossierTextField(stop, { stop = it }, "Stop", modifier = Modifier.weight(1f), placeholder = "4130.00")
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            // Target is where the plan points; Exit is where the trade actually
            // ended. Keeping both visible is what stops one being read as the other.
            DossierTextField(target, { target = it }, "Target", modifier = Modifier.weight(1f), placeholder = "4162.50")
            DossierTextField(exit, { exit = it }, "Exit", modifier = Modifier.weight(1f), placeholder = "4162.50")
            DossierTextField(risk, { risk = it }, "Risk", modifier = Modifier.weight(1f), placeholder = "1:2")
        }
        Spacer(Modifier.height(6.dp))
        // Say what the app will do on its own, so a trade closing without the
        // trader touching it is expected rather than mysterious.
        Text(
            "An OPEN entry is settled automatically when the price reaches its stop or target. " +
                "Entry and stop are both needed — without the risk there is no percentage to record.",
            color = palette.dim, fontFamily = Dossier.fonts.inter, fontSize = 10.sp,
        )
        Spacer(Modifier.height(10.dp))
        DossierTextField(pnl, { pnl = it }, "PnL", placeholder = "+2, -1.5")
        Spacer(Modifier.height(10.dp))
        DossierTextField(tags, { tags = it }, "Tags", placeholder = "breakout, london, retest")
        Spacer(Modifier.height(10.dp))
        DossierTextField(notes, { notes = it }, "Notes", singleLine = false, minLines = 3, placeholder = "Plan, execution, mistake, lesson… text-only trades need notes")
        Spacer(Modifier.height(10.dp))
        DossierTextField(entryReason, { entryReason = it }, "Entry reason", singleLine = false, minLines = 2)
        Spacer(Modifier.height(10.dp))
        DossierTextField(exitReason, { exitReason = it }, "Exit reason", singleLine = false, minLines = 2)
        Spacer(Modifier.height(10.dp))
        DossierTextField(emotion, { emotion = it }, "Emotion")
        Spacer(Modifier.height(10.dp))
        DossierTextField(mistake, { mistake = it }, "Lesson / mistake", singleLine = false, minLines = 2)
        }
        Spacer(Modifier.height(12.dp))
        JournalEditorCard(includeBentoFields, BentoTone.RUST, "04", "share", "Photos · up to six") {
        // Screenshots on the clipboard paste into the first free chart slot —
        // the same store path pickMedia uses, without the trip through the picker.
        val pasteImage: () -> Unit = {
            val slot = images.indexOfFirst { it?.src.isNullOrBlank() }
            if (slot == -1) {
                quickStrategyError = "All $imageLimit chart slots are filled — clear one first."
            } else {
                scope.launch {
                    val pasted = clipboardImageUri(context)
                    if (pasted == null) {
                        quickStrategyError = "No readable image on the clipboard — save the screenshot first, or tap Browse."
                        return@launch
                    }
                    onStoreImage(pasted)?.let { path ->
                        activeImageSlot = slot
                        images[slot] = JournalImageRef(path, captions[slot], slot)
                        imageUrls[slot] = ""
                        quickStrategyError = ""
                    } ?: run { quickStrategyError = "That image could not be stored." }
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Screenshots paste straight into the first empty slot.", Modifier.weight(1f),
                fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 9.sp,
                color = if (includeBentoFields) Dossier.bento.inkDim else palette.dim)
            if (includeBentoFields) BentoPillButton(
                "Paste image", pasteImage, variant = BentoButtonVariant.GHOST, leadingIcon = "image",
            ) else DossierButton("Paste image", pasteImage, variant = ButtonVariant.GHOST)
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            repeat(images.size) { index ->
                DossierCard(Modifier.width(250.dp)) {
                    val chartTitle = listOf("01 — 1MIN CHART", "02 — 15MIN CHART", "03 — 1H CHART")
                        .getOrNull(index) ?: "%02d — EXTRA CHART".format(Locale.US, index + 1)
                    if (includeBentoFields) BentoLabel(chartTitle) else MonoLabel(chartTitle, palette.red)
                    Spacer(Modifier.height(7.dp))
                    val ref = images[index]
                    if (ref?.src?.isNotBlank() == true) JournalImagePreview(ref.src, Modifier.fillMaxWidth().height(140.dp)) { }
                    else Box(Modifier.fillMaxWidth().height(120.dp).background(palette.bg).border(1.dp, palette.line, Dossier.corner(4.dp)), contentAlignment = Alignment.Center) {
                        Text("no image", fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 10.sp, color = palette.dim)
                    }
                    Spacer(Modifier.height(7.dp))
                    // A labelled drop target instead of a bare file button: what
                    // goes in here, what it may weigh and what state it is in.
                    ImageDropTarget(
                        filled = ref?.src?.isNotBlank() == true,
                        onPick = {
                            activeImageSlot = index
                            pickMedia.launch(androidx.activity.result.PickVisualMediaRequest(
                                androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly))
                        },
                    )
                    Spacer(Modifier.height(6.dp))
                    if (includeBentoFields) BentoInput(
                        imageUrls[index], { url ->
                            imageUrls[index] = url.trim()
                            images[index] = if (url.trim().startsWith("http://", true) || url.trim().startsWith("https://", true)) JournalImageRef(url.trim(), captions[index], index) else null
                        }, "Chart image URL", placeholder = "https://…", icon = "image", iconSize = 24.dp,
                    ) else DossierTextField(imageUrls[index], { url ->
                        imageUrls[index] = url.trim()
                        images[index] = if (url.trim().startsWith("http://", true) || url.trim().startsWith("https://", true)) JournalImageRef(url.trim(), captions[index], index) else null
                    }, "Or paste image link", placeholder = "https://…")
                    Spacer(Modifier.height(5.dp))
                    if (includeBentoFields) BentoInput(
                        captions[index], { cap ->
                            captions[index] = cap.take(120)
                            images[index]?.let { images[index] = it.copy(caption = cap.take(120)) }
                        }, "Caption · ${captions[index].length}/120", placeholder = "optional", icon = "note", iconSize = 24.dp,
                    ) else DossierTextField(captions[index], { cap ->
                        captions[index] = cap.take(120)
                        images[index]?.let { images[index] = it.copy(caption = cap.take(120)) }
                    }, "Caption · ${captions[index].length}/120", placeholder = "optional")
                    if (ref != null) {
                        Spacer(Modifier.height(5.dp))
                        if (includeBentoFields) BentoPillButton(
                            "Clear image", { images[index] = null; imageUrls[index] = ""; captions[index] = "" },
                            modifier = Modifier.fillMaxWidth(), variant = BentoButtonVariant.GHOST, leadingIcon = "trash",
                        ) else DossierButton("Clear image", {
                            images[index] = null; imageUrls[index] = ""; captions[index] = ""
                        }, variant = ButtonVariant.GHOST, modifier = Modifier.fillMaxWidth())
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text("Images are local. Backups embed image data so the JSON stays self-contained.",
            fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 8.5.sp, color = palette.dim)
        }
        Spacer(Modifier.height(14.dp))
        if (quickStrategyError.isNotBlank()) {
            // Validation is also shown next to Save: the strategy controls may
            // be several screens above the chart slots on a small phone.
            Text(quickStrategyError, color = palette.red, fontFamily = Dossier.fonts.inter, fontSize = 11.sp)
            Spacer(Modifier.height(8.dp))
        }
        val commitTrade: () -> Unit = {
            val cleanDate = tradeDate.trim()
            val validDate = cleanDate.matches(Regex("\\d{4}-\\d{2}-\\d{2}")) &&
                runCatching { SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { isLenient = false }.parse(cleanDate) }.getOrNull() != null
            when {
                pair.isBlank() -> quickStrategyError = "Enter an instrument."
                !validDate -> quickStrategyError = "Enter a valid date in YYYY-MM-DD format"
                selectedStrategies.isEmpty() -> quickStrategyError = "Pick at least one strategy — or Quick add one."
                notes.isBlank() && images.none { it?.src?.isNotBlank() == true } &&
                    overflowImages.none { it?.src?.isNotBlank() == true } ->
                    quickStrategyError = "Add notes or at least one chart — text-only trades need notes."
                else -> {
                    // Preserve existing detail values unless an input changed;
                    // both Classic and Bento expose the same editable fields.
                    fun optionalDetail(value: String, original: String?): String =
                        if (value == original) original.orEmpty() else value.trim()
                    val selected = selectedStrategies.toList()
                    val finalImages = images.mapIndexed { index, image ->
                        val withCaption = image?.copy(caption = captions[index].take(120))
                        val typedUrl = imageUrls[index].trim()
                        when {
                            typedUrl.startsWith("http://", true) || typedUrl.startsWith("https://", true) -> JournalImageRef(typedUrl, captions[index].take(120), index)
                            withCaption != null -> withCaption.copy(slot = index)
                            else -> null
                        }
                    }
                    val savedImages = finalImages + overflowImages
                    onSave(
                        (initial ?: emptyTrade()).copy(
                            id = initial?.id ?: 0,
                            journal = journalSel,
                            pair = pair.trim(),
                            direction = direction,
                            strategy = selected.joinToString(", "),
                            entry = entry.trim(),
                            stop = stop.trim(),
                            target = target.trim(),
                            exit = exit.trim(),
                            risk = risk.trim(),
                            pnl = pnl.trim(),
                            result = outcome,
                            note = notes.trim(),
                            timeframe = optionalDetail(timeframe, initial?.timeframe),
                            entryReason = optionalDetail(entryReason, initial?.entryReason),
                            exitReason = optionalDetail(exitReason, initial?.exitReason),
                            emotion = optionalDetail(emotion, initial?.emotion),
                            mistake = optionalDetail(mistake, initial?.mistake),
                            imagePath = savedImages.filterNotNull().firstOrNull()?.src?.takeIf { it.startsWith("/") },
                            createdAt = initial?.createdAt ?: System.currentTimeMillis(),
                            externalId = initial?.externalId?.ifBlank { UUID.randomUUID().toString() } ?: UUID.randomUUID().toString(),
                            journalDate = cleanDate,
                            strategiesJson = encodeJournalStrategies(selected),
                            tags = tags.trim(),
                            imagesJson = encodeJournalImages(savedImages),
                            // A result the trader typed is their record and is never
                            // overwritten, and a level they changed makes the stored
                            // boxes describe a plan that no longer exists. Either way
                            // the app stops settling this row from its boxes.
                            positionBoxesJson = if (outcome == "OPEN" && entry.trim() == initial?.entry &&
                                stop.trim() == initial?.stop && target.trim() == initial?.target
                            ) initial?.positionBoxesJson ?: "[]" else "[]",
                        )
                    )
                }
            }
        }
        if (includeBentoFields) BentoPillButton(
            if (initial == null) "File the dossier" else "Save dossier",
            commitTrade, modifier = Modifier.fillMaxWidth(),
            variant = BentoButtonVariant.ACTION, leadingIcon = "check",
        ) else DossierButton("Save dossier", commitTrade, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(12.dp))
    }
}

/**
 * Export asks WHICH journal to back up: one folder or every journal at once.
 * The file always carries every journal definition, so a scoped backup still
 * restores into the right folder names.
 */
@Composable
private fun ExportJournalDialog(
    folders: List<JournalFolderEntity>,
    tradesByJournal: Map<String, Int>,
    onPick: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = Dossier.colors
    val shape = Dossier.corner(14.dp)
    val total = tradesByJournal.values.sum()
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .widthIn(max = 420.dp)
                .fillMaxWidth()
                .background(palette.panel, shape)
                .border(1.dp, palette.lineStrong, shape)
                .padding(20.dp),
        ) {
            Text("Export journal", color = palette.bone, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(6.dp))
            Text("Backs up the trades, strategies and images of the picked folder. The file always carries every journal, so names survive a restore.",
                color = palette.muted, fontSize = 12.5.sp, lineHeight = 18.sp)
            Spacer(Modifier.height(12.dp))
            folders.forEach { folder -> ExportScopeRow(folder.name, tradesByJournal[folder.id] ?: 0) { onPick(folder.id) } }
            ExportScopeRow("All journals", total) { onPick("all") }
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onDismiss) {
                    Text("Cancel", color = palette.muted, fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
private fun ExportScopeRow(name: String, count: Int, onPick: () -> Unit) {
    val palette = Dossier.colors
    Row(
        Modifier
            .fillMaxWidth()
            .clip(Dossier.corner(10.dp))
            .clickable(onClick = onPick)
            .background(palette.panel2)
            .border(1.dp, palette.line, Dossier.corner(10.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(name, Modifier.weight(1f), color = palette.bone, fontSize = 13.sp, fontWeight = FontWeight.Medium)
        Text("$count trade${if (count == 1) "" else "s"}", fontFamily = Dossier.fonts.jetbrainsMono,
            fontSize = 9.sp, letterSpacing = 1.4.sp, color = palette.dim)
    }
    Spacer(Modifier.height(8.dp))
}

/** The folder strip used by both the list and the analysis pages. */
@Composable
private fun JournalScopeChips(
    folders: List<JournalFolderEntity>,
    selected: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    leadingContent: (@Composable () -> Unit)? = null,
    trailingContent: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        leadingContent?.invoke()
        folders.forEach { folder ->
            StrategyFilterChip(folder.name, selected == folder.id) { onSelect(folder.id) }
        }
        StrategyFilterChip("All", selected.isBlank()) { onSelect("") }
        trailingContent?.invoke()
    }
}

private fun emptyTrade() = TradeEntity(
    pair = JOURNAL_PAIRS.first(), direction = "Long", strategy = "", entry = "", exit = "",
    pnl = "", result = "OPEN", note = "", imagePath = null, createdAt = System.currentTimeMillis(),
    externalId = UUID.randomUUID().toString(), journalDate = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()),
)

@Composable
private fun ChoiceChip(label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier,
                       accent: androidx.compose.ui.graphics.Color = Dossier.colors.bone) {
    val palette = Dossier.colors
    Box(modifier.clip(Dossier.corner(999.dp)).background(if (selected) accent else palette.panel)
        .border(1.dp, if (selected) accent else palette.line, Dossier.corner(999.dp))
        .clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 8.dp), contentAlignment = Alignment.Center) {
        Text(label, fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 9.sp,
            color = if (selected) palette.onFilled else palette.muted, maxLines = 1)
    }
}

@Composable
private fun OutcomeTag(outcome: String) {
    val palette = Dossier.colors
    val tint = when (outcome) { "WIN" -> palette.up; "LOSS" -> palette.red; else -> palette.muted }
    Box(Modifier.clip(Dossier.corner(999.dp)).background(tint.copy(alpha = .16f))
        .padding(horizontal = 12.dp, vertical = 6.dp)) {
        Text(outcome, fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 9.sp,
            letterSpacing = 1.4.sp, fontWeight = FontWeight.Medium, color = tint)
    }
}

@Composable
private fun DirectionTag(direction: String) {
    val palette = Dossier.colors
    val short = direction.equals("Short", true)
    Row(
        Modifier.clip(Dossier.corner(999.dp)).border(1.dp, palette.line, Dossier.corner(999.dp))
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BentoIcon(if (short) Icons.Filled.TrendingDown else Icons.Filled.TrendingUp, null,
            tint = palette.bone, modifier = Modifier.size(12.dp))
        Spacer(Modifier.width(5.dp))
        Text(if (short) "SHORT" else "LONG", fontFamily = Dossier.fonts.jetbrainsMono,
            fontSize = 9.sp, letterSpacing = 1.4.sp, color = palette.bone)
    }
}

/** Bordered half-width action of the dossier card (Edit / Delete / Share). */
@Composable
private fun JournalActionButton(
    text: String, icon: ImageVector, fg: Color, ground: Color, onClick: () -> Unit, modifier: Modifier,
) {
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.height(48.dp),
        shape = Dossier.corner(12.dp),
        border = BorderStroke(1.dp, Dossier.colors.line),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = fg, containerColor = ground),
        contentPadding = PaddingValues(horizontal = 10.dp),
    ) {
        BentoIcon(icon, null, Modifier.size(15.dp))
        Spacer(Modifier.width(8.dp))
        Text(text, fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 10.5.sp, letterSpacing = 1.sp,
            fontWeight = FontWeight.Medium, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
    }
}

/** True when the text carries Hebrew/Arabic script, so notes align to the right. */
private fun isRtlText(text: String): Boolean =
    text.any { ch -> ch in '\u0590'..'\u08FF' || ch in '\uFB1D'..'\uFDFF' || ch in '\uFE70'..'\uFEFF' }

/** Dashed rounded outline for the empty chart slot. */
private fun Modifier.dashedBorder(width: androidx.compose.ui.unit.Dp, color: Color, radius: androidx.compose.ui.unit.Dp): Modifier =
    drawBehind {
        drawRoundRect(
            color = color,
            style = Stroke(width = width.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f), 0f)),
            cornerRadius = CornerRadius(radius.toPx()),
        )
    }

@Composable
private fun JournalTradeCard(
    trade: TradeEntity, onDuplicate: () -> Unit, onEdit: () -> Unit,
    onDelete: () -> Unit, onViewImage: (String) -> Unit, onShare: () -> Unit = {},
    onOpen: (() -> Unit)? = null, showActions: Boolean = true,
    rank: Int? = null,
) {
    val palette = Dossier.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val outcome = journalOutcome(trade)
    // Money is only money once the trade has closed. An entry still OPEN can
    // carry a number — an older build filed the plan's R:R here as a percent —
    // and printing it beside OPEN is what made a stopped trade read as a profit.
    // The figure stays in the dossier; the card shows a dash until it is decided.
    val pnl = journalPnl(trade.pnl).takeIf { outcome in DECIDED_OUTCOMES }
    val strategies = journalStrategies(trade)
    val slots = journalImageSlots(trade).take(3)
    val filled = slots.count { it != null }
    var reloadTick by remember { mutableStateOf(0) }
    Column(
        Modifier.fillMaxWidth().clip(Dossier.corner(18.dp)).background(palette.panel2)
            .border(1.dp, palette.line, Dossier.corner(18.dp))
            .then(if (onOpen != null) Modifier.clickable(onClick = onOpen) else Modifier)
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutcomeTag(outcome)
            DirectionTag(trade.direction)
            // An entry made of several boxes that has partly closed already has a
            // realised figure; the P&L stays a dash until the whole group is decided.
            journalPartial(trade)?.let { partial ->
                Text(journalPartialText(partial), fontFamily = Dossier.fonts.jetbrainsMono,
                    fontSize = 9.5.sp, color = if (partial.rMultiple < 0) palette.red else palette.up,
                    maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.weight(1f))
            Text(journalRankLabel(rank), fontFamily = Dossier.fonts.jetbrainsMono,
                fontSize = 9.5.sp, letterSpacing = 1.sp, color = palette.dim,
                maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.height(11.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Text(trade.pair.singleLineDisplay(), Modifier.weight(1f), fontFamily = Dossier.fonts.fraunces,
                fontWeight = FontWeight.Bold, fontSize = 25.sp, color = palette.bone,
                maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
            Text(pnl?.let { String.format(Locale.US, "%+.2f%%", it) } ?: "—",
                fontFamily = Dossier.fonts.fraunces, fontWeight = FontWeight.Bold, fontSize = 25.sp,
                maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis,
                color = when { pnl == null -> palette.dim; pnl > 0 -> palette.up; pnl < 0 -> palette.red; else -> palette.muted })
        }
        Spacer(Modifier.height(7.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(strategies.joinToString(" · ").ifBlank { "—" },
                fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 10.sp, color = palette.red,
                maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
            Text("  ·  ${journalTradeDate(trade)}", fontFamily = Dossier.fonts.jetbrainsMono,
                fontSize = 10.sp, color = palette.dim,
                maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
        }
        if (trade.tags.isNotBlank()) {
            Spacer(Modifier.height(4.dp))
            Text("TAGS · ${trade.tags.singleLineDisplay()}", fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 9.sp,
                color = palette.dim, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.height(13.dp))
        Box(Modifier.fillMaxWidth().height(1.dp).background(palette.line))
        Spacer(Modifier.height(13.dp))
        Text("CHARTS · $filled", fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 9.5.sp,
            letterSpacing = 1.6.sp, color = palette.dim)
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            val names = listOf("1 MIN", "15 MIN", "1 H")
            repeat(3) { index ->
                val image = slots.getOrNull(index)
                Column(Modifier.width(172.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("0${index + 1} · ${names[index]}", Modifier.weight(1f),
                            fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 9.sp,
                            letterSpacing = 1.2.sp, color = palette.dim)
                        if (image?.src?.startsWith("http", true) == true) {
                            IconButton(
                                onClick = {
                                    scope.launch(Dispatchers.IO) { reloadJournalImage(context, image.src) }
                                    reloadTick++
                                },
                                modifier = Modifier.size(22.dp),
                            ) {
                                BentoIcon(Icons.Filled.Refresh, "Reload image from its link",
                                    tint = palette.dim, modifier = Modifier.size(13.dp))
                            }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    if (image != null) {
                        Box(Modifier.fillMaxWidth().height(104.dp).clip(Dossier.corner(10.dp))) {
                            JournalImagePreview(image.src, Modifier.fillMaxSize(), reloadTick) { onViewImage(image.src) }
                            Box(
                                Modifier.align(Alignment.BottomEnd).padding(6.dp).size(26.dp)
                                    .clip(Dossier.corner(7.dp)).background(palette.panel)
                                    .border(1.dp, palette.line, Dossier.corner(7.dp))
                                    .clickable { onViewImage(image.src) },
                                contentAlignment = Alignment.Center,
                            ) {
                                BentoIcon(Icons.Filled.Fullscreen, "Open image full screen",
                                    tint = palette.bone, modifier = Modifier.size(14.dp))
                            }
                        }
                        if (image.caption.isNotBlank()) {
                            Text(image.caption, Modifier.padding(top = 5.dp),
                                fontFamily = Dossier.fonts.inter, fontSize = 9.5.sp, color = palette.muted,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    } else {
                        Box(
                            Modifier.fillMaxWidth().height(104.dp)
                                .dashedBorder(1.4.dp, palette.lineStrong, 10.dp)
                                .clip(Dossier.corner(10.dp))
                                .clickable(enabled = showActions, onClick = onEdit),
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                BentoIcon(Icons.Filled.Add, null, tint = palette.dim, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.height(4.dp))
                                Text("Add image", fontFamily = Dossier.fonts.jetbrainsMono,
                                    fontSize = 9.sp, color = palette.dim)
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        Text("NOTES", fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 9.5.sp,
            letterSpacing = 1.6.sp, color = palette.dim)
        Spacer(Modifier.height(8.dp))
        Box(
            Modifier.fillMaxWidth().clip(Dossier.corner(10.dp)).background(Color(0xFF202226))
                .padding(horizontal = 14.dp, vertical = 12.dp),
        ) {
            Text(
                trade.note.ifBlank { "—" },
                Modifier.fillMaxWidth(),
                fontFamily = Dossier.fonts.vazirmatn, fontSize = 12.5.sp, lineHeight = 19.sp,
                color = Color.White,
                textAlign = if (isRtlText(trade.note)) TextAlign.Right else TextAlign.Left,
            )
        }
        if (showActions) {
            Spacer(Modifier.height(14.dp))
            if (onOpen != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    JournalActionButton("View dossier", Icons.Filled.Visibility, palette.onFilled, palette.filled,
                        onOpen, Modifier.weight(1f))
                    JournalActionButton("Share result", Icons.Filled.IosShare, palette.bone, palette.panel2,
                        onShare, Modifier.weight(1f))
                }
            } else {
                JournalActionButton("Share result", Icons.Filled.IosShare, palette.onFilled, palette.filled,
                    onShare, Modifier.fillMaxWidth())
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                JournalActionButton("Edit", Icons.Filled.Edit, palette.bone, palette.panel2,
                    onEdit, Modifier.weight(1f))
                JournalActionButton("Delete", Icons.Filled.Delete, palette.red, palette.panel2,
                    onDelete, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun JournalImagePreview(src: String, modifier: Modifier = Modifier, reloadKey: Int = 0, highResolution: Boolean = false, onClick: () -> Unit) {
    val context = LocalContext.current
    val bitmap = remember(src, highResolution) { mutableStateOf<Bitmap?>(null) }
    var finished by remember(src, highResolution) { mutableStateOf(false) }
    LaunchedEffect(src, context, reloadKey, highResolution) {
        bitmap.value = withContext(Dispatchers.IO) { loadCachedJournalImage(context, src, highResolution) }
        finished = true
    }
    Box(modifier.clip(Dossier.corner(4.dp)).background(Dossier.colors.bg).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        bitmap.value?.let { Image(it.asImageBitmap(), null, contentScale = ContentScale.Fit, filterQuality = FilterQuality.High, modifier = Modifier.fillMaxSize()) }
            ?: Text(
                when {
                    !finished -> "LOADING IMAGE…"
                    src.startsWith("/api/", true) -> "SITE-LOCAL IMAGE LINK · NEEDS SITE ADDRESS"
                    else -> "IMAGE UNAVAILABLE · TAP TO OPEN LINK"
                },
                fontFamily = Dossier.fonts.jetbrainsMono,
                fontSize = 8.sp,
                color = if (finished) Dossier.colors.dim else Dossier.colors.muted,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(8.dp),
            )
    }
}

/**
 * Full-screen image lightbox.
 *
 * The controls live inside the safe-area insets and inside their own rows: the
 * previous version aligned the "Close" and "Open link" buttons straight to the
 * window edges, so on a device with a notch, status bar or gesture bar they were
 * pushed outside the visible area and only a sliver of them could be tapped.
 */
@Composable
internal fun ImageLightbox(src: String, onDismiss: () -> Unit, onOpenSource: () -> Unit) {
    val palette = Dossier.colors
    val isRemote = src.startsWith("http://", true) || src.startsWith("https://", true)
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.97f))) {
            Column(
                Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            ) {
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 52.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    MonoLabel("JOURNAL IMAGE", palette.muted, Modifier.weight(1f))
                    if (Dossier.bentoMode) {
                        BentoCornerClose(onDismiss, label = "Close image")
                    } else {
                        Box(
                            Modifier
                                .size(44.dp)
                                .clip(Dossier.corner(999.dp))
                                .background(palette.panel2)
                                .border(1.dp, palette.lineStrong, Dossier.corner(999.dp))
                                .clickable { onDismiss() },
                            contentAlignment = Alignment.Center,
                        ) {
                            BentoIcon(Icons.Filled.Close, contentDescription = "Close image", tint = palette.bone)
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .clip(Dossier.corner(6.dp))
                        .background(Color.Black),
                    contentAlignment = Alignment.Center,
                ) {
                    ZoomableImage(src, Modifier.fillMaxSize())
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 52.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "PINCH TO ZOOM · DRAG TO MOVE · DOUBLE-TAP TO RESET",
                        Modifier.weight(1f),
                        fontFamily = Dossier.fonts.jetbrainsMono,
                        fontSize = 8.5.sp,
                        letterSpacing = 0.6.sp,
                        lineHeight = 12.sp,
                        color = palette.muted,
                    )
                    Spacer(Modifier.width(8.dp))
                    DossierButton(
                        text = "Close",
                        onClick = onDismiss,
                        variant = ButtonVariant.GHOST,
                    )
                    if (isRemote) {
                        Spacer(Modifier.width(8.dp))
                        DossierButton(
                            text = "Open link",
                            onClick = onOpenSource,
                            variant = ButtonVariant.GHOST,
                        )
                    }
                }
            }
        }
    }
}

/**
 * Journal image with real two-finger zoom and one-finger panning, clamped so the
 * picture can never be dragged out of view. Double-tap toggles fit / 2.5x.
 */
@Composable
private fun ZoomableImage(src: String, modifier: Modifier = Modifier) {
    var scale by remember(src) { mutableFloatStateOf(1f) }
    var offset by remember(src) { mutableStateOf(Offset.Zero) }

    fun clamp(nextScale: Float, next: Offset, width: Float, height: Float): Offset {
        val maxX = (width * (nextScale - 1f) / 2f).coerceAtLeast(0f)
        val maxY = (height * (nextScale - 1f) / 2f).coerceAtLeast(0f)
        return Offset(next.x.coerceIn(-maxX, maxX), next.y.coerceIn(-maxY, maxY))
    }

    Box(
        modifier
            .pointerInput(src) {
                detectTransformGestures { _, pan, zoom, _ ->
                    val next = (scale * zoom).coerceIn(1f, 6f)
                    scale = next
                    offset = if (next <= 1.001f) {
                        Offset.Zero
                    } else {
                        clamp(next, offset + pan, size.width.toFloat(), size.height.toFloat())
                    }
                }
            }
            .pointerInput(src) {
                detectTapGestures(
                    onDoubleTap = {
                        if (scale > 1.01f) {
                            scale = 1f
                            offset = Offset.Zero
                        } else {
                            scale = 2.5f
                        }
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        JournalImagePreview(
            src,
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    translationX = offset.x
                    translationY = offset.y
                },
            highResolution = true,
        ) { }
        if (scale > 1.01f) {
            Text(
                String.format(Locale.US, "%.1f×", scale),
                Modifier.align(Alignment.TopStart).padding(10.dp),
                fontFamily = Dossier.fonts.jetbrainsMono,
                fontSize = 10.sp,
                color = Dossier.colors.bone,
            )
        }
    }
}

@Composable
private fun EmptyHint(text: String) {
    val palette = Dossier.colors
    Box(Modifier.fillMaxWidth().clip(Dossier.corner(6.dp)).border(1.dp, palette.line, Dossier.corner(6.dp)).padding(22.dp), contentAlignment = Alignment.Center) {
        Text(text, fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 10.sp, color = palette.dim, textAlign = TextAlign.Center)
    }
}

/**
 * The chart-slot file chooser — the browser dropzone's twin: an icon and one
 * action word, nothing else. The native picker does the work; this is only its
 * surface.
 */
@Composable
private fun ImageDropTarget(filled: Boolean, onPick: () -> Unit) {
    val palette = Dossier.colors
    val bentoMode = Dossier.bentoMode
    val bento = Dossier.bento
    val shape = if (bentoMode) RoundedCornerShape(999.dp) else Dossier.corner(10.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (bentoMode) bento.surface else palette.panel)
            .border(1.dp, if (bentoMode) bento.hairline else if (filled) palette.up else palette.lineStrong, shape)
            .clickable(onClick = onPick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Box(
            Modifier
                .size(30.dp)
                .clip(if (bentoMode) RoundedCornerShape(10.dp) else Dossier.corner(8.dp))
                .background(if (bentoMode) bento.surface2 else palette.bg)
                .border(1.dp, if (bentoMode) bento.hairline else palette.line, if (bentoMode) RoundedCornerShape(10.dp) else Dossier.corner(8.dp)),
            contentAlignment = Alignment.Center,
        ) {
            if (bentoMode) {
                if (filled) com.pricealert.dossier.ui.bento.BentoTickMark(size = 22.dp)
                else BentoGlyph("image", size = 16.dp, tint = bento.inkSoft)
            } else BentoIcon(
                if (filled) Icons.Filled.Check else Icons.Filled.FileUpload,
                contentDescription = if (filled) "Chart image attached" else "Choose chart image",
                tint = if (filled) palette.up else palette.bone,
                modifier = Modifier.size(15.dp),
            )
        }
        Text(
            if (filled) "REPLACE" else "BROWSE",
            fontFamily = Dossier.fonts.jetbrainsMono,
            fontSize = 9.sp,
            letterSpacing = 0.6.sp,
            color = if (bentoMode) bento.ink else palette.bone,
        )
    }
}
