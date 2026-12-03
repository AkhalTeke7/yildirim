#!/usr/bin/env python3
"""The phone's Bento replay prompt against the dashboard's.

The phone sheet used to be its own design: a bare instrument list, a calendar with
month arrows and a "Jump to year" field, a chip for a close button, and two
half-width pills whose "Download range" was clipped to "Downloa…". It now draws the
dashboard's own pieces, and this pins the pieces so neither surface can drift:

  * the instrument picker — search, the four filters, a letter mark, the code, the
    two status tags and a tick;
  * the calendar — month and year selects between arrows, the weekday names, 36 dp
    day tiles, and the 36 px rounded-square close button;
  * the prompt — the archive's whole lifetime on the calendar, two stacked action
    tiles, and an Open that fetches what the chosen range is still missing.

Run: python3 tools/tests/check-bento-replay-sheet-parity.py
"""
from __future__ import annotations

import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
FAILS: list[str] = []


def read(relative: str) -> str:
    return (ROOT / relative).read_text(encoding="utf-8")


def check(condition: bool, message: str) -> None:
    if not condition:
        FAILS.append(message)


def code_only(text: str) -> str:
    """Kotlin with its comments removed: a comment must never satisfy a check."""
    text = re.sub(r"/\*.*?\*/", "", text, flags=re.S)
    return "\n".join(line for line in text.splitlines() if not line.strip().startswith("//"))


def call_sites(text: str, name: str) -> list[tuple[str, bool, int]]:
    """Every `name(…)` call as (argument text, has a trailing lambda, line number).

    A layout container's content has no default, so a call whose closing
    parenthesis is not followed by `{` does not compile — and neither does a
    trailing lambda aimed at a parameter that is not the last one.
    """
    sites: list[tuple[str, bool, int]] = []
    for match in re.finditer(r"(?<![A-Za-z0-9_])%s\(" % re.escape(name), text):
        depth = 0
        for index in range(match.end() - 1, len(text)):
            if text[index] == "(":
                depth += 1
            elif text[index] == ")":
                depth -= 1
                if depth == 0:
                    body = text[index + 1:].lstrip().startswith("{")
                    line = text.count("\n", 0, match.start()) + 1
                    sites.append((text[match.end():index], body, line))
                    break
    return sites


SHEET = "app/src/main/java/com/pricealert/dossier/ui/markets/BentoReplayStartSheet.kt"
PICKER = "app/src/main/java/com/pricealert/dossier/ui/markets/ReplayInstrumentPicker.kt"
STATE = "app/src/main/java/com/pricealert/dossier/ui/markets/ChartReplay.kt"
WEB_FLOWS = "app/src/main/assets/remote/js/bento/flows.js"
WEB_PICKER = "app/src/main/assets/remote/js/bento/replay-picker.js"

sheet = code_only(read(SHEET))
picker = code_only(read(PICKER))
state = code_only(read(STATE))
flows = read(WEB_FLOWS)
web_picker = read(WEB_PICKER)

# ------------------------------------------------------------ the instrument mark
# The dashboard called `flower(40, {…})`: the size went in as a positional
# argument, every option was dropped, and each mark was a blank silhouette. The
# mark now wears the first letter of the instrument's own name, on both surfaces.
check(not re.search(r"(?<![A-Za-z])flower\(\s*\d+\s*,", code_only(flows)),
      "the dashboard must not pass the flower's size positionally — every option was dropped")
check(flows.count("glyph: instrumentGlyph(item)") == 2,
      "the dashboard's trigger and rows must both wear the instrument's letter")
letter = flows.split("const instrumentGlyph = (item) => {", 1)[1].split("};", 1)[0]
check("item?.label" in letter and "toUpperCase()" in letter,
      "the dashboard's letter must come from the instrument's name")

check("internal fun replayInstrumentLetter(label: String, code: String): String" in picker,
      "the phone must derive the letter in one shared function")
check("name.firstOrNull { it.isLetterOrDigit() }?.uppercase()" in picker,
      "the phone's letter must be the first letter or digit of the name")
check(sheet.count("replayInstrumentLetter(") == 1 and picker.count("replayInstrumentLetter(option.label, option.code)") == 1,
      "the phone's trigger and rows must both wear the instrument's letter")

# ------------------------------------------------------------- the instrument picker
for word in ("LIVE + REPLAY", "REPLAY ONLY", "SAVED", "NO BARS YET"):
    check(f'"{word}"' in picker, f"the phone's picker must say {word}")
    check(f"'{word}'" in flows, f"the dashboard's picker must say {word}")
check("Search instrument or code" in sheet and "Search instrument or code" in flows,
      "the phone's picker must offer the dashboard's search field")
for label in ("All", "Saved", "Live + Replay", "Replay only"):
    check(f'"{label}"' in sheet, f"the phone's picker must offer the {label!r} filter")
    check(f"'{label}'" in flows, f"the dashboard's picker must offer the {label!r} filter")
check("ReplayInstrumentFilter.SAVED -> option.available" in sheet
      and "ReplayInstrumentFilter.LIVE -> !option.replayOnly" in sheet
      and "ReplayInstrumentFilter.REPLAY -> option.replayOnly" in sheet,
      "the phone's filters must keep what the dashboard's keep")
check("style = ReplayInstrumentListStyle.BENTO" in sheet,
      "the phone's sheet must draw the shared list in its Bento skin")
check("BentoFlowerMark(" in picker and "BentoBadgeShape.SQUIRCLE" in picker,
      "a Bento row must wear the squircle letter mark")
check("BentoTickMark(size = 32.dp)" in picker,
      "the chosen row must carry the dashboard's 32 px tick")
check('"No matching instruments."' in sheet and "'No matching instruments.'" in flows,
      "an empty search must say so on both surfaces")

# -------------------------------------------------------------------- the calendar
check(sheet.count("ReplayPickerSelect(") == 3, "the calendar must offer a month select and a year select")
check('label = "Month"' in sheet and 'label = "Year"' in sheet,
      "the calendar's selects must be the month and the year")
check('"Jump to year"' not in sheet, "the calendar must not keep the old jump-to-year field")
check('listOf("Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat")' in sheet,
      "the calendar must print the weekday names the dashboard prints")
check("RoundedCornerShape(12.dp)" in sheet and ".heightIn(min = 36.dp)" in sheet,
      "a day must be the dashboard's 36 dp, 12 dp-radius tile")
check('"DUKASCOPY · FIXED UTC−5"' in sheet and "DUKASCOPY · FIXED UTC−5" in web_picker,
      "the calendar footer must name the fixed clock on both surfaces")
check("previous >= minMonth" in sheet and "next <= maxMonth" in sheet,
      "the month arrows must stop at the archive's lifetime")
check("day >= earliest && day <= latest" in sheet,
      "a day outside the archive's lifetime must be dimmed, not hidden")

# ------------------------------------------------------------- the close button
# The chip's "×" sat on the dialog's edge and was clipped by it; the dashboard's is
# a 36 px rounded square with a pure stroke X.
close = sheet.split("private fun ReplayModalClose(", 1)[1].split("\n}\n", 1)[0]
check(".size(36.dp)" in close and "RoundedCornerShape(12.dp)" in close,
      "the close control must be the dashboard's 36 px rounded square")
check('BentoGlyph("close", size = 20.dp' in close and "plain = true" in close,
      "the close control must draw a plain 20 px stroke X")
check('BentoChip("×"' not in sheet, "a chip's × is not a close control")
check("b-replay-picker__modal-close" in flows or "b-replay-picker__modal-close" in read(
    "app/src/main/assets/remote/styles/bento.css"),
      "the dashboard's close button class must still exist")

# ------------------------------------------------------------------- the prompt
check(len(re.findall(r"\n\s+ReplayActionButton\(\n", sheet)) == 2,
      "the prompt must offer two full-width action tiles")
check('"Download range"' in sheet and '"Open replay"' in sheet,
      "the two actions are Download range and Open replay")
check(".fillMaxWidth()\n            .heightIn(min = 60.dp)" in sheet,
      "an action tile must be full width and 60 dp tall — a half-width pill clipped its label")
check("state.openWithArchive(scope)" in sheet,
      "Open must fetch what the chosen range is still missing, like the dashboard")
check("state.boundArchive()" in sheet and "state.seriesStartMs" in sheet,
      "the calendar must span the provider's lifetime, not the phone's cache")
check("state.seriesStartMs.takeIf { it > 0L }" in sheet
      and "DukascopyProtocol.lastCompleteDay()" in sheet,
      "the calendar's floor is the provider's first day and its ceiling the newest complete day")
check("enabled = state.available && hasRange" in sheet,
      "Open must wait for stored bars, the way the dashboard disables its own button")
check("openButton.disabled = !available" in flows,
      "the dashboard's Open rule must still be the one the phone mirrors")

# --------------------------------------------------------------------- the state
check("fun openWithArchive(scope: CoroutineScope)" in state, "ChartReplayState must expose openWithArchive")
check("fun boundArchive()" in state, "ChartReplayState must expose boundArchive")
check("private suspend fun downloadRange(from: LocalDate?, to: LocalDate, snapStart: Boolean = true): Boolean" in state,
      "the download must be one suspend function both the button and Open can run")
check("val contextMissing = oldest == 0L || oldest > contextStart" in state
      and "start >= ReplayClock.reservedDayStart(newest)" in state,
      "Open must fetch the context month and the chosen date when either is missing")
check("ReplayClock.lookbackStart(ReplayClock.reservedDayStart(start), ReplayClock.LOOKBACK_MONTHS)" in state,
      "the context month must be the dashboard's calendar month before the start")
check("downloadRange(from, endDay, snapStart = false)" in state,
      "the automatic fetch must leave the chosen start date alone")
check("private fun startDownload()" in state and "downloadJob = workScope.launch(" in state,
      "the Download button must still run on the state's own scope")

# ------------------------------------------------------- what the compiler catches
# These three cost a build each; none of the wording checks above can see them.
for surface_name, surface in (("sheet", sheet), ("picker", picker)):
    for container in ("Box", "Row", "Column", "FlowRow", "Dialog", "DropdownMenu"):
        for _args, has_body, line in call_sites(surface, container):
            check(has_body, f"{surface_name}: {container}(…) at line {line} has no content lambda")
head = sheet.split("private fun ReplayModalHead(", 1)[1].split(") {", 1)[0].rstrip()
check(head.endswith("onClose: () -> Unit"),
      "ReplayModalHead must take its close lambda last — a trailing lambda binds to the last parameter")
for args, has_body, line in call_sites(sheet, "ReplayModalHead"):
    check(has_body or "onClose =" in args,
          f"ReplayModalHead at line {line} must pass onClose by name or as a trailing lambda")
# `downloadRange` is a suspend function, not a `launch` block: a bare `ensureActive()`
# has no CoroutineScope to run on there.
check(not re.search(r"(?<![\w?.])ensureActive\(\)", state),
      "a bare ensureActive() only compiles inside a CoroutineScope; use currentCoroutineContext().ensureActive()")

if FAILS:
    print(f"{len(FAILS)} problem(s):")
    for problem in FAILS:
        print(f"  {problem}")
    sys.exit(1)

print("OK — the phone's Bento replay prompt draws the dashboard's picker, calendar and actions, "
      "and its Open fetches the archive the chosen range needs")
