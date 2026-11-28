package com.pricealert.dossier.backtest
import com.pricealert.dossier.data.local.Candle
import java.io.File
class HistDataPeriodUnavailable(message:String): java.io.IOException(message)
class HistDataHttpException(val code:Int): java.io.IOException()
object HistDataProtocol {
 fun supported(symbol:String)=symbol=="XAUUSD"
 fun providerSymbol(symbol:String):String?=if(symbol=="OANDA:XAUUSD") "XAUUSD" else null
}
class HistDataDownload {
 fun availablePeriods(symbol:String, progress:(String)->Unit={}, cancel:()->Unit):List<String> { cancel(); progress("Catalog ready"); return listOf("2020","2021") }
 fun download(symbol:String, period:String, file:File, progress:(String)->Unit={}, cancel:()->Unit) {cancel();progress("Receiving $period");file.writeText("fixture")}
}
class HistDataStore {
 var bars=listOf(Candle(1577854800000),Candle(1577854980000),Candle(1577941200000))
 val saved=mutableSetOf<String>()
 fun first(symbol:String)=bars.firstOrNull()
 fun last(symbol:String)=bars.lastOrNull()
 fun atOrAfter(symbol:String,start:Long)=bars.firstOrNull {it.time>=start}
 fun next(symbol:String,start:Long)=bars.firstOrNull {it.time>start}
 fun window(symbol:String,time:Long,limit:Int)=bars.filter{it.time<=time}.takeLast(limit)
 fun range(symbol:String,after:Long,until:Long,limit:Int)=bars.filter{it.time>after && it.time<until}.take(limit)
 fun aggregate(symbol:String,from:Long,until:Long,minutes:Int)=aggregateRevealed(bars.filter{it.time>=from && it.time<until},minutes)
 fun downloaded(symbol:String,period:String)=period in saved
 fun importArchive(symbol:String,period:String,file:File,progress:(Int)->Unit={},repeats:(Int)->Unit={},cancel:()->Unit) {cancel();saved.add(period);progress(1)}
 companion object { val store=HistDataStore(); fun instance(app:Any)=store }
}
