package com.pricealert.dossier.journal

import android.content.Context
import com.pricealert.dossier.data.db.TradeEntity
import com.pricealert.dossier.data.journal.JournalRepository
import com.pricealert.dossier.data.local.Candle
import com.pricealert.dossier.ui.markets.ChartDrawing
import com.pricealert.dossier.ui.markets.DrawingTool
import kotlinx.coroutines.runBlocking
import java.time.Instant
import java.time.ZoneId

/**
 * Compiles and runs the real JournalCaptureService.send().
 *
 * Every assertion here is one of the four things that were wrong: the stop was
 * never stored, the strategy was never resolved, the P&L was a currency figure
 * derived from points, and the R:R percentage did not exist.
 */
private var failures = 0
private fun check(label: String, condition: Boolean, detail: String = "") {
    if (!condition) { failures++; println("  FAIL $label ${detail}") }
}
private fun eq(label: String, got: Any?, want: Any?) {
    if (got != want) { failures++; println("  FAIL $label: got <$got> want <$want>") }
}

private fun candles() = (0 until 40).map {
    Candle(it * 60_000L, 4140.0 + it, 4145.0 + it, 4138.0 + it, 4142.0 + it)
}

private val longTool = ChartDrawing(
    id = "p1", tool = DrawingTool.LONG, p1 = 4140.0, p2 = 4160.0, stopPrice = 4130.0,
    note = "waiting for the retest",
)

fun main() = runBlocking {
    val context = Context()
    val zone = ZoneId.of("UTC")
    val moment = Instant.parse("2024-01-15T14:00:00Z")

    // ---- 1. the stop is stored, not just drawn
    run {
        val repo = JournalRepository()
        val result = JournalCaptureService.send(
            context, repo,
            JournalCapture(
                symbol = "OANDA:XAUUSD", pair = "Gold / USD", timeframeLabel = "M15",
                candles = candles(), drawings = listOf(longTool),
            ),
            moment, zone,
        )
        check("send succeeded", result is JournalSendResult.Saved, result.toString())
        val trade = repo.saved!!
        eq("entry", trade.entry, "4140.00")
        eq("exit/target", trade.exit, "4160.00")
        eq("stop", trade.stop, "4130.00")
        eq("direction", trade.direction, "Long")
        eq("risk column", trade.risk, "1:2.00")
        // 2. R:R 2 becomes 2% when no number was typed
        eq("pnl is a percentage from R:R", trade.pnl, "2.00%")
        // 3. a strategy is always resolved
        check("strategy is not blank", trade.strategy.isNotBlank(), trade.strategy)
        check("strategiesJson is not empty", trade.strategiesJson != "[]", trade.strategiesJson)
        // session + clock still land in the note
        check("note keeps the drawing note", trade.note.startsWith("waiting for the retest"), trade.note)
        check("note carries London + New York", trade.note.contains("London + New York"), trade.note)
        check("note carries the clock", trade.note.contains("14:00"), trade.note)
    }

    // ---- 4. a typed number wins over the derived percentage
    run {
        val repo = JournalRepository()
        JournalCaptureService.send(
            context, repo,
            JournalCapture(
                symbol = "OANDA:XAUUSD", pair = "Gold / USD", timeframeLabel = "M15",
                candles = candles(), drawings = listOf(longTool), pnl = "-18",
            ),
            moment, zone,
        )
        eq("typed pnl wins", repo.saved!!.pnl, "-18")
    }

    // ---- explicit strategies are never overridden
    run {
        val repo = JournalRepository()
        repo.offers = listOf("Range")
        JournalCaptureService.send(
            context, repo,
            JournalCapture(
                symbol = "OANDA:XAUUSD", pair = "Gold / USD", timeframeLabel = "M15",
                candles = candles(), drawings = listOf(longTool), strategies = listOf("Breakout"),
            ),
            moment, zone,
        )
        eq("explicit strategy kept", repo.saved!!.strategy, "Breakout")
    }

    // ---- the journal's own strategies stand in when none were given
    run {
        val repo = JournalRepository()
        repo.offers = listOf("Liquidity sweep")
        JournalCaptureService.send(
            context, repo,
            JournalCapture(
                symbol = "OANDA:XAUUSD", pair = "Gold / USD", timeframeLabel = "M15",
                candles = candles(), drawings = listOf(longTool),
            ),
            moment, zone,
        )
        eq("falls back to the journal's list", repo.saved!!.strategy, "Liquidity sweep")
    }

    // ---- a chart with no position tool: no stop, no R:R, no fake percentage
    run {
        val repo = JournalRepository()
        JournalCaptureService.send(
            context, repo,
            JournalCapture(
                symbol = "OANDA:XAUUSD", pair = "Gold / USD", timeframeLabel = "M15",
                candles = candles(), drawings = emptyList(),
            ),
            moment, zone,
        )
        val trade = repo.saved!!
        eq("no stop on an analysis entry", trade.stop, "")
        eq("no pnl without a plan", trade.pnl, "")
        eq("analysis result", trade.result, "ANALYSIS")
    }

    // ---- percentFromRiskReward itself
    eq("R:R 2 -> 2%", JournalCaptureService.percentFromRiskReward(2.0), "2.00%")
    eq("R:R 1.5 -> 1.5%", JournalCaptureService.percentFromRiskReward(1.5), "1.50%")
    eq("no ratio -> nothing", JournalCaptureService.percentFromRiskReward(null), "")
    eq("zero ratio -> nothing", JournalCaptureService.percentFromRiskReward(0.0), "")

    if (failures > 0) { println("\n$failures failure(s)"); kotlin.system.exitProcess(1) }
    println("OK — send to journal stores stop, resolves a strategy, and derives the R:R percentage")
}
