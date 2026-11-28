package com.pricealert.dossier.ui.markets

import com.pricealert.dossier.backtest.*
import com.pricealert.dossier.data.journal.JournalRepository
import com.pricealert.dossier.data.journal.JournalResolver
import com.pricealert.dossier.data.local.Candle
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

private fun ms(value: String) = Instant.parse(value).toEpochMilli()
private fun bar(time: Long) = Candle(time, 100.0, 100.0, 100.0, 100.0)
private suspend fun until(test: () -> Boolean) { withTimeout(5000) { while (!test()) delay(5) } }

fun main() = runBlocking {
    val zone = ZoneOffset.ofHours(-5)
    for (day in listOf("2023-01-01", "2023-01-30", "2023-01-31", "2024-02-29", "2023-08-31")) {
        for (hour in listOf(0, 1, 23)) for (months in 1..12) {
            val oldest = LocalDate.parse(day).atTime(hour, 0).toInstant(zone).toEpochMilli()
            val earliest = ReplayClock.earliestStartWithLookback(oldest, months)
            check(ReplayClock.hasPriorCoverage(oldest, earliest, months)) { "earliest start must have coverage: $day/$hour/$months" }
            check(!ReplayClock.hasPriorCoverage(oldest, earliest - ReplayClock.DAY_MS, months)) { "the previous day must not qualify" }
        }
    }
    check(ReplayClock.earliestStartWithLookback(ms("2023-01-31T05:00:00Z"), 3) == ms("2023-05-01T05:00:00Z"))
    check(ReplayClock.reservedDayStart(ms("2023-06-01T04:59:00Z")) == ms("2023-05-31T05:00:00Z"))
    check(ReplayClock.reservedDayStart(ms("2023-06-01T05:00:00Z")) == ms("2023-06-01T05:00:00Z"))

    val minute = ReplayClock.MINUTE_MS
    val oldest = ms("2023-01-01T05:00:00Z")
    val base = ms("2023-05-20T18:40:00Z")
    val ceiling = ms("2023-06-01T05:00:00Z")
    val store = HistDataStore().apply { bars = listOf(bar(oldest)) + (0..12).map { bar(base + it * minute) } + bar(ceiling) }
    val state = ChartReplayState("XAUUSD", store, File(System.getProperty("java.io.tmpdir")), JournalRepository())
    // The prompt offers a start and an inclusive end date, exactly like the web panel.
    state.startDate = "2023-05-20"; state.startTime = "13:40"; state.endDate = "2023-05-31"
    state.open(this); until { !state.busy }; check(state.active && state.candles.size == 6)
    state.openTrade(SimSide.LONG, 2); check(state.position != null)
    state.setTimeframe(this, 5); yield(); until { state.timeframe == 5 && !state.busy }
    JournalResolver.batches.clear()
    check(state.advance()) { "a timeframe change must not reprocess an already revealed minute" }
    check(state.position?.lastProcessedTime == base + 9 * minute)
    check(state.candles.map { it.time } == (0..9).map { base + it * minute }) { "revealed tape stays ordered and unique" }
    check(state.chartCandles.size == 2)
    check(JournalResolver.batches.single().map { it.time } == (6..9).map { base + it * minute })

    val boundaryStore = HistDataStore().apply { bars = listOf(bar(oldest), bar(ceiling - 2 * minute), bar(ceiling - minute), bar(ceiling)) }
    val boundary = ChartReplayState("XAUUSD", boundaryStore, File(System.getProperty("java.io.tmpdir")))
    boundary.startDate = "2023-05-31"; boundary.startTime = "23:58"; boundary.endDate = "2023-05-31"
    boundary.setTimeframe(this, 300)
    boundary.open(this); until { !boundary.busy }
    check(boundary.active && boundary.candles.map { it.time } == listOf(ceiling - 2 * minute, ceiling - minute))
    check(!boundary.advance() && boundary.candles.all { it.time < ceiling }) { "no reserved-day seed or fabricated burst" }

    val gapStore = HistDataStore().apply { bars = listOf(bar(oldest)) + (0..5).map { bar(base + it * minute) } + bar(base + 10 * minute) + bar(ceiling) }
    val gap = ChartReplayState("XAUUSD", gapStore, File(System.getProperty("java.io.tmpdir")))
    gap.startDate = "2023-05-20"; gap.startTime = "13:40"; gap.endDate = "2023-05-31"
    gap.open(this); until { !gap.busy }
    gap.openTrade(SimSide.LONG, 2)
    check(!gap.advance() && gap.pendingGap && gap.candles.last().time == base + 5 * minute)
    check(gap.advance(allowOpenPositionGap = true))
    gap.closeTrade(); check(gap.uncertainCount == 1) { "a trade continued across a gap is marked uncertain" }

    val holeStore = HistDataStore().apply {
        bars = listOf(bar(oldest)) + (0..7).map { bar(base + it * minute) } +
            (10..14).map { bar(base + it * minute) } + bar(ceiling)
    }
    val hole = ChartReplayState("XAUUSD", holeStore, File(System.getProperty("java.io.tmpdir")), JournalRepository())
    hole.startDate = "2023-05-20"; hole.startTime = "13:40"; hole.endDate = "2023-05-31"
    hole.open(this); until { !hole.busy }
    hole.setTimeframe(this, 5); yield(); until { hole.timeframe == 5 && !hole.busy }
    hole.openTrade(SimSide.LONG, 2)
    JournalResolver.batches.clear()
    check(hole.advance())
    check(hole.candles.last().time == base + 7 * minute) { "a partial bucket has no invented trailing candles" }
    check(JournalResolver.batches.single().map { it.time } == (6..7).map { base + it * minute })
    check(!hole.advance() && hole.pendingGap) { "the missing tail remains detectable at the next bucket" }
    check(hole.advance(allowOpenPositionGap = true))
    hole.closeTrade(); check(hole.uncertainCount == 1)

    // The chosen end date bounds the session: the replay stops at the end of that
    // UTC−5 day even though newer bars are downloaded.
    val shortStore = HistDataStore().apply { bars = listOf(bar(oldest)) + (0..12).map { bar(base + it * minute) } + bar(ceiling) }
    val short = ChartReplayState("XAUUSD", shortStore, File(System.getProperty("java.io.tmpdir")))
    short.startDate = "2023-05-20"; short.startTime = "13:40"
    short.endDate = "2023-05-19"
    short.open(this); until { !short.busy }
    check(!short.active && short.message.contains("end date")) { "an end date before the start is refused" }
    short.endDate = "2023-05-20"
    short.open(this); until { !short.busy }
    check(short.active) { "the session opens inside the chosen day" }
    var steps = 0
    while (short.advance() && steps < 200) steps++
    check(short.candles.all { it.time < ms("2023-05-21T05:00:00Z") }) { "the end date is inclusive and never passed" }

    HistDataDownload.started = false; HistDataDownload.blockCatalog = true
    val download = ChartReplayState("XAUUSD", store, File(System.getProperty("java.io.tmpdir")))
    download.toggleDownload(this); until { HistDataDownload.started }
    download.stopDownload()
    check(download.stopping && download.downloading && download.busy) { "a second download is blocked during cleanup" }
    until { !download.downloading && !download.busy }
    check(!download.stopping && download.available && download.firstBarMs == oldest && download.lastBarMs == ceiling)
    HistDataDownload.blockCatalog = false
    download.toggleDownload(this); until { !download.downloading && !download.busy }
    println("OK — native replay clock, opening, timeframe overlap, reserved day, gap and cancellation against JVM stubs")
}
