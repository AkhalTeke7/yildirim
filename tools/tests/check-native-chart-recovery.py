#!/usr/bin/env python3
"""Wiring checks; arithmetic is exercised by run-native-chart-viewport.sh."""
from pathlib import Path
root = Path(__file__).resolve().parents[2] / 'app/src/main/java/com/pricealert/dossier/ui/markets'
chart = (root / 'PriceChart.kt').read_text()
assert 'chartPinchZoomFactor(ratio)' in chart
assert 'chartAxisZoomFactor(dx, density.density)' in chart
assert 'chartAxisZoomFactor(dyPixels, density.density)' in chart
assert 'candleVisibility(window, panShift(count, start), slotOf(box, count), box.plotWidth' in chart
assert 'visibility == CandleVisibility.OFF_TIME || visibility == CandleVisibility.OFF_PRICE' in chart
assert 'if (visibility == CandleVisibility.OFF_TIME) offsetBars = 0f' in chart
assert 'pendingOffset = null\n                userSpan = null\n                userMid = null' in chart
assert '!suppressPositionPriceLabels &&' in chart
assert 'bentoPalette?.surface2 ?: colors.panel' in chart
assert 'bentoPalette?.accent ?: colors.bone' in chart
assert 'contentDescription = "Return to candles"' in chart
screen = (root / 'MarketsScreen.kt').read_text()
assert screen.count('PriceChart(') >= 3, 'single, full screen and multi pane must share the same chart'
print('OK — all native chart hosts share styled, capture-safe candle recovery')
