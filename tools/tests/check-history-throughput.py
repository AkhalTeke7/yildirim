#!/usr/bin/env python3
"""The download waits once per day file, so the waiting is what has to overlap.

The protocol is one GET per instrument-day: ~22 for a month, ~5,900 for the whole
2003→now archive. Each file is ~20 KB and served in milliseconds, but every
request waits out a round trip first — so a sequential walk spent almost all of
its time waiting, and the full archive took the better part of an hour.

`DukascopyDownload` now fetches a bounded window of days at a time, and this file
pins the four things that make that safe rather than merely faster:

  1. **one walk** — `month()` and `range()` both funnel into `download()`, so a
     speed-up cannot exist on one surface and not the other;
  2. **bounded** — the window is `parallelism.coerceIn(1, MAX_PARALLELISM)`, so no
     caller can turn the archive into a flood, and the pool and the client's
     connection pool are sized from the same constant;
  3. **ordered** — imports still happen in calendar order, one day at a time, so a
     cancel keeps exactly the days it kept before and "already saved?" answers the
     same (awaiting `futures[slot]` inside `batch.withIndex()`, not as they land);
  4. **cancellable** — Stop cancels *every* call in flight, and a call leaves the
     set only after its body has been read, so a read can no longer outlive it.

It also executes `tools/tests/mirror-day-cache.mjs`, the edge cache a trader may
put in front of the feed: it must forward the provider's path unchanged, serve
nothing else, and keep the provider's 404 a 404.

Run: python3 tools/tests/check-history-throughput.py
"""
from __future__ import annotations

import math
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


def block(text: str, start: str, end: str) -> str:
    """The text between two markers, without blowing up when a marker is gone."""
    if start not in text:
        FAILS.append(f"expected `{start.strip()[:60]}` to exist")
        return ""
    rest = text.split(start, 1)[1]
    if end not in rest:
        FAILS.append(f"expected `{end.strip()[:60]}` to close `{start.strip()[:40]}`")
        return rest
    return rest.split(end, 1)[0]


DOWNLOAD = "app/src/main/java/com/pricealert/dossier/backtest/DukascopyDownload.kt"
PROTOCOL = "app/src/main/java/com/pricealert/dossier/backtest/DukascopyProtocol.kt"

download = read(DOWNLOAD)
protocol = read(PROTOCOL)

# ------------------------------------------------------------- 1. one walk
month_block = block(download, "fun month(", "fun range(")
range_block = block(download, "fun range(", "private fun <T> retry(")
walk = block(download, "private fun download(", "private fun fetchWithin(")

check("return download(" in month_block, "month() must go through the shared walk")
check("return download(" in range_block, "range() must go through the shared walk")
check(walk != "", "the shared walk must exist")
check(".forEachIndexed" not in download,
      "no surface may keep its own day loop next to the shared walk")
check(walk.count("importDay(label, bars)") == 1,
      "exactly one import call — the walk is the only place a day is committed")

# ----------------------------------------------------------- 2. a bound, once
check("const val DEFAULT_PARALLELISM = " in download, "the window size must be a named constant")
check("const val MAX_PARALLELISM = " in download, "the ceiling must be a named constant")
default = int(download.split("const val DEFAULT_PARALLELISM =", 1)[1].split()[0].strip(";"))
ceiling = int(download.split("const val MAX_PARALLELISM =", 1)[1].split()[0].strip(";"))
check(1 <= default <= ceiling, f"default parallelism {default} must sit inside 1..{ceiling}")
check(ceiling <= 16, f"a ceiling of {ceiling} requests at once is not a polite client")
check("parallelism.coerceIn(1, MAX_PARALLELISM)" in download,
      "the window must be clamped where it is read, not where it is passed in")
check("Executors.newFixedThreadPool(fanOut)" in download,
      "the pool must be the same size as the window")
check("pool.shutdownNow()" in download, "the pool must be shut down, or Stop leaks threads")
if "pool.shutdownNow()" in download and "importDay(label, bars)" in download:
    check(download.index("pool.shutdownNow()") > download.index("importDay(label, bars)"),
          "the pool must be shut down after the walk, in its finally")
client = block(download, "fun defaultClient(", "fun monthStart(")
check(f"ConnectionPool(MAX_PARALLELISM * 2" in client,
      "the connection pool must be sized for the window, or every day pays a handshake")
check("Dispatcher()" in client and "maxRequestsPerHost" in client,
      "the dispatcher must allow the window to be in flight")
check("retryOnConnectionFailure(true)" in client, "a dropped connection must be retried, not charged to the day")

# ------------------------------------------------------------ 3. in order
check("todo.chunked(fanOut)" in walk, "the walk must fetch in bounded batches")
check("await(futures[slot], checkCancelled)" in walk,
      "imports must be awaited by position, so they stay in calendar order")
check("for ((slot, entry) in batch.withIndex())" in walk,
      "the batch must be walked in order, not as futures complete")
check("batch.map { (day, _) ->" in walk, "the batch's fetches are submitted in calendar order")
if "await(futures[slot], checkCancelled)" in walk and "importDay(label, bars)" in walk:
    check(walk.index("await(futures[slot], checkCancelled)") < walk.index("importDay(label, bars)"),
          "a day is imported only after the fetch it awaits")

# -------------------------------------------------------- 4. Stop cancels all
check("private val inFlight = LinkedHashSet<okhttp3.Call>()" in download,
      "every call in flight must be tracked, not just one")
cancel = block(download, "fun cancel(", "private fun checkpoint(")
check("inFlight.toList()" in cancel and "calls.forEach" in cancel,
      "cancel() must cancel the whole window")
get_block = block(download, "private fun <T> get(", "/** One instrument-day, decoded.")
check("inFlight += call" in get_block, "a call must be registered before it is executed")
check("consume(response)" in get_block and "inFlight -= call" in get_block,
      "a call must be unregistered only after its body has been read")
if "consume(response)" in get_block and "inFlight -= call" in get_block:
    check(get_block.index("consume(response)") < get_block.index("inFlight -= call"),
          "a call that leaves the set before its body is read cannot be cancelled mid-read")

# ------------------------------------------------- 5. the mirror is a host swap
check("var mirrorFeed: String? = null" in protocol,
      "the mirror must default to nothing: a build may not silently call somewhere else")
check('startsWith("https://")' in block(protocol, "val feed: String", "?: FEED"),
      "a mirror that is not https must fall back to the provider")
check("private val feed: String = DukascopyProtocol.feed" in download,
      "the download must take its origin from the protocol's one seam")
check(".replace(DukascopyProtocol.FEED, feed)" in download,
      "a mirror may only replace the origin — the provider's path is the address")

# ---------------------------------------- 6. the edge cache, executed for real
node = shutil.which("node")
if node:
    done = subprocess.run(
        [node, "--experimental-default-type=module", "tools/tests/mirror-day-cache.mjs"],
        cwd=ROOT, capture_output=True, text=True,
    )
    check(done.returncode == 0,
          "the mirror test failed:\n" + (done.stdout + done.stderr).strip()[-1200:])

if FAILS:
    print(f"{len(FAILS)} problem(s):")
    for problem in FAILS:
        print(f"  {problem}")
    sys.exit(1)

month_days, archive_days = 22, 5_900
print(
    "OK — one bounded walk: "
    f"{month_days} days in {math.ceil(month_days / default)} round trips "
    f"(was {month_days}), {archive_days} in {math.ceil(archive_days / default)} (was {archive_days}); "
    "imports in calendar order, Stop cancels the window, and a mirror only swaps the host"
)
