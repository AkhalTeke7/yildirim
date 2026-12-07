#!/usr/bin/env python3
"""Rewrite `xs.at(-1)` to `xs[xs.length - 1]` in the remote dashboard modules.

`Array.prototype.at` arrived in Chromium 92, and a television browser is often
older than that: on the living-room set the chart died with
`snapshot.candles?.at is not a function`. The bracket form reads the same on
every engine. Identifier bases are rewritten mechanically; member bases with
optional chaining keep their short-circuit. The two expression bases are listed
by hand. Idempotent: a second run changes nothing.

    python3 tools/rewrite-array-at.py [--check]
"""
from __future__ import annotations

import argparse
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1] / 'app/src/main/assets/remote/js'
SIMPLE_OPTIONAL = re.compile(r'(?<![\w$.\]])([A-Za-z_$][\w$]*)\?\.at\((-?\d+)\)')
SIMPLE = re.compile(r'(?<![\w$.\]])([A-Za-z_$][\w$]*)\.at\((-?\d+)\)')
MEMBER = re.compile(r'([A-Za-z_$][\w$]*(?:\.[A-Za-z_$][\w$]*)+)\?\.at\((-?\d+)\)')
MEMBER_PLAIN = re.compile(r'(?<![\w$.\]])([A-Za-z_$][\w$]*(?:\.[A-Za-z_$][\w$]*)+)\.at\((-?\d+)\)')
EXPRESSIONS = {
    "[...document.querySelectorAll('.modal-backdrop')].at(-1) !== backdrop":
        "backdrops[backdrops.length - 1] !== backdrop",
    "String(pair.symbol || '').split(':').at(-1)":
        "symbolParts[symbolParts.length - 1]",
}
PREAMBLES = {
    'ui.js': (
        "    if (event.defaultPrevented || backdrops[backdrops.length - 1] !== backdrop) return;",
        "    const backdrops = [...document.querySelectorAll('.modal-backdrop')];\n"
        "    if (event.defaultPrevented || backdrops[backdrops.length - 1] !== backdrop) return;",
    ),
    'bento/market-instrument.js': (
        "  const ticker = symbolParts[symbolParts.length - 1].replace(",
        "  const symbolParts = String(pair.symbol || '').split(':');\n"
        "  const ticker = symbolParts[symbolParts.length - 1].replace(",
    ),
}


def bracket(base: str, raw: str) -> str:
    value = int(raw)
    return str(value) if value >= 0 else f'{base}.length - {-value}'


def index(base: str, raw: str) -> str:
    return f'{base}[{bracket(base, raw)}]'


def rewrite(text: str) -> tuple[str, int]:
    count = 0

    def simple_optional(match: re.Match) -> str:
        nonlocal count
        count += 1
        base = match.group(1)
        return f'{base}?.[{bracket(base, match.group(2))}]'

    def simple(match: re.Match) -> str:
        nonlocal count
        count += 1
        return index(match.group(1), match.group(2))

    def member(match: re.Match) -> str:
        nonlocal count
        count += 1
        base = match.group(1)
        return f'{base}?.[{bracket(base, match.group(2))}]'

    def member_plain(match: re.Match) -> str:
        nonlocal count
        count += 1
        base = match.group(1)
        return index(base, match.group(2))

    for old, new in EXPRESSIONS.items():
        if old in text:
            text = text.replace(old, new)
            count += 1
    text = SIMPLE_OPTIONAL.sub(simple_optional, text)
    text = MEMBER.sub(member, text)
    text = MEMBER_PLAIN.sub(member_plain, text)
    text = SIMPLE.sub(simple, text)
    return text, count


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument('--check', action='store_true', help='fail instead of writing')
    args = parser.parse_args()
    changed = 0
    leftover = []
    for path in sorted(ROOT.rglob('*.js')):
        relative = path.relative_to(ROOT).as_posix()
        original = path.read_text(encoding='utf-8')
        updated, count = rewrite(original)
        preamble = PREAMBLES.get(relative)
        if preamble and preamble[1] not in updated:
            if preamble[0] in updated:
                updated = updated.replace(preamble[0], preamble[1])
                count += 1
        if re.search(r'\.at\(', updated):
            leftover.append(relative)
        if updated != original:
            changed += count
            if args.check:
                print(f'{relative}: {count} Array.prototype.at call(s) would be rewritten')
            else:
                path.write_text(updated, encoding='utf-8')
                print(f'{relative}: rewrote {count}')
    if leftover:
        print('left for a human: ' + ', '.join(leftover))
        return 1
    if args.check and changed:
        return 1
    return 0


if __name__ == '__main__':
    sys.exit(main())
