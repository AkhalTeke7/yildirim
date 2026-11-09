package com.pricealert.dossier.alert
import com.pricealert.dossier.PriceAlertApp
import com.pricealert.dossier.data.db.TriggeredEntity

object StructureCodec {
    var cfg = StructureConfirmationConfig(pivotLength = 2, minPivotAtr = 0.0, minPivotBars = 1, minBreakAtr = 0.0, zoneRadius = 2.0)
    private val states = mutableMapOf<String, MarketStructureState>()
    fun config(raw: String) = cfg
    fun config(config: StructureConfirmationConfig) = "{}"
    fun encode(state: MarketStructureState): String = "state${states.size}".also { states[it] = state }
    fun decode(raw: String): MarketStructureState? = states[raw]
}
object AlertChartRenderer {
    var beforeRender: (() -> Unit)? = null
    fun render(app: PriceAlertApp, id: String, pair: String, symbol: String, target: Double, close: Double, history: List<Double>): String? {
        beforeRender?.invoke(); beforeRender = null; return null
    }
}
object AlarmPlayer { val events = mutableListOf<TriggeredEntity>(); fun start(app: PriceAlertApp, event: TriggeredEntity, state: String = "") { events.add(event) } }
object TradingViewStreamService { suspend fun sync(app: PriceAlertApp) {} }
