#!/usr/bin/env python3
"""Surface pairs must match across platforms and pass WCAG AA text contrast."""
import re
from pathlib import Path
root = Path(__file__).resolve().parents[2]
source = (root / 'app/src/main/java/com/pricealert/dossier/ui/theme/Color.kt').read_text(encoding="utf-8")
stylesheet = (root / 'app/src/main/assets/remote/styles/dossier.css').read_text(encoding="utf-8")
def lum(color):
    rgb = [int(color[i:i+2], 16) / 255 for i in (0,2,4)]
    rgb = [x / 12.92 if x <= .04045 else ((x + .055) / 1.055) ** 2.4 for x in rgb]
    return sum(x*y for x,y in zip(rgb, [.2126,.7152,.0722]))
def contrast(fg,bg):
    a,b = sorted([lum(fg),lum(bg)])
    return (b+.05)/(a+.05)
for name in ['Night','Day','Dawn','Navy']:
    native = source.split(f'val {name}Palette = DossierColors(',1)[1].split('\n)',1)[0]
    values = dict(re.findall(r'(\w+) = Color\(0xFF([0-9A-F]{6})\)',native))
    if name == 'Night':
        assert values['filled'] == values['feature'] == 'FFFFFF'
    if name == 'Day':
        assert values['filled'] == values['feature'] == '141413'
    css = stylesheet.split(f"[data-theme='{name.lower()}'] {{",1)[1].split('}',1)[0]
    for field in ['filled','onFilled','feature','onFeature','featureUp','featureDown']:
        token = re.sub(r'[A-Z]',lambda m:'-'+m[0].lower(),field)
        assert re.search(r'--'+token+r':\s*#'+values[field],css,re.I), (name,field)
    for fg,bg in [('onFilled','filled'),('onFeature','feature'),('featureUp','feature'),('featureDown','feature')]:
        ratio = contrast(values[fg],values[bg])
        assert ratio >= 4.5,(name,fg,bg,ratio)
    # Secondary card labels render at .75 alpha; verify the composited colour too.
    fg,bg = values['onFeature'],values['feature']
    blended = ''.join(f'{round(int(fg[i:i+2],16)*.75+int(bg[i:i+2],16)*.25):02x}' for i in (0,2,4))
    assert contrast(blended,bg) >= 4.5,(name,'muted card label')
    assert contrast(values.get('onDanger','FFFFFF'),values['red']) >= 4.5,(name,'danger button')
# ------------------------------------------------------------------ status pills
# A status pill ("NEW YORK SESSION", "OPEN", "NOT READY") is an opaque tint of its
# own state on the panel with the strongest text colour on it. It used to be a wash
# of the hairline colour with `muted` writing: a grey box with grey text, ~3:1 on the
# day palette — unreadable, which is exactly what the user reported twice.
def blend(base, tone, amount):
    return ''.join(
        f'{round(int(base[i:i+2], 16) * (1 - amount) + int(tone[i:i+2], 16) * amount):02x}'
        for i in (0, 2, 4)
    )


for name in ['Night', 'Day', 'Dawn', 'Navy']:
    native = source.split(f'val {name}Palette = DossierColors(', 1)[1].split('\n)', 1)[0]
    values = dict(re.findall(r'(\w+) = Color\(0xFF([0-9A-F]{6})\)', native))
    bone, panel2 = values['bone'], values['panel2']
    assert contrast(bone, panel2) >= 4.5, (name, 'pill on panel-2')
    for tone, amount in (('up', .16), ('red', .16), ('bone', .12)):
        ratio = contrast(bone, blend(panel2, values[tone], amount))
        assert ratio >= 4.5, (name, f'pill tinted {tone}', round(ratio, 2))

badge = stylesheet.split('.session-badge {', 1)[1].split('}', 1)[0]
assert 'var(--panel-2)' in badge and 'var(--bone)' in badge, 'the badge is opaque panel + bone text'
assert 'line-faint' not in badge and 'var(--muted)' not in badge, 'the grey wash is gone'
state = stylesheet.split('.session-state {', 1)[1].split('}', 1)[0]
assert 'var(--panel-2)' in state and 'var(--bone)' in state, 'the OPEN/CLOSED pill too'
assert 'line-faint' not in state and 'var(--muted)' not in state
verdict = stylesheet.split('.checklist-verdict {', 1)[1].split('}', 1)[0]
assert 'var(--bone)' in verdict and 'line-faint' not in verdict, 'and the READY verdict'
for tone in ('up', 'red', 'bone', 'muted'):
    assert f'.session-badge--{tone} ' in stylesheet, f'the badge carries a {tone} tone'

# The app draws the same pill from the same rule, with no translucent wash anywhere.
sessions = (root / 'app/src/main/java/com/pricealert/dossier/ui/sessions/SessionsScreen.kt').read_text(encoding="utf-8")
assert 'private fun StatusPill(' in sessions, 'one pill composable, used by clock and rows'
assert sessions.count('StatusPill(') >= 3, 'both the clock pill and the row pill use it'
assert 'line.copy(alpha = 0.55f)' not in sessions and 'line.copy(alpha = 0.5f)' not in sessions, (
    'no pill may be a transparent wash of the hairline colour'
)
pill = sessions.split('private fun StatusPill(', 1)[1].split('\n}', 1)[0]
assert 'mix(palette.panel2, tone, 0.16f)' in pill and 'palette.bone' in pill, (
    'the pill blends its tone into panel-2 and writes in bone'
)
sessions_js = (root / 'app/src/main/assets/remote/js/views/sessions.js').read_text(encoding="utf-8")
assert 'badgeTone(view.overlap.tone)' in sessions_js, 'the web badge wears the same tone'
assert 'line-faint' not in sessions_js

print('OK — all four themes: surface parity, button/card/PnL/label/danger contrast, '
      'and every status pill readable in every theme')
