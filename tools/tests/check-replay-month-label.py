#!/usr/bin/env python3
"""One month label, one parser — and a parser that can actually read it.

The download is addressed by month: the phone walks `YearMonth`s and sends
`DukascopyDownload.label()` (`201603`), the dashboard sends `rangeMonths()`
(`201603`), and the route, `DukascopyDownload.month()`, `monthStart()` and
`isRefreshTarget()` all read it back with `DukascopyProtocol.parseMonth()`.

That parser used to be:

    fun parseMonth(label: String): YearMonth? =
        runCatching { YearMonth.parse(label) }.getOrNull()
            ?.takeIf { label.matches(Regex("\\\\d{6}")) }

`YearMonth.parse` only understands `uuuu-MM`; the `takeIf` demanded six digits
with no dash. The two conditions exclude each other, so the function could never
return anything. Every download therefore died on the first month — the phone
showing `Invalid history period 200001`, the dashboard a bare 400 — and
`isRefreshTarget` was permanently false, so the trailing months were never
refreshed either. Nothing caught it: the guards compared the *labels* all four
surfaces send, and no guard ever checked that those labels parse.

This file pins the contract: one producer, one parser, and the parser handles the
six-digit form by construction. It also runs the browser's own month walk so the
JS half of the contract is executed rather than grepped.

Run: python3 tools/tests/check-replay-month-label.py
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


PROTOCOL = "app/src/main/java/com/pricealert/dossier/backtest/DukascopyProtocol.kt"
DOWNLOAD = "app/src/main/java/com/pricealert/dossier/backtest/DukascopyDownload.kt"
ROUTES = "app/src/main/java/com/pricealert/dossier/remote/FeatureRoutes.kt"
STATE = "app/src/main/java/com/pricealert/dossier/ui/markets/ChartReplay.kt"
BENTO_PHONE = "app/src/main/java/com/pricealert/dossier/ui/markets/BentoReplayStartSheet.kt"
CLASSIC_PHONE = "app/src/main/java/com/pricealert/dossier/ui/markets/ReplayOverlay.kt"
CLOCK_WEB = "app/src/main/assets/remote/js/replay-timeframes.js"
BENTO_WEB = "app/src/main/assets/remote/js/bento/flows.js"
CLASSIC_WEB = "app/src/main/assets/remote/js/views/historical-backtest.js"

protocol = read(PROTOCOL)
download = read(DOWNLOAD)
routes = read(ROUTES)
state = read(STATE)

# ------------------------------------------------------------ 1. the producer
# One formatter, six digits, used by everything on the phone.
check('fun monthLabel(month: YearMonth): String = "%04d%02d"' in protocol,
      "DukascopyProtocol.monthLabel(YearMonth) must be the one six-digit formatter")
check("fun monthLabel(day: LocalDate): String = monthLabel(YearMonth.from(day))" in protocol,
      "the day overload must reuse the same formatter")
check('"%04d%02d".format' not in protocol.split("fun monthLabel", 1)[1].split("fun parseMonth", 1)[0]
      .replace('"%04d%02d".format(Locale.US, month.year, month.monthValue)', ""),
      "no second formatter may live next to monthLabel")
check("fun label(month: YearMonth): String = DukascopyProtocol.monthLabel(month)" in download,
      "DukascopyDownload.label must delegate to the one formatter")
check('"%04d%02d"' not in download, "DukascopyDownload must not format a month itself")
check("rangeMonths" in read(CLOCK_WEB) and "padStart(2, '0')" in read(CLOCK_WEB),
      "the browser's rangeMonths must emit the same six-digit label")

# ------------------------------------------------------------- 2. the parser
block = protocol.split("fun parseMonth(", 1)[1].split("fun parseDay(", 1)[0]
check('text.matches(Regex("\\\\d{6}"))' in block,
      "parseMonth must recognise the six-digit label the app produces")
check("YearMonth.of(" in block,
      "the six-digit branch must build the month from its year and month numbers")
if "text.matches(" in block and "YearMonth.of(" in block:
    check(block.index("text.matches(") < block.index("YearMonth.of("),
          "the six-digit branch must be checked before anything is parsed")
# The old dead shape: parse first, then demand a shape the parser rejects.
check("getOrNull()?.takeIf { label.matches" not in block,
      "parseMonth must not parse a label and then require a different spelling")
check("label.matches(Regex(\"\\\\d{6}\"))" not in block,
      "parseMonth must not require six digits of a string it hands to YearMonth.parse")

# -------------------------------------------------- 3. nobody parses it alone
check(routes.count("DukascopyProtocol.parseMonth(") == 1,
      "the download route must read the month with the shared parser")
check("DukascopyProtocol.parseMonth(period)" in download,
      "DukascopyDownload.month must read the month with the shared parser")
check("parseMonth(label)" in protocol.split("fun isRefreshTarget", 1)[1].split("}", 1)[0],
      "isRefreshTarget must use the shared parser")
check("Invalid history period" not in routes and "Invalid history period" not in download,
      "an unreadable month must not be reported as 'Invalid history period <label>'")

# ------------------------------- 4. a date before the series starts is answered
# The prompt's floor is the provider's first day, so 1 Jan 2000 cannot be picked
# for a series that starts in 2003, and the phone says which day it starts.
check("val seriesStartMs: Long" in state, "ChartReplayState must expose the series start")
for path, text in ((BENTO_PHONE, read(BENTO_PHONE)), (CLASSIC_PHONE, read(CLASSIC_PHONE)),
                   (STATE, state)):
    if path == STATE:
        check("seriesStartMs" in text and "the range starts there" in text,
              "a date before the series must be clipped to it, with the day named")
    else:
        check("state.seriesStartMs" in text,
              f"{path} must floor its date field on the provider's first day")
raw = [line for line in state.splitlines() if "message" in line and "Invalid history period" in line]
check(not raw, "the phone must never put a raw period label in front of a trader")
check("series starts ${replayDayLabel(since)}" in state,
      "the phone must say which day the provider's series starts")

# --------------------------------------- 5. the browser floors its window too
for path in (BENTO_WEB, CLASSIC_WEB):
    text = read(path)
    check("info.since" in text, f"{path} must floor its date window on the provider's first day")

# ------------------------------------------------- 6. the browser walk, executed
node = shutil.which("node")
if node:
    done = subprocess.run([node, "--experimental-default-type=module",
                           "tools/tests/replay-download-range.mjs"],
                          capture_output=True, text=True, timeout=120, cwd=ROOT)
    check(done.returncode == 0 and "one month list for every surface" in done.stdout,
          "replay-download-range.mjs failed:\n" + (done.stdout + done.stderr).strip())
else:
    check(False, "node is required to execute the browser's month walk")

if FAILS:
    print(f"{len(FAILS)} problem(s):")
    for problem in FAILS:
        print(f"  {problem}")
    sys.exit(1)
print("OK — every surface sends a six-digit month, and the one parser reads it")
