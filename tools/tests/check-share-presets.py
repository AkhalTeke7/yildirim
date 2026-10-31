#!/usr/bin/env python3
"""Shared preset/assets/native-wiring source checks; not an Android render test."""
import json
from pathlib import Path
root = Path(__file__).resolve().parents[2]
assets = root / 'app/src/main/assets/remote'
data = json.loads((assets / 'share-presets.json').read_text())
assert (data['width'], data['height']) == (1080, 1440)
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
assert 'themeIndex' in native and 'val height = 1440' in native
assert 'Intent.ACTION_SEND' in native and 'image/png' in native
assert 'selectedImage.isNotBlank() && rendered' not in native
assert 'navigator.canShare' in web and 'navigator.share' in web and 'toBlob' in web
assert 'api.post(' not in web and 'api.put(' not in web
journal = (assets / 'js/views/journal.js').read_text()
assert journal.count('onClick: () => openShareCard(trade)') == 2
print('OK — shared nature assets, five contrast-safe palettes, real-data native/web share wiring and no browser trade writes')
