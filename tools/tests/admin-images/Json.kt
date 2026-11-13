package org.json
class JSONArray() {
    private val items = mutableListOf<Long>()
    constructor(values: Collection<*>) : this() { values.forEach { items.add((it as Number).toLong()) } }
    fun put(value: Any): JSONArray { items.add((value as Number).toLong()); return this }
    fun length() = items.size
    fun getLong(index: Int) = items[index]
    override fun toString() = items.joinToString(",")
}
class JSONObject(raw: String = "{}") {
    private val values = linkedMapOf<String, JSONArray>()
    init {
        if (raw != "{}" && raw.isNotEmpty()) raw.split("|").filter { it.isNotEmpty() }.forEach { entry ->
            val pieces = entry.split(":", limit = 2)
            values[pieces[0]] = JSONArray(if (pieces.size < 2 || pieces[1].isEmpty()) emptyList<Long>() else pieces[1].split(",").map { it.toLong() })
        }
    }
    fun optJSONArray(key: String): JSONArray? = values[key]
    fun put(key: String, value: Any): JSONObject { values[key] = value as JSONArray; return this }
    fun remove(key: String) = values.remove(key)
    fun length() = values.size
    override fun toString() = if (values.isEmpty()) "{}" else values.entries.joinToString("|") { "${it.key}:${it.value}" }
}
