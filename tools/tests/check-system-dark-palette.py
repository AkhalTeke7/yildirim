#!/usr/bin/env python3
"""The OS may change appearance; the user's app palette still owns the content."""
from pathlib import Path
import re
import subprocess
import xml.etree.ElementTree as ET

root = Path(__file__).resolve().parents[2]
main = root / 'app/src/main'
style = ET.parse(main / 'res/values/themes.xml').find(".//style[@name='Theme.PriceAlertDossier']")
assert style.findtext("item[@name='android:forceDarkAllowed']") == 'false'
for skin, sheet, attr in [('Classic', 'dossier', 'theme'), ('Bento', 'bento', 'bento-theme')]:
    css = (main / f'assets/remote/styles/{sheet}.css').read_text()
    for name in ['day', 'night', 'navy', 'dawn']:
        rule = css.split(f"[data-{attr}='{name}'] {{", 1)[1].split('}', 1)[0]
        expected = 'light' if name == 'day' else 'dark'
        assert re.search(rf'color-scheme:\s*only {expected};', rule), (skin, name)

subprocess.run(['node', '--experimental-default-type=module', '--input-type=module', '-e', '''
import assert from 'node:assert/strict';
import { JSDOM } from 'jsdom';
import { applyCustomTheme, clearCustomTheme } from './app/src/main/assets/remote/js/theme-custom.js';
import { applyBentoTheme } from './app/src/main/assets/remote/js/bento/theme.js';
const { window } = new JSDOM();
Object.assign(globalThis, {window, document: window.document, CustomEvent: window.CustomEvent});
const root = document.documentElement;
const canonicalScheme = (value) => value.trim().split(/\\s+/).sort().join(' ');
for (const [bg, scheme] of [['#fafafa','only light'], ['#161616','only dark']]) {
    applyCustomTheme(bg, '#ef7525');
    assert.equal(canonicalScheme(root.style.colorScheme), canonicalScheme(scheme));
    clearCustomTheme();
    assert.equal(root.style.colorScheme, '');
    applyBentoTheme('custom', {background: bg, filled: '#ef7525'});
    assert.equal(canonicalScheme(root.style.colorScheme), canonicalScheme(scheme));
    applyBentoTheme('day');
    assert.equal(root.dataset.bentoTheme, 'day');
    assert.equal(root.style.colorScheme, '', 'preset CSS regains control after a custom theme');
}
'''], cwd=root, check=True)
print('OK — system darkening is disabled in the app theme; both web skins keep the chosen color scheme')
