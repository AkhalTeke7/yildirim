#!/usr/bin/env python3
"""The journal's position clock must read the bar length the chart drew.

Reported: on a seconds chart the journal could not tell a stopped position from
an open one. The capture records its timeframe in whole minutes, and
`ReplayClock.minutesForInterval` resolves the seconds chips (`1S` / `5S` /
`10S`) to `1`, so the capture and both send sheets measured a 5S box with a
one-minute bar. Every candle in the box's last 55 seconds then counted as the
one straddling the right edge, whose target may not decide the trade — while
`PriceChart`, which parses the real bar length, printed the verdict.

There is no JVM in this environment, so this guard pins the wiring and the rule.
The behaviour itself is exercised by `tools/tests/native-position-trace/
PositionTraceTest.kt` (`run-native-position-trace.sh`) and, for the browser, by
`chart-position-trace.mjs`.
"""
from __future__ import annotations

import re
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
JAVA = ROOT / "app/src/main/java/com/pricealert/dossier"
trace = (JAVA / "ui/markets/PositionTrace.kt").read_text()
capture = (JAVA / "journal/JournalCaptureService.kt").read_text()
sheet = (JAVA / "ui/journal/SendToJournalSheet.kt").read_text()

# ------------------------------------------------------------------ the wiring

assert "internal fun positionBarIntervalMs(" in trace, "the shared bar length belongs with the clock"
assert "internal fun barIntervalMsOfLabel(" in trace, "the label parser is what PriceChart's own parser mirrors"
assert "import com.pricealert.dossier.ui.markets.positionBarIntervalMs" in capture
assert "import com.pricealert.dossier.ui.markets.positionBarIntervalMs" in sheet
assert "positionBarIntervalMs(capture.timeframeLabel, capture.timeframeMinutes, capture.candles)" in capture, (
    "the capture must read the label before the whole-minute record"
)
assert sheet.count("positionBarIntervalMs(timeframeLabel, timeframeMinutes, candles)") == 2, (
    "both send sheets (Classic and Bento) read the same bar length"
)
# The old body measured every chart with `timeframeMinutes * 60_000L`, which is
# what hid a stop on a seconds chart. It must not come back in either file.
assert "timeframeMinutes * 60_000L" not in capture, "the capture must not measure a seconds chart in minutes"
assert "timeframeMinutes * 60_000L" not in sheet, "a send sheet must not measure a seconds chart in minutes"
# The minutes record still exists (it powers the `tf:` tag); it is the fallback.
assert "timeframeMinutes: Int = 0" in capture

# ------------------------------------------------------------- the label rule


def bar_interval_ms_of_label(label: str | None) -> int | None:
    """Ported from `barIntervalMsOfLabel`."""
    if label is None:
        return None
    head = label.strip().split()[0].upper() if label.strip() else ""
    if not head:
        return None
    for pattern, unit in (
        (r"^(\d+)S$", 1_000),
        (r"^(\d+)M$", 60_000),
        (r"^M(\d+)$", 60_000),
        (r"^(\d+)H$", 3_600_000),
        (r"^(\d+)D$", 86_400_000),
        (r"^(\d+)$", 60_000),
    ):
        found = re.match(pattern, head)
        if found and int(found.group(1)) > 0:
            return int(found.group(1)) * unit
    return None


def position_bar_interval_ms(label: str | None, minutes: int, gaps: list[int]) -> int:
    """Ported from `positionBarIntervalMs`; `gaps` are the newest candle gaps."""
    from_label = bar_interval_ms_of_label(label)
    if from_label is not None:
        return from_label
    if minutes > 0:
        return minutes * 60_000
    return gaps[-1] if gaps and gaps[-1] > 0 else 0


assert bar_interval_ms_of_label("5S") == 5_000
assert bar_interval_ms_of_label("1S") == 1_000
assert bar_interval_ms_of_label("10S") == 10_000
assert bar_interval_ms_of_label("15M") == 900_000
assert bar_interval_ms_of_label("M5 REPLAY") == 300_000
assert bar_interval_ms_of_label("1H") == 3_600_000
assert bar_interval_ms_of_label("1D") == 86_400_000
assert bar_interval_ms_of_label("5") == 300_000
assert bar_interval_ms_of_label("") is None and bar_interval_ms_of_label(None) is None
assert position_bar_interval_ms("5S", 1, [5_000]) == 5_000, "the label wins over the whole-minute record"
assert position_bar_interval_ms(None, 15, [900_000]) == 900_000
assert position_bar_interval_ms(None, 0, [5_000]) == 5_000
assert position_bar_interval_ms(None, 0, []) == 0, "nothing knowable is no clock, not a guessed one"

# ------------------------------------------------- why the bar length matters


def fully_inside(bar_time: int, interval_ms: int, right_edge: int) -> bool:
    """A candle the box may read for its wick: it ends before the right edge."""
    return bar_time + interval_ms <= right_edge


# A 5S box drawn mid-candle (both surfaces place `t1` inside a candle), stopped
# on its tenth candle.
bar_ms = 5_000
start = 2_500
right_edge = start + 14 * bar_ms
stop_candle = 10 * bar_ms
assert fully_inside(stop_candle, position_bar_interval_ms("5S", 1, [bar_ms]), right_edge), (
    "with the real bar length the stop candle is inside the box"
)
assert not fully_inside(stop_candle, 1 * 60_000, right_edge), (
    "with the whole-minute record the same candle straddles the right edge"
)
# The edge candle's stop still counts (a stop is a resting order), so the wrong
# clock no longer hides a stop; it still hides a target, which the edge candle
# may not claim, and it marks the box at the wrong price.

# ------------------------------------------------------------- the edge candle
# The candle holding the right edge decides the stop and the mark, and nothing
# else: its target and its close happen after the box ended. Both twins must
# reach the stop check before the loop leaves the edge candle.

web = (ROOT / "app/src/main/assets/remote/js/drawing/position-trace.js").read_text()
for name, source, target_line, body_indent in (
    ("PositionTrace.kt", trace, "val targetHit = !straddlesEnd &&", " " * 8),
    ("position-trace.js", web, "const targetHit = !straddlesEnd &&", " " * 4),
):
    assert target_line in source, f"{name}'s edge candle must refuse its target"
    head = source.index("sawBar = true")
    region = source[head:source.index(target_line)]
    # A `break` at the loop body's own indentation, before the level checks,
    # is the old "leave the edge candle at its open" rule.
    assert f"\n{body_indent}if (straddlesEnd) break" not in region, (
        f"{name} leaves the edge candle before reading its stop"
    )
    assert "stopHit" in region, f"{name} must test the stop inside the edge candle"

print("OK — the journal's position clock reads the bar length the chart drew, seconds charts included")
