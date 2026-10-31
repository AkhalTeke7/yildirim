#!/usr/bin/env python3
"""Shared preset/assets/native-wiring source checks; not an Android render test."""
import json
from pathlib import Path
root = Path(__file__).resolve().parents[2]
assets = root / 'app/src/main/assets/remote'
data = json.loads((assets / 'share-presets.json').read_text())
assert (data['width'], data['height']) == (1440, 960)
assert len(data['images']) >= 3 and len(data['themes']) >= 5
for image in data['images']:
    assert image['src'].startswith('/images/share/')
    content = (assets / image['src'].lstrip('/')).read_bytes()
    assert content.startswith(b'\xff\xd8') and len(content) > 10_000

def lum(hexcode):
    values = [int(hexcode[i:i+2],16)/255 for i in (1,3,5)]
    return sum(w*(v/12.92 if v <= .04045 else ((v+.055)/1.055)**2.4) for w,v in zip([.2126,.7152,.0722],values))
for theme in data['themes']:
    for key in ['ink','muted','win','loss','be']:
        a,b = sorted([lum(theme[key]),lum(theme['bg'])])
        assert (b+.05)/(a+.05) >= 4.5, (theme['id'],key)
native = (root / 'app/src/main/java/com/pricealert/dossier/ui/journal/JournalShareCard.kt').read_text()
web = (assets / 'js/share-card.js').read_text()
assert 'remote/share-presets.json' in native and "fetch('/share-presets.json')" in web
assert 'asset://remote' in native
assert 'themeIndex' in native and 'Bitmap.createBitmap(1440, 960' in native
assert 'Intent.ACTION_SEND' in native and 'image/png' in native
assert 'selectedImage.isNotBlank() && rendered' not in native
assert 'navigator.canShare' in web and 'navigator.share' in web and 'toBlob' in web
assert 'api.post(' not in web and 'api.put(' not in web
journal = (assets / 'js/views/journal.js').read_text()
assert journal.count('onClick: () => openShareCard(trade)') == 2

import hashlib
assert len(data['characters']) == 11
for character in data['characters']:
    assert (assets / character['src'].lstrip('/')).read_bytes().startswith(b'\x89PNG\r\n\x1a\n')
assert 'selectedCharacter' in native and 'selectedChart' in native
assert 'characterSrc' in native and 'chartSrc' in native
assert 'selectedCharacter' in web and 'selectedChart' in web
assert 'RectF(860f, 150f, 1350f, 790f)' in native
assert '300, 155, true' in web

supplied = assets / 'images/share/characters/supplied-anime.png'
assert hashlib.sha256(supplied.read_bytes()).hexdigest() == '3d98e7ceef628e614bd0f3ed1a9fd8065f15d0a0e42894d71227ecb912b003cb'
expected = json.loads((root / 'tools/tests/share-artwork-hashes.json').read_text())
assert {Path(c['src']).name for c in data['characters']} == set(expected)
for name, digest in expected.items():
    assert hashlib.sha256((assets / 'images/share/characters' / name).read_bytes()).hexdigest() == digest, name
assert {p.name for p in (assets / 'images/share/characters').glob('*.png')} == set(expected), 'No generated character files should remain'
print('OK — eleven unchanged supplied artworks, no generated characters, shared palettes and independent chart/art wiring')
