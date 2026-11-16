package com.pricealert.dossier.remote

import io.ktor.server.routing.Route
import io.ktor.server.routing.Handler
import io.ktor.server.application.ApplicationCall
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.json.JSONArray
import com.pricealert.dossier.backtest.HistDataStore
import com.pricealert.dossier.backtest.ReplayClock
import com.pricealert.dossier.data.local.Candle
import com.pricealert.dossier.data.journal.JournalResolver
import java.time.Instant

private fun ms(value: String) = Instant.parse(value).toEpochMilli()
private fun times(result: JSONObject?): List<Long> =
    ((result?.get("candles") as JSONArray).values).map { ((it as JSONObject).get("t") as Number).toLong() }

fun main() = runBlocking {
    val route = Route(); route.testHistoryRoutes(ServerDeps())
    suspend fun get(symbol: String, auth: Boolean = true): ApplicationCall {
        val c = ApplicationCall(auth, mapOf("symbol" to symbol)); route.gets.getValue("history").invoke(Handler(c)); return c
    }
    suspend fun getProgress(symbol: String, auth: Boolean = true): ApplicationCall {
        val c = ApplicationCall(auth, mapOf("symbol" to symbol)); route.gets.getValue("history/progress").invoke(Handler(c)); return c
    }
    suspend fun post(symbol: String, action: String, extra: JSONObject.() -> Unit = {}): ApplicationCall {
        val body = JSONObject().put("symbol", symbol).put("action", action).apply(extra)
        val c = ApplicationCall(body = body); route.posts.getValue("history").invoke(Handler(c)); return c
    }
    val symbol = "OANDA:XAUUSD"
    val store = HistDataStore.store
    check(get(symbol, false).status == 401)
    check(get("OANDA:BTCUSD").status == 400)
    check(get(symbol).result?.get("available") == true)
    check(getProgress(symbol, false).status == 401)
    check(getProgress(symbol).result?.get("active") == false)
    val open = post(symbol, "open") { put("date", "2020-01-01"); put("time", "00:00"); put("lookbackMonths", 3); put("timeframeMinutes", 60) }
    check(open.status == 200 && open.result?.get("found") == true)
    check(times(open.result).size == 2) { "the seed contains only replayable bars" }
    check(open.result?.get("context") is JSONArray) { "the phone preloads aggregated context" }
    check((open.result?.get("end") as Number).toLong() > 0) { "the session end comes from the newest stored bar" }
    val first = store.bars.first().time
    val gap = post(symbol, "next") { put("after", first); put("timeframeMinutes", 1); put("positionOpen", true) }
    check(gap.result?.get("gap") == true && times(gap.result).isEmpty()) { "an open position must confirm a multi-minute gap" }
    val next = post(symbol, "next") { put("after", first); put("timeframeMinutes", 1); put("positionOpen", true); put("allowGap", true) }
    check(times(next.result) == listOf(first + 3 * ReplayClock.MINUTE_MS))
    val context = post(symbol, "context") { put("before", first); put("lookbackMonths", 3); put("timeframeMinutes", 60) }
    check(context.status == 200 && context.result?.get("context") is JSONArray) { "timeframe changes re-aggregate the lookback" }

    val ceiling = ms("2023-06-01T05:00:00Z") // midnight UTC−5
    val minute = ReplayClock.MINUTE_MS
    store.bars = listOf(Candle(ceiling - 2 * minute), Candle(ceiling - minute), Candle(ceiling), Candle(ceiling + 10 * minute))
    val boundaryOpen = post(symbol, "open") { put("date", "2023-05-31"); put("time", "23:58") }
    check(times(boundaryOpen.result) == listOf(ceiling - 2 * minute, ceiling - minute)) { "opening never seeds the reserved day" }
    val reservedOpen = post(symbol, "open") { put("date", "2023-06-01"); put("time", "00:00") }
    check(reservedOpen.result?.get("found") == false) { "the reserved day cannot be opened" }
    val finalStep = post(symbol, "next") { put("after", ceiling - 2 * minute); put("timeframeMinutes", 1) }
    check(times(finalStep.result) == listOf(ceiling - minute))
    val noSingle = post(symbol, "next") { put("after", ceiling - minute); put("timeframeMinutes", 1) }
    check(noSingle.result?.get("found") == false && times(noSingle.result).isEmpty())
    // This five-hour bucket straddles the reservation; do not synthesize the
    // preceding hour using a future reserved-day candle when next is at ceiling.
    val noBurst = post(symbol, "next") { put("after", ceiling - minute); put("timeframeMinutes", 300); put("steps", 5) }
    check(noBurst.result?.get("found") == false && times(noBurst.result).isEmpty()) { "a burst must stop before reading a reserved bar" }
    store.bars = listOf(Candle(ceiling), Candle(ceiling + minute))
    val skipsToReserved = post(symbol, "open") { put("date", "2023-05-31"); put("time", "23:59") }
    check(skipsToReserved.result?.get("found") == false) { "a gap must not skip a requested date into the reserved day" }

    val base = ms("2023-05-01T05:00:00Z")
    store.bars = (0..4).map { Candle(base + it * minute) } + Candle(ceiling)
    JournalResolver.batches.clear()
    val whole = post(symbol, "next") { put("after", base + 2 * minute); put("timeframeMinutes", 5) }
    check(times(whole.result) == (0..4).map { base + it * minute }) { "mid-bucket steps still return the complete chart bucket" }
    check(JournalResolver.batches.single().map { it.time } == listOf(base + 3 * minute, base + 4 * minute)) {
        "a newly opened journal trade must not be settled against earlier bars in the bucket"
    }

    store.bars = listOf(0, 1, 2, 10, 11).map { Candle(base + it * minute) } + Candle(ceiling)
    JournalResolver.batches.clear()
    val burstGap = post(symbol, "next") { put("after", base); put("timeframeMinutes", 1); put("positionOpen", true); put("steps", 10) }
    check(burstGap.result?.get("gap") == true && times(burstGap.result) == listOf(base + minute, base + 2 * minute)) {
        "a burst returns the safely revealed candles before withholding the gap"
    }
    check(JournalResolver.batches.single().map { it.time } == listOf(base + minute, base + 2 * minute))
    val resume = post(symbol, "next") { put("after", base + 2 * minute); put("timeframeMinutes", 1); put("positionOpen", true); put("allowGap", true); put("steps", 10) }
    check(times(resume.result) == listOf(base + 10 * minute, base + 11 * minute))

    // Missing interior or trailing minutes must not be fabricated, sent to
    // journal settlement, or used as a cursor that hides a later gap.
    store.bars = listOf(0, 1, 3).map { Candle(base + it * minute) } + Candle(ceiling)
    JournalResolver.batches.clear()
    val blockedHole = post(symbol, "next") { put("after", base); put("timeframeMinutes", 5); put("positionOpen", true) }
    check(blockedHole.result?.get("gap") == true && times(blockedHole.result).isEmpty())
    val allowedHole = post(symbol, "next") { put("after", base); put("timeframeMinutes", 5); put("positionOpen", true); put("allowGap", true) }
    check(times(allowedHole.result) == listOf(0, 1, 3).map { base + it * minute }) { "no synthetic interior or tail bars" }
    check(JournalResolver.batches.single().map { it.time } == listOf(1, 3).map { base + it * minute })

    store.bars = listOf(0, 1, 2, 3, 5, 6, 7, 8, 9).map { Candle(base + it * minute) } + Candle(ceiling)
    JournalResolver.batches.clear()
    val trailingGap = post(symbol, "next") { put("after", base); put("timeframeMinutes", 5); put("positionOpen", true); put("steps", 2) }
    check(trailingGap.result?.get("gap") == true && times(trailingGap.result) == (0..3).map { base + it * minute }) {
        "burst pauses at a missing bucket tail before revealing the next bucket"
    }
    check(JournalResolver.batches.single().map { it.time } == (1..3).map { base + it * minute })
    val resumeTrailing = post(symbol, "next") { put("after", base + 3 * minute); put("timeframeMinutes", 5); put("positionOpen", true); put("allowGap", true) }
    check(times(resumeTrailing.result) == (5..9).map { base + it * minute })

    check(post(symbol, "open") { put("date", "not-a-date") }.status == 400)
    check(post(symbol, "download") { put("period", "bad") }.status == 400)
    check(post(symbol, "download") { put("period", "2020") }.status == 200)
    check(getProgress(symbol).result?.get("active") == false)
    check((post(symbol, "periods").result?.get("periods") as JSONArray).values == listOf("2021"))
    check(getProgress(symbol).result?.get("active") == false)
    println("OK — history routes: reserved-day open/steps/bursts, whole buckets, settlement, gap handling and download")
}
