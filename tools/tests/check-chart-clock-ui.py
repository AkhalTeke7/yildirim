#!/usr/bin/env python3
"""Static wiring checks, not a substitute for a Compose/device UI test."""
import re
from pathlib import Path
s=Path('app/src/main/java/com/pricealert/dossier/ui/markets/MarketsScreen.kt').read_text(encoding="utf-8")
start=s.index('// Keep the count readable even when the action rail needs to scroll.')
end=s.index('var chartSize', start)
row=s[start:end]
assert 'Modifier.width(84.dp)' in row and 'compact = true' in row
assert 'horizontalScroll(rememberScrollState())' in row
selector=s[s.index('private fun BarCountSelect('):s.index('private val BAR_CHOICES')]
assert 'maxLines = 1' in selector and 'softWrap = false' in selector
assert 'onBars(choice)' in selector
chart=Path('app/src/main/java/com/pricealert/dossier/ui/markets/PriceChart.kt').read_text(encoding="utf-8")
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
timeframes = Path('app/src/main/java/com/pricealert/dossier/data/local/ChartTimeframes.kt').read_text(encoding="utf-8")
entries = re.findall(r'[A-Z0-9]+\("([^"]+)", "([^"]+)", ([0-9_]+)L\)', timeframes)
assert len(entries) == 17, len(entries)
clock_free = [value for value, _, ms in entries if int(ms.replace('_', '')) == 0]
assert clock_free == ['1D'], clock_free

web = Path('app/src/main/assets/remote/js/chart.js').read_text(encoding="utf-8")
countdown = Path('app/src/main/assets/remote/js/candle-countdown.js').read_text(encoding="utf-8")
assert 'snapshotIntervalMs(snapshot)' in web
assert 'candleIntervalMs(snapshot.interval)' not in web
assert 'if (/^\\d+D$/.test(code)) return 0;' in countdown
print('OK — native single-line candle count, all intraday phone clocks, replay/1D exceptions and live-clock wiring (source guards)')
