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

/** Normal alerts fire on a target crossing; conditional alerts wait for a closed 1m MSS. */
class AlertEngine(private val app: PriceAlertApp) {
    private val evaluationLock = Mutex()
    private val deliveryScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    suspend fun processQuote(quote: PriceQuote): Int = evaluate(mapOf(quote.symbol to quote))
    suspend fun hasEnabledAlerts(): Boolean = app.db.alertDao().enabledOnce().isNotEmpty()

    /**
     * Fires every armed time alert whose clock has passed.
     *
     * A time alert is not a price: it needs no quote, so it must not wait for a
     * tick. The foreground service calls this on a one-second beat while such an
     * alert exists, which keeps a locked phone honest up to the second.
     */
    suspend fun processTimeAlerts(now: Long = System.currentTimeMillis()): Int = evaluationLock.withLock {
        val dao = app.db.alertDao()
        var fired = 0
        for (alert in dao.dueTimeAlerts(now)) {
            if (fireTime(alert)) fired++
        }
        fired
    }

    /** The next time alert the service should wake for, or null. */
    suspend fun nextTimeAlertAt(now: Long = System.currentTimeMillis()): Long? =
        app.db.alertDao().nextTimeAlert(now)?.triggerTime?.takeIf { it > 0L }

    suspend fun evaluateSnapshot(): Int {
        // A time alert needs no quote, so the snapshot check must not skip it.
        val timeFired = processTimeAlerts()
        if (!hasEnabledAlerts()) return timeFired
        val prices = runCatching { app.priceApi.fetchPrices() }.getOrNull().orEmpty()
        return if (prices.isNotEmpty()) evaluate(prices) + timeFired else timeFired
    }

    private suspend fun evaluate(prices: Map<String, PriceQuote>): Int = evaluationLock.withLock {
        if (!com.pricealert.dossier.data.admin.FeatureGate.isEnabled("alerts")) return@withLock 0
        val dao = app.db.alertDao()
        var fired = 0
        for (alert in dao.enabledOnce()) {
            if (alert.armedAt > 0L) continue
            val quote = prices[alert.symbol] ?: continue
            if (!quote.price.isFinite() || quote.price <= 0.0) continue
            // Only the explicit structure condition has a zone radius. Ordinary
            // alerts use the original target crossing with no second stage.
            val parsedCfg = if (alert.confirmationMode == StructureConfirmationConfig.MODE_MSS_1M)
                StructureCodec.config(alert.confirmationConfig) else null
            val radius = parsedCfg?.zoneRadius ?: 0.0
            val compared = BigDecimal.valueOf(quote.price)
                .setScale(alert.targetPrecision.coerceIn(0, 8), RoundingMode.HALF_UP).toDouble()
            val touched = if (alert.state == "down") compared <= alert.target + radius
                else compared >= alert.target - radius
            if (!touched) continue
            when (alert.confirmationMode) {
                StructureConfirmationConfig.MODE_NONE ->
                    if (fire(alert, quote.price, "price", conditional = false)) fired++
                StructureConfirmationConfig.MODE_MSS_1M -> {
                    val armStatus = if (parsedCfg == null || parsedCfg.isPlain1mMssOnly) {
                        "Zone reached · waiting for closed 1m MSS"
                    } else {
                        "Zone reached · waiting for ${parsedCfg.summary()}"
                    }
                    dao.arm(alert.id, System.currentTimeMillis(), armStatus,
                        alert.target, alert.state, alert.confirmationConfig)
                }
                // Unknown modes fail closed rather than accidentally notifying.
            }
        }
        fired
    }

    /** Called only by an independent 1m feed with closed candles in time order. */
    suspend fun processClosedCandles(symbol: String, candles: List<Candle>): Int = evaluationLock.withLock {
        if (candles.isEmpty()) return@withLock 0
        if (!com.pricealert.dossier.data.admin.FeatureGate.isEnabled("alerts")) return@withLock 0
        val bars = candles.distinctBy { it.time }.sortedBy { it.time }
        val dao = app.db.alertDao()
        var fired = 0
        for (alert in dao.enabledOnce().filter { it.symbol == symbol && it.armedAt > 0L && it.confirmationMode == StructureConfirmationConfig.MODE_MSS_1M }) {
            val cfg = StructureCodec.config(alert.confirmationConfig)
            val expected = if (alert.state == "down") 1 else -1
            if (!cfg.isPlain1mMssOnly) {
                if (bars.first().time > alert.armedAt) {
                    if (alert.lastStructureEvent != "1m history unavailable · waiting")
                        dao.saveStructure(alert.id, alert.armedAt, 0L, "", "1m history unavailable · waiting")
                    continue
                }
                val eval = PostTouchConditionEvaluator.evaluateAll(bars, cfg, expected, alert.armedAt)
                if (eval.allMet) {
                    if (fire(alert, eval.close, eval.source, conditional = true)) fired++
                } else if (bars.last().time > alert.lastClosedBarTime || alert.lastStructureEvent != eval.statusText) {
                    dao.saveStructure(alert.id, alert.armedAt, bars.last().time, "", eval.statusText)
                }
                continue
            }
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
                    if (alert.lastStructureEvent != "1m history unavailable · waiting")
                        dao.saveStructure(alert.id, alert.armedAt, 0L, "", "1m history unavailable · waiting")
                    continue
                }
                state = MarketStructureDetector.warmUp(bars, cfg, expected, alert.armedAt)
            } else if (state.lastBarTime >= 0 && bars.first().time > state.lastBarTime &&
                bars.none { it.time == state.lastBarTime }) {
                // Never silently bridge an unknown history gap after a long outage.
                if (alert.lastStructureEvent != "1m history gap · edit alert to restart")
                    dao.saveStructure(alert.id, alert.armedAt, state.lastBarTime, alert.structureState,
                        "1m history gap · edit alert to restart")
                continue
            }
            var activeState: MarketStructureState = state ?: continue
            var status = alert.lastStructureEvent.ifBlank { "Waiting for closed 1m MSS" }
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
                if (fire(alert, matched.close, if (matched.direction < 0) "bearish_mss_1m" else "bullish_mss_1m", conditional = true)) fired++
            } else if (activeState.lastBarTime > alert.lastClosedBarTime || alert.structureState.isEmpty()) {
                dao.saveStructure(alert.id, alert.armedAt, activeState.lastBarTime, StructureCodec.encode(activeState), status)
            }
        }
        fired
    }

    private suspend fun fire(alert: AlertEntity, close: Double, source: String, conditional: Boolean): Boolean {
        val eventId = UUID.randomUUID().toString()
        val image = withContext(Dispatchers.IO) {
            AlertChartRenderer.render(app, eventId, alert.pair, alert.symbol, alert.target,
                close, app.tradingViewFeed.historyFor(alert.symbol))
        }
        val event = TriggeredEntity(
            id = eventId, pair = alert.pair, target = alert.targetInputValue.ifBlank { alert.target.toString() },
            note = alert.note, channel = alert.channel,
            source = source,
            triggeredAt = isoNow(), chartImagePath = image,
        )
        val claimed = app.db.withTransaction {
            val dao = app.db.alertDao()
            val deleted = if (conditional) dao.deleteIfArmed(alert.id, alert.armedAt)
                else dao.deleteIfPriceAlert(alert.id, alert.target, alert.state, alert.targetPrecision,
                    alert.targetInputValue, alert.note, alert.channel, alert.symbol)
            if (deleted == 1) {
                app.db.triggeredDao().insert(event)
                true
            } else false
        }
        if (!claimed) return false
        if (alert.channel == "Phone") AlarmPlayer.start(app, event, alert.state)
        else if (alert.channel == "Telegram" || alert.channel == "Bale") deliveryScope.launch {
            if (app.botDelivery.sendTriggered(alert.channel, event).isFailure) AlarmPlayer.start(app, event, alert.state)
        }
        if (!hasEnabledAlerts()) TradingViewStreamService.sync(app)
        return true
    }

    /**
     * Delivers a due time alert. The image drawn at the crossing is a price
     * chart, which says nothing about the clock, so time alerts are recorded
     * without one.
     */
    private suspend fun fireTime(alert: AlertEntity): Boolean {
        val eventId = UUID.randomUUID().toString()
        val event = TriggeredEntity(
            id = eventId, pair = alert.pair, target = alert.targetInputValue.ifBlank { alert.note },
            note = alert.note, channel = alert.channel,
            source = "time",
            triggeredAt = isoNow(), chartImagePath = null,
        )
        val claimed = app.db.withTransaction {
            val deleted = app.db.alertDao().deleteIfTimeAlert(alert.id, alert.triggerTime, alert.channel)
            if (deleted == 1) {
                app.db.triggeredDao().insert(event)
                true
            } else false
        }
        if (!claimed) return false
        if (alert.channel == "Phone") AlarmPlayer.start(app, event, alert.state)
        else if (alert.channel == "Telegram" || alert.channel == "Bale") deliveryScope.launch {
            if (app.botDelivery.sendTriggered(alert.channel, event).isFailure) AlarmPlayer.start(app, event, alert.state)
        }
        if (!hasEnabledAlerts()) TradingViewStreamService.sync(app)
        return true
    }

    suspend fun testSound(pair: String = "Gold / USD") {
        val event = TriggeredEntity(id = UUID.randomUUID().toString(), pair = pair, target = "TEST",
            note = "Test sound from phone", channel = "Phone", source = "test", triggeredAt = isoNow())
        app.db.triggeredDao().insert(event)
        AlarmPlayer.start(app, event, "up")
    }

    private fun isoNow(): String = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
        timeZone = TimeZone.getTimeZone("UTC")
    }.format(Date())
}
