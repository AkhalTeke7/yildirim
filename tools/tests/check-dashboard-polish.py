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
assert '.remote-ai { display: flex; flex-direction: column; height: calc(100dvh - 62px); min-height: 560px; overflow: hidden; }' in styles
rail = styles.split('.remote-ai .ai-rail { display: flex; flex-direction: column;', 1)[1].split('}', 1)[0]
assert 'align-items: stretch' in rail
assert '.remote-ai .ai-rail-head {' in styles and '.remote-ai .ai-rail-count' in styles
assert '.remote-ai .ai-skill-new {' in styles and '.remote-ai .ai-newchat {' in styles
assert '.remote-ai .ai-cache-bar' in styles and '.remote-ai .ai-cache-btn' in styles
assert '.remote-ai .ai-sheet-head__rune' in styles and '.remote-ai .ai-hero-kicker' in styles
assert '.ai-prompt::after' in styles
assert '.remote-ai .ai-composer-dock { flex: 0 0 auto; padding: 10px clamp(14px, 2.4vw, 36px) 12px;' in styles
assert 'min-height: 44px;' in styles.split('.remote-ai .ai-compose-row textarea {', 1)[1].split('}', 1)[0]
assert '.remote-ai .ai-thread { padding: 14px clamp(14px, 3vw, 48px); }' in styles

# Starred tools: icon-only, compact, left-glued and vertical drag only.
assert 'chart-pinned-tool__label' not in markets
assert '.chart-pinned-tool__label' not in styles
pinned = styles.split('.chart-pinned-tools {', 1)[1].split('}', 1)[0]
assert 'left: 10px;' in pinned and 'padding: 5px;' in pinned
action = styles.split('.chart-pinned-tool__action {', 1)[1].split('}', 1)[0]
assert 'width: 32px; height: 32px;' in action
assert 'const PINNED_LEFT_PX = 10;' in markets
assert 'pinnedDrag = { id: event.pointerId, y: event.clientY, top: box.top };' in markets
assert 'pinnedToolsContainer.style.left = `${PINNED_LEFT_PX}px`;' in markets
assert 'JSON.stringify({ top: pinnedToolsContainer.style.top })' in markets

# Full screen chart: the market picker row (instrument + symbol + live dot) is
# hidden so the candles get its grid row.
head = styles.split('.chart-card--full > .chart-card__head {', 1)
assert len(head) == 2 and 'display: none' in head[1].split('}', 1)[0], 'full screen hides the market picker row'

print('OK — redundant panels removed, bold chart settings headings, phone-parity red released badge, the light editorial AI console and icon-only Y-drag starred tools')
