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

# Released news: only the small badge takes a soft red tint.
assert "pill('Released', 'pill--released')" in news
released = styles.split('.news-event--released .news-event__title .pill--released {', 1)[1].split('}', 1)[0]
assert 'color-mix(in srgb, var(--red) 14%, transparent)' in released
assert 'var(--red);' in released

# AI console: smaller chrome, taller chat stage. The final cascade wins.
assert '.remote-ai { display: flex; flex-direction: column; height: calc(100dvh - 140px); min-height: 560px; overflow: hidden; }' in styles
assert 'min-height: 44px;' in styles.split('.remote-ai .ai-rail { display: flex; flex-direction: row;', 1)[1].split('}', 1)[0]
assert '.remote-ai .ai-skill-list { display: flex; flex-direction: row; flex-wrap: nowrap; align-items: center; overflow-x: auto; overflow-y: hidden; flex: 1 1 0; min-width: 0; max-height: 48px; padding: 2px; }' in styles
assert '.remote-ai .ai-composer-dock { padding: 10px 14px; }' in styles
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

print('OK — redundant panels removed, bold chart settings headings, released badge tint, compact AI chrome and icon-only Y-drag starred tools')
