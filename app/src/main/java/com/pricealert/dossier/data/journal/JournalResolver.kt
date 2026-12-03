package com.pricealert.dossier.data.journal

import com.pricealert.dossier.backtest.DukascopyProtocol
import com.pricealert.dossier.data.TRACKED_PAIRS
import com.pricealert.dossier.data.local.Candle
import com.pricealert.dossier.data.normalizeNumber
import com.pricealert.dossier.data.db.TradeEntity
import com.pricealert.dossier.ui.journal.journalOutcome
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Locale
import kotlin.math.abs

/**
 * Settles an open journal entry when the price reaches its stop or its target.
 *
 * Until now the journal had no idea a level had been hit: an entry filed from the
 * chart stayed `OPEN` until the trader went back and typed a result by hand. That
 * is why a trade that had clearly stopped out still read `OPEN` on the card — and
 * nothing in the app was comparing its levels to a price at all.
 *
 * The rules, in the order they are applied:
 *
 *  - Only a trade with an `OPEN` outcome is considered. A decided trade is the
 *    trader's record of what happened, and is never overwritten. `ANALYSIS` has no
 *    levels, so there is nothing to settle.
 *  - Both levels must be readable. Without an entry and a stop there is no risk to
 *    measure against, so a P&L cannot be derived and the entry is left alone.
 *  - A candle (or tick) that reaches **both** levels in the same step is booked as
 *    a stop. The order is unknowable from a single quote, and guessing in the
 *    trader's favour is how "everything is profit" happened the first time.
 *  - The stop wins ties at the same price for the same reason.
 *
 * P&L is a percentage of the entry, signed by direction: a long that runs from
 * 100 to 110 is `+10`, a short from 100 to 90 is also `+10`. That matches what the
 * journal already stores — a bare number is a percent of equity.
 *
 * A row filed from a chart with several position tools is different: it has one
 * plan per box, so `entry` / `stop` / `target` (the first box's levels) cannot
 * settle it. Such a row carries every box in `positionBoxesJson`, and each step
 * is offered to all of them. The entry is decided by the sum of the boxes' R only
 * once every box is closed; until then it stays `OPEN` and keeps what the closed
 * boxes already earned, so a stop is never lost because a sibling is still
 * running.
 */
object JournalResolver {

    /** What a single price means for one trade. */
    sealed interface Verdict {
        /** The price has not reached either level. */
        data object Waiting : Verdict

        /** The stop was reached. */
        data class Stopped(val price: Double, val percent: Double) : Verdict

        /** The target was reached. */
        data class Target(val price: Double, val percent: Double) : Verdict

        /**
         * Some boxes of a multi-position entry closed on this step and at least
         * one is still running: the entry stays `OPEN` and keeps what the closed
         * boxes earned.
         */
        data class Partial(
            val boxesJson: String,
            val realisedR: Double,
            val closedCount: Int,
            val total: Int,
        ) : Verdict

        /**
         * Every box is closed: the entry is decided by the sum of their R, at the
         * journal's `1R = 1%` convention the capture files a decided box with.
         */
        data class Settled(val result: String, val percent: Double, val boxesJson: String) : Verdict

        /** The row cannot be settled, and why — logged rather than silently skipped. */
        data class Unsettleable(val reason: String) : Verdict
    }

    /** The symbol whose quotes settle [trade], or null when the pair is not tracked. */
    fun symbolFor(trade: TradeEntity): String? {
        val pair = trade.pair.trim()
        if (pair.isEmpty()) return null
        TRACKED_PAIRS.firstOrNull {
            it.pair.equals(pair, ignoreCase = true) || it.symbol.equals(pair, ignoreCase = true)
        }?.let { return it.symbol }
        // The journal is free text and a trader types "XAUUSD" (or a replay capture
        // sends "DUKASCOPY:XAUUSD") as readily as "Gold / USD"; match the symbol's
        // own tail too so every spelling settles.
        val compact = pair.substringAfter(':').replace(" ", "").uppercase(Locale.US)
        return TRACKED_PAIRS.firstOrNull { meta ->
            val tail = meta.symbol.substringAfter(':').uppercase(Locale.US)
            tail == compact ||
                DukascopyProtocol.providerSymbol(meta.symbol)?.equals(compact, ignoreCase = true) == true ||
                meta.pair.replace(" ", "").equals(compact, ignoreCase = true)
        }?.symbol
    }

    /**
     * Decide what [price] does to [trade].
     *
     * `stop` and `target` are read from the journal columns the capture path fills
     * — never from `exit`, which is a fill and not a plan.
     */
    fun evaluate(trade: TradeEntity, price: Double): Verdict {
        if (!price.isFinite() || price <= 0.0) return Verdict.Unsettleable("no usable price")
        if (journalOutcome(trade) != "OPEN") return Verdict.Waiting
        // A multi-position entry is settled from every box, not from the first
        // box's levels in the columns.
        journalPositionBoxes(trade.positionBoxesJson).takeIf { it.isNotEmpty() }?.let { boxes ->
            return evaluateBoxes(boxes, price, price)
        }

        val entry = priceOf(trade.entry) ?: return Verdict.Unsettleable("entry is not a number")
        val stop = priceOf(trade.stop)
            ?: return Verdict.Unsettleable("no stop to measure the risk against")
        if (entry <= 0.0 || stop <= 0.0) return Verdict.Unsettleable("entry or stop is zero")
        if (stop == entry) return Verdict.Unsettleable("stop sits on the entry")

        // How far the entry may run before the idea is wrong.
        val reward = priceOf(trade.target)?.takeIf { it > 0.0 }
        val direction = trade.direction.trim().lowercase(Locale.ROOT)
        // A position tool knows its side; a typed row may not. The stop's position
        // relative to the entry is the reliable hint: a stop below the entry is a
        // long, above it a short. "Long"/"Short" wins when it is present.
        val isLong = when (direction) {
            "long", "buy" -> true
            "short", "sell" -> false
            else -> stop < entry
        }

        // A target drawn on the wrong side of the entry is not a plan — a short
        // with its target above the entry would "win" the moment the price moved
        // at all. Rather than trust the label, ignore such a target and settle on
        // the stop alone; the row is still corrected, just never into a phantom
        // profit.
        val usableReward = reward?.takeIf { if (isLong) it > entry else it < entry }

        val stopHit = if (isLong) price <= stop else price >= stop
        val targetHit = usableReward != null && (if (isLong) price >= usableReward else price <= usableReward)
        if (!stopHit && !targetHit) return Verdict.Waiting
        if (stopHit && targetHit) {
            // One price touched both. Nothing here can tell which came first, and
            // booking the win would be a guess — the same guess that made an
            // unfinished idea count as profit. Book the risk.
            return Verdict.Stopped(stop, percent(entry, stop, isLong))
        }
        return if (stopHit) Verdict.Stopped(stop, percent(entry, stop, isLong))
        else Verdict.Target(usableReward!!, percent(entry, usableReward, isLong))
    }

    /**
     * The settled row: `result`, `exit` and `pnl` filled in, everything else left
     * as the trader filed it.
     *
     * `exit` is the price that actually ended the trade — the level, not whatever
     * the quote happened to be. Recording the touched level keeps the row honest
     * when a tick overshoots, and it is the same number the trader would type.
     */
    fun settle(trade: TradeEntity, verdict: Verdict): TradeEntity? = when (verdict) {
        is Verdict.Stopped -> trade.copy(
            result = "LOSS",
            exit = format(verdict.price),
            pnl = formatPercent(verdict.percent),
        )
        is Verdict.Target -> trade.copy(
            result = "WIN",
            exit = format(verdict.price),
            pnl = formatPercent(verdict.percent),
        )
        // The boxes that closed keep their result; the entry itself is still open.
        is Verdict.Partial -> trade.copy(positionBoxesJson = verdict.boxesJson)
        // Every box closed: the row becomes the result the group earned. `exit`
        // stays as filed, because several boxes closed at different prices.
        is Verdict.Settled -> trade.copy(
            result = verdict.result,
            pnl = formatPercent(verdict.percent),
            positionBoxesJson = verdict.boxesJson,
        )
        else -> null
    }

    /**
     * Evaluates one revealed historical OHLC bar against an `OPEN` backtest [trade].
     *
     * Uses the journal's `1R = 1%` convention (matching `JournalCaptureService` and
     * `send-to-journal.js`): a stopped trade records `-1.00%` (`-1R`), and a target
     * hit records `+R%` (`|target - entry| / |entry - stop|`). When one OHLC bar
     * spans both levels, the conservative stop wins.
     */
    fun evaluateReplayBar(trade: TradeEntity, low: Double, high: Double): Verdict {
        if (!low.isFinite() || !high.isFinite() || high < low || low <= 0.0) {
            return Verdict.Unsettleable("no usable bar")
        }
        if (journalOutcome(trade) != "OPEN") return Verdict.Waiting
        journalPositionBoxes(trade.positionBoxesJson).takeIf { it.isNotEmpty() }?.let { boxes ->
            return evaluateBoxes(boxes, low, high)
        }

        val entry = priceOf(trade.entry) ?: return Verdict.Unsettleable("entry is not a number")
        val stop = priceOf(trade.stop)
            ?: return Verdict.Unsettleable("no stop to measure the risk against")
        if (entry <= 0.0 || stop <= 0.0) return Verdict.Unsettleable("entry or stop is zero")
        if (stop == entry) return Verdict.Unsettleable("stop sits on the entry")
        val risk = abs(entry - stop)
        if (risk <= 0.0) return Verdict.Unsettleable("risk is zero")

        val reward = priceOf(trade.target)?.takeIf { it > 0.0 }
        val direction = trade.direction.trim().lowercase(Locale.ROOT)
        val isLong = when (direction) {
            "long", "buy" -> true
            "short", "sell" -> false
            else -> stop < entry
        }
        val usableReward = reward?.takeIf { if (isLong) it > entry else it < entry }

        val stopHit = if (isLong) low <= stop else high >= stop
        val targetHit = usableReward != null && (if (isLong) high >= usableReward else low <= usableReward)
        if (!stopHit && !targetHit) return Verdict.Waiting
        if (stopHit && targetHit) {
            return Verdict.Stopped(stop, -1.0)
        }
        return if (stopHit) Verdict.Stopped(stop, -1.0)
        else Verdict.Target(usableReward!!, abs(usableReward - entry) / risk)
    }

    /**
     * What one step — a quote, or a revealed bar's `[low, high]` — does to every
     * box of a multi-position entry.
     *
     * Each box is a trade of its own, so each one is settled by its own levels:
     * a step that reaches both of them books the stop, exactly as a single-level
     * row does. A box that already closed keeps its result and is never read
     * again. The entry is decided only when every box is closed.
     */
    private fun evaluateBoxes(boxes: List<JournalPositionBox>, low: Double, high: Double): Verdict {
        if (boxes.any { !it.filled || !it.hasLevels }) {
            return Verdict.Unsettleable("a box was never filled, or carries no stop to measure")
        }
        var changed = false
        val next = boxes.map { box ->
            if (box.closed) box else {
                val stopHit = if (box.isLong) low <= box.stop else high >= box.stop
                val targetHit = box.targetUsable &&
                    (if (box.isLong) high >= box.target else low <= box.target)
                if (!stopHit && !targetHit) box else {
                    changed = true
                    val level = if (stopHit) box.stop else box.target
                    box.copy(
                        closed = true,
                        outcome = if (stopHit) JournalPositionBox.STOP else JournalPositionBox.TARGET,
                        rMultiple = box.rOf(level),
                        price = level,
                    )
                }
            }
        }
        if (!changed) return Verdict.Waiting
        val json = encodeJournalPositionBoxes(next)
        val realised = next.realisedR() ?: 0.0
        return if (next.all { it.closed }) {
            Verdict.Settled(
                result = when {
                    realised > 0.0 -> "WIN"
                    realised < 0.0 -> "LOSS"
                    else -> "BE"
                },
                percent = realised,
                boxesJson = json,
            )
        } else {
            Verdict.Partial(json, realised, next.count { it.closed }, next.size)
        }
    }

    /**
     * Settles any `OPEN` entries in the `backtest` journal for [providerSymbol]
     * against newly revealed replay [bars] in chronological order.
     */
    suspend fun settleBacktestBars(
        providerSymbol: String,
        bars: List<Candle>,
        openTrades: suspend () -> List<TradeEntity>,
        save: suspend (TradeEntity) -> TradeEntity,
    ): List<TradeEntity> {
        if (bars.isEmpty() || providerSymbol.isBlank()) return emptyList()
        val candidates = openTrades().filter { trade ->
            trade.journal.equals("backtest", ignoreCase = true) &&
                journalOutcome(trade) == "OPEN" &&
                matchesProviderSymbol(trade, providerSymbol)
        }
        if (candidates.isEmpty()) return emptyList()

        val settled = mutableListOf<TradeEntity>()
        for (trade in candidates) {
            // A multi-position entry can close one box on one bar and the next on
            // a later one, so the row is carried through the bars and written once
            // with everything they decided.
            var row = trade
            for (bar in bars) {
                val verdict = evaluateReplayBar(row, bar.low, bar.high)
                val next = settle(row, verdict) ?: continue
                row = next
                if (journalOutcome(row) != "OPEN") break
            }
            if (row === trade) continue
            val stored = runCatching { save(row) }.getOrNull() ?: continue
            if (journalOutcome(stored) != "OPEN") settled += stored
        }
        return settled
    }

    private fun matchesProviderSymbol(trade: TradeEntity, providerSymbol: String): Boolean {
        val sym = symbolFor(trade) ?: return false
        val mapped = DukascopyProtocol.providerSymbol(sym)
        if (mapped != null && mapped.equals(providerSymbol, ignoreCase = true)) return true
        return sym.substringAfter(':').equals(providerSymbol.substringAfter(':'), ignoreCase = true)
    }

    /** Signed percentage move from [entry] to [level], given the trade's side. */
    fun percent(entry: Double, level: Double, isLong: Boolean): Double {
        val move = (level - entry) / entry * 100.0
        return if (isLong) move else -move
    }

    /**
     * A journal price as a number.
     *
     * Goes through the app's shared [normalizeNumber] so Persian digits (`۴۰۵۰`)
     * and typed separators (`4,050`) settle the same row as `4050` — the same
     * tolerance the P&L parser already gives a hand-typed figure.
     */
    internal fun priceOf(raw: String): Double? =
        normalizeNumber(raw).trim().toDoubleOrNull()?.takeIf { it.isFinite() }

    /** A price as the journal stores one: plain, up to 5 decimals for FX pipettes, no trailing zeros. */
    internal fun format(value: Double): String =
        BigDecimal.valueOf(value).setScale(5, RoundingMode.HALF_UP).stripTrailingZeros()
            .toPlainString()

    internal fun formatPercent(value: Double): String =
        String.format(Locale.US, "%+.2f%%", value)

    /**
     * Which level a quote is closest to reaching, for the "how close" hint the
     * card can print. Returns null when the row has no plan to measure.
     */
    fun proximity(trade: TradeEntity, price: Double): Double? {
        val entry = trade.entry.toDoubleOrNull() ?: return null
        val target = trade.target.toDoubleOrNull() ?: return null
        val span = abs(target - entry)
        if (span <= 0.0) return null
        val travelled = abs(price - entry)
        return (travelled / span).coerceIn(0.0, 1.0)
    }
}
