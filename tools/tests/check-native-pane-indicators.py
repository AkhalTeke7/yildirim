#!/usr/bin/env python3
"""Guards the Android split view's per-pane indicators.

The phone used to bind one IndicatorsViewModel to the focused pane and paint its
overlays on that pane only. A hide on one chart therefore switched the same
overlay off on every other chart, and the quick list sat over the whole grid.
Now each pane has its own view model, attachments, overlays, hidden eyes, table
controls and collapsible list. None of the Kotlin can be compiled here (no
Android SDK), so this reads the wiring itself.

Run: python3 tools/tests/check-native-pane-indicators.py
"""
from __future__ import annotations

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
    return path.read_text(encoding="utf-8")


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
        "vm.bindChart(symbol, interval)",
        "vm.setCandles(snapshot.candles)",
        "DisposableEffect(vm) { onDispose { vm.unbind() } }",
        "private fun paneSnapshot(index: Int, primary: ChartSnapshot, extra: List<TradingViewChartFeed>): ChartSnapshot",
        "paneIndicators += rememberPaneIndicators(index, snapshot)",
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

    grid = between(screen, "private fun SplitChartGrid(", "private fun RowScope.FeedPane(")
    for needle in (
        "panes: List<PaneIndicatorUi>",
        "val paneUi = panes.getOrNull(index)",
        "PaneChart(primary, 0, style, paneUi)",
        "FeedPane(extra.getOrNull(index - 1), index, style, paneUi)",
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
    for forbidden in ("drawings =", "alertLine =", "onAddDrawing"):
        forbid(pane, forbidden, "MarketsScreen.kt / PaneChart")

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

print("OK — every Android split-view pane owns its own indicator view model, overlays and quick list")
