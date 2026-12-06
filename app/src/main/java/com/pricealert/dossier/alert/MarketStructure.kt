package com.pricealert.dossier.alert

import com.pricealert.dossier.data.local.Candle
import kotlin.math.abs
import kotlin.math.max

/**
 * Closed-candle ICT market-structure confirmation for two-stage alerts.
 *
 * The detector is an incremental state machine: the monitor pushes exactly one
 * closed 1-minute candle at a time and persists the returned state. Historical
 * candles are used only as warm-up; they can never fire an alert.
 *
 * It follows the supplied "ICT Market Structure Mechanics" specification
 * (pivot -> BOS/MSS/Sweep/Invalid Break, FVG displacement) and adds the requested
 * separation filters so clusters of micro pivots do not manufacture CHoCHs.
 */
data class StructureConfirmationConfig(
    /** Half-width of the arm zone in quote-currency units; 0 = exact line. */
    val zoneRadius: Double = 0.0,
    val pivotLength: Int = 5,
    val displacementLookback: Int = 10,
    /** Minimum ATR distance between accepted same-side pivots. */
    val minPivotAtr: Double = 0.75,
    /** Minimum bars between accepted same-side pivots. */
    val minPivotBars: Int = 5,
    /** Close must finish this many ATR beyond the broken pivot. */
    val minBreakAtr: Double = 0.10,
    /** Does the structure shift require an FVG in the break leg? */
    val requireDisplacement: Boolean = true,
    /** Enable Market Structure Shift (MSS / CHoCH) confirmation after touching level. */
    val enableMss: Boolean = true,
    /** Timeframe (in minutes) for MSS detection: 1, 3, 5, 15, 30, 60. */
    val mssTimeframe: Int = 1,
    /** Must the same MSS pattern also appear on 5M? */
    val requireMss5m: Boolean = false,
    /** Must a 5M FVG also form in the reversal direction? */
    val requireFvg5m: Boolean = false,
    /** Wait for a standalone Fair Value Gap (FVG) after touching the target level. */
    val enableFvg: Boolean = false,
    /** Timeframe (in minutes) for standalone FVG detection: 1, 3, 5, 15, 30, 60. */
    val fvgTimeframe: Int = 1,
    val minFvgAtr: Double = 0.0,
    /** Wait for an Inverse Fair Value Gap (IFVG — opposing FVG closed through) after touching level. */
    val enableIfvg: Boolean = false,
    /** Timeframe (in minutes) for IFVG detection: 1, 3, 5, 15, 30, 60. */
    val ifvgTimeframe: Int = 1,
    val minIfvgAtr: Double = 0.0,
    /** Require RSI cross in the reversal direction after touching level. */
    val enableCandle: Boolean = false,
    val candleTimeframe: Int = 1,
    /** any = one of the supported reversal patterns. */
    val candlePattern: String = "any",
    val enableRsi: Boolean = false,
    /** Timeframe (in minutes) for RSI confirmation: 1, 3, 5, 15, 30, 60. */
    val rsiTimeframe: Int = 1,
    /** Wilder RSI lookback period. */
    val rsiLength: Int = 14,
    /** Buy setup (falling into support): RSI must cross up to/above this level (e.g. 50 or 30). */
    val rsiBullLevel: Double = 50.0,
    /** Sell setup (rising into resistance): RSI must cross down to/below this level (e.g. 50 or 70). */
    val rsiBearLevel: Double = 50.0,
) {
    val isPlain1mMssOnly: Boolean
        get() = enableMss && mssTimeframe == 1 && !requireMss5m && !requireFvg5m &&
            !enableFvg && !enableIfvg && !enableRsi && !enableCandle

    fun normalized(): StructureConfirmationConfig {
        val anySelected = enableMss || enableFvg || enableIfvg || enableRsi || enableCandle
        return copy(
            zoneRadius = zoneRadius.takeIf { it.isFinite() && it >= 0.0 } ?: 0.0,
            pivotLength = pivotLength.coerceIn(2, 50),
            displacementLookback = displacementLookback.coerceIn(1, 100),
            minPivotAtr = minPivotAtr.takeIf { it.isFinite() }?.coerceIn(0.0, 10.0) ?: 0.75,
            minPivotBars = minPivotBars.coerceIn(1, 200),
            minBreakAtr = minBreakAtr.takeIf { it.isFinite() }?.coerceIn(0.0, 5.0) ?: 0.10,
            enableMss = if (anySelected) enableMss else true,
            mssTimeframe = normalizeTimeframe(mssTimeframe),
            fvgTimeframe = normalizeTimeframe(fvgTimeframe),
            minFvgAtr = minFvgAtr.takeIf { it.isFinite() }?.coerceIn(0.0, 5.0) ?: 0.0,
            minIfvgAtr = minIfvgAtr.takeIf { it.isFinite() }?.coerceIn(0.0, 5.0) ?: 0.0,
            ifvgTimeframe = normalizeTimeframe(ifvgTimeframe),
            candleTimeframe = normalizeTimeframe(candleTimeframe),
            candlePattern = candlePattern.takeIf { it in setOf("any", "pin", "engulfing", "strong") } ?: "any",
            rsiTimeframe = normalizeTimeframe(rsiTimeframe),
            rsiLength = rsiLength.coerceIn(2, 100),
            rsiBullLevel = rsiBullLevel.takeIf { it.isFinite() }?.coerceIn(1.0, 99.0) ?: 50.0,
            rsiBearLevel = rsiBearLevel.takeIf { it.isFinite() }?.coerceIn(1.0, 99.0) ?: 50.0,
        )
    }

    /** Short human-readable summary of all active post-touch conditions. */
    fun summary(): String {
        val cfg = normalized()
        if (cfg.isPlain1mMssOnly && (cfg.minFvgAtr == 0.0 || !cfg.requireDisplacement)) return "1m MSS"
        val parts = mutableListOf<String>()
        if (cfg.enableMss) {
            parts += "${tfTag(cfg.mssTimeframe)} MSS" + (if (!cfg.requireDisplacement) " (no FVG)" else "")
            if (cfg.requireMss5m && cfg.mssTimeframe != 5) parts += "5m MSS"
            if (cfg.requireFvg5m) parts += "5m FVG"
        }
        if (cfg.enableMss && cfg.requireDisplacement && cfg.minFvgAtr > 0.0) parts += "${gapSizeName(cfg.minFvgAtr)} FVG minimum"
        if (cfg.enableFvg) parts += "${tfTag(cfg.fvgTimeframe)} FVG" + if (cfg.minFvgAtr > 0.0) " (${gapSizeName(cfg.minFvgAtr)}+)" else ""
        if (cfg.enableIfvg) parts += "${tfTag(cfg.ifvgTimeframe)} IFVG" + if (cfg.minIfvgAtr > 0.0) " (${gapSizeName(cfg.minIfvgAtr)}+)" else ""
        if (cfg.enableCandle) parts += "${tfTag(cfg.candleTimeframe)} ${candlePatternName(cfg.candlePattern)}"
        if (cfg.enableRsi) parts += "${tfTag(cfg.rsiTimeframe)} RSI(${cfg.rsiLength})"
        return parts.distinct().joinToString(" + ").ifEmpty { "1m MSS" }
    }

    private fun candlePatternName(pattern: String): String = when (pattern) {
        "pin" -> "Pin bar"; "engulfing" -> "Engulfing"; "strong" -> "Strong candle"; else -> "Reversal candle"
    }

    private fun gapSizeName(value: Double): String = ConfirmationPresets.gapSizes.entries.firstOrNull { it.value == value }?.key ?: "Custom"

    /** Changing any structural input invalidates a persisted detector state. */
    fun fingerprint(): String = normalized().let {
        val base = "${it.pivotLength}|${it.displacementLookback}|${it.minPivotAtr}|${it.minPivotBars}|" +
            "${it.minBreakAtr}|${it.requireDisplacement}"
        val key = if (it.isPlain1mMssOnly) base
        else "$base|${it.enableMss}|${it.mssTimeframe}|${it.requireMss5m}|${it.requireFvg5m}|" +
            "${it.enableFvg}|${it.fvgTimeframe}|${it.enableIfvg}|${it.ifvgTimeframe}|" +
            "${it.enableRsi}|${it.rsiTimeframe}|${it.rsiLength}|${it.rsiBullLevel}|${it.rsiBearLevel}"
        val candleKey = if (it.enableCandle) "|candle:${it.candleTimeframe}:${it.candlePattern}" else ""
        key + candleKey + if (it.minFvgAtr != 0.0 || it.minIfvgAtr != 0.0) "|gap:${it.minFvgAtr}:${it.minIfvgAtr}" else ""
    }

    companion object {
        const val MODE_NONE = "none"
        const val MODE_MSS_1M = "mss1m"
        val SUPPORTED_TIMEFRAMES = listOf(1, 3, 5, 15, 30, 60)
        val MSS_1M = StructureConfirmationConfig()

        fun normalizeTimeframe(minutes: Int): Int = when {
            minutes in SUPPORTED_TIMEFRAMES -> minutes
            minutes <= 1 -> 1
            else -> SUPPORTED_TIMEFRAMES.minBy { abs(it - minutes) }
        }

        fun tfTag(minutes: Int): String = if (minutes >= 60 && minutes % 60 == 0) "${minutes / 60}h" else "${minutes}m"
    }
}

enum class StructureEventKind { BOS, MSS, SWEEP, INVALID_BREAK }

data class StructureEvent(
    val kind: StructureEventKind,
    /** +1 bullish break, -1 bearish break. */
    val direction: Int,
    /** Candle open time, epoch milliseconds. */
    val time: Long,
    val level: Double,
    val close: Double,
    val atr: Double,
    val hasDisplacement: Boolean,
)

data class StructurePivot(
    val price: Double,
    val index: Int,
    val time: Long,
)

/** Persisted between closed candles so restarts do not replay or lose a shift. */
data class MarketStructureState(
    val trend: Int,
    val configKey: String,
    val barIndex: Int = -1,
    val lastBarTime: Long = -1L,
    val high: StructurePivot? = null,
    val low: StructurePivot? = null,
    val lastAcceptedHigh: StructurePivot? = null,
    val lastAcceptedLow: StructurePivot? = null,
    val highSwept: Boolean = false,
    val lowSwept: Boolean = false,
    val atr: Double = 0.0,
    val atrCount: Int = 0,
    val prevClose: Double = Double.NaN,
    val recent: List<Candle> = emptyList(),
    val lastBullFvgIndex: Int = Int.MIN_VALUE,
    val lastBearFvgIndex: Int = Int.MIN_VALUE,
)

data class StructureStep(
    val state: MarketStructureState,
    val events: List<StructureEvent>,
)

object MarketStructureDetector {

    const val INTERVAL_MS: Long = 60 * 1000L
    private const val ATR_LENGTH = 14

    fun initialState(config: StructureConfirmationConfig, expectedDirection: Int): MarketStructureState {
        val cfg = config.normalized()
        // Up zone = bullish approach, wait for bearish shift. Down zone mirrors it.
        return MarketStructureState(
            trend = if (expectedDirection < 0) 1 else -1,
            configKey = cfg.fingerprint(),
        )
    }

    /**
     * Builds pivots/ATR/FVG context from closed candles that started before the
     * zone was armed, including the candle containing the touch if it has closed.
     * Warm-up consumes broken levels but cannot emit events or flip the approach
     * trend: the alert is waiting for the reversal.
     */
    fun warmUp(
        candles: List<Candle>,
        config: StructureConfirmationConfig,
        expectedDirection: Int,
        armedAt: Long,
    ): MarketStructureState {
        val cfg = config.normalized()
        var state = initialState(cfg, expectedDirection)
        candles.asSequence()
            .filter { it.time < armedAt }
            .sortedBy { it.time }
            .forEach { bar ->
                state = advance(state, bar, cfg, emitEvents = false, lockTrend = true).state
            }
        return state
    }

    /** Convenience replay used by tests and diagnostics. */
    fun detect(
        candles: List<Candle>,
        config: StructureConfirmationConfig,
        armedAt: Long,
        expectedDirection: Int,
        afterTime: Long = -1L,
    ): List<StructureEvent> {
        val cfg = config.normalized()
        val ordered = candles.sortedBy { it.time }
        var state = warmUp(ordered, cfg, expectedDirection, armedAt)
        val events = mutableListOf<StructureEvent>()
        ordered.asSequence()
            .filter { it.time >= armedAt && it.time + INTERVAL_MS > armedAt }
            .forEach { bar ->
                val step = advance(state, bar, cfg, emitEvents = bar.time > afterTime)
                state = step.state
                events += step.events
            }
        return events
    }

    /**
     * Pushes one closed candle. Duplicate/out-of-order candles are ignored by the
     * persisted open-time watermark. [emitEvents] is false during warm-up.
     */
    fun advance(
        previous: MarketStructureState,
        bar: Candle,
        config: StructureConfirmationConfig,
        emitEvents: Boolean = true,
        lockTrend: Boolean = false,
    ): StructureStep {
        val cfg = config.normalized()
        var state = if (previous.configKey != cfg.fingerprint()) {
            initialState(cfg, if (previous.trend > 0) -1 else 1)
        } else previous
        if (bar.time <= state.lastBarTime) return StructureStep(state, emptyList())

        val index = state.barIndex + 1
        val tr = if (!state.prevClose.isFinite()) bar.high - bar.low else max(
            bar.high - bar.low,
            max(abs(bar.high - state.prevClose), abs(bar.low - state.prevClose)),
        )
        val atrCount = state.atrCount + 1
        val atr = if (atrCount <= ATR_LENGTH) {
            (state.atr * (atrCount - 1) + tr) / atrCount
        } else {
            (state.atr * (ATR_LENGTH - 1) + tr) / ATR_LENGTH
        }

        val keep = max(cfg.pivotLength * 2 + 1, 3)
        val recent = (state.recent + bar).takeLast(keep)
        var lastBullFvg = state.lastBullFvgIndex
        var lastBearFvg = state.lastBearFvgIndex
        if (recent.size >= 3) {
            val twoBack = recent[recent.size - 3]
            if (bar.low > twoBack.high && bar.low - twoBack.high >= cfg.minFvgAtr * atr) lastBullFvg = index - 1
            if (bar.high < twoBack.low && twoBack.low - bar.high >= cfg.minFvgAtr * atr) lastBearFvg = index - 1
        }

        var high = state.high
        var low = state.low
        var lastHigh = state.lastAcceptedHigh
        var lastLow = state.lastAcceptedLow
        var highSwept = state.highSwept
        var lowSwept = state.lowSwept

        if (recent.size >= cfg.pivotLength * 2 + 1) {
            val centerIndex = recent.size - 1 - cfg.pivotLength
            val center = recent[centerIndex]
            val left = recent.subList(centerIndex - cfg.pivotLength, centerIndex)
            val right = recent.subList(centerIndex + 1, recent.size)
            val pivotIndex = index - cfg.pivotLength
            val isHigh = left.all { it.high <= center.high } && right.all { it.high <= center.high }
            val isLow = left.all { it.low >= center.low } && right.all { it.low >= center.low }
            if (isHigh && acceptPivot(center.high, pivotIndex, lastHigh, cfg, atr)) {
                high = StructurePivot(center.high, pivotIndex, center.time)
                lastHigh = high
                highSwept = false
            }
            if (isLow && acceptPivot(center.low, pivotIndex, lastLow, cfg, atr)) {
                low = StructurePivot(center.low, pivotIndex, center.time)
                lastLow = low
                lowSwept = false
            }
        }

        var trend = state.trend
        val events = mutableListOf<StructureEvent>()
        fun emit(kind: StructureEventKind, direction: Int, pivot: StructurePivot, displacement: Boolean) {
            if (emitEvents) {
                events += StructureEvent(kind, direction, bar.time, pivot.price, bar.close, atr, displacement)
            }
        }

        if (atr > 0.0) {
            val bullDisp = lastBullFvg != Int.MIN_VALUE && index - lastBullFvg <= cfg.displacementLookback
            val bearDisp = lastBearFvg != Int.MIN_VALUE && index - lastBearFvg <= cfg.displacementLookback
            val pad = cfg.minBreakAtr * atr

            if (trend == 1) {
                high?.let { pivot ->
                    if (bar.high > pivot.price) {
                        if (bar.close > pivot.price) {
                            emit(StructureEventKind.BOS, 1, pivot, bullDisp)
                            high = null
                        } else if (!highSwept) {
                            emit(StructureEventKind.SWEEP, 1, pivot, bullDisp)
                            highSwept = true
                        }
                    }
                }
                low?.let { pivot ->
                    if (bar.low < pivot.price) {
                        if (bar.close < pivot.price) {
                            val decisive = bar.close <= pivot.price - pad
                            val valid = decisive && (!cfg.requireDisplacement || bearDisp)
                            emit(if (valid) StructureEventKind.MSS else StructureEventKind.INVALID_BREAK, -1, pivot, bearDisp)
                            if (valid && !lockTrend) trend = -1
                            low = null
                        } else if (!lowSwept) {
                            emit(StructureEventKind.SWEEP, -1, pivot, bearDisp)
                            lowSwept = true
                        }
                    }
                }
            } else {
                low?.let { pivot ->
                    if (bar.low < pivot.price) {
                        if (bar.close < pivot.price) {
                            emit(StructureEventKind.BOS, -1, pivot, bearDisp)
                            low = null
                        } else if (!lowSwept) {
                            emit(StructureEventKind.SWEEP, -1, pivot, bearDisp)
                            lowSwept = true
                        }
                    }
                }
                high?.let { pivot ->
                    if (bar.high > pivot.price) {
                        if (bar.close > pivot.price) {
                            val decisive = bar.close >= pivot.price + pad
                            val valid = decisive && (!cfg.requireDisplacement || bullDisp)
                            emit(if (valid) StructureEventKind.MSS else StructureEventKind.INVALID_BREAK, 1, pivot, bullDisp)
                            if (valid && !lockTrend) trend = 1
                            high = null
                        } else if (!highSwept) {
                            emit(StructureEventKind.SWEEP, 1, pivot, bullDisp)
                            highSwept = true
                        }
                    }
                }
            }
        }

        state = state.copy(
            trend = trend,
            barIndex = index,
            lastBarTime = bar.time,
            high = high,
            low = low,
            lastAcceptedHigh = lastHigh,
            lastAcceptedLow = lastLow,
            highSwept = highSwept,
            lowSwept = lowSwept,
            atr = atr,
            atrCount = atrCount,
            prevClose = bar.close,
            recent = recent,
            lastBullFvgIndex = lastBullFvg,
            lastBearFvgIndex = lastBearFvg,
        )
        return StructureStep(state, events)
    }

    /**
     * Same-side pivots must be separated by both bar count and volatility-scaled
     * price distance. The last accepted pivot is retained even after the active
     * level breaks, so a break cannot reset the spacing guard.
     */
    private fun acceptPivot(
        price: Double,
        index: Int,
        previous: StructurePivot?,
        cfg: StructureConfirmationConfig,
        atr: Double,
    ): Boolean {
        if (previous == null) return true
        if (index - previous.index < cfg.minPivotBars) return false
        if (cfg.minPivotAtr > 0.0 && atr > 0.0 && abs(price - previous.price) < cfg.minPivotAtr * atr) return false
        return true
    }
}

/**
 * Evaluates one or more post-touch confirmation conditions (MSS, FVG, IFVG, RSI,
 * 5M alignment) across closed candles aggregated from the 1-minute stream.
 *
 * Every enabled condition in [StructureConfirmationConfig] must occur on a closed
 * candle after [armedAt] before [MultiConditionResult.allMet] turns true.
 */
object PostTouchConditionEvaluator {

    data class ConditionHit(
        val time: Long,
        val close: Double,
    )

    data class ConditionCheck(
        val key: String,
        val label: String,
        val hit: ConditionHit?,
    )

    data class MultiConditionResult(
        val allMet: Boolean,
        val close: Double,
        val source: String,
        val statusText: String,
        val checks: List<ConditionCheck>,
    )

    private data class OpposingFvg(
        val formedIndex: Int,
        val top: Double,
        val bottom: Double,
    )

    /**
     * Aggregates sorted closed 1m candles into closed [tfMinutes] candles.
     * Any higher-timeframe bucket whose closing minute has not yet finished is
     * excluded so an in-progress 5m/15m/1h candle can never fire prematurely.
     */
    fun aggregateClosedCandles(bars1m: List<Candle>, tfMinutes: Int): List<Candle> {
        val ordered = bars1m.distinctBy { it.time }.sortedBy { it.time }
        if (ordered.isEmpty()) return emptyList()
        val minutes = StructureConfirmationConfig.normalizeTimeframe(tfMinutes)
        if (minutes <= 1) return ordered
        val stepMs = minutes * MarketStructureDetector.INTERVAL_MS
        val newestClosedEnd = ordered.last().time + MarketStructureDetector.INTERVAL_MS
        val buckets = LinkedHashMap<Long, MutableList<Candle>>()
        for (bar in ordered) {
            val bucketStart = Math.floorDiv(bar.time, stepMs) * stepMs
            if (bucketStart + stepMs > newestClosedEnd) continue
            buckets.getOrPut(bucketStart) { mutableListOf() }.add(bar)
        }
        // A timestamp at the end of a bucket is not proof that every minute
        // arrived. Missing history must not fabricate a closed HTF confirmation.
        return buckets.entries.filter { (bucketStart, chunk) ->
            chunk.size == minutes && chunk.withIndex().all { (index, bar) ->
                bar.time == bucketStart + index * MarketStructureDetector.INTERVAL_MS
            }
        }.map { (bucketStart, chunk) ->
            Candle(
                time = bucketStart,
                open = chunk.first().open,
                high = chunk.maxOf { it.high },
                low = chunk.minOf { it.low },
                close = chunk.last().close,
                volume = chunk.sumOf { it.volume },
            )
        }
    }

    private fun isPostTouch(barTime: Long, stepMs: Long, armedAt: Long): Boolean =
        if (stepMs <= MarketStructureDetector.INTERVAL_MS) barTime >= armedAt else barTime + stepMs > armedAt

    fun detectMss(
        bars: List<Candle>,
        stepMs: Long,
        armedAt: Long,
        expectedDirection: Int,
        cfg: StructureConfirmationConfig,
    ): ConditionHit? {
        if (bars.isEmpty()) return null
        val norm = cfg.normalized()
        var state = MarketStructureDetector.initialState(norm, expectedDirection)
        for (bar in bars) {
            val post = isPostTouch(bar.time, stepMs, armedAt)
            val step = MarketStructureDetector.advance(
                previous = state,
                bar = bar,
                config = norm,
                emitEvents = post,
                lockTrend = !post,
            )
            state = step.state
            val hit = step.events.firstOrNull { it.kind == StructureEventKind.MSS && it.direction == expectedDirection }
            if (hit != null) return ConditionHit(hit.time, hit.close)
        }
        return null
    }

    /** Mean true range of up to fourteen completed bars before gap formation. */
    private fun priorAtr(bars: List<Candle>, index: Int): Double =
        (maxOf(0, index - 14) until index).map { i ->
            val bar = bars[i]
            val previous = bars.getOrNull(i - 1)?.close ?: bar.open
            maxOf(bar.high - bar.low, abs(bar.high - previous), abs(bar.low - previous))
        }.average().takeIf { it.isFinite() } ?: 0.0

    /** 3-candle ICT Fair Value Gap formed in [expectedDirection] after touching the level. */
    fun detectFvg(
        bars: List<Candle>,
        stepMs: Long,
        armedAt: Long,
        expectedDirection: Int,
        minGapAtr: Double = 0.0,
    ): ConditionHit? {
        if (bars.size < 3) return null
        for (i in 2 until bars.size) {
            val bar = bars[i]
            if (!isPostTouch(bar.time, stepMs, armedAt)) continue
            val twoBack = bars[i - 2]
            val hit = if (expectedDirection > 0) bar.low > twoBack.high else bar.high < twoBack.low
            val gap = if (expectedDirection > 0) bar.low - twoBack.high else twoBack.low - bar.high
            if (hit && gap >= minGapAtr * priorAtr(bars, i)) return ConditionHit(bar.time, bar.close)
        }
        return null
    }

    /**
     * ICT Inverse Fair Value Gap (IFVG): an un-inverted opposing FVG (Bearish FVG
     * for a bullish reversal, Bullish FVG for a bearish reversal) whose far boundary
     * is closed through in [expectedDirection] after touching the target level.
     */
    fun detectIfvg(
        bars: List<Candle>,
        stepMs: Long,
        armedAt: Long,
        expectedDirection: Int,
        minGapAtr: Double = 0.0,
    ): ConditionHit? {
        if (bars.size < 3) return null
        val activeZones = mutableListOf<OpposingFvg>()
        for (i in bars.indices) {
            val bar = bars[i]
            val post = isPostTouch(bar.time, stepMs, armedAt)
            val inverted = activeZones.filter { zone ->
                zone.formedIndex < i && (if (expectedDirection > 0) bar.close > zone.top else bar.close < zone.bottom)
            }
            if (inverted.isNotEmpty()) {
                activeZones.removeAll(inverted.toSet())
                if (post) return ConditionHit(bar.time, bar.close)
            }
            if (i >= 2) {
                val twoBack = bars[i - 2]
                if (expectedDirection > 0 && bar.high < twoBack.low && twoBack.low - bar.high >= minGapAtr * priorAtr(bars, i)) {
                    activeZones += OpposingFvg(formedIndex = i, top = twoBack.low, bottom = bar.high)
                } else if (expectedDirection < 0 && bar.low > twoBack.high && bar.low - twoBack.high >= minGapAtr * priorAtr(bars, i)) {
                    activeZones += OpposingFvg(formedIndex = i, top = bar.low, bottom = twoBack.high)
                }
                while (activeZones.size > 32) activeZones.removeAt(0)
            }
        }
        return null
    }

    /** Wilder RSI cross in [expectedDirection] after touching the target level. */
    fun detectRsi(
        bars: List<Candle>,
        stepMs: Long,
        armedAt: Long,
        expectedDirection: Int,
        length: Int,
        bullLevel: Double,
        bearLevel: Double,
    ): ConditionHit? {
        val period = length.coerceIn(2, 100)
        if (bars.size <= period) return null
        var avgGain = 0.0
        var avgLoss = 0.0
        for (i in 1..period) {
            val delta = bars[i].close - bars[i - 1].close
            if (delta > 0) avgGain += delta else avgLoss -= delta
        }
        avgGain /= period
        avgLoss /= period
        fun rsiOf(gain: Double, loss: Double): Double =
            when {
                gain <= 1e-12 && loss <= 1e-12 -> 50.0
                loss <= 1e-12 -> 100.0
                else -> 100.0 - (100.0 / (1.0 + gain / loss))
            }

        var prevRsi = rsiOf(avgGain, avgLoss)
        for (i in (period + 1) until bars.size) {
            val bar = bars[i]
            val delta = bar.close - bars[i - 1].close
            val gain = if (delta > 0) delta else 0.0
            val loss = if (delta < 0) -delta else 0.0
            avgGain = (avgGain * (period - 1) + gain) / period
            avgLoss = (avgLoss * (period - 1) + loss) / period
            val rsi = rsiOf(avgGain, avgLoss)
            if (isPostTouch(bar.time, stepMs, armedAt)) {
                val crossed = if (expectedDirection > 0) {
                    prevRsi < bullLevel && rsi >= bullLevel
                } else {
                    prevRsi > bearLevel && rsi <= bearLevel
                }
                if (crossed) return ConditionHit(bar.time, bar.close)
            }
            prevRsi = rsi
        }
        return null
    }

    /** Closed reversal candles only; direction is the reversal away from the touched level.
     * Pin: rejection wick >= 2 bodies, opposite wick <= 25% of range.
     * Engulfing: opposite previous body fully covered by this body.
     * Strong: body >= 70% of range, close in the outer 20%.
     */
    private fun detectCandle(bars: List<Candle>, stepMs: Long, armedAt: Long, direction: Int, pattern: String): ConditionHit? {
        for ((i, bar) in bars.withIndex()) {
            if (!isPostTouch(bar.time, stepMs, armedAt)) continue
            val range = bar.high - bar.low
            val body = kotlin.math.abs(bar.close - bar.open)
            if (range <= 0.0 || body <= 0.0) continue
            val bullish = direction > 0
            if ((bar.close > bar.open) != bullish) continue
            val upper = bar.high - maxOf(bar.open, bar.close)
            val lower = minOf(bar.open, bar.close) - bar.low
            val pin = if (bullish) lower >= 2 * body && upper <= range * .25
                else upper >= 2 * body && lower <= range * .25
            val prev = bars.getOrNull(i - 1)
            val engulfing = prev != null && (if (bullish) prev.close < prev.open && bar.open <= prev.close && bar.close >= prev.open
                else prev.close > prev.open && bar.open >= prev.close && bar.close <= prev.open)
            val strong = body >= range * .7 && (if (bullish) bar.close >= bar.high - range * .2 else bar.close <= bar.low + range * .2)
            val matches = when (pattern) { "pin" -> pin; "engulfing" -> engulfing; "strong" -> strong; else -> pin || engulfing || strong }
            if (matches) return ConditionHit(bar.time, bar.close)
        }
        return null
    }

    fun evaluateAll(
        bars1m: List<Candle>,
        config: StructureConfirmationConfig,
        expectedDirection: Int,
        armedAt: Long,
    ): MultiConditionResult {
        val cfg = config.normalized()
        val cache = mutableMapOf<Int, List<Candle>>()
        fun series(tf: Int): List<Candle> = cache.getOrPut(StructureConfirmationConfig.normalizeTimeframe(tf)) {
            aggregateClosedCandles(bars1m, tf)
        }
        fun stepOf(tf: Int): Long = StructureConfirmationConfig.normalizeTimeframe(tf) * MarketStructureDetector.INTERVAL_MS
        val checks = mutableListOf<ConditionCheck>()

        if (cfg.enableMss) {
            val tf = cfg.mssTimeframe
            val tag = StructureConfirmationConfig.tfTag(tf)
            checks += ConditionCheck(
                key = "mss_$tag",
                label = "$tag MSS",
                hit = detectMss(series(tf), stepOf(tf), armedAt, expectedDirection, cfg),
            )
            if (cfg.requireMss5m && tf != 5) {
                val mss5Cfg = if (cfg.requireFvg5m) cfg.copy(requireDisplacement = true) else cfg
                checks += ConditionCheck(
                    key = "mss_5m",
                    label = "5m MSS",
                    hit = detectMss(series(5), stepOf(5), armedAt, expectedDirection, mss5Cfg),
                )
            }
            if (cfg.requireFvg5m) {
                checks += ConditionCheck(
                    key = "fvg_5m_mss",
                    label = "5m FVG",
                    hit = detectFvg(series(5), stepOf(5), armedAt, expectedDirection, cfg.minFvgAtr),
                )
            }
        }
        if (cfg.enableFvg) {
            val tf = cfg.fvgTimeframe
            val tag = StructureConfirmationConfig.tfTag(tf)
            checks += ConditionCheck(
                key = "fvg_$tag",
                label = "$tag FVG",
                hit = detectFvg(series(tf), stepOf(tf), armedAt, expectedDirection, cfg.minFvgAtr),
            )
        }
        if (cfg.enableIfvg) {
            val tf = cfg.ifvgTimeframe
            val tag = StructureConfirmationConfig.tfTag(tf)
            checks += ConditionCheck(
                key = "ifvg_$tag",
                label = "$tag IFVG",
                hit = detectIfvg(series(tf), stepOf(tf), armedAt, expectedDirection, cfg.minIfvgAtr),
            )
        }
        if (cfg.enableRsi) {
            val tf = cfg.rsiTimeframe
            val tag = StructureConfirmationConfig.tfTag(tf)
            checks += ConditionCheck(
                key = "rsi_$tag",
                label = "$tag RSI(${cfg.rsiLength})",
                hit = detectRsi(series(tf), stepOf(tf), armedAt, expectedDirection, cfg.rsiLength, cfg.rsiBullLevel, cfg.rsiBearLevel),
            )
        }

        if (cfg.enableCandle) {
            val tf = cfg.candleTimeframe
            val tag = StructureConfirmationConfig.tfTag(tf)
            checks += ConditionCheck(key = "candle_${tag}_${cfg.candlePattern}", label = "$tag ${when (cfg.candlePattern) { "pin" -> "Pin bar"; "engulfing" -> "Engulfing"; "strong" -> "Strong candle"; else -> "Reversal candle" }}",
                hit = detectCandle(series(tf), stepOf(tf), armedAt, expectedDirection, cfg.candlePattern))
        }
        val allMet = checks.isNotEmpty() && checks.all { it.hit != null }
        val latest = checks.mapNotNull { it.hit }.maxByOrNull { it.time }
        val dirPrefix = if (expectedDirection < 0) "bearish" else "bullish"
        val source = if (cfg.isPlain1mMssOnly) {
            "${dirPrefix}_mss_1m"
        } else {
            "${dirPrefix}_" + checks.joinToString("+") { it.key }.take(48)
        }
        val done = checks.filter { it.hit != null }.map { "✓ ${it.label}" }
        val pending = checks.filter { it.hit == null }.map { it.label }
        val status = when {
            allMet -> "Confirmed: ${checks.joinToString(" + ") { it.label }}"
            done.isEmpty() -> "Waiting for ${pending.joinToString(" + ")}"
            else -> "${done.joinToString(", ")} · waiting for ${pending.joinToString(" + ")}"
        }
        return MultiConditionResult(
            allMet = allMet,
            close = latest?.close ?: bars1m.lastOrNull()?.close ?: 0.0,
            source = source,
            statusText = status,
            checks = checks,
        )
    }
}

/** Named UI choices; raw values remain persisted so old/custom alerts survive. */
object ConfirmationPresets {
    val gapSizes = linkedMapOf("Any size" to 0.0, "Small" to 0.1, "Medium" to 0.25, "Large" to 0.5, "Very large" to 1.0)
    val mssNames = listOf("Sensitive", "Balanced", "Strict")
    fun mss(config: StructureConfirmationConfig, name: String): StructureConfirmationConfig = when (name) {
        "Sensitive" -> config.copy(pivotLength = 2, minPivotAtr = 0.25, minPivotBars = 2, minBreakAtr = 0.05, displacementLookback = 15)
        "Balanced" -> config.copy(pivotLength = 5, minPivotAtr = 0.75, minPivotBars = 5, minBreakAtr = 0.1, displacementLookback = 10)
        "Strict" -> config.copy(pivotLength = 8, minPivotAtr = 1.25, minPivotBars = 8, minBreakAtr = 0.25, displacementLookback = 5)
        else -> config
    }
    fun mssName(config: StructureConfirmationConfig): String = mssNames.firstOrNull { name ->
        val preset = mss(config, name)
        preset.pivotLength == config.pivotLength && preset.minPivotAtr == config.minPivotAtr &&
            preset.minPivotBars == config.minPivotBars && preset.minBreakAtr == config.minBreakAtr &&
            preset.displacementLookback == config.displacementLookback
    } ?: "Custom"
}
