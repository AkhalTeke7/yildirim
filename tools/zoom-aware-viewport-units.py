#!/usr/bin/env python3
"""Make the dashboard stylesheets follow the UI scale: viewport units / --ui-zoom.

`js/ui-scale.js` scales a television's document with a CSS `zoom` on the root
element. Zoom multiplies every px of the stylesheet — and every `vh`/`vw`/`dvh`
too, because those resolve against the window and are then zoomed. A panel that
was exactly one screen tall (`min-height: 100dvh`) becomes two screens tall, and
a `100vw` scrim scrolls sideways. So every viewport unit is divided by the same
factor the script publishes as `--ui-zoom` (1 on an unscaled screen, so the
value is unchanged there):

    min-height: 100dvh;            →   min-height: calc(100vh / var(--ui-zoom, 1));
                                       min-height: calc(100dvh / var(--ui-zoom, 1));

The `vh` line before a `dvh`/`svh`/`lvh` one is a fallback for the television
browsers that predate those units (Chromium 108): a declaration they cannot
parse is dropped whole, and the rule above it keeps the panel its height. A
hand-written `vh`/`dvh` pair that is already there is recognised and not
doubled.

Declarations are found by tokenising — comments and strings are opaque, blocks
nest — never line by line: a multi-line `max-height: min(calc(100dvh - 76px),
900px)` has to keep being one declaration, and a comment that mentions `74vh`
is prose, not a declaration. Idempotent: a wrapped unit is recognised and left
alone.

    python3 tools/zoom-aware-viewport-units.py [--check] [name ...]
"""
from __future__ import annotations

import argparse
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1] / 'app/src/main/assets/remote/styles'
DEFAULT_FILES = ['bento.css', 'bento-desktop.css', 'dossier.css', 'ai-console.css', 'ui-style.css']

# A length with an optional sign: `100dvh`, `.5vw`, `-9vw`. Not matched inside
# an identifier or a longer number (`x-9vw`, `1.5vw`'s tail).
NUMBER = r'-?\d*\.?\d+'
UNIT = re.compile(rf'(?<![\w.-])({NUMBER})(d|s|l)?(vh|vw|vmin|vmax)(?![\w-])')
WRAPPED = re.compile(r'/\s*var\(--ui-zoom')
DYNAMIC = re.compile(rf'(?<![\w.-])({NUMBER})(?:d|s|l)vh(?![\w-])')
PLACEHOLDER = re.compile('\x00(\\d+)\x00')
PROPERTY = re.compile(r'^\s*(-{0,2}[A-Za-z_][\w-]*)\s*:')


def wrap(match: re.Match) -> str:
    return f'calc({match.group(0)} / var(--ui-zoom, 1))'


def static_fallback(declaration: str) -> str | None:
    """The same declaration with `dvh`/`svh`/`lvh` spelled `vh`, or None."""
    if not DYNAMIC.search(declaration):
        return None
    fallback = DYNAMIC.sub(lambda m: m.group(1) + 'vh', declaration)
    return None if fallback == declaration else fallback


def transform(text: str) -> tuple[str, int]:
    out: list[str] = []
    segment: list[str] = []
    opaque: list[str] = []
    changed = 0
    # The declaration emitted just before the pending one, inside the same block.
    previous_property: str | None = None
    previous_static = False
    i, n = 0, len(text)

    def keep_opaque(chunk: str) -> None:
        opaque.append(chunk)
        segment.append(f'\x00{len(opaque) - 1}\x00')

    def restore(body: str) -> str:
        return PLACEHOLDER.sub(lambda m: opaque[int(m.group(1))], body)

    def flush() -> None:
        nonlocal changed, previous_property, previous_static
        body = ''.join(segment)
        segment.clear()
        stripped = body.strip()
        prop = PROPERTY.match(stripped) if stripped else None
        property_name = prop.group(1).lower() if prop else None
        if not stripped or ':' not in stripped or stripped.startswith('@') or property_name is None:
            out.append(restore(body))
            previous_property, previous_static = None, False
            return
        if not UNIT.search(body) or WRAPPED.search(body):
            # already wrapped (or a value with the factor spelled out): keep
            out.append(restore(body))
            previous_property, previous_static = property_name, False
            return
        leading = body[:len(body) - len(body.lstrip())]
        indent = leading.split('\n')[-1] if '\n' in leading else leading
        declaration = UNIT.sub(wrap, body.lstrip())
        fallback = static_fallback(declaration)
        # `height: 70vh; height: 70dvh;` already carries its own fallback.
        if fallback is not None and previous_property == property_name and previous_static:
            fallback = None
        changed += 1
        if fallback is None:
            out.append(restore(leading + declaration))
            previous_property, previous_static = property_name, not DYNAMIC.search(declaration)
            return
        separator = '\n' if '\n' in leading else ' '
        out.append(restore(leading + fallback + ';' + separator + indent + declaration))
        previous_property, previous_static = property_name, False

    while i < n:
        ch = text[i]
        if text.startswith('/*', i):
            end = text.find('*/', i + 2)
            end = n if end < 0 else end + 2
            keep_opaque(text[i:end])
            i = end
            continue
        if ch in '"\'':
            j = i + 1
            while j < n and text[j] != ch:
                j += 2 if text[j] == '\\' else 1
            keep_opaque(text[i:j + 1])
            i = j + 1
            continue
        if ch == ';':
            flush()
            out.append(';')
            i += 1
            continue
        if ch == '{':
            flush()
            out.append('{')
            previous_property, previous_static = None, False
            i += 1
            continue
        if ch == '}':
            # The last declaration of a block may omit its semicolon; it is
            # kept that way, so an untouched rule is byte-for-byte unchanged.
            flush()
            out.append('}')
            previous_property, previous_static = None, False
            i += 1
            continue
        segment.append(ch)
        i += 1
    flush()
    return ''.join(out), changed


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument('--check', action='store_true', help='report instead of writing')
    parser.add_argument('paths', nargs='*', help='stylesheet names under styles/, default the dashboard set')
    args = parser.parse_args()
    names = args.paths or DEFAULT_FILES
    dirty = 0
    for name in names:
        path = ROOT / name
        original = path.read_text(encoding='utf-8')
        updated, count = transform(original)
        if updated != original:
            dirty += 1
            verb = 'would be rewritten' if args.check else 'rewritten'
            print(f'{name}: {count} declaration(s) {verb}')
            if not args.check:
                path.write_text(updated, encoding='utf-8')
    if args.check:
        return 1 if dirty else 0
    return 0


if __name__ == '__main__':
    sys.exit(main())
