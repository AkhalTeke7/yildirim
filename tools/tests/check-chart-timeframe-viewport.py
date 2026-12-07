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
assert chart.count('pointerInput(resetKey, tool, onPlaceAlert != null, total, hasPanes)') == 1
assert chart.count('pointerInput(resetKey, tool, onPlaceAlert != null, total, hasPanes, fullscreenPlot)') == 1
assert 'pointerInput(resetKey, tool, drawings, total, hasPanes)' in chart
assert 'pendingOffset ?: offsetBars' in chart and 'if (offsetBars == wanted || !loading) pendingOffset = null' in chart
assert markets.count('viewportKey = market.symbol,') == 2, 'normal and fullscreen chart preserve the viewport per symbol'
# The three visible chart surfaces pass feed loading state. The fourth call is
# the offscreen timeframe-capture renderer and has no live lifecycle to reset.
loading_args = [line for line in markets.splitlines()
                if line.strip().startswith('loading = ') and not line.strip().startswith('loading = false,')]
assert len(loading_args) == markets.count('PriceChart(') - 1
# The normal, fullscreen and pane charts reset on symbol+interval. The static
# timeframe-capture renderer intentionally has no reset/viewport state.
reset_keys = [line for line in markets.splitlines() if line.strip().startswith('resetKey = ')]
assert len(reset_keys) == markets.count('PriceChart(') - 1, reset_keys
assert any('market.symbol + interval,' in line or 'market.symbol + railInterval,' in line for line in reset_keys)
assert any('market.symbol + interval + "full",' in line for line in reset_keys)
print('OK — native normal/fullscreen viewport survives timeframe changes; transient gesture and live state reset')
