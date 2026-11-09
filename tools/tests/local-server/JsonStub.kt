package org.json

class JSONArray(items: Collection<Any?> = emptyList()) {
    private val list = items.toMutableList()
    fun put(value: Any?): JSONArray { list.add(value); return this }
    fun length(): Int = list.size
}

class JSONObject {
    private val map = linkedMapOf<String, Any?>()
    fun put(key: String, value: Any?): JSONObject { map[key] = value; return this }
    companion object {
        val NULL: Any = Any()
    }
}
