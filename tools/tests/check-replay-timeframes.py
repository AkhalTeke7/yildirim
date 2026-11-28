#!/usr/bin/env python3
"""Source guard for the historical replay's context, timeframes and step rules.

No Android SDK or browser is needed: this checks that the phone, the extracted
HTTP routes, the dashboard modules, the stylesheet and the documentation all
agree on the same fixed UTC−5 M1 bucket semantics.
"""
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]


def read(rel):
    return (ROOT / rel).read_text(encoding="utf-8")


clock = read("app/src/main/java/com/pricealert/dossier/backtest/ReplayClock.kt")
aggregation = read("app/src/main/java/com/pricealert/dossier/backtest/ReplayAggregation.kt")
store = read("app/src/main/java/com/pricealert/dossier/backtest/HistDataStore.kt")
routes = read("app/src/main/java/com/pricealert/dossier/remote/FeatureRoutes.kt")
chart = read("app/src/main/java/com/pricealert/dossier/ui/markets/ChartReplay.kt")
overlay = read("app/src/main/java/com/pricealert/dossier/ui/markets/ReplayOverlay.kt")
screen = read("app/src/main/java/com/pricealert/dossier/ui/markets/MarketsScreen.kt")
js_clock = read("app/src/main/assets/remote/js/replay-timeframes.js")
js_sim = read("app/src/main/assets/remote/js/historical-simulation.js")
js_backtest = read("app/src/main/assets/remote/js/views/historical-backtest.js")
js_markets = read("app/src/main/assets/remote/js/views/markets.js")
css = read("app/src/main/assets/remote/styles/dossier.css")
doc = read("docs/backtest-history.md")

# ---------------------------------------------------------------- shared clock
for text in ("LOOKBACK_MONTHS = 1", "MAX_LOOKBACK_MONTHS = 12", "SEED_BARS = 6",
             "CONTEXT_MAX_BARS = 5_000", "MAX_CONTEXT_M1 = 400_000", "STEP_MS = 80L",
             "OFFSET_MS = 5 * 60 * MINUTE_MS", "Math.floorDiv", "SUPPORTED_MINUTES"):
    assert text in clock, f"ReplayClock.kt is missing {text}"
for minutes in ("2", "10", "45", "120", "180", "300", "MAX_MINUTES"):
    assert minutes in clock.split("SUPPORTED_MINUTES", 1)[1].split("\n", 1)[0], minutes
assert "timeframe.barMs == 0L -> MAX_MINUTES" in clock
assert "timeframe.barMs < MINUTE_MS -> 1" in clock
for text in ("REPLAY_LOOKBACK_MONTHS = 1", "REPLAY_MAX_LOOKBACK_MONTHS = 12",
             "REPLAY_SEED_BARS = 6", "REPLAY_CONTEXT_MAX_BARS = 5_000",
             "REPLAY_STEP_MS = 80", "REPLAY_SPEEDS = [1, 2, 5, 10, 20, 60, 120]",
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
    assert text in store, f"HistDataStore.kt is missing {text}"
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
             "ReplayClock.LOOKBACK_MONTHS", "fun boundChoice",
             "setTimeframeFromInterval", "cycleSpeed", "store.range(symbol, from, until, timeframe)",
             "ReplayClock.bucketEnd(next.time, timeframe)", "sessionStart = startMs",
             "val chartCandles: List<Candle>", "val timeframeLabel: String"):
    assert text in chart, f"ChartReplay.kt is missing {text}"
for text in ("+1 candle", "Speed ${state.speed}×", "REPLAY · ${state.timeframeLabel}",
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

# ------------------------------------------------------------------ docs
assert "execution clock always advances one minute/bar at a time" not in doc
assert "The web replay is a separate historical chart" not in doc
for text in ("one *displayed* candle", "top timeframe rail/dropdown", "Speed 1× / 2× / 5× / 10× / 20× / 60× / 120×",
             "inclusive **end date**", "no `1W` chip", "borrows the page's main chart"):
    assert text in doc, f"docs/backtest-history.md is missing {text}"

print("OK — replay context, shared timeframes, one-candle steps and speed are wired on both surfaces")
