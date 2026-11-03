package com.pricealert.dossier.alert

import androidx.room.withTransaction
import com.pricealert.dossier.PriceAlertApp
import com.pricealert.dossier.data.PriceQuote
import com.pricealert.dossier.data.db.AlertEntity
import com.pricealert.dossier.data.db.TriggeredEntity
import com.pricealert.dossier.data.local.Candle
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Zone touch arms the watch; only a confirmed, opposite-direction 5m MSS fires. */
class AlertEngine(private val app: PriceAlertApp) {
    private val evaluationLock = Mutex()
    private val deliveryScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    suspend fun processQuote(quote: PriceQuote): Int = evaluate(mapOf(quote.symbol to quote))
    suspend fun hasEnabledAlerts(): Boolean = app.db.alertDao().enabledOnce().isNotEmpty()

    suspend fun evaluateSnapshot(): Int {
        if (!hasEnabledAlerts()) return 0
        val prices = runCatching { app.priceApi.fetchPrices() }.getOrNull().orEmpty()
        if (prices.isNotEmpty()) evaluate(prices)
        return 0 // Zone touches do not fire a notification.
    }

    private suspend fun evaluate(prices: Map<String, PriceQuote>): Int = evaluationLock.withLock {
        val dao = app.db.alertDao()
        for (alert in dao.enabledOnce()) {
            if (alert.armedAt > 0L) continue
            val quote = prices[alert.symbol] ?: continue
            if (!quote.price.isFinite()) continue
            val radius = StructureCodec.config(alert.confirmationConfig).zoneRadius
            val compared = BigDecimal.valueOf(quote.price)
                .setScale(alert.targetPrecision.coerceIn(0, 8), RoundingMode.HALF_UP).toDouble()
            val touched = if (alert.state == "down") compared <= alert.target + radius
                else compared >= alert.target - radius
            if (touched) dao.arm(alert.id, System.currentTimeMillis(), "Zone reached · waiting for closed 5m MSS",
                alert.target, alert.state, alert.confirmationConfig)
        }
        0
    }

    /** Called only by an independent 5m feed with closed candles in time order. */
    suspend fun processClosedCandles(symbol: String, candles: List<Candle>): Int = evaluationLock.withLock {
        if (candles.isEmpty()) return@withLock 0
        val bars = candles.distinctBy { it.time }.sortedBy { it.time }
        val dao = app.db.alertDao()
        var fired = 0
        for (alert in dao.enabledOnce().filter { it.symbol == symbol && it.armedAt > 0L }) {
            val cfg = StructureCodec.config(alert.confirmationConfig)
            val expected = if (alert.state == "down") 1 else -1
            var state = StructureCodec.decode(alert.structureState)
            if (alert.structureState.isNotEmpty() && (state == null || state.configKey != cfg.fingerprint())) {
                if (alert.lastStructureEvent != "Detector checkpoint invalid · edit alert to restart")
                    dao.saveStructure(alert.id, alert.armedAt, alert.lastClosedBarTime, alert.structureState,
                        "Detector checkpoint invalid · edit alert to restart")
                continue
            }
            if (state == null) {
                // If even the oldest available bar starts after arming, context was lost.
                if (bars.first().time > alert.armedAt) {
                    if (alert.lastStructureEvent != "5m history unavailable · waiting")
                        dao.saveStructure(alert.id, alert.armedAt, 0L, "", "5m history unavailable · waiting")
                    continue
                }
                state = MarketStructureDetector.warmUp(bars, cfg, expected, alert.armedAt)
            } else if (state.lastBarTime >= 0 && bars.first().time > state.lastBarTime &&
                bars.none { it.time == state.lastBarTime }) {
                // Never silently bridge an unknown history gap after a long outage.
                if (alert.lastStructureEvent != "5m history gap · edit alert to restart")
                    dao.saveStructure(alert.id, alert.armedAt, state.lastBarTime, alert.structureState,
                        "5m history gap · edit alert to restart")
                continue
            }
            var activeState: MarketStructureState = state ?: continue
            var status = alert.lastStructureEvent.ifBlank { "Waiting for closed 5m MSS" }
            var matched: StructureEvent? = null
            for (bar in bars) {
                if (bar.time <= activeState.lastBarTime) continue
                // A bar that began before zone touch is warm-up only.
                val step = MarketStructureDetector.advance(activeState, bar, cfg,
                    emitEvents = bar.time >= alert.armedAt, lockTrend = bar.time < alert.armedAt)
                activeState = step.state
                step.events.lastOrNull()?.let { status = "${it.kind.name.replace('_', ' ')} · waiting for MSS" }
                matched = step.events.firstOrNull { it.kind == StructureEventKind.MSS && it.direction == expected }
                if (matched != null) break
            }
            if (matched != null) {
                if (fire(alert, matched)) fired++
            } else if (activeState.lastBarTime > alert.lastClosedBarTime || alert.structureState.isEmpty()) {
                dao.saveStructure(alert.id, alert.armedAt, activeState.lastBarTime, StructureCodec.encode(activeState), status)
            }
        }
        fired
    }

    private suspend fun fire(alert: AlertEntity, signal: StructureEvent): Boolean {
        val eventId = UUID.randomUUID().toString()
        val image = withContext(Dispatchers.IO) {
            AlertChartRenderer.render(app, eventId, alert.pair, alert.symbol, alert.target,
                signal.close, app.tradingViewFeed.historyFor(alert.symbol))
        }
        val event = TriggeredEntity(
            id = eventId, pair = alert.pair, target = alert.targetInputValue.ifBlank { alert.target.toString() },
            note = alert.note, channel = alert.channel,
            source = if (signal.direction < 0) "bearish_mss_5m" else "bullish_mss_5m",
            triggeredAt = isoNow(), chartImagePath = image,
        )
        val claimed = app.db.withTransaction {
            if (app.db.alertDao().deleteIfArmed(alert.id, alert.armedAt) == 1) {
                app.db.triggeredDao().insert(event)
                true
            } else false
        }
        if (!claimed) return false
        if (alert.channel == "Phone") AlarmPlayer.start(app, event)
        else if (alert.channel == "Telegram" || alert.channel == "Bale") deliveryScope.launch {
            if (app.botDelivery.sendTriggered(alert.channel, event).isFailure) AlarmPlayer.start(app, event)
        }
        if (!hasEnabledAlerts()) TradingViewStreamService.sync(app)
        return true
    }

    suspend fun testSound(pair: String = "Gold / USD") {
        val event = TriggeredEntity(id = UUID.randomUUID().toString(), pair = pair, target = "TEST",
            note = "Test sound from phone", channel = "Phone", source = "test", triggeredAt = isoNow())
        app.db.triggeredDao().insert(event)
        AlarmPlayer.start(app, event)
    }

    private fun isoNow(): String = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
        timeZone = TimeZone.getTimeZone("UTC")
    }.format(Date())
}
