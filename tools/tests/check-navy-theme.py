#!/usr/bin/env python3
"""Theme parity and text-contrast regressions; no Android SDK required."""
import re
from pathlib import Path
root = Path(__file__).resolve().parents[2]
colors = (root / 'app/src/main/java/com/pricealert/dossier/ui/theme/Color.kt').read_text(encoding="utf-8")
navy = colors.split('val NavyPalette = DossierColors(', 1)[1].split('\n)', 1)[0]
css = (root / 'app/src/main/assets/remote/styles/dossier.css').read_text(encoding="utf-8").split("[data-theme='navy'] {", 1)[1].split('}', 1)[0]
fields = dict(re.findall(r'(\w+) = Color\(0xFF([0-9A-F]{6})\)', navy))
for field in ['bg', 'panel', 'panel2', 'bone', 'muted', 'dim', 'red', 'up', 'accent', 'onAccent']:
    token = {'panel2': 'panel-2', 'onAccent': 'on-accent'}.get(field, field)
    assert re.search(r'--' + token + r':\s*#' + fields[field], css, re.I), field

def luminance(hexcolor):
    channels = [int(hexcolor[i:i+2], 16) / 255 for i in (0, 2, 4)]
    linear = [c / 12.92 if c <= .04045 else ((c + .055) / 1.055) ** 2.4 for c in channels]
    return sum(a * b for a, b in zip(linear, [.2126, .7152, .0722]))
for fg, bg in [('bone', 'bg'), ('bone', 'panel'), ('muted', 'panel'), ('onAccent', 'accent'), ('red', 'panel'), ('up', 'panel')]:
    a, b = sorted([luminance(fields[fg]), luminance(fields[bg])])
    assert (b + .05) / (a + .05) >= 4.5, (fg, bg)
assert fields['red'] != fields['accent'] != fields['up']
assert 'ThemeMode.NAVY -> NavyPalette' in (root / 'app/src/main/java/com/pricealert/dossier/ui/theme/Theme.kt').read_text(encoding="utf-8")
assert "'navy'" in (root / 'app/src/main/assets/remote/js/app.js').read_text(encoding="utf-8")
print('OK — Navy palette parity, theme registration and text contrast')
