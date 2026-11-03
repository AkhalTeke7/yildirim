"""Source guards for interval routing and the native-only integration points."""
from pathlib import Path
root = Path(__file__).resolve().parents[2]
markets = (root / 'app/src/main/java/com/pricealert/dossier/ui/markets/MarketsScreen.kt').read_text()
routes = (root / 'app/src/main/java/com/pricealert/dossier/remote/FeatureRoutes.kt').read_text()
feed = (root / 'app/src/main/java/com/pricealert/dossier/data/local/TradingViewChartFeed.kt').read_text()
chart = (root / 'app/src/main/java/com/pricealert/dossier/ui/markets/PriceChart.kt').read_text()
for source, name in [(markets, 'CHART_INTERVALS'), (routes, 'REMOTE_CHART_INTERVALS')]:
    intervals = source.split('private val ' + name + ' = listOf(', 1)[1].split('\n)', 1)[0]
    for interval, label in [('1', '1M'), ('3', '3M'), ('5', '5M'), ('15', '15M'), ('30', '30M'), ('1H', '1H'), ('4H', '4H'), ('1D', '1D')]:
        assert f'"{interval}" to "{label}"' in intervals, (name, interval)
assert '"1" -> 60_000L' in markets
assert '"3" -> 180_000L' in markets
assert '"30" -> 1_800_000L' in markets
assert '.horizontalScroll(scroll)' in markets
assert 'calendar.timeInMillis = window[cursor].time' in chart
assert 'viewModel.selectChart(selectedMarket.symbol, it)' in markets
assert 'LaunchedEffect(chart.symbol, chart.interval)' in markets
assert 'chart.symbol == selectedMarket.symbol && chart.interval == interval' in markets
assert 'val active = container.chartFeed.state.value' in markets
assert 'if (socket !== webSocket || !attached) return' in feed
assert '.put(SERIES_SYMBOL).put(interval).put(requestedBars)' in feed
assert 'LiveCandleTransition()' in chart and 'withFrameNanos' in chart
assert 'legendBar.close' in chart and 'formatPrice(lastPrice' in chart
assert 'axisScale.values.forEach { price ->' in chart
assert '// Grid: solid hairlines' not in chart and 'Offset(plotLeft, crisp(lastY, lineW))' not in chart
print('OK — 1/3/30-minute routing, shared selection, native plot without grid and display-only animation wiring')
