#!/usr/bin/env python3
"""Static guards for the compact dashboard polish pass."""
from pathlib import Path
import re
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

# Released news: the badge matches the phone — soft positive tint, full-round radius (app parity).
assert "pill('Released', 'pill--released')" in news
released = styles.split('.news-event--released .pill--released {', 1)[1].split('}', 1)[0]
assert 'color-mix(in srgb, var(--up) 14%, transparent)' in released
assert 'border-radius: 999px' in released
assert 'color: var(--up);' in released

# AI console: the reference's light editorial sheet — vertical skill rail, serif hero, dock.
# (viewport units are divided by the UI scale; see tools/zoom-aware-viewport-units.py)
ai_grid = styles.split('.remote-ai { display: grid;', 1)[1].split('}', 1)[0]
for token in ('grid-template-columns: clamp(232px, calc(23vw / var(--ui-zoom, 1)), 292px) minmax(0, 1fr)',
              'grid-template-rows: auto minmax(0, 1fr)',
              'height: calc(var(--ui-viewport-height, calc(100vh / var(--ui-zoom, 1))) - var(--topbar-h, 62px))',
              'min-height: min(560px, calc(var(--ui-viewport-height, calc(100vh / var(--ui-zoom, 1))) - var(--topbar-h, 62px)))',
              'overflow: hidden'):
    assert token in ai_grid, token
assert '.remote-ai .ai-sheet-head { grid-column: 1 / -1; }' in styles
assert '.ai-tools .ai-cache-btn' in styles and '.ai-tools__section' in styles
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

print('OK — redundant panels removed, bold chart settings headings, phone-parity positive released badge, the light editorial AI console, icon-only Y-drag starred tools, floating Target/Stop zone color rows, a grid-laid AI console with the history controls in the AI tools sheet, and no double-click jump on the chart')

# Position tools: the floating menu offers Target/Stop zone colors, mirroring the phone toolbar.
chart = (root / 'app/src/main/assets/remote/js/chart.js').read_text()
assert "label: 'Target color'" in markets and "label: 'Stop color'" in markets
assert "chartColorPicker('Target zone color'" in markets and "chartColorPicker('Stop zone color'" in markets
assert 'zoneFillOf(' in chart
assert "ctx.fillStyle = zoneFillOf(d.targetColor, '#22a86d')" in chart
assert "ctx.fillStyle = zoneFillOf(d.stopColor, '#e34f57')" in chart
assert "trace.outcome === 'stop' ? '#e34f57'" in chart and "trace.outcome === 'target' ? '#22a86d'" in chart
style_keys = re.search(r"const keys = \[(.*?)\];", chart)
assert style_keys and all(f"'{key}'" in style_keys.group(1) for key in (
    'color', 'width', 'dash', 'fillColor', 'fillOpacity', 'channelWidth', 'targetColor', 'stopColor'))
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
assert 'drawRect(targetZoneColor.copy(alpha = zoneAlpha)' in paint
assert 'drawRect(stopZoneColor.copy(alpha = zoneAlpha)' in paint
assert 'PositionOutcome.STOP -> riskDefault' in paint and 'PositionOutcome.TARGET -> rewardDefault' in paint
# The AI console: messages stay inside a real scrolling stage, and the
# export/clear/wipe row lives in the composer chips with Daily Brief.
ai = (root / 'app/src/main/assets/remote/js/views/ai.js').read_text()
assert "const exportButton = el('button'," in ai and "class: 'ai-cache-btn'" in ai
assert "const wipeButton = el('button'," in ai and "class: 'ai-cache-btn ghost danger'" in ai
tools_sheet = ai.split('function toolsSheet()', 1)[1].split('// Full-bleed light sheet', 1)[0]
assert "sectionLabel(null, 'History')" in tools_sheet and 'exportButton, wipeButton' in tools_sheet
assert "button('AI tools'" in ai
assert "el('div', { class: 'ai-rail-foot' },\n          newChatButton))," in ai
assert "addEventListener('dblclick'" not in chart
