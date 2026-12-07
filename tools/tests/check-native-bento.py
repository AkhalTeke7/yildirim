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
bento_tools = read("ui/bento/BentoToolScreens.kt")
bento_glyphs = read("ui/bento/BentoGlyphs.kt")
bento_router = read("ui/bento/BentoNativeScreen.kt")
bento_workspaces = read("ui/bento/BentoWorkspaces.kt")
bento_settings = read("ui/bento/BentoSystemScreens.kt")
web_classic_app = (ROOT / "app/src/main/assets/remote/js/app.js").read_text(encoding="utf-8")
web_classic_settings = (ROOT / "app/src/main/assets/remote/js/views/settings.js").read_text(encoding="utf-8")
web_bento_settings = (ROOT / "app/src/main/assets/remote/js/bento/views/settings.js").read_text(encoding="utf-8")
web_bento_drawer = (ROOT / "app/src/main/assets/remote/js/bento/app.js").read_text(encoding="utf-8")
web_ui_style = (ROOT / "app/src/main/assets/remote/js/ui-style.js").read_text(encoding="utf-8")


def function_body(source: str, signature: str) -> str:
    """The body of one Kotlin function, so a rule about one screen cannot be
    satisfied by a line living on a different screen in the same file."""
    start = source.index(signature)
    depth, seen = 0, False
    for i in range(start, len(source)):
        if source[i] == "{":
            depth, seen = depth + 1, True
        elif source[i] == "}":
            depth -= 1
            if seen and depth == 0:
                return source[start:i + 1]
    raise AssertionError(f"unbalanced braces after {signature}")


bento_drawer = function_body(bento_document, "fun BentoDrawer(")
bento_server = function_body(bento_settings, "fun BentoServerScreen(")
bento_settings_index = function_body(bento_settings, "fun BentoSettingsScreen(")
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
assert "if (!followSavedStyle()) boot();" in web_classic_app

# ------------------------------------------------------ both styles keep themes
for mode in ("NIGHT", "DAY", "DAWN", "NAVY", "CUSTOM"):
    assert f"ThemeMode.{mode} ->" in palette, mode
assert "fun bentoPalette(mode: ThemeMode" in palette
assert "fun bentoDossierColors(b: BentoColors): DossierColors" in palette
assert "bentoDossierColors(LocalBentoColors.current)" in theme
# Exactly one definition, in the document that Appearance draws it from.
assert "fun BentoThemeSwatches(" in bento_document
assert bento_kit.count("fun BentoThemeSwatches(") == 0, "the duplicate swatch strip came back"
assert "BentoMoreSheet" not in bento_kit, "the dead pre-drawer nav sheet came back"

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
# The AI prompt dock carries live skill/provider context and keeps all three actions native.
ai_screen = bento_tools.split("fun BentoAiScreen(", 1)[1].split("internal fun bentoAiModelLabel", 1)[0]
for token in (
    "BentoChatComposer(", "skillName = activeSkill?.name", "skillTagline = activeSkill?.tagline",
    'onAdd = { pickFiles.launch(arrayOf("*/*")) }', 'onChooseModel = { onNavigate("settings/ai") }',
    "viewModel.sendWith(prompt, staged)", "sending = stream.sending", "enabled = activeSkill != null", "onSendStaged",
):
    assert token in ai_screen, f"native AI composer lost its live context/action: {token}"
ai_composer = bento_document.split("fun BentoChatComposer(", 1)[1].split("\n/**", 1)[0]
for token in (
    "BasicTextField(", "ImeAction.Send", "Attach image or file", "AI model: $modelLabel", "BentoAttachmentThumb",
    "Send message", "value.isNotBlank()", "onClick = onChooseModel", "onClick = onAdd", "onSend()",
):
    assert token in ai_composer, f"native AI composer lost its interaction: {token}"
assert "reverseLayout = true" in ai_screen and "listState.firstVisibleItemIndex == 0" in ai_screen
assert "This turn · tools" not in ai_screen and 'thread.filterNot { it.role.equals("tool", ignoreCase = true) }' in ai_screen
assert "MarkdownContent(message.content)" in bento_tools, "native assistant replies must retain Markdown rendering"
assert 'composable("settings/ai/custom")' in bento_shell
assert 'routeParts.getOrNull(1) == "custom"' in bento_settings
assert 'PROVIDER_CATALOG.filter { it.id == "custom" }' in bento_settings
# The editor's endpoint field reads the credential being edited (or the catalogue
# default for a new key), so a second key keeps its own base URL.
assert 'editingKey?.baseUrl' in bento_settings and 'BentoInput(baseUrlValue' in bento_settings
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
for name in ("BentoTile", "BentoFlower", "BentoHeader", "BentoFloatingNav", "BentoUiStyleCard"):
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
# The drawer no longer takes the style switch: it is not a settings page.
assert "BentoDrawer(" in bento_shell
# The complaint was that Bento's default made the old Classic switch unreachable:
# AppScaffold early-returns before SettingsScreen. Earlier this was "fixed" by
# repeating the switch in the drawer, the settings index, the Desktop-mode page
# and both web documents — which is the duplication the owner then asked to be
# removed. It now has one home, Settings → Appearance, on both platforms.
# One page, one pair of cards: Settings → Appearance.
assert "Interface style" in bento_settings
appearance = bento_settings.split('            "appearance" -> {', 1)[1].split('            "engine" -> {', 1)[0]
assert appearance.count("BentoUiStyleCard(") == 2, "Appearance lost or repeated the style cards"
custom_theme = appearance.split('BentoLabel("Custom theme")', 1)[1].split('BentoLabel("Interface style")', 1)[0]
assert 'trailing = {' in custom_theme and '.size(34.dp)' in custom_theme
assert 'BentoHint(' not in custom_theme, "the crossed-out helper copy returned above the color fields"
assert 'BentoGlyph("palette", size = 15.dp' in custom_theme
assert 'Spacer(Modifier.height(4.dp))' in custom_theme, "the apply action needs a little separation from the fields"
classic_theme_row = function_body(settings, "private fun CustomThemeColorRow(")
assert 'ColorSwatch(' in classic_theme_row and 'size = 32.dp' in classic_theme_row
assert 'Two colours run the whole page.' not in settings
assert bento_settings.count("BentoUiStyleCard(") == 2, "the style cards appear more than once"
assert "Interface style" in web_bento_settings
assert "createStyleChoices()" in web_bento_settings
assert "for (const style of UI_STYLES)" in web_ui_style and "switchUi(style.id)" in web_ui_style
# ...and nothing else may offer it. The drawer is a map of the app; Desktop mode
# is about the server; the classic settings page links here instead of repeating.
assert "Interface style" not in bento_drawer, "the drawer repeats the settings page"
assert 'BentoChip("Classic"' not in bento_drawer
assert "Interface style" not in bento_server, "Desktop mode repeats the settings page"
assert "Interface style" not in web_bento_drawer
assert "switchUi(" not in web_classic_settings, "the classic page repeats the UI switch"
# The shell itself may only mention the switch in its dead-end recovery card
# (a boot failure offers "Open Classic UI"); the drawer and menu never do.
assert web_bento_drawer.count("switchUi(") == 1, "the shell offers the UI switch outside its recovery card"
assert "import { switchUi }" in web_bento_drawer and "onClick: () => switchUi('classic')" in web_bento_drawer
assert "Interface style" not in web_bento_drawer
# The one surviving switch, in Bento's Appearance page, delegates to the
# shared renderer whose buttons switch in both directions.
assert "createStyleChoices()" in web_bento_settings

# --------------------------------------------------- API and preview parity
assert '.put("uiStyle", settings.uiStyle.name)' in remote_json
assert 'if (body.has("uiStyle"))' in routes
assert "deps.app.settings.setUiStyle(style)" in routes
assert "applied.put(\"uiStyle\")" in routes
assert "theme, UI style, watchlist, bots" in registry
assert "let uiStyle = 'BENTO'" in preview
assert "if (saved === 'classic' || saved === 'bento') return saved;" in web_ui_style
assert "document.cookie.match" in web_ui_style and "return 'bento'" in web_ui_style
assert "body?.uiStyle" in preview
assert "return { uiStyle, themeMode:" in preview
assert "### Native Compose" in docs and "all ten native destinations" in docs
assert "Exact mobile rebuild" in docs

print(f"OK — native Bento covers {len(DESTINATIONS)} classic destinations, "
      f"{len(WEB_ROUTES)} web routes plus the nested surfaces, Classic is "
      "preserved, and the phone-wide style switch has one home — Settings → "
      "Appearance — with the API and the preview still serving it")
