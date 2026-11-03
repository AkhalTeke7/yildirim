import com.pricealert.dossier.alert.*
import com.pricealert.dossier.data.local.Candle
import com.pricealert.dossier.pine.*
import java.io.File
import kotlin.math.max
import kotlin.math.min

private const val STEP = 300_000L
private fun bar(i: Int, o: Double, h: Double, l: Double, c: Double) = Candle(i * STEP, o, h, l, c)

fun main() {
    val cfg = StructureConfirmationConfig(pivotLength = 2, minPivotAtr = 0.0, minPivotBars = 1, minBreakAtr = 0.0)
    val prior = listOf(bar(0, 12.0, 13.0, 11.0, 12.0), bar(1, 12.0, 13.0, 10.0, 12.0),
        bar(2, 11.0, 12.0, 8.0, 11.0), bar(3, 11.0, 13.0, 10.0, 12.0),
        bar(4, 12.0, 14.0, 11.0, 13.0))
    val armed = 5 * STEP
    val warm = MarketStructureDetector.warmUp(prior, cfg, -1, armed)
    check(warm.low?.price == 8.0)
    val sweep = MarketStructureDetector.advance(warm, bar(5, 11.0, 12.0, 7.0, 9.0), cfg)
    check(sweep.events.single().kind == StructureEventKind.SWEEP)
    val duplicate = MarketStructureDetector.advance(sweep.state, bar(5, 11.0, 12.0, 7.0, 9.0), cfg)
    check(duplicate.events.isEmpty() && duplicate.state == sweep.state)
    val invalid = MarketStructureDetector.advance(sweep.state, bar(6, 9.0, 11.5, 6.0, 7.0), cfg)
    check(invalid.events.single().kind == StructureEventKind.INVALID_BREAK)
    val bearish = MarketStructureDetector.advance(warm, bar(5, 7.0, 7.5, 5.0, 6.0), cfg)
    check(bearish.events.single().kind == StructureEventKind.MSS && bearish.events.single().direction == -1)
    val high = MarketStructureDetector.initialState(cfg, 1).copy(barIndex = 4, lastBarTime = 4 * STEP,
        high = StructurePivot(10.0, 1, STEP), atr = 2.0, atrCount = 14, prevClose = 9.0,
        recent = listOf(bar(3, 8.0, 9.0, 7.0, 8.0), bar(4, 8.0, 9.0, 7.0, 8.0)))
    val bullish = MarketStructureDetector.advance(high, bar(5, 11.0, 12.0, 10.0, 11.0), cfg)
    check(bullish.events.single().kind == StructureEventKind.MSS && bullish.events.single().direction == 1)
    val strict = cfg.copy(minBreakAtr = 5.0)
    val weak = MarketStructureDetector.advance(warm.copy(configKey = strict.fingerprint()), bar(5, 7.0, 7.5, 5.0, 6.0), strict)
    check(weak.events.single().kind == StructureEventKind.INVALID_BREAK)
    check(MarketStructureDetector.detect(prior, cfg, armed, -1).isEmpty())
    val spacingCfg = cfg.copy(minPivotAtr = 10.0, minPivotBars = 5)
    val spacingBase = MarketStructureDetector.initialState(spacingCfg, -1).copy(
        lastAcceptedHigh = StructurePivot(14.0, 0, 0), atr = 2.0, atrCount = 14)
    val spacingBars = listOf(bar(1, 10.0, 11.0, 9.0, 10.0), bar(2, 11.0, 12.0, 10.0, 11.0),
        bar(3, 12.0, 14.1, 11.0, 12.0), bar(4, 11.0, 12.0, 10.0, 11.0), bar(5, 10.0, 11.0, 9.0, 10.0))
    val spacingState = spacingBars.fold(spacingBase) { state, b -> MarketStructureDetector.advance(state, b, spacingCfg).state }
    check(spacingState.high == null && spacingState.lastAcceptedHigh?.price == 14.0)
    val loose = spacingCfg.copy(minPivotAtr = 0.0, minPivotBars = 1)
    val looseBase = spacingBase.copy(configKey = loose.fingerprint())
    val looseState = spacingBars.fold(looseBase) { state, b -> MarketStructureDetector.advance(state, b, loose).state }
    check(looseState.high?.price == 14.1)

    val source = File("app/src/main/assets/pine/ict_market_structure.pine").readText()
    val rnd = java.util.Random(123); var price = 100.0
    val bars = (0 until 500).map { i ->
        val o = price; val c = o + rnd.nextGaussian() * 2; val h = max(o, c) + rnd.nextDouble()
        val l = min(o, c) - rnd.nextDouble(); price = c; PineBar(i * STEP, o, h, l, c)
    }
    val result = PineEngine.execute(source, bars, emptyMap(), "5", "TEST")
    check(result.error == null) { result.error?.pretty ?: "pine failed" }
    check(result.result!!.drawings.lines.isNotEmpty())
    check(result.result!!.drawings.labels.any { it.text == "MSS" })
    check(result.result!!.drawings.labels.any { it.text == "BOS" })
    check(result.result!!.drawings.labels.any { it.text == "Sweep" })
    // With optional filters disabled, the detector must agree with the supplied
    // Pine script on MSS bar/time and broken level on a displacement-rich series.
    val rawCfg = StructureConfirmationConfig(pivotLength = 5, minPivotAtr = 0.0,
        minPivotBars = 1, minBreakAtr = 0.0)
    val asCandles = bars.map { Candle(it.time, it.open, it.high, it.low, it.close, it.volume) }
    val detectorMss = MarketStructureDetector.detect(asCandles, rawCfg, 0L, -1)
        .filter { it.kind == StructureEventKind.MSS }.map { it.time to it.level }
    val pineMss = result.result!!.drawings.labels.filter { it.text.split(", ").contains("MSS") }
        .map { it.time to it.price }
    check(detectorMss == pineMss) { "Pine and detector disagree: $detectorMss vs $pineMss" }
    val merge = """//@version=6
indicator("merge", overlay=true)
var label[] active_labels = array.new_label()
if bar_index == 0
    lbl = label.new(0, 100, "one")
    array.push(active_labels, lbl)
    other = label.new(1, 101, "other")
    array.push(active_labels, other)
if bar_index == 1
    for i = array.size(active_labels) - 1 to 0
        lbl = array.get(active_labels, i)
        if label.get_x(lbl) == 0 and label.get_y(lbl) == 100
            label.set_text(lbl, "merged")
"""
    val merged = PineEngine.execute(merge, bars.take(2), emptyMap(), "5", "TEST")
    check(merged.error == null) { merged.error?.pretty ?: "merge failed" }
    check(merged.result!!.drawings.labels.first().text == "merged")
    println("OK — MSS directions, FVG, sweep, break filter, no warm-up/duplicate signal, Pine drawings and label merge")
}
