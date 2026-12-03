package com.pricealert.dossier.journal

import com.pricealert.dossier.data.journal.JournalPositionBox
import com.pricealert.dossier.data.journal.realisedR
import com.pricealert.dossier.data.local.Candle
import com.pricealert.dossier.ui.markets.ChartDrawing
import com.pricealert.dossier.ui.markets.PositionOutcome
import com.pricealert.dossier.ui.markets.PositionTrace
import com.pricealert.dossier.ui.markets.positionTrace
import java.util.Locale

/**
 * What the position tools on a chart add up to.
 *
 * [trace] is what the journal files: the single box's own trace, or the boxes
 * combined. [boxes] is every position tool with what the loaded candles already
 * decided for it, so the closed ones keep their result even while a sibling is
 * still running.
 */
internal data class JournalPositionGroup(
    val trace: PositionTrace?,
    val boxes: List<JournalPositionBox>,
) {
    /** True when the chart carried more than one position tool. */
    val combined: Boolean get() = boxes.size > 1
    val closedCount: Int get() = boxes.count { it.closed }
    val openCount: Int get() = boxes.size - closedCount

    /** The R the closed boxes earned together; null while none has closed. */
    val realisedR: Double? get() = boxes.realisedR()

    /** Some boxes are closed and at least one is not: their result must not be lost. */
    val partial: Boolean get() = combined && closedCount > 0 && openCount > 0
}

/**
 * Traces every position tool on the chart and combines them.
 *
 * Boxes are equally risked, so the group's result is the sum of their R. The
 * group is only *decided* once every box is closed: while one is still running
 * (or was never filled) the entry stays open — and the R the closed boxes have
 * already earned rides along instead of being thrown away, which is what made a
 * stopped box disappear from the journal whenever a sibling was still open.
 *
 * @return null when the chart carries no position tool at all.
 */
internal fun journalPositionGroup(
    drawings: List<ChartDrawing>,
    candles: List<Candle>,
    intervalMs: Long,
    replay: Boolean,
): JournalPositionGroup? {
    val boxes = drawings.filter { it.isPositionTool() }
    if (boxes.isEmpty()) return null
    // A replay reveals its tape bar by bar, so a box stays active past the
    // rectangle's own right edge until its stop or target is reached.
    val traces = boxes.map { box ->
        box.stopPrice?.let { stop ->
            positionTrace(
                candles = candles,
                startTime = if (replay) minOf(box.t1, box.t2) else box.t1,
                entry = box.p1,
                target = box.p2,
                stop = stop,
                intervalMs = intervalMs,
                endTime = if (replay) null else box.t2,
            )
        }
    }
    val states = boxes.mapIndexed { index, box ->
        val trace = traces[index]
        JournalPositionBox(
            t1 = box.t1,
            t2 = box.t2,
            entry = box.p1,
            target = box.p2,
            stop = box.stopPrice ?: Double.NaN,
            // A box the price never reached has no trade to describe, and neither
            // has one drawn without a stop.
            filled = trace != null,
            closed = trace?.closed == true,
            outcome = trace?.outcome?.name?.lowercase(Locale.ROOT) ?: JournalPositionBox.OPEN,
            rMultiple = trace?.rMultiple,
            price = trace?.price?.takeIf { it.isFinite() },
            priceTime = trace?.priceTime?.takeIf { it > 0L },
        )
    }
    // One box is the trade itself: its own trace is the verdict, unfilled and all.
    if (boxes.size == 1) return JournalPositionGroup(traces.first(), states)

    val realised = states.realisedR()
    val allClosed = states.all { it.closed && it.rMultiple?.isFinite() == true }
    val trace = if (allClosed) {
        PositionTrace(0, 0, Double.NaN, true, PositionOutcome.EXPIRED, realised ?: 0.0)
    } else {
        // Still running — and the closed boxes keep their R, so a stop is not lost.
        PositionTrace(0, 0, Double.NaN, false, PositionOutcome.OPEN, realised)
    }
    return JournalPositionGroup(trace, states)
}
