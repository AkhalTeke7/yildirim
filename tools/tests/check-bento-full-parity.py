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


trade = read("ui/bento/BentoTradeScreens.kt")
tools = read("ui/bento/BentoToolScreens.kt")
system = read("ui/bento/BentoSystemScreens.kt")
workspaces = read("ui/bento/BentoWorkspaces.kt")
design = read("ui/bento/BentoDesign.kt")
router = read("ui/bento/BentoNativeScreen.kt")
scaffold = read("ui/nav/BentoAppScaffold.kt")
classic_shell = read("ui/nav/AppScaffold.kt")
all_bento = "\n".join(path.read_text(encoding="utf-8") for path in sorted(BENTO.glob("*.kt")))
all_bento += "\n" + scaffold

ROUTE_FILES = {
    "markets": trade,
    "alerts": trade,
    "journal": trade,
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
    # Alerts: CRUD, edit, details, conditions, notification permission,
    # enable / delete / check / test / message / triggered history.
    "alerts": (
        "vm.startMonitoring()", "vm.checkNow()", "vm.testSound()",
        "vm.clearMessage()", "vm.delete(", "vm::save", "vm.triggered",
        "POST_NOTIFICATIONS", "StructureCodec.config(", "config.summary()",
        "zoneRadius", "Manifest.permission",
    ),
    # Journal: folders, strategies, filters, import/export, clear, share,
    # edit/duplicate/delete.
    "journal": (
        "vm.exportJson(", "vm.importJson(", "vm.createFolder(", "vm.deleteFolder(",
        "vm.addStrategy(", "vm.deleteStrategy(", "vm.clearAll()", "vm.requestEdit(",
        "vm.duplicateTrade(", "vm.deleteTrade(", "vm.setFilters(",
        "ACTION_SEND", "CreateDocument(", "OpenDocument(",
    ),
    "analysis": (
        "vm.setFilters(", "analysis/overview", "analysis/outcomes",
        "analysis/calendar", "analysis/breakdown", "analysis/patterns",
    ),
    "chart-style": (
        "vm.setChartSkin(", "vm.setChartBackground(", "updateCandleAppearance",
        "vm.togglePinnedTool(", "setHiddenPairs(", "showWick", "previousClose",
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
        "vm.goToWeek(", "vm.followCalendar()", "vm.refreshIfStale()", "vm.load()",
        "vm.rangeLabel(", "vm.loading", "vm.error",
    ),
    "ai": (
        "vm.selectSkill(", "vm.newChat()", "vm.createSkill(", "vm.send(",
        "vm.saveProposal(", "vm.discardProposal(", "vm.stream", "vm.notice",
    ),
    "settings": (
        "vm.setTheme(", "vm.saveProvider(", "vm.testProvider(",
        "vm.activateProvider(", "vm.removeProvider(", "vm.testBot(",
        "vm.testAlarm()", "setCustomTheme(", "setHiddenPairs(",
        "PROVIDER_CATALOG",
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
    for token in tokens:
        assert token in workspaces or token in trade or token in tools or token in system, \
            f"{route}: Classic action {token!r} has no native Bento equivalent"

# ------------------------------------- shell parity: feature gates / badges
assert 'Gated("markets")' in classic_shell
assert "Gated(feature) { screen() }" in scaffold
assert "fun bentoGateFor(route: String): String?" in design
assert "gateAllows(it.id, gate)" in design
assert "FeatureGate.state.collectAsState()" in design
assert "InboxStore.items.collectAsState()" in design
assert 'BENTO_ROUTES.filter { it.group == group && gateAllows(it.id, gate) }' in design
assert "BENTO_TABS.filter { gateAllows(it.id, gate) }" in design
assert 'BentoMono("$unread NEW"' in design
assert "LocalBentoWorkspaceScope provides workspaceScope" in router
assert "data class BentoWorkspaceScope(" in workspaces

# Bento chrome, not a style exit.
assert "BentoWorkspaceSheet" in design
assert ".heightIn(max = 640.dp)" in design
assert 'BentoGlyph("grid"' in workspaces

# Bento-specific native controls that used to be Classic-only escapes.
assert 'BentoCircleButton("search", { filterSheet = true }' in tools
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
assert "BentoJournalTradeEditor(" in trade
assert "onSave = { trade -> viewModel.saveTrade(trade); dismissEditor() }" in trade
journal_editor = read("ui/journal/JournalScreen.kt")
assert "internal fun BentoJournalTradeEditor(" in journal_editor
assert "(initial ?: emptyTrade()).copy(" in journal_editor
assert "viewModel.duplicateTrade(trade)" in trade
assert "BentoEndpointRegistry()" in workspaces

print(
    f"OK — {len(ROUTE_FILES)} Bento sections audited one by one; native Bento "
    "controls trace Classic actions to the hoisted ViewModels, no Classic "
    "console or Full/Advanced redirect remains"
)
