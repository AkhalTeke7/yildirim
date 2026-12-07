#!/usr/bin/env python3
"""Audit every native Bento route against Classic's behaviour, one by one.

The follow-up report showed a dark "Full analysis pages" pill and asked why every
section shipped a half-built Bento page with a link back to the Classic style.
A later screenshot showed the next mistake: an "ALERT CONSOLE" tile that simply
mounted Classic's `AlertScreen` inside Bento. That is "a console from the old
style", not a Bento section.

So the acceptance test has two halves:

1. Bento must not mount *any* Classic screen / section composable. The live
   chart card and the complete journal editor form are shared components, not
   second shells.
2. Every one of the 15 routes must expose its remaining Classic actions through
   native Bento controls that call the same hoisted ViewModels. The guard traces
   each action to a real ViewModel call instead of trusting a present-looking
   button or a toast.
"""
from __future__ import annotations

import re
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
K = ROOT / "app/src/main/java/com/pricealert/dossier"
BENTO = K / "ui/bento"
W = ROOT / "app/src/main/assets/remote"


def read(relative: str) -> str:
    return (K / relative).read_text(encoding="utf-8")


def function_source(source: str, name: str) -> str:
    start = source.index(f"fun {name}(")
    end = source.index("\n}\n", start) + 2
    return source[start:end]


trade = read("ui/bento/BentoTradeScreens.kt")
journal = read("ui/bento/BentoJournalScreen.kt")
tools = read("ui/bento/BentoToolScreens.kt")
system = read("ui/bento/BentoSystemScreens.kt")
workspaces = read("ui/bento/BentoWorkspaces.kt")
design = read("ui/bento/BentoDesign.kt")
router = read("ui/bento/BentoNativeScreen.kt")
scaffold = read("ui/nav/BentoAppScaffold.kt")
classic_shell = read("ui/nav/AppScaffold.kt")
all_bento = "\n".join(path.read_text(encoding="utf-8") for path in sorted(BENTO.glob("*.kt")))
all_bento += "\n" + scaffold
alert_screen = function_source(trade, "BentoAlertsScreen")
alert_details = function_source(workspaces, "BentoAlertDetailsSheet")
chart_style_screen = function_source(tools, "BentoChartStyleScreen")
news_screen = function_source(tools, "BentoNewsScreen")
ai_screen = function_source(tools, "BentoAiScreen")
ai_proposals = function_source(tools, "BentoAiProposalCard")

ROUTE_FILES = {
    "markets": trade,
    "alerts": trade,
    "journal": journal,
    "analysis": tools,
    "chart-style": tools,
    "indicators": tools,
    "checklist": tools,
    "sessions": tools,
    "news": tools,
    "ai": tools,
    "settings": system,
    "inbox": system,
    "feedback": system,
    "server": system,
    "capabilities": system,
}

# ------------------------------------------------- no Classic console in Bento
CLASSIC_SURFACES = (
    "AlertScreen", "JournalScreen", "JournalAnalysisScreen", "MarketsScreen",
    "IndicatorsPanel", "ChecklistSection", "SessionsSection", "NewsScreen",
    "AiScreen", "SettingsScreen", "InboxScreen", "FeedbackScreen",
    "RemoteAccessPane",
)
for surface in CLASSIC_SURFACES:
    call = re.compile(r"(?<!Bento)\b" + surface + r"\(")
    assert not any(
        call.search(source)
        for source in (trade, tools, system, workspaces, router, scaffold)
    ), f"Bento still mounts the Classic {surface} console"
    assert not any(
        line.startswith("import ") and line.rstrip().endswith(f".{surface}")
        for line in all_bento.splitlines()
    ), f"Bento still imports the Classic {surface}"

# The chart card is shared, never a whole Classic screen. The journal's shared
# trade form is also allowed in Bento's own sheet; it is checked below.
assert "BentoChartWorkspace" in trade
assert "fun BentoChartWorkspace(" in read("ui/markets/MarketsScreen.kt")

# ------------------------------------------------------ no redirect / escape
for stale in (
    "onOpenAdvanced", "BentoAdvancedSheet", "advancedOpen", "advancedKind",
    "Full analysis pages", "Full calendar & filters", "Full session editor",
    "Full dossier editor", "Full AI console", "Full settings",
    "Full server settings", "Full inbox", "Full feedback composer",
    "Advanced alert editor", "Advanced Pine editor", "Advanced chart setup",
    "Advanced tools", 'BentoPillButton("Full', 'BentoPillButton("Advanced',
    'BentoChip("Full", sm = true', 'BentoChip("Classic", sm = true',
):
    assert stale not in all_bento, f"the rejected escape hatch is back: {stale}"
assert 'BentoChip("Expand"' not in workspaces, "the workspace must not expand into a Classic console"

# ---------------------------------------------- every route, checked one by one
for route, source in ROUTE_FILES.items():
    if route == "markets":
        # The requested picker is instrument-only; actions live on the actual chart.
        assert "BentoChartWorkspace(" in source
    elif route in {"alerts", "chart-style", "news", "ai"}:
        # These routes own complete native screens; requiring the generic bottom
        # workspace for them would reject their deliberately self-contained UI.
        screen = {
            "alerts": "BentoAlertsScreen",
            "chart-style": "BentoChartStyleScreen",
            "news": "BentoNewsScreen",
            "ai": "BentoAiScreen",
        }[route]
        assert f"fun {screen}(" in source, f"{route} lost its dedicated Bento screen"
        assert f'BentoCapabilityWorkspace("{route}")' not in source
        if route == "alerts":
            # Its details sheet is reused directly, without mounting the old
            # workspace (which would restore the deliberately removed trigger log).
            assert "BentoAlertDetailsSheet(alert)" in source
    else:
        assert f'BentoCapabilityWorkspace("{route}")' in source, f"{route} lost its in-page workspace"
    assert f'"{route}" ->' in workspaces, f"{route} has no native capability mapping"
assert len(ROUTE_FILES) == 15
assert 'val key = bentoRouteFor(route)' in workspaces
assert 'val scope = LocalBentoWorkspaceScope.current ?: return' in workspaces

NATIVE_DISPATCH = (
    '"markets" -> BentoMarketControls(scope)',
    '"alerts" -> BentoAlertControls(scope)',
    '"journal" -> BentoJournalControls(scope)',
    '"analysis" -> BentoAnalysisControls(scope)',
    '"chart-style" -> BentoChartStyleControls(scope)',
    '"indicators" -> BentoIndicatorControls(scope)',
    '"checklist" -> BentoChecklistControls(scope)',
    '"sessions" -> BentoSessionsControls()',
    '"news" -> BentoNewsControls(scope)',
    '"ai" -> BentoAiControls(scope)',
    '"settings" -> BentoSettingsControls(scope)',
    '"inbox" -> BentoInboxControls(scope)',
    '"feedback" -> BentoFeedbackControls(scope)',
    '"server" -> BentoServerControls(scope)',
    '"capabilities" -> BentoEndpointRegistry()',
)
for exact in NATIVE_DISPATCH:
    assert exact in workspaces, f"workspace lost its native Bento surface: {exact}"

# ----------------------------- Classic actions traced to the same ViewModels
ACTIONS = {
    # Markets: panes, timeframes, bars, pinned tools, refresh, chart commands,
    # chart alert, hidden instruments, watchlist.
    "markets": (
        "vm.setPaneLayout(", "vm.selectChart(", "vm.setRequestedBars(",
        "vm.requestChartCommand(", "vm.refresh()", "vm.togglePinnedTool(",
        "vm.createChartAlert(", "setHiddenPairs(", "ChartCommand.OPEN_REPLAY",
        "ChartCommand.OPEN_FULLSCREEN", "ChartCommand.ARM_ALERT_LINE",
    ),
    # Alerts owns a self-contained Bento page: CRUD, edit/details, conditions,
    # notification permission, enable / delete / check / test and message state.
    # Trigger-event history was deliberately removed from the Bento document,
    # so don't demand the old, now-unreachable ViewModel stream here.
    "alerts": (
        "viewModel.startMonitoring()", "viewModel.checkNow()", "viewModel.testSound()",
        "viewModel.clearMessage()", "viewModel.delete(", "viewModel.deleteAll()",
        "viewModel.save(", "alertDao().setEnabled(", "POST_NOTIFICATIONS",
        "Manifest.permission", "StructureCodec.config(", "AlertConditionPicker(",
        "BentoAlertDetailsSheet(alert)", "config.summary()",
    ),
    # Journal: folders, strategies, filters, import/export, clear, share,
    # edit/duplicate/delete.
    "journal": (
        "vm.exportJson(", "vm.importJson(", "vm.createFolder(", "vm.deleteFolder(",
        "vm.addStrategy(", "vm.deleteStrategy(", "vm.clearAll()", "vm.requestEdit(",
        "viewModel.duplicateTrade(", "vm.deleteTrade(", "vm.setFilters(",
        "ACTION_SEND", "CreateDocument(", "OpenDocument(",
    ),
    "analysis": (
        "vm.setFilters(", "analysis/overview", "analysis/outcomes",
        "analysis/calendar", "analysis/breakdown", "analysis/patterns",
    ),
    "chart-style": (
        "viewModel.setChartSkin(", "viewModel.setChartBackground(",
        "viewModel.updateCandleAppearance", "current.copy(showWick = value)",
        "previousClose",
    ),
    "indicators": (
        "vm.attach(", "vm.attachCode(", "vm.detach(", "vm.setVisible(",
        "vm.updateCode(", "vm.saveToLibrary(", "vm.deleteScript(", "OpenDocument(",
    ),
    "checklist": (
        "vm.toggle(", "vm.reset()", "vm.restoreDefaults()", "vm.setPair(",
        "vm.setSetup(", "vm.setTimeframe(", "PreTradeChecklist.view(",
    ),
    "sessions": ("MarketSessions.view(", "view.rows", "view.overlap", "view.note"),
    "news": (
        "viewModel.goToWeek(", "viewModel.followCalendar()", "viewModel.refreshIfStale()",
        "viewModel.load()", "viewModel.rangeLabel(week)", "viewModel.loading",
        "viewModel.error",
    ),
    "ai": (
        "viewModel.selectSkill(", "viewModel.newChat()", "viewModel.sendWith(",
        "viewModel.saveProposal(", "viewModel.discardProposal(",
        "viewModel.stream", "viewModel.notice",
    ),
    "settings": (
        "vm.setTheme(", "vm.saveProvider(", "vm.testProvider(",
        "vm.activateProvider(", "vm.removeProvider(", "vm.testBot(",
        "vm.testAlarm()", "setCustomTheme(", "setHiddenPairs(",
        "PROVIDER_CATALOG", "settingsViewModel.createSkill(",
    ),
    "inbox": (
        "InboxStore.load(", "InboxStore.markAllRead(", "InboxStore.markRead(",
        "InboxStore.clear(", "POST_NOTIFICATIONS", "InboxStore.items",
    ),
    "feedback": ("FeedbackRelay.send(" , "encodeFeedbackImage(" , "clipboardImageUri("),
    "server": (
        "vm.start()", "vm.stop()", "vm.refresh()", "vm.newPairingCode()",
        "vm.applyPort(", "vm.applyHostname(", "vm.setAutoStart(",
        "vm.revokeAll()", "vm.revoke(", "vm.devices",
    ),
    "capabilities": ("RemoteFeatures.all()", "operation.method", "operation.path"),
}
for route, tokens in ACTIONS.items():
    if route == "alerts":
        route_sources = (alert_screen, alert_details)
    elif route == "chart-style":
        route_sources = (chart_style_screen,)
    elif route == "news":
        route_sources = (news_screen,)
    elif route == "ai":
        route_sources = (ai_screen, ai_proposals)
    elif route == "journal":
        route_sources = (journal, workspaces)
    else:
        route_sources = (workspaces, trade, tools, system)
    for token in tokens:
        assert any(token in source for source in route_sources), \
            f"{route}: Classic action {token!r} has no reachable native Bento equivalent"

# ------------------------------------- shell parity: feature gates / badges
assert 'Gated("markets")' in classic_shell
assert "Gated(feature) { screen() }" in scaffold
assert "fun bentoGateFor(route: String): String?" in design
assert "gateAllows(it.id, gate)" in design
assert "FeatureGate.state.collectAsState()" in design
assert "InboxStore.items.collectAsState()" in design
assert 'BENTO_ROUTES.filter { it.group == group && it.menu && gateAllows(it.id, gate) }' in design
assert "BENTO_TABS.filter { gateAllows(it.id, gate) }" in design
assert 'BentoMono("$unread NEW"' in design
assert "LocalBentoWorkspaceScope provides workspaceScope" in router
assert "data class BentoWorkspaceScope(" in workspaces

# Bento chrome, not a style exit.
assert "BentoWorkspaceSheet" in design
assert ".heightIn(max = 640.dp)" in design
assert 'BentoGlyph("grid"' in workspaces

# Bento-specific native controls that used to be Classic-only escapes.
assert "BentoJournalFilterBar(" in tools
assert "JournalFilters()" in tools
assert "viewModel.setFilters(filters.copy(" in tools
# The editor stages both lists locally and commits them together on Save.
assert "mutableStateOf(state.groups)" in tools and "mutableStateOf(state.items)" in tools
assert "viewModel.replaceSheet(groups, items)" in tools
assert "viewModel.updateCode(it, codeDraft)" in tools
assert "current.copy(showWick = value)" in tools
assert "settingsViewModel.createSkill(" in system
assert "settingsViewModel.testProvider(" in system
# Bento now uses the same complete trade form as Classic (including image
# slots and validation) inside its own sheet, rather than a second partial
# trade.copy editor that silently dropped capabilities.
assert "BentoJournalTradeEditor(" in journal
assert "onSave = { trade -> viewModel.saveTrade(trade); dismissEditor() }" in journal
journal_editor = read("ui/journal/JournalScreen.kt")
assert "internal fun BentoJournalTradeEditor(" in journal_editor
assert "(initial ?: emptyTrade()).copy(" in journal_editor
assert "viewModel.duplicateTrade(trade)" in journal
assert "BentoEndpointRegistry()" in workspaces

print(
    f"OK — {len(ROUTE_FILES)} Bento sections audited one by one; native Bento "
    "controls trace Classic actions to the hoisted ViewModels, no Classic "
    "console or Full/Advanced redirect remains"
)
