package com.pricealert.dossier.ui.journal

import android.app.Application
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import android.util.LruCache
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.pricealert.dossier.PriceAlertApp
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
import java.time.YearMonth
import java.util.Date
import java.util.Locale
import java.util.UUID

private val JOURNAL_PAIRS = listOf(
    "Gold / USD", "EUR / USD", "BTC / USD", "GBP / USD", "NASDAQ / USD", "S&P 500 / USD",
)
private val DEFAULT_JOURNAL_STRATEGIES = listOf("BOS retest 15m", "Breakout", "Range", "Liquidity sweep")

data class JournalImportResult(val added: Int, val skipped: Int, val strategiesAdded: Int)

private const val MAX_JOURNAL_REMOTE_IMAGE_BYTES = 20 * 1024 * 1024
private const val MAX_JOURNAL_IMAGE_CACHE_BYTES = 128L * 1024L * 1024L

private val journalImageMemoryCache = object : LruCache<String, Bitmap>(24 * 1024) {
    override fun sizeOf(key: String, value: Bitmap): Int = (value.byteCount / 1024).coerceAtLeast(1)
}

/** A bounded memory + disk cache for journal previews; remote images are reused across visits. */
internal fun loadCachedJournalImage(context: Context, src: String): Bitmap? {
    journalImageMemoryCache.get(src)?.takeUnless { it.isRecycled }?.let { return it }
    val bitmap = decodeJournalImage(src, File(context.cacheDir, "journal_remote_images")) ?: return null
    if (!bitmap.isRecycled) journalImageMemoryCache.put(src, bitmap)
    return bitmap
}

/** Decode local, data-URL, remote image URLs, and common share pages used as image links. */
internal fun decodeJournalImage(src: String, remoteCacheDir: File? = null): Bitmap? = runCatching {
    fun options(width: Int, height: Int): BitmapFactory.Options {
        var sample = 1
        val maxDim = maxOf(width, height)
        while (maxDim / sample > 1280) sample *= 2
        return BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.RGB_565
        }
    }

    fun bitmapFromBytes(bytes: ByteArray): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options(bounds.outWidth, bounds.outHeight))
    }

    fun bitmapFromFile(file: File): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        return BitmapFactory.decodeFile(file.absolutePath, options(bounds.outWidth, bounds.outHeight))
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

class JournalViewModel(app: Application) : AndroidViewModel(app) {
    private val container = app as PriceAlertApp
    private val dao = container.db.tradeDao()
    private val strategyDao = container.db.journalStrategyDao()

    val trades = dao.observeAll().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val strategies = strategyDao.observeAll().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val _filters = MutableStateFlow(JournalFilters())
    val filters = _filters.asStateFlow()
    fun setFilters(value: JournalFilters) { _filters.value = value }

    private val _requestedEditId = MutableStateFlow<Long?>(null)
    val requestedEditId = _requestedEditId.asStateFlow()
    fun requestEdit(id: Long) { _requestedEditId.value = id }
    fun clearRequestedEdit() { _requestedEditId.value = null }

    init {
        viewModelScope.launch(Dispatchers.IO) {
            var saved = strategyDao.allOnce()
            if (saved.isEmpty()) {
                val start = System.currentTimeMillis()
                DEFAULT_JOURNAL_STRATEGIES.forEachIndexed { index, name ->
                    strategyDao.upsert(JournalStrategyEntity(
                        id = "web-strategy-${UUID.randomUUID()}", name = name, description = "",
                        entryRules = "", exitRules = "", createdAt = start + index,
                    ))
                }
                saved = strategyDao.allOnce()
            }
            val known = saved.map { it.name }.toMutableSet()
            dao.allOnce().flatMap(::journalStrategies).distinct()
                .filter { known.add(it) }
                .forEachIndexed { index, name ->
                    strategyDao.upsert(JournalStrategyEntity(
                        id = "legacy-${UUID.randomUUID()}", name = name, description = "",
                        entryRules = "", exitRules = "", createdAt = System.currentTimeMillis() + index,
                    ))
                }
        }
    }

    fun addStrategy(name: String) = viewModelScope.launch(Dispatchers.IO) {
        val clean = name.trim()
        if (clean.isBlank() || strategyDao.allOnce().any { it.name == clean }) return@launch
        strategyDao.upsert(JournalStrategyEntity(
            id = "web-strategy-${UUID.randomUUID()}", name = clean, description = "",
            entryRules = "", exitRules = "", createdAt = System.currentTimeMillis(),
        ))
    }

    fun deleteStrategy(name: String) = viewModelScope.launch(Dispatchers.IO) {
        strategyDao.allOnce().filter { it.name == name }.forEach { strategyDao.delete(it.id) }
    }

    suspend fun storeImage(uri: Uri): String? = withContext(Dispatchers.IO) {
        val context = getApplication<Application>()
        runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            var sample = 1
            val maxDim = maxOf(bounds.outWidth, bounds.outHeight)
            while (maxDim / sample > 1280) sample *= 2
            val bitmap = context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
            } ?: return@runCatching null
            writeCompressedBitmap(bitmap)
        }.getOrNull()
    }

    private fun storeImageDataUrl(dataUrl: String): String? {
        val bitmap = decodeJournalImage(dataUrl) ?: return null
        return writeCompressedBitmap(bitmap)
    }

    private fun writeCompressedBitmap(source: Bitmap): String {
        val scale = minOf(1.0, 1280.0 / maxOf(source.width, source.height).coerceAtLeast(1))
        val bitmap = if (scale < 1.0) Bitmap.createScaledBitmap(
            source, (source.width * scale).toInt().coerceAtLeast(1),
            (source.height * scale).toInt().coerceAtLeast(1), true,
        ) else source
        val dir = File(getApplication<Application>().filesDir, "journal").apply { mkdirs() }
        val target = File(dir, "j_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(8)}.jpg")
        target.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 62, it) }
        if (bitmap !== source) bitmap.recycle()
        source.recycle()
        return target.absolutePath
    }

    fun saveTrade(trade: TradeEntity) = viewModelScope.launch(Dispatchers.IO) {
        val previous = if (trade.id == 0L) null else dao.byId(trade.id)
        dao.upsert(trade)
        if (previous != null) {
            val retained = journalImages(trade).mapNotNull { it?.src }.toSet()
            (journalImages(previous).mapNotNull { it?.src } + listOfNotNull(previous.imagePath))
                .distinct().filter { it !in retained }.forEach { cleanupImageIfUnused(it, trade.id) }
        }
    }

    fun deleteTrade(trade: TradeEntity) = viewModelScope.launch(Dispatchers.IO) {
        dao.delete(trade)
        (journalImages(trade).mapNotNull { it?.src } + listOfNotNull(trade.imagePath))
            .distinct().forEach { cleanupImageIfUnused(it, trade.id) }
    }

    fun duplicateTrade(trade: TradeEntity) = viewModelScope.launch(Dispatchers.IO) {
        dao.upsert(trade.copy(
            id = 0,
            externalId = UUID.randomUUID().toString(),
            journalDate = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()),
            createdAt = System.currentTimeMillis(),
        ))
    }

    fun clearAll() = viewModelScope.launch(Dispatchers.IO) {
        dao.allOnce().forEach { trade ->
            (journalImages(trade).mapNotNull { it?.src } + listOfNotNull(trade.imagePath))
                .distinct().forEach(::deleteLocalImage)
        }
        dao.clear()
    }

    private suspend fun cleanupImageIfUnused(src: String, excludingTradeId: Long) {
        val canonical = runCatching { File(src).canonicalFile }.getOrNull() ?: return
        val referenced = dao.allOnce().asSequence()
            .filter { it.id != excludingTradeId }
            .flatMap { trade -> (journalImages(trade).mapNotNull { it?.src } + listOfNotNull(trade.imagePath)).asSequence() }
            .any { path -> runCatching { File(path).canonicalFile == canonical }.getOrDefault(false) }
        if (!referenced) deleteLocalImage(src)
    }

    private fun deleteLocalImage(src: String) {
        val file = File(src)
        val journalDir = File(getApplication<Application>().filesDir, "journal").canonicalFile
        runCatching {
            if (file.canonicalFile.parentFile == journalDir) file.delete()
        }
    }

    suspend fun exportJson(): String = withContext(Dispatchers.IO) {
        val rows = dao.allOnce()
        val names = strategyDao.allOnce().map { it.name }
        val tradesArray = JSONArray()
        rows.forEach { trade ->
            val images = JSONArray()
            journalImages(trade).filterNotNull().take(6).forEach { image ->
                val src = compressedDataUrl(image.src) ?: image.src
                val item = JSONObject().put("src", src).put("cap", image.caption)
                image.slot?.let { item.put("slot", it) }
                images.put(item)
            }
            val strats = journalStrategies(trade)
            tradesArray.put(JSONObject()
                .put("id", trade.externalId.ifBlank { "trade-${trade.id}" })
                .put("pair", trade.pair)
                .put("date", journalTradeDate(trade))
                .put("dir", trade.direction)
                .put("outcome", journalOutcome(trade))
                .put("strategy", strats.joinToString(", "))
                .put("strategies", JSONArray(strats))
                .put("pnl", trade.pnl)
                .put("tags", trade.tags)
                .put("notes", trade.note)
                .put("images", images)
                .put("createdAt", formatJournalCreatedAt(trade.createdAt)))
        }
        val payload = JSONObject()
            .put("version", 2)
            .put("exportedAt", formatJournalCreatedAt(System.currentTimeMillis()))
            .put("strategies", JSONArray(names))
            .put("trades", tradesArray)
            .put("note", "images embedded as compressed data:image/jpeg;base64 — local only")
        payload.toString(2)
    }

    private fun localFileAsDataUrl(src: String): String? {
        val file = File(src)
        if (!file.isFile) return null
        val journalDir = File(getApplication<Application>().filesDir, "journal").canonicalFile
        if (runCatching { file.canonicalFile.parentFile != journalDir }.getOrDefault(true)) return null
        val encoded = Base64.encodeToString(file.readBytes(), Base64.NO_WRAP)
        return "data:image/jpeg;base64,$encoded"
    }

    private fun compressedDataUrl(src: String): String? {
        localFileAsDataUrl(src)?.let { return it }
        val bitmap = decodeJournalImage(src) ?: return null
        return try {
            val output = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.JPEG, 62, output)
            "data:image/jpeg;base64," + Base64.encodeToString(output.toByteArray(), Base64.NO_WRAP)
        } finally {
            bitmap.recycle()
        }
    }

    suspend fun importJson(text: String): JournalImportResult = withContext(Dispatchers.IO) {
        val root = runCatching { JSONObject(text) }.getOrNull()
        val incoming = root?.optJSONArray("trades") ?: runCatching { JSONArray(text) }.getOrNull()
            ?: throw IllegalArgumentException("Backup is missing a trades array")
        val strategyNames = mutableListOf<String>()
        root?.optJSONArray("strategies")?.let { array ->
            for (i in 0 until array.length()) array.optString(i).trim().takeIf(String::isNotBlank)?.let(strategyNames::add)
        }
        var addedStrategies = 0
        val knownNames = strategyDao.allOnce().map { it.name }.toMutableSet()
        suspend fun ensureStrategy(name: String) {
            val clean = name.trim()
            if (clean.isBlank() || !knownNames.add(clean)) return
            strategyDao.upsert(JournalStrategyEntity(
                id = "import-${UUID.randomUUID()}", name = clean, description = "",
                entryRules = "", exitRules = "", createdAt = System.currentTimeMillis() + addedStrategies,
            ))
            addedStrategies++
        }
        strategyNames.forEach { ensureStrategy(it) }
        val existingIds = dao.allOnce().map { it.externalId }.toMutableSet()
        var added = 0
        var skipped = 0
        for (i in 0 until incoming.length()) {
            val obj = runCatching { incoming.getJSONObject(i) }.getOrNull() ?: continue
            val externalId = obj.optString("id").takeIf { it.isNotBlank() && it != "null" } ?: UUID.randomUUID().toString()
            val names = obj.optJSONArray("strategies")?.let { array ->
                (0 until array.length()).map { array.optString(it).trim() }.filter(String::isNotBlank)
            } ?: run {
                val raw = obj.opt("strategy")
                when (raw) {
                    is JSONArray -> (0 until raw.length()).map { raw.optString(it).trim() }.filter(String::isNotBlank)
                    else -> raw?.toString().orEmpty().split(',').map(String::trim).filter(String::isNotBlank)
                }
            }
            names.distinct().forEach { ensureStrategy(it) }
            if (!existingIds.add(externalId)) { skipped++; continue }
            val images = mutableListOf<JournalImageRef?>()
            obj.optJSONArray("images")?.let { array ->
                for (imageIndex in 0 until minOf(array.length(), 6)) {
                    val item = array.optJSONObject(imageIndex)
                    if (item == null) continue
                    var src = item.optString("src")
                    if (src.startsWith("data:image/")) src = runCatching { storeImageDataUrl(src) }.getOrNull() ?: src
                    val slot = item.optInt("slot", imageIndex.takeIf { it < 3 } ?: -1).takeIf { it >= 0 }
                    images += src.takeIf(String::isNotBlank)?.let {
                        JournalImageRef(it, item.optString("cap", item.optString("caption")), slot)
                    }
                }
            }
            if (images.isEmpty()) {
                obj.optString("imagePath").takeIf(String::isNotBlank)?.let { images += JournalImageRef(it) }
            }
            val pair = obj.optString("pair", JOURNAL_PAIRS.first())
            val direction = obj.optString("dir", obj.optString("direction", "Long"))
            val outcome = obj.optString("outcome", obj.optString("result", "BE")).uppercase(Locale.ROOT)
                .let { if (it in setOf("WIN", "LOSS", "BE")) it else "BE" }
            val date = obj.optString("date").takeIf { it.matches(Regex("\\d{4}-\\d{2}-\\d{2}")) }
                ?: SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
            val createdAtRaw = obj.opt("createdAt")
            val createdAt = when (createdAtRaw) {
                is Number -> createdAtRaw.toLong()
                is String -> createdAtRaw.toLongOrNull() ?: parseJournalDate(createdAtRaw, parseJournalDate(date))
                else -> parseJournalDate(date)
            }
            val imageJson = encodeJournalImages(images)
            dao.upsert(TradeEntity(
                pair = pair, direction = direction, strategy = names.distinct().joinToString(", "),
                entry = obj.optString("entry"), exit = obj.optString("exit"),
                pnl = obj.optString("pnl"), result = outcome,
                note = obj.optString("notes", obj.optString("note")),
                imagePath = images.firstOrNull { it != null }?.src?.takeIf(::isOwnedLocalImage),
                createdAt = createdAt, timeframe = obj.optString("timeframe"), risk = obj.optString("risk"),
                entryReason = obj.optString("entryReason"), exitReason = obj.optString("exitReason"),
                emotion = obj.optString("emotion"), mistake = obj.optString("mistake"),
                externalId = externalId, journalDate = date,
                strategiesJson = encodeJournalStrategies(names.distinct()),
                tags = obj.optString("tags"), imagesJson = imageJson,
            ))
            added++
        }
        JournalImportResult(added, skipped, addedStrategies)
    }

    private fun isOwnedLocalImage(src: String): Boolean {
        val journalDir = File(getApplication<Application>().filesDir, "journal").canonicalFile
        return runCatching { File(src).canonicalFile.parentFile == journalDir }.getOrDefault(false)
    }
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

    var tradeSheetOpen by remember { mutableStateOf(false) }
    var editingTrade by remember { mutableStateOf<TradeEntity?>(null) }
    var pendingDeleteTrade by remember { mutableStateOf<TradeEntity?>(null) }
    var pendingDeleteStrategy by remember { mutableStateOf<String?>(null) }
    var clearDialog by remember { mutableStateOf(false) }
    var lightboxSrc by remember { mutableStateOf<String?>(null) }
    var strategyInput by remember { mutableStateOf("") }
    var journalMenuExpanded by remember { mutableStateOf(false) }
    var strategiesExpanded by remember { mutableStateOf(false) }
    var statsExpanded by remember { mutableStateOf(true) }
    val filters by viewModel.filters.collectAsState()
    var shareTrade by remember { mutableStateOf<TradeEntity?>(null) }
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

    val createDocument = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri != null) scope.launch {
            runCatching {
                val json = viewModel.exportJson()
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray(Charsets.UTF_8)) }
                        ?: error("Could not create the export file")
                }
                val images = trades.sumOf { journalImages(it).count { image -> image != null } }
                exportMeta = "${trades.size} trades · $images images"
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

    val allStats = remember(trades) { analyzeJournal(trades) }
    val filteredTrades = remember(trades, filters) {
        trades.asSequence()
            .sortedByDescending(::journalTradeDate)
            .filter { filters.pair.isBlank() || it.pair == filters.pair }
            .filter { filters.outcome.isBlank() || journalOutcome(it) == filters.outcome }
            .filter { filters.strategy.isBlank() || filters.strategy in journalStrategies(it) }
            .filter { query ->
                filters.search.isBlank() || listOf(
                    query.note, query.tags, query.pair, query.strategy,
                    journalStrategies(query).joinToString(" "),
                ).joinToString(" ").contains(filters.search, ignoreCase = true)
            }.toList()
    }
    val filteredStats = remember(filteredTrades) { analyzeJournal(filteredTrades) }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            SectionLabel(rune = "𐰴", text = "Journal")
            Text("Trade dossiers", fontFamily = Dossier.fonts.fraunces, fontSize = 24.sp, color = palette.bone)
        }
        item {
            StrategyBar(
                strategies = strategies,
                expanded = strategiesExpanded,
                onToggle = { strategiesExpanded = !strategiesExpanded },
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
            )
        }
        item {
            DossierCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        MonoLabel("LOCAL JOURNAL", palette.dim)
                        if (exportMeta.isNotBlank()) Text(exportMeta, fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 9.sp, color = palette.dim)
                    }
                    MonoLabel("ON DEVICE", palette.dim)
                    Box {
                        IconButton(onClick = { journalMenuExpanded = true }, modifier = Modifier.size(36.dp)) {
                            Icon(Icons.Filled.MoreVert, "Journal options", tint = palette.muted)
                        }
                        DropdownMenu(expanded = journalMenuExpanded, onDismissRequest = { journalMenuExpanded = false }) {
                            DropdownMenuItem(
                                text = { Text("Export JSON") },
                                onClick = {
                                    journalMenuExpanded = false
                                    createDocument.launch("yildirim-journal.json")
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Import JSON") },
                                onClick = {
                                    journalMenuExpanded = false
                                    openDocument.launch(arrayOf("application/json", "text/*", "*/*"))
                                },
                            )
                        }
                    }
                }
                if (message.isNotBlank()) {
                    Spacer(Modifier.height(5.dp))
                    Text(message, fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 9.5.sp,
                        color = if (message.contains("✓")) palette.up else palette.muted)
                }
            }
        }
        item { MainJournalStats(allStats, trades.size, statsExpanded) { statsExpanded = !statsExpanded } }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
                DossierButton(
                    "Analyze",
                    onClick = onAnalyze,
                    variant = ButtonVariant.GHOST,
                    modifier = Modifier.weight(1f),
                )
                DossierButton("Clear", { clearDialog = true }, variant = ButtonVariant.GHOST, modifier = Modifier.weight(.8f))
                DossierButton("+ Trade", { editingTrade = null; tradeSheetOpen = true },
                    leadingIcon = Icons.Filled.Add, modifier = Modifier.weight(1.15f))
            }
        }
        item {
            JournalFilterBar(
                pair = filters.pair, outcome = filters.outcome, strategy = filters.strategy,
                search = filters.search, strategies = strategies,
                onPair = { viewModel.setFilters(filters.copy(pair = it)) },
                onOutcome = { viewModel.setFilters(filters.copy(outcome = it)) },
                onStrategy = { viewModel.setFilters(filters.copy(strategy = it)) },
                onSearch = { viewModel.setFilters(filters.copy(search = it)) },
            )
        }
        if (filteredTrades.isEmpty()) {
            item { EmptyHint("No dossiers in filter — add a trade or clear filters.") }
        } else {
            items(filteredTrades, key = { it.externalId.ifBlank { "trade-${it.id}" } }) { trade ->
                FadeUp {
                    JournalTradeCard(
                        trade = trade,
                        onDuplicate = { viewModel.duplicateTrade(trade) },
                        onEdit = { editingTrade = trade; tradeSheetOpen = true },
                        onDelete = { pendingDeleteTrade = trade },
                        onViewImage = { lightboxSrc = it },
                        onShare = { shareTrade = trade },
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
                onAddStrategy = viewModel::addStrategy,
                onStoreImage = { viewModel.storeImage(it) },
                onSave = { trade -> viewModel.saveTrade(trade); tradeSheetOpen = false },
            )
        }
    }
    pendingDeleteTrade?.let { trade ->
        AlertDialog(
            onDismissRequest = { pendingDeleteTrade = null },
            title = { Text("Delete dossier?") },
            text = { Text("This trade and its locally stored images will be removed.") },
            confirmButton = { TextButton(onClick = { viewModel.deleteTrade(trade); pendingDeleteTrade = null }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { pendingDeleteTrade = null }) { Text("Cancel") } },
        )
    }
    pendingDeleteStrategy?.let { name ->
        AlertDialog(
            onDismissRequest = { pendingDeleteStrategy = null },
            title = { Text("Remove strategy?") },
            text = { Text("Trades using “$name” keep the strategy name, just like the website.") },
            confirmButton = { TextButton(onClick = { viewModel.deleteStrategy(name); pendingDeleteStrategy = null }) { Text("Remove") } },
            dismissButton = { TextButton(onClick = { pendingDeleteStrategy = null }) { Text("Cancel") } },
        )
    }
    if (clearDialog) {
        AlertDialog(
            onDismissRequest = { clearDialog = false },
            title = { Text("Clear all dossiers?") },
            text = { Text("This removes every local trade and its images. This cannot be undone.") },
            confirmButton = { TextButton(onClick = { viewModel.clearAll(); clearDialog = false }) { Text("Clear all") } },
            dismissButton = { TextButton(onClick = { clearDialog = false }) { Text("Cancel") } },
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
            onStoreImage = viewModel::storeImage,
        )
    }
}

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
    val filters by viewModel.filters.collectAsState()
    var page by remember { mutableStateOf(JournalAnalyzePage.OVERVIEW) }
    var calendarMonth by remember { mutableStateOf(YearMonth.now()) }
    var calendarDay by remember { mutableStateOf<String?>(null) }
    var lightboxSrc by remember { mutableStateOf<String?>(null) }
    var deleteTrade by remember { mutableStateOf<TradeEntity?>(null) }
    val filteredTrades = remember(trades, filters) {
        trades.asSequence().sortedByDescending(::journalTradeDate)
            .filter { filters.pair.isBlank() || it.pair == filters.pair }
            .filter { filters.outcome.isBlank() || journalOutcome(it) == filters.outcome }
            .filter { filters.strategy.isBlank() || filters.strategy in journalStrategies(it) }
            .filter { trade -> filters.search.isBlank() || listOf(
                trade.note, trade.tags, trade.pair, trade.strategy, journalStrategies(trade).joinToString(" "),
            ).joinToString(" ").contains(filters.search, ignoreCase = true) }
            .toList()
    }
    val stats = remember(filteredTrades) { analyzeJournal(filteredTrades) }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                DossierButton("← Journal", onBack, variant = ButtonVariant.GHOST)
                Spacer(Modifier.width(10.dp))
                Column {
                    SectionLabel(rune = "𐰴", text = "Journal / Analysis")
                    Text("Trade analysis", fontFamily = Dossier.fonts.fraunces, fontSize = 23.sp, color = palette.bone)
                }
            }
        }
        item {
            JournalFilterBar(
                pair = filters.pair, outcome = filters.outcome, strategy = filters.strategy,
                search = filters.search, strategies = strategies,
                onPair = { viewModel.setFilters(filters.copy(pair = it)) },
                onOutcome = { viewModel.setFilters(filters.copy(outcome = it)) },
                onStrategy = { viewModel.setFilters(filters.copy(strategy = it)) },
                onSearch = { viewModel.setFilters(filters.copy(search = it)) },
            )
        }
        item { AnalysisNavigation(selected = page, onSelect = { page = it; calendarDay = null }) }
        item {
            when (page) {
                JournalAnalyzePage.OVERVIEW -> OverviewAnalysis(filteredTrades, stats)
                JournalAnalyzePage.STRATEGY -> StrategyAnalysis(filteredTrades, stats)
                JournalAnalyzePage.CALENDAR -> CalendarAnalysis(
                    trades = filteredTrades,
                    month = calendarMonth,
                    selectedDay = calendarDay,
                    onMonth = { calendarMonth = it; calendarDay = null },
                    onDay = { calendarDay = if (calendarDay == it) null else it },
                    onEdit = { viewModel.requestEdit(it.id); onBack() },
                    onDelete = { deleteTrade = it },
                    onDuplicate = viewModel::duplicateTrade,
                    onViewImage = { lightboxSrc = it },
                )
            }
        }
        item { Spacer(Modifier.height(18.dp)) }
    }
    deleteTrade?.let { trade ->
        AlertDialog(
            onDismissRequest = { deleteTrade = null },
            title = { Text("Delete dossier?") },
            text = { Text("This trade and its locally stored images will be removed.") },
            confirmButton = { TextButton(onClick = { viewModel.deleteTrade(trade); deleteTrade = null }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { deleteTrade = null }) { Text("Cancel") } },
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

@Composable
private fun StrategyBar(
    strategies: List<String>, expanded: Boolean, onToggle: () -> Unit,
    value: String, onValue: (String) -> Unit,
    onAdd: () -> Unit, onDelete: (String) -> Unit,
) {
    val palette = Dossier.colors
    DossierCard {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(4.dp)).clickable(onClick = onToggle)
                .padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                MonoLabel("STRATEGIES · ${strategies.size}", palette.red)
                if (!expanded && strategies.isNotEmpty()) {
                    Text(
                        strategies.joinToString(" · "),
                        fontFamily = Dossier.fonts.jetbrainsMono,
                        fontSize = 9.sp,
                        color = palette.dim,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Icon(
                if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                if (expanded) "Collapse strategies" else "Expand strategies",
                tint = palette.muted,
            )
        }
        AnimatedVisibility(visible = expanded) {
            Column {
                Spacer(Modifier.height(8.dp))
                if (strategies.isEmpty()) Text("No strategies — add one below", fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 10.sp, color = palette.dim)
                else Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    strategies.forEach { name ->
                        Row(Modifier.clip(RoundedCornerShape(999.dp)).background(palette.panel2)
                            .border(1.dp, palette.line, RoundedCornerShape(999.dp)).padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Text(name, fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 9.sp, color = palette.bone)
                            IconButton(onClick = { onDelete(name) }, modifier = Modifier.size(24.dp)) {
                                Icon(Icons.Filled.Close, "Remove $name", tint = palette.dim, modifier = Modifier.size(13.dp))
                            }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    DossierTextField(value, onValue, "New strategy", modifier = Modifier.weight(1f), placeholder = "e.g. BOS retest 15m")
                    DossierButton("+ Add", onAdd, variant = ButtonVariant.GHOST)
                }
            }
        }
    }
}

@Composable
private fun MainJournalStats(stats: JournalStats, count: Int, expanded: Boolean, onToggle: () -> Unit) {
    val palette = Dossier.colors
    val wrDen = stats.wins + stats.losses
    val wr = if (wrDen == 0) "—" else "${stats.wins * 100 / wrDen}%"
    val pnlText = if (stats.pnlTrades.isEmpty()) "—" else "${if (stats.net >= 0) "+" else ""}${String.format(Locale.US, "%.2f", stats.net)} USD"
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(5.dp)).clickable(onClick = onToggle).padding(vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                MonoLabel("PERFORMANCE · $count TRADES", palette.dim)
                Text("WR $wr · NET $pnlText", fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 9.sp,
                    color = palette.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Icon(
                if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                if (expanded) "Collapse performance" else "Expand performance",
                tint = palette.muted,
            )
        }
        AnimatedVisibility(visible = expanded) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MainStat("Total trades", count.toString(), Modifier.weight(1f))
                    MainStat("Win rate", wr, Modifier.weight(1f), if (wrDen > 0) palette.up else palette.dim)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MainStat("Wins / Losses / BE", "${stats.wins} / ${stats.losses} / ${stats.breakeven}", Modifier.weight(1f))
                    MainStat("Net (preview)", pnlText, Modifier.weight(1f), if (stats.net >= 0) palette.up else palette.red)
                }
            }
        }
    }
}

@Composable
private fun MainStat(label: String, value: String, modifier: Modifier, color: androidx.compose.ui.graphics.Color = Dossier.colors.bone) {
    val palette = Dossier.colors
    Column(
        modifier.height(86.dp).clip(RoundedCornerShape(5.dp)).background(palette.panel)
            .border(1.dp, palette.line, RoundedCornerShape(5.dp)).padding(10.dp),
    ) {
        Text(
            label.uppercase(Locale.ROOT),
            fontFamily = Dossier.fonts.jetbrainsMono,
            fontSize = 9.sp,
            lineHeight = 11.sp,
            letterSpacing = 1.1.sp,
            color = palette.dim,
            maxLines = 2,
            modifier = Modifier.fillMaxWidth().height(26.dp),
        )
        Spacer(Modifier.weight(1f))
        Text(value, fontFamily = Dossier.fonts.jetbrainsMono, fontWeight = FontWeight.Medium,
            fontSize = if (value.length > 14) 11.sp else 15.sp, color = color, maxLines = 1)
    }
}

@Composable
private fun AnalysisNavigation(selected: JournalAnalyzePage, onSelect: (JournalAnalyzePage) -> Unit) {
    val palette = Dossier.colors
    DossierCard {
        MonoLabel("DEEP DIVE — CHOOSE A VIEW", palette.red)
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            JournalAnalyzePage.entries.forEach { page ->
                DossierButton(page.label, { onSelect(page) },
                    variant = if (selected == page) ButtonVariant.RED else ButtonVariant.GHOST)
            }
        }
    }
}

@Composable
private fun JournalFilterBar(
    pair: String, outcome: String, strategy: String, search: String, strategies: List<String>,
    onPair: (String) -> Unit, onOutcome: (String) -> Unit, onStrategy: (String) -> Unit, onSearch: (String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            MenuSelect("Pair", pair.ifBlank { "All pairs" }, listOf("") + JOURNAL_PAIRS, onPair)
            MenuSelect("Outcome", outcome.ifBlank { "All outcomes" }, listOf("", "WIN", "LOSS", "BE"), onOutcome)
            MenuSelect("Strategy", strategy.ifBlank { "All strategies" }, listOf("") + strategies, onStrategy)
        }
        DossierTextField(search, onSearch, "Search note / tag / strategy", placeholder = "Search dossiers")
    }
}

@Composable
private fun MenuSelect(label: String, selected: String, options: List<String>, onSelect: (String) -> Unit) {
    val palette = Dossier.colors
    var expanded by remember { mutableStateOf(false) }
    Box {
        Row(Modifier.clip(RoundedCornerShape(5.dp)).background(palette.panel).border(1.dp, palette.line, RoundedCornerShape(5.dp))
            .clickable { expanded = true }.padding(horizontal = 10.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
            Column {
                MonoLabel(label.uppercase(), palette.dim)
                Text(selected, fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 10.sp, color = palette.bone, maxLines = 1)
            }
            Spacer(Modifier.width(5.dp))
            Icon(Icons.Filled.SwapHoriz, null, tint = palette.muted, modifier = Modifier.size(15.dp))
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { option ->
                val text = when {
                    option.isBlank() && label == "Pair" -> "All pairs"
                    option.isBlank() && label == "Outcome" -> "All outcomes"
                    option.isBlank() -> "All strategies"
                    else -> option
                }
                DropdownMenuItem(text = { Text(text) }, onClick = { onSelect(option); expanded = false })
            }
        }
    }
}

@Composable
private fun OverviewAnalysis(trades: List<TradeEntity>, stats: JournalStats) {
    val palette = Dossier.colors
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            AnalysisKpi("Profit factor", stats.profitFactor?.let { String.format(Locale.US, "%.2f", it) }
                ?: if (stats.grossProfit > 0) "∞" else "—", Modifier.weight(1f))
            AnalysisKpi("Avg win / loss", "${stats.averageWin?.let { String.format(Locale.US, "%.2f", it) } ?: "—"} / ${stats.averageLoss?.let { String.format(Locale.US, "%.2f", it) } ?: "—"}", Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            AnalysisKpi("Expectancy / trade", stats.expectancy?.let { String.format(Locale.US, "%.2f USD", it) } ?: "—", Modifier.weight(1f))
            AnalysisKpi("Best / worst", "${stats.best?.second?.let { String.format(Locale.US, "%.2f", it) } ?: "—"} / ${stats.worst?.second?.let { String.format(Locale.US, "%.2f", it) } ?: "—"}", Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            AnalysisKpi("Long / short", "${stats.longCount} / ${stats.shortCount}", Modifier.weight(1f), "WR ${stats.longWinRate?.let { "$it%" } ?: "—"} / ${stats.shortWinRate?.let { "$it%" } ?: "—"}")
            AnalysisKpi("Streak", "${stats.currentStreak}", Modifier.weight(1f), "Best ${stats.bestWinStreak}W / worst ${stats.worstLossStreak}L")
        }
        DossierCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    MonoLabel("WIN / LOSS MIX", palette.red)
                    Spacer(Modifier.height(4.dp))
                    Text("${trades.size} trades · BE excluded from win rate", fontFamily = Dossier.fonts.inter, fontSize = 10.sp, color = palette.dim)
                }
            }
            Spacer(Modifier.height(10.dp))
            OutcomeDonut(stats)
        }
        DossierCard {
            MonoLabel("PNL DISTRIBUTION", palette.red)
            Spacer(Modifier.height(4.dp))
            Text("Per trade", fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 9.sp, color = palette.dim)
            Spacer(Modifier.height(8.dp))
            PnlHistogram(stats.pnlTrades.map { it.second })
        }
        DossierCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                MonoLabel("EQUITY CURVE", palette.red)
                Spacer(Modifier.weight(1f))
                MonoLabel("NET ${String.format(Locale.US, "%.2f USD", stats.net)}", palette.muted)
            }
            Spacer(Modifier.height(8.dp))
            EquityCurve(stats.equity)
        }
    }
}

@Composable
private fun AnalysisKpi(title: String, value: String, modifier: Modifier, detail: String = "") {
    val palette = Dossier.colors
    Column(modifier.clip(RoundedCornerShape(5.dp)).background(palette.panel).border(1.dp, palette.line, RoundedCornerShape(5.dp)).padding(10.dp)) {
        MonoLabel(title, palette.dim)
        Spacer(Modifier.height(4.dp))
        Text(value, fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 12.sp, color = palette.bone, maxLines = 1)
        if (detail.isNotBlank()) Text(detail, fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 8.sp, color = palette.dim, maxLines = 2)
    }
}

@Composable
private fun OutcomeDonut(stats: JournalStats) {
    val palette = Dossier.colors
    val total = stats.wins + stats.losses + stats.breakeven
    val decided = stats.wins + stats.losses
    val wr = if (decided == 0) 0 else stats.wins * 100 / decided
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
                Text(if (decided > 0) "$wr%" else "—", fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 18.sp, color = palette.bone)
                MonoLabel("WR · BE EXCL.", palette.dim)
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
                Text(String.format(Locale.US, "%.0f", bins.first + bins.second * index),
                    fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 7.sp, color = palette.dim, maxLines = 1)
            }
        }
    }
}

@Composable
private fun EquityCurve(values: List<Double>) {
    val palette = Dossier.colors
    if (values.size < 2) {
        Box(Modifier.fillMaxWidth().height(120.dp), contentAlignment = Alignment.Center) {
            Text("No PnL yet", fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 10.sp, color = palette.dim)
        }
        return
    }
    Canvas(Modifier.fillMaxWidth().height(150.dp).background(palette.bg)) {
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
        drawLine(palette.lineStrong, androidx.compose.ui.geometry.Offset(pad, zeroY), androidx.compose.ui.geometry.Offset(size.width - pad, zeroY), 1f)
        drawPath(path, if ((values.last() >= values.first())) palette.up else palette.red, style = Stroke(width = 2.2f))
    }
}

@Composable
private fun StrategyAnalysis(trades: List<TradeEntity>, stats: JournalStats) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        JournalBucketTable("BY STRATEGY", stats.strategyBuckets)
        JournalBucketTable("BY PAIR", stats.pairBuckets)
        DossierCard {
            MonoLabel("PNL BY STRATEGY", Dossier.colors.red)
            Spacer(Modifier.height(10.dp))
            HorizontalPnlBars(stats.strategyBuckets)
        }
        DossierCard {
            MonoLabel("WEEKDAY EDGE", Dossier.colors.red)
            Spacer(Modifier.height(12.dp))
            WeekdayBars(stats.weekdayBuckets)
        }
        DossierCard {
            MonoLabel("PNL STREAKS", Dossier.colors.red)
            Spacer(Modifier.height(10.dp))
            StreakSequence(stats.outcomeStreaks)
        }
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
                Text(if (decided == 0) "—" else "${bucket.wins * 100 / decided}%", Modifier.weight(.5f), fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 10.sp, color = palette.muted)
                Text(String.format(Locale.US, "%+.2f", bucket.pnl), Modifier.weight(.8f), fontFamily = Dossier.fonts.jetbrainsMono,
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
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        sorted.forEach { bucket ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(bucket.label.take(15), Modifier.width(92.dp), fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 8.5.sp, color = palette.muted, maxLines = 1)
                Box(Modifier.weight(1f).height(15.dp).background(palette.panel2)) {
                    Box(Modifier.fillMaxWidth((kotlin.math.abs(bucket.pnl) / max).toFloat().coerceIn(.02f, 1f))
                        .height(15.dp).background(if (bucket.pnl >= 0) palette.up else palette.red))
                }
                Text(String.format(Locale.US, "%+.0f", bucket.pnl), Modifier.width(50.dp).padding(start = 5.dp),
                    fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 8.sp, color = palette.bone, maxLines = 1)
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
                Text(if (bucket.count == 0) "—" else String.format(Locale.US, "%+.0f", bucket.pnl),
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
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        streaks.forEach { streak ->
            val color = when (streak.code) { "W" -> palette.up; "L" -> palette.red; else -> palette.bone.copy(alpha = .55f) }
            Box(Modifier.clip(RoundedCornerShape(4.dp)).background(color).padding(horizontal = 9.dp, vertical = 8.dp)) {
                Text("${streak.code}×${streak.count}", fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 10.sp,
                    color = if (streak.code == "B") palette.bg else androidx.compose.ui.graphics.Color.White)
            }
        }
    }
}

@Composable
private fun CalendarAnalysis(
    trades: List<TradeEntity>, month: YearMonth, selectedDay: String?,
    onMonth: (YearMonth) -> Unit, onDay: (String) -> Unit,
    onEdit: (TradeEntity) -> Unit, onDelete: (TradeEntity) -> Unit,
    onDuplicate: (TradeEntity) -> Unit, onViewImage: (String) -> Unit,
) {
    val palette = Dossier.colors
    val dailyStats = remember(trades) { analyzeJournal(trades).daily }
    val displayedTrades = remember(trades, selectedDay) {
        val sorted = trades.sortedByDescending(::journalTradeDate)
        if (selectedDay == null) sorted else sorted.filter { journalTradeDate(it) == selectedDay }
    }
    val equityStats = remember(displayedTrades) { analyzeJournal(displayedTrades) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        DossierCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                MonoLabel("CALENDAR — PNL PER DAY", palette.red, Modifier.weight(1f))
                IconButton(onClick = { onMonth(month.minusMonths(1)) }) { Icon(Icons.Filled.KeyboardArrowLeft, "Previous month", tint = palette.bone) }
                Text(month.atDay(1).format(java.time.format.DateTimeFormatter.ofPattern("MMMM yyyy", Locale.US)),
                    fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 10.sp, color = palette.bone)
                IconButton(onClick = { onMonth(month.plusMonths(1)) }) { Icon(Icons.Filled.KeyboardArrowRight, "Next month", tint = palette.bone) }
                Text("Today", Modifier.clip(RoundedCornerShape(4.dp)).clickable { onMonth(YearMonth.now()) }.padding(5.dp),
                    fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 8.sp, color = palette.muted)
            }
            if (selectedDay != null) {
                Text("Filtering: $selectedDay · tap the day again to clear", Modifier.clickable { onDay(selectedDay) },
                    fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 9.sp, color = palette.muted)
            }
            Spacer(Modifier.height(8.dp))
            CalendarGrid(month, dailyStats, selectedDay, onDay)
            Spacer(Modifier.height(6.dp))
            Text("Tap a day with trades to filter the dossiers below.", fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 8.5.sp, color = palette.dim)
        }
        DossierCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                MonoLabel("EQUITY CURVE", palette.red)
                Spacer(Modifier.weight(1f))
                MonoLabel("NET ${String.format(Locale.US, "%.2f USD", equityStats.net)}", palette.muted)
            }
            Spacer(Modifier.height(8.dp))
            EquityCurve(equityStats.equity)
        }
        Text(if (selectedDay == null) "${displayedTrades.size} dossiers in filter" else "${displayedTrades.size} dossiers · $selectedDay",
            fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 10.sp, color = palette.dim)
        if (displayedTrades.isEmpty()) EmptyHint("${if (selectedDay != null) "No dossiers for $selectedDay" else "No dossiers in filter"}")
        else displayedTrades.forEach { trade ->
            JournalTradeCard(trade, onDuplicate = { onDuplicate(trade) }, onEdit = { onEdit(trade) },
                onDelete = { onDelete(trade) }, onViewImage = onViewImage, showActions = false)
        }
    }
}

@Composable
private fun CalendarGrid(
    month: YearMonth, daily: Map<String, JournalDay>, selectedDay: String?, onDay: (String) -> Unit,
) {
    val palette = Dossier.colors
    val names = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
    Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        names.forEach { name -> Text(name, Modifier.weight(1f), fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 7.5.sp,
            color = palette.dim, textAlign = TextAlign.Center) }
    }
    val offset = (month.atDay(1).dayOfWeek.value - 1).coerceIn(0, 6)
    val cells = buildList<Pair<Int?, JournalDay?>> {
        repeat(offset) { add(null to null) }
        for (day in 1..month.lengthOfMonth()) {
            val key = month.atDay(day).toString()
            add(day to daily[key])
        }
    }
    val padded = cells + List(((7 - cells.size % 7) % 7)) { null to null }
    padded.chunked(7).forEach { week ->
        Spacer(Modifier.height(3.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            week.forEach { (day, data) ->
                if (day == null) Box(Modifier.weight(1f).height(54.dp))
                else {
                    val key = month.atDay(day).toString()
                    val chosen = selectedDay == key
                    val hasTrades = data != null
                    val bg = when {
                        chosen -> palette.panel2
                        data != null && data.pnl > 0 -> palette.up.copy(alpha = .12f)
                        data != null && data.pnl < 0 -> palette.red.copy(alpha = .12f)
                        else -> palette.bg
                    }
                    Column(Modifier.weight(1f).height(54.dp).clip(RoundedCornerShape(3.dp))
                        .background(bg).border(1.dp, if (chosen) palette.bone else palette.line, RoundedCornerShape(3.dp))
                        .clickable(enabled = hasTrades) { onDay(key) }.padding(3.dp),
                        verticalArrangement = Arrangement.SpaceBetween) {
                        Text(day.toString(), fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 8.sp, color = palette.muted)
                        if (data != null) {
                            Text(String.format(Locale.US, "%+.0f", data.pnl), fontFamily = Dossier.fonts.jetbrainsMono,
                                fontSize = 7.sp, color = if (data.pnl >= 0) palette.up else palette.red, maxLines = 1)
                            Text("${data.count} tr", fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 7.sp, color = palette.dim)
                        } else Text("—", fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 7.sp, color = palette.dim)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun JournalTradeForm(
    initial: TradeEntity?, strategies: List<String>,
    onAddStrategy: (String) -> Unit,
    onStoreImage: suspend (Uri) -> String?,
    onSave: (TradeEntity) -> Unit,
) {
    val palette = Dossier.colors
    val initialImages = remember(initial?.id) { journalImageSlots(initial ?: emptyTrade()) }
    val overflowImages = remember(initial?.id) { initialImages.drop(3) }
    var pair by remember(initial?.id) { mutableStateOf(initial?.pair ?: JOURNAL_PAIRS.first()) }
    var tradeDate by remember(initial?.id) { mutableStateOf(initial?.let(::journalTradeDate) ?: SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())) }
    var direction by remember(initial?.id) { mutableStateOf(initial?.direction ?: "Long") }
    var outcome by remember(initial?.id) { mutableStateOf(initial?.let(::journalOutcome) ?: "WIN") }
    var selectedStrategies by remember(initial?.id) { mutableStateOf(initial?.let(::journalStrategies)?.toSet() ?: strategies.firstOrNull()?.let(::setOf).orEmpty()) }
    var pnl by remember(initial?.id) { mutableStateOf(initial?.pnl.orEmpty()) }
    var tags by remember(initial?.id) { mutableStateOf(initial?.tags.orEmpty()) }
    var notes by remember(initial?.id) { mutableStateOf(initial?.note.orEmpty()) }
    var quickStrategy by remember { mutableStateOf("") }
    var pairExpanded by remember { mutableStateOf(false) }
    var quickStrategyError by remember { mutableStateOf("") }
    val images = remember(initial?.id) { mutableStateListOf<JournalImageRef?>().apply {
        addAll((initialImages.take(3) + List((3 - initialImages.size).coerceAtLeast(0)) { null }))
    } }
    val imageUrls = remember(initial?.id) { mutableStateListOf<String>().apply { addAll(images.map { image -> image?.src?.takeIf { it.startsWith("http://", true) || it.startsWith("https://", true) }.orEmpty() }) } }
    val captions = remember(initial?.id) { mutableStateListOf<String>().apply { addAll(images.map { it?.caption.orEmpty() }) } }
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

    Column(Modifier.fillMaxWidth().heightIn(max = 720.dp).verticalScroll(rememberScrollState())
        .padding(horizontal = 18.dp).padding(bottom = 28.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                MonoLabel(if (initial == null) "NEW TRADE DOSSIER" else "EDIT TRADE DOSSIER", palette.red)
                Text("Images optional · saved locally", fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 9.sp, color = palette.dim)
            }
        }
        Spacer(Modifier.height(12.dp))
        MenuSelect("Pair", pair, JOURNAL_PAIRS, { pair = it })
        Spacer(Modifier.height(10.dp))
        DossierTextField(tradeDate, { tradeDate = it }, "Date", placeholder = "YYYY-MM-DD")
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Long", "Short").forEach { item ->
                ChoiceChip(item, direction == item, { direction = item }, Modifier.weight(1f))
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("WIN", "LOSS", "BE").forEach { item ->
                ChoiceChip(item, outcome == item, { outcome = item }, Modifier.weight(1f),
                    accent = when (item) { "WIN" -> palette.up; "LOSS" -> palette.red; else -> palette.bone })
            }
        }
        Spacer(Modifier.height(12.dp))
        MonoLabel("STRATEGIES · PICK ONE OR MORE", palette.red)
        Spacer(Modifier.height(6.dp))
        if (strategies.isEmpty()) Text("No strategies yet — add one below", fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 9.sp, color = palette.dim)
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            strategies.forEach { name -> ChoiceChip(name, name in selectedStrategies, {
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
        DossierTextField(pnl, { pnl = it }, "PnL (USD)", placeholder = "+42 or -18")
        Spacer(Modifier.height(10.dp))
        DossierTextField(tags, { tags = it }, "Tags", placeholder = "breakout, london, retest")
        Spacer(Modifier.height(10.dp))
        DossierTextField(notes, { notes = it }, "Notes", singleLine = false, minLines = 3, placeholder = "Plan, execution, mistake, lesson… text-only trades need notes")
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            repeat(3) { index ->
                DossierCard(Modifier.width(250.dp)) {
                    MonoLabel(listOf("01 — 1MIN CHART", "02 — 15MIN CHART", "03 — 1H CHART")[index], palette.red)
                    Spacer(Modifier.height(7.dp))
                    val ref = images[index]
                    if (ref?.src?.isNotBlank() == true) JournalImagePreview(ref.src, Modifier.fillMaxWidth().height(140.dp)) { }
                    else Box(Modifier.fillMaxWidth().height(120.dp).background(palette.bg).border(1.dp, palette.line, RoundedCornerShape(4.dp)), contentAlignment = Alignment.Center) {
                        Text("no image", fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 10.sp, color = palette.dim)
                    }
                    Spacer(Modifier.height(7.dp))
                    DossierButton(if (ref?.src?.startsWith("http") == true) "Link attached" else "Choose file…", {
                        activeImageSlot = index
                        pickMedia.launch(androidx.activity.result.PickVisualMediaRequest(
                            androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }, variant = ButtonVariant.GHOST, leadingIcon = Icons.Filled.Image, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(6.dp))
                    DossierTextField(imageUrls[index], { url ->
                        imageUrls[index] = url.trim()
                        images[index] = if (url.trim().startsWith("http://", true) || url.trim().startsWith("https://", true)) JournalImageRef(url.trim(), captions[index], index) else null
                    }, "Or paste image link", placeholder = "https://…")
                    Spacer(Modifier.height(5.dp))
                    DossierTextField(captions[index], { cap ->
                        captions[index] = cap.take(120)
                        images[index]?.let { images[index] = it.copy(caption = cap.take(120)) }
                    }, "Caption · ${captions[index].length}/120", placeholder = "optional")
                    if (ref != null) {
                        Spacer(Modifier.height(5.dp))
                        DossierButton("Clear image", {
                            images[index] = null; imageUrls[index] = ""; captions[index] = ""
                        }, variant = ButtonVariant.GHOST, modifier = Modifier.fillMaxWidth())
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text("Images are local. Backups embed compressed JPEG data so the JSON stays self-contained.",
            fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 8.5.sp, color = palette.dim)
        Spacer(Modifier.height(14.dp))
        DossierButton("Save dossier", {
            val cleanDate = tradeDate.trim()
            val validDate = cleanDate.matches(Regex("\\d{4}-\\d{2}-\\d{2}")) &&
                runCatching { SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { isLenient = false }.parse(cleanDate) }.getOrNull() != null
            when {
                !validDate -> quickStrategyError = "Enter a valid date in YYYY-MM-DD format"
                selectedStrategies.isEmpty() -> quickStrategyError = "Pick at least one strategy — or Quick add one."
                notes.isBlank() && images.none { it?.src?.isNotBlank() == true } -> quickStrategyError = "Add notes or at least one chart — text-only trades need notes."
                else -> {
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
                            pair = pair,
                            direction = direction,
                            strategy = selected.joinToString(", "),
                            pnl = pnl.trim(),
                            result = outcome,
                            note = notes.trim(),
                            imagePath = savedImages.filterNotNull().firstOrNull()?.src?.takeIf { it.startsWith("/") },
                            createdAt = initial?.createdAt ?: System.currentTimeMillis(),
                            externalId = initial?.externalId?.ifBlank { UUID.randomUUID().toString() } ?: UUID.randomUUID().toString(),
                            journalDate = cleanDate,
                            strategiesJson = encodeJournalStrategies(selected),
                            tags = tags.trim(),
                            imagesJson = encodeJournalImages(savedImages),
                        )
                    )
                }
            }
        }, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(12.dp))
    }
}

private fun emptyTrade() = TradeEntity(
    pair = JOURNAL_PAIRS.first(), direction = "Long", strategy = "", entry = "", exit = "",
    pnl = "", result = "BE", note = "", imagePath = null, createdAt = System.currentTimeMillis(),
    externalId = UUID.randomUUID().toString(), journalDate = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()),
)

@Composable
private fun ChoiceChip(label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier,
                       accent: androidx.compose.ui.graphics.Color = Dossier.colors.bone) {
    val palette = Dossier.colors
    Box(modifier.clip(RoundedCornerShape(999.dp)).background(if (selected) accent else palette.panel)
        .border(1.dp, if (selected) accent else palette.line, RoundedCornerShape(999.dp))
        .clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 8.dp), contentAlignment = Alignment.Center) {
        Text(label, fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 9.sp,
            color = if (selected) palette.bg else palette.muted, maxLines = 1)
    }
}

@Composable
private fun JournalTradeCard(
    trade: TradeEntity, onDuplicate: () -> Unit, onEdit: () -> Unit,
    onDelete: () -> Unit, onViewImage: (String) -> Unit, onShare: () -> Unit = {}, showActions: Boolean = true,
) {
    val palette = Dossier.colors
    val outcome = journalOutcome(trade)
    val pnl = journalPnl(trade.pnl)
    val strategies = journalStrategies(trade)
    val images = journalImageSlots(trade).take(3)
    DossierCard(Modifier.fillMaxWidth()) {
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("${trade.externalId.takeLast(5).uppercase(Locale.ROOT)} //", fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 8.sp, color = palette.dim)
            DataPill(trade.pair, palette.bone)
            DataPill(trade.direction, if (trade.direction.equals("Short", true)) palette.red else palette.up)
            DataPill(outcome, when (outcome) { "WIN" -> palette.up; "LOSS" -> palette.red; else -> palette.bone })
        }
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            if (strategies.isEmpty()) DataPill("—", palette.dim) else strategies.forEach { DataPill(it, palette.muted) }
            if (trade.tags.isNotBlank()) trade.tags.split(',').map(String::trim).filter(String::isNotBlank).forEach { DataPill(it, palette.muted) }
            DataPill(pnl?.let { String.format(Locale.US, "%+.2f", it) } ?: "—", when { pnl == null -> palette.dim; pnl > 0 -> palette.up; pnl < 0 -> palette.red; else -> palette.muted })
            DataPill(journalTradeDate(trade), palette.dim)
        }
        Spacer(Modifier.height(10.dp))
        if (images.any { it != null }) {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                repeat(3) { index ->
                    val image = images.getOrNull(index)
                    DossierCard(Modifier.width(220.dp)) {
                        MonoLabel(listOf("01 — 1MIN CHART", "02 — 15MIN CHART", "03 — 1H CHART")[index], palette.dim)
                        Spacer(Modifier.height(6.dp))
                        if (image != null) {
                            JournalImagePreview(image.src, Modifier.fillMaxWidth().height(130.dp)) { onViewImage(image.src) }
                            if (image.caption.isNotBlank()) Text(image.caption, fontFamily = Dossier.fonts.inter, fontSize = 10.sp, color = palette.muted)
                            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                DossierButton("View", { onViewImage(image.src) }, variant = ButtonVariant.GHOST, modifier = Modifier.weight(1f))
                                if (showActions) DossierButton("Replace", onEdit, variant = ButtonVariant.GHOST, modifier = Modifier.weight(1f))
                            }
                        } else Box(Modifier.fillMaxWidth().height(130.dp).background(palette.bg), contentAlignment = Alignment.Center) {
                            Text("No image", fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 9.sp, color = palette.dim)
                        }
                    }
                }
            }
        } else if (showActions) {
            Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(4.dp)).border(1.dp, palette.line, RoundedCornerShape(4.dp)).padding(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Text-only dossier — no charts attached.", fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 9.sp, color = palette.dim, modifier = Modifier.weight(1f))
                    DossierButton("Add images", onEdit, variant = ButtonVariant.GHOST)
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        MonoLabel("NOTES", palette.dim)
        Text(trade.note.ifBlank { "—" }, fontFamily = Dossier.fonts.inter, fontSize = 12.sp, color = palette.muted)
        if (showActions) {
            Spacer(Modifier.height(10.dp))
            DossierButton("Share result", onShare, variant = ButtonVariant.GHOST, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                DossierButton("Duplicate", onDuplicate, variant = ButtonVariant.GHOST, modifier = Modifier.weight(1f))
                DossierButton("Edit", onEdit, variant = ButtonVariant.GHOST, modifier = Modifier.weight(1f))
                DossierButton("Delete", onDelete, variant = ButtonVariant.GHOST, modifier = Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun DataPill(value: String, color: androidx.compose.ui.graphics.Color) {
    val palette = Dossier.colors
    Box(Modifier.clip(RoundedCornerShape(999.dp)).background(palette.panel2).border(1.dp, palette.line, RoundedCornerShape(999.dp)).padding(horizontal = 7.dp, vertical = 4.dp)) {
        Text(value, fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 8.sp, color = color, maxLines = 1)
    }
}

@Composable
private fun JournalImagePreview(src: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val context = LocalContext.current
    val bitmap = remember(src) { mutableStateOf<Bitmap?>(null) }
    var finished by remember(src) { mutableStateOf(false) }
    LaunchedEffect(src, context) {
        bitmap.value = withContext(Dispatchers.IO) { loadCachedJournalImage(context, src) }
        finished = true
    }
    Box(modifier.clip(RoundedCornerShape(4.dp)).background(Dossier.colors.bg).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        bitmap.value?.let { Image(it.asImageBitmap(), null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize()) }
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
private fun ImageLightbox(src: String, onDismiss: () -> Unit, onOpenSource: () -> Unit) {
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
                    Box(
                        Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(palette.panel2)
                            .border(1.dp, palette.lineStrong, RoundedCornerShape(999.dp))
                            .clickable { onDismiss() },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Filled.Close, contentDescription = "Close image", tint = palette.bone)
                    }
                }
                Spacer(Modifier.height(6.dp))
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(6.dp))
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
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).border(1.dp, palette.line, RoundedCornerShape(6.dp)).padding(22.dp), contentAlignment = Alignment.Center) {
        Text(text, fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 10.sp, color = palette.dim, textAlign = TextAlign.Center)
    }
}
