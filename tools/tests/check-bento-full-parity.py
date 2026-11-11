#!/usr/bin/env python3
"""Audit every native Bento route against its complete capability surface.

The report that prompted this guard showed a dark "Full analysis pages" pill and
asked why every section shipped a half-built Bento page with a link back to the
Classic style: "why shouldn't this style be complete; check each part one by one
and make sure it has exactly the same capabilities".

The answer is not another redirect. Each of the 15 Bento routes now ends with a
Bento capability tile that mounts its complete shared surface in the Bento
palette against the same hoisted ViewModels. This guard checks the sections one
by one, the Classic counterpart each one mounts, and that no Classic escape
hatch remains anywhere in the Bento tree.
"""
from __future__ import annotations

from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
K = ROOT / "app/src/main/java/com/pricealert/dossier"
BENTO = K / "ui/bento"


def read(relative: str) -> str:
    return (K / relative).read_text(encoding="utf-8")


trade = read("ui/bento/BentoTradeScreens.kt")
tools = read("ui/bento/BentoToolScreens.kt")
system = read("ui/bento/BentoSystemScreens.kt")
workspaces = read("ui/bento/BentoWorkspaces.kt")
design = read("ui/bento/BentoDesign.kt")
router = read("ui/bento/BentoNativeScreen.kt")
scaffold = read("ui/nav/BentoAppScaffold.kt")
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

# ------------------------------------------------------ no Classic redirect left
assert "onOpenAdvanced" not in all_bento, "a Bento screen still routes to a Classic panel"
assert "BentoAdvancedSheet" not in all_bento, "the old Advanced sheet is still referenced"
assert "advancedOpen" not in scaffold and "advancedKind" not in scaffold
for stale in (
    "Full analysis pages",
    "Full calendar & filters",
    "Full session editor",
    "Full dossier editor",
    "Full AI console",
    "Full settings",
    "Full server settings",
    "Full inbox",
    "Full feedback composer",
    "Advanced alert editor",
    "Advanced Pine editor",
    "Advanced chart setup",
    "Advanced tools",
):
    assert stale not in all_bento, f"the rejected escape pill is back: {stale}"
assert 'BentoPillButton("Full' not in all_bento
assert 'BentoPillButton("Advanced' not in all_bento
assert 'BentoChip("Classic", sm = true' not in trade, "Markets no longer needs a Classic chip"

# ---------------------------------------------- every route, checked one by one
for route, source in ROUTE_FILES.items():
    assert f'BentoCapabilityWorkspace("{route}")' in source, f"{route} lost its in-page workspace"
    assert f'"{route}" ->' in workspaces, f"{route} has no capability mapping"

assert len(ROUTE_FILES) == 15

# ------------------------------- the exact shared surface behind each Bento tile
for exact in (
    '"markets" -> BentoMarketDesk(scope.viewModels.markets)',
    '"alerts" -> AlertScreen(scope.viewModels.alerts)',
    '"journal" -> JournalScreen(',
    '"analysis" -> JournalAnalysisScreen(',
    '"chart-style" -> MarketsScreen(scope.viewModels.markets)',
    '"indicators" -> {',
    'IndicatorsPanel(',
    '"checklist" -> ChecklistSection(',
    '"sessions" -> SessionsSection(showHeader = false)',
    '"news" -> NewsScreen(scope.viewModels.news)',
    '"ai" -> AiScreen(',
    '"settings" -> SettingsScreen(',
    '"inbox" -> InboxScreen()',
    '"feedback" -> FeedbackScreen()',
    '"server" -> RemoteAccessPane(viewModel = scope.viewModels.remote)',
    '"capabilities" -> BentoEndpointRegistry()',
    'viewModel = scope.viewModels.journal',
    'viewModel = scope.viewModels.indicators',
    'viewModel = scope.viewModels.settings',
    'viewModel = scope.viewModels.ai',
    'viewModel = scope.viewModels.remote',
):
    assert exact in workspaces, f"workspace is missing {exact}"

# ------------------------------------------------ Bento chrome, not a style exit
assert "LocalBentoWorkspaceScope provides workspaceScope" in router
assert "data class BentoWorkspaceScope(" in workspaces
assert "BentoWorkspaceSheet" in design
assert ".heightIn(max = 640.dp)" in design
assert "Box(Modifier.weight(1f)) { columnScope.content() }" in design
assert ".height(360.dp)" in workspaces
assert 'BentoGlyph("grid"' in workspaces, "the tile uses Bento's grid mark, not the rejected layers pill"
assert "BentoChip(\"Expand\"" in workspaces

# Bento-specific native controls that used to be Classic-only escapes.
assert 'BentoCircleButton("search", { filterSheet = true }' in tools
assert "JournalFilters()" in tools
assert "viewModel.setFilters(filters.copy(" in tools
assert "viewModel.replaceSheet(state.groups" in tools
assert "viewModel.updateCode(it, codeDraft)" in tools
assert "viewModel.updateCandleAppearance { current -> current.copy(showWick = value)" not in tools
assert "current.copy(showWick = value)" in tools
assert "settingsViewModel.createSkill(" in system
assert "settingsViewModel.testProvider(" in system
assert "viewModel.saveTrade(trade.copy(" in trade
assert "viewModel.duplicateTrade(trade)" in trade
assert "BentoEndpointRegistry()" in workspaces

print(
    f"OK — {len(ROUTE_FILES)} Bento sections audited one by one; each mounts its "
    "complete shared capability surface inside the Bento style, no Full/Advanced "
    "Classic redirect remains"
)
