package com.pricealert.dossier.data.indicators

import android.content.Context
import com.pricealert.dossier.data.db.ChartIndicatorDao
import com.pricealert.dossier.data.db.ChartIndicatorEntity
import com.pricealert.dossier.data.db.IndicatorScriptDao
import com.pricealert.dossier.data.db.IndicatorScriptEntity
import com.pricealert.dossier.pine.PineEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID

/**
 * Library + per-chart attachment storage for the Pine platform.
 *
 * Two independent tables by design (see `IndicatorEntities.kt`):
 *  - removing an indicator from a chart only deletes the attachment;
 *  - deleting a library script keeps the attachments alive with their snapshot.
 */
class IndicatorStore(
    private val context: Context,
    private val scriptDao: IndicatorScriptDao,
    private val attachDao: ChartIndicatorDao,
) {

    private val scopeMutex = Mutex()

    fun observeLibrary(): Flow<List<IndicatorScriptEntity>> = scriptDao.observeAll().map(OrderBlockCompatibility::library)

    fun observeChart(symbol: String, interval: String, paneIndex: Int = 0): Flow<List<ChartIndicatorEntity>> =
        attachDao.observeFor(symbol, paneScope(paneIndex)).map(::presentChart)

    suspend fun libraryOnce(): List<IndicatorScriptEntity> = OrderBlockCompatibility.library(scriptDao.allOnce())

    suspend fun chartOnce(symbol: String, interval: String, paneIndex: Int = 0): List<ChartIndicatorEntity> =
        prepareScope(symbol, interval, paneIndex).let { presentChart(attachDao.listFor(symbol, paneScope(paneIndex))) }

    /** Original snapshots stay intact; known original v5 executes the repaired v5 copy. */
    private val repairedOrderBlock: String by lazy {
        context.assets.open("pine/smc_order_blocks_v5_confirmed.pine").bufferedReader().use { it.readText() }
    }
    fun executionCode(code: String): String = if (OrderBlockCompatibility.isOriginal(code)) repairedOrderBlock else code

    fun executionNotices(original: String, executed: String, interval: String, bars: Int, orderBlocks: Int): List<String> {
        if (executed != repairedOrderBlock) return emptyList()
        val notices = mutableListOf<String>()
        if (bars < 30) notices.add("Order Blocks: insufficient candles; load more history.")
        else if (orderBlocks == 0) notices.add("Order Blocks: no valid blocks; increase Max Legs or candle count, or review filters.")
        if (original != executed) notices.add("Saved v5 source preserved; its corrected v5 execution copy is used.")
        return notices
    }

    fun executionSettings(code: String, settings: Map<String, String>): Map<String, String> =
        OrderBlockCompatibility.settings(code, settings)

    private fun projectSettings(item: ChartIndicatorEntity): ChartIndicatorEntity {
        val values = IndicatorSettings.decode(item.settingsJson)
        val mapped = executionSettings(item.code, values)
        return if (mapped == values) item else item.copy(settingsJson = IndicatorSettings.encode(mapped))
    }

    private fun isManagedOrderBlock(code: String): Boolean =
        OrderBlockCompatibility.isOriginal(code) || code == repairedOrderBlock

    /** Keep snapshots in Room, but present only one of the known duplicate versions. */
    private fun presentChart(items: List<ChartIndicatorEntity>): List<ChartIndicatorEntity> {
        val prefs = context.getSharedPreferences("indicator_order_block_display", Context.MODE_PRIVATE)
        val active = items.filterNot { prefs.getBoolean("hidden:${it.id}", false) }
        val candidates = active.filter { isManagedOrderBlock(it.code) }
        val chosen = candidates.firstOrNull { prefs.getBoolean("primary:${it.id}", false) }
            ?: candidates.firstOrNull { it.visible } ?: candidates.firstOrNull()
        if (chosen != null && !prefs.getBoolean("primary:${chosen.id}", false)) {
            check(prefs.edit().putBoolean("primary:${chosen.id}", true).commit()) { "Could not save order block selection" }
        }
        return active.filter { !isManagedOrderBlock(it.code) || it.id == chosen?.id }.map(::projectSettings)
    }

    /**
     * Ships the bundled samples. Idempotent per asset id, so a new sample apppears
     * after an update without ever overwriting a script the user edited.
     */
    suspend fun seedBuiltIns() = withContext(Dispatchers.IO) {
        // The user keeps their saved v5 script. Retire only the shipped v6
        // library entry; custom scripts and existing chart snapshots are untouched.
        scriptDao.byId(RETIRED_OB_ID)?.takeIf { it.builtIn }?.let { scriptDao.delete(it.id) }
        val now = System.currentTimeMillis()
        val files = runCatching { context.assets.list("pine")?.toList() ?: emptyList() }
            .getOrDefault(emptyList())
            .filter { (it.endsWith(".pine") || it.endsWith(".txt")) && it != "ict_order_block.pine" }
            .sorted()
        files.forEachIndexed { index, file ->
            val code = runCatching {
                context.assets.open("pine/$file").bufferedReader().use { it.readText() }
            }.getOrNull() ?: return@forEachIndexed
            val name = code.lineSequence()
                .firstOrNull { it.contains("indicator(") }
                ?.substringAfter("indicator(")
                ?.substringAfter('"', "")
                ?.substringBefore('"')
                ?.takeIf { it.isNotBlank() }
                ?: file.removeSuffix(".pine").replace('_', ' ')
            val id = "builtin-${file.removeSuffix(".pine")}"
            val existing = scriptDao.byId(id)
            // Bundled code is authoritative: an app update replaces a stale bundled
            // snapshot (the retired OB-PD adaptation) instead of leaving it installed
            // forever. User-created copies are never touched.
            if (existing != null && (!existing.builtIn || existing.code == code)) return@forEachIndexed
            val entity = IndicatorScriptEntity(
                id = id,
                name = name,
                code = code,
                version = PineEngine.detectVersion(code),
                builtIn = true,
                createdAt = existing?.createdAt ?: (now + index),
                updatedAt = now + index,
            )
            scriptDao.upsert(entity)
            if (existing != null && existing.code != code) {
                attachDao.allOnce()
                    .filter { it.scriptId == id && it.code == existing.code }
                    .forEach { attachDao.update(it.copy(code = code, title = name)) }
            }
        }
    }

    /**
     * Move each symbol to a shared timeframe-independent scope. The old rows are
     * retained as a backup. The migration is idempotent even if interrupted before
     * the preference is committed, and keeps distinct code/settings snapshots.
     */
    suspend fun prepareScope(symbol: String, interval: String, paneIndex: Int = 0) {
        if (symbol.isBlank()) return
        val scope = paneScope(paneIndex)
        scopeMutex.withLock {
            val prefs = context.getSharedPreferences("indicator_scopes", Context.MODE_PRIVATE)
            if (!prefs.getBoolean(symbol, false)) {
                val all = attachDao.allOnce().filter { it.symbol == symbol }
                val shared = all.filter { it.interval == SHARED_INTERVAL }
                // Pane scopes are not old timeframe snapshots and must never be
                // merged back into the original shared list on a later migration.
                val legacy = all.filter { it.interval != SHARED_INTERVAL && !it.interval.startsWith(PANE_PREFIX) }
                val copies = scopeCopiesNeeded(legacy, shared, interval)
                var order = shared.maxOfOrNull { it.sortOrder } ?: 0
                copies.forEach { item ->
                    attachDao.upsert(item.copy(id = UUID.randomUUID().toString(), interval = SHARED_INTERVAL, sortOrder = ++order))
                }
                check(prefs.edit().putBoolean(symbol, true).commit()) { "Could not save indicator scope" }
            }
            if (paneIndex == 0) return@withLock
            val paneKey = "pane:$paneIndex:$symbol"
            if (prefs.getBoolean(paneKey, false)) return@withLock
            // Initialise a pane once from the existing primary chart, preserving
            // old setups. New attachment IDs make later edits/removals independent.
            // Match before copying so a crash before the flag cannot duplicate rows.
            val source = presentChart(attachDao.listFor(symbol, SHARED_INTERVAL))
            val existing = attachDao.listFor(symbol, scope)
            val copies = scopeCopiesNeeded(source, existing, SHARED_INTERVAL)
            var order = existing.maxOfOrNull { it.sortOrder } ?: 0
            copies.forEach { item ->
                attachDao.upsert(item.copy(id = UUID.randomUUID().toString(), interval = scope, sortOrder = ++order))
            }
            check(prefs.edit().putBoolean(paneKey, true).commit()) { "Could not save indicator pane scope" }
        }
    }

    suspend fun saveScript(name: String, code: String, id: String? = null): IndicatorScriptEntity {
        val now = System.currentTimeMillis()
        val existing = id?.let { scriptDao.byId(it) }
        // Editing a bundled sample creates a copy instead of overwriting the original.
        val editable = existing?.takeIf { !it.builtIn }
        val entity = IndicatorScriptEntity(
            id = editable?.id ?: UUID.randomUUID().toString(),
            name = name.ifBlank { "Untitled indicator" },
            code = code,
            version = PineEngine.detectVersion(code),
            builtIn = false,
            createdAt = editable?.createdAt ?: now,
            updatedAt = now,
        )
        scriptDao.upsert(entity)
        return entity
    }

    suspend fun deleteScript(id: String) {
        // Attachments keep their own code snapshot, so they survive this.
        scriptDao.delete(id)
    }

    suspend fun renameScript(id: String, name: String) {
        val existing = scriptDao.byId(id) ?: return
        scriptDao.update(existing.copy(name = name, updatedAt = System.currentTimeMillis()))
    }

    suspend fun attach(
        script: IndicatorScriptEntity,
        symbol: String,
        interval: String,
        settings: Map<String, String> = emptyMap(),
        paneIndex: Int = 0,
    ): ChartIndicatorEntity = attachCode(
        code = script.code,
        title = script.name,
        scriptId = script.id,
        symbol = symbol,
        interval = interval,
        settings = settings,
        paneIndex = paneIndex,
    )

    suspend fun attachCode(
        code: String,
        title: String,
        scriptId: String?,
        symbol: String,
        interval: String,
        settings: Map<String, String> = emptyMap(),
        paneIndex: Int = 0,
    ): ChartIndicatorEntity {
        val scope = paneScope(paneIndex)
        prepareScope(symbol, interval, paneIndex)
        val existing = attachDao.listFor(symbol, scope)
        if (isManagedOrderBlock(code)) {
            presentChart(existing).firstOrNull { isManagedOrderBlock(it.code) }?.let { return it }
        }
        val entity = ChartIndicatorEntity(
            id = UUID.randomUUID().toString(),
            scriptId = scriptId,
            symbol = symbol,
            interval = scope,
            title = title,
            code = code,
            settingsJson = IndicatorSettings.encode(settings),
            visible = true,
            overlay = true,
            sortOrder = (existing.maxOfOrNull { it.sortOrder } ?: 0) + 1,
            createdAt = System.currentTimeMillis(),
        )
        attachDao.upsert(entity)
        return entity
    }

    suspend fun detach(id: String) {
        val selected = attachDao.byId(id)
        if (selected != null && (selected.interval == SHARED_INTERVAL || selected.interval.startsWith(PANE_PREFIX)) && isManagedOrderBlock(selected.code)) {
            // When the user removes the single presented indicator, prevent its
            // hidden duplicates reappearing. Keep those snapshots as backups.
            val others = attachDao.listFor(selected.symbol, selected.interval).filter { it.id != id && isManagedOrderBlock(it.code) }
            if (others.isNotEmpty()) {
                val prefs = context.getSharedPreferences("indicator_order_block_display", Context.MODE_PRIVATE)
                val edit = prefs.edit()
                others.forEach { edit.putBoolean("hidden:${it.id}", true) }
                check(edit.commit()) { "Could not save order block removal" }
            }
        }
        attachDao.delete(id)
    }

    suspend fun setVisible(item: ChartIndicatorEntity, visible: Boolean) {
        val stored = attachDao.byId(item.id) ?: return
        attachDao.update(stored.copy(visible = visible))
    }

    suspend fun updateSettings(item: ChartIndicatorEntity, settings: Map<String, String>) {
        val stored = attachDao.byId(item.id) ?: return
        attachDao.update(stored.copy(settingsJson = IndicatorSettings.encode(settings)))
    }

    suspend fun updateAttachmentCodeById(id: String, code: String) {
        val item = attachDao.byId(id) ?: return
        attachDao.update(item.copy(code = code, title = titleOf(code, item.title)))
    }

    companion object {
        private const val SHARED_INTERVAL = "*"
        private const val PANE_PREFIX = "*pane:"
        fun paneScope(paneIndex: Int): String {
            require(paneIndex in 0..8) { "Invalid chart pane" }
            return if (paneIndex == 0) SHARED_INTERVAL else "$PANE_PREFIX$paneIndex"
        }
        fun paneIndexForScope(scope: String): Int =
            scope.removePrefix(PANE_PREFIX).toIntOrNull()?.takeIf { scope.startsWith(PANE_PREFIX) && it in 1..8 } ?: 0
        private const val RETIRED_OB_ID = "builtin-ict_order_block"
    }

    private fun titleOf(code: String, fallback: String): String {
        val name = code.lineSequence()
            .firstOrNull { it.contains("indicator(") }
            ?.substringAfter("indicator(")
            ?.substringAfter('"', "")
            ?.substringBefore('"')
            ?.takeIf { it.isNotBlank() }
        return name ?: fallback
    }

    suspend fun updateAttachmentCode(item: ChartIndicatorEntity, code: String) {
        val stored = attachDao.byId(item.id) ?: return
        attachDao.update(stored.copy(code = code, title = item.title))
    }

    suspend fun updateOverlay(item: ChartIndicatorEntity, overlay: Boolean) {
        val stored = attachDao.byId(item.id) ?: return
        attachDao.update(stored.copy(overlay = overlay))
    }

    /** Everything attached to a symbol, regardless of timeframe (used by alerts-free tools). */
    suspend fun allAttachments(): List<ChartIndicatorEntity> = attachDao.allOnce()
}

/**
 * Minimal JSON object codec for `Map<String, String>` settings — the app has no
 * serialization dependency and this never sees untrusted nesting.
 */
object IndicatorSettings {

    fun encode(values: Map<String, String>): String {
        if (values.isEmpty()) return "{}"
        return values.entries.joinToString(prefix = "{", postfix = "}", separator = ",") { (k, v) ->
            "\"${escape(k)}\":\"${escape(v)}\""
        }
    }

    fun decode(json: String): Map<String, String> {
        val result = linkedMapOf<String, String>()
        var i = 0
        while (i < json.length) {
            if (json[i] != '"') { i++; continue }
            val key = StringBuilder()
            i++
            while (i < json.length && json[i] != '"') {
                if (json[i] == '\\' && i + 1 < json.length) {
                    key.append(unescape(json[i + 1]))
                    i += 2
                    continue
                }
                key.append(json[i]); i++
            }
            i++
            while (i < json.length && (json[i] == ' ' || json[i] == ':' || json[i] == ',')) i++
            if (i >= json.length || json[i] != '"') {
                if (i < json.length && json[i] == '{') { i++; continue }
                break
            }
            val value = StringBuilder()
            i++
            while (i < json.length && json[i] != '"') {
                if (json[i] == '\\' && i + 1 < json.length) {
                    value.append(unescape(json[i + 1]))
                    i += 2
                    continue
                }
                value.append(json[i]); i++
            }
            i++
            result[key.toString()] = value.toString()
        }
        return result
    }

    private fun unescape(c: Char): Char = when (c) {
        'n' -> '\n'
        't' -> '\t'
        else -> c
    }

    private fun escape(text: String): String = text
        .replace("\\", "\\\\")
        .replace("\"", "\\\"")
        .replace("\n", "\\n")
        .replace("\r", "")
}
