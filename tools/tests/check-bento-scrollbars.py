#!/usr/bin/env python3
"""Keep the shared, theme-aware Bento scrollbar available to every workspace."""
from pathlib import Path
root = Path(__file__).resolve().parents[2] / 'app/src/main/assets/remote'
html = (root / 'bento.html').read_text()
css = (root / 'styles/bento-scrollbars.css').read_text()
base = (root / 'styles/bento.css').read_text()
assert '/styles/bento-scrollbars.css' in html
assert 'html::-webkit-scrollbar, *::-webkit-scrollbar' in css
assert 'width: 9px;' in css and 'height: 9px;' in css
assert '*::-webkit-scrollbar-button' in css and 'display: none;' in css
assert 'var(--ink-soft)' in css and 'var(--accent)' in css
assert 'scrollbar-color:' in css and 'scrollbar-width: thin;' in css
assert '(forced-colors: active)' in css
assert '.b-scroll-x::-webkit-scrollbar { display: none; }' in base
print('OK — shared Bento scrollbar and hidden-rail fallback')
