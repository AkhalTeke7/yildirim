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
    val requireDisplacement: Boolean = true,
) {
    fun normalized(): StructureConfirmationConfig = copy(
        zoneRadius = zoneRadius.takeIf { it.isFinite() && it >= 0.0 } ?: 0.0,
        pivotLength = pivotLength.coerceIn(2, 50),
        displacementLookback = displacementLookback.coerceIn(1, 100),
        minPivotAtr = minPivotAtr.takeIf { it.isFinite() }?.coerceIn(0.0, 10.0) ?: 0.75,
        minPivotBars = minPivotBars.coerceIn(1, 200),
        minBreakAtr = minBreakAtr.takeIf { it.isFinite() }?.coerceIn(0.0, 5.0) ?: 0.10,
    )

    /** Changing any structural input invalidates a persisted detector state. */
    fun fingerprint(): String = normalized().let {
        "${it.pivotLength}|${it.displacementLookback}|${it.minPivotAtr}|${it.minPivotBars}|" +
            "${it.minBreakAtr}|${it.requireDisplacement}"
    }

    companion object {
        const val MODE_NONE = "none"
        const val MODE_MSS_1M = "mss1m"
        val MSS_1M = StructureConfirmationConfig()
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
            if (bar.low > twoBack.high) lastBullFvg = index - 1
            if (bar.high < twoBack.low) lastBearFvg = index - 1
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
