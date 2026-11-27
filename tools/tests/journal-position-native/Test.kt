package com.pricealert.dossier.journal
import com.pricealert.dossier.data.local.Candle
import com.pricealert.dossier.ui.markets.ChartDrawing
fun ChartDrawing.isPositionTool() = tool == "long" || tool == "short"
fun main() {
    val bars = listOf(Candle(0, 100.0, 100.5, 99.5, 100.0), Candle(60_000, 100.0, 102.0, 99.5, 101.0), Candle(120_000, 100.0, 100.5, 99.0, 99.0))
    val win = ChartDrawing("long", 0, 180_000, 100.0, 102.0, 99.0)
    val loss = ChartDrawing("long", 120_000, 180_000, 100.0, 102.0, 99.0)
    val result = journalPositionVerdict(listOf(win, loss), bars, 60_000, false)!!
    check(result.closed && result.rMultiple == 1.0 && result.price.isNaN()) { result }
    val open = loss.copy(t1 = 180_000, t2 = 240_000)
    check(!journalPositionVerdict(listOf(win, open), bars, 60_000, false)!!.closed)
    check(journalPositionVerdict(listOf(win), bars, 60_000, false)!!.rMultiple == 2.0)
    println("OK — native combined R and unfilled position")
}
