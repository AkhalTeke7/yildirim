package com.pricealert.dossier.backtest
import com.pricealert.dossier.data.local.Candle
fun main() {
 val bar=Candle(1000,100.0,102.0,99.0,101.0)
 val long=openSimPosition(SimSide.LONG,bar.close,bar.time,10.0,95.0,110.0,SimCosts(1.0,2.0))
 val short=openSimPosition(SimSide.SHORT,bar.close,bar.time,10.0,110.0,90.0,SimCosts(1.0,2.0))
 val bars=listOf(Candle(2000,100.0,111.0,94.0,100.0),Candle(2000,92.0,105.0,90.0,100.0),Candle(2000,100.0,105.0,99.0,104.0))
 listOf(long to bars[0],short to bars[0],long to bars[1],long to bars[2]).forEach { (p,b) ->
   val result=advanceSimPosition(p,b)
   val trade=if(result is SimStep.Closed) result.trade else closeSimPosition((result as SimStep.Open).position,b.close,b.time).trade
   println("${trade.reason}|${trade.exitPrice}|${trade.netQuote}")
 }
}
