package com.pricealert.dossier.backtest
import com.pricealert.dossier.data.local.Candle
import java.time.Instant
fun runAggregationTest() {
    val t = Instant.parse("2000-05-30T22:27:00Z").toEpochMilli()
    val a = Candle(t, 1.0, 2.0, 0.9, 1.5, 0.0)
    val b = Candle(t+60_000, 1.5, 2.5, 1.0, 2.0, 0.0)
    val incomplete = aggregateRevealed(listOf(a),3)
    check(incomplete.size == 1 && incomplete[0].close == 1.5)
    val both = aggregateRevealed(listOf(a,b),3)
    check(both.size == 1 && both[0].close == 2.0 && both[0].high == 2.5)
    val fourHours = aggregateRevealed(listOf(a),240)
    check(fourHours.single().time == Instant.parse("2000-05-30T21:00:00Z").toEpochMilli()) // 16:00 EST
    val twoMinutes = aggregateRevealed(listOf(a),2)
    check(twoMinutes.single().time == Instant.parse("2000-05-30T22:26:00Z").toEpochMilli())
    val daily = aggregateRevealed(listOf(a),1440)
    check(daily.single().time == Instant.parse("2000-05-30T05:00:00Z").toEpochMilli()) // 00:00 EST
    check(runCatching { aggregateRevealed(listOf(a), 7) }.isFailure)
    // Context and a fresh M1 chunk can share one partial bucket; it is merged.
    val context = listOf(Candle(t, 1.0, 1.6, 0.9, 1.4, 0.0))
    val merged = replayChartCandles(context, listOf(a,b), 3)
    check(merged.size == 1 && merged[0].high == 2.5 && merged[0].close == 2.0)
    check(mergeAggregated(emptyList(), both).size == 1)
    println("OK — higher timeframes aggregate only revealed M1 bars, support every main-chart interval and merge shared buckets")
}
