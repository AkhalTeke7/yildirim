package com.pricealert.dossier.alert

import com.pricealert.dossier.PriceAlertApp
import com.pricealert.dossier.data.db.AlertEntity
import com.pricealert.dossier.data.local.Candle

/** Uses the production evaluator and engine, not a JS imitation of the rules. */
suspend fun verifyConfirmations() {
    val minute = 60_000L
    fun candle(i: Int, close: Double) = Candle(i * minute, close, close + 0.1, close - 0.1, close)
    val fvg = listOf(candle(0, 10.0), candle(1, 11.0), candle(2, 13.0))
    val fvgCfg = StructureConfirmationConfig(enableMss = false, enableFvg = true)
    val evaluator = PostTouchConditionEvaluator
    check(evaluator.evaluateAll(fvg, fvgCfg, 1, 2 * minute).allMet)
    check(!evaluator.evaluateAll(fvg, fvgCfg, -1, 2 * minute).allMet) { "wrong-direction FVG" }
    check(!evaluator.evaluateAll(fvg, fvgCfg, 1, 2 * minute + 1).allMet) { "pre-touch FVG" }
    val ifvg = listOf(candle(0, 13.0), candle(1, 11.0), candle(2, 10.0), candle(3, 14.0))
    val ifvgCfg = StructureConfirmationConfig(enableMss = false, enableIfvg = true)
    check(!evaluator.evaluateAll(ifvg.take(3), ifvgCfg, 1, 2 * minute).allMet)
    check(evaluator.evaluateAll(ifvg, ifvgCfg, 1, 2 * minute).allMet) { "opposing gap closes through far boundary" }
    val rsi = listOf(10.0, 9.0, 8.0, 12.0).mapIndexed(::candle)
    val rsiCfg = StructureConfirmationConfig(enableMss = false, enableRsi = true, rsiLength = 2)
    check(!evaluator.evaluateAll(rsi.take(3), rsiCfg, 1, 3 * minute).allMet)
    check(evaluator.evaluateAll(rsi, rsiCfg, 1, 3 * minute).allMet)
    val flat = listOf(10.0, 10.0, 10.0, 11.0).mapIndexed(::candle)
    check(evaluator.detectRsi(flat, minute, 3 * minute, 1, 2, 60.0, 40.0) != null) { "flat RSI is neutral, not overbought" }
    val combo = fvgCfg.copy(enableRsi = true, rsiLength = 2)
    check(!evaluator.evaluateAll(fvg, combo, 1, 2 * minute).allMet) { "all selected conditions, not any one" }
    check(evaluator.evaluateAll(rsi, combo, 1, 3 * minute).allMet) { "FVG plus RSI" }
    val htf = (0..4).map { candle(it, 10.0 + it) }
    check(evaluator.aggregateClosedCandles(htf.take(4), 5).isEmpty()) { "forming 5m bar" }
    check(evaluator.aggregateClosedCandles(htf, 5).size == 1)
    check(evaluator.aggregateClosedCandles(htf.filterIndexed { i, _ -> i != 2 }, 5).isEmpty()) { "incomplete history is not a closed 5m bar" }

    // Candle-only configs do not silently normalize back to MSS.
    val candleCfg = StructureConfirmationConfig(enableMss = false, enableCandle = true)
    check(!candleCfg.normalized().enableMss && !candleCfg.isPlain1mMssOnly)
    val patterns = listOf(
        "pin" to listOf(Candle(0, 10.0, 10.5, 7.0, 10.4)),
        "engulfing" to listOf(Candle(0, 11.0, 11.2, 9.8, 10.0), Candle(minute, 9.9, 11.3, 9.8, 11.2)),
        "strong" to listOf(Candle(0, 10.0, 12.1, 9.9, 12.0)),
    )
    for ((pattern, candles) in patterns) {
        val cfg = candleCfg.copy(candlePattern = pattern)
        val touch = candles.last().time
        check(evaluator.evaluateAll(candles, cfg, 1, touch).allMet) { "$pattern bullish" }
        check(!evaluator.evaluateAll(candles, cfg, -1, touch).allMet) { "$pattern wrong direction" }
        check(!evaluator.evaluateAll(candles, cfg, 1, touch + 1).allMet) { "$pattern must start after touch" }
        val mirrored = candles.map { c -> Candle(c.time, 30-c.open, 30-c.low, 30-c.high, 30-c.close) }
        check(evaluator.evaluateAll(mirrored, cfg, -1, touch).allMet) { "$pattern bearish" }
        check(evaluator.evaluateAll(candles, cfg.copy(candlePattern = "any"), 1, touch).allMet)
        check(!evaluator.evaluateAll(candles, cfg.copy(enableRsi = true), 1, touch).allMet) { "combined conditions require all" }
    }
    val fiveMinuteCandle = (0..4).map { i -> Candle(i * minute, 10.0 + i, 11.1 + i, 9.9 + i, 11.0 + i) }
    val fiveCfg = candleCfg.copy(candleTimeframe = 5, candlePattern = "strong")
    check(!evaluator.evaluateAll(fiveMinuteCandle.take(4), fiveCfg, 1, 0).allMet) { "forming 5m cannot confirm" }
    check(evaluator.evaluateAll(fiveMinuteCandle, fiveCfg, 1, 0).allMet)
    check(!evaluator.evaluateAll(fiveMinuteCandle, fiveCfg, 1, 5 * minute).allMet) { "HTF candle closed before touch" }
    check(evaluator.evaluateAll(fiveMinuteCandle, fiveCfg, 1, minute).allMet) { "HTF candle closes after touch" }
    check(candleCfg.fingerprint() != candleCfg.copy(candleTimeframe = 5).fingerprint())
    check(candleCfg.fingerprint() != candleCfg.copy(candlePattern = "pin").fingerprint())

    // The named choices must change actual signal acceptance, not just labels.
    val narrowGap = listOf(Candle(0, 10.0, 11.0, 9.0, 10.0), Candle(minute, 11.0, 12.0, 10.0, 11.0), Candle(2 * minute, 12.0, 13.0, 11.2, 12.0))
    check(evaluator.evaluateAll(narrowGap, fvgCfg, 1, minute).allMet)
    check(!evaluator.evaluateAll(narrowGap, fvgCfg.copy(minFvgAtr = 0.25), 1, minute).allMet) { "Medium must reject a tiny FVG" }
    val inverseGap = narrowGap.map { c -> Candle(c.time, 30 - c.open, 30 - c.low, 30 - c.high, 30 - c.close) } + Candle(3 * minute, 20.0, 22.0, 19.0, 22.0)
    check(evaluator.evaluateAll(inverseGap, ifvgCfg, 1, minute).allMet)
    check(!evaluator.evaluateAll(inverseGap, ifvgCfg.copy(minIfvgAtr = 0.25), 1, minute).allMet) { "iFVG filters the original opposing gap" }
    check(fvgCfg.fingerprint() != fvgCfg.copy(minFvgAtr = 0.5).fingerprint())
    check(StructureConfirmationConfig().fingerprint() != StructureConfirmationConfig(minFvgAtr = 0.5).fingerprint())
    check(ConfirmationPresets.mss(fvgCfg, "Strict").pivotLength == 8)
    check(ConfirmationPresets.mssName(ConfirmationPresets.mss(fvgCfg, "Sensitive")) == "Sensitive")
    check(ConfirmationPresets.mss(fvgCfg.copy(zoneRadius = 7.0), "Strict").zoneRadius == 7.0)
    check(ConfirmationPresets.gapSizes["Very large"] == 1.0)

    // Armed FVG and IFVG alerts reach the actual engine's single-fire path.
    val oldCfg = StructureCodec.cfg
    try {
        for ((cfg, bars) in listOf(fvgCfg to fvg, ifvgCfg to ifvg, rsiCfg to rsi, combo to rsi, candleCfg.copy(candlePattern = "engulfing") to patterns[1].second.map { it.copy(time = it.time + minute) })) {
            StructureCodec.cfg = cfg
            val app = PriceAlertApp()
            val engine = AlertEngine(app)
            app.db.alerts.rows["confirmed"] = AlertEntity("confirmed", state = "down", confirmationMode = "mss1m", armedAt = minute)
            check(engine.processClosedCandles("XAUUSD", bars.dropLast(1)) == 0)
            check(engine.processClosedCandles("XAUUSD", bars) == 1) { "${cfg.summary()} did not fire" }
            check(app.db.triggered.events.size == 1)
            check(engine.processClosedCandles("XAUUSD", bars) == 0) { "duplicate confirmation" }
        }
    } finally { StructureCodec.cfg = oldCfg }
    println("OK — FVG, IFVG, RSI, combined AND conditions, post-touch direction, HTF closure and single-fire engine path")
}
