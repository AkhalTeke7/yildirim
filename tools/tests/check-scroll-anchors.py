#!/usr/bin/env python3
"""The two controls that threw the page back to the top — and the helper that stops it.

Ticking a box in the pre-trade checklist and stepping a month in the Analyze calendar
both repainted their whole page. `render()` empties the container before it refills it,
and an empty document is a zero-height document: the window clamps its scroll to 0 and
the reader is back at the top, one tap away from where they were. The box ticked, the
month changed — and the page had moved under the finger.

`renderKeepingPlace` is the fix: it records the scroll position (and the focused control,
by its `data-place`), renders, then puts both back. Any control that repaints a page has
to go through it, and its rows have to be findable afterwards.

Usage: python3 tools/tests/check-scroll-anchors.py
"""
from __future__ import annotations

from pathlib import Path

root = Path(__file__).resolve().parents[2]
js = root / "app/src/main/assets/remote/js"

ui = (js / "ui.js").read_text(encoding="utf-8")
checklist = (js / "views/checklist.js").read_text(encoding="utf-8")
analysis = (js / "views/analysis.js").read_text(encoding="utf-8")
journal = (js / "views/journal.js").read_text(encoding="utf-8")

# ------------------------------------------------------------ the helper itself
start = ui.index("export function renderKeepingPlace(")
helper = ui[start:ui.index("\n}", start)]
assert "window.scrollX" in helper and "window.scrollY" in helper, (
    "the place is the window's scroll, both axes"
)
assert "document.activeElement" in helper and "dataset?.place" in helper, (
    "and the control that had focus, found by the place it marked itself with"
)
assert "preventScroll" in helper, (
    "focus must be restored without scrolling: that would undo the restore above it"
)
assert "window.scrollTo" in helper, "the scroll is put back explicitly"
assert "render(node" in helper, "and it renders through the same function, not a copy of it"

# -------------------------------------------------------------- the checklist
paint = checklist[checklist.index("function paint(view)"):checklist.index("function renderSheet" if "function renderSheet" in checklist else "function toggle(")]
assert "renderKeepingPlace(page," in paint, (
    "a tick repaints the sheet, so the sheet keeps the reader's place"
)
assert "render(page," not in paint, "a plain render here is the defect this file guards"
assert "'data-place': item.id" in checklist, (
    "every question is findable again by the id it was ticked by"
)
assert "function toggle(" in checklist, "the tick still repaints through paint()"

# ---------------------------------------------------------------- the calendar
analysis_paint = analysis[analysis.index("function paint("):]
analysis_paint = analysis_paint[:analysis_paint.index("\n  function ", 1)]
assert "renderKeepingPlace(page," in analysis_paint, (
    "stepping a month repaints the page, so the page keeps the reader's place"
)
assert analysis_paint.count("render(page,") <= 1, (
    "only the empty state may render plainly — it has no page to keep a place in"
)
assert "function monthButton(" in analysis, (
    "the two chevrons are one helper, so neither can be left unanchored"
)
month = analysis[analysis.index("function monthButton("):analysis.index("function shiftMonth(")]
assert "dataset.place" in month, "a month step marks itself, so focus comes back to it"
assert "shiftMonth(delta)" in month, "and it still steps the month"
assert analysis.count("monthButton('chevron'") == 2, "previous and next both use it"
assert analysis.count("calendar-prev") == 1 and analysis.count("calendar-next") == 1, (
    "the two directions carry distinct places, or focus would land on the wrong one"
)

# No other page control may repaint its container the blunt way: the journal's filters
# redraw the list only, which is why it is listed here with no render(page, to find.
assert "render(tradeRows" in journal, (
    "the journal redraws its list, not the page: a filter must never move the reader"
)

print("OK — the checklist tick and the calendar step keep the scroll position and the "
      "focused control, through one shared render")
