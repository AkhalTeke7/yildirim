package com.pricealert.dossier.backtest
import com.pricealert.dossier.data.local.Candle
import java.io.File
class HistDataPeriodUnavailable(message:String): java.io.IOException(message)
class HistDataHttpException(val code:Int): java.io.IOException()
object HistDataProtocol {
 fun supported(symbol:String)=symbol=="XAUUSD"
 fun providerSymbol(symbol:String):String?=if(symbol=="OANDA:XAUUSD") "XAUUSD" else null
}
object ReplayClock {
 const val MINUTE_MS=60000L
 const val SEED_BARS=6
 const val LOOKBACK_MONTHS=3
 const val MAX_LOOKBACK_MONTHS=12
 const val CONTEXT_MAX_BARS=5000
 val SUPPORTED_MINUTES=setOf(1,2,3,5,10,15,30,45,60,120,180,240,300,1440)
 fun normalize(minutes:Int)=if(minutes in SUPPORTED_MINUTES) minutes else 1
 fun bucketStart(time:Long,minutes:Int):Long { val span=minutes*MINUTE_MS; val off=5*3600000L; return Math.floorDiv(time-off,span)*span+off }
 fun bucketEnd(time:Long,minutes:Int)=bucketStart(time,minutes)+minutes*MINUTE_MS
 fun lookbackStart(start:Long,months:Int)=start-months.coerceIn(1,MAX_LOOKBACK_MONTHS)*30L*24*3600000L
}
fun aggregateRevealed(bars:List<Candle>,minutes:Int)=bars
class HistDataDownload {
 fun availablePeriods(symbol:String, progress:(String)->Unit={}, cancel:()->Unit):List<String> { cancel(); progress("Catalog ready"); return listOf("2020","2021") }
 fun download(symbol:String, period:String, file:File, progress:(String)->Unit={}, cancel:()->Unit) {cancel();progress("Receiving $period");file.writeText("fixture")}
}
class HistDataStore {
 val bars=listOf(Candle(1577854800000),Candle(1577854980000))
 val saved=mutableSetOf<String>()
 fun first(symbol:String)=bars.firstOrNull()
 fun last(symbol:String)=bars.lastOrNull()
 fun atOrAfter(symbol:String,start:Long)=bars.firstOrNull {it.time>=start}
 fun next(symbol:String,start:Long)=bars.firstOrNull {it.time>start}
 fun window(symbol:String,time:Long,limit:Int)=bars.filter{it.time<=time}.takeLast(limit)
 fun range(symbol:String,after:Long,until:Long,limit:Int)=bars.filter{it.time>after && it.time<until}.take(limit)
 fun aggregate(symbol:String,from:Long,until:Long,minutes:Int)=aggregateRevealed(bars.filter{it.time>=from && it.time<until},minutes)
 fun downloaded(symbol:String,period:String)=period in saved
 fun importArchive(symbol:String,period:String,file:File,progress:(Int)->Unit={},cancel:()->Unit) {cancel();saved.add(period);progress(1)}
 companion object { val store=HistDataStore(); fun instance(app:Any)=store }
}
