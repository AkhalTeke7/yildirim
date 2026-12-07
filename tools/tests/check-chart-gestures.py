#!/usr/bin/env python3
"""Source guards for the web chart's phone-style viewport and drawing tools.

The native chart is the reference and is deliberately not modified here. The web
canvas must keep fractional offsets with empty-space slack, an explicit price
window after a vertical drag, filled candle bodies, and separate axis gestures.
"""
from __future__ import annotations

import re
from pathlib import Path

root = Path(__file__).resolve().parents[2]
chart = (root / "app/src/main/assets/remote/js/chart.js").read_text(encoding="utf-8")
markets = (root / "app/src/main/assets/remote/js/views/markets.js").read_text(encoding="utf-8")
css = (root / "app/src/main/assets/remote/styles/dossier.css").read_text(encoding="utf-8")
native = (root / "app/src/main/java/com/pricealert/dossier/ui/markets/PriceChart.kt").read_text(encoding="utf-8")

# 1. Three hit regions, decided from the pointer position.
assert "function regionOf(x, y)" in chart
region = chart.split("function regionOf(x, y) {", 1)[1].split("\n  }", 1)[0]
for target in ("'price'", "'time'", "'plot'"):
    assert target in region
assert "geometry.plot.right" in region and "geometry.plot.bottom" in region

# 2. Free pan: fractional offset with slack on both sides, not a rounded clamp to zero.
assert "let offsetBars = 0;" in chart
assert "const slack = Math.max(count, timeSlots()) * 0.75;" in chart
assert "offsetBars = clamp(offsetBars + dx / geometry.slot, -slack, maxOffset + slack);" in chart
assert "userSpan = span;" in chart and "userMid = newLow + span / 2;" in chart
assert "function pan(dx, dy)" in chart

# 3. Price-axis drag is inverted and anchored; time-axis drag zooms time only.
assert "const factor = Math.exp(dy * 0.006);" in chart
assert "function scalePrice(dy, pivotY)" in chart
assert "function zoomTimeFromDrag(dx, pivotX)" in chart
price_body = chart.split("function scalePrice(dy, pivotY) {", 1)[1].split("\n  }", 1)[0]
for forbidden in ("offsetBars", "barsVisible"):
    assert forbidden not in price_body
time_body = chart.split("function zoomTimeFromDrag(dx, pivotX) {", 1)[1].split("\n  }", 1)[0]
for forbidden in ("userSpan", "userMid"):
    assert forbidden not in time_body

# 4. Pinch zooms the time axis around the midpoint, like the phone.
assert "pinch = { span: Math.max(1, Math.abs(a.x - b.x)), pivot: (a.x + b.x) / 2 };" in chart
assert "zoomTime(ratio, pivot)" in chart

# 5. Filled candle bodies remain filled with the supplied pixel-snapped renderer.
candles = chart.split("function drawCandles(", 1)[1].split("\n  }", 1)[0]
assert "ctx.fillRect(left, top, width, height)" in candles
assert "style.showBody !== false" in candles
assert "strokeRect" not in candles
assert "backgroundColor: Long = 0L" in native

# 6. Advanced browser drawing tools, undo/redo, and persistence.
for tool in ("'ray'", "'line'", "'ellipse'", "'fib'", "'channel'", "'brush'", "'text'", "'measure'", "'erase'"):
    assert tool in chart, tool
assert "undo: undoDrawings" in chart and "redo: redoDrawings" in chart and "clearDrawings()" in chart
assert "onDrawingsChange" in chart and "persistDrawings" in markets
assert "DRAWING_TOOLS" in markets and "chart-drawing-rail" in css
assert "class: 'chart-tool-sidebar'" in markets
assert "class: 'chart-body' }, drawingSidebar, paneGrid, replayOverlay" in markets
assert "chart-tool-sidebar__scroll" in css
# The complete drawing rail sits beside the chart, not in a command-row slot.
assert ".chart-card .chart-body { grid-template-columns: 52px minmax(0, 1fr);" in css
assert ".chart-card .chart-body > .chart-tool-sidebar { grid-column: 1;" in css
assert ".chart-card .chart-body > .chart-grid { grid-column: 2;" in css
assert "chart-drawing-toolbar" not in markets and "drawingToolbarSlot" not in markets
assert ".chart-card--full .chart-body" in css
# The floating palette is icon-only, left-glued and drags on the Y axis only.
assert "function updatePinnedTools()" in markets and "toolIcon(entry.icon, 18)" in markets
assert "chart-pinned-tool__label" not in markets
# The starred-tools palette is dragged freely over the whole chart: the drag
# records both axes and clamps against the chart surface, not a fixed left edge.
assert "pinnedDrag = {" in markets and "left: box.left - root.left," in markets
assert "x: event.clientX" in markets and "y: event.clientY" in markets
assert "pinnedToolsContainer.addEventListener('pointermove', movePinnedDrag);" in markets
assert "const maxX = Math.max(0, chartRoot.clientWidth - pinnedToolsContainer.offsetWidth);" in markets
assert "const maxY = Math.max(0, chartRoot.clientHeight - pinnedToolsContainer.offsetHeight);" in markets
# The replay now borrows the main chart: the button passes a host (overlay,
# paint, exit) instead of opening a second chart inside a dialog.
assert "historyButton = button('Replay'" in markets
# The host is now named so the journal's automatic capture can reach it
# (`activeReplayHost.candlesAt`); the replay still receives one object.
assert "replayDialog(snapshot.symbol, replayHost)" in markets
assert "const replayHost = {" in markets
assert "ctx.chartUi?.replay || openHistoricalBacktest" in markets
assert "const chartBody = el('div', { class: 'chart-body' }, drawingSidebar, paneGrid, replayOverlay);" in markets

# 7. The chart keeps the room it was given.
assert ".chart-topbar" in css
canvas = re.search(r"\.chart-card \.chart \{ height: ([^;]+);", css)
assert canvas
height = canvas.group(1)
assert int(re.search(r"clamp\((\d+)px", height).group(1)) >= 460
assert int(re.search(r"(\d+)vh", height).group(1)) >= 70
assert "chart-head__row" not in markets and "chart-strip__label" not in markets
assert chart.strip().count("\n") > 400

# 8. Full-screen web chart sits above the shell, below modal dialogs.
assert ".chart-card--full { z-index: 950;" in css

# 9. Instrument selection is visibly a control, not an invisible overlay on ticker text.
selector = re.search(r"\.chart-instrument select \{([^}]*)\}", css)
assert selector and "border:" in selector.group(1) and "background:" in selector.group(1)
assert "opacity: 0" not in selector.group(1)
assert ".chart-instrument__control::after" in css, "visible dropdown chevron"
assert ".chart-head__kicker select" not in css, "retired transparent overlay"

print("OK — web chart mirrors the phone viewport: free X/Y pan after zoom, anchored axes, filled candles, advanced drawing tools")

# ---------------------------------------------------------------- full screen
bento_css = (root / "app/src/main/assets/remote/styles/bento.css").read_text(encoding="utf-8")
# The expanded chart is the screen: every piece of the document's own chrome steps
# out of the way, because a fixed card at z-index 950 still loses to nothing but
# its own ancestors — the desktop header, the drawer beside it and the phone's
# bottom pill kept painting over the plot's corners in landscape.
full_leaving = bento_css.split('body.is-chart-full .b-desktop-header,', 1)
assert len(full_leaving) == 2, 'full screen must hide the desktop header in the Bento document'
hiding = full_leaving[1].split('}', 1)[0]
for selector in ('b-brand', 'b-desktop-sidebar', 'b-bottom-nav'):
    assert selector in hiding, f'full screen must hide the {selector} too'
assert 'visibility: hidden' in hiding, 'the chrome is hidden, not merely moved or dimmed'
assert bento_css.count('body.is-chart-full .b-app { overflow: visible !important; }') == 1, \
    'the app still lets the fixed card escape its clip box'

# The expander closes the tool strip, so it wears the strip's plate: a smaller box
# and a smaller drawing made it read as a detached ornament rather than a tool.
assert ".chart-card .chart-toolbar__tools > .button.chart-expand-button { width: 34px; height: 34px;" in css, \
    'the expander must share the 34px tool plate'
assert ".chart-card .chart-toolbar__tools > .button.chart-expand-button svg { width: 18px; height: 18px; }" in css, \
    'the expander drawing is the same 18px as the mono glyphs beside it'
