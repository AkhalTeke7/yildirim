package com.pricealert.dossier.ui.journal

import com.pricealert.dossier.data.db.TradeEntity
import com.pricealert.dossier.ui.bento.checkEditorWiring
import com.pricealert.dossier.ui.components.bentoGlyphForMaterialName

object JournalTest {
    @JvmStatic
    fun main(args: Array<String>) {
        val all = JournalFilters(journal = "")
        val rows = listOf(
            TradeEntity(id = 1, pair = "Gold / USD", journal = "live", journalDate = "2026-11-09",
                result = "WIN", pnl = "+1%", strategy = "BOS retest, Breakout", tags = "breakout", note = "London open"),
            TradeEntity(id = 2, pair = "EUR / USD", journal = "backtest", journalDate = "2026-11-12",
                result = "OPEN", strategy = "Range", tags = "live, replay", note = "Wait for news"),
            TradeEntity(id = 3, pair = "Gold / USD", journal = "backtest", journalDate = "2026-11-10",
                direction = "Short", result = "ANALYSIS", strategy = "legacy",
                strategiesJson = "[\"Range\",\"Breakout\"]", tags = "breakout", note = "New York review"),
            TradeEntity(id = 4, pair = "Custom / USD", journal = "scalp", journalDate = "2026-11-10",
                createdAt = 25, result = "BREAKEVEN", pnl = "0", strategy = "Trend", note = "calm"),
        )
        fun ids(filters: JournalFilters) = filterJournalTrades(rows, filters).map { it.id }
        fun expect(want: List<Long>, filters: JournalFilters, message: String) {
            val actual = ids(filters)
            check(actual == want) { "$message: got $actual, expected $want" }
        }
        expect(listOf(2, 4, 3, 1), all, "all folders sorted by journal date then creation")
        expect(listOf(1), all.copy(journal = "live"), "folder must match the stored journal, not a tag")
        expect(listOf(2, 3), all.copy(journal = "backtest"), "backtest folder")
        expect(listOf(4), all.copy(pair = "Custom / USD"), "custom pair")
        expect(listOf(3), all.copy(outcome = "analysis"), "normalised outcome")
        expect(listOf(4), all.copy(outcome = "BE"), "breakeven alias")
        expect(listOf(3, 1), all.copy(strategy = "Breakout"), "strategy JSON and comma fallback")
        expect(listOf(3), all.copy(journal = "backtest", pair = "Gold / USD", strategy = "Range", outcome = "ANALYSIS"), "combined filters")
        expect(listOf(3, 1), all.copy(search = "tag:breakout -news"), "fielded search and negation")
        expect(listOf(3), all.copy(search = "\"New York\" dir:short"), "quoted phrase and direction")
        expect(listOf(2), all.copy(search = "date:2026-11-12"), "date search")
        expect(emptyList(), all.copy(pair = "not a pair"), "no matches")
        val ranks = journalRanks(rows)
        check(ranks[2] == 1 && ranks[4] == 2 && ranks[3] == 3 && ranks[1] == 4)
        check(journalRankLabel(ranks[3]) == "#03")
        check(journalRankLabel(ranks[filterJournalTrades(rows, all.copy(journal = "live")).single().id]) == "#04") {
            "filtering must never renumber a dossier"
        }
        check(journalDirection("Analysis") == "Analysis")
        check(journalDirection("sell") == "Short" && journalDirection("buy") == "Long")
        check(journalDirection(null, "Analysis") == "Analysis")
        check(journalDirection(null, "legacy direction") == "legacy direction")
        check(journalDirection("unexpected", "legacy direction") == "legacy direction")
        check(journalDirection(null) == "Long")
        val stableSlots = stableJournalImageSlots(listOf(
            JournalImageRef("primary", slot = 0), null, JournalImageRef("third", slot = 2),
            JournalImageRef("legacy overflow"), JournalImageRef("colliding overflow", slot = 0),
            JournalImageRef("explicit overflow", slot = 7),
        ))
        check(stableSlots.map { it?.slot } == listOf(0, null, 2, 3, 4, 7))
        check(stableSlots.drop(3).all { image -> image?.slot?.let { it >= 3 } == true })

        val expected = mapOf(
            "Filled.ContentCopy" to "copy", "Filled.TrendingUp" to "trend",
            "Filled.TrendingDown" to "trendDown", "Filled.KeyboardArrowLeft" to "chevronLeft",
            "Filled.KeyboardArrowRight" to "chevronRight", "Filled.Fullscreen" to "fullscreen",
            "Filled.Visibility" to "eye", "Filled.IosShare" to "share",
            "Filled.Edit" to "pencil", "Filled.Delete" to "trash", "Filled.Search" to "search",
            "Outlined.ExpandMore" to "chevronDown", "Add" to "plus",
        )
        expected.forEach { (material, glyph) ->
            check(bentoGlyphForMaterialName(material) == glyph) { "$material must draw $glyph" }
        }
        check(bentoGlyphForMaterialName("Filled.Unknown") == null) { "unknown icons should keep their original vector" }
        val openCard = tradeCardText(TradeEntity(result = "OPEN", pnl = "+100%", entry = "1", target = "2"))
        check(openCard.result == "OPEN" && openCard.pnlText == "—" && !openCard.hasPnl)
        check(openCard.meta.contains("TARGET" to "2")) { "an open plan shows its target, not an exit" }
        val analysisCard = tradeCardText(TradeEntity(result = "ANALYSIS", pnl = "+20%"))
        check(analysisCard.result == "ANALYSIS" && analysisCard.pnlText == "—")
        check(tradeCardText(TradeEntity(result = "WIN", pnl = "2.5%")).pnlText == "+2.50 %")
        check(tradeCardText(TradeEntity(result = "WIN", pnl = "1:2")).pnlText == "—")
        checkCardColors()
        checkEditorWiring()
        println("OK — journal filters, editor delegation, share values, icon mappings and card contrast helpers")
    }
}
