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
assert "const slack = count * 0.75;" in chart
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

# 5. Filled candle bodies on the web; the native file is untouched by this guard.
assert "// Filled bodies on both sides" in chart
assert "ctx.fillRect(x - bodyWidth / 2, top, bodyWidth, Math.max(1.4, bottom - top));" in chart
assert "strokeRect" not in chart.split("function drawCandles(", 1)[1].split("\n  }", 1)[0]
assert "Stroke(width = 1.4.dp.toPx())" in native, "native reference still exists; this task does not edit it"

# 6. Advanced browser drawing tools, undo/redo, and persistence.
for tool in ("'ray'", "'line'", "'ellipse'", "'fib'", "'channel'", "'brush'", "'text'", "'measure'", "'erase'"):
    assert tool in chart, tool
assert "undo()" in chart and "redo()" in chart and "clearDrawings()" in chart
assert "onDrawingsChange" in chart and "persistDrawings" in markets
assert "DRAWING_TOOLS" in markets and "chart-drawing-rail" in css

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

print("OK — web chart mirrors the phone viewport: free X/Y pan after zoom, anchored axes, filled candles, advanced drawing tools")
