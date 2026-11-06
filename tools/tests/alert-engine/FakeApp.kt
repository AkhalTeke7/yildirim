package com.pricealert.dossier
import com.pricealert.dossier.data.PriceQuote
import com.pricealert.dossier.data.db.*

class FakeAlerts {
    val rows = linkedMapOf<String, AlertEntity>()
    suspend fun byId(id: String) = rows[id]
    suspend fun upsert(alert: AlertEntity) { rows[alert.id] = alert }
    suspend fun enabledOnce() = rows.values.filter { it.enabled == 1 }.toList()
    suspend fun arm(id: String, armedAt: Long, status: String, target: Double, direction: String, config: String): Int {
        val a = rows[id] ?: return 0
        if (a.enabled != 1 || a.armedAt != 0L || a.confirmationMode != "mss1m" || a.target != target || a.state != direction || a.confirmationConfig != config) return 0
        rows[id] = a.copy(armedAt = armedAt, lastClosedBarTime = 0, structureState = "", lastStructureEvent = status); return 1
    }
    suspend fun saveStructure(id: String, armedAt: Long, barTime: Long, state: String, status: String): Int {
        val a = rows[id] ?: return 0
        if (a.enabled != 1 || a.armedAt != armedAt || a.confirmationMode != "mss1m") return 0
        rows[id] = a.copy(lastClosedBarTime = barTime, structureState = state, lastStructureEvent = status); return 1
    }
    suspend fun deleteIfArmed(id: String, armedAt: Long): Int {
        val a = rows[id] ?: return 0
        if (a.enabled != 1 || a.armedAt != armedAt || a.confirmationMode != "mss1m") return 0
        rows.remove(id); return 1
    }
    suspend fun dueTimeAlerts(now: Long) = rows.values.filter {
        it.enabled == 1 && it.kind == "time" && it.triggerTime > 0 && it.triggerTime <= now
    }.toList()
    suspend fun nextTimeAlert(now: Long) = rows.values
        .filter { it.enabled == 1 && it.kind == "time" && it.triggerTime > now }
        .minByOrNull { it.triggerTime }
    suspend fun deleteIfTimeAlert(id: String, triggerTime: Long, channel: String): Int {
        val a = rows[id] ?: return 0
        if (a.enabled != 1 || a.kind != "time" || a.triggerTime != triggerTime || a.channel != channel) return 0
        rows.remove(id); return 1
    }
    suspend fun deleteIfPriceAlert(id: String, target: Double, direction: String, precision: Int,
        targetInput: String, note: String, channel: String, symbol: String): Int {
        val a = rows[id] ?: return 0
        if (a.enabled != 1 || a.armedAt != 0L || a.confirmationMode != "none" || a.target != target || a.state != direction ||
            a.targetPrecision != precision || a.targetInputValue != targetInput || a.note != note || a.channel != channel || a.symbol != symbol) return 0
        rows.remove(id); return 1
    }
}
class FakeTriggered { val events = mutableListOf<TriggeredEntity>(); suspend fun insert(event: TriggeredEntity) { events.add(event) } }
class FakeDatabase { val alerts = FakeAlerts(); val triggered = FakeTriggered(); fun alertDao() = alerts; fun triggeredDao() = triggered }
class FakePriceApi { var prices: Map<String,PriceQuote> = emptyMap(); suspend fun fetchPrices() = prices }
class FakeFeed { val quotes = kotlinx.coroutines.flow.MutableStateFlow<Map<String,PriceQuote>>(emptyMap()); fun historyFor(symbol: String) = emptyList<Double>() }
class FakeDelivery { suspend fun sendTriggered(channel: String, event: TriggeredEntity) = Result.success(Unit) }
class PriceAlertApp { val db = FakeDatabase(); val priceApi = FakePriceApi(); val tradingViewFeed = FakeFeed(); val botDelivery = FakeDelivery() }
