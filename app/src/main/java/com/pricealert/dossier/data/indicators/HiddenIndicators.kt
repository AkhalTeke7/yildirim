package com.pricealert.dossier.data.indicators

import org.json.JSONObject

/**
 * Which indicators are switched off on a given chart, stored per
 * `symbol|interval`.
 *
 * Hiding an overlay is a *chart* decision, not a property of the attachment, and
 * it has to outlive the screen it was made on: the trader hides an indicator,
 * taps another tab, and expects it to still be off when they come back. Keeping
 * the state here (one JSON object in settings) gives the phone and the dashboard
 * a single answer instead of two in-memory sets that disagree.
 */
object HiddenIndicators {

    /** The scope key for a chart. Timeframe-specific, like the attachments. */
    fun scope(symbol: String, interval: String): String =
        "${symbol.trim()}|${interval.trim()}"

    /** Ids hidden on one chart. Never throws: a corrupt map reads as "nothing hidden". */
    fun idsFor(json: String?, symbol: String, interval: String): Set<String> {
        val all = parse(json)
        val list = all.optJSONArray(scope(symbol, interval)) ?: return emptySet()
        val out = LinkedHashSet<String>(list.length())
        for (index in 0 until list.length()) {
            list.optString(index).takeIf { it.isNotBlank() }?.let { out += it }
        }
        return out
    }

    /**
     * A copy of [json] with one chart's hidden set replaced. An empty set drops
     * the scope entirely, so the stored map never grows stale empty arrays.
     */
    fun withIds(json: String?, symbol: String, interval: String, ids: Set<String>): String {
        val all = parse(json)
        val key = scope(symbol, interval)
        val clean = ids.filter { it.isNotBlank() }.distinct()
        if (clean.isEmpty()) all.remove(key) else all.put(key, org.json.JSONArray(clean))
        return all.toString()
    }

    /** Hides or shows one attachment without disturbing any other chart. */
    fun setHidden(json: String?, symbol: String, interval: String, id: String, hidden: Boolean): String {
        val current = idsFor(json, symbol, interval).toMutableSet()
        if (hidden) current += id else current -= id
        return withIds(json, symbol, interval, current)
    }

    private fun parse(json: String?): JSONObject =
        runCatching { JSONObject(json?.takeIf { it.isNotBlank() } ?: "{}") }.getOrElse { JSONObject() }
}
