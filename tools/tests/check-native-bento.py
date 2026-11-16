#!/usr/bin/env python3
"""Bento is a second native UI, not just a second remote document.

The user's acceptance criterion is phone-wide: every AppScaffold destination must
have both styles, switched from the app's own Settings; Classic must stay. This
guard checks the wiring that a browser-only implementation would miss.
"""
from __future__ import annotations

import re
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
K = ROOT / "app/src/main/java/com/pricealert/dossier"

def read(relative: str) -> str:
    return (K / relative).read_text(encoding="utf-8")

palette = read("ui/theme/BentoPalette.kt")
theme = read("ui/theme/Theme.kt")
store = read("data/SettingsStore.kt")
activity = read("MainActivity.kt")
view_model = read("ui/nav/AppViewModel.kt")
classic_shell = read("ui/nav/AppScaffold.kt")
bento_shell = read("ui/nav/BentoAppScaffold.kt")
bento_kit = read("ui/components/BentoKit.kt")
bento_document = read("ui/bento/BentoDesign.kt")
bento_glyphs = read("ui/bento/BentoGlyphs.kt")
bento_router = read("ui/bento/BentoNativeScreen.kt")
bento_workspaces = read("ui/bento/BentoWorkspaces.kt")
bento_settings = read("ui/bento/BentoSystemScreens.kt")
web_classic_settings = (ROOT / "app/src/main/assets/remote/js/views/settings.js").read_text(encoding="utf-8")
web_bento_settings = (ROOT / "app/src/main/assets/remote/js/bento/views/settings.js").read_text(encoding="utf-8")
components = read("ui/components/DossierComponents.kt")
settings = read("ui/settings/SettingsScreen.kt")
remote_json = read("remote/RemoteJson.kt")
routes = read("remote/FeatureRoutes.kt")
registry = read("remote/RemoteFeatures.kt")
preview = (ROOT / "tools/preview-dashboard.mjs").read_text(encoding="utf-8")
docs = (ROOT / "docs/bento-ui.md").read_text(encoding="utf-8")

DESTINATIONS = (
    "markets", "alerts", "journal", "news", "sessions",
    "checklist", "ai", "inbox", "feedback", "settings",
)
# The mobile-first web document has fifteen routes; the native phone now owns
# the same tree, including the nested chart / analysis / settings surfaces.
WEB_ROUTES = (
    "markets", "chart-style", "indicators", "analysis", "journal", "alerts",
    "checklist", "sessions", "news", "ai", "settings", "inbox", "feedback",
    "server", "capabilities",
)

# ---------------------------------------------------------------- the style axis
assert "enum class UiStyle { CLASSIC, BENTO }" in palette
assert "val uiStyle: UiStyle = UiStyle.BENTO" in store
assert 'stringPreferencesKey("ui_style")' in store
assert "suspend fun setUiStyle(style: UiStyle)" in store
assert "uiStyle = settings.uiStyle" in activity
assert "uiStyle: UiStyle = UiStyle.BENTO" in theme
assert "LocalBentoMode" in theme and "LocalBentoColors" in theme
assert "bentoPalette(mode, customBackground, customFilled)" in theme
assert "fun setUiStyle(style: UiStyle)" in view_model
assert 'if (settings.uiStyle == UiStyle.BENTO)' in classic_shell
assert "BentoAppScaffold(appViewModel, nav, currentRoute, settings)" in classic_shell

# ------------------------------------------------------ both styles keep themes
for mode in ("NIGHT", "DAY", "DAWN", "NAVY", "CUSTOM"):
    assert f"ThemeMode.{mode} ->" in palette, mode
assert "fun bentoPalette(mode: ThemeMode" in palette
assert "fun bentoDossierColors(b: BentoColors): DossierColors" in palette
assert "bentoDossierColors(LocalBentoColors.current)" in theme
assert "BentoThemeSwatches" in bento_kit
assert "BentoThemeSwatches(themeMode, onTheme)" in bento_kit

# ------------------------------------------ every destination, in both styles
assert "private fun AppDrawer(" in classic_shell, "the classic hidden drawer stays"
assert "fun BottomNav(" not in classic_shell and "fun NavRail(" not in classic_shell
for route in DESTINATIONS:
    assert f'composable("{route}")' in classic_shell, f"Classic lost {route}"
    assert f'composable("{route}")' in bento_shell, f"Bento lacks {route}"
# The eleventh route is Journal's analysis page, reachable from Journal.
assert 'composable("journal/analyze")' in classic_shell
assert 'composable("journal/analyze")' in bento_shell
for route in WEB_ROUTES:
    assert f'composable("{route}")' in bento_shell, f"Bento lacks web route {route}"
for name in (
    "BentoBrandHeader", "BentoDrawer",
    "AdminOverlay", "GrainOverlay", "BentoNativeScreen",
):
    assert name in bento_shell, name
assert "BentoBottomNav(" not in bento_shell, "Bento navigation belongs to the drawer, not the removed floating bar"
assert "BentoWorkspaceSheet" in bento_document
assert "BentoCapabilityWorkspace" in bento_workspaces
assert "LocalBentoWorkspaceScope provides" in bento_router
# Bento draws its own controls; it does not mount Classic's whole screens.
for classic in ("AlertScreen(", "JournalScreen(", "MarketsScreen(", "SettingsScreen(",
                "InboxScreen(", "FeedbackScreen(", "RemoteAccessPane(", "NewsScreen(",
                "AiScreen(", "ChecklistSection(", "SessionsSection(", "IndicatorsPanel("):
    assert f"import com.pricealert.dossier.ui." + classic.rstrip("(") not in bento_workspaces
assert "BentoSettingsControls(scope)" in bento_workspaces
assert "vm.saveProvider(" in bento_workspaces
assert "vm.applyPort(" in bento_workspaces
# Same FeatureGate rules as Classic, on routes, drawer and bottom nav.
assert "Gated(feature) { screen() }" in bento_shell
assert "fun bentoGateFor(route: String): String?" in bento_document
assert "gateAllows(it.id, gate)" in bento_document
assert "InboxStore.items.collectAsState()" in bento_document
assert "BENTO_ROUTES" in bento_document and "fun BentoDrawer(" in bento_document
assert "lobes: Int = 9" in bento_document, "the exact nine-lobe flower was lost"
assert "BentoGlyphPaths" in bento_glyphs, "the web glyph paths are missing"
assert "BentoNativeScreen" in bento_router and "BentoMarketsScreen" in bento_router

# --------------------------------------------------- a second graphic language
for name in ("BentoTile", "BentoFlower", "BentoHeader", "BentoFloatingNav", "BentoMoreSheet", "BentoUiStyleCard"):
    assert f"fun {name}(" in bento_kit or f"fun RowScope.{name}(" in bento_kit, name
assert "Dossier.corner(28.dp)" in bento_kit
for component in ("DossierCard", "DossierButton", "DossierTextField", "SectionLabel", "MonoLabel"):
    block = components.split(f"fun {component}(", 1)[1].split("\n@Composable", 1)[0]
    assert "Dossier.bentoMode" in block, f"{component} is Classic-only"

# -------------------------------------------------- switched from app Settings
assert "INTERFACE STYLE" in settings
assert "settings.uiStyle == UiStyle.CLASSIC" in settings
assert "settings.uiStyle == UiStyle.BENTO" in settings
assert "viewModel.setUiStyle(UiStyle.CLASSIC)" in settings
assert "viewModel.setUiStyle(UiStyle.BENTO)" in settings
assert "fun setUiStyle(style: UiStyle)" in settings
assert "onUiStyle = appViewModel::setUiStyle" in bento_shell
# The complaint was that Bento's default made the old Classic switch unreachable:
# AppScaffold early-returns before SettingsScreen. The exact Bento document now
# puts the switch on its first-paint Settings index, its Appearance page, its
# Desktop-mode page and in the drawer. Both web documents expose it too.
assert "Interface style" in bento_settings
assert 'BentoChip("Classic"' in bento_settings and 'BentoChip("Bento"' in bento_settings
assert "BentoUiStyleCard(" in bento_settings
assert "appViewModel.setUiStyle(UiStyle.CLASSIC)" in bento_settings
assert "appViewModel.setUiStyle(UiStyle.BENTO)" in bento_settings
assert "Interface style" in bento_document
assert 'BentoChip("Classic", active = uiStyle == UiStyle.CLASSIC' in bento_document
assert 'BentoChip("Bento", active = uiStyle == UiStyle.BENTO' in bento_document
assert "Interface style" in web_classic_settings
assert "switchUi('classic')" in web_classic_settings and "switchUi('bento')" in web_classic_settings
assert "open: id === 'appearance'" in web_classic_settings
assert "Interface style" in web_bento_settings
assert "UI_STYLES.map" in web_bento_settings and "switchUi(style.id)" in web_bento_settings

# --------------------------------------------------- API and preview parity
assert '.put("uiStyle", settings.uiStyle.name)' in remote_json
assert 'if (body.has("uiStyle"))' in routes
assert "deps.app.settings.setUiStyle(style)" in routes
assert "applied.put(\"uiStyle\")" in routes
assert "theme, UI style, watchlist, bots" in registry
assert "let uiStyle = 'CLASSIC'" in preview
assert "body?.uiStyle" in preview
assert "return { uiStyle, themeMode:" in preview
assert "### Native Compose" in docs and "all ten native destinations" in docs
assert "Exact mobile rebuild" in docs

print(f"OK — native Bento covers {len(DESTINATIONS)} classic destinations, "
      f"{len(WEB_ROUTES)} web routes plus the nested surfaces, Classic is "
      "preserved, and the phone-wide style switch is in Settings, the API, "
      "the drawer, both Settings pages and the preview")
