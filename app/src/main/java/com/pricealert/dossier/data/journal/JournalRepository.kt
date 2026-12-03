package com.pricealert.dossier.data.journal

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import com.pricealert.dossier.data.db.JournalFolderDao
import com.pricealert.dossier.data.db.JournalFolderEntity
import com.pricealert.dossier.data.db.JournalStrategyDao
import com.pricealert.dossier.data.db.JournalStrategyEntity
import com.pricealert.dossier.data.db.TradeDao
import com.pricealert.dossier.data.db.TradeEntity
import com.pricealert.dossier.ui.journal.JOURNAL_PAIRS
import com.pricealert.dossier.ui.journal.JournalImageRef
import com.pricealert.dossier.ui.journal.JournalImportResult
import com.pricealert.dossier.ui.journal.JournalStats
import com.pricealert.dossier.ui.journal.analyzeJournal
import com.pricealert.dossier.ui.journal.decodeJournalImage
import com.pricealert.dossier.ui.journal.encodeJournalImages
import com.pricealert.dossier.ui.journal.encodeJournalStrategies
import com.pricealert.dossier.ui.journal.formatJournalCreatedAt
import com.pricealert.dossier.ui.journal.journalImages
import com.pricealert.dossier.ui.journal.journalOutcome
import com.pricealert.dossier.ui.journal.journalPnl
import com.pricealert.dossier.ui.journal.journalStrategies
import com.pricealert.dossier.ui.journal.journalTradeDate
import com.pricealert.dossier.ui.journal.parseJournalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/** Strategies seeded the first time the journal is opened. */
val DEFAULT_JOURNAL_STRATEGIES = listOf("BOS retest 15m", "Breakout", "Range", "Liquidity sweep")

/**
 * Every journal mutation in one place — trades, strategies, their images and the
 * JSON backup format.
 *
 * This is the logic [com.pricealert.dossier.ui.journal.JournalViewModel] used to
 * carry itself. It moved down here unchanged so the on-device journal screen and
 * the Remote Access web dashboard write through the exact same code path: one
 * `trades` table, one image folder, one cleanup rule, one export shape. Nothing
 * in `remote/` re-implements any of it.
 *
 * Storage follows the [com.pricealert.dossier.data.indicators.IndicatorStore]
 * convention: the repository is handed its DAOs and a context, and owns no
 * database of its own.
 */
class JournalRepository(
    private val context: Context,
    private val dao: TradeDao,
    private val strategyDao: JournalStrategyDao,
    private val folderDao: JournalFolderDao,
) {
    fun observeFolders(): Flow<List<JournalFolderEntity>> = folderDao.observeAll()

    suspend fun foldersOnce(): List<JournalFolderEntity> = withContext(Dispatchers.IO) { folderDao.allOnce() }

    /**
     * A new custom journal. The id is opaque; the name is the trader's own.
     * Built-ins (live / backtest) are seeded elsewhere and cannot be created here.
     */
    suspend fun createFolder(name: String): JournalFolderEntity? = withContext(Dispatchers.IO) {
        val clean = name.trim()
        if (clean.isBlank()) return@withContext null
        val folder = JournalFolderEntity(
            id = "custom-${UUID.randomUUID()}",
            name = clean,
            createdAt = System.currentTimeMillis(),
            builtin = 0,
        )
        folderDao.insertIgnore(folder)
        folderDao.byId(folder.id)
    }

    /** Custom journals only. Entries inside a deleted journal move to Live — never vanish. */
    suspend fun deleteFolder(id: String): Boolean = withContext(Dispatchers.IO) {
        val folder = folderDao.byId(id) ?: return@withContext false
        if (folder.builtin != 0) return@withContext false
        dao.rehomeJournal(id, "live")
        folderDao.deleteCustom(id) > 0
    }

    /** Custom journals only — a typo should not cost a journal. */
    suspend fun renameFolder(id: String, name: String): Boolean = withContext(Dispatchers.IO) {
        val folder = folderDao.byId(id) ?: return@withContext false
        val clean = name.trim()
        if (folder.builtin != 0 || clean.isBlank()) return@withContext false
        folderDao.update(folder.copy(name = clean))
        true
    }

    fun observeTrades(): Flow<List<TradeEntity>> = dao.observeAll()

    fun observeStrategies(): Flow<List<JournalStrategyEntity>> = strategyDao.observeAll()

    suspend fun tradesOnce(): List<TradeEntity> = withContext(Dispatchers.IO) { dao.allOnce() }

    suspend fun strategiesOnce(): List<JournalStrategyEntity> =
        withContext(Dispatchers.IO) { strategyDao.allOnce() }

    suspend fun tradeById(id: Long): TradeEntity? = withContext(Dispatchers.IO) { dao.byId(id) }

    /** The performance numbers behind the Analyze pages. */
    suspend fun stats(): JournalStats = withContext(Dispatchers.IO) { analyzeJournal(dao.allOnce()) }

    /**
     * Seeds the bundled strategies once and adopts strategy names that only exist
     * inside older trades, so the picker always lists what the journal uses.
     */
    suspend fun seedDefaults() = withContext(Dispatchers.IO) {
        folderDao.insertIgnore(JournalFolderEntity(id = "live", name = "Live", createdAt = 0L, builtin = 1))
        folderDao.insertIgnore(JournalFolderEntity(id = "backtest", name = "Backtest", createdAt = 0L, builtin = 1))
        var saved = strategyDao.allOnce()
        if (saved.isEmpty()) {
            val start = System.currentTimeMillis()
            DEFAULT_JOURNAL_STRATEGIES.forEachIndexed { index, name ->
                strategyDao.upsert(
                    JournalStrategyEntity(
                        id = "web-strategy-${UUID.randomUUID()}", name = name, description = "",
                        entryRules = "", exitRules = "", createdAt = start + index,
                    )
                )
            }
            saved = strategyDao.allOnce()
        }
        val allTrades = dao.allOnce()
        repairInflatedRMultiplePnl(allTrades)
        val known = saved.map { it.name }.toMutableSet()
        allTrades.flatMap(::journalStrategies).distinct()
            .filter { known.add(it) }
            .forEachIndexed { index, name ->
                strategyDao.upsert(
                    JournalStrategyEntity(
                        id = "legacy-${UUID.randomUUID()}", name = name, description = "",
                        entryRules = "", exitRules = "", createdAt = System.currentTimeMillis() + index,
                    )
                )
            }
    }

    /**
     * Repairs decided position-box captures saved by an earlier build where `rMultiple`
     * was multiplied by 100 (`2R` stored as `+200.00%` instead of `+2.00%`).
     */
    private suspend fun repairInflatedRMultiplePnl(trades: List<TradeEntity>) {
        for (trade in trades) {
            if (!trade.pnl.contains('%')) continue
            val stored = journalPnl(trade.pnl) ?: continue
            if (kotlin.math.abs(stored) < 5.0) continue
            val entry = JournalResolver.priceOf(trade.entry) ?: continue
            val stop = JournalResolver.priceOf(trade.stop) ?: continue
            val exit = JournalResolver.priceOf(trade.exit) ?: continue
            val risk = kotlin.math.abs(entry - stop)
            if (risk <= 0.0) continue
            val isLong = when (trade.direction.trim().lowercase(Locale.US)) {
                "long", "buy" -> true
                "short", "sell" -> false
                else -> stop < entry
            }
            val r = (if (isLong) exit - entry else entry - exit) / risk
            if (!r.isFinite() || kotlin.math.abs(r) < 0.05) continue
            if (kotlin.math.abs(stored - r * 100.0) <= 0.02) {
                dao.update(trade.copy(pnl = String.format(Locale.US, "%+.2f%%", r)))
            }
        }
    }

    suspend fun addStrategy(name: String) = withContext(Dispatchers.IO) {
        val clean = name.trim()
        if (clean.isBlank() || strategyDao.allOnce().any { it.name == clean }) return@withContext
        strategyDao.upsert(
            JournalStrategyEntity(
                id = "web-strategy-${UUID.randomUUID()}", name = clean, description = "",
                entryRules = "", exitRules = "", createdAt = System.currentTimeMillis(),
            )
        )
    }

    suspend fun deleteStrategy(name: String) = withContext(Dispatchers.IO) {
        strategyDao.allOnce().filter { it.name == name }.forEach { strategyDao.delete(it.id) }
    }

    suspend fun saveStrategy(entity: JournalStrategyEntity) = withContext(Dispatchers.IO) {
        strategyDao.upsert(entity)
    }

    /** Stores a picked chart losslessly, with a bounded high-resolution decode. */
    suspend fun storeImage(uri: Uri): String? = withContext(Dispatchers.IO) {
        runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)
                ?.use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
            val bitmap = context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(
                    it, null,
                    journalImageDecodeOptions(bounds.outWidth, bounds.outHeight, JOURNAL_DETAIL_DIMENSION),
                )
            } ?: return@runCatching null
            writeCompressedBitmap(bitmap)
        }.getOrNull()
    }

    /** Stores a `data:image/...;base64,` payload — the shape the web form posts. */
    fun storeImageDataUrl(dataUrl: String): String? {
        val bitmap = decodeJournalImage(dataUrl, maxDimension = JOURNAL_DETAIL_DIMENSION) ?: return null
        return writeCompressedBitmap(bitmap)
    }

    private fun writeCompressedBitmap(source: Bitmap): String {
        // The decoder already enforces the bounded detail size. PNG is lossless:
        // avoid a second resize/JPEG pass that destroys fine chart text and lines.
        val dir = File(context.filesDir, "journal").apply { mkdirs() }
        val target = File(dir, "j_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(8)}.png")
        try {
            target.outputStream().use { check(source.compress(Bitmap.CompressFormat.PNG, 100, it)) { "Could not encode journal image" } }
            return target.absolutePath
        } catch (error: Exception) {
            target.delete()
            throw error
        } finally {
            source.recycle()
        }
    }

    /**
     * Inserts or updates one trade and returns the stored row.
     *
     * `externalId` carries a unique index, so a blank one is filled in here
     * instead of at each call site.
     */
    suspend fun saveTrade(trade: TradeEntity): TradeEntity = withContext(Dispatchers.IO) {
        val withId = trade.copy(
            externalId = trade.externalId.ifBlank { UUID.randomUUID().toString() },
        )
        val previous = if (withId.id == 0L) null else dao.byId(withId.id)
        val rowId = dao.upsert(withId)
        val stored = when {
            withId.id != 0L -> dao.byId(withId.id) ?: withId
            rowId > 0L -> withId.copy(id = rowId)
            else -> dao.byExternalId(withId.externalId) ?: withId
        }
        if (previous != null) {
            val retained = journalImages(stored).mapNotNull { it?.src }.toSet()
            (journalImages(previous).mapNotNull { it?.src } + listOfNotNull(previous.imagePath))
                .distinct().filter { it !in retained }.forEach { cleanupImageIfUnused(it, stored.id) }
        }
        stored
    }

    suspend fun deleteTrade(trade: TradeEntity) = withContext(Dispatchers.IO) {
        dao.delete(trade)
        (journalImages(trade).mapNotNull { it?.src } + listOfNotNull(trade.imagePath))
            .distinct().forEach { cleanupImageIfUnused(it, trade.id) }
    }

    suspend fun deleteTradeById(id: Long): Boolean = withContext(Dispatchers.IO) {
        val trade = dao.byId(id) ?: return@withContext false
        deleteTrade(trade)
        true
    }

    suspend fun duplicateTrade(trade: TradeEntity): TradeEntity = withContext(Dispatchers.IO) {
        val copy = trade.copy(
            id = 0,
            externalId = UUID.randomUUID().toString(),
            journalDate = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()),
            createdAt = System.currentTimeMillis(),
        )
        val rowId = dao.upsert(copy)
        if (rowId > 0L) copy.copy(id = rowId) else copy
    }

    suspend fun clearAll() = withContext(Dispatchers.IO) {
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
            .flatMap { trade ->
                (journalImages(trade).mapNotNull { it?.src } + listOfNotNull(trade.imagePath)).asSequence()
            }
            .any { path -> runCatching { File(path).canonicalFile == canonical }.getOrDefault(false) }
        if (!referenced) deleteLocalImage(src)
    }

    private fun deleteLocalImage(src: String) {
        val file = File(src)
        val journalDir = File(context.filesDir, "journal").canonicalFile
        runCatching {
            if (file.canonicalFile.parentFile == journalDir) file.delete()
        }
    }

    /** `scope` narrows the export to one journal ("live"/"backtest"/a custom id); "all" (or blank) writes every journal. */
    suspend fun exportJson(scope: String = "all"): String = withContext(Dispatchers.IO) {
        val scoped = scope.isBlank() || scope == "all"
        val rows = dao.allOnce().filter { scoped || it.journal == scope }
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
            tradesArray.put(
                JSONObject()
                    .put("id", trade.externalId.ifBlank { "trade-${trade.id}" })
                    .put("journal", trade.journal)
                    .put("pair", trade.pair)
                    .put("date", journalTradeDate(trade))
                    .put("dir", trade.direction)
                    .put("outcome", journalOutcome(trade))
                    .put("strategy", strats.joinToString(", "))
                    .put("strategies", JSONArray(strats))
                    .put("entry", trade.entry)
                    .put("exit", trade.exit)
                    // The plan's target, distinct from the fill above. Without it
                    // a backup/restore cycle would silently drop the only number
                    // an open entry is aiming at.
                    .put("target", trade.target)
                    // Every position box of a multi-position entry. Without them
                    // a restore turns a partly closed group back into a blank
                    // open row and the stops it had already booked are gone.
                    .put("boxes", journalPositionBoxesArray(journalPositionBoxes(trade.positionBoxesJson)))
                    .put("pnl", trade.pnl)
                    .put("tags", trade.tags)
                    .put("notes", trade.note)
                    .put("timeframe", trade.timeframe)
                    .put("risk", trade.risk)
                    .put("entryReason", trade.entryReason)
                    .put("exitReason", trade.exitReason)
                    .put("emotion", trade.emotion)
                    .put("mistake", trade.mistake)
                    .put("images", images)
                    .put("createdAt", formatJournalCreatedAt(trade.createdAt))
            )
        }
        val journalArray = JSONArray()
        folderDao.allOnce().forEach { folder ->
            journalArray.put(JSONObject()
                .put("id", folder.id)
                .put("name", folder.name)
                .put("builtin", if (folder.builtin == 1) 1 else 0))
        }
        val payload = JSONObject()
            .put("version", 2)
            .put("exportedAt", formatJournalCreatedAt(System.currentTimeMillis()))
            .put("strategies", JSONArray(names))
            .put("journals", journalArray)
            .put("trades", tradesArray)
            .put("note", "images embedded as data:image/png or data:image/jpeg;base64 — local only")
        payload.toString(2)
    }

    private fun localFileAsDataUrl(src: String): String? {
        val file = File(src)
        if (!file.isFile) return null
        val journalDir = File(context.filesDir, "journal").canonicalFile
        if (runCatching { file.canonicalFile.parentFile != journalDir }.getOrDefault(true)) return null
        val encoded = Base64.encodeToString(file.readBytes(), Base64.NO_WRAP)
        val mime = if (file.extension.equals("png", true)) "image/png" else "image/jpeg"
        return "data:$mime;base64,$encoded"
    }

    private fun compressedDataUrl(src: String): String? {
        localFileAsDataUrl(src)?.let { return it }
        val bitmap = decodeJournalImage(src, maxDimension = JOURNAL_DETAIL_DIMENSION) ?: return null
        return try {
            val output = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)
            "data:image/png;base64," + Base64.encodeToString(output.toByteArray(), Base64.NO_WRAP)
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
            for (i in 0 until array.length()) {
                array.optString(i).trim().takeIf(String::isNotBlank)?.let(strategyNames::add)
            }
        }
        var addedStrategies = 0
        val knownNames = strategyDao.allOnce().map { it.name }.toMutableSet()
        suspend fun ensureStrategy(name: String) {
            val clean = name.trim()
            if (clean.isBlank() || !knownNames.add(clean)) return
            strategyDao.upsert(
                JournalStrategyEntity(
                    id = "import-${UUID.randomUUID()}", name = clean, description = "",
                    entryRules = "", exitRules = "", createdAt = System.currentTimeMillis() + addedStrategies,
                )
            )
            addedStrategies++
        }
        strategyNames.forEach { ensureStrategy(it) }
        // Recreate any journal the backup references so imported trades land in it,
        // not invisibly in a folder that does not exist on this device.
        root?.optJSONArray("journals")?.let { array ->
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                if (item.optInt("builtin", 0) == 1) continue
                val id = item.optString("id")
                val name = item.optString("name")
                if (id.isBlank() || name.isBlank()) continue
                folderDao.insertIgnore(JournalFolderEntity(id = id, name = name.take(60),
                    createdAt = System.currentTimeMillis() + i, builtin = 0))
            }
        }
        val knownJournalIds = folderDao.allOnce().map { it.id }.toSet()
        val existingIds = dao.allOnce().map { it.externalId }.toMutableSet()
        var added = 0
        var skipped = 0
        for (i in 0 until incoming.length()) {
            val obj = runCatching { incoming.getJSONObject(i) }.getOrNull() ?: continue
            val externalId = obj.optString("id").takeIf { it.isNotBlank() && it != "null" }
                ?: UUID.randomUUID().toString()
            val names = obj.optJSONArray("strategies")?.let { array ->
                (0 until array.length()).map { array.optString(it).trim() }.filter(String::isNotBlank)
            } ?: run {
                val raw = obj.opt("strategy")
                when (raw) {
                    is JSONArray -> (0 until raw.length()).map { raw.optString(it).trim() }
                        .filter(String::isNotBlank)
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
                    if (src.startsWith("data:image/")) {
                        src = runCatching { storeImageDataUrl(src) }.getOrNull() ?: src
                    }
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
            // Keep an unfinished entry unfinished on import. An imported backup
            // that says `open` / `analysis` (or says nothing at all) must not be
            // filed as a breakeven close just because `BE` is the safest-looking
            // default — that is what made a restore invent flat trades.
            val outcome = obj.optString("outcome", obj.optString("result", "OPEN")).uppercase(Locale.ROOT)
                .let { raw ->
                    when (raw) {
                        "WIN", "LOSS", "BE" -> raw
                        "BREAKEVEN", "BREAK EVEN", "EVEN" -> "BE"
                        "ANALYSIS", "IDEA", "PLAN" -> "ANALYSIS"
                        else -> "OPEN"
                    }
                }
            val date = obj.optString("date").takeIf { it.matches(Regex("\\d{4}-\\d{2}-\\d{2}")) }
                ?: SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
            val createdAtRaw = obj.opt("createdAt")
            val createdAt = when (createdAtRaw) {
                is Number -> createdAtRaw.toLong()
                is String -> createdAtRaw.toLongOrNull() ?: parseJournalDate(createdAtRaw, parseJournalDate(date))
                else -> parseJournalDate(date)
            }
            val imageJson = encodeJournalImages(images)
            dao.upsert(
                TradeEntity(
                    journal = obj.optString("journal").let { it.takeIf(knownJournalIds::contains) ?: "live" },
                    pair = pair, direction = direction, strategy = names.distinct().joinToString(", "),
                    entry = obj.optString("entry"), exit = obj.optString("exit"), target = obj.optString("target"),
                    pnl = obj.optString("pnl"), result = outcome,
                    note = obj.optString("notes", obj.optString("note")),
                    imagePath = images.firstOrNull { it != null }?.src?.takeIf(::isOwnedLocalImage),
                    createdAt = createdAt, timeframe = obj.optString("timeframe"), risk = obj.optString("risk"),
                    entryReason = obj.optString("entryReason"), exitReason = obj.optString("exitReason"),
                    emotion = obj.optString("emotion"), mistake = obj.optString("mistake"),
                    externalId = externalId, journalDate = date,
                    strategiesJson = encodeJournalStrategies(names.distinct()),
                    tags = obj.optString("tags"), imagesJson = imageJson,
                    // The boxes only matter while the entry is still open: a
                    // decided row is the trader's record and is never settled.
                    positionBoxesJson = if (outcome == "OPEN") {
                        obj.optJSONArray("boxes")
                            ?.let { encodeJournalPositionBoxes(journalPositionBoxes(it)) } ?: "[]"
                    } else "[]",
                )
            )
            added++
        }
        JournalImportResult(added, skipped, addedStrategies)
    }

    private fun isOwnedLocalImage(src: String): Boolean {
        val journalDir = File(context.filesDir, "journal").canonicalFile
        return runCatching { File(src).canonicalFile.parentFile == journalDir }.getOrDefault(false)
    }

    /** Absolute path of the folder that owns every journal image. */
    fun imageDir(): File = File(context.filesDir, "journal")
}
