#!/usr/bin/env python3
"""The handset's action bar is one mono set, in Classic *and* in Bento.

The browser's strip and Classic's toolbar were settled elsewhere: Bento's top
section wears the supplied seals, Classic keeps its line glyphs, and the drawing
tools wear the mono set in both documents. The phone's strip is the third face of
the same idea — a compact row of small marks inside a pill, where a coloured seal
would be a badge inside a badge — so it takes the mono form in both modes, and it
is the same eight shapes whether the frame around them is Classic's bordered bar
or Bento's pill.

This guard holds that together:

  * the eight drawables are current, all on the set's 48-unit grid with the
    supplied 3.4 stroke and round caps, in one white ink so the strip can tint
    them (there must be no gradient and no second colour in a mono mark);
  * the Kotlin table maps exactly the names the chart already asks for onto
    exactly those eight files — no name without a drawing, no drawing without a
    name, and no second vocabulary;
  * the strip really draws through it: `ChartIconButton` (the control both modes
    use for undo, redo, layout, journal and full screen) and the three marks the
    strip paints itself (appearance, the pencil twice) plus the indicator chip;
  * anything outside the bar still falls back to the line glyphs, so the bell and
    the bin on the same row are untouched.

Run: python3 tools/tests/check-chart-bar-marks.py
"""
from __future__ import annotations

import re
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
BUILD = ROOT / "tools/build-chart-bar-art.py"
DRAWABLES = ROOT / "app/src/main/res/drawable"
MARKS_KT = ROOT / "app/src/main/java/com/pricealert/dossier/ui/markets/ChartBarMarks.kt"
MODES_KT = ROOT / "app/src/main/java/com/pricealert/dossier/ui/markets/ChartModes.kt"
SCREEN_KT = ROOT / "app/src/main/java/com/pricealert/dossier/ui/markets/MarketsScreen.kt"

#: The names the chart code asks for, and the drawing each one is.
EXPECTED = {
    "sliders": "settings",
    "indicators": "indicators",
    "undo": "undo",
    "redo": "redo",
    "pencil": "draw",
    "columns": "layout",
    "image": "journal",
    "expand": "fullscreen",
}

FAILS: list[str] = []


def read(path: Path) -> str:
    if not path.exists():
        FAILS.append(f"{path.relative_to(ROOT)} is missing")
        return ""
    return path.read_text(encoding="utf-8")


def check(condition: bool, problem: str) -> None:
    if not condition:
        FAILS.append(problem)


done = subprocess.run([sys.executable, str(BUILD), "--check"], capture_output=True, text=True, cwd=ROOT)
check(done.returncode == 0,
      "the chart bar's drawables are stale — run python3 tools/build-chart-bar-art.py\n"
      + (done.stdout + done.stderr).strip())

# ------------------------------------------------------------------ the drawings
for key in EXPECTED.values():
    path = DRAWABLES / f"ic_chart_bar_{key}.xml"
    xml = read(path)
    if not xml:
        continue
    check('android:viewportWidth="48"' in xml and 'android:viewportHeight="48"' in xml,
          f"{key} must keep the set's 48-unit box")
    check('android:translateX="-8"' in xml or 'android:translateX="0"' in xml,
          f"{key} must place the authored 8…56 box onto the viewport")
    check('android:strokeWidth="3.4"' in xml, f"{key} must keep the supplied 3.4 stroke")
    check('android:strokeLineCap="round"' in xml and 'android:strokeLineJoin="round"' in xml,
          f"{key} must keep the set's round caps and joins")
    check("linearGradient" not in xml and "<gradient" not in xml,
          f"{key} is a mono mark: no gradient belongs on the handset's strip")
    colours = set(re.findall(r"#[0-9A-Fa-f]{6,8}", xml))
    check(colours <= {"#FFFFFFFF"},
          f"{key} must carry one white ink for the tint, found {sorted(colours)}")

# --------------------------------------------------------------------- the table
kt = read(MARKS_KT)
rows = re.findall(r'"(\w+)" to R\.drawable\.ic_chart_bar_(\w+)', kt)
mapped = dict(rows)
check(len(rows) == len(mapped) == 8, f"the table holds eight marks, found {len(rows)}")
check(mapped == EXPECTED,
      f"the table must be {EXPECTED}, found {mapped}")
check("painterResource(drawable)" in kt and "ColorFilter.tint(tint)" in kt,
      "a mark is one white drawable tinted at draw time, never one file per colour")
check("LineIcon(name, size = size, tint = tint)" in kt,
      "a name outside the bar must fall back to the line glyphs")
check("contentDescription = null" in kt,
      "every caller already describes its button; the mark must not announce it twice")

# ------------------------------------------------------------------- the wiring
modes = read(MODES_KT)
check("internal fun ChartIconButton(" in modes, "ChartIconButton must stay the strip's control")
button = modes.split("internal fun ChartIconButton(", 1)[-1].split("\n}\n", 1)[0]
check("ChartBarMark(" in button, "ChartIconButton must draw the bar's marks")
check("LineIcon(\n            icon," not in button,
      "ChartIconButton must not draw the raw line glyph for a bar mark")
screen = read(SCREEN_KT)
for expected in ('ChartBarMark("sliders", size = 16.dp, tint = b.inkSoft)',
                 'ChartBarMark("pencil", size = 18.dp, tint = b.onAccent)',
                 'ChartBarMark("indicators", size = 15.dp, tint = b?.inkSoft ?: palette.muted)'):
    check(expected in screen, f"the strip must draw `{expected}`")
check('ChartBarMark(\n                                "pencil",' in screen,
      "the pencil inside Bento's pill must be the bar's mark too")
check('LineIcon("sliders"' not in screen or 'ChartBarMark("sliders"' in screen,
      "the appearance button must be the bar's mark")

# Both modes, not only Bento: ChartIconButton is what the Classic branch calls,
# so the two branches must not have been given different drawings.
check('if (b != null) {\n                    Box(' in screen,
      "the strip still has its Classic and Bento branches")
check("ChartBarMark" in screen.split("if (b != null) {", 1)[1],
      "the Bento branch draws the marks")
check('icon = "sliders",\n                        contentDescription = "Chart appearance",' in screen,
      "the Classic branch draws appearance through ChartIconButton, the same eight marks")

if FAILS:
    print(f"{len(FAILS)} problem(s):")
    for problem in FAILS:
        print(f"  {problem}")
    sys.exit(1)
print("OK — the chart's action bar is the same eight mono marks on the handset in both "
      "modes, tinted from one white drawing each, with the rest of the rail on line glyphs")
