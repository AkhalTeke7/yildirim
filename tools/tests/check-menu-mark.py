#!/usr/bin/env python3
"""The menu is one artwork: the supplied seal, drawn identically by the browser and the phone.

The menu button stopped being "three lines on a badge". The design in use is a
sixteen-lobed seal — a 240-point, four-fold-symmetric outline on the artwork's own
64-unit box — filled with the palette's *accent* and printed with three ink bars
(five units wide, round caps, the third one shorter). It is one drawing, and it
is the same drawing on the handset and in both Bento documents.

That "same drawing" is what this guard is for. The web kit keeps the outline in
`js/bento/icons.js` (`MENU_SEAL`, `MENU_BARS`) and the phone keeps it in
`BentoGlyphs.kt` (`MENU_SEAL_D`, `MENU_BARS_D`); the two are compared after
whitespace normalisation, so the phone can never drift into a recoloured or
re-traced menu. It also checks the things that made the artwork what it is:

  * the colours are tokens (`--accent` / `--on-accent`, `accent` / `onAccent`),
    never the literal `#C8FF35` / `#141319` — Dawn and Navy own different action
    colours and a fixed lime would be the one mark that ignores them;
  * the menu is short-circuited before the badge on both platforms, because the
    seal *is* the badge (no flower behind a flower);
  * every menu button asks for the mark (the phone's circle button at a size
    that fills the circle, the web header at 28, the desktop header at 22);
  * Classic keeps its own line glyph — this is a Bento change, not a shared one.

The pixels come from `tools/tests/menu-mark.mjs`, which renders the web mark in
jsdom and measures the seal: 240 points, symmetric, inside the box.

Run: python3 tools/tests/check-menu-mark.py
"""
from __future__ import annotations

import re
import shutil
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
ICONS_JS = ROOT / "app/src/main/assets/remote/js/bento/icons.js"
KIT_JS = ROOT / "app/src/main/assets/remote/js/bento/kit.js"
DESKTOP_JS = ROOT / "app/src/main/assets/remote/js/bento/desktop.js"
GLYPHS_KT = ROOT / "app/src/main/java/com/pricealert/dossier/ui/bento/BentoGlyphs.kt"
DESIGN_KT = ROOT / "app/src/main/java/com/pricealert/dossier/ui/bento/BentoDesign.kt"
CLASSIC_JS = ROOT / "app/src/main/assets/remote/js/ui.js"
CLASSIC_KT = ROOT / "app/src/main/java/com/pricealert/dossier/ui/components/LineIcons.kt"
FAILS: list[str] = []


def read(path: Path) -> str:
    if not path.exists():
        FAILS.append(f"{path.relative_to(ROOT)} is missing")
        return ""
    return path.read_text(encoding="utf-8")


def check(condition: bool, problem: str) -> None:
    if not condition:
        FAILS.append(problem)


def quoted_strings(block: str) -> list[str]:
    """The string literals inside a constant, in order (JS or Kotlin quoting)."""
    return re.findall(r"'([^']*)'", block) or re.findall(r'"([^"]*)"', block)


def normalised(parts: list[str]) -> str:
    return re.sub(r"\s+", " ", " ".join(parts)).strip()


icons = read(ICONS_JS)
kit = read(KIT_JS)
desktop = read(DESKTOP_JS)
glyphs = read(GLYPHS_KT)
design = read(DESIGN_KT)

# ------------------------------------------------------------------- the web
web_seal_block = re.search(r"const MENU_SEAL =\s*(.*?);\n", icons, re.S)
check(web_seal_block is not None, "icons.js must keep the seal in one constant (`MENU_SEAL`)")
web_seal = normalised(quoted_strings(web_seal_block.group(1))) if web_seal_block else ""
check(web_seal.startswith("M 32.00 1.90"), "the seal must start at the artwork's top point")
check(web_seal.endswith("31.21 1.97"), "the seal must close on the artwork's last point")
commands = re.findall(r"\b[ML]\b", web_seal)
check(len(commands) == 240, f"the seal is the supplied 240-point outline, found {len(commands)}")
check(commands.count("M") == 1, "the seal is a single closed polygon")

check("const MENU_BARS = 'M20 23h24M20 32h24M20 41h15';" in icons,
      "the bars are the supplied drawing: two full, the third shorter")
check("export function menuMark(" in icons, "the mark is its own drawing, exported for the button")
check("if (name === 'menu') return menuMark(size);" in icons,
      "`icon('menu', …)` must return the mark itself, before any badge")
check("seal.setAttribute('fill', 'var(--accent)')" in icons, "the seal is filled with the palette's accent")
check("bars.setAttribute('stroke', 'var(--on-accent)')" in icons, "the bars are in the ink that sits on the accent")
check("bars.setAttribute('stroke-width', '5')" in icons, "five units of the 64 box — the supplied weight")
check("if (name === 'menu')" in icons.split("return iconBadge", 1)[0],
      "the menu must be drawn before the badge is ever considered")

# -------------------------------------------------------------- the phone kit
kt_seal_block = re.search(r"private val MENU_SEAL_D = \((.*?)\)\.trim\(\)", glyphs, re.S)
check(kt_seal_block is not None, "BentoGlyphs.kt must keep the seal in `MENU_SEAL_D`")
kt_seal = normalised(quoted_strings(kt_seal_block.group(1))) if kt_seal_block else ""
check(kt_seal == web_seal,
      "the handset and the browser must draw the same seal — the outline has drifted")

check('private const val MENU_BARS_D = "M20 23h24M20 32h24M20 41h15"' in glyphs,
      "the phone must draw the same three bars")
check("fun BentoMenuMark(" in glyphs, "the phone needs the mark as its own composable")
check("drawPath(sealPath, color = sealColor, style = Fill)" in glyphs, "the seal is a filled silhouette")
check("drawPath(barPath, color = inkColor, style = Stroke(width = 5f" in glyphs,
      "the bars carry the supplied five-unit stroke")
check("val sealColor = seal ?: b.accent" in glyphs and "val inkColor = ink ?: b.onAccent" in glyphs,
      "the phone's colours are the palette's accent and on-accent")
menu_guard = 'if (name == "menu") {\n        BentoMenuMark(modifier.size(size))\n        return\n    }'
check(menu_guard in glyphs, "BentoGlyph must hand the menu to the mark before the badge")
check(glyphs.index('if (name == "menu")') < glyphs.index("BENTO_SHEET_GLYPHS[name]"),
      "the mark must be resolved before the sheet's badge drawing")

# ----------------------------------------------------------- the two buttons
check("icon('menu', 28)" in kit, "the web header draws the mark at 28 — the seal is the whole icon")
check("icon('menu', 22)" in desktop, "the desktop header toggle draws the same mark, a touch smaller")
check('size * (if (icon == "menu") 0.52f else 0.37f)' in design,
      "the phone's circle button must give the seal the room a badge would have taken")

# ------------------------------------------------------- tokens, not hexes
for path, text in ((ICONS_JS, icons), (GLYPHS_KT, glyphs)):
    for hexcode in ("#C8FF35", "#c8ff35", "#141319"):
        check(hexcode not in text,
              f"{path.relative_to(ROOT)} hard-codes {hexcode}; the mark must follow the palette's tokens")

# ------------------------------------------- Classic keeps its own menu glyph
classic = read(CLASSIC_JS)
check("menu: ['M4 7h16', 'M4 12h16', 'M4 17h16']" in classic,
      "Classic's dashboard icon set still draws its own menu lines")
check('"menu" to listOf(' in read(CLASSIC_KT),
      "Classic's phone icon set still draws its own menu lines")

# ------------------------------------------------------------------ execution
node = shutil.which("node")
if node:
    done = subprocess.run([node, "tools/tests/menu-mark.mjs"],
                          capture_output=True, text=True, timeout=180, cwd=ROOT)
    check(done.returncode == 0 and "the menu is the seal" in done.stdout,
          "menu-mark.mjs failed:\n" + (done.stdout + done.stderr).strip())
else:
    check(False, "node is required to render the menu mark")

if FAILS:
    print(f"{len(FAILS)} problem(s):")
    for problem in FAILS:
        print(f"  {problem}")
    sys.exit(1)
print("OK — one menu mark on both platforms: the supplied 240-point seal in the accent, "
      "three ink bars on it, drawn before any badge, at every menu button")
