#!/usr/bin/env python3
"""Guard for Replay (Backtest) SL/TP detection and signed (+/-) Journal PnL.

Verifies that:
  1. Phone `PriceChart` derives a real bar duration during Replay & 1D (when
     live countdown `intervalMs == 0L`) and traces Replay positions open-ended
     past their initial 14-bar rectangle width.
  2. Phone & Web `Send to Journal` preserve FX pipette precision across
     `HISTDATA:` symbols, trace both position boxes and labelled Entry/TP/SL
     lines across Replay candles, and never misfile negative expired R as WIN.
  3. Live `JournalTracker` ignores `backtest` trades while Replay advancing
     (`ChartReplay` on Phone and `/api/markets/history` `next` on Web) settles
     open `backtest` trades against revealed bar `[low, high]` with signed `%+.2f%%` PnL.
  4. Phone & Web Journal views always render decided PnL with an explicit `+` or `-`.
"""
from __future__ import annotations

import json
import shutil
import subprocess
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]


def read(rel: str) -> str:
    return (ROOT / rel).read_text(encoding="utf-8")


price_chart = read("app/src/main/java/com/pricealert/dossier/ui/markets/PriceChart.kt")
markets_screen = read("app/src/main/java/com/pricealert/dossier/ui/markets/MarketsScreen.kt")
chart_replay = read("app/src/main/java/com/pricealert/dossier/ui/markets/ChartReplay.kt")
capture_service = read("app/src/main/java/com/pricealert/dossier/journal/JournalCaptureService.kt")
send_sheet = read("app/src/main/java/com/pricealert/dossier/ui/journal/SendToJournalSheet.kt")
resolver = read("app/src/main/java/com/pricealert/dossier/data/journal/JournalResolver.kt")
tracker = read("app/src/main/java/com/pricealert/dossier/data/journal/JournalTracker.kt")
routes = read("app/src/main/java/com/pricealert/dossier/remote/FeatureRoutes.kt")

web_chart = read("app/src/main/assets/remote/js/chart.js")
web_markets = read("app/src/main/assets/remote/js/views/markets.js")
web_send = read("app/src/main/assets/remote/js/views/send-to-journal.js")
web_journal = read("app/src/main/assets/remote/js/views/journal.js")
web_cal_modal = read("app/src/main/assets/remote/js/views/calendar-day-modal.js")

# 1. Phone PriceChart: non-zero barIntervalMs during Replay/1D + open-ended barReveal trace.
assert "parseBarIntervalMs(timeframeLabel)" in price_chart, "PriceChart must parse Replay/1D bar duration"
assert "barIntervalMsState.coerceAtLeast(1L) * 14" in price_chart, "Single-tap position width must use barIntervalMsState"
assert "val traceEnd = if (barReveal) null else drawing.t2" in price_chart, "Replay position trace must stay active past 14 bars"
assert "val legendBar = (if (replaying) replayCandles else chart.candles).lastOrNull()" in markets_screen

# 2. Phone JournalCaptureService & SendToJournalSheet: FX precision, replay trace, signed EXPIRED.
assert "capture.symbol.substringAfter(':')" in capture_service
assert 'val isReplayCapture = capture.journal.equals("backtest", ignoreCase = true) ||' in capture_service
assert 'capture.timeframeLabel.contains("REPLAY", ignoreCase = true)' in capture_service
assert 'val sourceCandles = journalPane?.snapshot?.candles ?: if (replaying) replayCandles else chart.candles' in markets_screen
assert 'chartSnapshot = journalChartSnapshot' in markets_screen
assert 'candles = capture.candles' in capture_service
assert "(verdict.rMultiple ?: 0.0) < 0.0 -> \"LOSS\"" in capture_service
assert "val isReplay = journalSel.equals(\"backtest\", ignoreCase = true)" in send_sheet

# 3. Live tracker isolation + Replay bar settlement on Phone and Web server.
assert '!trade.journal.equals("backtest", ignoreCase = true)' in tracker
assert "fun evaluateReplayBar(" in resolver
assert "suspend fun settleBacktestBars(" in resolver
assert "setScale(5, RoundingMode.HALF_UP).stripTrailingZeros()" in resolver
assert chart_replay.count("JournalResolver.settleBacktestBars(") >= 1, "Phone replay advanceInternal must settle open backtest trades"
assert routes.count("JournalResolver.settleBacktestBars(") >= 2, "Server history next (single & burst) must settle open backtest trades"

# 4. Web chart, Markets replay wiring, Send-to-Journal precision & Journal +/- PnL.
assert r"interval.match(/^(\d+)M?$/)" in web_chart, "Web chart must parse 45M as minutes, not NaN"
assert "const traceEnd = snapshot.replay ? undefined : d.t2;" in web_chart
assert "function snapshotForJournal(source)" in web_markets
assert "formatJournalPrice(value, snapshot?.precision)" in web_send
assert "Number(verdict.rMultiple) < 0 ? 'LOSS'" in web_send
assert "num > 0 ? `+${text}`" in web_journal
assert "num > 0 ? `+${text}`" in web_cal_modal

# 5. Execute behavioral checks against the real ES module position-trace & formatting rules if Node is present.
node = shutil.which("node")
if node:
    trace_url = (ROOT / "app/src/main/assets/remote/js/drawing/position-trace.js").as_uri()
    script = f"""
import {{ positionTrace }} from {json.dumps(trace_url)};

const barMs = 5 * 60_000;
const t0 = 1_700_000_000_000;
const bars = Array.from({{ length: 22 }}, (_, i) => ({{
  t: t0 + i * barMs,
  o: 1.08450,
  h: i === 18 ? 1.08660 : 1.08500,
  l: 1.08410,
  c: i === 18 ? 1.08650 : 1.08460,
}}));

// A 14-bar box expires before bar 18 if clamped to t2, but hits TARGET when open-ended in Replay:
const clamped = positionTrace(bars, t0, 1.08450, 1.08650, 1.08350, barMs, t0 + 14 * barMs);
if (clamped.outcome !== 'expired') throw new Error('expected clamped 14-bar trace to expire, got ' + clamped.outcome);

const replayOpenEnded = positionTrace(bars, t0, 1.08450, 1.08650, 1.08350, barMs, undefined);
if (!replayOpenEnded.closed || replayOpenEnded.outcome !== 'target') {{
  throw new Error('expected open-ended replay trace to hit target on bar 18, got ' + JSON.stringify(replayOpenEnded));
}}
if (Math.abs(replayOpenEnded.rMultiple - 2.0) > 1e-6) {{
  throw new Error('expected +2.0R on target hit, got ' + replayOpenEnded.rMultiple);
}}

// Stop hit on bar 16 for a Short setup:
const shortBars = Array.from({{ length: 20 }}, (_, i) => ({{
  t: t0 + i * barMs,
  o: 1.08450,
  h: i === 16 ? 1.08560 : 1.08480,
  l: 1.08400,
  c: 1.08440,
}}));
const shortReplay = positionTrace(shortBars, t0, 1.08450, 1.08250, 1.08550, barMs, undefined);
if (!shortReplay.closed || shortReplay.outcome !== 'stop' || shortReplay.rMultiple !== -1) {{
  throw new Error('expected short stop -1R on bar 16, got ' + JSON.stringify(shortReplay));
}}
console.log('NODE_REPLAY_TRACE_OK');
"""
    res = subprocess.run(
        [node, "--input-type=module", "-e", script],
        capture_output=True,
        text=True,
        timeout=30,
        cwd=ROOT,
    )
    assert res.returncode == 0 and "NODE_REPLAY_TRACE_OK" in res.stdout, res.stdout + res.stderr

print("OK — Replay SL/TP detection, open-ended trace, FX precision, backtest bar settlement, and +/- Journal PnL verified")
