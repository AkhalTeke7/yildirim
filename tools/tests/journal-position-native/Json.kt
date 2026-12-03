package org.json

/**
 * Just enough of Android's `org.json` to compile and run the production
 * `JournalPositionBoxes.kt` codec.
 *
 * The journal stores its boxes as JSON text, so the encoder has to run for the
 * group test to see what would be written. Parsing text back is not exercised
 * here — `tools/tests/check-journal-multi-position.py` ports that round trip —
 * so the text constructor refuses rather than pretending.
 */
class JSONArray {
    private val items = mutableListOf<Any?>()

    constructor()

    constructor(items: Collection<Any?>) {
        this.items.addAll(items)
    }

    constructor(raw: String) {
        throw UnsupportedOperationException("JSON text is not parsed by this harness: $raw")
    }

    fun length(): Int = items.size

    fun put(value: Any?): JSONArray {
        items.add(value)
        return this
    }

    fun optJSONObject(index: Int): JSONObject? = items.getOrNull(index) as? JSONObject

    override fun toString(): String = items.joinToString(",", "[", "]") { JSONObject.render(it) }
}

class JSONObject {
    private val values = LinkedHashMap<String, Any?>()

    fun put(key: String, value: Double): JSONObject {
        values[key] = value
        return this
    }

    fun put(key: String, value: Long): JSONObject {
        values[key] = value
        return this
    }

    fun put(key: String, value: Boolean): JSONObject {
        values[key] = value
        return this
    }

    fun put(key: String, value: Any?): JSONObject {
        values[key] = value
        return this
    }

    fun optDouble(key: String): Double = (values[key] as? Number)?.toDouble() ?: Double.NaN

    fun optLong(key: String): Long = optLong(key, 0L)

    fun optLong(key: String, fallback: Long): Long = (values[key] as? Number)?.toLong() ?: fallback

    fun optBoolean(key: String, fallback: Boolean): Boolean = values[key] as? Boolean ?: fallback

    fun optString(key: String, fallback: String): String = values[key] as? String ?: fallback

    override fun toString(): String =
        values.entries.joinToString(",", "{", "}") { (key, value) -> "\"$key\":${render(value)}" }

    companion object {
        val NULL: Any = Any()

        internal fun render(value: Any?): String = when (value) {
            null, NULL -> "null"
            is Number -> value.toString()
            is Boolean -> value.toString()
            is String -> "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
            is JSONArray -> value.toString()
            is JSONObject -> value.toString()
            else -> "\"$value\""
        }
    }
}
