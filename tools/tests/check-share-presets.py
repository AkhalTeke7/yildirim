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

THEME_KEYS = [
    'paper', 'card', 'border', 'ink', 'muted', 'body', 'win', 'winPill', 'winInk',
    'loss', 'lossPill', 'even', 'evenPill', 'chart', 'chartRule', 'chartLabel',
    'chartInk', 'chartEmpty',
]

# One paper stock per line in `CARD_THEMES`, so both renderers and this checker read
# the same table without a JSON round trip.
themes = {}
for line in web.splitlines():
    match = re.match(r"^  (\w+): \{ id: '(\w+)', label: '([^']+)', (.+?) \},$", line)
    if not match:
        continue
    tokens = dict(re.findall(r"(\w+): '(#[0-9A-Fa-f]{6})'", match.group(4)))
    theme_id = match.group(2)
    assert match.group(1) == theme_id, 'the stock key and its id must agree'
    themes[theme_id] = tokens

# No black stock: the user's artwork is black, so a dark card swallowed it. Every stock
# has to be paper — and the id can never come back as a silent sixth entry.
assert list(themes) == ['ink', 'oxblood', 'forest', 'slate'], list(themes)
assert not any('night' in theme_id or 'black' in theme_id for theme_id in themes), themes
for theme_id, tokens in themes.items():
    assert list(tokens) == THEME_KEYS, f'{theme_id} is missing a colour: {set(THEME_KEYS) - set(tokens)}'


def check_contrast(theme_id, tokens):
    """Every printed pair has to read on its own stock, not just on the default one."""
    for token in ('ink', 'muted', 'body', 'win', 'loss', 'even'):
        assert contrast(tokens[token], tokens['card']) >= 4.5, f'{theme_id}/{token} on card'
    for fg, bg in (('winInk', 'winPill'), ('loss', 'lossPill'), ('even', 'evenPill')):
        assert contrast(tokens[fg], tokens[bg]) >= 4.5, f'{theme_id}/{fg} pill'
    for token in ('chartLabel', 'chartInk', 'chartEmpty'):
        assert contrast(tokens[token], tokens['chart']) >= 4.5, f'{theme_id}/chart {token}'
    assert contrast(tokens['paper'], tokens['card']) >= 1.0


def luminance(hex_colour):
    channels = []
    for offset in (1, 3, 5):
        value = int(hex_colour[offset:offset + 2], 16) / 255
        channels.append(value / 12.92 if value <= 0.03928 else ((value + 0.055) / 1.055) ** 2.4)
    return 0.2126 * channels[0] + 0.7152 * channels[1] + 0.0722 * channels[2]


for theme_id, tokens in themes.items():
    check_contrast(theme_id, tokens)
    # A stock is a paper colour. Anything dark turns the artwork into a black rectangle.
    assert luminance(tokens['card']) > 0.6, f'{theme_id} is a dark stock, not paper'
    assert luminance(tokens['paper']) > 0.5, f'{theme_id} sits on dark paper'

# The app prints the same stocks. Same ids, same order, same hex values — a card that
# looked one way on the phone and another in the browser would be a lie.
kotlin_stocks = re.findall(
    r'stock\(\s*"(\w+)", "([^"]+)",\s*((?:0x[0-9A-Fa-f]+,\s*)+)\)', native
)
assert [entry[0] for entry in kotlin_stocks] == list(themes), [entry[0] for entry in kotlin_stocks]
for index, (stock_id, label, numbers) in enumerate(kotlin_stocks):
    values = [int(value, 16) for value in re.findall(r'0x([0-9A-Fa-f]+)', numbers)]
    assert len(values) == len(THEME_KEYS), f'{stock_id} has {len(values)} colours'
    expected = themes[stock_id]
    assert label == next(
        line.split("label: '")[1].split("'")[0] for line in web.splitlines()
        if f"id: '{stock_id}'," in line
    ), f'{stock_id} label drifted'
    for key, value in zip(THEME_KEYS, values):
        painted = value & 0xFFFFFF  # Kotlin carries the alpha too; the card colours are opaque
        assert f'#{painted:06X}' == expected[key].upper(), f'{stock_id}/{key} drifted between web and app'

# ------------------------------------------------------------------- geometry
geometry = dict(re.findall(r'(\w+): ([0-9.]+)', web.split('const BOX')[1].split('});')[0]))
kotlin = dict(re.findall(r'const val (\w+) = ([0-9.]+)f', native))
pairs = {
    'cardX': 'CARD_X', 'cardW': 'CARD_W', 'left': 'LEFT', 'contentW': 'CONTENT_W',
    'headerTop': 'HEADER_TOP', 'pairTop': 'PAIR_TOP', 'setupTop': 'SETUP_TOP', 'pillTop': 'PILL_TOP',
    'pnlLabelTop': 'PNL_LABEL_TOP', 'metaLabelTop': 'META_LABEL_TOP', 'metaTop': 'META_TOP',
    'commentLabelTop': 'NOTES_LABEL_TOP', 'commentTop': 'NOTES_TOP', 'chartTop': 'CHART_TOP',
    'chartHeight': 'CHART_HEIGHT', 'footerTop': 'FOOTER_TOP',
    'artW': 'ART_W', 'artH': 'ART_H',
}
for web_key, kotlin_key in pairs.items():
    assert web_key in geometry, f'web geometry is missing {web_key}'
    assert kotlin_key in kotlin, f'Kotlin geometry is missing {kotlin_key}'
    assert float(geometry[web_key]) == float(kotlin[kotlin_key]), f'{web_key}/{kotlin_key} drifted'
assert 'width: 1200' in web and 'height: 934' in web, 'web canvas size drifted'

# The chart panel must clear the footer and stay the tallest block on the card —
# that was the bug: a short strip cropped charts. The panel carries the chart
# alone: the "JOURNAL CHART · 1M" caption strip above it ate 46px of the tallest
# block for a label the setup line already prints, so both renderers lost it and
# the screenshot now covers the plate from edge to edge.
chart_top, chart_height = float(geometry['chartTop']), float(geometry['chartHeight'])
footer_top = float(geometry['footerTop'])
assert chart_top + chart_height <= footer_top, 'chart panel runs into the footer'
assert chart_height >= 340, 'chart panel shrank back to a band that crops charts'
assert chart_height >= float(geometry['pnlLabelTop']), 'chart panel should dominate the card'
assert 'chartStrip' not in geometry and 'CHART_STRIP' not in kotlin, 'the caption strip is gone from both renderers'
assert "text('JOURNAL CHART'" not in web and 'text("JOURNAL CHART"' not in native, (
    'the plate carries the chart alone'
)
assert 'const imageTop = BOX.chartTop;' in web and 'val imageTop = TradeCard.CHART_TOP' in native, (
    'the chart covers the whole plate on both surfaces'
)

# The chart fills its plate on both surfaces, and the plate is always the card's full
# width. Both other shapes were wrong in the user's hands: hugging the image left a small
# chart floating in the middle of the paper, and letterboxing it left the two black
# shoulders that were crossed out. There is no fit/fill switch: the card decides.
assert 'chartFit' not in web and 'wholeChart' not in native, 'the fit/fill switch is gone'
assert 'Whole chart' not in web and 'WHOLE CHART' not in native and 'FILL PANEL' not in native
assert 'function fillWidth(' in web and 'fitInside' not in web, 'the web renderer fills its plate'
assert 'fillWidth(x, chart, plateLeft, imageTop, plateWidth, imageHeight)' in web, (
    'the web chart is drawn over the whole plate'
)
assert 'const plateWidth = BOX.contentW;' in web and 'const plateLeft = BOX.left;' in web, (
    'the web plate is the card content box, never a box sized to the image'
)
# Canvas has three drawBitmap overloads and none of them takes a RectF as the *source*:
# the source rectangle is whole pixels. Handing it a RectF does not compile, which is a
# build away from here — so it is checked here.
assert 'val source = Rect(' in native, 'the bitmap source rectangle must be a Rect, not a RectF'
assert 'RectF(0f, sourceTop' not in native, (
    'drawBitmap(Bitmap, RectF, RectF, Paint) does not exist: the source is a Rect'
)
assert 'sourceTop.roundToInt()' in native and 'import kotlin.math.roundToInt' in native, (
    'the sub-pixel top is rounded into the whole-pixel source rectangle'
)
assert 'val plateWidth = TradeCard.CONTENT_W' in native and 'val plateLeft = TradeCard.LEFT' in native, (
    'the app plate is the card content box too'
)
assert 'chart.height * plateWidth / chart.width' in native and '(ih * width) / iw' in web, (
    'both renderers fill the plate width, so the price axis is never cropped and nothing is squashed'
)
assert 'minOf(drawn, slotHeight)' in native and 'Math.min(drawn, height)' in web, (
    'both keep the middle of a screenshot taller than the band'
)
plate_block = web.split('// 5 — journal chart plate', 1)[1].split('// 6 — footer', 1)[0]
assert 'plateWidth = BOX.contentW' in plate_block, (
    'the plate width may not depend on the screenshot'
)

# The artwork's multiply happens on the pixels, against the card's own colour — not with a
# PorterDuff.Mode.MULTIPLY xfermode. PorterDuff's multiply is [Sa * Da, Sc * Dc]: where the
# layer is transparent, which is the whole of the faded left and bottom edge, it *erases*
# the card instead of leaving it alone. That is the dark rectangle with a hard edge the app
# printed where the browser printed a drawing melting into the paper.
assert 'PorterDuff.Mode.MULTIPLY' not in native.split('private fun inkArtwork(', 1)[1], (
    'the erasing multiply may not come back: the layer is multiplied on the pixels'
)
assert 'fun inkArtwork(source: Bitmap, width: Int, height: Int, paper: Int): Bitmap' in native, (
    'the artwork layer is multiplied into the card colour it is drawn over'
)
assert 'lifted * cardRed / 255' in native and 'lifted * cardBlue / 255' in native, (
    'both renderers multiply the same way: lifted ink × the card'
)
assert 'inkArtwork(source, TradeCard.ART_W.toInt(), TradeCard.ART_H.toInt(), colors.card)' in native, (
    'and the card colour passed in is the one the artwork sits on'
)
ink = native.split('private fun inkArtwork(', 1)[1].split('\n}', 1)[0]
assert 'PorterDuffXfermode' in ink and 'Mode.DST_IN' in ink, (
    'the fades still carve the layer\'s alpha — without that the artwork has a hard edge'
)
assert 'x.globalCompositeOperation = \'multiply\'' in web, (
    'the browser keeps its alpha-aware multiply'
)

# Both dialogs list the stocks, in the same order, and both scroll their catalogs
# sideways — a grid of 11 artworks grew past the dialog and pushed tiles off screen.
assert 'Card stock' in web and 'CARD STOCK' in native, 'the stock picker is on both dialogs'
assert 'Object.values(CARD_THEMES)' in web and 'TradeCard.themes.forEach' in native
assert 'share-card-photos share-card-characters' in web, 'the artwork is one row in the dialog'
sheet = (assets / 'styles/dossier.css').read_text()
assert 'scroll-snap-type: x mandatory' in sheet, 'the artwork row snaps as it is swiped'
assert '.share-card-photos {' in sheet and 'display: flex' in sheet.split('.share-card-photos {')[1].split('}')[0], (
    'the catalog is a scrolling strip, not a grid that grows past the dialog'
)
assert '.share-card-characters .share-card-photo { width: 116px; }' in sheet, (
    'every artwork tile is the same size, so a tall piece cannot overflow'
)
assert 'object-fit: cover' in sheet.split('.share-card-photo img {')[1].split('}')[0]
assert 'horizontalScroll(rememberScrollState())' in native, 'the app swipes its rows too'

# A third-party chart is relayed by the phone. Drawing a cross-origin <img> taints the
# card's canvas, and a tainted canvas cannot be exported — that was "This external
# image cannot be exported". Nothing may load an image without readable bytes again.
assert '/api/journal/image?url=' in web, 'the browser asks the phone for a link it cannot read'
assert 'return await loadImageElement(src, crossOrigin)' not in web, (
    'no image may be drawn straight from a cross-origin URL: it taints the canvas'
)
assert 'crossOrigin' not in web.split('function loadImageElement', 1)[1].split('}', 1)[1], (
    'the plain <img> fallback must not ask for a CORS load either'
)
assert 'function isRemoteLink(' in web, 'cross-origin links are recognised before loading'
relay = web.split('if (isRemoteLink(src)) {', 1)[1].split('throw failed(', 1)[0]
assert 'await fetch(api.url(' in relay, 'the relay goes through the phone, with the token'
assert 'fromBlob(relayed)' in relay, 'and the answer is drawn from blob bytes'
assert 'This external image cannot be exported' not in web, 'the dead-end message is gone'
feature_routes = (root / 'app/src/main/java/com/pricealert/dossier/remote/FeatureRoutes.kt').read_text()
assert 'get("image") {' in feature_routes, 'the phone serves that relay'
assert 'ContentType.Image.PNG' in feature_routes and 'decodeJournalImage(' in feature_routes, (
    'it re-encodes what it fetched as PNG, so the browser never sees third-party bytes'
)
assert 'RELAYED_IMAGE_PIXELS' in feature_routes, 'and bounds the size of what it relays'
assert 'startsWith("http://", true)' in feature_routes, 'only http(s) links are relayed'

# Saving is a first-class action in the app, next to sharing.
assert 'Save image' in native and 'saveShareImage(context, image)' in native
assert 'MediaStore.Images.Media.EXTERNAL_CONTENT_URI' in native, 'the app saves into the gallery'
assert 'IS_PENDING' in native, 'and does it without ever showing a half-written file'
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
# Stocks are a fixed printed set, not a free colour picker and never a background photo.
assert 'CARD_THEMES' in web and 'input type="color"' not in web
assert 'presets.themes' not in web and 'getJSONArray("themes")' not in native
assert 'COLOR PICKER' not in native and 'FULL CARD BACKGROUND' not in native

# ------------------------------------------------------------- shared wording
for label in ('YILDIRIM / JOURNAL', 'REALIZED PNL', 'NOTES', 'JOURNAL CHART', 'TRADE DOSSIER', 'NO CHART ATTACHED'):
    assert label in web and label in native, f'{label} is not on both cards'
for field in ('STRATEGIES', 'TAGS', 'ENTRY', 'EXIT'):
    assert f"'{field}'" in web and f'"{field}"' in native, f'{field} meta cell is not shared'
assert 'BOS retest' not in web and 'STOIC' not in web, 'No demo trade values'

# ------------------------------------------------------------------- the font
assert (root / 'app/src/main/res/font/vazirmatn_regular.ttf').read_bytes().startswith(b'\x00\x01\x00\x00')
assert '"vazirmatn.ttf" to R.font.vazirmatn_variable' in (root / 'app/src/main/java/com/pricealert/dossier/remote/ServerRoutes.kt').read_text()
assert "url('/fonts/vazirmatn.ttf')" in (assets / 'styles/dossier.css').read_text()
assert 'vazirmatn_variable' in (root / 'app/src/main/java/com/pricealert/dossier/ui/theme/Type.kt').read_text()
assert 'R.font.vazirmatn_regular' in native

# --------------------------------------------------- the whole card, in the preview
# The card was always complete; the *preview* was not. At the dialog's full width the
# 1200x934 card is taller than the window it is shown in, so its bottom edge — the last
# of the chart and the footer — sat below the fold and the card had to be scrolled to be
# believed. Both surfaces now fit the preview to the room they have and keep the frame.
css = (assets / 'styles/dossier.css').read_text()
preview = css.split('.share-card-preview canvas {', 1)[1].split('}', 1)[0]
assert 'max-height' in preview, 'the preview is capped, so the whole card is on screen'
assert 'width: auto' in preview and 'max-width: 100%' in preview, (
    'the canvas keeps its own frame instead of being stretched to the dialog'
)
assert 'justify-items: center' in css.split('.share-card-preview {', 1)[1].split('}', 1)[0]
native_preview = native.split('rendered?.let { bitmap ->', 1)[1].split('?: Box(', 1)[0]
assert 'heightIn(max = cap)' in native_preview and 'aspectRatio(' in native_preview, (
    'the app fits the preview to the screen the same way'
)
assert 'TradeCard.PREVIEW_SHARE' in native_preview, (
    'PREVIEW_SHARE lives in TradeCard, so the preview must name it that way inside the dialog'
)
assert native.count('PREVIEW_SHARE') - native.count('TradeCard.PREVIEW_SHARE') == 1, (
    'the only bare PREVIEW_SHARE in the file is its own declaration'
)
assert 'screenHeightDp' in native_preview, (
    'and the room it fits into is the screen it is on'
)
assert 'ContentScale.FillWidth' not in native, 'filling the width is what put half of it below the fold'

# --------------------------------------------------------------- reachability
journal = (assets / 'js/views/journal.js').read_text()
assert journal.count('onClick: () => openShareCard(trade)') == 2
print(
    'OK — paper card manifest, eleven unchanged artworks, four paper stocks (no black) '
    'mirrored in both renderers, a full-width chart plate, a taint-free image relay, matched '
    'geometry/wording, a gallery save in the app and Vazirmatn wiring'
)
