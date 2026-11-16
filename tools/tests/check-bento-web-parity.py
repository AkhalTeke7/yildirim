#!/usr/bin/env python3
"""The remote Bento document must be a full second UI, not a summary.

The rejection was specific: a Classic `AlertScreen` inside an "ALERT CONSOLE"
tile, and Bento sections that only offered a link to the other style. This guard
traces the web side of that contract: every route uses the shared Classic
`/api/*` action layer, the action paths really have Ktor routes, the views own
the Classic flows (share card, replay handover, inbox article, feature gates),
and no designed fixture stands in for phone data.
"""
from __future__ import annotations

import importlib.util
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
W = ROOT / "app/src/main/assets/remote/js/bento"
ASSETS = W.parent
TOOLS = ROOT / "tools"


def read(path: Path) -> str:
    return path.read_text(encoding="utf-8")


spec = importlib.util.spec_from_file_location(
    "remote_endpoint_check", TOOLS / "check-remote-endpoints.py"
)
assert spec and spec.loader
endpoints = importlib.util.module_from_spec(spec)
spec.loader.exec_module(endpoints)
implemented = {
    (method, re.sub(r"\{[^}]+\}", "{}", path))
    for method, path in endpoints.implemented_operations()
}

routes = (
    "markets", "chart-style", "indicators", "analysis", "journal", "alerts",
    "checklist", "sessions", "news", "ai", "settings", "inbox", "feedback",
    "server", "capabilities",
)
for route in routes:
    source = read(W / "views" / f"{route}.js")
    if route == 'markets':
        # Only the chart is explicitly shared with Classic.
        assert "import classicMarketsView from '../../views/markets.js'" in source
        assert "classicMarketsView(" in source and "bus: { on: ctx.on }" in source
        assert "mountClassicChartSurface(page)" in source
    else:
        assert "from '../actions.js'" in source or "from '../data.js'" in source, f"{route} bypasses shared API"
    assert "from '../../ui.js'" not in source, f"{route} mounts a Classic UI control"
    assert "SAMPLE." not in source, f"{route} still reads designed fixtures"

app = read(W / "app.js")
actions = read(W / "actions.js")
data = read(W / "data.js")
flows = read(W / "flows.js")
kit = read(W / "kit.js")
markets = read(W / "views" / "markets.js")
share = read(ASSETS / "share-card.js")
for route in routes:
    key = f"'{route}'" if "-" in route else route
    assert f"{key}: () => import('./views/{route}.js')" in app, \
        f"Bento app lost the {route} view"
assert "enabledRoutes()" in app and "routeAllowed" in app
assert "bottomNav(" in app and "tabIds" in app
assert "getStatus()" in app and "getFeatures()" in app
assert "from './actions.js'" in app
assert "from '../api.js'" in actions
assert "from './actions.js'" in data
assert "export * from './actions.js'" in data

# Every literal action path must be served by a real route, with its method.
method_for = {"get": "GET", "post": "POST", "put": "PUT", "del": "DELETE", "api.text": "GET"}
checked = 0
for line in actions.splitlines():
    if not line.startswith("export") or "/api/" not in line:
        continue
    call = re.search(r"\b(get|post|put|del|api\.text)\(([`'\"])([^`'\"]*)", line)
    if not call:
        continue
    helper, _, path = call.groups()
    path = re.sub(r"\$\{[^}]+\}", "{}", path).split("?")[0]
    if not path.startswith("/api/"):
        continue
    checked += 1
    key = (method_for[helper], "/" + path.strip("/"))
    assert key in implemented, f"{actions} calls {key}, which no Ktor route serves"
assert checked >= 80, f"only {checked} action endpoints were audited"

# No fake market / PnL figures in the kit, and no direct API calls in views.
for fake in ("SAMPLE_CURVE", "sampleBars", "5.74", "4023.02", "'19:00'", "'20:00'"):
    assert fake not in kit, f"Bento kit still invents {fake}"
assert "No candles yet" in kit and "No series yet" in kit
for path in (W / "views").glob("*.js"):
    assert not re.search(r"\bapi\.(?:get|post|put|del)\(", read(path)), \
        f"{path.name} bypasses actions.js"

# Other pages retain Bento flows. Markets mounts the canonical chart.
for token in (
    "readShareImage", "drawShareCard", "parseArticle", "advanceHistoryTrade",
    "aggregateHistory", "mergeReplayBars", "REPLAY_SEED_BARS", "reservedDayStart", "host.paint?.(",
    "host.enter?.(", "host?.exit?.()", "host?.onSendToJournal", "sheet.setTimeframe",
    "Continue across gap", "Stop download", "openShareCardSheet",
):
    assert token in flows, f"flows.js lost Classic-equivalent behaviour: {token}"
# Bucket alignment now lives in the shared simulation helper; Bento uses that
# helper and merges overlapping M1 responses before aggregating them.
replay_simulation = read(ASSETS / 'historical-simulation.js')
assert 'const t = bucketStart(b.t, m);' in replay_simulation
assert 'bars = mergeReplayBars(bars, chunk);' in flows
assert "export { readImage as readShareImage" in share
assert "openShareCard(" not in flows and "openHistoricalBacktest(" not in flows
classic_markets = read(ASSETS / 'views' / 'markets.js')
for token in ('replayOverlay', 'snapshotForJournal', 'replayDialog(',
              'buildDrawingMenu', 'focusedPane', 'sendToJournal(', 'toggleFullChart'):
    assert token in classic_markets, f"Shared chart lost a working control: {token}"
assert 'ctx.chartUi?.replay || openHistoricalBacktest' in classic_markets
assert 'ctx.chartUi?.sendToJournal || openSendToJournal' in classic_markets
chart_dialogs = read(W / 'chart-dialogs.js')
for token in ('indicatorsView', 'chartStyleView', 'openSendToJournalSheet',
              'openHistoricalBacktestSheet', 'priceAlert: alertDialog', 'timeAlert: alertDialog'):
    assert token in chart_dialogs, f'Chart actions must use Bento presentation: {token}'
assert "import { createChartDialogs }" in read(W / 'views' / 'markets.js')
surface = read(W / 'classic-chart-surface.js')
assert "fetch('/styles/dossier.css')" in surface and '@scope (.b-classic-chart)' in surface
assert 'observer.disconnect()' in surface, 'Chart portal styles must be cleaned up'

print(
    f"OK — Bento has {len(routes)} live views, {checked} action endpoints routed, "
    "no fixture data, shared Classic chart, and Bento replay/share-card/article flows"
)
