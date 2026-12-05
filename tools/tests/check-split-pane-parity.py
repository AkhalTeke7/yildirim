#!/usr/bin/env python3
"""Guards round eight: split panes are equals, and the drawing toolbar moved up.

The user's split-view screenshot listed six defects; each one is pinned here on
the source that fixes it:

  1. replay is slow          one shared aggregation per tick + coalesced paints
                             (web) and a per-tape memo inside `candlesAt` (flows)
  2. crosshair not mirrored  the mirror gates on the bare code, not the exact
                             symbol string — provider prefixes must not blind it
  3. drawing dead on panes   strokes mirror across prefixes, and a pane born
                             while a tool is armed inherits that tool
  4. foreign broker on panes the pane label shows the bare instrument
  5. indicators on one pane  every pane carries its own button, opening the
                             dialog scoped to that pane alone
  6. toolbar placement       the drawing toolbar sits in the top command row,
                             between the bars-count select and chart settings —
                             one view + one stylesheet, so the live chart wears
                             it in both web skins

Run: python3 tools/tests/check-split-pane-parity.py
"""
from __future__ import annotations

import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
WEB = ROOT / "app/src/main/assets/remote"

markets = (WEB / "js/views/markets.js").read_text(encoding="utf-8")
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

# 4. No foreign broker name on a pane ---------------------------------------
check("return pane?.symbol ? `${bareCode(pane.symbol)} \\u00b7 ${pane.interval}`", markets,
      "the pane label shows the bare instrument")

# 5. Indicators on every pane, independent ----------------------------------
check("async function openIndicatorDialog(paneIndex = focusedPane) {", markets,
      "the indicator dialog opens per pane")
check("const target = { ...(paneIndex > 0 ? (paneCharts.get(paneIndex)?.snapshot || {}) : snapshot), paneIndex };",
      markets, "the dialog targets that pane's own snapshot")
check("const paneIndicatorButton = iconButton('function', { title: `Indicators · pane ${index + 1}`,", markets,
      "every pane carries its own indicators button")
check("onClick: () => openIndicatorDialog(index) });", markets, "wired to its own index")
check("paneIndicatorButton.classList.add('chart-pane__indicators');", markets, "classed for the pane corner")
check("const root = el('div', { class: 'chart chart--pane', 'data-pane': String(index) }, paneIndicatorButton, label, paneIndicatorList);",
      markets, "mounted in the pane itself")
check("const indicatorButton = iconButton('function', { title: 'Indicators', onClick: () => openIndicatorDialog(focusedPane) });",
      markets, "the head button routes through the same per-pane entry point")
check(".chart-pane__indicators {", css, "the pane button is styled")

# 6. Toolbar in the top command row ------------------------------------------
check("const drawingToolbarSlot = el('div', { class: 'chart-drawing-toolbar' }, drawingSidebar);", markets,
      "the sidebar lives in a command-row slot")
check("const chartBody = el('div', { class: 'chart-body' }, paneGrid);", markets,
      "the body no longer carries a rail column")
check("el('div', { class: 'chart-topbar' }, intervalRow, historyWrap, drawingToolbarSlot),", markets,
      "the slot sits between the bars-count select and the chart-controls (settings icon)")
check(".chart-body { display: grid; grid-template-columns: minmax(0, 1fr);", css,
      "the body grid dropped the 50px rail column")
check(".chart-body > .chart-grid { grid-column: 1;", css, "the pane grid takes the full width")
check(".chart-drawing-toolbar { position: relative;", css, "the slot anchors the floating strip")
check(".chart-drawing-toolbar > .chart-tool-sidebar {", css, "the strip floats under the command row")
scroll_block = css.split(".chart-drawing-toolbar > .chart-tool-sidebar > .chart-tool-sidebar__scroll {", 1)
if len(scroll_block) < 2:
    problems.append("toolbar css: the scroll strip is not re-laid-out for the top row")
else:
    block = scroll_block[1].split("}", 1)[0]
    if "flex-direction: row" not in block:
        problems.append("toolbar css: the strip is not horizontal")

if problems:
    for line in problems:
        print(f"  {line}")
    print(f"{len(problems)} problem(s)")
    sys.exit(1)

print("OK — split panes replay fast, mirror crosshair and strokes across providers, label the bare instrument, carry their own indicators, and the drawing toolbar lives in the top command row")
