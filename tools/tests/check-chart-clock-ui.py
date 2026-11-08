#!/usr/bin/env python3
"""Static wiring checks, not a substitute for a Compose/device UI test.

The bar-count control moved out of the card's inline action row and into the
shared chart chrome (`ChartBarsSelect` in `ui/markets/ChartModes.kt`), so these
guards read that declaration instead of slicing the card's body — the same
property (one compact single-line count with a menu) is still what is checked.
"""
import re
from pathlib import Path

root = Path('app/src/main/java/com/pricealert/dossier/ui/markets')
s = (root / 'MarketsScreen.kt').read_text()
modes = (root / 'ChartModes.kt').read_text()

# One select, used by the card, the full window and nothing else. A second copy
# of the bars control is exactly how the two surfaces drifted apart before.
assert s.count('ChartBarsSelect(') == 2, s.count('ChartBarsSelect(')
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
assert 'candleCountdown(start, intervalMs, nowTick) != null' in chart
assert 'Bar-close countdown, top-right' not in chart

# All three native chart surfaces must use the shared nominal bar length. Replay
# alone opts out, because a historical bar has no live close to count down to.
calls = re.findall(r'PriceChart\((.*?)\n\s*\)', s, flags=re.S)
assert len(calls) == 3, len(calls)
assert 'if (replaying) 0L else intervalMillis(railInterval)' in calls[0]
assert 'intervalMillis(interval)' in calls[1]
assert 'intervalMillis(snapshot.interval)' in calls[2]
timeframes = Path('app/src/main/java/com/pricealert/dossier/data/local/ChartTimeframes.kt').read_text()
entries = re.findall(r'[A-Z0-9]+\("([^"]+)", "([^"]+)", ([0-9_]+)L\)', timeframes)
assert len(entries) == 17, len(entries)
clock_free = [value for value, _, ms in entries if int(ms.replace('_', '')) == 0]
assert clock_free == ['1D'], clock_free

web = Path('app/src/main/assets/remote/js/chart.js').read_text()
countdown = Path('app/src/main/assets/remote/js/candle-countdown.js').read_text()
assert 'snapshotIntervalMs(snapshot)' in web
assert 'candleIntervalMs(snapshot.interval)' not in web
assert 'if (/^\\d+D$/.test(code)) return 0;' in countdown
print('OK — native single-line candle count, all intraday phone clocks, replay/1D exceptions and live-clock wiring (source guards)')
