#!/usr/bin/env python3
"""Static wiring checks, not a substitute for a Compose/device UI test."""
from pathlib import Path
s=Path('app/src/main/java/com/pricealert/dossier/ui/markets/MarketsScreen.kt').read_text()
start=s.index('// Keep the count readable even when the action rail needs to scroll.')
end=s.index('var chartSize', start)
row=s[start:end]
assert 'Modifier.width(84.dp)' in row and 'compact = true' in row
assert 'horizontalScroll(rememberScrollState())' in row
selector=s[s.index('private fun BarCountSelect('):s.index('private val BAR_CHOICES')]
assert 'maxLines = 1' in selector and 'softWrap = false' in selector
assert 'onBars(choice)' in selector
chart=Path('app/src/main/java/com/pricealert/dossier/ui/markets/PriceChart.kt').read_text()
assert 'if (end == total && !loading) candleCountdown(last.time, intervalMs, nowTick) else null' in chart
assert 'baseline(priceChipTop + with(density) { 15.dp.toPx() }, countdownPaint)' in chart
assert 'candleCountdown(start, intervalMs, nowTick) != null' in chart
assert 'Bar-close countdown, top-right' not in chart
print('OK — native single-line candle count, scrollable actions and live-clock wiring (source guards)')
