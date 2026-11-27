package com.pricealert.dossier.journal

import com.pricealert.dossier.data.local.Candle
import com.pricealert.dossier.ui.markets.ChartDrawing
import com.pricealert.dossier.ui.markets.PositionOutcome
import com.pricealert.dossier.ui.markets.PositionTrace
import com.pricealert.dossier.ui.markets.positionTrace

/** Aggregate equally risked boxes; do not mark a group closed while any box is open/unfilled. */
internal fun journalPositionVerdict(drawings: List<ChartDrawing>, candles: List<Candle>, intervalMs: Long, replay: Boolean): PositionTrace? {
    val boxes = drawings.filter { it.isPositionTool() }
    if (boxes.isEmpty()) return null
    val traces = boxes.map { box ->
        box.stopPrice?.let { stop -> positionTrace(candles, if (replay) minOf(box.t1, box.t2) else box.t1,
            box.p1, box.p2, stop, intervalMs, if (replay) null else box.t2) }
    }
    if (boxes.size == 1) return traces.first()
    if (traces.any { it == null || !it.closed || it.rMultiple == null || !it.rMultiple.isFinite() }) {
        return PositionTrace(0, 0, Double.NaN, false, PositionOutcome.OPEN, null)
    }
    val sum = traces.sumOf { it!!.rMultiple!! }.let { if (kotlin.math.abs(it) < 1e-9) 0.0 else it }
    return PositionTrace(0, 0, Double.NaN, true, PositionOutcome.EXPIRED, sum)
}
