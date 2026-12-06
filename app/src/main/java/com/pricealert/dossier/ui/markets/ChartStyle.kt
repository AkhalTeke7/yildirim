package com.pricealert.dossier.ui.markets

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import com.pricealert.dossier.data.CandleAppearance
import com.pricealert.dossier.ui.theme.BentoColors
import com.pricealert.dossier.ui.theme.Dossier
import org.json.JSONArray
import org.json.JSONObject

/** A selectable bull/bear colour pair for the candles. */
data class CandleTheme(
    val id: String,
    val label: String,
    val bull: Long,
    val bear: Long,
    val borderUp: Long = bull,
    val borderDown: Long = bear,
    val wickUp: Long = borderUp,
    val wickDown: Long = borderDown,
) {
    fun applyTo(current: CandleAppearance): CandleAppearance = current.copy(
        bodyUp = bull, bodyDown = bear, borderUp = borderUp, borderDown = borderDown,
        wickUp = wickUp, wickDown = wickDown,
    )
    fun matches(current: CandleAppearance): Boolean =
        current.bodyUp == bull && current.bodyDown == bear &&
            current.borderUp == borderUp && current.borderDown == borderDown &&
            current.wickUp == wickUp && current.wickDown == wickDown
}

/**
 * Pre-baked candle colour schemes. Values are stored as ARGB longs so they can be
 * persisted in DataStore without pulling Compose into the settings layer.
 */
val CANDLE_THEMES: List<CandleTheme> = listOf(
    // Each pair keeps a bright body with darker, coordinated borders and wicks.
    CandleTheme("ink", "Green / Ink", 0xFF0AB312, 0xFF0F0F0F,
        borderUp = 0xFF087A0D, borderDown = 0xFF050505,
        wickUp = 0xFF075C0A, wickDown = 0xFF000000),
    CandleTheme("green-charcoal", "Green / Charcoal", 0xFF0AB312, 0xFF2E2E2E,
        borderUp = 0xFF1B5E20, borderDown = 0xFF0F0F0F,
        wickUp = 0xFF124318, wickDown = 0xFF080808),
    CandleTheme("terminal", "Terminal Green / Red", 0xFF0ECB81, 0xFFF6465D,
        borderUp = 0xFF087A4D, borderDown = 0xFFAD2338,
        wickUp = 0xFF065D3B, wickDown = 0xFF861B2B),
    CandleTheme("classic", "Green / Red", 0xFF2FB86B, 0xFFD13B2F,
        borderUp = 0xFF1E8048, borderDown = 0xFF9E2C24,
        wickUp = 0xFF176539, wickDown = 0xFF79221C),
    CandleTheme("teal", "Teal / Coral", 0xFF17B3B0, 0xFFF2683C,
        borderUp = 0xFF0D7775, borderDown = 0xFFB84B2C,
        wickUp = 0xFF095D5B, wickDown = 0xFF963C23),
    CandleTheme("blue", "Blue / Orange", 0xFF4C8DFF, 0xFFFF9F43,
        borderUp = 0xFF315FB3, borderDown = 0xFFB86F2F,
        wickUp = 0xFF244985, wickDown = 0xFF965A25),
    CandleTheme("lime", "Lime / Crimson", 0xFFA8E05F, 0xFFE5484D,
        borderUp = 0xFF71983F, borderDown = 0xFFA83237,
        wickUp = 0xFF587A31, wickDown = 0xFF85272C),
    CandleTheme("mono", "Bone / Grey", 0xFFE9E4D6, 0xFF8B877B,
        borderUp = 0xFFA39F94, borderDown = 0xFF625F56,
        wickUp = 0xFF817D72, wickDown = 0xFF4C4A43),
    CandleTheme("inverse", "Red / Green", 0xFFD13B2F, 0xFF2FB86B,
        borderUp = 0xFF9E2C24, borderDown = 0xFF1E8048,
        wickUp = 0xFF79221C, wickDown = 0xFF176539),
)

val DEFAULT_CANDLE_BULL = CANDLE_THEMES.first().bull
val DEFAULT_CANDLE_BEAR = CANDLE_THEMES.first().bear

/** The kit's lime / rose candle pair, offered first in Bento mode. */
val BENTO_CANDLE_THEME = CandleTheme(
    "bento", "Bento · Lime / Rose", 0xFFC9FF36L, 0xFFFF5F7EL,
    borderUp = 0xFF8AA800L, borderDown = 0xFFB3304AL,
    wickUp = 0xFF617700L, wickDown = 0xFF86233AL,
)

/** Classic keeps its nine presets; Bento puts its own pair at the top. */
@Composable
fun candleThemeOptions(): List<CandleTheme> =
    if (Dossier.bentoMode) listOf(BENTO_CANDLE_THEME) + CANDLE_THEMES else CANDLE_THEMES

/**
 * Whether Bento's automatic lime/rose pair should stand in for the saved candles.
 *
 * Bento paints its kit's pair for a trader who has never chosen a candle colour,
 * but that stand-in must never overrule a choice: picking Ink, Green / Charcoal
 * or any partial customisation has to survive the next redraw. Comparing the six
 * saved colours with the Classic defaults used to answer "chosen?" and could not:
 * Ink *is* the default pair, so choosing it was read as "nothing chosen" and the
 * candles snapped back to lime/rose.
 *
 * So the answer is the explicit [CandleAppearance.custom] marker first — set by
 * every picker and preset write — and the legacy colour comparison only for a
 * payload written before the marker existed. Teal's saved pair is not the default
 * pair, so a trader on it keeps it either way; Ink, chosen now, records itself and
 * keeps itself too.
 */
fun automaticBentoCandles(appearance: CandleAppearance): Boolean =
    !appearance.custom &&
        appearance.bodyUp == DEFAULT_CANDLE_BULL && appearance.bodyDown == DEFAULT_CANDLE_BEAR

/** The appearance a chart should paint, with Bento's stand-in applied when it may be. */
fun resolvedCandleAppearance(appearance: CandleAppearance?): CandleAppearance {
    val saved = appearance ?: CandleAppearance()
    return if (automaticBentoCandles(saved)) BENTO_CANDLE_THEME.applyTo(saved) else saved
}

/** Tools offered by the drawing strip. */
enum class DrawingTool(val id: String, val label: String) {
    NONE("none", "Cursor"),
    TREND("trend", "Trend"),
    RAY("ray", "Ray"),
    LINE("line", "Extended line"),
    ELLIPSE("ellipse", "Ellipse"),
    FIB("fib", "Fibonacci"),
    CHANNEL("channel", "Parallel channel"),
    MEASURE("measure", "Measure"),
    LONG("long", "Long Position"),
    SHORT("short", "Short Position"),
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
    val note: String = "",
    val notePosition: String = "top-left",
    // Null preserves the original theme-dependent appearance of legacy drawings.
    val color: String? = null,
    val width: Float? = null,
    val fillColor: String? = null,
    val fillOpacity: Float? = null,
    val locked: Boolean = false,
    val groupId: String = "",
    // Position tools use p1=entry, p2=target and stopPrice for the stop.
    val stopPrice: Double? = null,
    /** Position drawings: fill of the target (reward) zone; null keeps the legacy theme-dependent look. */
    val targetColor: String? = null,
    /** Position drawings: fill of the stop (risk) zone; null keeps the legacy theme-dependent look. */
    val stopColor: String? = null,
    /**
     * Dash pattern in dp (`[5, 3]` dashed, `[2, 2]` dotted); empty is solid. The
     * browser has always stored this, so keeping it here is what makes a style
     * chosen on either surface survive the trip to the other one.
     */
    val dash: List<Float> = emptyList(),
    /** Parallel-channel offset in price units; null keeps the legacy half-drag. */
    val channelWidth: Float? = null,
    /** Rectangle equilibrium line: `solid` / `dash` / `dot`, or null for none. */
    val midLine: String? = null,
    val noteStyle: DrawingNoteStyle? = null,
)

data class DrawingNoteStyle(val fontFamily: String, val fontSize: Int, val fontWeight: Int, val fontStyle: String, val color: String?) {
    fun json(): JSONObject = JSONObject().put("fontFamily", fontFamily).put("fontSize", fontSize)
        .put("fontWeight", fontWeight).put("fontStyle", fontStyle).put("color", color)
}

/**
 * Drawings are stored as one JSON object in DataStore:
 * `{"XAUUSD|*":[{…}]}` — one list per symbol; legacy timeframe lists are merged.
 */
object ChartDrawings {
    fun color(value: String?): String? = value?.takeIf { it.matches(Regex("#[0-9a-fA-F]{6}")) }?.lowercase()
    fun width(value: Double): Float? = value.takeIf { it.isFinite() && it in 1.0..6.0 }?.toFloat()
    fun opacity(value: Double): Float? = value.takeIf { it.isFinite() && it in 0.0..1.0 }?.toFloat()

    /** Dash arrays are on/off lengths; anything else falls back to a solid line. */
    fun dash(values: List<Float>): List<Float> =
        values.takeIf { it.size in 2..4 && it.all { length -> length.isFinite() && length in 0.5f..40f } }
            ?: emptyList()

    /** Solid / dashed / dotted, matching the browser's three-way line style. */
    fun dashOf(style: String?): List<Float> = when (style?.lowercase()) {
        "dashed", "dash" -> listOf(5f, 3f)
        "dotted", "dot" -> listOf(2f, 2f)
        else -> emptyList()
    }

    fun channelWidth(value: Double): Float? =
        value.takeIf { it.isFinite() && it > 0.0 && it < 1.0e9 }?.toFloat()

    private val NOTE_POSITIONS = setOf("top-left", "top-center", "top-right", "middle-left", "middle-center", "middle-right", "bottom-left", "bottom-center", "bottom-right")

    fun noteStyle(o: JSONObject?): DrawingNoteStyle? = o?.let {
        DrawingNoteStyle(it.optString("fontFamily").takeIf { f -> f in setOf("Inter", "Serif", "JetBrains Mono") } ?: "Vazirmatn",
            it.optInt("fontSize", 13).coerceIn(10, 48), it.optInt("fontWeight", 400).takeIf { w -> w in setOf(400, 500, 600, 700) } ?: 400,
            if (it.optString("fontStyle") == "italic") "italic" else "normal", color(it.optString("color")))
    }

    fun notePosition(value: String?): String = value?.trim()?.lowercase()?.takeIf { it in NOTE_POSITIONS } ?: "top-left"

    /** Only the three supported styles survive a round trip; anything else means off. */
    fun midLine(value: String?): String? =
        value?.trim()?.lowercase().takeIf { it == "solid" || it == "dash" || it == "dot" }

    /** One sheet per instrument, independent of timeframe. */
    fun key(symbol: String, @Suppress("UNUSED_PARAMETER") interval: String): String = "$symbol|*"

    fun decode(all: String, key: String): List<ChartDrawing> {
        if (all.isBlank()) return emptyList()
        return runCatching {
            val root = JSONObject(all)
            val prefix = key.substringBeforeLast('|') + "|"
            // A canonical sheet (including an empty one) is authoritative. Before
            // the first write, merge all old timeframe sheets without deleting them.
            val keys = if (root.has(key)) listOf(key) else root.keys().asSequence()
                .filter { it.startsWith(prefix) }.sorted().toList()
            val result = mutableListOf<ChartDrawing>()
            keys.forEachIndexed { keyIndex, oldKey ->
                val array = root.optJSONArray(oldKey) ?: return@forEachIndexed
                for (index in 0 until array.length()) {
                    val o = array.optJSONObject(index) ?: continue
                    val tool = DrawingTool.of(o.optString("tool"))
                    if (tool == DrawingTool.NONE || tool == DrawingTool.ERASER) continue
                    val originalId = o.optString("id").ifBlank { "legacy-$keyIndex-$index" }
                    var item = ChartDrawing(
                        id = originalId, tool = tool, t1 = o.optLong("t1"), p1 = o.optDouble("p1"),
                        t2 = o.optLong("t2"), p2 = o.optDouble("p2"), note = o.optString("note").take(160), notePosition = notePosition(o.optString("notePosition")),
                        noteStyle = noteStyle(o.optJSONObject("noteStyle")),
                        color = color(o.optString("color")), width = width(o.optDouble("width")),
                        fillColor = color(o.optString("fillColor")), fillOpacity = opacity(o.optDouble("fillOpacity")),
                        locked = o.optBoolean("locked", false),
                        groupId = o.optString("groupId").take(100),
                        stopPrice = if (tool == DrawingTool.LONG || tool == DrawingTool.SHORT)
                            o.optDouble("stopPrice").takeIf { it.isFinite() } else null,
                        targetColor = color(o.optString("targetColor")),
                        stopColor = color(o.optString("stopColor")),
                        dash = o.optJSONArray("dash")?.let { array ->
                            dash((0 until array.length()).map { array.optDouble(it).toFloat() })
                        } ?: dashOf(o.optString("dash").takeIf { it.isNotBlank() }),
                        channelWidth = channelWidth(o.optDouble("channelWidth")),
                        midLine = midLine(o.optString("midLine")),
                    )
                    if (tool in setOf(DrawingTool.LONG, DrawingTool.SHORT) &&
                        (item.stopPrice == null || !item.p1.isFinite() || !item.p2.isFinite() ||
                            if (tool == DrawingTool.LONG) !(item.stopPrice < item.p1 && item.p1 < item.p2)
                            else !(item.p2 < item.p1 && item.p1 < item.stopPrice))) continue
                    val existing = result.firstOrNull { it.id == item.id }
                    if (existing == item) continue
                    if (existing != null) {
                        var suffix = 0
                        var candidate: String
                        do { candidate = "$originalId-legacy-$keyIndex-$index-${suffix++}" } while (result.any { it.id == candidate })
                        item = item.copy(id = candidate)
                    }
                    result += item
                }
            }
            result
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
                    .put("p2", d.p2)
                    .put("note", d.note.take(160))
                    .put("notePosition", notePosition(d.notePosition))
                    .put("noteStyle", d.noteStyle?.json())
                    .put("color", color(d.color))
                    .put("width", d.width?.toString()?.toDouble())
                    .put("fillColor", color(d.fillColor))
                    .put("fillOpacity", d.fillOpacity?.toString()?.toDouble())
                    .put("locked", d.locked)
                    .put("groupId", d.groupId.take(100))
                    .put("stopPrice", d.stopPrice)
                    .put("targetColor", color(d.targetColor))
                    .put("stopColor", color(d.stopColor))
                    .put("dash", if (d.dash.isEmpty()) JSONObject.NULL else JSONArray(d.dash))
                    .put("channelWidth", d.channelWidth?.toString()?.toDouble())
                    .put("midLine", midLine(d.midLine)),
            )
        }
        root.put(key, array)
        // Once the union is saved, remove old interval sheets in the same
        // transaction so a later deletion cannot resurrect an old copy.
        val prefix = key.substringBeforeLast('|') + "|"
        root.keys().asSequence().filter { it.startsWith(prefix) && it != key }.toList().forEach(root::remove)
        return root.toString()
    }
}

/**
 * One chart surface: colours for the plot, grid, scales and crosshair, plus the
 * candle pair that belongs with it.
 *
 * `steel` is the reference look — light grey canvas, vivid green against ink
 * black candles, dotted grid, black dashed crosshair. `night` is the dark
 * terminal skin. Both are drawn by the same code; only the palette changes.
 */
data class ChartSkinColors(
    val id: String,
    val label: String,
    val background: Color,
    val grid: Color,
    val axisText: Color,
    val crosshair: Color,
    val crosshairChip: Color,
    val chipText: Color,
    val legendTitle: Color,
    val legendLabel: Color,
    val watermark: Color,
    val accent: Color,
    /** Text colour that reads on top of [accent]. */
    val onAccent: Color,
    /** Candle colours applied when this skin is picked. */
    val bull: Long,
    val bear: Long,
)

object OpenChartSkin {

    val steel = ChartSkinColors(
        id = "steel",
        label = "Steel \u00b7 green & ink",
        background = Color(0xFFB9BCBF),
        grid = Color(0x48000000),
        axisText = Color(0xFF4A4E52),
        crosshair = Color(0xAA101010),
        crosshairChip = Color(0xFF2B2E31),
        chipText = Color(0xFFF7F8F9),
        legendTitle = Color(0xFF15181A),
        legendLabel = Color(0xFF4A4F53),
        watermark = Color(0x14000000),
        accent = Color(0xFF12A150),
        onAccent = Color(0xFFFFFFFF),
        bull = 0xFF0AB312,
        bear = 0xFF0F0F0F,
    )

    val night = ChartSkinColors(
        id = "night",
        label = "Night \u00b7 green & red",
        background = Color(0xFF0B0E14),
        grid = Color(0xFF151923),
        axisText = Color(0xFF9298A5),
        crosshair = Color(0xFF555C68),
        crosshairChip = Color(0xFF363A45),
        chipText = Color(0xFFF2F4F8),
        legendTitle = Color(0xFFE9ECF2),
        legendLabel = Color(0xFF6E7683),
        watermark = Color(0x0DFFFFFF),
        accent = Color(0xFF19DDB5),
        onAccent = Color(0xFF0B0E14),
        bull = 0xFF0ECB81,
        bear = 0xFFF6465D,
    )

    val all: List<ChartSkinColors> = listOf(steel, night)

    fun of(id: String?): ChartSkinColors = all.firstOrNull { it.id == id } ?: steel

    /** Price scale margins; these do not clip visible candles or drawings. */
    const val TOP_MARGIN = 0.06f
    const val BOTTOM_MARGIN = 0.04f
}

/**
 * A selectable chart background. [color] == 0 means "use the skin's own surface";
 * any other value is an opaque ARGB colour painted behind the candles.
 */
data class ChartBackground(
    val id: String,
    val label: String,
    val color: Long,
)

val CHART_BACKGROUNDS: List<ChartBackground> = listOf(
    ChartBackground("default", "Skin default", 0L),
    ChartBackground("white", "White", 0xFFFFFFFFL),
    ChartBackground("paper", "Paper", 0xFFF3EFE4L),
    ChartBackground("mist", "Mist", 0xFFDDE3EAL),
    ChartBackground("steel", "Steel", 0xFFB9BCBFL),
    ChartBackground("sand", "Sand", 0xFFD9CDB4L),
    ChartBackground("slate", "Slate", 0xFF2A2E35L),
    ChartBackground("graphite", "Graphite", 0xFF16181DL),
    ChartBackground("night", "Night", 0xFF0B0E14L),
    ChartBackground("navy", "Navy", 0xFF0E1B2EL),
    ChartBackground("forest", "Forest", 0xFF0C1F19L),
    ChartBackground("wine", "Wine", 0xFF1E0F16L),
    ChartBackground("black", "Black", 0xFF000000L),
)

/**
 * Re-paints a skin on another surface. Grid, scale text, crosshair, chips and the
 * legend are derived from the background's luminance, so every background gets
 * readable lines and labels instead of the colours of the skin it replaced.
 * `0` (or null) leaves the skin untouched.
 */
fun ChartSkinColors.withBackground(argb: Long?): ChartSkinColors {
    if (argb == null || argb == 0L) return this
    val surface = Color(argb or 0xFF000000L)
    return if (surface.luminance() > 0.4f) {
        copy(
            background = surface,
            grid = Color(0x33000000L),
            axisText = Color(0xFF4A4E52L),
            crosshair = Color(0xAA101010L),
            crosshairChip = Color(0xFF2B2E31L),
            chipText = Color(0xFFF7F8F9L),
            legendTitle = Color(0xFF15181AL),
            legendLabel = Color(0xFF4A4F53L),
            watermark = Color(0x14000000L),
        )
    } else {
        copy(
            background = surface,
            grid = Color(0x1AFFFFFFL),
            axisText = Color(0xFF9298A5L),
            crosshair = Color(0xFF6B7280L),
            crosshairChip = Color(0xFF363A45L),
            chipText = Color(0xFFF2F4F8L),
            legendTitle = Color(0xFFE9ECF2L),
            legendLabel = Color(0xFF858C9AL),
            watermark = Color(0x0DFFFFFFL),
        )
    }
}

/**
 * Bento's chart is still the same drawing code, but its grid, scale, crosshair,
 * legend, chips and candle pair come from the active Bento palette — while
 * still honoring explicit Steel surface or background swatch choices from
 * Chart style. Classic keeps steel / night / custom skins byte-for-byte.
 */
fun ChartSkinColors.forBento(b: BentoColors): ChartSkinColors = forBento(b, preserveSurface = false)

fun ChartSkinColors.forBento(
    b: BentoColors,
    preserveSurface: Boolean,
): ChartSkinColors = copy(
    background = if (preserveSurface) background else b.surface,
    grid = if (preserveSurface) grid else b.hairline,
    axisText = if (preserveSurface) axisText else b.inkDim,
    crosshair = b.action,
    crosshairChip = b.action,
    chipText = b.onAction,
    legendTitle = if (preserveSurface) legendTitle else b.ink,
    legendLabel = if (preserveSurface) legendLabel else b.inkDim,
    watermark = if (preserveSurface) watermark else b.ghost,
    accent = b.action,
    onAccent = b.onAction,
    bull = b.up.toArgb().toLong() and 0xFFFFFFFFL,
    bear = b.down.toArgb().toLong() and 0xFFFFFFFFL,
)

/** One composable entry point for every nested chart skin lookup. */
@Composable
fun rememberChartSkin(skinId: String, backgroundColor: Long = 0L): ChartSkinColors {
    val bento = if (Dossier.bentoMode) Dossier.bento else null
    return remember(skinId, backgroundColor, bento) {
        val base = OpenChartSkin.of(skinId).withBackground(backgroundColor)
        if (bento != null) base.forBento(bento, preserveSurface = backgroundColor != 0L || skinId == "steel") else base
    }
}

/** The chart-look picker still offers the same two skins, drawn in Bento ink. */
@Composable
fun chartSkinOptions(): List<ChartSkinColors> {
    if (!Dossier.bentoMode) return OpenChartSkin.all
    val b = Dossier.bento
    return OpenChartSkin.all.map { it.forBento(b) }
}
