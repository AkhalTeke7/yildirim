#!/usr/bin/env python3
"""Chart-scoped destinations: registered, reachable from the chart, never listed.

The owner's instruction was specific:

    "بخش چارت استایل رو که در منو هست بیار در بخش چارت بزار و از منو بردار …
     بخش اندیکاتور هم همینطور فقط در بخش چارت باشه … نخواد در منو هم باشه"

Chart style and Indicators are chart pages, not app sections. This guard pins
that end state on both Bento trees so a refactor cannot quietly put them back
in the menu (the web document never had them there; the native drawer did).

    python3 tools/tests/check-chart-scoped-destinations.py
"""
from __future__ import annotations

from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
K = ROOT / "app/src/main/java/com/pricealert/dossier"
W = ROOT / "app/src/main/assets/remote/js/bento"


def read(path: Path) -> str:
    return path.read_text(encoding="utf-8")


design = read(K / "ui/bento/BentoDesign.kt")
router = read(K / "ui/bento/BentoNativeScreen.kt")
scaffold = read(K / "ui/nav/BentoAppScaffold.kt")
trade = read(K / "ui/bento/BentoTradeScreens.kt")
markets = read(K / "ui/markets/MarketsScreen.kt")
web_app = read(W / "app.js")

# The registry owns a menu flag; default-on, opt-out for the chart pages.
assert "val menu: Boolean = true," in design
assert 'BentoRoute("indicators", "Indicators", "Live market chart", "Tools", "code", menu = false)' in design
assert 'BentoRoute("chart-style", "Chart style", "Live market chart", "Tools", "palette", menu = false)' in design
assert "it.group == group && it.menu && gateAllows(it.id, gate)" in design

# Both routes stay registered and dispatch, so the chart can open them and a
# deep link keeps working; they are simply not drawer entries.
for route, screen in (("chart-style", "BentoChartStyleScreen("), ("indicators", "BentoIndicatorsScreen(")):
    assert f'"{route}" -> {screen}' in router, f"the {route} route no longer dispatches"
    assert f'composable("{route}")' in scaffold, f"the {route} destination is gone from the nav graph"
assert 'composable("indicators/pane/{pane}")' in scaffold, "pane-scoped indicators destination is missing from the nav graph"

# The chart is the only way in: the indicators chip and the sliders appearance
# button. The appearance button opens the chart style page, replacing the old
# colour dialog in Bento.
assert 'onIndicators = { pane -> onNavigate("indicators/pane/$pane") }' in trade
assert 'onOpenChartStyle = { onNavigate("chart-style") }' in trade
assert "onOpenChartStyle: () -> Unit = {}," in markets  # BentoChartWorkspace + MarketCard
assert "onOpenChartStyle = onOpenChartStyle," in markets  # BentoChartWorkspace -> MarketCard
assert "ChartCommand.OPEN_STYLE -> openStyle()" in markets
assert 'ChartIconButton(icon = "sliders", contentDescription = "Chart appearance", onClick = { openStyle() })' in markets
assert "onOpenAppearance = openStyle," in markets  # full-screen rail entry
assert "private fun ChartLookDialog(" in markets  # Classic keeps its dialog

# The web document holds the same line: both sit in the route table with the
# menu flag off, and the chart opens them.
assert "{ menu: false, id: 'indicators'" in web_app
assert "{ menu: false, id: 'chart-style'" in web_app

print(
    "OK — chart style and indicators are chart-scoped: registered and reachable "
    "from the chart on both Bento trees, absent from the menus"
)
