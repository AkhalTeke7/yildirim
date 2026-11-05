package com.pricealert.dossier.data.journal

import com.pricealert.dossier.data.db.TradeEntity

val DEFAULT_JOURNAL_STRATEGIES = listOf("BOS retest 15m", "Breakout", "Range", "Liquidity sweep")

class JournalStrategyEntity(val name: String)

class JournalRepository {
    var saved: TradeEntity? = null
    var offers: List<String> = emptyList()
    suspend fun strategiesOnce(): List<JournalStrategyEntity> = offers.map { JournalStrategyEntity(it) }
    suspend fun saveTrade(trade: TradeEntity): TradeEntity { saved = trade; return trade.copy(id = 7) }
}
