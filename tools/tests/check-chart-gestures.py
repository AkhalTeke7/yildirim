#!/usr/bin/env python3
"""Source guards for the chart's two axes.

The chart answers to two separate scales, and the whole complaint behind this
checker is what happens when they are mixed:

  * dragging the price axis on the right resizes the chart along **Y only**,
  * the time axis along the bottom — and the page itself — moves along **X only**,
  * the plot zooms time, keeping the candle under the cursor in place.

Rendering cannot be checked here (there is no browser in this sandbox), so the
guards are on the code that decides which axis a gesture belongs to, plus the
layout numbers that gave the chart its room back.

Usage: python3 tools/tests/check-chart-gestures.py
"""
from __future__ import annotations

import re
from pathlib import Path

root = Path(__file__).resolve().parents[2]
chart = (root / "app/src/main/assets/remote/js/chart.js").read_text(encoding="utf-8")
markets = (root / "app/src/main/assets/remote/js/views/markets.js").read_text(encoding="utf-8")
css = (root / "app/src/main/assets/remote/styles/dossier.css").read_text(encoding="utf-8")


def body(text: str, signature: str) -> str:
    """The body of a function, found by its signature and closed on a lone `}`."""
    start = text.index(signature) + len(signature)
    depth = 1
    for index in range(start, len(text)):
        if text[index] == "{":
            depth += 1
        elif text[index] == "}":
            depth -= 1
            if depth == 0:
                return text[start:index]
    raise AssertionError(f"unbalanced braces after {signature!r}")


# 1. A gesture is routed by where the pointer is, in three named regions.
assert "function wheelRegion(" in chart, "the wheel asks which axis the pointer is over"
region = body(chart, "function wheelRegion(event) {")
for target in ("'price'", "'time'", "'plot'"):
    assert target in region, f"the wheel names the {target} region"
assert "geometry.plot.right" in region, "the price axis starts where the plot ends"
assert "geometry.plot.bottom" in region, "the time axis sits under the plot"

# 2. Each region drives exactly one axis: no vertical gesture may move time, and no
#    horizontal gesture may move price. This is the bug the user reported.
price_body = body(chart, "function zoomPrice(event, dir) {") + body(
    chart, "function applyPriceZoom(next, clientY) {"
)
time_body = body(chart, "function zoomTime(event, dir) {")
for forbidden in ("visibleCount", "offset"):
    assert forbidden not in price_body, (
        f"the price axis must not change {forbidden}: a vertical gesture stays vertical"
    )
for forbidden in ("priceZoom", "priceShift"):
    assert forbidden not in time_body, (
        f"the time axis must not change {forbidden}: a horizontal gesture stays horizontal"
    )
assert "priceZoom" in price_body, "the price axis is what the vertical wheel scales"
assert "visibleCount" in time_body, "the time axis is what the horizontal wheel walks"

# 3. Both zooms are anchored on the pointer, not on the centre of the plot.
assert "fraction" in price_body and "anchor" in price_body, (
    "the price under the cursor stays under the cursor while the range grows"
)
assert "hovered" in time_body and "offset" in time_body, (
    "the candle under the cursor stays under the cursor while the window changes"
)

# 4. The vertical scale survives between frames and is reset where a reset belongs.
assert "let priceZoom = 1;" in chart, "the vertical scale starts at 1"
assert chart.count("priceZoom = 1") >= 3, "double-click and a new instrument both reset it"
assert "const half = ((high - low) / 2) / priceZoom;" in chart, (
    "the visible range is scaled around its middle when priceZoom is not 1"
)
assert "baseSpan" in chart and "baseCentre" in chart, (
    "the zoom maths works in pre-pan units, so one zoom cannot drift the next"
)

# 5. Dragging the price axis is the same axis as its wheel: Y only, and a drag that
#    starts anywhere else is a time drag — never both.
assert "const onPriceAxis = event.clientX - box.left >= geometry.plot.right;" in chart, (
    "the drag picks its axis from where the pointer lands"
)
assert "mode: 'price', y: event.clientY, zoom: priceZoom" in chart, (
    "a price drag carries the vertical scale, not the time window"
)
assert "mode: 'time', x: event.clientX, offset" in chart, (
    "every other drag carries the time window, not the price"
)
price_drag = body(chart, "if (drag.mode === 'price') {")
for forbidden in ("visibleCount", "offset"):
    assert forbidden not in price_drag, (
        f"dragging the price axis must not change {forbidden}"
    )
assert "applyPriceZoom(next, event.clientY)" in price_drag, (
    "the drag reuses the anchored zoom, so the axis scales the same way as its wheel"
)
assert "offset = Math.round(drag.offset + (event.clientX - drag.x) / geometry.barWidth);" in chart
assert "priceShift = drag.priceShift" not in chart, (
    "no gesture moves price with a vertical drag any more"
)

# 6. The chart got its room: the page heading shrank and the canvas grew.
assert ".chart-topbar" in css, "the compact top bar is styled"
canvas = re.search(r"\.chart-card \.chart \{ height: ([^;]+);", css)
assert canvas, "the card sizes its canvas"
height = canvas.group(1)
minimum = int(re.search(r"clamp\((\d+)px", height).group(1))
if_viewport = int(re.search(r"(\d+)vh", height).group(1))
assert minimum >= 460, f"the chart is at least 380px tall on a phone ({height})"
assert if_viewport >= 70, f"and takes most of a tall viewport ({height})"
assert "chart-head__row" not in markets and "chart-strip__label" not in markets, (
    "the big pair/quote row and the PRICE CHART strip are gone"
)
assert "chart-topbar" in markets, "timeframes and history share one compact top bar"
assert chart.strip().count("\n") > 400, "the renderer is still the full one, not a stub"

print(
    "OK — the price axis owns the vertical gesture, the time axis owns the horizontal "
    "one, both anchor on the pointer, and the chart is taller than the heading above it"
)


# Native: price-axis drag is inverted (drag down zooms out) and the plot pans
# freely in all four directions, including empty space past the newest candle.
native = (root / "app/src/main/java/com/pricealert/dossier/ui/markets/PriceChart.kt").read_text(encoding="utf-8")
assert "exp(dyPixels * 0.006f)" in native, "price-axis drag direction is inverted"
assert "panShift" in native and "-slack, maxOffset + slack" in native, "free four-direction pan"
assert "Stroke(width = 1.4.dp.toPx())" in native, "bullish candles are hollow"
