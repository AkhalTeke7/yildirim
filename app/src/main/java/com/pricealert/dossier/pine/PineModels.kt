package com.pricealert.dossier.pine

/**
 * Data model shared by the Pine engine, the storage layer and the chart overlay.
 * Nothing in this package touches Android, which is what makes the interpreter
 * testable outside the app and keeps script execution fully sandboxed.
 */

/** A raw OHLC bar the engine runs over (epoch millis + prices). */
data class PineBar(
    val time: Long,
    val open: Double,
    val high: Double,
    val low: Double,
    val close: Double,
    val volume: Double = 0.0,
    // Chart feeds do not expose a definitive close event. Their newest bar is
    // conservatively unconfirmed until a newer bar arrives.
    val confirmed: Boolean = true,
)

enum class PineInputKind { BOOL, INT, FLOAT, STRING, COLOR, TIMEFRAME, SOURCE }

/** One `input.*()` call found in a script, turned into a UI control. */
data class PineInputSpec(
    val id: String,
    val kind: PineInputKind,
    val title: String,
    val defaultValue: String,
    val options: List<String> = emptyList(),
    val min: Double? = null,
    val max: Double? = null,
    val step: Double? = null,
    val group: String = "",
    val tooltip: String = "",
)

/** Errors carry the script line so the editor can point at it. */
class PineError(
    val line: Int,
    val column: Int,
    message: String,
    val hint: String? = null,
) : Exception(message) {
    val pretty: String
        get() = buildString {
            append("line ").append(line)
            if (column > 0) append(":").append(column)
            append(" — ").append(message)
            if (!hint.isNullOrBlank()) append("\n").append(hint)
        }
}

data class PineBox(
    val id: Long,
    var leftTime: Long,
    var rightTime: Long,
    var top: Double,
    var bottom: Double,
    var fillColor: Long,
    var borderColor: Long,
    var borderWidth: Int = 1,
    var dashed: Boolean = false,
    var extendRight: Boolean = false,
    var text: String = "",
    var textColor: Long = 0xFFFFFFFFL,
)

data class PineLabel(
    val id: Long,
    var time: Long,
    var price: Double,
    var text: String,
    var textColor: Long,
    var small: Boolean = true,
    /** true when the script asked for a price level above the bar. */
    var above: Boolean = false,
)

data class PineLine(
    val id: Long,
    var startTime: Long,
    var startPrice: Double,
    var endTime: Long,
    var endPrice: Double,
    var color: Long,
    var width: Float = 1f,
    var dashed: Boolean = false,
)

/** One `plot()` series: one value per bar, `Double.NaN` for na. */
data class PinePlot(
    val title: String,
    val color: Long,
    val width: Float,
    val kind: PlotKind,
    val values: List<Double>,
)

enum class PlotKind { LINE, STEP, HISTOGRAM, SHAPE_TEXT }

data class PineHLine(val price: Double, val color: Long, val dashed: Boolean)

data class PineBgColor(val time: Long, val color: Long)

data class PineTableCell(val column: Int, val row: Int, val text: String, val textColor: Long, val backgroundColor: Long? = null)

/** Inclusive rectangle; its top-left cell supplies the displayed content and style. */
data class PineTableMerge(val startColumn: Int, val startRow: Int, val endColumn: Int, val endRow: Int)

data class PineTable(
    val position: String,
    val columns: Int,
    val rows: Int,
    val cells: List<PineTableCell>,
    val borderColor: Long,
    val merges: List<PineTableMerge> = emptyList(),
)

/** Everything a script produced on one run. */
data class PineDrawings(
    val boxes: List<PineBox> = emptyList(),
    val labels: List<PineLabel> = emptyList(),
    val lines: List<PineLine> = emptyList(),
    val plots: List<PinePlot> = emptyList(),
    val hlines: List<PineHLine> = emptyList(),
    val bgcolors: List<PineBgColor> = emptyList(),
    val table: PineTable? = null,
)

data class PineRunResult(
    val title: String,
    val overlay: Boolean,
    val inputs: List<PineInputSpec>,
    val drawings: PineDrawings,
    val warnings: List<String>,
    val barsEvaluated: Int,
    val elapsedMs: Long,
)

/**
 * Engine compatibility reference for the API and AI context, not a UI checklist.
 * Pine Script does not run in full: only the listed features are implemented.
 */
object PineCompatibility {
    val SUPPORTED = listOf(
        "Declarations: var / varip, explicit types, user-defined types (`type X` + `X.new()`)",
        "Control flow: if / else if / else, for (to, by, break, continue), while, switch",
        "Operators: + - * / %, comparisons, and/or/not, ?: ternary, history `[]` on series and vars",
        "Namespaces: math.*, ta.atr/pivothigh/pivotlow/sma/ema/rsi/highest/lowest/change/crossover/crossunder",
        "input.bool / int / float / string / color / timeframe (with `options` pickers)",
        "Drawing: plot, plotshape, plotchar, bgcolor, hline, fill(basic), line.new, box.new, label.new, table.new/merge_cells",
        "Colours and enums: color.new, #hex literals, position.*, extend.*, size.*, line.style_*, label.style_*",
        "Arrays: array.new/push/get/set/size/remove/shift/pop/clear/from",
        "Strings: str.tostring, str.tostring(n, fmt), str.length, str.contains",
        "bar_index, time, open/high/low/close/volume series, barstate.islast/isnew/isconfirmed",
        "hour(time, timezone) with an explicit IANA/UTC timezone; max_bars_back up to 5000",
    )

    val NOT_SUPPORTED = listOf(
        "Multiple simultaneous tables and complete table styling (the table renderer is limited to one 12 × 30 table)",
        "strategy.* — back-testing and order execution",
        "request.security() — other symbols/timeframes (only the chart's own data is available)",
        "Methods (`method` keyword) and library imports (`import`)",
        "Arrays of arrays, maps, matrices",
        "Loop-based `for ... in` over collections other than arrays",
        "alert() / alertcondition() delivery (they are recorded, not fired)",
        "max_bars_back beyond the candles the chart already loaded",
        "input.source picker — a source input always uses the series written in the script",
    )
}
