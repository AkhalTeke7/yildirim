package com.pricealert.dossier.data.ai

import org.json.JSONObject

/** Model-output protocol only; callers still enforce user intent and write permissions. */
internal object ToolProtocol {
    data class Invocation(val name: String, val args: JSONObject, val start: Int, val end: Int)
    private val callHeader = Regex("(?im)^[ \\t]*(?:```[ \\t]*)?call:[ \\t]*([a-zA-Z_*][a-zA-Z0-9_*]*)[ \\t]*")
    private val jsonHeader = Regex("(?m)^[ \\t]*(?:```(?:tool|json)?[ \\t]*\\n?[ \\t]*)?\\{")

    /** Balanced JSON, not a lazy brace regex: Pine source can itself contain braces/quotes. */
    private fun jsonEnd(text: String, start: Int): Int? {
        if (text.getOrNull(start) != '{') return null
        var depth = 0
        var quoted = false
        var escaped = false
        for (i in start until text.length) {
            val c = text[i]
            if (quoted) {
                if (escaped) escaped = false else if (c == '\\') escaped = true else if (c == '"') quoted = false
            } else when (c) {
                '"' -> quoted = true
                '{' -> depth++
                '}' -> { depth--; if (depth == 0) return i + 1 }
            }
        }
        return null
    }

    fun invocations(text: String, allowed: Set<String>): List<Invocation> {
        val found = mutableListOf<Invocation>()
        for (header in callHeader.findAll(text)) {
            val name = header.groupValues[1].replace('*', '_')
            if (name !in allowed) continue
            val start = header.range.last + 1
            val end = jsonEnd(text, start) ?: continue
            val args = runCatching { JSONObject(text.substring(start, end)) }.getOrNull() ?: continue
            found += Invocation(name, args, header.range.first, end)
        }
        for (header in jsonHeader.findAll(text)) {
            val start = header.range.last
            val end = jsonEnd(text, start) ?: continue
            val obj = runCatching { JSONObject(text.substring(start, end)) }.getOrNull() ?: continue
            val name = obj.optString("tool")
            if (name !in allowed) continue
            found += Invocation(name, obj.optJSONObject("args") ?: JSONObject(), header.range.first, end)
        }
        return found.distinctBy { it.start }.sortedBy { it.start }
    }

    fun attempted(text: String): Boolean = callHeader.containsMatchIn(text) ||
        Regex("```tool\\b|(?m)^\\s*\\{\\s*\"tool\"", RegexOption.IGNORE_CASE).containsMatchIn(text)

    fun clean(text: String, allowed: Set<String>): String {
        var result = text
        for (call in invocations(text, allowed).asReversed()) {
            var end = call.end
            val tail = text.substring(end)
            val close = Regex("^[ \\t]*\\n?[ \\t]*```").find(tail)
            if (close != null) end += close.value.length
            result = result.removeRange(call.start, end)
        }
        return result.trim()
    }
}
