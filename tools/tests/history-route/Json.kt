package org.json
class JSONObject {
    private val values = mutableMapOf<String, Any?>()
    fun put(k:String,v:Any?):JSONObject { values[k]=v; return this }
    fun optLong(k:String, fallback:Long=0L):Long = (values[k] as? Number)?.toLong() ?: fallback
    fun optInt(k:String, fallback:Int=0):Int = (values[k] as? Number)?.toInt() ?: fallback
    fun optBoolean(k:String, fallback:Boolean=false):Boolean = values[k] as? Boolean ?: fallback
    fun has(k:String)=values.containsKey(k)
    fun get(k:String):Any?=values[k]
    fun optString(k:String)=values[k] as? String ?: ""
    companion object { val NULL=Any() }
}
class JSONArray(val values:List<*>) { constructor(): this(emptyList<Any>()) }
