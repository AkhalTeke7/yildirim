package io.ktor.server.application
import org.json.JSONObject
class ApplicationCall(val auth:Boolean=true, val params:Map<String,String> = emptyMap(), val body:JSONObject=JSONObject()) {
 var result:JSONObject?=null; var error:String?=null; var status:Int=200
}
