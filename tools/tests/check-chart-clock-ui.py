#!/usr/bin/env python3
"""Static wiring checks, not a substitute for a Compose/device UI test.

The bar-count control is shared Compose UI (`ChartBarsSelect` in
`ui/markets/ChartModes.kt`) but intentionally shown only in the normal card;
the immersive view hides that secondary strip to maximize the plot. These
guards read the declaration and ensure it remains a compact single-line menu.
"""
import re
from pathlib import Path

root = Path('app/src/main/java/com/pricealert/dossier/ui/markets')
s = (root / 'MarketsScreen.kt').read_text()
modes = (root / 'ChartModes.kt').read_text()

# The bars selector stays in the ordinary card only; the fullscreen plot hides
# this secondary control strip to occupy the viewport.
assert s.count('ChartBarsSelect(') == 1, s.count('ChartBarsSelect(')
selector = modes[modes.index('internal fun ChartBarsSelect('):modes.index('internal fun ChartIndicatorsChip(')]
assert 'maxLines = 1' in selector
# `1000` must not break across two lines in a narrow card, so the count is pinned
# to one line explicitly.
assert 'softWrap = false' in selector
assert 'onBars(choice)' in selector, 'the menu writes the choice back'
assert 'ChartModeSpec.controlHeight' in selector, 'the control keeps one height across modes'
assert 'contentDescription = "Requested candle history, $count"' in selector

chart = (root / 'PriceChart.kt').read_text()
assert 'if (end == total && !loading) candleCountdown(last.time, intervalMs, nowTick) else null' in chart
assert 'baseline(priceChipTop + with(density) { 15.dp.toPx() }, countdownPaint)' in chart
assert 'candleCountdownDelay(start, intervalMs, now)' in chart
assert 'Bar-close countdown, top-right' not in chart

# Three visible chart surfaces use the shared nominal bar length. Replay alone
# opts out, because historical bars have no live close. The fourth PriceChart
# call is an offscreen timeframe-capture renderer, not a live countdown surface.
assert s.count('PriceChart(') == 4, s.count('PriceChart(')
assert 'if (replaying) 0L else intervalMillis(railInterval)' in s
assert 'intervalMs = if (barReveal) 0L else intervalMillis(interval)' in s
assert 'intervalMs = if (replayLabel != null) 0L else intervalMillis(snapshot.interval)' in s
capture = s.split('captureViews = { room ->', 1)[1].split('chartSnapshot = journalChartSnapshot', 1)[0]
assert 'PriceChart(candles = bars' in capture and 'timeframeLabel = option.label' in capture
assert 'intervalMs =' not in capture, 'a static capture preview has no live countdown'
timeframes = Path('app/src/main/java/com/pricealert/dossier/data/local/ChartTimeframes.kt').read_text()
entries = re.findall(r'[A-Z0-9]+\("([^"]+)", "([^"]+)", ([0-9_]+)L\)', timeframes)
assert len(entries) == 17, len(entries)
clock_free = [value for value, _, ms in entries if int(ms.replace('_', '')) == 0]
assert clock_free == ['1D'], clock_free

web = Path('app/src/main/assets/remote/js/chart.js').read_text()
countdown = Path('app/src/main/assets/remote/js/candle-countdown.js').read_text()
assert 'snapshotIntervalMs(snapshot)' in web
assert 'candleCountdownDelay(last?.t, snapshotIntervalMs(snapshot), Date.now())' in web
assert 'candleIntervalMs(snapshot.interval)' not in web
assert 'if (/^\\d+D$/.test(code)) return 0;' in countdown
print('OK — native single-line candle count, all intraday phone clocks, replay/1D exceptions and live-clock wiring (source guards)')
