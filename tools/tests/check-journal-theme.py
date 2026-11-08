#!/usr/bin/env python3
"""The Journal's own chrome must follow the theme, and its segments must read.

Reported: the Live / Backtest / All switch and the "+ New journal" row "were not
consistent with the theme", and a new journal's form was not either. The cause was
literal: the track painted itself with two hexes copied from the Night palette
(`#1B241F` for the pill, `#9CA69E` for its idle labels). Night looked right; Day,
Dawn and Navy kept a dark unthemed blob in the middle of a light page, and a
custom theme — which only sets custom properties — could never reach it at all.

The rules this file enforces, because they are the ones that were broken:

  1. **No literal colour in the journal's chrome.** Every value comes from a
     theme token (`--bg`, `--panel`, `--muted`, `--filled`, `--on-filled`, …), so
     all four palettes and any custom theme repaint it for free.
  2. **The active segment uses the filled pair** (`--filled` / `--on-filled`), not
     a hard-coded light-on-dark or dark-on-light choice. That pair is the one the
     app already guarantees has a readable label.
  3. **The idle segment reads.** The track is a shallow tint of the page, so a
     `--muted` label on it must still clear 3:1 (large/secondary text floor).
     A deeper tint looks "designed" and quietly drops under it — which is exactly
     what the first version of this fix did (2.98:1 on a light page).
  4. **A new journal is a real row**, not a bare input dropped under the heading:
     the create form has a surface, a hairline and a radius like every other card.
  5. **A strategy is one capsule** holding its name and its own delete action, not
     a chip plus a second floating round button.

Contrast is computed for the four presets *and* for representative custom themes,
because the custom path derives its own `--filled`, and a mid-lightness pick used
to leave every filled control at ~4.3:1.
"""
import json
import re
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
CSS = ROOT / "app/src/main/assets/remote/styles/dossier.css"
JOURNAL_JS = ROOT / "app/src/main/assets/remote/js/views/journal.js"
CUSTOM_JS = ROOT / "app/src/main/assets/remote/js/theme-custom.js"
CUSTOM_KT = ROOT / "app/src/main/java/com/pricealert/dossier/ui/theme/CustomPalette.kt"

failures = []


def check(name, condition, detail=""):
    if condition:
        print(f"  OK    {name}")
    else:
        failures.append(name)
        print(f"  FAIL  {name}" + (f" — {detail}" if detail else ""))


# --------------------------------------------------------------- colour maths
def lum(hex_color):
    rgb = [int(hex_color[i:i + 2], 16) / 255 for i in (0, 2, 4)]
    rgb = [c / 12.92 if c <= 0.04045 else ((c + 0.055) / 1.055) ** 2.4 for c in rgb]
    return sum(c * w for c, w in zip(rgb, [0.2126, 0.7152, 0.0722]))


def contrast(fg, bg):
    lo, hi = sorted([lum(fg), lum(bg)])
    return (hi + 0.05) / (lo + 0.05)


def mix(a, b, weight_a):
    """CSS `color-mix(in srgb, a <weight_a>, b)`: weight_a of `a`, the rest `b`."""
    t = 1 - weight_a
    out = []
    for i in (0, 2, 4):
        out.append(round(int(a[i:i + 2], 16) * (1 - t) + int(b[i:i + 2], 16) * t))
    return "".join(f"{max(0, min(255, c)):02x}" for c in out)


stylesheet = CSS.read_text()
# Comments describe the old bug (and quote its hexes); strip them before scanning.
live_css = re.sub(r"/\*.*?\*/", "", stylesheet, flags=re.S)
journal_js = JOURNAL_JS.read_text()

# ------------------------------------------------------------------ the tokens
print("journal: the scope bar is painted by the theme, not by a palette")
scope_start = live_css.index(".journal-scope-bar {")
scope_block = live_css[scope_start:scope_start + 3000].split(".journal-export-scope")[0]
literals = re.findall(r"#[0-9A-Fa-f]{3,8}\b", scope_block)
check(
    "no literal colour in the scope bar or the create row",
    not literals,
    f"found {literals} — Night's hexes on a Day page",
)
for token in ("var(--filled)", "var(--on-filled)", "var(--panel)", "var(--muted)"):
    check(f"the scope bar uses {token}", token in scope_block)

check(
    "the active segment is the theme's filled pair",
    re.search(r"\.journal-scope__track \.chip\.chip--active[^{]*\{[^}]*background:\s*var\(--filled\)", scope_block, re.S) is not None
    or "background: var(--filled)" in scope_block,
    "a fixed light-on-dark choice leaves the pill dark on the Day theme",
)

print("\njournal: a new journal is a row, not a bare input")
check(
    "the create row has a surface and a hairline",
    re.search(r"\.journal-scope__create\s*\{[^}]*border:\s*1px solid var\(--line\)", scope_block, re.S) is not None,
)
check(
    "an empty create row takes no space",
    ".journal-scope__create-wrap:not(:empty)" in scope_block,
    "the wrapper used to reserve a margin whether or not it held a form",
)

print("\njournal: a strategy is one capsule with its own delete action")
check("there is a .strategy-chip rule", ".strategy-chip {" in live_css)
check("the journal renders .strategy-chip", "class: 'strategy-chip'" in journal_js)
check(
    "the name and its delete action live in the same element",
    "strategy-chip__name" in journal_js and "iconButton('trash'" in journal_js,
)
check(
    "the scope track markup matches its stylesheet",
    "class: 'journal-scope__track'" in journal_js,
    "the styles were written for __track while the JS shipped __chips",
)

# ------------------------------------------------- contrast, preset + custom
print("\njournal: the segment labels stay readable in every theme")


def preset_block(name):
    return stylesheet.split(f"[data-theme='{name}'] {{", 1)[1].split("}", 1)[0]


def token_of(block, name):
    match = re.search(rf"--{name}:\s*#([0-9A-Fa-f]{{6}})", block)
    return match.group(1) if match else None


for theme in ("night", "day", "dawn", "navy"):
    block = preset_block(theme)
    bg, bone, muted = token_of(block, "bg"), token_of(block, "bone"), token_of(block, "muted")
    filled, on_filled = token_of(block, "filled"), token_of(block, "on-filled")
    if theme == "navy":  # navy keeps --filled in its own block; --on-filled too
        pass
    # The track is mix(--bg 92%, --bone 8%): CSS `color-mix(in srgb, A 92%, B)`.
    track = mix(bg, bone, 0.92)
    idle = contrast(muted, track)
    active = contrast(on_filled, filled)
    check(f"{theme}: idle segment label on the track ≥ 3:1", idle >= 3.0, f"{idle:.2f}:1")
    check(f"{theme}: active segment label ≥ 4.5:1", active >= 4.5, f"{active:.2f}:1")

# The custom path is JavaScript (and its Kotlin twin); sample it directly.
node_test = r"""
import { deriveCustomTheme, contrastRatio, mixHex } from '__THEME_CUSTOM_JS__';
const cases = [
  ['#F5F1E8', '#7C5CFF'], ['#F5F1E8', '#888888'], ['#F5F1E8', '#FFD400'],
  ['#0A0A0A', '#FFFFFF'], ['#0A0A0A', '#666666'], ['#121614', '#E8E0C7'],
  ['#071725', '#2DD4BF'], ['#F5F1E8', '#141413'],
];
const out = [];
for (const [bg, filled] of cases) {
  const d = deriveCustomTheme(bg, filled);
  // Mirror `color-mix(in srgb, var(--bg) 92%, var(--bone))`:
  // mixHex(a, b, t) = a·(1−t) + b·t, so start at bone and travel 92% to bg.
  const track = mixHex(d['--bone'], d['--bg'], 0.92);
  out.push({
    bg, filled,
    idle: contrastRatio(d['--muted'], track),
    active: contrastRatio(d['--on-filled'], d['--filled']),
    standsOut: contrastRatio(d['--filled'], d['--bg']),
  });
}
console.log(JSON.stringify(out));
""".replace('__THEME_CUSTOM_JS__', CUSTOM_JS.as_posix())

try:
    raw = subprocess.run(
        ["node", "--input-type=module", "-e", node_test],
        capture_output=True, text=True, check=True, timeout=120,
    ).stdout
    samples = json.loads(raw)
except Exception as error:  # node is required for the custom-theme samples
    samples = []
    failures.append("could not sample the custom theme through node")
    print(f"  FAIL  could not sample the custom theme through node — {error}")

for sample in samples:
    label = f"custom {sample['bg']}/{sample['filled']}"
    check(f"{label}: idle label on the track ≥ 3:1", sample["idle"] >= 3.0, f"{sample['idle']:.2f}:1")
    check(f"{label}: filled control label ≥ 4.5:1", sample["active"] >= 4.5, f"{sample['active']:.2f}:1")
    check(f"{label}: the filled control still stands out", sample["standsOut"] >= 2.0, f"{sample['standsOut']:.2f}:1")

# The Kotlin twin must carry the same guarantee, or the phone's buttons diverge.
custom_kt = CUSTOM_KT.read_text()
check(
    "the phone's custom theme enforces the same label contrast",
    "contrastRatio(ink, filled) < 4.5f" in custom_kt,
    "a mid-lightness fill leaves every filled button under AA",
)

if failures:
    print(f"\nFAILED — {len(failures)} check(s): " + "; ".join(failures))
    sys.exit(1)
print("\nOK — the journal's scope bar, create row and strategies follow every theme, "
      "and no segment or filled control loses its label")
