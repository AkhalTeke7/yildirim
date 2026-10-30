package com.pricealert.dossier.alert

import com.pricealert.dossier.PriceAlertApp
import com.pricealert.dossier.data.db.AlertEntity
import com.pricealert.dossier.data.db.TriggeredEntity
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import com.pricealert.dossier.data.PriceQuote
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Evaluates incoming TradingView WebSocket quotes against enabled local alerts,
 * records crossings and delivers the selected Phone/Telegram/Bale notification.
 */
class AlertEngine(private val app: PriceAlertApp) {

    private val evaluationLock = Mutex()
    private val deliveryScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Process each direct TradingView streaming quote immediately. */
    suspend fun processQuote(quote: PriceQuote): Int = evaluate(mapOf(quote.symbol to quote))

    suspend fun hasEnabledAlerts(): Boolean = app.db.alertDao().enabledOnce().isNotEmpty()

    /**
     * Pulls one REST snapshot and evaluates it. This is the safety net for the
     * case the user actually hit: alerts must not depend on a single socket that
     * may have been dead for hours.
     */
    suspend fun evaluateSnapshot(): Int {
        if (!hasEnabledAlerts()) return 0
        val prices = runCatching { app.priceApi.fetchPrices() }.getOrNull().orEmpty()
        if (prices.isEmpty()) return 0
        return evaluate(prices)
    }

    private suspend fun evaluate(prices: Map<String, PriceQuote>): Int = evaluationLock.withLock {
        val alertDao = app.db.alertDao()
        val alerts = alertDao.enabledOnce()
        if (alerts.isEmpty()) return@withLock 0

        val crossed = mutableListOf<Pair<AlertEntity, TriggeredEntity>>()
        val iso = isoNow()
        for (alert in alerts) {
            val quote = prices[alert.symbol] ?: continue
            val compared = truncateToPrecision(quote.price, alert.targetPrecision)
            val isCrossed = when (alert.state) {
                "down" -> compared <= alert.target
                else -> compared >= alert.target
            }
            if (!isCrossed) continue
            val eventId = UUID.randomUUID().toString()
            val chartImagePath = withContext(Dispatchers.IO) {
                AlertChartRenderer.render(
                    context = app,
                    eventId = eventId,
                    pair = alert.pair,
                    symbol = alert.symbol,
                    target = alert.target,
                    livePrice = quote.price,
                    history = app.tradingViewFeed.historyFor(alert.symbol),
                )
            }
            val event = TriggeredEntity(
                id = eventId,
                pair = alert.pair,
                target = alert.targetInputValue.ifBlank { alert.target.toString() },
                note = alert.note,
                channel = alert.channel,
                source = "crossing",
                triggeredAt = iso,
                chartImagePath = chartImagePath,
            )
            crossed += alert to event
        }

        if (crossed.isEmpty()) return@withLock 0
        val triggeredDao = app.db.triggeredDao()
        crossed.forEach { (alert, event) ->
            triggeredDao.insert(event)
            alertDao.delete(alert.id)
        }
        val phoneAlert = crossed.firstOrNull { it.first.channel == "Phone" }
        phoneAlert?.let { AlarmPlayer.start(app, it.second) }
        val fallbackAlarmClaimed = java.util.concurrent.atomic.AtomicBoolean(phoneAlert != null)
        crossed.filter { it.first.channel == "Telegram" || it.first.channel == "Bale" }
            .forEach { (alert, event) ->
                deliveryScope.launch {
                    val sent = app.botDelivery.sendTriggered(alert.channel, event)
                    if (sent.isFailure && fallbackAlarmClaimed.compareAndSet(false, true)) {
                        AlarmPlayer.start(app, event)
                    }
                }
            }
        crossed.size
    }

    /** "Test phone sound" — queues a local triggered event and rings immediately. */
    suspend fun testSound(pair: String = "Gold / USD") {
        val event = TriggeredEntity(
            id = UUID.randomUUID().toString(),
            pair = pair,
            target = "TEST",
            note = "Test sound from phone",
            channel = "Phone",
            source = "test",
            triggeredAt = isoNow(),
        )
        app.db.triggeredDao().insert(event)
        AlarmPlayer.start(app, event)
    }

    /**
     * Compares at the precision the user typed without rounding a price *down*
     * to the previous step: 4,199.999 is 4,200.00 for a target of 4,200.00.
     */
    private fun truncateToPrecision(value: Double, precision: Int): Double =
        BigDecimal.valueOf(value).setScale(precision.coerceIn(0, 8), RoundingMode.HALF_UP).toDouble()

    private fun isoNow(): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
        fmt.timeZone = TimeZone.getTimeZone("UTC")
        return fmt.format(Date())
    }
}
