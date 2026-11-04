#!/usr/bin/env python3
"""Run with Pillow installed. Supplied mark must remain byte-identical and untinted."""
from pathlib import Path
import hashlib
import xml.etree.ElementTree as ET
from PIL import Image
root = Path(__file__).resolve().parents[2] / 'app/src/main'
mark = root / 'res/drawable-nodpi/ic_brand_mark.png'
assert hashlib.sha256(mark.read_bytes()).hexdigest() == 'cb459af7b59e04fab059058de346fb8bc2e2a6e5832d7850f0d81e55a8580351'
source = Image.open(mark).convert('RGBA')
expected = Image.new('RGBA', source.size, 'white')
expected.alpha_composite(source)
logo = Image.open(root / 'res/drawable-nodpi/ic_app_logo.png').convert('RGBA')
assert logo.tobytes() == expected.tobytes(), 'Only the white background may be added'
for name, size in [('app-icon.png', 512), ('favicon-32.png', 32), ('favicon-192.png', 192), ('apple-touch-icon.png', 180)]:
    icon = Image.open(root / 'assets/remote/images' / name)
    assert icon.size == (size, size)
    assert icon.convert('RGB').getpixel((0, 0)) == (255, 255, 255)
for density, size in [('mdpi',84), ('hdpi',126), ('xhdpi',168), ('xxhdpi',252), ('xxxhdpi',336)]:
    sampled = Image.open(root / f'res/drawable-{density}/ic_app_launcher_art.png').convert('RGBA')
    assert sampled.size == (size, size)
    assert sampled.tobytes() == source.resize((size,size), Image.Resampling.LANCZOS).tobytes()
ns = '{http://schemas.android.com/apk/res/android}'
foreground = ET.parse(root / 'res/drawable/ic_app_adaptive_foreground.xml').getroot().find('item')
assert all(foreground.get(ns+side) == '12dp' for side in ['left','top','right','bottom'])
assert foreground.find('bitmap').get(ns+'src') == '@drawable/ic_app_launcher_art'
for name in ['ic_launcher', 'ic_launcher_round']:
    adaptive = ET.parse(root / f'res/mipmap-anydpi-v26/{name}.xml').getroot()
    assert adaptive.find('foreground').get(ns+'drawable') == '@drawable/ic_app_adaptive_foreground'
    assert adaptive.find('monochrome') is None, 'Do not offer a themed replacement for the original artwork'
assert ET.parse(root / 'res/drawable/ic_launcher_background.xml').getroot().find('solid').get(ns+'color') == '#FFFFFF'
# Small notification icons intentionally remain Android-compatible monochrome vectors.
assert ET.parse(root / 'res/drawable/ic_launcher_foreground.xml').getroot().tag == 'vector'
print('OK — original foreground hash, exact white compositing, icon sizes and adaptive resources')
