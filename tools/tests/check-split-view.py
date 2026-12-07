#!/usr/bin/env python3
"""Guards the split view: one layout model, one shared chart, extra panes both sides.

The feature only works when four layers agree, and none of them can be compiled
here (the phone module needs the Android SDK):

  phone data   data/local/ChartPanes.kt        ChartPaneLayout + the extra feeds
  phone routes remote/FeatureRoutes.kt         /api/markets/panes{,/layout,/open}
  phone wiring PriceAlertApp.kt, RemoteSync.kt chartPanes, panes.update
  phone UI     ui/markets/MarketsScreen.kt     layout button + SplitChartGrid, one indicator VM per pane
  web          js/views/markets.js, dossier.css one grid, one chart per pane

Run: python3 tools/tests/check-split-view.py
"""
from __future__ import annotations

import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
APP = ROOT / "app/src/main/java/com/pricealert/dossier"
WEB = ROOT / "app/src/main/assets/remote"

problems: list[str] = []


def read(path: Path) -> str:
    if not path.exists():
        problems.append(f"{path.relative_to(ROOT)}: missing")
        return ""
    return path.read_text()


def need(text: str, needle: str, where: str) -> None:
    if needle not in text:
        problems.append(f"{where}: missing `{needle}`")


def forbid(text: str, needle: str, where: str) -> None:
    if needle in text:
        problems.append(f"{where}: still contains `{needle}`")


def between(text: str, start: str, end: str) -> str:
    index = text.find(start)
    if index < 0:
        return ""
    stop = text.find(end, index + len(start))
    return text[index:] if stop < 0 else text[index:stop]


# --------------------------------------------------------------------- phone data
panes = read(APP / "data/local/ChartPanes.kt")
if panes:
    need(panes, "enum class ChartPaneLayout", "ChartPanes.kt")
    for entry in (
        'SINGLE("single", "One chart", 1, 1)',
        'SPLIT_V("split-v", "Two columns", 1, 2)',
        'SPLIT_H("split-h", "Two rows", 2, 1)',
        'GRID("grid", "Four panes", 2, 2)',
        'SIX("six", "Six panes", 2, 3)',
        'NINE("nine", "Nine panes", 3, 3)',
    ):
        need(panes, entry, "ChartPanes.kt")
    for needle in (
        "val count: Int get() = rows * columns",
        "fun next(): ChartPaneLayout",
        "val all: List<ChartPaneLayout> = entries",
        "fun of(id: String?): ChartPaneLayout",
        "class ChartPanes(private val http: OkHttpClient, val primary: TradingViewChartFeed)",
        "val feeds: List<TradingViewChartFeed> get() = listOf(primary) + _extra.value",
        "fun setLayout(next: ChartPaneLayout)",
        "fun feed(index: Int): TradingViewChartFeed?",
        "fun open(index: Int, symbol: String, interval: String, bars: Int? = null): Boolean",
        "if (index !in 0 until _layout.value.count) return false",
        "TradingViewChartFeed(http, secondCandleStore = primary.secondCandleStore)",
        "added.forEach { it.open(source.symbol, source.interval, source.requestedBars) }",
    ):
        need(panes, needle, "ChartPanes.kt")

app = read(APP / "PriceAlertApp.kt")
if app:
    need(app, "lateinit var chartPanes: ChartPanes", "PriceAlertApp.kt")
    need(app, "chartPanes = ChartPanes(http, chartFeed)", "PriceAlertApp.kt")
    need(app, "import com.pricealert.dossier.data.local.ChartPanes", "PriceAlertApp.kt")

# ------------------------------------------------------------------- phone routes
routes = read(APP / "remote/FeatureRoutes.kt")
if routes:
    need(routes, 'get("panes")', "FeatureRoutes.kt")
    need(routes, 'post("panes/layout")', "FeatureRoutes.kt")
    need(routes, 'post("panes/open")', "FeatureRoutes.kt")
    need(routes, "ChartPaneLayout.of(requested)", "FeatureRoutes.kt")
    need(routes, "deps.app.webChartPanes.setLayout(layout)", "FeatureRoutes.kt")
    need(routes, "deps.app.webChartPanes.open(index, meta.symbol, interval, bars)", "FeatureRoutes.kt")
    need(routes, "private fun panesJson(panes: ChartPanes): JSONObject", "FeatureRoutes.kt")
    need(routes, '.put("count", layout.count)', "FeatureRoutes.kt")
    need(routes, '.put("columns", layout.columns)', "FeatureRoutes.kt")
    need(routes, "ChartPaneLayout.all.forEach { option ->", "FeatureRoutes.kt")
    need(routes, '.put("layouts", layouts)', "FeatureRoutes.kt")
    json = between(routes, "private fun panesJson", "private fun ")
    if json and "panes.feeds.take(layout.count)" not in json:
        problems.append("FeatureRoutes.kt: panesJson must only report the panes the layout shows")

features = read(APP / "remote/RemoteFeatures.kt")
if features:
    for needle in (
        'id = "panes"',
        'op("panes", "Charts on screen", "GET", "/api/markets/panes", "read")',
        '"POST", "/api/markets/panes/layout"',
        '"POST", "/api/markets/panes/open"',
    ):
        need(features, needle, "RemoteFeatures.kt")

# ------------------------------------------------------------------ phone wiring
sync = read(APP / "remote/RemoteSync.kt")
if sync:
    need(sync, "collectPanes()", "RemoteSync.kt")
    need(sync, 'sockets.broadcast(\n                                "panes.update",', "RemoteSync.kt")
    need(sync, "app.webChartPanes.extra.collectLatest", "RemoteSync.kt")
    need(sync, ".put(\"index\", offset + 1)", "RemoteSync.kt")
    if "            collectPanes()," not in sync:
        problems.append("RemoteSync.kt: collectPanes() is not started with the other collectors")

# ---------------------------------------------------------------------- phone UI
screen = read(APP / "ui/markets/MarketsScreen.kt")
if screen:
    for needle in (
        "val paneLayout: StateFlow<ChartPaneLayout> = container.chartPanes.layout",
        "val paneFeeds: StateFlow<List<TradingViewChartFeed>> = container.chartPanes.extra",
        "fun setPaneLayout(layout: ChartPaneLayout)",
        "ChartPaneLayout.all.forEachIndexed { index, option ->",
        "DropdownMenu(expanded = layoutMenuOpen",
        "private fun RowScope.FeedPane(",
        "fun selectPane(index: Int, symbol: String, interval: String)",
        "import androidx.compose.material.icons.filled.GridView",

        "private fun SplitChartGrid(",
        "private fun RowScope.FeedPane(",
        "private fun RowScope.PaneChart(",
        "private data class ChartPaneStyle(",
        "if (paneLayout.count > 1) {",
        # Every pane owns its own indicator view model, overlays and quick list.
        "private data class PaneIndicatorUi(",
        "private data class PaneIndicators(",
        "private fun rememberPaneIndicators(index: Int, snapshot: ChartSnapshot): PaneIndicators",
        "private fun paneSnapshot(index: Int, primary: ChartSnapshot, extra: List<TradingViewChartFeed>): ChartSnapshot",
        "paneIndicators += rememberPaneIndicators(index, rememberReplaySnapshot(snapshot, replayState, primary = index == 0))",
        "panes = paneUi,",
        "viewModel = focusedIndicators.vm",
    ):
        need(screen, needle, "MarketsScreen.kt")
    for stale in (
        "val indicatorsVm: IndicatorsViewModel",
        "val layers = if (index == focused) overlaysOn else emptyList()",
        "indicatorLayers = indicators",
    ):
        forbid(screen, stale, "MarketsScreen.kt")
    grid = between(screen, "private fun SplitChartGrid(", "private fun RowScope.FeedPane(")
    # One generic rows x columns loop, so a new layout needs no new branch here.
    for needle in (
        "for (row in 0 until layout.rows)",
        "for (column in 0 until layout.columns)",
        "panes: List<PaneIndicatorUi>",
        "val paneUi = panes.getOrNull(index)",
        "primary, 0, style, paneUi, tool, onTool, settings, onDrawings,",
        "extra.getOrNull(index - 1), index, style, paneUi, tool, onTool, settings, onDrawings,",
    ):
        if needle not in grid:
            problems.append(f"MarketsScreen.kt: SplitChartGrid is missing `{needle}`")
    if "ChartPaneLayout.SPLIT_V ->" in grid:
        problems.append("MarketsScreen.kt: SplitChartGrid still hard-codes a layout branch")
    forbid(grid, "if (index == focused) overlaysOn", "MarketsScreen.kt")
    pane = between(screen, "private fun RowScope.PaneChart(", "/** Solid -> dashed")
    if pane:
        # Every pane is drawable now: the user reported that the drawing tools only
        # worked on the first chart. A pane decodes its own sheet from its own
        # symbol/timeframe key, so what is drawn in one pane never lands in another.
        for required in ("drawings =", "onAddDrawing", "onUpdateDrawing", "drawingKey"):
            if required not in pane:
                problems.append(f"MarketsScreen.kt: a pane must be drawable (`{required}` is missing)")
        if "ChartDrawings.decode(settings.chartDrawings, drawingKey)" not in pane:
            problems.append("MarketsScreen.kt: a pane must decode its own drawing sheet")
        # Alerts stay on the focused chart only: one alert line, one price source.
        if "alertLine =" in between(screen, "private fun RowScope.FeedPane(", "private fun RowScope.PaneChart("):
            problems.append("MarketsScreen.kt: extra panes must not carry the alert line")
        for needle in (
            "layers = paneUi?.layers.orEmpty()",
            "paneUi?.let { ui ->",
            "QuickIndicatorList(",
            "ui.active, ui.hidden, ui.tableIds, ui.expandedTables",
            "ui.listExpanded, ui.onListExpanded, ui.onVisibility, ui.onTable",
        ):
            if needle not in pane:
                problems.append(f"MarketsScreen.kt: a pane is missing `{needle}`")

vm = read(APP / "ui/indicators/IndicatorsViewModel.kt")
if vm:
    need(vm, "fun unbind()", "IndicatorsViewModel.kt")
    need(vm, "collectJob?.cancel()", "IndicatorsViewModel.kt")

# --------------------------------------------------------------------------- web
markets = read(WEB / "js/views/markets.js")
if markets:
    for needle in (
        "function openLayoutMenu()",
        "async function chooseLayout(id)",
        "el('div', { class: 'chart-layout-list' }, ...rows)",
        "paneLayouts = payload.layouts",
        "const paneGrid = el('div', { class: 'chart-grid', 'data-layout': 'single' }, chartRoot)",
        "const paneCharts = new Map()",
        "function applyPanes(payload)",
        "api.get('/api/markets/panes')",
        "api.post('/api/markets/panes/layout', { layout: id })",
        "api.post('/api/markets/panes/open', { index: paneIndex, symbol, interval: chosen, bars:",
        "chartRoot.addEventListener('pointerdown', () => focusPane(0), true)",
        "function focusedSnapshot()",
        "bus.on('panes.update'",
        # A pane's box opens the same floating menu as pane 0, never a modal, and
        # a pane is fully drawable with its own sheet.
        "const paneChart = createChart(root, {",
        "onBoxAlert: (box, point) => openObjectMenu(box ? { ...box, kind: 'box', pane: index } : null, point)",
        "onLevel: (level, point) => openObjectMenu(level ? { ...level, pane: index } : null, point)",
        "paneGrid.append(drawingMenu)",
        "paneGrid.append(objectMenu)",
        "persistDrawingsForPane(entry.snapshot, list)",
        # One sheet per instrument: a commit or a live drag on any pane repaints
        # every sibling of the same symbol, main chart included.
        "function mirrorDrawings(source, symbol, list, mirrorOnly)",
        "function applySymbolDrawings(symbol, list)",
        # The hovered pane's crosshair answers on all of its siblings.
        "function mirrorHover(source, symbol, hover)",
        "onHover: (hover) => mirrorHover(entry.chart, entry.snapshot?.symbol, hover)",
        "onToolChange: selectDrawingTool",
        "const objectMenu = el('div', {",
        "function placeMenuInPane(menu, root, point)",
        "positionDrawingMenu(drawing, root, anchor)",
        "onSelectionChange: (drawing, selection = [], reason = 'tap', anchor = null) =>",
        "onLevel: (level, point) => openObjectMenu(level, point)",
        "function currentChartStyle()",
        "paneChart.setStyle(currentChartStyle())",
        "for (const target of [chart, ...[...paneCharts.values()].map((entry) => entry.chart)])",
        "paneGrid.dataset.layout = paneLayout.id",
        "layoutButton.setAttribute('aria-pressed', String(paneLayout.count > 1))",
    ):
        need(markets, needle, "markets.js")
    if "paneGrid.appendChild(root)" not in markets:
        problems.append("markets.js: extra panes are never added to the grid")
    # The card must hold the grid, not the bare chart root, or extra panes never show.
    if "    chartRoot);" in markets:
        problems.append("markets.js: the chart card still mounts chartRoot instead of paneGrid")

chart = read(WEB / "js/chart.js")
if chart:
    # A gesture reports itself while it moves, and a pane can wear another
    # pane's crosshair: the two primitives the split view mirrors with.
    for needle in (
        "function queueLiveDrawings()",
        "function endLiveDrawings()",
        "function drawMirroredCrosshair(width)",
        "setMirrorDrawings(next)",
        "setCrosshairMirror(point)",
        "function notifySelection(reason = 'tap', anchor = null) { onSelectionChange?.(selectedDrawing(), selectedDrawings(), reason, anchor); }",
        "onBoxAlert?.(boxOf(drawing), interaction)",
    ):
        need(chart, needle, "chart.js")

css = read(WEB / "styles/dossier.css")
if css:
    for needle in (
        ".chart-grid { display: grid",
        ".chart-grid[data-layout='split-v']",
        ".chart-grid[data-layout='split-h']",
        ".chart-card:not(.chart-card--full) > .chart-body { grid-column: 1 / -1; }",
        ".chart-body > .chart-grid { grid-column: 1; grid-row: 1; min-width: 0; min-height: 0; }",
        ".chart-grid[data-layout='grid']",
        ".chart-grid[data-layout='six']",
        ".chart-grid[data-layout='nine']",
        ".chart-layout-item {",
        ".chart-card--full > .chart-body { grid-column: 1; grid-row: 3; min-height: 0; }",
        ".chart-card--full > .chart-body > .chart-grid { height: 100%; min-height: 0; }",
        ".chart--pane { position: relative;",
        ".chart-pane__label {",
        ".chart-head__actions {",
    ):
        need(css, needle, "dossier.css")

index = read(WEB / "index.html")
if index:
    forbid(index, "chart-grid", "index.html")  # panes are built by the view, not the shell

# ------------------------------------------------- full screen keeps the panes
# The multi-chart is a viewing mode, not a card ornament: opening the full-screen
# window used to collapse it to one chart. The dialog now takes the same layout,
# feeds and focus as the card and draws the same grid.
dialog = between(screen, "private fun FullscreenChartDialog(", "private fun AlertSheet(")
need(dialog, "paneLayout: ChartPaneLayout = ChartPaneLayout.SINGLE", "MarketsScreen.kt / FullscreenChartDialog")
need(dialog, "paneFeeds: List<TradingViewChartFeed>", "MarketsScreen.kt / FullscreenChartDialog")
need(dialog, "if (paneLayout.count > 1) SplitChartGrid(", "MarketsScreen.kt / FullscreenChartDialog")
need(dialog, "focused = focusedPane", "MarketsScreen.kt / FullscreenChartDialog")
need(dialog, "onFocus = onFocusPane", "MarketsScreen.kt / FullscreenChartDialog")
need(screen, "paneLayout = paneLayout,", "MarketsScreen.kt / fullscreen call site")
# Only the Activity root should intercept touches during fullscreen.
need(screen, "FullscreenChartLayer {", "MarketsScreen.kt")
assert "if (fullscreenChart) Modifier.pointerInput" not in screen

# -------------------------------------------------------------------------- docs
doc = read(ROOT / "docs/chart-split-view.md")
if doc:
    forbid(doc, "Status: design", "docs/chart-split-view.md")
    need(doc, "Status: implemented", "docs/chart-split-view.md")
    for path in ("ChartPanes.kt", "/api/markets/panes", "panes.update", "chart-grid"):
        need(doc, path, "docs/chart-split-view.md")
    need(doc, "one `IndicatorsViewModel` per pane", "docs/chart-split-view.md")
    forbid(doc, "only the focused pane shows indicator overlays", "docs/chart-split-view.md")
    forbid(doc, "through the focused-pane gate", "docs/chart-split-view.md")

parity = read(ROOT / "docs/chart-parity.md")
if parity:
    forbid(parity, "split view — phone and web", "docs/chart-parity.md")
    need(parity, "one indicator view model per pane", "docs/chart-parity.md")
    forbid(parity, "the app has a single list", "docs/chart-parity.md")

if problems:
    print(f"{len(problems)} problem(s):")
    for problem in problems:
        print(f"  {problem}")
    sys.exit(1)

print(
    "OK — split view parity: one ChartPaneLayout on both surfaces, pane 0 stays the shared "
    "chart, extra panes stream as panes.update, and every phone pane owns its own indicators"
)
