package com.pricealert.dossier.ui.markets

import androidx.compose.ui.graphics.Color
import org.json.JSONArray
import org.json.JSONObject

/** A selectable bull/bear colour pair for the candles. */
data class CandleTheme(
    val id: String,
    val label: String,
    val bull: Long,
    val bear: Long,
)

/**
 * Pre-baked candle colour schemes. Values are stored as ARGB longs so they can be
 * persisted in DataStore without pulling Compose into the settings layer.
 */
val CANDLE_THEMES: List<CandleTheme> = listOf(
    // First and default: the pair the terminal look uses.
    CandleTheme("terminal", "Terminal Green / Red", 0xFF0ECB81, 0xFFF6465D),
    CandleTheme("classic", "Green / Red", 0xFF2FB86B, 0xFFD13B2F),
    CandleTheme("teal", "Teal / Coral", 0xFF17B3B0, 0xFFF2683C),
    CandleTheme("blue", "Blue / Orange", 0xFF4C8DFF, 0xFFFF9F43),
    CandleTheme("lime", "Lime / Crimson", 0xFFA8E05F, 0xFFE5484D),
    CandleTheme("mono", "Bone / Grey", 0xFFE9E4D6, 0xFF8B877B),
    CandleTheme("inverse", "Red / Green", 0xFFD13B2F, 0xFF2FB86B),
)

val DEFAULT_CANDLE_BULL = CANDLE_THEMES.first().bull
val DEFAULT_CANDLE_BEAR = CANDLE_THEMES.first().bear

/** Tools offered by the drawing strip. */
enum class DrawingTool(val id: String, val label: String) {
    NONE("none", "Cursor"),
    TREND("trend", "Trend"),
    HLINE("h", "Horizontal"),
    VLINE("v", "Vertical"),
    RECT("rect", "Box"),
    ERASER("erase", "Erase"),
    ;

    companion object {
        fun of(id: String?): DrawingTool = entries.firstOrNull { it.id == id } ?: NONE
    }
}

/**
 * One user drawing, anchored in data space (bar time + price) rather than pixels,
 * so it stays glued to the chart while panning, zooming or receiving new candles.
 */
data class ChartDrawing(
    val id: String,
    val tool: DrawingTool,
    val t1: Long,
    val p1: Double,
    val t2: Long,
    val p2: Double,
)

/**
 * Drawings are stored as one JSON object in DataStore:
 * `{"XAUUSD|15":[{…}], "EURUSD|1H":[{…}]}` — one list per symbol + timeframe.
 */
object ChartDrawings {

    fun key(symbol: String, interval: String): String = "$symbol|$interval"

    fun decode(all: String, key: String): List<ChartDrawing> {
        if (all.isBlank()) return emptyList()
        return runCatching {
            val root = JSONObject(all)
            val array = root.optJSONArray(key) ?: return emptyList()
            (0 until array.length()).mapNotNull { index ->
                val o = array.optJSONObject(index) ?: return@mapNotNull null
                val tool = DrawingTool.of(o.optString("tool"))
                if (tool == DrawingTool.NONE || tool == DrawingTool.ERASER) return@mapNotNull null
                ChartDrawing(
                    id = o.optString("id"),
                    tool = tool,
                    t1 = o.optLong("t1"),
                    p1 = o.optDouble("p1"),
                    t2 = o.optLong("t2"),
                    p2 = o.optDouble("p2"),
                )
            }
        }.getOrDefault(emptyList())
    }

    fun encode(all: String, key: String, drawings: List<ChartDrawing>): String {
        val root = runCatching { JSONObject(all.ifBlank { "{}" }) }.getOrDefault(JSONObject())
        val array = JSONArray()
        drawings.forEach { d ->
            array.put(
                JSONObject()
                    .put("id", d.id)
                    .put("tool", d.tool.id)
                    .put("t1", d.t1)
                    .put("p1", d.p1)
                    .put("t2", d.t2)
                    .put("p2", d.p2),
            )
        }
        root.put(key, array)
        return root.toString()
    }
}

/**
 * The chart skin of OpenCharts (the React terminal this section's look is
 * modelled on): a near-black plot, a dotted grid, dashed crosshair with a grey
 * label chip, and the green/red candle pair every crypto chart uses.
 *
 * Only the *appearance* is borrowed — nothing from that project is bundled or
 * executed; the drawing code is this app's own Compose canvas.
 */
object OpenChartSkin {
    val background = Color(0xFF0B0E14)
    val grid = Color(0xFF151923)
    val axisText = Color(0xFF9298A5)
    val crosshair = Color(0xFF555C68)
    val crosshairChip = Color(0xFF363A45)
    val chipText = Color(0xFFF2F4F8)
    val legendTitle = Color(0xFFE9ECF2)
    val legendLabel = Color(0xFF6E7683)
    /** The terminal's accent (its `--primary`): active tabs and timeframes. */
    val accent = Color(0xFF19DDB5)
    val up = Color(0xFF0ECB81)
    val down = Color(0xFFF6465D)
    val watermark = Color(0x0DFFFFFF)

    /** Volume columns are the candle colour at 18% opacity. */
    const val VOLUME_ALPHA = 0.18f

    /** lwc `scaleMargins: { top: 0.06, bottom: 0.18 }` — air above, volume below. */
    const val TOP_MARGIN = 0.06f
    const val VOLUME_LANE = 0.16f
    const val BOTTOM_MARGIN = 0.04f
}
