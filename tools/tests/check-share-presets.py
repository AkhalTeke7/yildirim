#!/usr/bin/env python3
"""Shared trade-card source checks; not an Android render or browser pixel test.

Guards the things both renderers must agree on: the manifest, the artwork bytes,
the palette contrast, the card geometry and the wording printed on the card.
"""
import hashlib
import json
import re
from pathlib import Path

root = Path(__file__).resolve().parents[2]
assets = root / 'app/src/main/assets/remote'
data = json.loads((assets / 'share-presets.json').read_text())

# ------------------------------------------------------------------- manifest
assert (data['width'], data['height']) == (1200, 934)
assert 'themes' not in data and 'images' not in data, 'Colour themes and full-card backgrounds are gone'
artwork = data['artwork']
assert len(artwork) == 11
for item in artwork:
    assert item['src'].startswith('/images/share/characters/')
    assert (assets / item['src'].lstrip('/')).read_bytes().startswith(b'\x89PNG\r\n\x1a\n')
assert any(item['label'] == 'Levi' for item in artwork), 'The anime artwork is the Levi entry'
assert not any('your artwork' in item['label'].lower() for item in artwork), 'No own-artwork entry'
expected = json.loads((root / 'tools/tests/share-artwork-hashes.json').read_text())
assert {Path(a['src']).name for a in artwork} == set(expected)
for name, digest in expected.items():
    assert hashlib.sha256((assets / 'images/share/characters' / name).read_bytes()).hexdigest() == digest, name
assert {p.name for p in (assets / 'images/share/characters').glob('*.png')} == set(expected), 'No generated character files should remain'
assert not list((assets / 'images/share').glob('*.jpg')), 'The three nature backgrounds were removed'


# -------------------------------------------------------------------- palette
def lum(hexcode):
    values = [int(hexcode[i:i + 2], 16) / 255 for i in (1, 3, 5)]
    return sum(w * (v / 12.92 if v <= .04045 else ((v + .055) / 1.055) ** 2.4)
               for w, v in zip([.2126, .7152, .0722], values))


def contrast(a, b):
    low, high = sorted([lum(a), lum(b)])
    return (high + .05) / (low + .05)


web = (assets / 'js/share-card.js').read_text()
native = (root / 'app/src/main/java/com/pricealert/dossier/ui/journal/JournalShareCard.kt').read_text()

colours = dict(re.findall(r"^\s*(\w+): '(#[0-9A-Fa-f]{6})'", web, re.M))
assert {'paper', 'card', 'ink', 'muted', 'body', 'win', 'winPill', 'loss', 'lossPill', 'even', 'evenPill', 'chartInk'} <= set(colours)
for token in ('ink', 'muted', 'body', 'win', 'loss', 'even'):
    assert contrast(colours[token], colours['card']) >= 4.5, token
for fg, bg in (('winInk', 'winPill'), ('loss', 'lossPill'), ('even', 'evenPill')):
    assert contrast(colours[fg], colours[bg]) >= 4.5, f'{fg} pill'
assert contrast(colours['chartLabel'], colours['chart']) >= 4.5, 'chart strip label'
assert contrast(colours['chartInk'], colours['chart']) >= 4.5, 'chart strip caption'
assert contrast(colours['chartEmpty'], colours['chart']) >= 4.5, 'empty chart label'

# ------------------------------------------------------------------- geometry
geometry = dict(re.findall(r'(\w+): ([0-9.]+)', web.split('const BOX')[1].split('});')[0]))
kotlin = dict(re.findall(r'const val (\w+) = ([0-9.]+)f', native))
pairs = {
    'cardX': 'CARD_X', 'cardW': 'CARD_W', 'left': 'LEFT', 'contentW': 'CONTENT_W',
    'headerTop': 'HEADER_TOP', 'pairTop': 'PAIR_TOP', 'setupTop': 'SETUP_TOP', 'pillTop': 'PILL_TOP',
    'pnlLabelTop': 'PNL_LABEL_TOP', 'metaLabelTop': 'META_LABEL_TOP', 'metaTop': 'META_TOP',
    'commentLabelTop': 'NOTES_LABEL_TOP', 'commentTop': 'NOTES_TOP', 'chartTop': 'CHART_TOP',
    'chartHeight': 'CHART_HEIGHT', 'chartStrip': 'CHART_STRIP', 'footerTop': 'FOOTER_TOP',
    'artW': 'ART_W', 'artH': 'ART_H',
}
for web_key, kotlin_key in pairs.items():
    assert web_key in geometry, f'web geometry is missing {web_key}'
    assert kotlin_key in kotlin, f'Kotlin geometry is missing {kotlin_key}'
    assert float(geometry[web_key]) == float(kotlin[kotlin_key]), f'{web_key}/{kotlin_key} drifted'
assert 'width: 1200' in web and 'height: 934' in web, 'web canvas size drifted'

# The chart panel must clear the footer, and the visible chart strip has to stay
# the tallest block on the card — that was the bug: a short strip cropped charts.
chart_top, chart_height = float(geometry['chartTop']), float(geometry['chartHeight'])
chart_strip = float(geometry['chartStrip'])
footer_top = float(geometry['footerTop'])
assert chart_top + chart_height <= footer_top, 'chart panel runs into the footer'
assert chart_height >= 320, 'chart panel shrank back to a band that crops charts'
assert chart_height - chart_strip >= 260, 'chart image strip is too short to show a chart'
assert chart_height >= float(geometry['pnlLabelTop']), 'chart panel should dominate the card'
assert 'chartFit' in web and 'wholeChart' in native, 'chart fit toggle is not in both renderers'
assert "chartFit === 'fill' ? cover : contain" in web, 'web should fit the whole chart by default'
assert 'containBitmap(canvas, chart, area)' in native, 'app should fit the whole chart by default'
assert 'Whole chart' in web and 'WHOLE CHART' in native, 'chart fit toggle wording drifted'
assert (data['width'], data['height']) == (1200, 934)

# --------------------------------------------------------------------- wiring
assert 'remote/share-presets.json' in native and "fetch('/share-presets.json')" in web
assert "'artwork'" in native or 'getJSONArray("artwork")' in native
assert 'asset://remote' in native
assert 'Bitmap.createBitmap(TradeCard.WIDTH, TradeCard.HEIGHT' in native
assert 'Intent.ACTION_SEND' in native and 'image/png' in native
assert 'navigator.canShare' in web and 'navigator.share' in web and 'toBlob' in web
assert 'api.post(' not in web and 'api.put(' not in web
# The upload picker is gone from both dialogs: the catalog is the only source.
assert 'customArtwork' not in web and "type: 'file'" not in web, 'No file picker on the web dialog'
assert 'GetContent' not in native and 'Choose artwork' not in native, 'No file picker in the app dialog'
assert 'themes' not in web and 'Color only' not in web and 'presets.images' not in web, 'No colour/background picker on the web'
assert 'CARD COLORS' not in native and 'FULL CARD BACKGROUND' not in native and 'getJSONArray("themes")' not in native, 'No colour/background picker in the app'

# ------------------------------------------------------------- shared wording
for label in ('YILDIRIM / JOURNAL', 'REALIZED PNL', 'NOTES', 'JOURNAL CHART', 'TRADE DOSSIER', 'NO CHART ATTACHED'):
    assert label in web and label in native, f'{label} is not on both cards'
for field in ('STRATEGIES', 'TAGS', 'ENTRY', 'EXIT'):
    assert f"'{field}'" in web and f'"{field}"' in native, f'{field} meta cell is not shared'
assert 'BOS retest' not in web and 'STOIC' not in web, 'No demo trade values'

# ------------------------------------------------------------------- the font
assert (root / 'app/src/main/res/font/vazirmatn_regular.ttf').read_bytes().startswith(b'\x00\x01\x00\x00')
assert '"vazirmatn.ttf" to R.font.vazirmatn_regular' in (root / 'app/src/main/java/com/pricealert/dossier/remote/ServerRoutes.kt').read_text()
assert "url('/fonts/vazirmatn.ttf')" in (assets / 'styles/dossier.css').read_text()
assert 'vazirmatn_regular' in (root / 'app/src/main/java/com/pricealert/dossier/ui/theme/Type.kt').read_text()
assert 'R.font.vazirmatn_regular' in native

# --------------------------------------------------------------- reachability
journal = (assets / 'js/views/journal.js').read_text()
assert journal.count('onClick: () => openShareCard(trade)') == 2
print('OK — paper card manifest, eleven unchanged artworks, contrast-checked palette, matched geometry/wording and Vazirmatn wiring')
