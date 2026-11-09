#!/usr/bin/env python3
"""Guards for visible rectangle dashes and the Freehand style-menu exception."""
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
chart = (ROOT / "app/src/main/assets/remote/js/chart.js").read_text()
markets = (ROOT / "app/src/main/assets/remote/js/views/markets.js").read_text()
rect = chart.split("case 'rect':", 1)[1].split("case 'ellipse':", 1)[0]
assert "ctx.setLineDash(dashOf(d.dash))" in rect
assert "ctx.strokeRect(" in rect
assert "ctx.setLineDash([])" in rect
assert "supportsDashStyle = selection.some((item) => !['brush', 'ellipse', 'text'].includes(item.tool))" in markets
print("OK — rectangle dash styles are painted and Freehand has no irrelevant dash picker")
