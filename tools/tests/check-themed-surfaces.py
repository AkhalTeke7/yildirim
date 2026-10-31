#!/usr/bin/env python3
"""Surface pairs must match across platforms and pass WCAG AA text contrast."""
import re
from pathlib import Path
root = Path(__file__).resolve().parents[2]
source = (root / 'app/src/main/java/com/pricealert/dossier/ui/theme/Color.kt').read_text()
stylesheet = (root / 'app/src/main/assets/remote/styles/dossier.css').read_text()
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
print('OK — all four themes: surface parity and button/card/PnL/label/danger contrast')
