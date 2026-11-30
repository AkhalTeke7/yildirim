#!/usr/bin/env python3
"""Static guards for the compact dashboard polish pass."""
from pathlib import Path
root = Path(__file__).resolve().parents[2]
styles = (root / 'app/src/main/assets/remote/styles/dossier.css').read_text()
markets = (root / 'app/src/main/assets/remote/js/views/markets.js').read_text()
settings = (root / 'app/src/main/assets/remote/js/views/settings.js').read_text()
news = (root / 'app/src/main/assets/remote/js/views/news.js').read_text()

# Two redundant settings panels are gone from the UI, but their backing state
# and endpoints remain available for the phone.
assert 'Watchlist & session details' not in settings
assert "sectionLabel('', 'Hidden instruments')" not in markets
assert 'pairs.map((pair) => chip(pair.pair' not in markets
assert "class: 'stack chart-settings'" in markets

# Chart settings groups get a heavier, brighter heading than the default label.
heading = styles.split('.chart-settings .section-label__text {', 1)[1].split('}', 1)[0]
assert 'font-weight: 700;' in heading
assert 'color: var(--bone);' in heading

# Released news: the badge matches the phone — soft red tint, full-round radius (app parity).
assert "pill('Released', 'pill--released')" in news
released = styles.split('.news-event--released .pill--released {', 1)[1].split('}', 1)[0]
assert 'color-mix(in srgb, var(--red) 14%, transparent)' in released
assert 'border-radius: 999px' in released
assert 'color: var(--red);' in released

# AI console: the reference's light editorial sheet — vertical skill rail, serif hero, dock.
# (viewport units are divided by the UI scale; see tools/zoom-aware-viewport-units.py)
assert '.remote-ai { display: grid; grid-template-columns: clamp(232px, calc(23vw / var(--ui-zoom, 1)), 292px) minmax(0, 1fr); grid-template-rows: auto minmax(0, 1fr); height: calc(calc(100vh / var(--ui-zoom, 1)) - 62px);  height: calc(calc(100dvh / var(--ui-zoom, 1)) - 62px); min-height: 560px; overflow: hidden; }' in styles
assert '.remote-ai .ai-sheet-head { grid-column: 1 / -1; }' in styles
assert '.ai-dossier-chips .ai-cache-bar' in styles and '.ai-dossier-chips .ai-cache-btn' in styles
rail = styles.split('.remote-ai .ai-rail { display: flex; flex-direction: column;', 1)[1].split('}', 1)[0]
assert 'align-items: stretch' in rail
assert '.remote-ai .ai-rail-head {' in styles and '.remote-ai .ai-rail-count' in styles
assert '.remote-ai .ai-skill-new {' in styles and '.remote-ai .ai-newchat {' in styles
assert '.remote-ai .ai-cache-bar' in styles and '.remote-ai .ai-cache-btn' in styles
assert '.remote-ai .ai-sheet-head__rune' in styles and '.remote-ai .ai-hero-kicker' in styles
assert '.ai-prompt::after' in styles
assert '.remote-ai .ai-composer-dock { flex: 0 0 auto; padding: 10px clamp(14px, calc(2.4vw / var(--ui-zoom, 1)), 36px) 12px;' in styles
assert 'min-height: 44px;' in styles.split('.remote-ai .ai-compose-row textarea {', 1)[1].split('}', 1)[0]
assert '.remote-ai .ai-thread { padding: 14px clamp(14px, calc(3vw / var(--ui-zoom, 1)), 48px); }' in styles

# Starred tools: icon-only, compact, left-glued and vertical drag only.
assert 'chart-pinned-tool__label' not in markets
assert '.chart-pinned-tool__label' not in styles
pinned = styles.split('.chart-pinned-tools {', 1)[1].split('}', 1)[0]
assert 'left: 10px;' in pinned and 'padding: 5px;' in pinned
action = styles.split('.chart-pinned-tool__action {', 1)[1].split('}', 1)[0]
assert 'width: 32px; height: 32px;' in action
# The palette floats over the plot on both axes; its position is persisted as a pair.
assert "pinnedDrag = {" in markets and "x: event.clientX" in markets and "y: event.clientY" in markets
assert "pinnedToolsContainer.style.left = `${Math.round(Math.max(0" in markets
assert "pinnedToolsContainer.style.top = `${Math.round(Math.max(0" in markets
assert "JSON.stringify({ left: pinnedToolsContainer.style.left, top: pinnedToolsContainer.style.top })" in markets

# Full screen chart: the market picker row (instrument + symbol + live dot) is
# hidden so the candles get its grid row.
head = styles.split('.chart-card--full > .chart-card__head {', 1)
assert len(head) == 2 and 'display: none' in head[1].split('}', 1)[0], 'full screen hides the market picker row'

print('OK — redundant panels removed, bold chart settings headings, phone-parity red released badge, the light editorial AI console, icon-only Y-drag starred tools, floating Target/Stop zone color rows, a grid-laid AI console with the cache bar in the composer chips, and no double-click jump on the chart')

# Position tools: the floating menu offers Target/Stop zone colors, mirroring the phone toolbar.
chart = (root / 'app/src/main/assets/remote/js/chart.js').read_text()
assert "label: 'Target color'" in markets and "label: 'Stop color'" in markets
assert "'aria-label': 'Target zone color'" in markets and "'aria-label': 'Stop zone color'" in markets
assert 'zoneFillOf(' in chart
assert "const keys = ['color', 'width', 'dash', 'fillColor', 'fillOpacity', 'channelWidth', 'targetColor', 'stopColor'];" in chart
screen = (root / 'app/src/main/java/com/pricealert/dossier/ui/markets/MarketsScreen.kt').read_text()
assert '"Target color"' in screen and '"Stop color"' in screen
assert 'onTargetColor' in screen and 'onStopColor' in screen
assert 'drawingTargetId' in screen and 'drawingStopId' in screen
stylekt = (root / 'app/src/main/java/com/pricealert/dossier/ui/markets/ChartStyle.kt').read_text()
assert 'val targetColor: String? = null' in stylekt and 'val stopColor: String? = null' in stylekt
routes = (root / 'app/src/main/java/com/pricealert/dossier/remote/FeatureRoutes.kt').read_text()
assert 'targetColor' in routes and 'stopColor' in routes
paint = (root / 'app/src/main/java/com/pricealert/dossier/ui/markets/PriceChart.kt').read_text()
assert 'drawing.targetColor' in paint and 'drawing.stopColor' in paint
# The AI console: messages stay inside a real scrolling stage, and the
# export/clear/wipe row lives in the composer chips with Daily Brief.
ai = (root / 'app/src/main/assets/remote/js/views/ai.js').read_text()
assert 'const cacheBar = el(' in ai
assert "cacheBar," in ai.split("el('div', { class: 'ai-dossier-chips' }", 1)[1]
assert "el('div', { class: 'ai-rail-foot' },\n          newChatButton))," in ai
assert "addEventListener('dblclick'" not in chart
