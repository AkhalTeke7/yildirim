package com.pricealert.dossier.alert
import com.pricealert.dossier.PriceAlertApp
import com.pricealert.dossier.data.PriceQuote
import com.pricealert.dossier.data.db.AlertEntity
import com.pricealert.dossier.data.local.Candle
import kotlinx.coroutines.*

fun main() = runBlocking {
    verifyConfirmations()
    check(MarketStructureDetector.INTERVAL_MS == 60_000L)
    val app = PriceAlertApp(); val engine = AlertEngine(app); val rows = app.db.alerts.rows
    rows["plain"] = AlertEntity("plain")
    rows["condition"] = AlertEntity("condition", confirmationMode = "mss1m")
    rows["unknown"] = AlertEntity("unknown", confirmationMode = "unknown")
    rows["paused"] = AlertEntity("paused", enabled = 0)
    check(engine.processQuote(PriceQuote("XAUUSD", 99.0)) == 0)
    check(rows["plain"] != null) { "no radius on a plain alert" }
    val armed = rows["condition"]!!
    check(armed.armedAt > 0 && app.db.triggered.events.isEmpty()) { "zone touch arms, never fires the condition" }
    app.priceApi.prices = mapOf("XAUUSD" to PriceQuote("XAUUSD",100.0))
    check(engine.evaluateSnapshot() == 1) { "snapshot reports normal alerts fired" }
    check(app.db.triggered.events.single().source == "price")
    check(rows["unknown"] != null && rows["paused"] != null)
    check(engine.processQuote(PriceQuote("XAUUSD", 100.0)) == 0) { "no duplicate" }
    val t = ((armed.armedAt / 60_000L) + 1) * 60_000L
    fun bar(i:Int, o:Double,h:Double,l:Double,c:Double) = Candle(t + (i - 5) * 60_000L,o,h,l,c)
    val prior = listOf(bar(0,12.0,13.0,11.0,12.0),bar(1,12.0,13.0,10.0,12.0),
        bar(2,11.0,12.0,8.0,11.0),bar(3,11.0,13.0,10.0,12.0),bar(4,12.0,14.0,11.0,13.0))
    check(engine.processClosedCandles("XAUUSD",prior) == 0)
    check(rows["condition"] != null) { "history cannot confirm before arming" }
    val signal = bar(5,7.0,7.5,5.0,6.0)
    check(engine.processClosedCandles("XAUUSD",prior + signal) == 1)
    check(app.db.triggered.events.last().source == "bearish_mss_1m")
    check(engine.processClosedCandles("XAUUSD",prior + signal) == 0)
    rows["down"] = AlertEntity("down", state="down")
    check(engine.processQuote(PriceQuote("XAUUSD",101.0)) == 0)
    check(engine.processQuote(PriceQuote("XAUUSD",100.0)) == 1) { "falling target reaches target" }
    rows["edit"] = AlertEntity("edit")
    AlertChartRenderer.beforeRender = { rows["edit"] = rows["edit"]!!.copy(confirmationMode="mss1m") }
    check(engine.processQuote(PriceQuote("XAUUSD",100.0)) == 0)
    check(rows["edit"]?.confirmationMode == "mss1m") { "stale evaluation must not fire an edited condition" }
    rows["race"] = AlertEntity("race")
    val count = (1..10).map { async(Dispatchers.Default) { engine.processQuote(PriceQuote("XAUUSD",100.0)) } }.awaitAll().sum()
    check(count == 1 && app.db.triggered.events.count { it.source == "price" } == 3) { "concurrent ticks fire once" }
    // Mirror the candle series to prove falling-zone entry requires bullish MSS.
    val wrongApp = PriceAlertApp(); val wrong = AlertEngine(wrongApp); val wrongRows = wrongApp.db.alerts.rows
    wrongRows["wrong-direction"] = AlertEntity("wrong-direction", state="down", confirmationMode="mss1m")
    check(wrong.processQuote(PriceQuote("XAUUSD", 101.0)) == 0)
    val wrongArmed = wrongRows["wrong-direction"]!!.armedAt
    val wrongStart = ((wrongArmed / 60_000L) + 1) * 60_000L
    fun retime(c: Candle) = Candle(c.time - t + wrongStart, c.open, c.high, c.low, c.close)
    check(wrong.processClosedCandles("XAUUSD", (prior + signal).map(::retime)) == 0)
    check(wrongRows["wrong-direction"] != null) { "bearish break cannot confirm a falling approach" }

    val otherApp = PriceAlertApp(); val other = AlertEngine(otherApp); val otherRows = otherApp.db.alerts.rows
    otherRows["bull"] = AlertEntity("bull", state="down", confirmationMode="mss1m")
    check(other.processQuote(PriceQuote("XAUUSD", 101.0)) == 0)
    val otherArmed = otherRows["bull"]!!.armedAt
    val otherStart = ((otherArmed / 60_000L) + 1) * 60_000L
    fun mirror(c: Candle) = Candle(c.time - t + otherStart, 20-c.open, 20-c.low, 20-c.high, 20-c.close)
    check(other.processClosedCandles("XAUUSD", prior.map(::mirror) + mirror(signal)) == 1)
    check(otherApp.db.triggered.events.single().source == "bullish_mss_1m")

    // Exercise the production factory: omitted condition defaults to none for new
    // alerts and preserves an existing selection during partial updates.
    val factoryApp = PriceAlertApp()
    factoryApp.tradingViewFeed.quotes.value = mapOf("XAUUSD" to PriceQuote("XAUUSD", 90.0))
    val plain = AlertFactory.create(factoryApp, "Gold / USD", "100.00", "", "Phone").getOrThrow()
    check(plain.confirmationMode == "none")
    val conditional = AlertFactory.create(factoryApp, "Gold / USD", "100.00", "", "Phone", confirmationMode = "mss1m").getOrThrow()
    check(conditional.confirmationMode == "mss1m")
    val updated = AlertFactory.create(factoryApp, "Gold / USD", "101.00", "updated", "Phone", editingId = conditional.id).getOrThrow()
    check(updated.confirmationMode == "mss1m")
    val removed = AlertFactory.create(factoryApp, "Gold / USD", "101.00", "updated", "Phone", editingId = conditional.id, confirmationMode = "none").getOrThrow()
    check(removed.confirmationMode == "none")
    check(AlertFactory.create(factoryApp, "Gold / USD", "101", "", "Phone", confirmationMode = "bad").isFailure)
    check(AlertFactory.create(factoryApp, "Gold / USD", "NaN", "", "Phone").isFailure)
    // Time alerts: a vertical level fires on the clock, not on a quote. The
    // engine must ring exactly once, and a price alert must never be swept up by
    // the clock query.
    val clockApp = PriceAlertApp(); val clock = AlertEngine(clockApp); val clockRows = clockApp.db.alerts.rows
    val due = 1_800_000_000_000L
    clockRows["time-due"] = AlertEntity("time-due", target = due.toDouble(), kind = "time", state = "time", triggerTime = due)
    clockRows["time-later"] = AlertEntity("time-later", target = (due + 60_000L).toDouble(), kind = "time", state = "time", triggerTime = due + 60_000L)
    clockRows["price-untouched"] = AlertEntity("price-untouched")
    check(clock.processTimeAlerts(due - 1L) == 0) { "a time alert not due yet must not ring" }
    check(clock.processTimeAlerts(due) == 1) { "a due time alert rings once" }
    check(clockApp.db.triggered.events.single().source == "time")
    check(clockApp.db.triggered.events.single().chartImagePath == null) { "a clock has no price chart to render" }
    check(clockRows["time-due"] == null) { "a fired time alert is consumed" }
    check(clockRows["time-later"] != null && clockRows["price-untouched"] != null)
    check(clock.processTimeAlerts(due) == 0) { "no duplicate ring" }
    check(clock.nextTimeAlertAt(due) == due + 60_000L) { "the next moment is reported for scheduling" }
    check(clock.nextTimeAlertAt(due + 60_000L) == null)
    // An ordinary price alert is never returned by the clock query.
    check(clockApp.db.alerts.dueTimeAlerts(due + 10_000_000L).none { it.id == "price-untouched" })
    // A time alert is created through the factory with the same validation path.
    val timeFactory = PriceAlertApp()
    val created = AlertFactory.createTime(timeFactory, "Gold / USD", due + 3_600_000L, "London open", "Phone").getOrThrow()
    check(created.kind == AlertEntity.KIND_TIME && created.triggerTime == due + 3_600_000L)
    check(created.state == "time" && created.target == (due + 3_600_000L).toDouble())
    check(AlertFactory.createTime(timeFactory, "Gold / USD", 1L, "", "Phone").isFailure) { "a moment in the past is rejected" }
    check(AlertFactory.createTime(timeFactory, "Nope / USD", due + 60_000L, "", "Phone").isFailure)
    check(created.targetInputValue.isNotBlank()) { "the list shows the moment, not an epoch" }

    println("OK — optional condition, immediate crossing, staged closed 1m MSS, direction, snapshot, stale edit, duplicate safety and clock-fired time alerts")
}
