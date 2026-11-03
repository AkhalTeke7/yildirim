"""Source-level guard for Compose wiring; not a substitute for device testing."""
from pathlib import Path
root = Path(__file__).resolve().parents[2]
chart = (root / 'app/src/main/java/com/pricealert/dossier/ui/markets/PriceChart.kt').read_text()
markets = (root / 'app/src/main/java/com/pricealert/dossier/ui/markets/MarketsScreen.kt').read_text()
for name in ('barsVisible', 'offsetBars', 'userSpan', 'userMid'):
    assert f'var {name} by remember(viewportKey)' in chart, name
for name in ('draft', 'crosshair', 'visualClose'):
    assert f'var {name} by remember(resetKey)' in chart, name
assert 'remember(resetKey) { LiveCandleTransition() }' in chart
assert 'LaunchedEffect(total, resetKey, loading)' in chart
assert 'zoomTime(ratio, pivot, box)\n                                    lastSpan = span\n                                }' in chart, 'pinch sub-threshold movements accumulate'
assert chart.count('pointerInput(resetKey, tool, onPlaceAlert != null, total, hasPanes)') == 2
assert 'pointerInput(resetKey, tool, drawings, total, hasPanes)' in chart
assert 'pendingOffset ?: offsetBars' in chart and 'if (offsetBars == wanted || !loading) pendingOffset = null' in chart
assert markets.count('viewportKey = market.symbol,') == 2, 'normal and fullscreen chart preserve the viewport per symbol'
assert markets.count('loading = chart.loading,') == 2
assert 'resetKey = market.symbol + interval,' in markets
assert 'resetKey = market.symbol + interval + "full",' in markets
print('OK — native normal/fullscreen viewport survives timeframe changes; transient gesture and live state reset')
