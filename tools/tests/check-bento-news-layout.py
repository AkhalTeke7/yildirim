#!/usr/bin/env python3
"""The bento web News page is the phone's `BentoNewsScreen`, not a cousin of it.

Two surfaces drifted apart: the phone draws `01 // WEEK` with a Monday–Sunday
range and seven day pills, two pill filters, a `02 // EEE · MMM d` header with a
TODAY chip and the day's count, and cards with a big local time over an
`HH:mm UTC` line and three inset ACTUAL / FORECAST / PREVIOUS boxes; the web had
grown a `Week NN` label, a scroll row of "This week"/"Refresh"/day chips, a
separate Filters tile with two selects, a `NN // DOW` + date pair for every day
of the week, and no plum tone at all.

`tools/tests/bento-news-layout.mjs` executes the page at both widths; this file
pins the source that produces it, and the two rules that must not regress: the
65-second request cap with the Monday-keyed week cache, and `/api/news/countries`.

Run: python3 tools/tests/check-bento-news-layout.py
"""
from __future__ import annotations

import shutil
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
VIEW = ROOT / "app/src/main/assets/remote/js/bento/views/news.js"
STYLES = ROOT / "app/src/main/assets/remote/styles/bento.css"
BENTO_NATIVE = ROOT / "app/src/main/java/com/pricealert/dossier/ui/bento/BentoToolScreens.kt"
CLASSIC_NATIVE = ROOT / "app/src/main/java/com/pricealert/dossier/ui/news/NewsScreen.kt"
FAILS: list[str] = []


def check(condition: bool, message: str) -> None:
    if not condition:
        FAILS.append(message)


source = VIEW.read_text(encoding="utf-8")
styles = STYLES.read_text(encoding="utf-8")
bento_native = BENTO_NATIVE.read_text(encoding="utf-8")
classic_native = CLASSIC_NATIVE.read_text(encoding="utf-8")

# ------------------------------------------------------------------ the anatomy
check("mono('01 // WEEK'" in source, "the week card must be numbered `01 // WEEK`, like the phone")
check("{ class: 'b-news-week__range'" in source, "the week card shows the range as its value")
check("`${filtered.length} events · ${timeZone} · ${status}${saved}`" in source,
      "the week hint is `<n> events · <tz> · <status>[ · saved <MMM d HH:mm>]`")
check("length: 7 }, (_, index)" in source, "the strip is exactly seven days, Monday → Sunday")
check("b-news-week__dow" in source and "b-news-week__num" in source,
      "each pill carries a mono day name over the bold day number")
check("`b-news-week__day${selected ? ' is-active' : ''}`" in source,
      "the selected day is a filled accent pill")
check("mono('IMP', 'b-news-pill__kicker')" in source, "the impact filter is the phone's `IMP` pill")
check("'All countries'" in source, "the country filter is a pill reading All countries")
check("b-news-pill__count" in source, "the impact pill shows the filtered count")
check("openImpactSheet" in source and "openCountrySheet" in source,
      "both pills open a sheet instead of an inline select")
check("mono(`02 // ${active ? active.fullLabel : 'THIS WEEK'}`)" in source,
      "the section header is `02 // EEE · MMM d` on one line")
check("chip('TODAY'" in source, "today keeps the phone's TODAY chip")
check("String(rows.length)" in source, "the header counts the selected day's events")
check("`${utcLabel(event.time, { hour: '2-digit', minute: '2-digit', hour12: false })} UTC`" in source,
      "the card's second line is the `HH:mm UTC` clock")
check("event.importance) || 0;\n    const tone = level >= 1 ? 'plum' : EVENT_TONES[index % EVENT_TONES.length];" in source,
      "high-impact cards are plum, the rest rotate navy → teal → violet → plum")
check("'ACTUAL', 'actual'], ['FORECAST', 'forecast'], ['PREVIOUS', 'previous']" in source,
      "the card has the phone's three inset value boxes")
check("return '—';" in source, "a blank value prints an em dash, never `null`")

# ------------------------------------------------------------ what must not regress
check("65_000" in source, "the 65-second request cap stays")
check("weekCache" in source and "matchingWeek" in source, "the Monday-keyed week cache stays")
check("Showing the saved copy for this week." in source, "the stale-copy fallback copy stays")
check("getNewsCountries" in source, "the country list still comes from `/api/news/countries`")
check("b-news-filters" not in source, "the old Filters card is gone")
check("select(" not in source, "the news filters are pills, not native selects")
check("region('selection', selectionHost)" in source and "b-desktop-only" in source,
      "the desktop detail column stays")

# ------------------------------------------------------------------- the styling
check(".b-news-week { display: grid; grid-template-columns: repeat(7, minmax(0, 1fr));" in styles,
      "the strip is a seven-column grid")
check(".b-news-week__day.is-active { background: var(--accent); color: var(--on-accent); }" in styles,
      "the selected pill is the accent fill the phone uses")
check(".b-news-event__values { display: grid; grid-template-columns: repeat(3, minmax(0, 1fr));" in styles,
      "the value boxes sit three across")
check(".b-news-day-head" in styles and ".b-news-today" in styles,
      "the day header and TODAY chip have their rules")
check(".b-news-sheet .b-news-sheet-row" in styles,
      "country and importance rows share one Bento option style, including nested country options")
check(".b-news-sheet-row__check.is-empty" in styles and "b-news-sheet-row__check${active" in source,
      "every filter option reserves a leading checkmark slot")
check(".b-news-sheet .b-news-sheet-row.is-active" in styles,
      "both filter sheets highlight the same selected-row state")
check("b-news-sheet__options" in source and "b-news-sheet__options { gap: 8px;" in styles,
      "country choices use the same compact row spacing as importance choices")

# --------------------------------------------------------- native sheet parity
bento_option = bento_native.split("private fun BentoNewsFilterOption(", 1)[-1].split("/* -----", 1)[0]
bento_check_slot = bento_option.find("Box(Modifier.size(36.dp)")
bento_label = bento_option.find("Text(")
check(bento_native.count("BentoNewsFilterOption(") >= 3 and
      bento_check_slot >= 0 and bento_label >= 0 and bento_check_slot < bento_label,
      "both native Bento filters use one option row with its check slot before the label")
classic_option = classic_native.split("private fun NewsFilterOptionRow(", 1)[-1].split("@Composable\nprivate fun ReloadChip", 1)[0]
classic_check_slot = classic_option.find("Box(Modifier.size(18.dp)")
classic_label = classic_option.find("Text(")
check(classic_native.count("NewsFilterOptionRow(") >= 3 and
      classic_check_slot >= 0 and classic_label >= 0 and classic_check_slot < classic_label,
      "both native News dialogs share the same leading-check option row")

# ------------------------------------------------------------------- the execution
node = shutil.which("node")
if node:
    done = subprocess.run([node, "tools/tests/bento-news-layout.mjs"],
                          capture_output=True, text=True, timeout=180, cwd=ROOT)
    check(done.returncode == 0 and "bento news follows the phone" in done.stdout,
          "bento-news-layout.mjs failed:\n" + (done.stdout + done.stderr).strip())
else:
    check(False, "node is required to prove the phone layout")

if FAILS:
    print(f"{len(FAILS)} problem(s):")
    for problem in FAILS:
        print(f"  {problem}")
    sys.exit(1)
print("OK — bento news is the phone's weekly calendar: 01 // WEEK, seven day pills, "
      "pill filters, 02 // day header, big time over UTC, three inset value boxes")
