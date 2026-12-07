#!/usr/bin/env python3
"""The phone's Analysis hero must be the web's equity hero, not a picture of it.

The web (`bento/journal-equity.js` + `views/analysis.js`) draws one point per
day and lets the trader select a date to read every trade from it. The phone
used to paint a static sparkline, so the trades behind the numbers could not be
reached. This guard keeps the port honest:

  1. the Kotlin model derives the same daily closes as `equityModel`, oldest
     first, while retaining each trade's running total, dossier rank and outcome;
  2. the hero carries the three summary rows ("N wins / N losses / N no result")
     the web prints under the net result;
  3. the curve is tappable and the selected date prints every trade in a scrollable
     day panel with outcome, pair, rank, direction and realised percentage;
  4. a row of that panel opens the dossier the journal list opens;
  5. the Bento trade editor has exactly one scroll owner, so opening a trade
     cannot leave the sheet unable to scroll;
  6. the Classic analysis screen builds the same daily nodes from the same model,
     shows that day's full trade list, and opens the Classic dossier from a row
     while staying in Classic ink.

Usage: python3 tools/tests/check-native-analysis-equity.py
"""
from __future__ import annotations

import re
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / "app/src/main/java/com/pricealert/dossier"
ASSETS = ROOT / "app/src/main/assets/remote/js"

read = lambda path: (ROOT / path).read_text(encoding="utf-8")

hero = read("app/src/main/java/com/pricealert/dossier/ui/bento/BentoAnalysisEquity.kt")
tools = read("app/src/main/java/com/pricealert/dossier/ui/bento/BentoToolScreens.kt")
journal = read("app/src/main/java/com/pricealert/dossier/ui/journal/JournalScreen.kt")
bento_journal = read("app/src/main/java/com/pricealert/dossier/ui/bento/BentoJournalScreen.kt")
models = read("app/src/main/java/com/pricealert/dossier/ui/journal/JournalModels.kt")
web_model = read("app/src/main/assets/remote/js/bento/journal-equity.js")
web_view = read("app/src/main/assets/remote/js/bento/views/analysis.js")

# ------------------------------------------------------------- the data model
for token in ("data class BentoEquityPoint(", "data class BentoEquityModel(", "fun bentoEquityModel("):
    assert token in hero, token
# Same ordering as the browser: date, then createdAt, then id.
assert "compareBy<TradeEntity> { journalTradeDate(it) }" in hero
assert ".thenBy { it.createdAt }" in hero and ".thenBy { it.id }" in hero
# Same sources of truth, never a second P&L parser or outcome reader.
assert "journalOutcome(trade)" in hero and "journalPnl(trade.pnl)" in hero
assert "DECIDED_OUTCOMES" in hero
assert "journalRanks(all)" in hero and "rank = ranks[trade.id]" in hero
assert "cumulative = total" in hero
assert "val dailyPoints = days.map" in hero and "cumulative = entries.last().cumulative" in hero
assert "tradeCount = entries.size" in hero and "tradeCount = ordered.size" in hero
# The web's equityModel computes exactly these trade totals and day closes; the Kotlin one must too.
assert "noResult = ordered.size - wins - losses" in hero
assert "if (value > 0) won += value else lost += value" in hero
for field in ("points", "days", "tradeCount", "total", "won", "lost", "wins", "losses", "noResult"):
    assert re.search(rf"\b{field}\b", hero), field
for field in ("points", "days,", "tradeCount", "total", "won", "lost", "wins", "losses", "noResult"):
    assert field in web_model, f"the web model no longer carries {field}"

# ------------------------------------------------------------ the hero itself
assert "fun BentoEquityHero(" in hero
for row in ('"win"', '"wins"', '"loss"', '"losses"', 'no result'):
    assert row in hero, row
assert '"${model.tradeCount}' in hero, "the summary count remains trade-based"
assert "Net result" in tools, "the hero keeps the web's net-result label"
assert "BentoEquityHero(" in tools, "the analysis overview must use the interactive hero"
assert "BentoRealisedCurve(" not in tools, "the static sparkline is replaced by the selectable curve"
assert "bentoEquityModel(trades, allTrades)" in tools
# Ranks are numbered from every trade, so a filtered view still prints #07.
assert "bentoEquityModel(trades, allTrades)" in tools and "allTrades" in tools
assert "equityPick = index" in tools, "selecting a day no longer opens an arbitrary trade"

# ------------------------------------------------------- the selectable point
assert "detectTapGestures" in hero, "the curve must accept a tap"
assert "pointerInput(points)" in hero
assert "nearestPointIndex(" in hero and "if (index >= 0) onSelect(index)" in hero
assert "onOpenTrade: (BentoEquityTrade) -> Unit" in hero
assert "Select a day for trade details" in hero
# The day panel prints all the trade rows and keeps them reachable by scrolling.
for token in ('point.date', 'point.trade.pair', 'journalRankLabel(point.rank)',
              'point.trade.direction', 'bentoPercent(point.value)', '"WIN"', '"LOSS"'):
    assert token in hero, token
assert '"Scroll to see all trades"' in hero
assert ".heightIn(max = 260.dp).verticalScroll(rememberScrollState())" in hero
assert "+${day.size - shown.size} more" not in hero
assert '"Day ${bentoPercent(model.dayTotal(point))}"' in hero
assert '"Total ${bentoPercent(point.cumulative)}"' in hero
assert '.clickable(onClick = onOpen)' in hero, "a trade row opens the dossier"
# Markers color the daily net: squares for down days, circles for the rest.
assert "if (point.lost) {" in hero and "drawRect(" in hero and "drawCircle(" in hero
assert "kind === 'loss'" in web_model

# --------------------------------------------------- opening the dossier itself
assert "JournalBentoDossier(" in tools, "a selected point opens the same dossier the journal list does"
assert "import com.pricealert.dossier.ui.journal.JournalBentoDossier" in tools
assert "equity.days.values.asSequence().flatten().firstOrNull { it.trade.id == trade.id }?.rank" in tools
assert "onEdit = {" in tools and "viewModel.requestEdit(trade.id)" in tools
assert "DossierConfirmDialog(" in tools and "viewModel.deleteTrade(trade)" in tools
assert "ImageLightbox(" in tools and "JournalShareDialog(" in tools

# ------------------------------------------- one scroll owner in the trade sheet
assert "BentoSheet(" in bento_journal, "the trade editor's sheet owns the scroll"
assert "scrollable = false" in bento_journal
assert "showHeader = false" in bento_journal
assert "scrollable: Boolean = true" in journal
# The form scrolls only when its host does not; two nested scrollers is the bug.
assert "(if (scrollable) Modifier.fillMaxWidth().heightIn(max = 720.dp).verticalScroll(rememberScrollState())" in journal
assert "includeBentoFields = true," in journal
# And the editor still saves through the shared ViewModel path.
assert "onSave = { trade -> viewModel.saveTrade(trade); dismissEditor() }" in bento_journal

# ------------------------------- the Classic analysis hero is the same object
# Classic uses the same one-node-per-day model and keeps every trade reachable
# in its scrollable day panel, while retaining Classic ink.
assert "bentoEquityModel(filteredTrades, trades)" in journal, \
    "Classic's overview reuses the one model, never a second implementation"
assert "equity: BentoEquityModel," in journal and "onSelect: (Int) -> Unit" in journal
assert "fun ClassicEquityNodes(" in journal
assert "ClassicEquityNodes(equity, selectedIndex, onSelect)" in journal
assert "detectTapGestures" in journal
assert "classicNearestNode(points.size, offset.x, size.width.toFloat())" in journal
assert "if (index >= 0) onSelect(index)" in journal
classic_chart = journal.split("private fun ClassicEquityNodes(")[1].split("\nprivate fun classicNearestNode(")[0]
# Same daily net marker language as web and Bento: squares for down days, circles otherwise.
assert "if (point.lost) {" in classic_chart and "drawRect(color" in classic_chart and "drawCircle(color" in classic_chart
assert "BentoTheme" not in classic_chart and "SpaceGrotesk" not in classic_chart, \
    "the Classic hero is drawn with the Classic palette"
assert "palette.featureUp" in classic_chart and "palette.featureDown" in classic_chart
assert "drawLine(palette.onFeature.copy(alpha = .2f)" in classic_chart, "the zero line stays"
assert "drawCircle(color.copy(alpha = .22f), radius = 11.dp.toPx()" in classic_chart, \
    "the picked node keeps its halo"
# The day panel lists every trade in a scrollable region and opens the Classic dossier dialog.
assert "fun ClassicEquityDayPanel(" in journal
day_panel = journal.split("private fun ClassicEquityDayPanel(")[1].split("\n@Composable\nprivate fun StrategyAnalysis(")[0]
for token in ('entry.trade.pair', 'journalRankLabel(entry.rank)', 'entry.trade.direction',
              'bentoPercent(entry.value)', '"WIN"', '"LOSS"', 'SCROLL TO SEE ALL TRADES',
              '.heightIn(max = 260.dp).verticalScroll(rememberScrollState())',
              '"DAY ${bentoPercent(model.dayTotal(point))}"', '.clickable { onOpenTrade(entry.trade) }'):
    assert token in day_panel, token
assert '+${day.size - shown.size} MORE' not in day_panel
assert "onOpenTrade = { detailTradeId = it.id }" in journal, \
    "a row opens the dossier the Classic journal list opens"
assert "TradeDossierDialog(" in journal
# Nodes follow the analysis filters; ranks stay numbered from every record.
assert "remember(filteredTrades, trades) { bentoEquityModel(filteredTrades, trades) }" in journal
assert "EquityCurve(stats.equity, inverted = true)" not in journal, \
    "the bare sparkline is gone from the Classic hero"

print("OK — Bento and Classic share daily equity points, scrollable full trade lists, and dossier actions")
