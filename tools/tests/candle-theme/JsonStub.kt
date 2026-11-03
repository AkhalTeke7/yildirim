package org.json
// Only used to compile the production model for the preset tests; no JSON calls.
class JSONObject(raw: String? = null) {
    fun put(key: String, value: Any?): JSONObject = this
    fun optLong(key: String, fallback: Long) = fallback
    fun optBoolean(key: String, fallback: Boolean) = fallback
}
