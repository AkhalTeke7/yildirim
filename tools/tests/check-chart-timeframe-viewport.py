"""Source-level guard for Compose wiring; not a substitute for device testing."""
from pathlib import Path
root = Path(__file__).resolve().parents[2]
chart = (root / 'app/src/main/java/com/pricealert/dossier/ui/markets/PriceChart.kt').read_text(encoding="utf-8")
markets = (root / 'app/src/main/java/com/pricealert/dossier/ui/markets/MarketsScreen.kt').read_text(encoding="utf-8")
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
# Every PriceChart call passes the feed's loading state; a third call site (the
# replay banner preview) was added after this guard, so count what exists rather
# than pinning a number that silently goes stale.
# A replay's fullscreen snapshot also pins loading=false inside a chart.copy(),
# so count only the PriceChart arguments, not that construction.
loading_args = [line for line in markets.splitlines()
                if line.strip().startswith('loading = ') and not line.strip().startswith('loading = false,')]
assert len(loading_args) == markets.count('PriceChart(')
# Each call site resets on symbol+interval. The normal chart prefixes that with
# its replay branch (`"replay-" + symbol`), and fullscreen keeps its own suffix,
# so match the shared tail rather than one exact spelling that goes stale.
reset_keys = [line for line in markets.splitlines() if line.strip().startswith('resetKey = ')]
assert len(reset_keys) == markets.count('PriceChart('), reset_keys
assert any('market.symbol + interval,' in line or 'market.symbol + railInterval,' in line for line in reset_keys)
assert any('market.symbol + interval + "full",' in line for line in reset_keys)
print('OK — native normal/fullscreen viewport survives timeframe changes; transient gesture and live state reset')
