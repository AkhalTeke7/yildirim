package com.pricealert.dossier.journal

import com.pricealert.dossier.data.journal.encodeJournalPositionBoxes
import com.pricealert.dossier.data.local.Candle
import com.pricealert.dossier.ui.markets.ChartDrawing

fun ChartDrawing.isPositionTool() = tool == "long" || tool == "short"

fun main() {
    val bars = listOf(
        Candle(0, 100.0, 100.5, 99.5, 100.0),
        Candle(60_000, 100.0, 102.0, 99.5, 101.0),
        Candle(120_000, 100.0, 100.5, 99.0, 99.0),
    )
    val win = ChartDrawing("long", 0, 180_000, 100.0, 102.0, 99.0)
    val loss = ChartDrawing("long", 120_000, 180_000, 100.0, 102.0, 99.0)

    // Both closed: the entry is decided by the sum of their R.
    val combined = journalPositionGroup(listOf(win, loss), bars, 60_000, false)!!
    val combinedTrace = combined.trace!!
    check(combinedTrace.closed && combinedTrace.rMultiple == 1.0 && combinedTrace.price.isNaN()) { combinedTrace }
    check(combined.closedCount == 2 && combined.openCount == 0 && !combined.partial) { combined }

    // A box whose window lies past the loaded candles was never filled, so the
    // group stays open — and the closed box keeps its result.
    val open = loss.copy(t1 = 180_000, t2 = 240_000)
    val partial = journalPositionGroup(listOf(win, open), bars, 60_000, false)!!
    check(!partial.trace!!.closed) { "the group is not decided while a box runs: ${partial.trace}" }
    check(partial.partial && partial.closedCount == 1 && partial.openCount == 1) { partial }
    check(partial.realisedR == 2.0) { "the closed box keeps its +2R: ${partial.realisedR}" }
    check(partial.boxes[0].closed && !partial.boxes[1].closed && !partial.boxes[1].filled) { partial.boxes }

    // What the journal would store for that entry: both boxes, each with its own
    // levels and its own result.
    val stored = encodeJournalPositionBoxes(partial.boxes)
    check(stored.startsWith("[{") && stored.endsWith("}]")) { stored }
    check(stored.contains("\"t1\":0") && stored.contains("\"t2\":180000")) { stored }
    check(stored.contains("\"entry\":100.0") && stored.contains("\"target\":102.0") && stored.contains("\"stop\":99.0")) { stored }
    check(stored.contains("\"closed\":true") && stored.contains("\"outcome\":\"target\"") && stored.contains("\"rMultiple\":2.0")) { stored }
    check(stored.contains("\"closed\":false") && stored.contains("\"outcome\":\"open\"") && stored.contains("\"filled\":false")) { stored }

    // The stopped box beside a running one: the stop is what must not be lost.
    val stopped = ChartDrawing("long", 60_000, 180_000, 100.0, 102.0, 99.5)
    val stoppedPartial = journalPositionGroup(listOf(stopped, open), bars, 60_000, false)!!
    check(stoppedPartial.partial && stoppedPartial.realisedR == -1.0) { stoppedPartial }
    check(!stoppedPartial.trace!!.closed && stoppedPartial.trace!!.rMultiple == -1.0) { stoppedPartial.trace }
    check(stoppedPartial.boxes[0].outcome == "stop" && stoppedPartial.boxes[0].price == 99.5) { stoppedPartial.boxes }

    // One box is the trade itself: its own trace, unfilled and all.
    check(journalPositionGroup(listOf(win), bars, 60_000, false)!!.trace!!.rMultiple == 2.0)
    check(journalPositionGroup(listOf(open), bars, 60_000, false)!!.trace == null)
    check(journalPositionGroup(emptyList(), bars, 60_000, false) == null)

    println("OK — native combined R, partly closed group and unfilled position")
}
