#!/usr/bin/env python3
"""One download, four surfaces: the phone (classic + bento) and the dashboard.

The replay panel exists twice on the phone (the classic dialog and the bento
sheet) and twice in the browser (the classic panel and the bento sheet). They all
post to the same phone route, so the *engine* was always shared; what drifted was
everything the user can see and choose:

* the classic dashboard asked the phone for the whole `periods` catalogue — every
  month Dukascopy has, from 2003 — while the phone and bento fetched only the
  months between the two date fields,
* the classic dashboard and the classic phone dialog still said "HistData bid M1"
  and told the user to turn on a VPN because "HistData blocks some networks",
* an untouched phone prompt kept a `2000-01-01` start date, so a first tap on
  Download meant the same thing: the entire archive,
* a second tap on Download reported "Pick a start date on or before the end
  date", because "every month is already saved" and "the dates are wrong" shared
  one message,
* the dashboard's Stop only stopped asking for the next month; the phone kept
  fetching the month in flight (and `RAISE(ABORT)` on a revised minute could end
  the run with SQLite's message on screen).

Run: python3 tools/tests/check-replay-download-parity.py
"""
from __future__ import annotations

import re
import shutil
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
FAILS: list[str] = []


def read(path: str) -> str:
    return (ROOT / path).read_text(encoding="utf-8")


def check(condition: bool, message: str) -> None:
    if not condition:
        FAILS.append(message)


CLASSIC_WEB = "app/src/main/assets/remote/js/views/historical-backtest.js"
BENTO_WEB = "app/src/main/assets/remote/js/bento/flows.js"
PICKER_WEB = "app/src/main/assets/remote/js/bento/replay-picker.js"
CLOCK_WEB = "app/src/main/assets/remote/js/replay-timeframes.js"
CLASSIC_PHONE = "app/src/main/java/com/pricealert/dossier/ui/markets/ReplayOverlay.kt"
BENTO_PHONE = "app/src/main/java/com/pricealert/dossier/ui/markets/BentoReplayStartSheet.kt"
STATE_PHONE = "app/src/main/java/com/pricealert/dossier/ui/markets/ChartReplay.kt"
STORE = "app/src/main/java/com/pricealert/dossier/backtest/ReplayStore.kt"
ROUTES = "app/src/main/java/com/pricealert/dossier/remote/FeatureRoutes.kt"

classic_web = read(CLASSIC_WEB)
bento_web = read(BENTO_WEB)
picker_web = read(PICKER_WEB)
clock_web = read(CLOCK_WEB)
classic_phone = read(CLASSIC_PHONE)
bento_phone = read(BENTO_PHONE)
state_phone = read(STATE_PHONE)
store = read(STORE)
routes = read(ROUTES)


# ---------------------------------------------------------------- 1. the source
# The provider is Dukascopy on every surface. HistData is gone; a leftover name
# is not cosmetic, it is advice about a feed this app no longer reads (the VPN
# note existed because HistData blocked regions).
def visible_lines(text: str) -> list[str]:
    """Source lines that can reach a user: not comments, not doc blocks."""
    out = []
    for line in text.splitlines():
        stripped = line.strip()
        if stripped.startswith(("//", "*", "/*", "*/")):
            continue
        out.append(stripped)
    return out


for path, text in ((CLASSIC_WEB, classic_web), (BENTO_WEB, bento_web), (PICKER_WEB, picker_web),
                   (CLASSIC_PHONE, classic_phone), (BENTO_PHONE, bento_phone)):
    joined = "\n".join(visible_lines(text))
    check("HistData" not in joined and "HISTDATA" not in joined,
          f"{path} still shows HistData text to the user")
    check("HistData blocks" not in joined and "turn on a VPN" not in joined,
          f"{path} still carries the HistData-era VPN advice")

check("Dukascopy bid M1" in classic_web, "the classic dashboard must name Dukascopy as the source")
# The classic phone prompt names the feed on its picker row now, not in a paragraph.
check("Instrument · Dukascopy · " in classic_phone,
      "the classic phone prompt must name Dukascopy on the instrument row")
check("DUKASCOPY · FIXED UTC−5" in picker_web, "the bento calendar footer must say DUKASCOPY")

# ---------------------------------------------------- 2. the same button, four times
for path, text in ((CLASSIC_WEB, classic_web), (BENTO_WEB, bento_web),
                   (CLASSIC_PHONE, classic_phone), (BENTO_PHONE, bento_phone)):
    check("Download range" in text, f"{path} must label the download 'Download range'")
    check("Stop download" in text, f"{path} must offer 'Stop download' while running")
    check("Stopping…" in text, f"{path} must show 'Stopping…' once asked to stop")

# --------------------------------------------- 2b. the same sentence, four times
SENTENCE = ("Downloading fetches exactly the months between the start and end dates — no more. "
            "Stopping keeps completed days.")
check(f"export const DOWNLOAD_SENTENCE = '{SENTENCE}';" in clock_web,
      "the download sentence must be written once, in the shared clock module")
for path, text in ((CLASSIC_WEB, classic_web), (BENTO_WEB, bento_web)):
    check("DOWNLOAD_SENTENCE" in text, f"{path} must use the shared download sentence")
# The two Kotlin prompts carry the same words; they cannot import a JS constant.
# Kotlin splits a long sentence over `+`-joined literals, so the check rejoins them.
def prose(text: str) -> str:
    joined = " ".join(re.findall(r'"([^"\n]*)"', text))
    return " ".join(joined.split())


# The phone's two prompts deliberately do *not* repeat those two paragraphs: at
# 400 dp wide they pushed the date fields below the fold, and both facts are
# already on screen — the picker row names the feed, and every date field says
# UTC−5. What must not happen is losing the feed name with them.
for path, text in ((CLASSIC_PHONE, classic_phone), (BENTO_PHONE, bento_phone)):
    body = prose(text)
    check("Instrument · Dukascopy" in body,
          f"{path} must name the feed on the picker row, now that the source note is gone")
    check("UTC−5" in body, f"{path} must keep the fixed clock on its date fields")
    check(SENTENCE not in body, f"{path} no longer carries the long download sentence")

# --------------------------------------- 3. the same amount of history, everywhere
# One shared month list, and the classic dashboard must use it instead of asking
# for the catalogue's every month.
check("export function rangeMonths(" in clock_web, "rangeMonths must live in one shared module")
check("export function lastCompleteDay(" in clock_web, "lastCompleteDay must live in one shared module")
check("lastCompleteDay, rangeMonths," in bento_web.replace("  ", "").replace("\n", " ")
      or re.search(r"import\s*\{[^}]*rangeMonths[^}]*\}\s*from\s*'\.\./replay-timeframes\.js'", bento_web),
      "the bento sheet must import rangeMonths from the shared module")
check(not re.search(r"function rangeMonths\(", bento_web), "the bento sheet must not keep its own copy of rangeMonths")
check(re.search(r"import\s*\{[^}]*rangeMonths[^}]*\}\s*from\s*'\.\./replay-timeframes\.js'", classic_web, re.S) is not None,
      "the classic dashboard must import rangeMonths, not build its own list")

classic_download = classic_web.split("const download = button('Download range'", 1)[1].split("const open = button(", 1)[0]
check("rangeMonths(" in classic_download, "the classic dashboard download must be built from the chosen range")
check("request('periods')" not in classic_download,
      "the classic dashboard must not download the whole catalogue's period list")
check("request('download', { period: months[i] })" in classic_download,
      "the classic dashboard must fetch the range's months one by one")
check("already saved" in classic_download, "the classic dashboard must report a range that is already saved")
check("request('cancel')" in classic_download, "the classic dashboard's Stop must tell the phone to stop")

bento_download = bento_web.split("async function download(monthsOverride = null)", 1)[1].split("async function openReplay(", 1)[0]
check("rangeMonths(date.value" in bento_download, "the bento download must be built from the chosen range")
check("request('cancel')" in bento_download, "the bento Stop must tell the phone to stop")

# The phone's own prompt must not open on the catalogue's first month.
check("2000-01-01" not in classic_phone and "2000-01-01" not in bento_phone,
      "a phone prompt must not default to 2000-01-01")
check("DEFAULT_START = \"2000-01-01\"" not in state_phone,
      "ChartReplayState must not carry a hard-coded 2000-01-01 start date")
check("var startDate by mutableStateOf(\"\")" in state_phone,
      "the start date must be empty until it is seeded")
check("DukascopyProtocol.lastCompleteDay()" in state_phone.split("fun boundArchive()", 1)[1].split("// A fresh prompt opens", 1)[0],
      "an empty store must seed the prompt with the newest complete day")
# Both phone prompts offer the same window and the same fetch-on-open: a date means
# the same thing in the classic dialog and in the bento sheet.
for path, text in ((CLASSIC_PHONE, classic_phone), (BENTO_PHONE, bento_phone)):
    check("state.boundArchive()" in text,
          f"{path} must bound its dates by the provider's archive")
    check("state.openWithArchive(scope)" in text,
          f"{path} must fetch a session the store does not cover before opening it")
    check("state.boundChoice()" not in text and "state.open(scope)" not in text,
          f"{path} must not keep the cache-bounded prompt")
check("Nothing new: every month of this range is already saved." in state_phone,
      "the phone must say when a range is already saved")
check('message = if (badDates) "Pick a start date on or before the end date."' not in state_phone,
      "'the dates are wrong' and 'already saved' must not share one message")

# --------------------------------------------- 4. Stop means stop, server side
check('"cancel" -> {' in routes, "the history route must accept a cancel action")
check("HistoryDownloadCancelled" in routes, "a cancelled dashboard download must end the run cleanly")
check("historyDownloadStops" in routes, "the route must track which runs were asked to stop")
check("if (symbol in historyDownloadStops) throw HistoryDownloadCancelled()" in routes,
      "the run must check the stop flag, not only its coroutine")

# ------------------------------------- 5. a revised minute cannot end a download
def code_only(text: str) -> str:
    """Kotlin with its comments removed: a comment must never satisfy a check."""
    text = re.sub(r"/\*.*?\*/", "", text, flags=re.S)
    return "\n".join(line for line in text.splitlines() if not line.strip().startswith("//"))


store_code = code_only(store)
store_sql = "\n".join(line for line in store_code.splitlines() if "RAISE(" in line)
# A trigger lives inside the database file: writing it only in onCreate would fix
# new installs and leave every existing phone on the aborting one.
check("override fun onOpen(db: SQLiteDatabase)" in store_code,
      "the bar guard must be (re)created on open, or existing installs keep the old body")
check("DROP TRIGGER IF EXISTS reject_conflicting" in store_code.split("override fun onOpen", 1)[1],
      "recreating the trigger must be idempotent")
check("RAISE(" not in store_code.split("override fun onCreate", 1)[1].split("override fun onOpen", 1)[0],
      "the trigger belongs in onOpen, not only in onCreate")
check("RAISE(IGNORE)" in store_sql, "a provider revision must be skipped, not raised")
check("RAISE(ABORT" not in store_sql, "a revised minute must not abort the day and the download with it")

# ---------------------------------------- 6. the picker, on every surface
# The catalogue is what makes a replay-only instrument (no TradingView symbol)
# reachable at all, so a surface without the picker can only replay the market it
# was opened from.
PICKER_KT = "app/src/main/java/com/pricealert/dossier/ui/markets/ReplayInstrumentPicker.kt"
picker_kt = read(PICKER_KT)
check("ReplayInstrumentList(" in picker_kt, "the phone must have one shared instrument list")
for path, text in ((CLASSIC_PHONE, classic_phone), (BENTO_PHONE, bento_phone)):
    check("ReplayInstrumentList(" in text, f"{path} must offer the instrument picker")
    check("chooseInstrument(" in text, f"{path} must switch instrument on a pick")
for path, text in ((CLASSIC_WEB, classic_web), (BENTO_WEB, bento_web)):
    check("history/instruments" in text, f"{path} must read the instrument catalogue")
check("field({ label: 'Instrument · Dukascopy'" in classic_web,
      "the classic dashboard needs the picker it was missing")
check("replay only" in classic_web and "replay only" in bento_web,
      "both dashboard surfaces must mark replay-only instruments")
check("replay only" in picker_kt and "no bars yet" in picker_kt,
      "the phone must use the dashboard's own words for a thin instrument")
# The replayed instrument can differ from the market card, so precision follows the
# state, never the card.
check("fixed = marketMeta.fixed" not in classic_phone and "fixed = precision," not in classic_phone,
      "the overlay must take its precision from the replayed instrument")
check("state.digits" in classic_phone, "the overlay must format with the replay's own digits")

# ------------------------------------------ 6b. one calendar window, both dashboards
# The prompt is an archive downloader as well as a replay picker, so the fields are
# bounded by the provider's lifetime, never by the phone's cache: a cache-bounded
# picker trapped a one-year store in that year, Download could only answer "Nothing
# new", and a start the archive could serve was refused before it was fetched.
# Both dashboard surfaces bound the same two days and say the same sentence about
# them, and both fetch a session the store does not cover when it is opened.
BOUNDS = ("const earliest = providerSince || (oldestMs ? utcMinus5Day(oldestMs) : '2000-01-01');",
          "const latest = lastCompleteDay();")
for path, text in ((CLASSIC_WEB, classic_web), (BENTO_WEB, bento_web)):
    for bound in BOUNDS:
        check(bound in text, f"{path} must bound the calendar by the provider's archive")
    check("date.input.max = utcMinus5Day(reservedDayStart(lastMs) - DAY_MS)" not in text
          and "date.max = utcMinus5Day(reservedDayStart(lastMs) - DAY_MS)" not in text,
          f"{path} must not cap the window at the newest stored day")
SEED = "lastMs ? utcMinus5Day(reservedDayStart(lastMs) - DAY_MS) : latest"
for path, text in ((CLASSIC_WEB, classic_web), (BENTO_WEB, bento_web)):
    check(SEED in text,
          f"{path} must seed the newest replayable start, not the reserved day or the oldest one")
check("date.input.value = date.input.min || lastCompleteDay()" not in classic_web,
      "the classic dashboard must not seed the oldest start")
# The end date follows the seeded start, so a fresh prompt offers one day. An end
# left at yesterday spanned every month between the archive's last bar and today:
# Start downloaded all of them, and the session the server clamped to the reserved
# day was not the one the prompt had asked for, so `open` and `next` posted
# different end boundaries.
for path, text, needle in ((CLASSIC_WEB, classic_web, "endDate.input.value = date.input.value"),
                           (BENTO_WEB, bento_web, "endDate.value = date.value")):
    check(needle in text, f"{path} must seed the end date from the start: a fresh prompt is one day")
check("end == null -> start.toString()" in state_phone,
      "the phone must seed its end date from the start, as both dashboards do")
note = re.search(r"rangeNote\.textContent = (`[^`]*`);", bento_web)
check(note is not None, "the bento sheet must explain the window it offers")
if note:
    check(f"rangeNote.textContent = {note.group(1)};" in classic_web,
          "the classic dashboard must state its range in the bento sheet's own words")
check("await runDownload(rangeMonths(downloadFrom, endDate.input.value || date.input.value))" in classic_web,
      "the classic dashboard must fetch a session its store does not cover when Start is pressed")
check("await download(rangeMonths(downloadFrom, endDate.value || date.value))" in bento_web,
      "the bento sheet must fetch a session its store does not cover when Open is pressed")

# ------------------------------------------------- 7. the range helper, executed
node = shutil.which("node")
if node:
    done = subprocess.run([node, "--experimental-default-type=module",
                           "tools/tests/replay-download-range.mjs"],
                          capture_output=True, text=True, timeout=120, cwd=ROOT)
    check(done.returncode == 0 and "one month list for every surface" in done.stdout,
          "replay-download-range.mjs failed:\n" + (done.stdout + done.stderr).strip())
    done = subprocess.run([node, "--experimental-default-type=module",
                           "tools/tests/replay-instrument-picker.mjs"],
                          capture_output=True, text=True, timeout=120, cwd=ROOT)
    check(done.returncode == 0 and "one instrument catalogue on both dashboards" in done.stdout,
          "replay-instrument-picker.mjs failed:\n" + (done.stdout + done.stderr).strip())

if FAILS:
    print(f"{len(FAILS)} problem(s):")
    for problem in FAILS:
        print(f"  {problem}")
    sys.exit(1)
print("OK — one download on four surfaces: same source, same months, same labels, same stop")
