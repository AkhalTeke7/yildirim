#!/usr/bin/env python3
"""Guard split-pane parity: provider-safe legends, equal interactions, and rail layout.

The user's split-view screenshot listed six defects; each one is pinned here on
the source that fixes it:

  1. replay is slow          one shared aggregation per tick + coalesced paints
                             (web) and a per-tape memo inside `candlesAt` (flows)
  2. crosshair not mirrored  the mirror gates on the bare code, not the exact
                             symbol string — provider prefixes must not blind it
  3. drawing dead on panes   strokes mirror across prefixes, and a pane born
                             while a tool is armed inherits that tool
  4. foreign broker on panes the canvas legend paints the bare instrument while
                             the provider-qualified symbol remains the identity
  5. indicators on one pane  every pane carries its own button, opening the
                             dialog scoped to that pane alone
  6. toolbar placement       the full drawing rail sits beside the pane grid in
                             the chart body, in both web skins

Run: python3 tools/tests/check-split-pane-parity.py
"""
from __future__ import annotations

import sys
from pathlib import Path
import re

ROOT = Path(__file__).resolve().parents[2]
WEB = ROOT / "app/src/main/assets/remote"

markets = (WEB / "js/views/markets.js").read_text(encoding="utf-8")
chart = (WEB / "js/chart.js").read_text(encoding="utf-8")
flows = (WEB / "js/bento/flows.js").read_text(encoding="utf-8")
css = (WEB / "styles/dossier.css").read_text(encoding="utf-8")

problems: list[str] = []


def check(needle: str, source: str, label: str) -> None:
    if needle not in source:
        problems.append(f"{label}: missing {needle!r}")


# 1. Replay speed -----------------------------------------------------------
check("const tapeMemo = new Map();", flows, "flows memoises candlesAt per revealed tape")
check("tapeMemo.set(memoKey, merged);", flows, "flows stores the merged window")
check("let replayPaintInFlight = false;", markets, "pane repaints coalesce")
check("async function paintReplayPanes()", markets, "one worker paints all panes")
check("await Promise.all(targets.map(async ([index, entry]) => {", markets, "panes repaint together, not one after another")
check("const sharedWindow = async (minutes) => {", markets, "one aggregation shared per timeframe")
check("window.requestAnimationFrame(() => { if (replaying) paintReplayPanes(); });", markets,
      "a queued repaint collapses into a single follow-up")

# 2. Crosshair mirrors ------------------------------------------------------
check("const code = bareCode(symbol);", markets, "mirrorHover compares bare codes")
check("bareCode(snapshot.symbol) === code) chart.setCrosshairMirror?.(point);", markets,
      "the shared chart answers a pane's hover")
check("bareCode(entry.snapshot?.symbol) === code) entry.chart.setCrosshairMirror?.(point);", markets,
      "every pane answers the shared chart's hover")

# 3. Real-time drawing on panes ---------------------------------------------
check("if (source !== chart && code && bareCode(snapshot.symbol) === code) {", markets,
      "committed strokes mirror across provider prefixes")
check("if (entry.chart === source || !code || bareCode(entry.snapshot?.symbol) !== code) continue;", markets,
      "live strokes mirror across provider prefixes")
check("const armedTool = chart?.getTool ? chart.getTool() : 'none';", markets,
      "a pane created mid-tool inherits the armed tool")
check("if (armedTool && armedTool !== 'none') paneChart.setTool(armedTool);", markets,
      "…and arms it before the first stroke")
check("for (const e of paneCharts.values()) e.chart.setTool(id);", markets,
      "the tool fan-out still reaches every existing pane")
check("const drawingPaneChart = () => (focusedPane > 0 ? (paneCharts.get(focusedPane)?.chart || chart) : chart);", markets,
      "undo/redo/clear and the style pickers serve the focused pane")
# The initial sheet load follows the same bare-code identity as live mirroring.
check("function applySymbolDrawings(symbol, list)", markets,
      "initial drawing hydration fans out to panes")
check("if (bareCode(snapshot.symbol) === code) chart.setDrawings(list);", markets,
      "the main chart receives a sibling's provider-qualified drawing sheet")
check("if (bareCode(entry.snapshot?.symbol) === code) entry.chart.setDrawings(list);", markets,
      "each matching pane receives the provider-qualified drawing sheet")

# 4. No foreign broker name on a pane ---------------------------------------
check("displaySymbol: pane.symbol ? bareCode(pane.symbol) : ''", markets,
      "the canvas legend receives a bare display symbol")
check("chart.update(chartSnapshotForPane(snapshot));", markets,
      "the shared chart also paints a bare symbol without changing its API identity")
updates = re.findall(r"entry\.chart\.update\(([^;]+)\);", markets)
if not updates or any("chartSnapshotForPane(" not in update for update in updates):
    problems.append("every pane repaint must pass through chartSnapshotForPane to preserve a bare visible legend")
check("return pane?.symbol ? `${bareCode(pane.symbol)} \\u00b7 ${pane.interval}`", markets,
      "the pane's accessible/state label still uses a bare instrument")

# 5. Indicators on every pane, independent ----------------------------------
check("async function openIndicatorDialog(paneIndex = focusedPane) {", markets,
      "the indicator dialog opens per pane")
check("const target = { ...(paneIndex > 0 ? (paneCharts.get(paneIndex)?.snapshot || {}) : snapshot), paneIndex };",
      markets, "the dialog targets that pane's own snapshot")
check("'aria-label': `Add indicators to pane ${index + 1}`, onClick: () => openIndicatorDialog(index)", markets,
      "an empty pane opens the indicator dialog from its own list")
check("class: 'chart-active-indicators__toggle'", markets, "every pane has an active-indicator list control")
check("const root = el('div', { class: 'chart chart--pane', 'data-pane': String(index) }, paneIndicatorList);",
      markets, "the list is mounted inside its pane")
check("const indicatorButton = iconButton('function', { title: 'Indicators', onClick: () => openIndicatorDialog(focusedPane) });",
      markets, "the head button routes through the same per-pane entry point")
check(".chart-active-indicators {", css, "each pane's list is styled")

# 6. Drawing rail beside the pane grid ---------------------------------------
check("const chartBody = el('div', { class: 'chart-body' }, drawingSidebar, paneGrid, replayOverlay);", markets,
      "the drawing rail, panes and replay footer share the chart body")
check(".chart-card .chart-body { grid-template-columns: 52px minmax(0, 1fr);", css,
      "the left rail has a fixed compact column beside the flexible panes")
check(".chart-card .chart-body > .chart-tool-sidebar { grid-column: 1; grid-row: 1;", css,
      "the sidebar occupies the left column")
check(".chart-card .chart-body > .chart-grid { grid-column: 2; grid-row: 1;", css,
      "the pane grid occupies the remaining column")
check("class: 'chart-tool-sidebar'", markets, "the left column contains the drawing controls")

if problems:
    for line in problems:
        print(f"  {line}")
    print(f"{len(problems)} problem(s)")
    sys.exit(1)

print("OK — split panes replay fast, mirror crosshair and strokes across providers, paint a bare-code legend, carry their own indicators, and keep the drawing rail beside the pane grid")
