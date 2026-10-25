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

/**
 * Local replacement for the Worker's checkAlerts(): pulls the live scanner
 * feed, evaluates every enabled alert, records crossings and rings the alarm.
 * Crossing rule mirrors cloudflare/alertStore.js exactly.
 */
class AlertEngine(private val app: PriceAlertApp) {

    /** Runs one check pass. Returns the number of alerts that crossed. */
    suspend fun check(): Int {
        val alertDao = app.db.alertDao()
        val alerts = alertDao.enabledOnce()
        if (alerts.isEmpty()) return 0

        val prices = runCatching { app.priceApi.fetchPrices() }.getOrNull() ?: return 0
        val iso = isoNow()
        val crossed = mutableListOf<Pair<AlertEntity, TriggeredEntity>>()

        for (alert in alerts.take(5)) {
            val quote = prices[alert.symbol] ?: continue
            val compared = truncateToPrecision(quote.price, alert.targetPrecision)
            val isCrossed = when (alert.state) {
                "down" -> compared <= alert.target
                else -> compared >= alert.target
            }
            if (!isCrossed) continue
            val event = TriggeredEntity(
                id = UUID.randomUUID().toString(),
                pair = alert.pair,
                target = alert.targetInputValue.ifBlank { alert.target.toString() },
                note = alert.note,
                channel = alert.channel,
                source = "crossing",
                triggeredAt = iso,
            )
            crossed += alert to event
        }

        if (crossed.isEmpty()) return 0
        val triggeredDao = app.db.triggeredDao()
        crossed.forEach { (alert, event) ->
            triggeredDao.insert(event)
            alertDao.delete(alert.id)
        }
        AlarmPlayer.start(app, crossed.first().second)
        return crossed.size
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

    private fun truncateToPrecision(value: Double, precision: Int): Double =
        BigDecimal(value).setScale(precision.coerceAtLeast(0), RoundingMode.FLOOR).toDouble()

    private fun isoNow(): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
        fmt.timeZone = TimeZone.getTimeZone("UTC")
        return fmt.format(Date())
    }
}
