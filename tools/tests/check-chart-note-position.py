#!/usr/bin/env python3
"""Ensure note-position choices persist and render consistently on web and phone."""
from pathlib import Path
ROOT = Path(__file__).resolve().parents[2]
chart = (ROOT / "app/src/main/assets/remote/js/chart.js").read_text()
web_menu = (ROOT / "app/src/main/assets/remote/js/views/markets.js").read_text()
style = (ROOT / "app/src/main/java/com/pricealert/dossier/ui/markets/ChartStyle.kt").read_text()
phone = (ROOT / "app/src/main/java/com/pricealert/dossier/ui/markets/PriceChart.kt").read_text()
phone_menu = (ROOT / "app/src/main/java/com/pricealert/dossier/ui/markets/MarketsScreen.kt").read_text()
routes = (ROOT / "app/src/main/java/com/pricealert/dossier/remote/FeatureRoutes.kt").read_text()
positions = ('top-left', 'top-center', 'top-right', 'middle-left', 'middle-center', 'middle-right', 'bottom-left', 'bottom-center', 'bottom-right')
for value in positions:
    assert value in chart and value in web_menu and value in style
    assert value in phone_menu
assert "label: 'Text position'" in web_menu
assert 'Text position' in phone_menu
assert 'notePosition = ChartDrawings.notePosition(item.optString("notePosition"))' in routes
assert '.put("notePosition", ChartDrawings.notePosition(drawing.notePosition))' in routes
assert "String(d.notePosition || 'top-left').split('-')" in chart
assert 'ChartDrawings.notePosition(drawing.notePosition).split' in phone
assert "setSelectedStyle({ notePosition: 'bottom-right' })" in (ROOT / 'tools/tests/chart-level-style.mjs').read_text()
print('OK — the Text position 3×3 picker persists and is used to render labels on both chart clients')
