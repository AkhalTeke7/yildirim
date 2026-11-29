#!/usr/bin/env python3
"""The web dossier sheet must be able to scroll its body.

`bentoSheet` (flows.js) mounts its repaint root as a `.b-stack` *inside* the
`.b-stack` that `openSheet` (kit.js) already wraps around the body, so the
dossier DOM is

    .b-sheet.b-dossier-sheet > .b-stack > .b-stack
        > .b-dossier--tiles > .b-dossier-body

Only the outer stack is a direct child, so a rule aimed at `> .b-stack`
leaves the inner one a plain grid box sized by its content. The article and
`.b-dossier-body` then grow to full content height, the body's
`overflow-y: auto` has nothing to overflow, and the sheet clips the lower
tiles (charts, notes, actions) with no way to reach them. The bounded height
has to be handed through every link of that chain.
"""
from pathlib import Path
import re

ROOT = Path(__file__).resolve().parents[2]
CSS = (ROOT / 'app/src/main/assets/remote/styles/bento.css').read_text()
KIT = (ROOT / 'app/src/main/assets/remote/js/bento/kit.js').read_text()
FLOWS = (ROOT / 'app/src/main/assets/remote/js/bento/flows.js').read_text()


def block(selector: str) -> str:
    match = re.search(re.escape(selector) + r'\s*\{([^}]*)\}', CSS)
    assert match, f'missing CSS rule: {selector}'
    return match.group(1)


def has(block_text: str, declaration: str) -> bool:
    return re.search(r'(?:^|;)\s*' + re.escape(declaration) + r'\s*;', block_text) is not None


# The nested stack really exists: openSheet wraps the body, bentoSheet nests
# its own root inside it. If either side stops doing this, revisit the chain
# below instead of letting it silently unscroll again.
assert "el('div', { class: 'b-stack' }, opts.body || null" in KIT, 'openSheet no longer wraps the body in .b-stack'
assert "el('div', { class: 'b-stack' })" in FLOWS, 'bentoSheet no longer mounts a nested .b-stack root'

inner = block('.b-sheet.b-dossier-sheet > .b-stack > .b-stack')
for declaration in ('display: flex', 'flex-direction: column', 'flex: 1 1 auto', 'min-height: 0', 'overflow: hidden'):
    assert has(inner, declaration), f'inner dossier stack loses the bounded height: {declaration}'

tiles = block('.b-sheet.b-dossier-sheet .b-dossier--tiles')
for declaration in ('display: flex', 'flex: 1 1 auto', 'min-height: 0'):
    assert has(tiles, declaration), f'dossier tiles break the height chain: {declaration}'

body = block('.b-sheet.b-dossier-sheet .b-dossier-body')
for declaration in ('grid-auto-rows: max-content', 'flex: 1 1 auto', 'min-height: 0', 'overflow-y: auto'):
    assert has(body, declaration), f'dossier body cannot scroll without clipping tiles: {declaration}'

grid = block('.b-dossier-grid')
assert has(grid, 'grid-auto-rows: max-content'), 'dossier tile grid must size rows to max-content'

print('OK — dossier sheet hands its bounded height through both stacks to the scrolling body')
