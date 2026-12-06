package com.pricealert.dossier.remote
import com.pricealert.dossier.data.local.Candle
fun main() {
 val a = Candle(60000, 10.0, 12.0, 9.0, 11.0, 1.0)
 check(replayIndicatorInputError(listOf(a, a.copy(time=120000))) == null)
 for (bad in listOf(emptyList(), List(10001){a}, listOf(a,a), listOf(a,a.copy(time=0)),
  listOf(a.copy(open=Double.NaN)), listOf(a.copy(high=10.5)), listOf(a.copy(low=12.0)),
  listOf(a.copy(volume = -1.0)), listOf(a.copy(time = -1)), listOf(a.copy(close = Double.POSITIVE_INFINITY)))) {
   check(replayIndicatorInputError(bad) != null)
 }
 println("OK — replay indicator bounds, finite OHLCV, ordering, duplicates and malformed candles fail closed")
}
