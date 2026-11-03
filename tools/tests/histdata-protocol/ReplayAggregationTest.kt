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
    check(runCatching { aggregateRevealed(listOf(a), 2) }.isFailure)
    println("OK — higher timeframe aggregation reveals no future M1 bars and uses fixed EST buckets")
}
