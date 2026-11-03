package com.pricealert.dossier.data.indicators

import android.content.Context
import com.pricealert.dossier.data.db.ChartIndicatorDao
import com.pricealert.dossier.data.db.ChartIndicatorEntity
import com.pricealert.dossier.data.db.IndicatorScriptDao
import com.pricealert.dossier.data.db.IndicatorScriptEntity
import com.pricealert.dossier.pine.PineEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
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

    fun observeLibrary(): Flow<List<IndicatorScriptEntity>> = scriptDao.observeAll()

    fun observeChart(symbol: String, interval: String): Flow<List<ChartIndicatorEntity>> =
        attachDao.observeFor(symbol, interval)

    suspend fun libraryOnce(): List<IndicatorScriptEntity> = scriptDao.allOnce()

    suspend fun chartOnce(symbol: String, interval: String): List<ChartIndicatorEntity> =
        attachDao.listFor(symbol, interval)

    /**
     * Ships the bundled samples. Idempotent per asset id, so a new sample apppears
     * after an update without ever overwriting a script the user edited.
     */
    suspend fun seedBuiltIns() = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val files = runCatching { context.assets.list("pine")?.toList() ?: emptyList() }
            .getOrDefault(emptyList())
            .filter { it.endsWith(".pine") || it.endsWith(".txt") }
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
     * Puts the bundled ICT Order Block study on the chart the first time the app
     * runs. A preference flag makes this a one-shot: removing it from the chart
     * is a user decision and it never comes back on its own.
     */
    suspend fun ensureDefaultOn(symbol: String, interval: String) {
        if (symbol.isBlank()) return
        val prefs = context.getSharedPreferences("price_alert_settings", Context.MODE_PRIVATE)
        val key = defaultKey(symbol, interval)
        // Removing the bundled study is a decision per symbol/timeframe: detaching
        // it on 5m must not hide it on 15m/1h, and it never comes back on the key
        // where the user removed it.
        val removed = prefs.getStringSet(KEY_DEFAULT_REMOVED_KEYS, emptySet()) ?: emptySet()
        if (key in removed) return
        if (attachDao.listFor(symbol, interval).isNotEmpty()) return
        val script = scriptDao.byId(DEFAULT_SCRIPT_ID) ?: return
        attach(script, symbol, interval)
    }

    /** Called when the user removes an indicator so the default can step aside. */
    fun noteDetached(scriptId: String?, symbol: String = "", interval: String = "") {
        if (scriptId != DEFAULT_SCRIPT_ID) return
        val prefs = context.getSharedPreferences("price_alert_settings", Context.MODE_PRIVATE)
        if (symbol.isBlank() || interval.isBlank()) {
            prefs.edit().putBoolean(KEY_DEFAULT_REMOVED, true).apply()
            return
        }
        val key = defaultKey(symbol, interval)
        val removed = (prefs.getStringSet(KEY_DEFAULT_REMOVED_KEYS, emptySet()) ?: emptySet()).toMutableSet()
        removed += key
        prefs.edit().putStringSet(KEY_DEFAULT_REMOVED_KEYS, removed).apply()
    }

    private fun defaultKey(symbol: String, interval: String): String = "$symbol|$interval"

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
    ): ChartIndicatorEntity = attachCode(
        code = script.code,
        title = script.name,
        scriptId = script.id,
        symbol = symbol,
        interval = interval,
        settings = settings,
    )

    suspend fun attachCode(
        code: String,
        title: String,
        scriptId: String?,
        symbol: String,
        interval: String,
        settings: Map<String, String> = emptyMap(),
    ): ChartIndicatorEntity {
        val existing = attachDao.listFor(symbol, interval)
        val entity = ChartIndicatorEntity(
            id = UUID.randomUUID().toString(),
            scriptId = scriptId,
            symbol = symbol,
            interval = interval,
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

    suspend fun detach(id: String) = attachDao.delete(id)

    suspend fun setVisible(item: ChartIndicatorEntity, visible: Boolean) =
        attachDao.update(item.copy(visible = visible))

    suspend fun updateSettings(item: ChartIndicatorEntity, settings: Map<String, String>) =
        attachDao.update(item.copy(settingsJson = IndicatorSettings.encode(settings)))

    suspend fun updateAttachmentCodeById(id: String, code: String) {
        val item = attachDao.byId(id) ?: return
        attachDao.update(item.copy(code = code, title = titleOf(code, item.title)))
    }

    companion object {
        private const val KEY_DEFAULT_REMOVED = "indicator_default_removed"
        private const val KEY_DEFAULT_REMOVED_KEYS = "indicator_default_removed_keys"
        private const val DEFAULT_SCRIPT_ID = "builtin-ict_order_block"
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

    suspend fun updateAttachmentCode(item: ChartIndicatorEntity, code: String) =
        attachDao.update(item.copy(code = code, title = item.title))

    suspend fun updateOverlay(item: ChartIndicatorEntity, overlay: Boolean) =
        attachDao.update(item.copy(overlay = overlay))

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
