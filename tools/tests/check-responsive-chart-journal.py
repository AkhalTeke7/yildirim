#!/usr/bin/env python3
"""Static guards complement responsive-chart-journal-browser.cjs's real layout checks."""
from pathlib import Path
root = Path(__file__).resolve().parents[2] / 'app/src/main/assets/remote/styles'
bento = (root / 'bento.css').read_text()
desktop = (root / 'bento-desktop.css').read_text()
chart = (root / 'dossier.css').read_text()
assert '.b-result-card:not(:has(.b-tile__spark)) { min-height: 0 !important' not in bento
assert '.b-workspace--journal.has-workspace-columns > .b-region--hero > .b-tile {' in desktop
canvas = chart.split('.chart canvas {', 1)[1].split('}', 1)[0]
assert 'position: absolute' in canvas, 'canvas bitmap must not grow its parent grid row'
split = chart.split(".chart-grid[data-layout='split-v'] {", 1)[1].split('}', 1)[0]
assert 'grid-template-rows: minmax(0, 1fr)' in split
assert ".chart-card:not(.chart-card--full) .chart-grid:not([data-layout='single']) { height: clamp(500px, calc(74vh / var(--ui-zoom, 1)), 980px); }" in chart
assert ".chart-card--full .chart-grid[data-layout='nine'] { grid-template-rows: repeat(5, minmax(0, 1fr)); }" in chart
assert 'scrollbar-width: none; padding: 6px 5px' in chart
assert ".chart-card--full .chart-grid[data-layout='split-v'] { grid-template-rows: minmax(0, 1fr); }" in chart
print('OK — empty journal height and chart resize-loop guards')
