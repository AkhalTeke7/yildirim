package com.pricealert.dossier.remote
import io.ktor.server.routing.Route
import io.ktor.server.routing.Handler
import io.ktor.server.application.ApplicationCall
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.json.JSONArray
import com.pricealert.dossier.backtest.HistDataStore

fun main() = runBlocking {
 val route=Route();route.testHistoryRoutes(ServerDeps())
 suspend fun get(symbol:String,auth:Boolean=true):ApplicationCall { val c=ApplicationCall(auth,mapOf("symbol" to symbol));route.gets.getValue("history").invoke(Handler(c));return c }
 suspend fun getProgress(symbol:String,auth:Boolean=true):ApplicationCall { val c=ApplicationCall(auth,mapOf("symbol" to symbol));route.gets.getValue("history/progress").invoke(Handler(c));return c }
 suspend fun post(symbol:String,action:String,extra:JSONObject.()->Unit={}):ApplicationCall {val body=JSONObject().put("symbol",symbol).put("action",action).apply(extra);val c=ApplicationCall(body=body);route.posts.getValue("history").invoke(Handler(c));return c}
 val symbol="OANDA:XAUUSD"
 check(get(symbol,false).status==401)
 check(get("OANDA:BTCUSD").status==400)
 check(get(symbol).result?.get("available")==true)
 check(getProgress(symbol,false).status==401)
 check(getProgress(symbol).result?.get("active")==false)
 val open=post(symbol,"open"){put("date","2020-01-01");put("time","00:00");put("lookbackMonths",3);put("timeframeMinutes",60)}
 check(open.status==200 && open.result?.get("found")==true)
 val opened=(open.result?.get("candles") as JSONArray).values;check(opened.size>=1,"the chosen minute seeds the replay")
 check(open.result?.get("context") is JSONArray,"the phone preloads aggregated context")
 check((open.result?.get("end") as Number).toLong()>0,"the session end comes from the newest stored bar")
 val first=HistDataStore.store.bars.first().time
 val gap=post(symbol,"next"){put("after",first);put("timeframeMinutes",1);put("positionOpen",true)}
 check(gap.result?.get("gap")==true && (gap.result?.get("candles") as JSONArray).values.isEmpty())
 val next=post(symbol,"next"){put("after",first);put("timeframeMinutes",1);put("positionOpen",true);put("allowGap",true)}
 check((next.result?.get("candles") as JSONArray).values.size==1)
 val context=post(symbol,"context"){put("before",first);put("lookbackMonths",3);put("timeframeMinutes",60)}
 check(context.status==200 && context.result?.get("context") is JSONArray,"timeframe changes re-aggregate the lookback")
 check(post(symbol,"open"){put("date","not-a-date")}.status==400)
 check(post(symbol,"download"){put("period","bad")}.status==400)
 check(post(symbol,"download"){put("period","2020")}.status==200)
 check(getProgress(symbol).result?.get("active")==false)
 check((post(symbol,"periods").result?.get("periods") as JSONArray).values==listOf("2021"))
 check(getProgress(symbol).result?.get("active")==false)
 println("OK — extracted authenticated history routes, lookback context, one-candle steps, gap privacy, download and invalid input")
}
