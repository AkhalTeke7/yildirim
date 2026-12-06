package com.pricealert.dossier.ui.markets

import android.content.SharedPreferences
import com.pricealert.dossier.data.local.ChartPaneLayout
import org.json.JSONArray
import org.json.JSONObject

/** Pane order is significant; two panes can intentionally show the same instrument. */
internal data class SavedChartPane(val symbol: String, val interval: String, val bars: Int)
internal data class SavedChartLayout(val name: String, val layout: ChartPaneLayout, val focus: Int, val panes: List<SavedChartPane>)

internal class SavedChartLayouts(private val prefs: SharedPreferences) {
    fun read(): List<SavedChartLayout> {
        val rows = runCatching { JSONArray(prefs.getString("layouts", "[]")) }.getOrNull() ?: return emptyList()
        return (0 until rows.length()).mapNotNull { i -> runCatching {
            val row = rows.getJSONObject(i)
            val layout = ChartPaneLayout.of(row.getString("layout"))
            val feeds = row.getJSONArray("panes")
            require(layout.count > 1 && feeds.length() == layout.count)
            val panes = (0 until feeds.length()).map { index ->
                val p = feeds.getJSONObject(index)
                SavedChartPane(p.getString("symbol"), p.getString("interval"), p.getInt("bars")).also {
                    require(it.symbol.isNotBlank() && it.interval.isNotBlank() && it.bars > 0)
                }
            }
            SavedChartLayout(row.getString("name"), layout, row.optInt("focus").coerceIn(panes.indices), panes)
        }.getOrNull() }
    }

    fun write(items: List<SavedChartLayout>) {
        val rows = JSONArray()
        items.forEach { item ->
            val feeds = JSONArray()
            item.panes.forEach { p -> feeds.put(JSONObject().put("symbol", p.symbol).put("interval", p.interval).put("bars", p.bars)) }
            rows.put(JSONObject().put("name", item.name).put("layout", item.layout.id).put("focus", item.focus).put("panes", feeds))
        }
        prefs.edit().putString("layouts", rows.toString()).apply()
    }
}
