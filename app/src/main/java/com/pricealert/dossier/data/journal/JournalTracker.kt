package com.pricealert.dossier.data.journal

import android.util.Log
import com.pricealert.dossier.data.PriceQuote
import com.pricealert.dossier.data.db.TradeEntity
import com.pricealert.dossier.ui.journal.journalOutcome
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Turns live quotes into settled journal entries.
 *
 * The journal is a record of what happened, so this is deliberately narrow: it
 * only ever moves a row from `OPEN` to `WIN` or `LOSS`, and only when a price
 * actually reaches the stop or the target that was filed with it. A row the
 * trader has already decided is never touched, and a row with no stop is never
 * guessed at (see [JournalResolver.evaluate]). A multi-position entry is the one
 * row it may write while it is still `OPEN`: every box that closes is recorded,
 * so a stop is not lost while a sibling is still running.
 *
 * It is a pure decision function plus a sink, so the whole rule set is testable
 * without an Android device.
 */
class JournalTracker(
    /** Current rows; the app passes the repository's flow. */
    private val openTrades: suspend () -> List<TradeEntity>,
    /** Persists a settled row; the app passes `JournalRepository::saveTrade`. */
    private val save: suspend (TradeEntity) -> TradeEntity,
    /** Called after a row is settled, so the trader hears about it. */
    private val onSettled: suspend (TradeEntity) -> Unit = {},
) {
    private val lock = Mutex()

    private fun isLiveEntry(trade: TradeEntity): Boolean =
        !trade.journal.equals("backtest", ignoreCase = true)

    /**
     * True while an entry still waits for its stop or target.
     *
     * The foreground monitor uses this to decide whether it may shut down: an
     * open journal entry needs the same live feed an armed alert does.
     */
    suspend fun hasOpenEntries(): Boolean =
        openTrades().any { isLiveEntry(it) && journalOutcome(it) == "OPEN" && JournalResolver.symbolFor(it) != null }

    /** Symbols that currently have at least one open row — the only quotes worth reading. */
    suspend fun watchedSymbols(): Set<String> =
        openTrades().filter { isLiveEntry(it) && journalOutcome(it) == "OPEN" }
            .mapNotNull { JournalResolver.symbolFor(it) }
            .toSet()

    /**
     * Apply one quote to every open row on its symbol.
     *
     * Returns the rows that settled, so a caller can report what changed. The
     * lock is held across the read-modify-write: a burst of ticks on one symbol
     * would otherwise settle the same row twice and write two different exits.
     */
    suspend fun onQuote(quote: PriceQuote): List<TradeEntity> = lock.withLock {
        val rows = openTrades().filter { trade ->
            isLiveEntry(trade) && journalOutcome(trade) == "OPEN" && JournalResolver.symbolFor(trade) == quote.symbol
        }
        if (rows.isEmpty()) return@withLock emptyList()

        val settled = mutableListOf<TradeEntity>()
        for (trade in rows) {
            val verdict = JournalResolver.evaluate(trade, quote.price)
            if (verdict is JournalResolver.Verdict.Unsettleable) {
                Log.w("Yildirim", "journal ${trade.id} (${trade.pair}) left open: ${verdict.reason}")
                continue
            }
            val next = JournalResolver.settle(trade, verdict) ?: continue
            runCatching { save(next) }
                .onSuccess { stored ->
                    // A multi-position entry is written as each box closes, so a
                    // stop is not lost while a sibling is still running; only a
                    // row the whole group decided is announced as settled.
                    if (journalOutcome(stored) != "OPEN") {
                        settled += stored
                        runCatching { onSettled(stored) }
                            .onFailure { Log.w("Yildirim", "journal ${stored.id} settled but could not be announced", it) }
                    }
                }
                .onFailure { Log.w("Yildirim", "journal ${trade.id} could not be settled", it) }
        }
        settled
    }

    /** Every quote in [flow] is offered in turn; a failure never stops the stream. */
    suspend fun watch(flow: Flow<PriceQuote>) {
        flow.collect { quote -> runCatching { onQuote(quote) } }
    }
}
