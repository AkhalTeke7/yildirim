#!/usr/bin/env python3
"""Custom Bento palettes must come out the same on the phone and in the browser.

A custom page is two hex colours; everything else — the five tile voices, the
checklist's three extra styles, mint, gold, the ink — is derived. The two
platforms each carry a derivation, so a change to one is invisible in the other
until the two pages are seen side by side: the browser used to rotate the
action colour's hue while the phone mixed each voice's kit colour, which turned
#C9FF36 into a violet of #2abc1a on the page and #98a489 on the phone.

This guard reads the constants out of `BentoPalette.kt`, re-derives the palette
with the same arithmetic, runs the browser's `deriveBentoTheme` through Node,
and asserts every shared token matches. It also pins the empty-state art
geometry, where a too-weak `.b-empty__art .b-flower` rule had been letting both
satellites grow to the main mark's 116 px on every page except Alerts.

    python3 tools/tests/check-bento-custom-parity.py

No Android SDK, browser or npm package is needed beyond a `node` on PATH.
"""
from __future__ import annotations

import json
import re
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]


def read(rel: str) -> str:
    return (ROOT / rel).read_text(encoding="utf-8")


def hex_to_rgb(value: str) -> tuple[int, int, int]:
    value = value.lstrip("#")
    return tuple(int(value[i:i + 2], 16) for i in (0, 2, 4))


def to_hex(rgb) -> str:
    return "#" + "".join(f"{max(0, min(255, round(channel))):02x}" for channel in rgb)


def luminance(value: str) -> float:
    channels = []
    for raw in hex_to_rgb(value):
        c = raw / 255
        channels.append(c / 12.92 if c <= 0.03928 else ((c + 0.055) / 1.055) ** 2.4)
    return 0.2126 * channels[0] + 0.7152 * channels[1] + 0.0722 * channels[2]


def contrast(a: str, b: str) -> float:
    hi, lo = sorted((luminance(a), luminance(b)), reverse=True)
    return (hi + 0.05) / (lo + 0.05)


def mix(a: str, b: str, t: float) -> str:
    left, right = hex_to_rgb(a), hex_to_rgb(b)
    return to_hex([x * (1 - t) + y * t for x, y in zip(left, right)])


def best_ink(surface: str, light: str = "#f7f4ff", dark: str = "#101018") -> str:
    return light if contrast(light, surface) >= contrast(dark, surface) else dark


def kotlin_voices() -> dict[str, tuple[str, float]]:
    """The mix constants, read from the phone so this guard cannot drift from it."""
    source = read("app/src/main/java/com/pricealert/dossier/ui/theme/BentoPalette.kt")
    body = source.split("private fun bentoCustom(", 1)[1].split("\n}", 1)[0]
    pairs = re.findall(
        r"val (\w+) = mix\(action, Color\(0xFF([0-9A-Fa-f]{6})\), ([\d.]+)f\)", body
    )
    named = {name: ("#" + value.lower(), float(weight)) for name, value, weight in pairs}
    # `navyTile` is the shell's name for the `--navy` token.
    if "navyTile" in named:
        named["navy"] = named["navyTile"]
    return named


def phone_palette(background: str, action: str) -> dict[str, str]:
    voices = kotlin_voices()
    out = {name: mix(action, toward, weight) for name, (toward, weight) in voices.items()}
    out["ink"] = best_ink(background)
    for name in ("violet", "plum", "teal", "navy", "rose", "rust", "slate", "olive"):
        out[f"on_{name}"] = best_ink(out[name], "#ffffff", "#101018")

    def title_tint(card: str) -> str:
        step = 0.30
        while step <= 0.96:
            candidate = mix(card, "#ffffff", step)
            if contrast(candidate, card) >= 4.7:
                return candidate
            step += 0.04
        return "#ffffff"

    for token, source in (("ck_mint", "teal"), ("ck_sky", "navy"), ("ck_blush", "plum"),
                          ("ck_peach", "rust"), ("ck_lilac", "slate"), ("ck_lime", "olive")):
        out[token] = title_tint(out[source])
    return out


TOKENS = {
    "violet": "--violet", "plum": "--plum", "teal": "--teal", "navy": "--navy",
    "rose": "--rose", "rust": "--rust", "slate": "--slate", "olive": "--olive",
    "mint": "--mint", "gold": "--gold", "ink": "--ink",
    "on_violet": "--on-violet", "on_plum": "--on-plum", "on_teal": "--on-teal",
    "on_navy": "--on-navy", "on_rose": "--on-rose", "on_rust": "--on-rust",
    "on_slate": "--on-slate", "on_olive": "--on-olive",
    "ck_mint": "--ck-mint", "ck_sky": "--ck-sky", "ck_blush": "--ck-blush",
    "ck_peach": "--ck-peach", "ck_lilac": "--ck-lilac", "ck_lime": "--ck-lime",
}

# Two pairs: the Night defaults, and a light page with a pale action, which is
# where the old hue-rotation recipe drifted furthest.
PAIRS = [("#0b0a10", "#c9ff36"), ("#f2f8f2", "#a28fff")]


def browser_palettes() -> list[dict[str, str]]:
    script = """
import { deriveBentoTheme } from './app/src/main/assets/remote/js/bento/theme.js';
const pairs = JSON.parse(process.argv[1]);
console.log(JSON.stringify(pairs.map(([bg, action]) => deriveBentoTheme(bg, action))));
"""
    result = subprocess.run(
        ["node", "--input-type=module", "-e", script, json.dumps(PAIRS)],
        cwd=ROOT, capture_output=True, text=True, check=False,
    )
    if result.returncode != 0:
        sys.exit(f"node could not derive the browser palette:\n{result.stderr.strip()}")
    return json.loads(result.stdout)


def check_palettes() -> int:
    voices = kotlin_voices()
    if len(voices) < 9:
        sys.exit(f"only found {len(voices)} voice constants in BentoPalette.kt; the guard would pass vacuously")
    browser = browser_palettes()
    failures = 0
    for (background, action), derived in zip(PAIRS, browser):
        phone = phone_palette(background, action)
        for native, token in TOKENS.items():
            want = phone.get(native)
            got = str(derived.get(token, "")).lower()
            if want is None:
                continue
            if got != want:
                failures += 1
                print(f"  {background}/{action}  {token:<12} web {got or '(missing)':<9} phone {want}")
    return failures


def check_empty_state_geometry() -> int:
    """The satellites are sized by the same selector strength as the main mark."""
    css = read("app/src/main/assets/remote/styles/bento.css")
    # Rules may wrap over several lines, so match through newlines. The comments
    # between them explain the geometry and must not end the search early.
    flat = re.sub(r"/\*.*?\*/", "", css, flags=re.S)
    rules = dict(re.findall(r"(\.[\w-]+(?: [.\w-]+)*)\s*\{([^}]*)\}", flat))
    art = rules.get(".b-empty__art", "")
    main = rules.get(".b-empty__art .b-empty__main", "")
    sat_a = rules.get(".b-empty__art .b-empty__sat--a", "")
    sat_b = rules.get(".b-empty__art .b-empty__sat--b", "")
    failures = 0
    if "width: 116px" not in main:
        failures += 1
        print("  .b-empty__art .b-empty__main is not the 116 px mark")
    for name, rule, size in (("--a", sat_a, 40), ("--b", sat_b, 26)):
        if f"width: {size}px" not in rule:
            failures += 1
            print(f"  .b-empty__art .b-empty__sat{name} is not {size} px")
    if "172px" not in art:
        failures += 1
        print("  .b-empty__art is not the 172 px box")
    # A bare `.b-empty__sat` width would win on specificity over the art-scoped
    # rule above, which is exactly the bug: assert the unscoped one has no width.
    for line in css.splitlines():
        if re.match(r"\s*\.b-empty__sat(--[ab])?\s*\{", line) and "width" in line:
            failures += 1
            print(f"  unscoped satellite rule sets a width: {line.strip()}")
    return failures


def main() -> None:
    failures = check_palettes()
    failures += check_empty_state_geometry()
    if failures:
        sys.exit(
            f"FAIL — {failures} custom-palette / empty-state disagreement(s) between "
            "the phone and the browser"
        )
    print(f"OK — custom Bento palettes match the phone across {len(TOKENS)} tokens "
          f"({len(PAIRS)} pairs) and every empty state uses the phone's 116/40/26 geometry")


if __name__ == "__main__":
    main()
