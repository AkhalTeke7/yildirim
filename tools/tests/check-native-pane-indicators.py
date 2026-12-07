#!/usr/bin/env python3
"""Guards the Android split view's per-pane indicators.

The phone used to bind one IndicatorsViewModel to the focused pane and paint its
overlays on that pane only. A hide on one chart therefore switched the same
overlay off on every other chart, and the quick list sat over the whole grid.
Now each pane has its own view model, attachments, overlays, hidden eyes, table
controls and collapsible list. Instrument and timeframe changes route to the
focused pane without relabeling the shared primary chart. The full Compose app
build is unavailable without the Android SDK and Gradle dependencies, so this
reads the wiring itself.

Run: python3 tools/tests/check-native-pane-indicators.py
"""
from __future__ import annotations

import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
APP = ROOT / "app/src/main/java/com/pricealert/dossier"
SCREEN = APP / "ui/markets/MarketsScreen.kt"
VM = APP / "ui/indicators/IndicatorsViewModel.kt"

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


screen = read(SCREEN)
if screen:
    # One view model per pane, bound to that pane's own feed and instrument.
    for needle in (
        "private data class PaneIndicatorUi(",
        "private data class PaneIndicators(",
        'androidx.lifecycle.viewmodel.compose.viewModel(key = "markets-indicators-$index")',
        "vm.bindChart(symbol, interval, index)",
        'vm.setCandles(snapshot.candles, if (snapshot.status == "Replay") "replay" else "live")',
        "DisposableEffect(vm) { onDispose { vm.unbind() } }",
        "private fun paneSnapshot(index: Int, primary: ChartSnapshot, extra: List<TradingViewChartFeed>): ChartSnapshot",
        "paneIndicators += rememberPaneIndicators(index, rememberReplaySnapshot(snapshot, replayState, primary = index == 0))",
        "paneIndicators = paneIndicators,",
        "val paneUi = paneIndicators.map { it.ui }",
        "viewModel = focusedIndicators.vm",
    ):
        need(screen, needle, "MarketsScreen.kt")
    for stale in (
        "val indicatorsVm: IndicatorsViewModel",
        "LaunchedEffect(focusedSymbol, focusedInterval)",
        "indicatorsVm.setCandles(",
        "val layers = if (index == focused) overlaysOn else emptyList()",
        "indicatorLayers = indicators",
    ):
        forbid(screen, stale, "MarketsScreen.kt")

    # Timeframe and instrument choices belong to the focused pane. A change in
    # pane 1 must not reuse pane 0's interval or relabel/reopen pane 0.
    for needle in (
        "viewModel.selectPane(focusedPane, focusedSymbol, it)",
        "viewModel.selectPane(focusedPane, focusedSymbol, chosen)",
        "viewModel.selectPane(focusedPane, meta.symbol, focusedInterval)",
        "viewModel.selectChart(meta.symbol, focusedInterval)",
        "val focusedInterval = focusedUi?.interval?.takeIf { it.isNotBlank() } ?: interval",
        "focusedSymbol = focusedSymbol,",
        "focusedPair = focusedPair,",
        "interval = focusedInterval,",
        "val drawingKey = ChartDrawings.key(drawingSymbol, railInterval)",
        "pair = selectionPair,",
    ):
        need(screen, needle, "MarketsScreen.kt / focused-pane market routing")
    market_pickers = re.findall(r"onSelectMarket = \{ meta ->(.*?)\n\s*\},", screen, re.S)
    if len(market_pickers) != 2:
        problems.append(f"MarketsScreen.kt: expected Classic and Bento market pickers, found {len(market_pickers)}")
    for index, block in enumerate(market_pickers):
        primary_branch = block.find("if (focusedPane == 0) {")
        else_branch = block.find("} else {")
        selected = block.find("selectedPair = meta.pair")
        if primary_branch < 0 or else_branch < 0 or not (primary_branch < selected < else_branch):
            problems.append(f"MarketsScreen.kt: market picker {index + 1} must update selectedPair only for pane 0")

    grid = between(screen, "private fun SplitChartGrid(", "private fun RowScope.FeedPane(")
    for needle in (
        "panes: List<PaneIndicatorUi>",
        "val paneUi = panes.getOrNull(index)",
        "if (index == 0) PaneChart(",
        "primary, 0, style, paneUi, tool, onTool, settings, onDrawings,",
        "else FeedPane(",
        "extra.getOrNull(index - 1), index, style, paneUi, tool, onTool, settings, onDrawings,",
    ):
        need(grid, needle, "MarketsScreen.kt / SplitChartGrid")
    forbid(grid, "if (index == focused)", "MarketsScreen.kt / SplitChartGrid")

    pane = between(screen, "private fun RowScope.PaneChart(", "/** Solid -> dashed")
    for needle in (
        "layers = paneUi?.layers.orEmpty()",
        "paneUi?.let { ui ->",
        "QuickIndicatorList(",
        "ui.active, ui.hidden, ui.tableIds, ui.expandedTables",
        "ui.listExpanded, ui.onListExpanded, ui.onVisibility, ui.onTable",
    ):
        need(pane, needle, "MarketsScreen.kt / PaneChart")
    # PaneChart remains a complete chart surface: drawings are keyed by this
    # pane's symbol/timeframe, while replay and alert actions can still reach it.
    for needle in (
        "val drawingKey = ChartDrawings.key(snapshot.symbol, snapshot.interval)",
        "drawings = drawings,",
        "onAddDrawing = addDrawing,",
        "alertLine = alertLine, onPlaceAlert = onPlaceAlert,",
    ):
        need(pane, needle, "MarketsScreen.kt / PaneChart")
    feed = between(screen, "private fun RowScope.FeedPane(", "private fun RowScope.PaneChart(")
    forbid(feed, "alertLine =", "MarketsScreen.kt / FeedPane")

vm = read(VM)
if vm:
    for needle in (
        "fun unbind()",
        "collectJob?.cancel()",
        "recomputeJob?.cancel()",
        '_attached.value = emptyList()',
        '_runtimes.value = emptyList()',
        '_hidden.value = emptySet()',
    ):
        need(vm, needle, "IndicatorsViewModel.kt")

if problems:
    print(f"{len(problems)} problem(s):")
    for problem in problems:
        print(f"  {problem}")
    sys.exit(1)

print("OK — Android split panes own indicator state and focus-aware market/timeframe routing")
