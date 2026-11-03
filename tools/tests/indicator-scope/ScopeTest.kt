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
    println("OK — saved v5 retained; bundled v6 retired; shared timeframe scope, migration retries, detach, duplicates and symbol isolation")
}
