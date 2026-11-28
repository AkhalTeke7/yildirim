#!/usr/bin/env python3
"""The sessions clock: the hand, the tapped card, and New York's invisible line.

Three things were wrong on the sessions screen and only one of them was the
clock:

  1. the hand was a 14-unit stub (38 → 52) with a dot on its tip, which floated
     between the second and third session rings and read as a speck rather than
     as a clock hand;
  2. tapping a session card drew a white inset rectangle on the tile
     (`box-shadow: inset 0 0 0 2px`), and the phone drew the same box as an
     accent border (`selected = true`);
  3. the rose tile never joined the ink rules the other coloured tiles share, so
     `.b-hint` kept the page's grey `--ink-soft` — on New York's orange card
     "16:30 – 01:30 · Closes in 7h 6m" was unreadable, while Sydney, Tokyo and
     London were fine.

`tools/tests/sessions-clock.mjs` renders the dial and measures the needle; this
file pins the stylesheet, the phone's mirror of the same geometry, and the two
removals, then runs it.

Run: python3 tools/tests/check-sessions-clock.py
"""
from __future__ import annotations

import re
import shutil
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
KIT = ROOT / "app/src/main/assets/remote/js/bento/kit.js"
STYLE = ROOT / "app/src/main/assets/remote/styles/bento.css"
PHONE_CLOCK = ROOT / "app/src/main/java/com/pricealert/dossier/ui/bento/BentoFigures.kt"
PHONE_SCREEN = ROOT / "app/src/main/java/com/pricealert/dossier/ui/bento/BentoToolScreens.kt"
FAILS: list[str] = []


def check(condition: bool, message: str) -> None:
    if not condition:
        FAILS.append(message)


kit = KIT.read_text(encoding="utf-8")
css = STYLE.read_text(encoding="utf-8")
clock = PHONE_CLOCK.read_text(encoding="utf-8")
screen = PHONE_SCREEN.read_text(encoding="utf-8")


def rule(selector: str) -> str:
    """The declaration block of one simple selector, or '' if it is not there."""
    match = re.search(re.escape(selector) + r"\s*\{([^}]*)\}", css)
    return match.group(1) if match else ""


# ------------------------------------------------------------------ the hand
for name in ("b-clock__hand-halo", "b-clock__hand", "b-clock__hand-tip"):
    check(f"'{name}'" in kit or f'"{name}"' in kit or name in kit,
          f"the dial draws `{name}`")
hand = rule(".b-clock__hand")
check("stroke: var(--on-violet)" in hand, "the needle is drawn in the clock tile's own ink")
check("stroke-linecap: round" in hand, "with a round cap, so it reads as one stroke")
halo = rule(".b-clock__hand-halo")
check("opacity" in halo and "stroke-width: 7" in halo,
      "the halo is a wide, faint copy of the needle — that is what lifts it off the arcs")
tip = rule(".b-clock__hand-tip")
check("fill: var(--on-violet)" in tip, "the bead is the same ink as the needle")

# The phone draws the same figure on its own canvas.
check("px(41f)" in clock and "px(77f)" in clock,
      "the phone's needle spans the same band (41 → 77 where its rings run 44 → 74)")
check("copy(alpha = 0.28f)" in clock, "the phone keeps the halo")
check("px(2.6f)" in clock, "and the tip bead")
check("px(38f)" not in clock and "px(52f)" not in clock,
      "the old stub geometry is gone from the phone")

# ------------------------------------------------- the box around a tapped card
active = rule(".b-session-card.is-active")
check(active.strip() != "", "a tapped card still has a state")
check("box-shadow" not in active, "a tapped session card must not draw a rectangle around itself")
check("brightness" in active, "the mark it keeps is a brightness lift")

check("selected = selectedSession" not in screen,
      "the phone's session cards must not draw the selected accent border either")
check(".12f" in screen, "the phone's tap mark is the quiet white wash")

# ------------------------------------------------ New York's invisible second line
rose = rule(".b-tile--rose .b-label, .b-tile--rose .b-hint, .b-tile--rose .b-mono,\n.b-tile--rose .b-tile__note")
check(rose != "", "the rose tile joins the coloured tiles' ink rules")
check("--on-rose" in rose,
      "and mixes from its own ink — the page's grey `--ink-soft` is what vanished on orange")
check("78%" in rose or "70%" in rose, "at a readable weight")

# ----------------------------------------------------------------- the execution
node = shutil.which("node")
if node:
    done = subprocess.run([node, "tools/tests/sessions-clock.mjs"],
                          capture_output=True, text=True, timeout=180, cwd=ROOT)
    check(done.returncode == 0 and "needle across the ring band" in done.stdout,
          "sessions-clock.mjs failed:\n" + (done.stdout + done.stderr).strip())
else:
    check(False, "node is required to measure the dial")

if FAILS:
    print(f"{len(FAILS)} problem(s):")
    for problem in FAILS:
        print(f"  {problem}")
    sys.exit(1)
print("OK — the sessions clock points with a needle across the rings, a tapped card lifts "
      "instead of drawing a box, and the rose tile carries its own readable ink")
