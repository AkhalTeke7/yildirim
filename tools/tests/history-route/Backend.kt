package com.pricealert.dossier.backtest
import java.io.File
class Candle(val time:Long, val close:Double=100.0)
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
 val bars=listOf(Candle(1577854800000),Candle(1577854980000))
 val saved=mutableSetOf<String>()
 fun first(symbol:String)=bars.firstOrNull()
 fun atOrAfter(symbol:String,start:Long)=bars.firstOrNull {it.time>=start}
 fun next(symbol:String,start:Long)=bars.firstOrNull {it.time>start}
 fun window(symbol:String,time:Long,limit:Int)=bars.filter{it.time<=time}.takeLast(limit)
 fun downloaded(symbol:String,period:String)=period in saved
 fun importArchive(symbol:String,period:String,file:File,progress:(Int)->Unit={},cancel:()->Unit) {cancel();saved.add(period);progress(1)}
 companion object { val store=HistDataStore(); fun instance(app:Any)=store }
}
