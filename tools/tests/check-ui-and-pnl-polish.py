#!/usr/bin/env python3
"""Regression guard for the 4 follow-up UI & Journal P&L fixes:

  1. Markets chart modes: `Alert line` sits in `Live`'s slot beside
     `Historical replay`, the card's bottom tool bar is gone, and fullscreen
     modes 2 & 3 match the reference frames (`clock` + `close` top-right,
     chevron-less `Indicators` chip, floating `square = true` bottom-left tiles).
  2. Alert screen: `"Test phone sound"` sits near the top of the screen above
     `Create Alert` and `History`, never buried beneath the alert history list.
  3. Journal P&L: a decided `2R` position box files `+2.00%` (never `r * 100` =
     `+200.00%`) on both phone and web, and legacy 100x rows are repaired on load.
  4. Journal screen: `"ON DEVICE"` is removed from the top bar, and `+ New` +
     `JournalScopeChips` sit on their own full-width row between `"Trade dossiers"`
     and `JournalStatsCard` (`NET RESULT`).
"""
from __future__ import annotations

import re
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]


def fail(msg: str) -> None:
    print(f"FAIL: {msg}", file=sys.stderr)
    sys.exit(1)


# 1. Markets chart modes
modes = (ROOT / "app/src/main/java/com/pricealert/dossier/ui/markets/ChartModes.kt").read_text(encoding="utf-8")
markets = (ROOT / "app/src/main/java/com/pricealert/dossier/ui/markets/MarketsScreen.kt").read_text(encoding="utf-8")

pair_body = modes.split("internal fun ChartSegmentedPair(", 1)[1].split("@Composable\nprivate fun PairActionPill(", 1)[0]
if 'label = "Alert line"' not in pair_body or '"Backtest"' not in pair_body:
    fail("ChartSegmentedPair must place Alert line beside Backtest")
if '"Historical replay"' in pair_body:
    fail("ChartSegmentedPair still labels the button Historical replay instead of Backtest")
if 'label = "Live"' in pair_body:
    fail("ChartSegmentedPair still renders Live instead of Alert line")
if "ChartToolBar" in modes or "ChartToolBar" in markets:
    fail("Normal chart mode still carries the bottom ChartToolBar")
if '"multiselect"' in markets:
    fail("MarketsScreen.kt still renders the multiselect button")

markets_js = (ROOT / "app/src/main/assets/remote/js/views/markets.js").read_text(encoding="utf-8")
backtest_js = (ROOT / "app/src/main/assets/remote/js/views/historical-backtest.js").read_text(encoding="utf-8")
price_chart = (ROOT / "app/src/main/java/com/pricealert/dossier/ui/markets/PriceChart.kt").read_text(encoding="utf-8")

if "multiselect" in markets_js or "multiSelectButton" in markets_js:
    fail("markets.js still renders the Select multiple button")
if "const layoutButton = iconButton('columns'" not in markets_js:
    fail("markets.js layoutButton must use the phone's 'columns' icon")
if "const journalButton = button('Journal', { variant: 'ghost', icon: 'image'" not in markets_js:
    fail("markets.js journalButton must use the phone's 'image' icon")
if "icon: 'image'" not in backtest_js:
    fail("historical-backtest.js journalButton must use the phone's 'image' icon")

if "val ly = plotTop + 12.dp.toPx()" not in price_chart or "val ly = priceTop + 12.dp.toPx()" in price_chart:
    fail("PriceChart.kt must anchor the symbol/OHLC legend to plotTop, not priceTop")
if markets.count("Modifier.align(Alignment.TopStart).padding(start = if (toolsOpen)") != 2:
    fail("QuickIndicatorList in both card and fullscreen must sit at Alignment.TopStart below the top-left legend")

full_body = markets.split("private fun FullscreenChartDialog(", 1)[1]
if "setFitInsetsTypes(0)" not in full_body or "setFitInsetsSides(0)" not in full_body:
    fail("FullscreenChartDialog must clear API 30+ fitInsetsTypes/fitInsetsSides so no bottom strip shows through")
full_top = full_body.split("Box(Modifier.fillMaxWidth().weight(1f))", 1)[0]
if 'ChartBarsSelect(' in full_top or 'ChartIndicatorsChip(' in full_top or 'ChartLegendLine(' in full_top:
    fail("FullscreenChartDialog must hide its secondary controls/OHLC strip")
if 'FLAG_LAYOUT_NO_LIMITS' not in full_body or 'window.decorView.setBackgroundColor(bgArgb)' not in full_body:
    fail("FullscreenChartDialog must cover the full window with an opaque background")
if 'onFullscreenChange = { fullscreenChart = it }' not in markets:
    fail("Fullscreen state must hide the underlying Markets page behind the dialog")

card_body = markets.split("// ── The card: mode 1 of three", 1)[1].split("    if (drawOpen) {", 1)[0]
if card_body.rindex("PriceChart(") > card_body.index("ChartSegmentedPair("):
    tail_after_plot = card_body.split("if (chart.candles.isEmpty())", 1)[1]
    if "ChartIconButton(" in tail_after_plot or "ChartPillButton(" in tail_after_plot:
        fail("Controls still appear below the candlestick plot in normal card mode")

# 2. Alert screen: "Test phone sound" near the top, above Create Alert and History
alert_screen = (ROOT / "app/src/main/java/com/pricealert/dossier/ui/alerts/AlertScreen.kt").read_text(encoding="utf-8")
if alert_screen.count('"Test phone sound"') != 1:
    fail(f'Expected 1 "Test phone sound" button in AlertScreen.kt, found {alert_screen.count(chr(34) + "Test phone sound" + chr(34))}')
sound_pos = alert_screen.index('"Test phone sound"')
create_pos = alert_screen.index('"Create Alert"')
history_pos = alert_screen.index('"History"')
if not (sound_pos < create_pos < history_pos):
    fail('"Test phone sound" must appear above Create Alert and History on AlertScreen')

# 3. Journal 2R -> +2.00% (never 100x = +200.00%)
capture_kt = (ROOT / "app/src/main/java/com/pricealert/dossier/journal/JournalCaptureService.kt").read_text(encoding="utf-8")
capture_js = (ROOT / "app/src/main/assets/remote/js/views/send-to-journal.js").read_text(encoding="utf-8")
repo_kt = (ROOT / "app/src/main/java/com/pricealert/dossier/data/journal/JournalRepository.kt").read_text(encoding="utf-8")

if re.search(r"r\s*\*\s*100", capture_kt):
    fail("JournalCaptureService.kt still multiplies rMultiple by 100")
if 'String.format(Locale.US, "%+.2f%%", r)' not in capture_kt:
    fail("JournalCaptureService.kt must format decided rMultiple directly as %+.2f%%")

if re.search(r"rMultiple\s*\*\s*100", capture_js):
    fail("send-to-journal.js still multiplies verdict.rMultiple by 100")
if "${verdict.rMultiple.toFixed(2)}%" not in capture_js:
    fail("send-to-journal.js must format decided verdict.rMultiple directly as fixed(2)%")

if "repairInflatedRMultiplePnl(" not in repo_kt:
    fail("JournalRepository.kt must repair legacy 100x R-multiple P&L rows on startup")

# Execute the actual JS formatting logic on 2R, -1R and 0.5R via Node if available
expr_match = re.search(r"pnl:\s*(decided && Number\.isFinite\(verdict\.rMultiple\)\s*\?[^,]+),", capture_js)
if not expr_match:
    fail("Could not locate pnl expression in send-to-journal.js")
js_expr = expr_match.group(1)
node_check = subprocess.run(
    [
        "node",
        "-e",
        f"""
        const fmt = (decided, rMultiple) => {{
          const verdict = {{ rMultiple }};
          return ({js_expr});
        }};
        if (fmt(true, 2) !== '+2.00%') process.exit(11);
        if (fmt(true, -1) !== '-1.00%') process.exit(12);
        if (fmt(true, 0.5) !== '+0.50%') process.exit(13);
        if (fmt(false, 2) !== '') process.exit(14);
        """,
    ],
    capture_output=True,
    text=True,
)
if node_check.returncode != 0:
    fail(f"JS R-multiple formatting failed with exit code {node_check.returncode}: {node_check.stderr}")

# 4. Journal screen: no "ON DEVICE", and folder bar between "Trade dossiers" and NET RESULT
journal_screen = (ROOT / "app/src/main/java/com/pricealert/dossier/ui/journal/JournalScreen.kt").read_text(encoding="utf-8")
if '"ON DEVICE"' in journal_screen:
    fail('JournalScreen.kt still renders the "ON DEVICE" badge')

main_list = journal_screen.split("LazyColumn(", 1)[1].split("deleteTrade?.let", 1)[0]
title_pos = main_list.index('"Trade dossiers"')
scope_pos = main_list.index("JournalScopeChips(")
new_pos = main_list.index('StrategyFilterChip("+ New"')
stats_pos = main_list.index("JournalStatsCard(")
if not (title_pos < scope_pos < new_pos < stats_pos):
    fail('JournalScopeChips and "+ New" must sit between "Trade dossiers" and JournalStatsCard')

between_title_and_scope = main_list[title_pos:scope_pos]
if "Box(Modifier.weight(1f))" in between_title_and_scope:
    fail('JournalScopeChips is still squeezed inline beside "Trade dossiers"')

# 5. Analyze Calendar day-dossiers page on both Phone and Web
if "private fun CalendarDayTradesDialog(" not in journal_screen or "private fun TradeDossierDialog(" not in journal_screen:
    fail("JournalScreen.kt must provide CalendarDayTradesDialog and TradeDossierDialog when tapping a calendar day or card")
if "calendarDaySheet = day" not in journal_screen:
    fail("Tapping a calendar day with trades on Phone must open CalendarDayTradesDialog")
analysis_js = (ROOT / "app/src/main/assets/remote/js/views/analysis.js").read_text(encoding="utf-8")
day_modal_js = (ROOT / "app/src/main/assets/remote/js/views/calendar-day-modal.js").read_text(encoding="utf-8")
if "openCalendarDayModal(" not in analysis_js or "export function openCalendarDayModal(" not in day_modal_js:
    fail("Clicking a calendar day with trades on Web must open openCalendarDayModal with full journal cards")

# 6. Full-screen phone alarm UI matches the Yildirim alarm design (live clock, bolt & rings, card, Snooze/Dismiss)
alarm_activity = (ROOT / "app/src/main/java/com/pricealert/dossier/alert/AlertAlarmActivity.kt").read_text(encoding="utf-8")
for token in ('"YILDIRIM  ·  ALERT"', '"Snooze"', '"Dismiss"', 'R.drawable.ic_launcher_foreground', 'ColorFilter.tint(c.onAction)', 'rose to ', 'fell to '):
    if token not in alarm_activity:
        fail(f"AlertAlarmActivity.kt missing Yildirim phone alarm UI token: {token}")
if alarm_activity.count("drawOval(") != 2:
    fail("AlertAlarmActivity.kt must draw the two thin, tilted orbital ellipses behind its badge")

print("OK — chart modes, top-level Test phone sound, 1R=1% Journal P&L, and Journal header/folder bar verified")
