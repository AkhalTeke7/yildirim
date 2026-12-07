#!/usr/bin/env python3
"""Bento and Classic are two front ends over one phone backend.

The first exact-mobile rebuild looked right but the native router recreated its
ViewModels per NavHost destination, the shared Classic panels were measured
with an unbounded height, and a few controls only repainted their own tiles.
This guard pins the single application graph, the native functional wiring and
the web Bento action layer. Both browser documents share `api.js`; Bento's views
call `actions.js`, which is the Classic `/api/*` contract written once.
"""
from __future__ import annotations

from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
K = ROOT / "app/src/main/java/com/pricealert/dossier"
W = ROOT / "app/src/main/assets/remote/js/bento"


def read(path: Path) -> str:
    return path.read_text(encoding="utf-8")


app = read(K / "PriceAlertApp.kt")
server_routes = read(K / "remote/ServerRoutes.kt")
feature_routes = read(K / "remote/FeatureRoutes.kt")
native_router = read(K / "ui/bento/BentoNativeScreen.kt")
native_shell = read(K / "ui/nav/BentoAppScaffold.kt")
native_design = read(K / "ui/bento/BentoDesign.kt")
native_trade = read(K / "ui/bento/BentoTradeScreens.kt")
native_tools = read(K / "ui/bento/BentoToolScreens.kt")
native_system = read(K / "ui/bento/BentoSystemScreens.kt")
native_workspace = read(K / "ui/bento/BentoWorkspaces.kt")
classic_chart = read(K / "ui/markets/MarketsScreen.kt")
classic_shell = read(K / "ui/nav/AppScaffold.kt")

bento_app = read(W / "app.js")
bento_data = read(W / "data.js")
bento_actions = read(W / "actions.js")

# ------------------------------------------------------- one application graph
assert "class PriceAlertApp" in app
assert "lateinit var db: DossierDatabase" in app
assert "lateinit var settings: SettingsStore" in app
assert "lateinit var alertEngine: AlertEngine" in app
assert "lateinit var journal: JournalRepository" in app
assert (
    "There is deliberately no second data layer here"
    in server_routes
), "the server documents its single application graph"
assert "fun Application.remoteModule(deps: ServerDeps)" in server_routes
assert "fun Route.featureRoutes(deps: ServerDeps)" in feature_routes
assert "BentoAppScaffold(appViewModel, nav, currentRoute, settings)" in classic_shell

# Both browser documents use the same transport; there is no Bento API client.
assert "from '../api.js'" in bento_app
assert "from '../api.js'" in bento_actions
assert "from './actions.js'" in bento_data
for path in (W / "views").glob("*.js"):
    text = read(path)
    assert "fetch('/api/bento" not in text, f"{path.name} invents a Bento backend"
    assert "from '../../bento-api.js'" not in text, f"{path.name} uses a second API client"

# Native Bento hoists one ViewModel set above NavHost and shares it with the
# in-page capability workspaces. A destination-scoped viewModel() is a new instance.
assert "data class BentoViewModels(" in native_router
assert "fun rememberBentoViewModels()" in native_router
assert "val viewModels = rememberBentoViewModels()" in native_shell
assert "viewModels = viewModels" in native_shell
for model in (
    "viewModels.markets", "viewModels.alerts", "viewModels.journal",
    "viewModels.news", "viewModels.ai", "viewModels.checklist",
    "viewModels.settings", "viewModels.indicators", "viewModels.remote",
):
    assert model in native_router or model in native_shell, model
assert "viewModel()" not in native_shell
# Native Bento controls call the hoisted ViewModels; Classic screens are not
# mounted inside the Bento document.
assert "scope.viewModels.journal" in native_workspace
assert "scope.viewModels.remote" in native_workspace
assert "BentoAnalysisControls(scope)" in native_workspace
assert "BentoServerControls(scope)" in native_workspace
assert "vm.exportJson(" in native_workspace and "vm.importJson(" in native_workspace
assert "vm.applyPort(" in native_workspace and "vm.revokeAll()" in native_workspace
assert "JournalAnalysisScreen(" not in native_workspace
assert "RemoteAccessPane(" not in native_workspace

# The shared capability surfaces get a finite measurement box, not infinity
# inside another vertical scroller.
assert ".heightIn(max = 640.dp)" in native_design
assert "Box(Modifier.weight(1f)) { columnScope.content() }" in native_design

# Controls that used to be decorative now change the shared phone state/data.
# The Markets decorative tile wall is gone entirely; Bento mounts Classic's own
# chart card through BentoChartWorkspace and drives it with ChartCommand.
assert "fun BentoChartWorkspace(" in classic_chart
assert "MarketCard(" in classic_chart and "actions = viewModel.chartActions" in classic_chart
assert "enum class ChartCommand" in classic_chart
assert "LaunchedEffect(actions, market.symbol)" in classic_chart
assert "actions.collect { action ->" in classic_chart
assert "BentoChartWorkspace(" in native_trade
assert "ChartCommand.ARM_ALERT_LINE" in native_trade
assert "onClick = { setFullscreen(true) }" in classic_chart
assert "onClick = { openJournalSheet() }" in classic_chart
assert "BentoCandleChart(" not in native_trade
assert "Day range" not in native_trade and "Advanced chart tools" not in native_trade
assert "val trades = remember(allTrades, scope, filters, rangeDays)" in native_tools
assert "trade.journal.equals(\"live\", ignoreCase = true)" in native_tools
assert "trade.journal.equals(\"backtest\", ignoreCase = true)" in native_tools
assert "FeedbackRelay.encodeFeedbackImage(context, it)" in native_system
assert "clipboardImageUri(context)" in native_system

print(
    "OK — Classic, native Bento and web Bento share PriceAlertApp / Ktor / "
    "api.js; native ViewModels are hoisted, Bento workspaces write shared state, "
    "and the web views use one Classic /api/* action layer"
)
