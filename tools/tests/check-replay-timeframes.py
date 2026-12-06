#!/usr/bin/env python3
"""Source guard for the historical replay's context, timeframes and step rules.

No Android SDK or browser is needed: this checks that the phone, the extracted
HTTP routes, the dashboard modules, the stylesheet and the documentation all
agree on the same fixed UTC−5 M1 bucket semantics.
"""
import json
import shutil
import subprocess
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]


def read(rel):
    return (ROOT / rel).read_text(encoding="utf-8")


clock = read("app/src/main/java/com/pricealert/dossier/backtest/ReplayClock.kt")
aggregation = read("app/src/main/java/com/pricealert/dossier/backtest/ReplayAggregation.kt")
store = read("app/src/main/java/com/pricealert/dossier/backtest/ReplayStore.kt")
provider = read("app/src/main/java/com/pricealert/dossier/backtest/DukascopyProtocol.kt")
downloader = read("app/src/main/java/com/pricealert/dossier/backtest/DukascopyDownload.kt")
routes = read("app/src/main/java/com/pricealert/dossier/remote/FeatureRoutes.kt")
chart = read("app/src/main/java/com/pricealert/dossier/ui/markets/ChartReplay.kt")
overlay = read("app/src/main/java/com/pricealert/dossier/ui/markets/ReplayOverlay.kt")
screen = read("app/src/main/java/com/pricealert/dossier/ui/markets/MarketsScreen.kt")
js_clock = read("app/src/main/assets/remote/js/replay-timeframes.js")
js_sim = read("app/src/main/assets/remote/js/historical-simulation.js")
js_backtest = read("app/src/main/assets/remote/js/views/historical-backtest.js")
js_markets = read("app/src/main/assets/remote/js/views/markets.js")
js_flows = read("app/src/main/assets/remote/js/bento/flows.js")
js_flows = read("app/src/main/assets/remote/js/bento/flows.js")
js_sim_result = read("app/src/main/assets/remote/js/replay-simulation.js")
css = read("app/src/main/assets/remote/styles/dossier.css")
chart_frames = read("app/src/main/java/com/pricealert/dossier/data/local/ChartTimeframes.kt")
doc = read("docs/backtest-history.md")

# ---------------------------------------------------------------- shared clock
for text in ("LOOKBACK_MONTHS = 1", "MAX_LOOKBACK_MONTHS = 12", "SEED_BARS = 6",
             "CONTEXT_MAX_BARS = 5_000", "MAX_CONTEXT_M1 = 400_000", "STEP_MS = 1_000L",
             "OFFSET_MS = 5 * 60 * MINUTE_MS", "Math.floorDiv", "SUPPORTED_MINUTES"):
    assert text in clock, f"ReplayClock.kt is missing {text}"
for minutes in ("2", "10", "45", "120", "180", "300", "MAX_MINUTES"):
    assert minutes in clock.split("SUPPORTED_MINUTES", 1)[1].split("\n", 1)[0], minutes
assert "timeframe.barMs == 0L -> MAX_MINUTES" in clock
assert "timeframe.barMs < MINUTE_MS -> 1" in clock
for text in ("REPLAY_LOOKBACK_MONTHS = 1", "REPLAY_MAX_LOOKBACK_MONTHS = 12",
             "REPLAY_SEED_BARS = 6", "REPLAY_CONTEXT_MAX_BARS = 5_000",
             "REPLAY_STEP_MS = 1000", "REPLAY_SPEEDS = [1, 2, 5, 10, 20, 60, 120]",
             "'1D': MAX_MINUTES", "'45M': 45", "Math.floor"):
    assert text in js_clock, f"replay-timeframes.js is missing {text}"
assert "import { bucketStart, normalizeMinutes, SUPPORTED_MINUTES }" in js_sim
assert "export function mergeAggregated" in js_sim and "export function appendAggregated" in js_sim
assert "require(minutes in ReplayClock.SUPPORTED_MINUTES)" in aggregation
assert "internal fun mergeAggregated" in aggregation
assert "internal fun replayChartCandles" in aggregation

# ------------------------------------------------------- store and HTTP routes
# Aggregation runs inside SQLite (one grouped pass, at most CONTEXT_MAX_BARS
# rows cross into Kotlin) — the old path read up to MAX_CONTEXT_M1 M1 bars into
# objects on every timeframe switch.
for text in ("fun range(", "fun aggregate(", "GROUP BY bucket", "ORDER BY bucket DESC",
             "ReplayClock.CONTEXT_MAX_BARS", "ReplayClock.OFFSET_MS"):
    assert text in store, f"ReplayStore.kt is missing {text}"
for text in ('"open", "context", "next"', "contextJson(", "ReplayClock.bucketEnd",
             "store.last(symbol)",
             "ReplayClock.lookbackStart", "ReplayClock.SEED_BARS"):
    assert text in routes, f"FeatureRoutes.kt is missing {text}"
# The replay window is anchored to the bucket start, not to the cursor. Reading
# from the cursor served a partial bucket whenever it had been left mid-bucket,
# so a 5m candle could be built from 2 of its 5 minutes.
assert "store.range(symbol, from, until, minutes)" in routes, \
    "the replay window must start at the bucket, not at the cursor"
assert routes.count("val from = minOf(") == 2, \
    "both replay branches (single step and burst) must anchor to the bucket"
assert "store.range(symbol, after, until, minutes)" not in routes, \
    "the cursor-anchored window is the partial-bucket bug"
assert "store.window(symbol, first.time, 5000)" not in routes, "the old tail-window open is gone"

# ------------------------------------------------------------------ phone UI
for text in ("var context by mutableStateOf", "var speed by mutableStateOf", "var endDate by mutableStateOf",
             "ReplayClock.LOOKBACK_MONTHS", "fun boundArchive",
             "setTimeframeFromInterval", "cycleSpeed", "store.range(symbol, from, until, timeframe)",
             "ReplayClock.bucketEnd(next.time, timeframe)", "sessionStart = startMs",
             "val chartCandles: List<Candle>", "val timeframeLabel: String"):
    assert text in chart, f"ChartReplay.kt is missing {text}"
for text in ('OverlayButton("+1"', 'OverlayButton("${state.speed}×")', "REPLAY · ${state.timeframeLabel}",
             "End date (YYYY-MM-DD, UTC−5, inclusive)", "top timeframe rail"):
    assert text in overlay, f"ReplayOverlay.kt is missing {text}"
assert "listOf(1, 5, 15, 60, 240)" not in overlay, "the separate native timeframe row is gone"
# The phone's replay anchors its window to the bucket too. Reading from the
# cursor returned a partial bucket whenever it was left mid-bucket, which is what
# gave 2m..5m candles holes that 1m did not have.
assert "ReplayClock.bucketStart(next.time, timeframe) - ReplayClock.MINUTE_MS" in chart, \
    "the native replay window must start at the bucket, not at the cursor"
assert "stepTimeframe" not in overlay, "the old one-minute timeframe setter is gone"
for text in ("railInterval", "onTimeframe", "replay.setTimeframeFromInterval",
             "replay?.chartCandles", "interval = railInterval", "onInterval = onTimeframe"):
    assert text in screen, f"MarketsScreen.kt is missing {text}"

# ------------------------------------------------------------ the data provider
# HistData is gone. The replay reads Dukascopy's own day files, so the URL shape
# (a 0-based month, one file per instrument-day), the record layout and the
# namespace the chart is handed must all be the ones the feed really uses.
for text in ('const val FEED = "$ORIGIN/datafeed"', "const val RECORD_BYTES = 24",
             '/${day.year}/$month/$dayOfMonth/BID_candles_min_1.bi5',
             'day.monthValue - 1', "LZMAInputStream", "fun decodeDay(", "fun resolveDigits(",
             "fun months(", "fun daysIn(", "fun dayUrl(", "fun isRefreshTarget(",
             "val INSTRUMENTS: List<ReplayInstrument>"):
    assert text in provider, f"DukascopyProtocol.kt is missing {text}"
assert "org.tukaani:xz" in read("app/build.gradle.kts"), "the bi5 decoder needs the xz LZMA reader"
assert "fun importDay(" in store, "the store commits provider days"
assert "replay-m1.db" in store, "the store is named after the replay, not the old vendor"
for text in ("class DukascopyDownload", "fun cancel(", "class DayUnavailable", "fun month(", "fun range("):
    assert text in downloader, f"DukascopyDownload.kt is missing {text}"
# The chosen start must be honoured: a stored bar that is days away from the
# requested start is "no data for this date", never a silent later start.
assert 'put("reason", reason)' in routes and '"no-data-for-date"' in routes, \
    "the open action must refuse a date the store does not cover"
# Replay-only instruments: the catalog is the picker's source.
assert 'get("history/instruments")' in routes, "the picker needs the instrument catalog"
assert "code = DukascopyProtocol.resolve" in routes or "DukascopyProtocol.resolve(" in routes, \
    "history routes must address instruments by their provider code"
for source in (routes, store, provider):
    for banned in ("HistDataProtocol", "HistDataStore", "HistDataDownload", "importHistDataPeriod", "histdata.com"):
        assert banned not in source, f"{banned} must be gone from the replay data path"
assert not (ROOT / "app/src/main/java/com/pricealert/dossier/backtest/HistDataProtocol.kt").exists(), \
    "the HistData scraper file is deleted"
for text in ("getHistoryProgress", "history/instruments", "Download range", "DUKASCOPY:"):
    assert text in js_flows, f"bento/flows.js is missing {text}"
assert "instrumentSelect" in js_flows, "the replay prompt needs its instrument picker"
assert "rangeMonths(date.value, endDate.value || date.value)" in js_flows, \
    "the download button must fetch exactly the chosen range"

# --------------------------------------------------------------- web dashboard
for text in ("context = Array.isArray(data.context)", "lookbackMonths", "setTimeframe",
             "Speed ${speed}×", "+1 candle", "REPLAY_STEP_MS", "intervalForMinutes(timeframe)",
             "sessionStart = startMs", "history-row"):
    assert text in js_backtest, f"historical-backtest.js is missing {text}"
assert "history-timeframes" not in js_backtest, "no separate web timeframe row"
assert "timeButtons" not in js_backtest, "the old web timeframe buttons are gone"
for text in ("historyDialog?.setTimeframe?.(chosen)", "historyDialog?.getTimeframe?.() || chosen",
             "renderIntervals();"):
    assert text in js_markets, f"markets.js is missing {text}"
assert ".history-timeframes" not in css, "the separate timeframe row is gone from CSS"

# ------------------------------------------- every rail timeframe is derivable
# The provider serves one-minute files only, so *every* chart timeframe has to be
# aggregated from M1. `10M` was missing from the browser's interval map and fell
# through its `?? 1` default: a 10M replay played one-minute candles while the
# rail said 10M. Cross-check the Kotlin rail against the JS map, key by key.
import re as _re
rail_rows = _re.findall(r'^\s{4}[A-Z]\d+\("([^"]+)",\s*"[^"]+",\s*([\d_]+)L\)', chart_frames, _re.M)
assert len(rail_rows) == 17, f"expected 17 chart timeframes, parsed {len(rail_rows)}"
assert "export const MAX_MINUTES = 24 * 60;" in js_clock, "the browser's daily width drifted"
assert "const val MAX_MINUTES = 24 * 60" in clock, "ReplayClock's daily width drifted"
MAX_MINUTES = 24 * 60
interval_block = js_clock.split("export const INTERVAL_MINUTES = {", 1)[1].split("};", 1)[0]
for value, bar_ms in rail_rows:
    milliseconds = int(bar_ms.replace("_", ""))
    minutes = MAX_MINUTES if milliseconds == 0 else (1 if milliseconds < 60_000 else milliseconds // 60_000)
    forms = [f"'{value}': {minutes}"]
    if minutes == MAX_MINUTES:
        forms.append(f"'{value}': MAX_MINUTES")
    assert any(form in interval_block for form in forms), \
        f"the browser map has no entry for rail timeframe {value} -> {minutes} minutes"
assert "'10M': 10" in interval_block, "10M must resolve to ten minutes, not the one-minute fallback"
assert "10: '10M'" in js_clock or "10: '10M'," in js_clock, "ten minutes must travel back to the rail as 10M"
# …and the phone must hand the rail a chip that exists: `10` highlighted none of them.
assert '10 -> "10M"' in clock, "ReplayClock.intervalForMinutes(10) must return the rail's 10M, not 10"
assert '10 -> "10"' not in clock, "ReplayClock still returns the rail-less 10 for ten minutes"

# The matrix itself runs the real modules: aggregation for all 14 timeframes.
node = shutil.which("node")
if node:
    res = subprocess.run([node, "--experimental-default-type=module",
                          "tools/tests/replay-timeframe-aggregation.mjs"],
                         capture_output=True, text=True, timeout=120, cwd=ROOT)
    assert res.returncode == 0 and "all aggregated from M1" in res.stdout, res.stdout + res.stderr

# ------------------------------------------------------- the panel and its verdict
# The replay panel is controls and three figures. The timeframe row belongs to the
# chart's own rail, and the gap paragraph that sat under the buttons was reported
# as extra text: neither may come back to the floating panel.
panel = js_flows.split("function paintOverlay(", 1)[1].split("function paintPrompt(", 1)[0]
assert "timeframeRow()" not in panel, "the replay panel must not carry a timeframe row"
assert "may have been hit inside the gap" not in panel, "the gap paragraph is gone from the panel"
assert "no missing bars were fabricated" not in js_flows, "the gap notice text is gone"
assert "runToken" in js_flows, "Pause must invalidate the in-flight step"
assert "playButton.disabled = !bars.length || pendingGap;" in js_flows, \
    "Pause may never be disabled while a replay is running"
# A simulated trade is settled by the replay itself; the journal must quote that
# verdict (LOSS on a stop) instead of filing a stopped trade as OPEN.
for text in ("export function simulationVerdict", "outcome: stopped", "result: loss ? 'LOSS'"):
    assert text in js_sim_result, f"replay-simulation.js is missing {text}"
assert "const simVerdict = simulationVerdict(simulation);" in js_flows
assert "simulation.open ? 'OPEN'" not in js_flows, "the journal must not decide a simulation from `open`"
assert "settleOpenPosition" in js_flows, "the newest revealed candle must settle the open simulation"
assert "A stop or target may have been hit inside the gap" not in overlay, \
    "the phone's gap paragraph is gone too"

# ------------------------------------------------------------------ docs
assert "execution clock always advances one minute/bar at a time" not in doc
assert "The web replay is a separate historical chart" not in doc
for text in ("one *displayed* candle", "top timeframe rail/dropdown", "Speed 1× / 2× / 5× / 10× / 20× / 60× / 120×",
             "inclusive **end date**", "no `1W` chip", "borrows the page's main chart"):
    assert text in doc, f"docs/backtest-history.md is missing {text}"

# ------------------------------------------- a stopped simulation files as LOSS
# The replay settles a simulated trade on the revealed tape; the journal must
# quote that same verdict. This runs the real modules, so a "still open" row for
# a stopped trade is a failure here and not a matter of reading the source.
node = shutil.which("node")
if node:
    verdict_url = (ROOT / "app/src/main/assets/remote/js/replay-simulation.js").as_uri()
    sim_url = (ROOT / "app/src/main/assets/remote/js/historical-simulation.js").as_uri()
    script = f"""
import {{ simulationVerdict }} from {json.dumps(verdict_url)};
import {{ openHistoryTrade, advanceHistoryTrade, closeHistoryTrade }} from {json.dumps(sim_url)};

const minute = 60_000;
const t0 = 1_700_000_000_000;
const open = openHistoryTrade('LONG', {{ t: t0, c: 1.1000 }}, 1, 1.0950, 1.1100, 0, 0);

const stopped = advanceHistoryTrade(open, {{ t: t0 + minute, o: 1.0990, h: 1.0995, l: 1.0940, c: 1.0952 }});
if (!stopped.trade || stopped.trade.reason !== 'STOP') {{
  throw new Error('the replay must settle a stop, got ' + JSON.stringify(stopped));
}}
const stoppedRow = simulationVerdict({{ ...stopped.trade, uncertain: false }});
if (stoppedRow.result !== 'LOSS' || stoppedRow.outcome !== 'stop' || stoppedRow.open) {{
  throw new Error('a stopped simulation must file as LOSS/stop, got ' + JSON.stringify(stoppedRow));
}}
if (!(stoppedRow.percent < 0)) throw new Error('a stopped simulation must not file a positive percent');
if (stoppedRow.exit !== '1.095') throw new Error('the journal must quote the settled exit, got ' + stoppedRow.exit);

const targeted = advanceHistoryTrade(open, {{ t: t0 + minute, o: 1.1000, h: 1.1105, l: 1.0985, c: 1.1100 }});
if (!targeted.trade || targeted.trade.reason !== 'TARGET') {{
  throw new Error('the replay must settle a target, got ' + JSON.stringify(targeted));
}}
const targetRow = simulationVerdict(targeted.trade);
if (targetRow.result !== 'WIN' || targetRow.outcome !== 'target' || !(targetRow.percent > 0)) {{
  throw new Error('a target hit must file as WIN/target, got ' + JSON.stringify(targetRow));
}}

const stillOpen = simulationVerdict({{ ...closeHistoryTrade(open, {{ t: t0, o: 1.1, h: 1.1002, l: 1.0998, c: 1.1001 }}), open: true }});
if (stillOpen.result !== 'OPEN' || stillOpen.percent !== null) {{
  throw new Error('a running simulation still files as OPEN, got ' + JSON.stringify(stillOpen));
}}
if (simulationVerdict(null) !== null) throw new Error('no simulation means no verdict');
console.log('NODE_REPLAY_JOURNAL_OK');
"""
    res = subprocess.run(
        [node, "--input-type=module", "-e", script],
        capture_output=True, text=True, timeout=30, cwd=ROOT,
    )
    assert res.returncode == 0 and "NODE_REPLAY_JOURNAL_OK" in res.stdout, res.stdout + res.stderr

print("OK — replay context, shared timeframes, one-candle steps, panel composition and simulated-trade verdicts")
