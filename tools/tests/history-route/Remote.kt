package com.pricealert.dossier.remote
import com.pricealert.dossier.data.local.Candle
import io.ktor.server.application.ApplicationCall
import io.ktor.http.HttpStatusCode
import org.json.JSONObject
import org.json.JSONArray
import java.io.File
class App {
 val cacheDir=File(System.getProperty("java.io.tmpdir"))
 val journal=com.pricealert.dossier.data.journal.JournalRepository()
}
class ServerDeps { val app=App() }
class PairMeta(val symbol:String)
val TRACKED_PAIRS=listOf(PairMeta("OANDA:XAUUSD"), PairMeta("OANDA:BTCUSD"))
object Limits { const val NAME=128 }
object RemoteJson { fun candle(c:Candle)=JSONObject().put("t",c.time).put("c",c.close) }
fun <T> jsonArray(data:List<T>, f:(T)->JSONObject)=JSONArray(data.map(f))
suspend fun ApplicationCall.require(deps:ServerDeps):Any? { if (!auth) { status=401; error="unauthorized"; return null }; return Any() }
suspend fun ApplicationCall.fail(s:HttpStatusCode,m:String){status=s.value;error=m}
suspend fun ApplicationCall.json(o:JSONObject){result=o}
suspend fun ApplicationCall.bodyObject()=body
fun ApplicationCall.query(name:String)=params[name]
fun JSONObject.text(key:String,max:Int)=optString(key).take(max)
