#!/usr/bin/env python3
"""Audit the Bento Markets chart against the Classic chart, feature by feature.

The report that prompted this guard was: "the chart section is not good at all;
this tile section is extra; the hero is too big; it has none of the Classic
features — no tools, the alert line does not work, no full mode, no journal
document. Check one by one."

Bento no longer paints a decorative candle figure. It mounts Classic's real
MarketCard through BentoChartWorkspace against the same hoisted
MarketsViewModel, and a ChartCommand bridge lets its compact quick-action row
drive that card's own states. This guard pins each item of that audit so a
future restyle cannot silently replace the real chart with another mock.
"""
from __future__ import annotations

from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
K = ROOT / "app/src/main/java/com/pricealert/dossier"


def read(relative: str) -> str:
    return (K / relative).read_text(encoding="utf-8")


markets = read("ui/markets/MarketsScreen.kt")
price_chart = read("ui/markets/PriceChart.kt")
modes = read("ui/markets/ChartModes.kt")
bento = read("ui/bento/BentoTradeScreens.kt")
markets_fn = bento.split("fun BentoMarketsScreen(", 1)[1].split(
    "/* ------------------------------------------------------------------- Alerts */", 1
)[0]
journal_sheet = read("ui/journal/SendToJournalSheet.kt")

# ------------------------------------------------- one real chart, one view model
assert "fun BentoChartWorkspace(" in markets, "Bento needs a host for the real chart card"
assert "viewModel: MarketsViewModel" in bento
assert "BentoChartWorkspace(\n            viewModel = viewModel," in bento
assert "MarketCard(" in markets and "actions = viewModel.chartActions" in markets
assert "enum class ChartCommand" in markets
assert "fun requestChartCommand(action: ChartCommand)" in markets
assert "LaunchedEffect(actions, market.symbol)" in markets, "commands must reach the card's own states"
# Both entry points use the Activity layer; the embedded page remains scrollable
# and does not keep a duplicate visibility flag for the linked route.
assert "FullscreenChartLayer {" in markets and "initialFullscreen = fullscreen" in bento
assert "chromeHidden" not in markets_fn
assert "Leave full mode" not in bento

# --------------------------------------------------- the one-by-one feature audit
checks = {
    "real candles, crosshair, pinch/drag gestures": (
        "internal fun PriceChart(" in price_chart
        and "awaitEachGesture" in price_chart
        and "PriceChart(" in markets
    ),
    "drawing tools rail (pinned, trend, rect, levels, position, undo/redo, trash)": (
        "internal fun ChartToolRail(" in modes
        and "onClick = { toolsOpen = !toolsOpen }" in markets
        and "ChartCommand.OPEN_TOOLS -> toolsOpen = true" in markets
    ),
    "alert line armed on the chart, tap/drag to place the price": (
        "onPlaceAlert = if (drawOpen)" in markets
        and "alertLine = if (drawOpen) targetText.toDoubleOrNull() else null" in markets
        and "ChartCommand.ARM_ALERT_LINE" in bento
        and "ChartAction.ARM_ALERT_LINE" not in markets  # enum is ChartCommand
    ),
    "alert created from that line through the shared alert engine": (
        "onCreate = viewModel::createChartAlert" in markets
        and "fun createChartAlert(" in markets
    ),
    "full-screen / immersive chart mode": (
        "private fun FullscreenChartDialog(" in markets
        and 'onClick = { setFullscreen(true) }' in markets
        and "ChartCommand.OPEN_FULLSCREEN -> setFullscreen(true)" in markets
        and '"fullscreen" in bentoRouteParts(route)' in bento
    ),
    "send chart to journal (screenshot + drawings + live/backtest)": (
        "SendToJournalSheet(" in markets
        and "JournalCaptureService.send(" in markets
        and "internal fun SendToJournalSheet(" in journal_sheet
        and 'onClick = { openJournalSheet() }' in markets
        and "rememberUpdatedState(openJournalSheet)" in markets
        and "ChartCommand.OPEN_JOURNAL -> commandJournal()" in markets
        and "paneLayout.count > 1) pickingJournalPane = true" in markets
    ),
    "chart appearance (skins, candle colours, background)": (
        # The owner replaced the old colour dialog with the chart style page:
        # every chart appearance entry in Bento navigates to "chart-style".
        'onOpenChartStyle = { onNavigate("chart-style") }' in bento
        and "ChartCommand.OPEN_STYLE -> openStyle()" in markets
        and "onClick = { openStyle() }" in markets
        and "onOpenAppearance = openStyle," in markets
        and "private fun ChartLookDialog(" in markets  # Classic keeps its dialog
    ),
    "historical replay": (
        "ReplayStartDialog(" in markets
        and "ChartCommand.OPEN_REPLAY" in bento
    ),
    "split panes / layout": (
        "private fun SplitChartGrid(" in markets
        and "viewModel.setPaneLayout(layout)" in markets
    ),
    "timeframes, bars select and indicators": (
        "ChartTimeframeRow(" in markets
        and "ChartBarsSelect(" in markets
        and "onIndicators = { onIndicators(focusedPane) }" in markets
        and 'onNavigate("indicators/pane/$pane")' in bento
    ),
    "instrument selection on the shared feed": (
        "viewModel.selectChart(market.symbol" in bento
        and "onSelectMarket = { meta ->" in markets
    ),
}
failed = [name for name, ok in checks.items() if not ok]
assert not failed, "Bento chart is missing Classic features: " + "; ".join(failed)

# --------------------------------------------- the reported visual complaints
assert "heightIn(max = 96.dp)" in markets_fn, "the instrument hero must stay compact"
assert "hero = true" not in markets_fn, "the 218dp hero must not come back"
for stale in (
    "BentoCandleChart(",       # decorative chart instead of the real one
    "sampleBentoCandles(",     # fake candles
    "Day range",               # extra tile section
    "Volume",                  # extra tile section
    "Refresh quotes",          # extra button section
    "Advanced chart tools",    # extra button section
    "Steel surface",           # long feed-error paragraph
    "listOf(\"arrowUp\", \"arrowDown\"",  # fake full-screen tool rail
):
    assert stale not in markets_fn, f"the reported extra/decorative element is back: {stale}"

print(
    f"OK — Bento Markets mounts the shared Classic chart card; "
    f"{len(checks)} Classic features audited one by one, the extra tile section "
    f"and 218dp hero are gone, and quick actions drive real chart states"
)
