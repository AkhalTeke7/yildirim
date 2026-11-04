package com.pricealert.dossier.data.local

import android.content.Context
import com.pricealert.dossier.data.EconEvent
import org.json.JSONArray
import org.json.JSONObject

/** Existing native calendar preferences, shared with Remote Access (no second store). */
class NewsEventCache(context: Context) {
    private val preferences = context.getSharedPreferences("news_events_cache", Context.MODE_PRIVATE)

    // Preserve the native v2 keys, including rows saved by older app versions.
    fun key(from: Long): String = "v2_week_$from"
    fun contains(from: Long): Boolean = preferences.contains(key(from))
    fun savedAt(from: Long): Long = preferences.getLong("${key(from)}_savedAt", 0L)

    fun read(from: Long, to: Long): List<EconEvent> = runCatching {
        val rows = JSONArray(preferences.getString(key(from), null) ?: "[]")
        (0 until rows.length()).mapNotNull { index ->
            runCatching {
                val row = rows.getJSONObject(index)
                EconEvent(
                    id = row.optString("id"), title = row.optString("title"),
                    country = row.optString("country"), time = row.optLong("time"),
                    importance = row.optInt("importance"), actual = row.optString("actual"),
                    forecast = row.optString("forecast"), previous = row.optString("previous"),
                    unit = row.optString("unit"), period = row.optString("period"),
                )
            }.getOrNull()
        }.filter { it.time in from until to }.sortedBy { it.time }
    }.getOrDefault(emptyList())

    fun write(from: Long, events: List<EconEvent>) {
        val rows = JSONArray()
        events.forEach { event ->
            rows.put(JSONObject()
                .put("id", event.id).put("title", event.title).put("country", event.country)
                .put("time", event.time).put("importance", event.importance)
                .put("actual", event.actual).put("forecast", event.forecast)
                .put("previous", event.previous).put("unit", event.unit).put("period", event.period))
        }
        preferences.edit().putString(key(from), rows.toString())
            .putLong("${key(from)}_savedAt", System.currentTimeMillis()).apply()
    }
}
