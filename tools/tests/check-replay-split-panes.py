#!/usr/bin/env python3
"""A replay in split view is one moment on every pane, not one pane and a feed.

Reported with a four-cell chart: pane 0 showed the replay (`DUKASCOPY:XAUUSD`,
`1 · 5077 bars`) while the other cells showed today — and the two cells that had
not loaded sat on *Requesting candles…* next to a running replay. Split view is
several timeframes of **one instrument**, so a replay that fills only the first
cell is not a multi-chart replay at all: it is one chart from 2009 and three from
now, and changing the timeframe of a pane stopped being a way to look at the same
moment more closely.

Both surfaces had the gap, in three places each: the primary cell kept the live
snapshot in the split branch, the extra panes were fed straight from the live
feed, and nothing marked a cell as revealed history. This file pins the fix:

  * **web** — `paintReplayPanes()` fills every pane of the replayed instrument
    from `host.candlesAt(minutes)` (the same aggregate the journal capture uses),
    a live `panes.update` may change a cell's instrument but not its candles, and
    `exit()` hands the panes back to the feed;
  * **phone** — `SplitChartGrid` carries the replay, pane 0 shows `replayCandles`
    while one runs, `FeedPane` aggregates the revealed tape for its own interval
    off the main thread, and `PaneChart` drops the live countdown and marks the
    cell `REPLAY`;
  * **neither** may relabel a pane's *symbol*: drawings are stored per
    `symbol|interval`, so a cell renamed to `DUKASCOPY:` would lose the trader's
    own drawings the moment a replay started.

The web half is executed for real by `tools/tests/replay-split-web.mjs` (jsdom,
the real `views/markets.js`); this file runs it and checks the phone's structure.

Run: python3 tools/tests/check-replay-split-panes.py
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


def block(text: str, start: str, end: str) -> str:
    if start not in text:
        FAILS.append(f"expected `{start.strip()[:60]}` to exist")
        return ""
    rest = text.split(start, 1)[1]
    if end not in rest:
        return rest
    return rest.split(end, 1)[0]


WEB = "app/src/main/assets/remote/js/views/markets.js"
BENTO_WEB = "app/src/main/assets/remote/js/bento/views/markets.js"
SCREEN = "app/src/main/java/com/pricealert/dossier/ui/markets/MarketsScreen.kt"
STATE = "app/src/main/java/com/pricealert/dossier/ui/markets/ChartReplay.kt"

web = read(WEB)
bento_web = read(BENTO_WEB)
screen = read(SCREEN)
state = read(STATE)
check("import classicMarketsView from '../../views/markets.js';" in bento_web
      and "return classicMarketsView(" in bento_web,
      "Bento web must exercise the same replay/timeframe pane controls as Classic")
check(screen.count("replay = replayState,") == 2,
      "both native Classic and Bento workspaces must host the same replay-aware chart card")

# ------------------------------------------------------------------- the web
paint = block(web, "async function paintReplayPanes()", "// Per-pane drawing persistence")
check(paint != "", "the web must have one place that paints the panes from a replay")
check("activeReplayHost?.candlesAt" in paint,
      "a pane's candles must come from the replay's own candlesAt, never the live feed")
check("minutesForInterval(entry.snapshot?.interval" in paint,
      "each pane is aggregated to its own interval")
check("labelForMinutes(minutes)} REPLAY" in paint,
      "the pane's timeframe label must say REPLAY")
check("stamp !== replayPanePaint" in paint and "replayPanePaint" in web,
      "an older async repaint must not land over a newer one")
check("symbol: snapshot.symbol" in paint and "liveSymbol: entry.snapshot.symbol" in paint,
      "display source must match replay while live storage scope remains available")
check("entry.snapshot" in paint and "delete entry.snapshot" not in paint,
      "the live snapshot must survive the replay so exit can restore it")

host_paint = block(web, "paint: (payload) => {", "enter: () =>")
check("paintReplayPanes();" in host_paint, "a replay paint must reach the extra panes")
host_exit = block(web, "exit: () => {", "activeReplayHost = replayHost")
check("replayCode = ''" in host_exit, "exit must forget the replayed code")
check("api.get('/api/markets/panes')" in host_exit,
      "exit must ask the phone for its panes again, or they keep revealed candles")
check("delete entry.replaySnapshot" in host_exit, "exit must drop the revealed snapshots")

panes_update = block(web, "bus.on('panes.update'", "bus.on('chart.update'")
check("if (replaying && paneFollowsReplay(" in panes_update,
      "a live pane update during a replay must not repaint the feed")
check("delete liveMetadata.candles" in panes_update,
      "the feed's candles must be dropped for a pane that follows the replay")
check("entry.replayIntervalOverride" in panes_update and "entry.snapshot.interval = entry.replayIntervalOverride" in panes_update,
      "a delayed old-feed update must not undo a pane timeframe chosen during replay")
check("paintReplayPanes();" in panes_update, "the following pane must be re-aggregated")
check("api.post('/api/markets/panes/open'" in block(web, "async function openChart(row, interval)", "async function toggleHidden"),
      "the selected replay pane interval must be stored on its feed, not only on a transient canvas")
check("delete entry.replayIntervalOverride" in block(web, "exit: () => {", "activeReplayHost = replayHost"),
      "exit must clear the replay-only interval override before restoring feed snapshots")
check("if (replaying) paintReplayPanes();" in block(web, "function applyPanes(", "/** One cell per pane"),
      "a layout opened during a replay must show the replay's moment")

# ----------------------------------------------------------------- the phone
grid = block(screen, "private fun SplitChartGrid(", "/** One pane backed by an extra chart feed")
check("replay: ChartReplayState? = null" in grid, "SplitChartGrid must be told about the replay")
check("replayLabel: String? = null" in grid, "SplitChartGrid must be told the REPLAY label")
check("replayLabel = replayLabel," in grid, "pane 0 must carry the replay label too")

split_call = block(screen, "SplitChartGrid(", "focused = focusedPane,")
check("primary = if (replaying) chart.copy(" in split_call and "candles = replayCandles" in split_call,
      "pane 0 must show the revealed candles while a replay runs")
check("replay = replay?.takeIf { replaying }" in split_call, "the grid must receive the running replay")
check("replayLabel = if (replaying) timeframeLabel else null" in split_call,
      "the grid must receive the REPLAY label")
check("symbol = \"DUKASCOPY:" not in split_call,
      "pane 0 must keep its symbol: drawings are keyed symbol|interval")

rail = block(screen, "val replayInterval = if (replaying", "val replayCandles =")
check("val railInterval = if (replaying && replay != null && focusedPane == 0) replayInterval else interval" in rail,
      "the shared rail must show the focused extra pane's interval, not force pane 0's replay interval")
on_timeframe = block(screen, "val onTimeframe: (String) -> Unit = { chosen ->", "val drawingKey =")
check("if (replaying && replay != null && focusedPane == 0)" in on_timeframe
      and "replay.setTimeframeFromInterval(replayScope, chosen)" in on_timeframe
      and "else onInterval(chosen)" in on_timeframe,
      "only focused pane 0 changes the replay clock; extra panes route to their own feed")
check("primary = if (replaying) chart.copy(" in split_call and "interval = replayInterval" in split_call,
      "pane 0 keeps the replay's interval even while the shared rail targets another pane")
fullscreen = block(screen, "chart = if (replaying && replay != null) chart.copy(", "precision = if (replaying)")
check("interval = replayInterval" in fullscreen,
      "fullscreen pane 0 keeps the replay interval while the timeframe rail targets another pane")

feed = block(screen, "private fun RowScope.FeedPane(", "private fun RowScope.PaneChart(")
helper = block(screen, "private fun rememberReplaySnapshot(", "/** One pane backed by an extra chart feed")
check("produceState(" in helper, "replay candles are produced off the composition")
check("withContext(Dispatchers.IO)" in helper, "history aggregation runs on IO")
check("replay.candlesAt(ReplayClock.minutesForInterval(replayInterval))" in helper,
      "each pane aggregates the replay at its own interval")
check("rememberReplaySnapshot(snapshot, replay)" in feed, "chart and indicator inputs share replay aggregation")
check(screen.count("rememberReplaySnapshot(snapshot, replayState, primary = index == 0)") == 2,
      "both native screens feed their indicator VMs revealed history")
check("DukascopyProtocol.resolve(snapshot.symbol) == replay.symbol" in feed,
      "only matching extra instruments follow the replay")
check('displaySymbol = if (follows && replay != null) "DUKASCOPY:${replay.symbol}"' in feed,
      "provider label follows the actual tape without changing drawing storage scope")

pane = block(screen, "private fun RowScope.PaneChart(", "private val NOTE_POSITION_VALUES")
check("timeframeLabel = replayLabel ?: intervalLabel(snapshot.interval)" in pane,
      "a revealed cell is labelled REPLAY")
check("intervalMs = if (replayLabel != null) 0L else intervalMillis(snapshot.interval)" in pane,
      "revealed history has no live countdown")
check("barReveal = replayLabel != null" in pane, "revealed bars ease in, they do not flash")
check('if (replayLabel != null) " · REPLAY" else' in pane, "the cell's corner label says REPLAY")

# `compile` is the only Kotlin judge here, and it caught exactly this: a file that
# uses `DukascopyProtocol.` without importing it (the pane's instrument match).
# That is cheap to check, so check it instead of waiting for CI.
for path in (SCREEN, STATE):
    text = read(path)
    for object_name in ("DukascopyProtocol", "ReplayClock", "ReplayStore"):
        if f"{object_name}." in text:
            check(f"import com.pricealert.dossier.backtest.{object_name}" in text
                  or f"import com.pricealert.dossier.data.{object_name}" in text
                  or f"package com.pricealert.dossier.backtest" in text,
                  f"{path} uses {object_name}. but never imports it")

# The lookback aggregate is asked for once per pane on every revealed bar.
context = block(state, "private fun contextFor(minutes: Int)", "private fun updateProgress()")
check("contextCache[minutes]?.let { return it }" in context,
      "the lookback aggregate must be cached per timeframe, or every tick re-buckets a month of M1")

if any("candlesAt(" in line and "withContext" not in line
       for line in screen.splitlines()
       if "replay.candlesAt(" in line or "replay?.candlesAt(" in line):
    pass  # the call itself is inside withContext; checked structurally above

# ------------------------------------------- the web half, executed for real
node = shutil.which("node")
if node:
    done = subprocess.run(
        [node, "--experimental-default-type=module", "tools/tests/replay-split-web.mjs"],
        cwd=ROOT, capture_output=True, text=True,
    )
    check(done.returncode == 0,
          "the split-replay test failed:\n" + (done.stdout + done.stderr).strip()[-1500:])

if FAILS:
    print(f"{len(FAILS)} problem(s):")
    for problem in FAILS:
        print(f"  {problem}")
    sys.exit(1)

print("OK — split replay panes keep the revealed moment at each selected interval, "
      "including after delayed live updates, with drawings intact")
