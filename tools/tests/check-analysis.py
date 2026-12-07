#!/usr/bin/env python3
"""Source guards for the performance analysis page.

The page prints numbers it did not compute, so the mistakes worth catching are
about where those numbers come from and whether the page can even be reached:

  1. a second calculator in the browser (the old `analysis.js` re-deriving the
     statistics from trades), which is how a dashboard and a phone drift apart;
  2. a figure on the page with no field behind it — average R, max drawdown,
     long/short PnL or the session buckets missing from `analyzeJournal`;
  3. a bucket without its own gross legs, so the strategy table cannot print a
     profit factor per strategy;
  4. a session panel whose attribution is not the one the phone actually uses;
  5. a feature that is registered but has no view module, or a route without the
     `days` filter the range chips send.

Usage: python3 tools/tests/check-analysis.py
"""
from __future__ import annotations

import re
from pathlib import Path

root = Path(__file__).resolve().parents[2]
src = root / "app/src/main/java/com/pricealert/dossier"
assets = root / "app/src/main/assets/remote"

models = (src / "ui/journal/JournalModels.kt").read_text(encoding="utf-8")
remote_json = (src / "remote/RemoteJson.kt").read_text(encoding="utf-8")
routes = (src / "remote/FeatureRoutes.kt").read_text(encoding="utf-8")
features = (src / "remote/RemoteFeatures.kt").read_text(encoding="utf-8")
sessions = (src / "data/sessions/MarketSessions.kt").read_text(encoding="utf-8")
view = (assets / "js/views/analysis.js").read_text(encoding="utf-8")
app_js = (assets / "js/app.js").read_text(encoding="utf-8")
journal_js = (assets / "js/views/journal.js").read_text(encoding="utf-8")
stylesheet = (assets / "styles/dossier.css").read_text(encoding="utf-8")
bento_stylesheet = (assets / "styles/bento.css").read_text(encoding="utf-8")

# 1. One calculator: the browser formats and draws, the phone computes.
assert not (assets / "js/analysis.js").exists(), (
    "the second calculator is back; the page must read /api/journal/stats"
)
assert "createAnalysis" not in journal_js and "createAnalysis" not in app_js
assert "api.get(`/api/journal/stats" in view, "the view asks the phone for its numbers"
# Picking the biggest day out of a list the phone sent is a display choice; a rate,
# an average or a factor is not, and those stay in Kotlin.
for forbidden in ("grossProfit / grossLoss", "wins * 100 /", "averageWin /", "/ pnlTrades", "metrics("):
    assert forbidden not in view, f"the browser is computing with '{forbidden}'"
# It may name the function it reads from; it must not call a copy of it.
assert not re.search(r"function\s+analyzeJournal", view), "a second analyzeJournal"

# 2. Every figure on the page has a field behind it.
for field in ("maxDrawdown", "avgR", "rTrades", "longPnl", "shortPnl", "sessionBuckets"):
    assert re.search(rf"val {field}: ", models), f"JournalStats has no {field}"
    assert f'"{field}"' in remote_json or f'num("{field}"' in remote_json or f'put("{field}"' in remote_json, (
        f"{field} is not serialised for the dashboard"
    )
assert "avgR" in view and "maxDrawdown" in view, "the page must print what it asks for"
# Chart-created trade rows may store risk as a reward:risk ratio. Average R must
# derive the realized multiple from entry/stop/exit prices before falling back to
# manually recorded risk and P&L.
assert "val priceRisk = if (entry != null && stop != null) kotlin.math.abs(entry - stop) else null" in models
assert "val reward = if (trade.direction.equals(\"Short\", ignoreCase = true)) entry - exit else exit - entry" in models
assert "reward / priceRisk" in models
assert "val risk = journalPnl(trade.risk)" in models and "pnl / risk" in models

# 3. Buckets carry their own gross legs, which is how the table prints a PF.
assert "grossProfit: Double = 0.0" in models and "grossLoss: Double = 0.0" in models
assert "grossProfit = values.filter { it > 0.0 }.sum()" in models
assert "grossLoss = -values.filter { it < 0.0 }.sum()" in models
assert 'num("profitFactor", bucket.profitFactor)' in remote_json
assert 'put("winRate", bucket.winRate' in remote_json

# 4. Sessions come from the floors the phone knows, not from a copy of the hours.
assert "fun openAt(" in sessions, "MarketSessions must answer which floor is open"
assert "MarketSessions.openAt(" in models, "analyzeJournal attributes trades through it"
assert "Sydney" not in models, "no session hours may be duplicated in the journal model"
assert "sessions read from the time" in view.lower(), "the page says how sessions are attributed"

# 5. Reachable, with the range the chips send.
assert 'id = "analysis"' in features and '"/api/journal/stats"' in features
assert "analysis: () => import('./views/analysis.js')" in app_js
assert "analysis: 'activity'" in app_js, "the sidebar needs an icon for the new page"
assert 'call.query("days")' in routes, "the stats route must answer ?days="
assert "journalTradeDate(trade) >= since" in routes, "the range filters by the trade's own date"
assert 'put("days"' in routes
assert 'journalMatchesSearch(trade, search)' in routes, "web analysis must use the phone's search grammar"
assert '.put("tradeIds", JSONArray(trades.map { it.id }))' in routes, "day sheets need the phone-filtered trade IDs"
for chip in ("7D", "30D", "90D"):
    assert f"'{chip}'" in view, f"the {chip} range chip is missing"
assert "@media (min-width: 1440px)" in stylesheet, "the six-figure strip needs room before it is used"

# 6. The Classic hero wears the shared model: one node per date, a tap opens
#    that day's trades. Bento and Classic stay in sync without another calculator.
assert "from '../bento/journal-equity.js'" in view, "the Classic curve reuses the one model"
assert "equityModel(matchingTrades(), trades)" in view
assert "analysis-curve__node" in view and "openDayDossiers(point.date)" in view, \
    "a daily node must open that day's dossier cards"
assert "point.tradeCount" in view and "model.tradeCount" in view, \
    "the page distinguishes daily nodes from the number of trades"
assert "tap a day node" in view, "the page says what a node does"
for token in ("is-loss", "is-none", "is-active"):
    assert f"analysis-curve__node.{token}" in stylesheet or f".analysis-curve__node.{token}" in stylesheet, \
        f"the stylesheet misses the {token} node mark"
assert "analysis-curve__plot" in view and "analysis-curve__plot" in stylesheet
assert "points.map((point) => point.cumulative)" in view, "the curve is built from daily closes"
tooltip_style = re.search(r"\.b-equity__tooltip\s*\{([^}]*)\}", bento_stylesheet)
assert tooltip_style and "overflow-y: auto" in tooltip_style.group(1), \
    "every Bento day tooltip must scroll instead of truncating its trade list"
assert "overscroll-behavior: contain" in tooltip_style.group(1)
assert ".b-equity__scroll-note" in bento_stylesheet, "the mobile tooltip hints that the full day list scrolls"

print("OK — analysis is one page fed by analyzeJournal (R, drawdown, sessions, gross legs), routed with its own range filter; the Classic hero wears the shared nodes")
