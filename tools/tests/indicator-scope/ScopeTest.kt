package com.pricealert.dossier.data.indicators

import android.content.Context
import com.pricealert.dossier.data.db.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

class Scripts : IndicatorScriptDao {
    val rows = linkedMapOf<String, IndicatorScriptEntity>()
    override fun observeAll(): Flow<List<IndicatorScriptEntity>> = flowOf(rows.values.toList())
    override suspend fun allOnce() = rows.values.toList()
    override suspend fun byId(id: String) = rows[id]
    override suspend fun count() = rows.size
    override suspend fun upsert(script: IndicatorScriptEntity) { rows[script.id] = script }
    override suspend fun update(script: IndicatorScriptEntity) { rows[script.id] = script }
    override suspend fun delete(id: String) { rows.remove(id) }
}
class Attachments : ChartIndicatorDao {
    val rows = linkedMapOf<String, ChartIndicatorEntity>()
    var writesBeforeFailure = -1
    override fun observeFor(symbol: String, interval: String): Flow<List<ChartIndicatorEntity>> = flowOf(rows.values.filter { it.symbol == symbol && it.interval == interval })
    override suspend fun listFor(symbol: String, interval: String) = rows.values.filter { it.symbol == symbol && it.interval == interval }.sortedBy { it.sortOrder }
    override suspend fun allOnce() = rows.values.toList()
    override suspend fun byId(id: String) = rows[id]
    override suspend fun upsert(item: ChartIndicatorEntity) {
        if (writesBeforeFailure == 0) { writesBeforeFailure = -1; error("interrupted") }
        if (writesBeforeFailure > 0) writesBeforeFailure--
        rows[item.id] = item
    }
    override suspend fun update(item: ChartIndicatorEntity) { rows[item.id] = item }
    override suspend fun delete(id: String) { rows.remove(id) }
    override suspend fun clear() { rows.clear() }
}
fun row(id: String, tf: String, code: String = "v5", settings: String = "{}", symbol: String = "XAU", visible: Boolean = true) =
    ChartIndicatorEntity(id, "saved-v5", symbol, tf, "ICT Order Block", code, settings, visible, true, 1, 100)
fun main() = runBlocking {
    val context = Context()
    val scripts = Scripts()
    val attachments = Attachments()
    val store = IndicatorStore(context, scripts, attachments)
    val saved = IndicatorScriptEntity("saved-v5", "ICT Order Block", "//@version=5\nuser code", 5, false, 1, 2)
    scripts.upsert(saved)
    scripts.upsert(IndicatorScriptEntity("builtin-ict_order_block", "ICT Order Block", "old bundled code", 6, true, 1, 2))
    val preserved = row("preserved", "*", code = "private user snapshot")
    attachments.upsert(preserved)
    store.seedBuiltIns()
    check(attachments.byId(preserved.id) == preserved) { "saved attachment snapshot changed" }
    check(scripts.byId("builtin-smc_order_blocks_v5_confirmed")?.code?.contains("//@version=5") == true)
    attachments.delete(preserved.id)
    check(scripts.byId("builtin-ict_order_block") == null)
    check(scripts.byId(saved.id) == saved) { "saved v5 must stay byte-for-byte intact" }
    store.seedBuiltIns()
    check(scripts.byId("builtin-ict_order_block") == null) { "retired asset must not be re-seeded" }
    // Only the precisely known user v5 source is unified. Existing code and
    // settings remain on disk; edited/unrelated scripts are never guessed at.
    val source = java.io.File("tools/tests/order-block-script/user-original.pine").readText()
    val exact = IndicatorScriptEntity("exact-v5", "My Order Blocks", source, 5, false, 1, 3)
    val duplicate = exact.copy(id = "exact-v5-copy", name = "My copy")
    scripts.upsert(exact); scripts.upsert(duplicate)
    val visibleLibrary = store.libraryOnce()
    check(visibleLibrary.count { it.id == exact.id || it.id == duplicate.id || it.id == "builtin-smc_order_blocks_v5_confirmed" } == 1)
    check(store.observeLibrary().first() == visibleLibrary)
    check(scripts.byId(exact.id) == exact && scripts.byId(duplicate.id) == duplicate)
    check(store.executionCode(source).contains("SMC Order Blocks v5 | Confirmed 15m"))
    check(store.executionCode(source + "\n// edited") == source + "\n// edited")
    val legacySettings = mapOf("bool:show_info_table:23_16" to "false", "int:max_legs:9_16" to "3")
    val savedSnapshot = row("exact-attachment", "*", code = source, settings = IndicatorSettings.encode(legacySettings), symbol = "OBTEST")
    attachments.upsert(savedSnapshot)
    val projected = store.chartOnce("OBTEST", "15").single()
    check(IndicatorSettings.decode(projected.settingsJson)["bool:show_info_table:21_16"] == "false")
    check(store.executionSettings(source, legacySettings)["int:max_legs:9_16"] == "3")
    check(attachments.byId(savedSnapshot.id) == savedSnapshot)
    check(store.executionNotices(source, store.executionCode(source), "5", 300, 0).any { it.contains("no valid blocks") })
    check(store.executionNotices(source, store.executionCode(source), "15", 300, 0).any { it.contains("no valid blocks") })
    check(store.executionNotices("other", "other", "5", 300, 0).isEmpty())
    val duplicateSnapshot = row("fixed-attachment", "*", code = store.executionCode(source), symbol = "OBTEST")
    attachments.upsert(duplicateSnapshot)
    check(store.chartOnce("OBTEST", "15").single().id == savedSnapshot.id)
    check(store.observeChart("OBTEST", "15").first().size == 1)
    check(attachments.byId(duplicateSnapshot.id) == duplicateSnapshot)
    val newAttempt = store.attach(exact, "OBTEST", "15")
    check(newAttempt.id == savedSnapshot.id && attachments.listFor("OBTEST", "*").size == 2)
    store.setVisible(projected, false)
    check(attachments.byId(savedSnapshot.id) == savedSnapshot.copy(visible = false))
    check(store.chartOnce("OBTEST", "15").single().id == savedSnapshot.id)
    store.detach(savedSnapshot.id)
    check(store.chartOnce("OBTEST", "15").isEmpty())
    check(attachments.byId(duplicateSnapshot.id) == duplicateSnapshot) { "hidden backup was destroyed" }
    check(IndicatorStore(context, scripts, attachments).chartOnce("OBTEST", "15").isEmpty())
    check(store.attach(exact, "OBTEST", "15").id != savedSnapshot.id)
    check(store.chartOnce("OBTEST", "15").size == 1)
    scripts.delete(exact.id); scripts.delete(duplicate.id)
    attachments.rows.values.filter { it.symbol == "OBTEST" }.toList().forEach { attachments.delete(it.id) }
    // Same attachment across timeframes folds together; intentional duplicates in
    // one timeframe and distinct settings/code/visibility survive independently.
    val original = listOf(row("a", "5"), row("b", "5"), row("c", "15"),
        row("d", "15", settings = "{\"period\":\"7\"}"), row("e", "60", code = "edited"),
        row("f", "60", visible = false), row("other", "5", symbol = "EUR"))
    original.forEach { attachments.upsert(it) }
    attachments.writesBeforeFailure = 1
    check(runCatching { store.prepareScope("XAU", "5") }.isFailure)
    check(attachments.listFor("XAU", "*").size == 1) { "interruption should leave a partial migration" }
    coroutineScope { repeat(5) { launch(Dispatchers.Default) { store.prepareScope("XAU", "5") } } }
    val five = store.chartOnce("XAU", "5")
    val hour = store.chartOnce("XAU", "60")
    check(five == hour && five.size == 5) { "shared scope should retain five distinct/intentional instances: $five" }
    check(original.all { attachments.byId(it.id) == it }) { "legacy rows were changed" }
    check(store.observeChart("XAU", "15").first() == five)
    val removed = five.first()
    store.detach(removed.id)
    check(store.chartOnce("XAU", "15").size == 4)
    check(IndicatorStore(context, scripts, attachments).chartOnce("XAU", "5").size == 4) { "detached indicator resurrected" }
    store.attach(saved, "XAU", "60")
    check(store.chartOnce("XAU", "5").size == 5)
    check(store.chartOnce("EUR", "15").single().symbol == "EUR")
    // Identical symbols/timeframes in different panes begin with independent
    // copies. Changing, deleting or reattaching in one pane never changes another.
    val primary = store.chartOnce("XAU", "5")
    val pane1 = store.chartOnce("XAU", "5", 1)
    check(pane1.size == primary.size && pane1.none { p -> primary.any { it.id == p.id } })
    check(store.chartOnce("XAU", "60", 1).map { it.id } == pane1.map { it.id })
    val item = pane1.first()
    store.updateSettings(item, mapOf("length" to "99"))
    check(store.chartOnce("XAU", "15", 1).first().settingsJson.contains("99"))
    check(store.chartOnce("XAU", "15").none { it.settingsJson.contains("99") })
    store.detach(item.id)
    check(store.chartOnce("XAU", "5", 1).size == primary.size - 1)
    check(store.chartOnce("XAU", "5").size == primary.size)
    val paneOnly = store.attach(saved, "XAU", "5", paneIndex = 1)
    check(store.chartOnce("XAU", "60", 1).any { it.id == paneOnly.id })
    check(store.chartOnce("XAU", "60").none { it.id == paneOnly.id })
    check(IndicatorStore(context, scripts, attachments).chartOnce("XAU", "5", 1).any { it.id == paneOnly.id })
    // Interrupted initial clone resumes without duplicate copies.
    attachments.writesBeforeFailure = 1
    check(runCatching { store.chartOnce("XAU", "5", 2) }.isFailure)
    check(store.chartOnce("XAU", "5", 2).size == primary.size)
    check(store.chartOnce("XAU", "5", 2).size == primary.size)
    // Legacy migration must never copy pane-specific rows back to pane zero.
    val newContext = Context()
    val oldData = Attachments()
    oldData.upsert(row("old-timeframe", "5", symbol = "MIGRATE"))
    oldData.upsert(row("independent-pane", "*pane:1", code = "pane only", symbol = "MIGRATE"))
    val migration = IndicatorStore(newContext, scripts, oldData)
    check(migration.chartOnce("MIGRATE", "5").none { it.code == "pane only" })
    println("OK — per-pane attachment isolation and saved v5 retained; bundled v6 retired; shared timeframe scope, migration retries, detach, duplicates and symbol isolation")
}
