package org.json

// Enough of Android's JSON API for the filter fixtures. No Android dependencies
// are needed to exercise the production strategy/search/ordering functions.
class JSONArray {
    private val values = mutableListOf<Any?>()
    constructor()
    constructor(raw: String) {
        require(raw.trim().startsWith("[") && raw.trim().endsWith("]"))
        Regex("\"([^\"]*)\"").findAll(raw).forEach { values.add(it.groupValues[1]) }
    }
    constructor(items: Collection<*>) { values.addAll(items) }
    fun length(): Int = values.size
    fun optString(index: Int): String = values.getOrNull(index) as? String ?: ""
    fun optJSONObject(index: Int): JSONObject? = values.getOrNull(index) as? JSONObject
    fun put(value: Any?): JSONArray { values.add(value); return this }
}
class JSONObject {
    private val values = mutableMapOf<String, Any?>()
    fun put(key: String, value: Any?): JSONObject { values[key] = value; return this }
    fun optString(key: String, fallback: String = ""): String = values[key] as? String ?: fallback
    fun optInt(key: String, fallback: Int): Int = values[key] as? Int ?: fallback
}
