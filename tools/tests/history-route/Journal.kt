package com.pricealert.dossier.data.journal

import com.pricealert.dossier.data.local.Candle

class Trade
class JournalRepository {
    suspend fun tradesOnce(): List<Trade> = emptyList()
    suspend fun saveTrade(trade: Trade): Trade = trade
}
object JournalResolver {
    val batches = mutableListOf<List<Candle>>()
    suspend fun settleBacktestBars(
        providerSymbol: String,
        bars: List<Candle>,
        openTrades: suspend () -> List<Trade>,
        save: suspend (Trade) -> Trade,
    ): List<Trade> {
        batches.add(bars.toList())
        return emptyList()
    }
}
