"""Source guards for interval routing and the native-only integration points."""
import re
from pathlib import Path
root = Path(__file__).resolve().parents[2]
markets = (root / 'app/src/main/java/com/pricealert/dossier/ui/markets/MarketsScreen.kt').read_text()
routes = (root / 'app/src/main/java/com/pricealert/dossier/remote/FeatureRoutes.kt').read_text()
feed = (root / 'app/src/main/java/com/pricealert/dossier/data/local/TradingViewChartFeed.kt').read_text()
chart = (root / 'app/src/main/java/com/pricealert/dossier/ui/markets/PriceChart.kt').read_text()
timeframes = (root / 'app/src/main/java/com/pricealert/dossier/data/local/ChartTimeframes.kt').read_text()
web = (root / 'app/src/main/assets/remote/js/views/markets.js').read_text()
# One list for both surfaces: the phone's rail and the dashboard's dropdown are the
# same timeframes, so a browser choice always lights up a chip on the phone (and the
# countdown knows the bar length instead of silently disappearing).
assert 'private val CHART_INTERVALS: List<Pair<String, String>> = ChartTimeframe.pairs' in markets
assert 'private val REMOTE_CHART_INTERVALS: List<Pair<String, String>> = ChartTimeframe.pairs' in routes
for interval, label, millis in [
    ('1S', '1S', '1_000L'), ('5S', '5S', '5_000L'), ('10S', '10S', '10_000L'),
    ('1', '1M', '60_000L'), ('2', '2M', '120_000L'), ('3', '3M', '180_000L'),
    ('5', '5M', '300_000L'), ('10M', '10M', '600_000L'), ('15', '15M', '900_000L'),
    ('30', '30M', '1_800_000L'), ('45M', '45M', '2_700_000L'),
    ('1H', '1H', '3_600_000L'), ('2H', '2H', '7_200_000L'), ('3H', '3H', '10_800_000L'),
    ('4H', '4H', '14_400_000L'), ('5H', '5H', '18_000_000L'), ('1D', '1D', '0L'),
]:
    assert f'("{interval}", "{label}", {millis})' in timeframes, (interval, label)
assert 'fun barMillis(value: String): Long = of(value)?.barMs ?: 0L' in timeframes
# The browser's clock uses the same bar length, not a second short hard-coded list.
remote_json = (root / 'app/src/main/java/com/pricealert/dossier/remote/RemoteJson.kt').read_text()
assert '.put("intervalMs", ChartTimeframe.barMillis(snapshot.interval))' in remote_json
assert '.put("barMs", ChartTimeframe.barMillis(entry.first))' in routes
chart_countdown = (root / 'app/src/main/assets/remote/js/candle-countdown.js').read_text()
chart_js = (root / 'app/src/main/assets/remote/js/chart.js').read_text()
assert "if (/^\\d+D$/.test(code)) return 0;" in chart_countdown
assert 'snapshotIntervalMs(snapshot)' in chart_js
assert 'candleIntervalMs(snapshot.interval)' not in chart_js
# Seconds come from quote updates on the same socket; non-native minute/hour
# intervals are built from 1M, 15M or 1H source bars instead of direct series calls.
assert '"qsd" -> mergeQuote(packet)' in feed
assert '"quote_create_session"' in feed and '"quote_add_symbols"' in feed
assert '"quote_fast_symbols"' in feed and '"lp_time"' in feed
assert 'private fun resamplePlan(): ResamplePlan? = when (interval.uppercase())' in feed
for plan in (
    '"2" -> ResamplePlan("1", 2, ChartTimeframe.barMillis(interval))',
    '"45M" -> ResamplePlan("15", 3, ChartTimeframe.barMillis(interval))',
    '"5H" -> ResamplePlan("1H", 5, ChartTimeframe.barMillis(interval))',
):
    assert plan in feed, plan
assert '(requestedBars * it.sourceBarsPerTarget + it.sourceBarsPerTarget - 1)' in feed
assert '.coerceAtMost(MAX_SOURCE_BARS)' in feed
assert '.put(SERIES_SYMBOL).put(sourceInterval).put(sourceBars)' in feed
assert 'aggregateBars(resampleSourceBars.values, plan.targetBarMs)' in feed
assert 'Math.floorDiv(bar.time, targetBarMs) * targetBarMs' in feed
for field in (
    'open = previous.open', 'high = maxOf(previous.high, bar.high)',
    'low = minOf(previous.low, bar.low)', 'close = bar.close',
    'volume = previous.volume + bar.volume',
):
    assert field in feed, field
for field in (
    'open = previous?.open ?: price', 'high = maxOf(previous?.high ?: price, price)',
    'low = minOf(previous?.low ?: price, price)', 'close = close',
):
    assert field in feed, field
assert 'private fun isSecondInterval(): Boolean = interval.uppercase() in SECOND_INTERVALS' in feed
assert 'val SECOND_INTERVALS = setOf("1S", "5S", "10S")' in feed
# The preview server keeps its own sample data, so it can silently drift back to a
# shorter timeframe list and make the app look like it lost the seconds.
preview = (root / 'tools/preview-dashboard.mjs').read_text()
preview_pairs = re.findall(r"\{ value: '([^']+)', label: '([^']+)', ms:", preview)
kotlin_pairs = re.findall(r'[A-Z0-9]+\("([^"]+)", "([^"]+)", [0-9_]+L\)', timeframes)
assert preview_pairs == kotlin_pairs, (preview_pairs, kotlin_pairs)
assert "].map((entry) => ({ ...entry, barMs: entry.value === '1D' ? 0 : entry.ms }));" in preview
assert 'intervalMs: INTERVALS.find' in preview
assert '({ value, label, barMs })' in preview
assert "pathname === '/api/markets/panes'" in preview
assert "pathname === '/api/markets/panes/layout'" in preview
assert "pathname === '/api/markets/panes/open'" in preview
assert 'private fun intervalMillis(interval: String): Long = ChartTimeframe.barMillis(interval)' in markets
assert 'horizontalScroll(rememberScrollState())' in (root / 'app/src/main/java/com/pricealert/dossier/ui/markets/ChartModes.kt').read_text(), \
    'the timeframe row scrolls, so every chip is reachable on a narrow phone'
assert 'calendar.timeInMillis = window[cursor].time' in chart
assert 'viewModel.selectChart(selectedMarket.symbol, it)' in markets
assert 'LaunchedEffect(chart.symbol, chart.interval)' in markets
assert 'chart.symbol == selectedMarket.symbol && chart.interval == interval' in markets
assert 'val active = container.chartFeed.state.value' in markets
assert 'if (socket !== webSocket || !attached) return' in feed
# Starred tools render as real icons in a horizontal chart overlay; the main rail
# remains visible at the left and saved pins can render before the chart is created.
assert 'function togglePin(id)' in web
assert "title: pinnedTools.has(id) ? 'Unpin tool' : 'Pin tool'" in web
assert 'toolIcon(entry.icon, 18)' in web and 'chart?.getTool' in web
assert 'chart-pinned-tool__remove' in web
assert 'pinnedToolsContainer.remove();' in web
assert "historyButton = button('Replay'" in web
assert "replayDialog(snapshot.symbol, replayHost)" in web
assert "const chartBody = el('div', { class: 'chart-body' }, drawingSidebar, paneGrid, replayOverlay);" in web
styles = (root / 'app/src/main/assets/remote/styles/dossier.css').read_text()
assert '.chart-card .chart { height: clamp(500px, calc(74vh / var(--ui-zoom, 1)), 980px); border-radius: 16px; }' in styles
assert '.chart-drawing-tool-wrap { position: relative; display: inline-flex; width: 36px; height: 36px; }' in styles
assert '.chart-drawing-pin {\n  position: absolute;' in styles
assert '.chart-pinned-tools {\n  position: absolute;\n  top: 10px;' in styles
assert 'flex-direction: row;' in styles.split('.chart-pinned-tools {', 1)[1].split('}', 1)[0]
assert '.chart-commandbar' in styles
assert '.chart-card .chart-body { grid-template-columns: 52px minmax(0, 1fr);' in styles
assert '.chart-card .chart-body > .chart-tool-sidebar { grid-column: 1;' in styles
assert '.chart-card .chart-body > .chart-grid { grid-column: 2;' in styles
assert 'chart-tool-sidebar' in web and 'Chart settings' in web
# The complete drawing sidebar stays to the left of the chart grid in both skins.
assert "class: 'chart-body' }, drawingSidebar, paneGrid, replayOverlay" in web
assert '.chart-drawing-toolbar' not in styles and 'drawingToolbarSlot' not in web
# The floating palette wears the same surface as the vertical-level object menu:
# the shared panel/border tokens and an icon+label row, never a hard-coded dark strip.
pinned_block = styles.split('.chart-pinned-tools {', 1)[1].split('}', 1)[0]
assert 'background: var(--toolbar-bg);' in pinned_block, 'the floating palette uses the toolbar surface token'
assert 'border: 1px solid var(--toolbar-border);' in pinned_block, 'and the toolbar border token'
assert 'rgba(12, 13, 16, .94)' not in pinned_block, 'it is no longer a hard-coded dark strip'
assert '.chart-pinned-tool__label' not in styles, 'icon-only chips no longer carry a text label'
assert 'chart-pinned-tool__label' not in web, 'and the chip markup renders only the icon'
pinned_action = styles.split('.chart-pinned-tool__action {', 1)[1].split('}', 1)[0]
assert 'width: 32px; height: 32px;' in pinned_action, 'the icon chips are compact squares'
assert 'left: 10px;' in pinned_block, 'the palette stays glued to the left edge'
# Free 2D drag over the chart surface, position remembered as a pair.
assert 'x: event.clientX' in web and 'y: event.clientY' in web, 'both axes are tracked'
assert 'chartRoot.clientWidth - pinnedToolsContainer.offsetWidth' in web, 'clamped by the plot width'
assert 'JSON.stringify({ left: pinnedToolsContainer.style.left, top: pinnedToolsContainer.style.top })' in web, 'both axes remembered'
# Chart settings section headers are bolder, and the redundant panels are gone.
settings_view = (root / 'app/src/main/assets/remote/js/views/settings.js').read_text()
assert "class: 'stack chart-settings'" in web
assert '.chart-settings .section-label__text {' in styles
assert 'font-weight: 700;' in styles.split('.chart-settings .section-label__text {', 1)[1].split('}', 1)[0]
assert "sectionLabel('', 'Hidden instruments')" not in web
assert "Watchlist & session details" not in settings_view
assert 'LiveCandleTransition()' in chart and 'withFrameNanos' in chart
assert 'legendBar.close' in chart and 'formatPrice(lastPrice' in chart
assert 'axisScale.values.forEach { price ->' in chart
assert '// Grid: solid hairlines' not in chart and 'Offset(plotLeft, crisp(lastY, lineW))' not in chart
# Line style and channel width travel with the drawing, so a dashed box or a wide
# channel looks the same on both surfaces instead of silently going solid.
style = (root / 'app/src/main/java/com/pricealert/dossier/ui/markets/ChartStyle.kt').read_text()
assert 'val dash: List<Float> = emptyList(),' in style
assert 'val channelWidth: Float? = null,' in style
assert 'fun dashOf(style: String?): List<Float>' in style
assert '.put("dash", if (d.dash.isEmpty()) JSONObject.NULL else JSONArray(d.dash))' in style
assert '.put("channelWidth", d.channelWidth?.toString()?.toDouble())' in style
assert '.put("dash", if (drawing.dash.isEmpty()) JSONObject.NULL else JSONArray(drawing.dash))' in routes
assert 'ChartDrawings.channelWidth(item.optDouble("channelWidth"))' in routes
assert 'pathEffect = dash' in chart and 'dashFor(drawing)' in chart
assert 'channelOffset(drawing, yOf,' in chart and 'channelOffset(d, ::yOf, legacy)' in chart
assert 'private fun nextDash(' in markets and 'private fun nextChannelWidth(' in markets
assert '"Line style", trailing = dashLabel(drawing.dash)' in markets
assert '"Channel width", trailing = channelLabel(drawing)' in markets

print('OK — shared 17-timeframe list and countdown durations, synthetic seconds/2M/45M/5H resampling, icon-only Y-drag pinned palette, bold chart settings headers, redundant panels removed, interval routing, native plot and display-only animation wiring')
