#!/usr/bin/env python3
"""Bento reaches the nested panels, charts, sheets, dialogs and alarm too.

The ten destinations are only the top of the tree. Under them live indicator
editors, chart skins, candle presets, drawing toolbars, markdown bubbles, inbox
article sheets, journal dialogs, settings panes, the crash screen and the alarm
activity. This guard checks their Bento shape, font, icon and colour adaptations.
The shared chart deliberately retains Classic icons in both UI styles.
"""
from __future__ import annotations

import re
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
K = ROOT / "app/src/main/java/com/pricealert/dossier"
UI = K / "ui"

def read(relative: str) -> str:
    return (K / relative).read_text(encoding="utf-8")

theme = read("ui/theme/Theme.kt")
type_faces = read("ui/theme/Type.kt")
bento_icons = read("ui/components/BentoIcons.kt")
line_icons = read("ui/components/LineIcons.kt")
chart_style = read("ui/markets/ChartStyle.kt")
price_chart = read("ui/markets/PriceChart.kt")
markdown = read("ui/ai/MarkdownContent.kt")
markets = read("ui/markets/MarketsScreen.kt")
indicator_render = read("ui/indicators/IndicatorRender.kt")
indicators_panel = read("ui/indicators/IndicatorsPanel.kt")
alarm = read("alert/AlertAlarmActivity.kt")
main_activity = read("MainActivity.kt")
crash = read("ui/CrashScreen.kt")
docs = (ROOT / "docs/bento-ui.md").read_text(encoding="utf-8")

# ------------------------------------------------ global shape / font / icon axes
assert "BentoMaterialShapes" in theme and "shapes = if (uiStyle == UiStyle.BENTO)" in theme
assert "fun Dossier.corner(size: Dp)" in theme
assert "fun Dossier.corners(" in theme
assert "val fonts: AppFontFaces" in theme
assert "BentoFonts" in type_faces
assert "fraunces = AppFonts.spaceGrotesk" in type_faces
assert "orkhon = AppFonts.jetbrainsMono" in type_faces
assert "MATERIAL_TO_LINE" in bento_icons and "fun BentoIcon(" in bento_icons
assert "fun LineIconAt(" in line_icons
mapped = set(re.findall(r'"([a-z]+)" to "', bento_icons))
used = {
    name.lower()
    for p in K.rglob("*.kt")
    if p.name != "BentoIcons.kt"
    for name in re.findall(r"Icons\.Filled\.(\w+)", p.read_text(encoding="utf-8"))
}
assert not (used - mapped), f"unmapped Material icons: {sorted(used - mapped)}"

# Direct RoundedCornerShape / Icon calls normally use Bento-aware helpers.
# The exact mobile Bento document is a separate view tree. Its literal kit
# radii (28dp tiles, 20dp fields, 999dp pills) are the source of truth, so they
# are deliberately exempt from the shared Classic `Dossier.corner` bridge.
# The replay start sheet is also Bento-only despite living with Markets replay
# state. The shared chart's on-canvas indicator and drawing-menu controls are a
# separate, narrowly scoped exception: they intentionally use Classic icons.
BENTO_DOCUMENT = "ui/bento/"
BENTO_ONLY_FILES = {"ui/markets/BentoReplayStartSheet.kt"}
def is_bento_document(relative):
    return relative.startswith(BENTO_DOCUMENT) or relative in BENTO_ONLY_FILES

shape_offenders = [
    p.relative_to(K).as_posix()
    for p in K.rglob("*.kt")
    if p.name != "Theme.kt"
    and not is_bento_document(p.relative_to(K).as_posix())
    and re.search(r"(?<![A-Za-z])RoundedCornerShape\(", p.read_text())
]
assert not shape_offenders, f"Classic-only corners remain: {shape_offenders}"
# Dossier.corner / Dossier.corners are top-level extensions: importing the
# Dossier object alone is not enough, the extension itself must be imported.
corner_import_offenders = []
for p in K.rglob("*.kt"):
    source = p.read_text(encoding="utf-8")
    relative = p.relative_to(K).as_posix()
    if "package com.pricealert.dossier.ui.theme" in source or p.name == "Theme.kt":
        continue
    if is_bento_document(relative):
        continue
    if "Dossier.corner(" in source and "import com.pricealert.dossier.ui.theme.corner" not in source:
        corner_import_offenders.append(p.relative_to(K).as_posix() + " (corner)")
    if "Dossier.corners(" in source and "import com.pricealert.dossier.ui.theme.corners" not in source:
        corner_import_offenders.append(p.relative_to(K).as_posix() + " (corners)")
assert not corner_import_offenders, f"missing corner extension imports: {corner_import_offenders}"
chart_icon_sections = []
for function in ("QuickIndicatorList", "DrawingMenuCard", "DrawingMenuItem"):
    start = markets.index(f"private fun {function}(")
    end = markets.index("\n}\n", start) + 2
    chart_icon_sections.append((start, end))
icon_offenders = []
for p in K.rglob("*.kt"):
    relative = p.relative_to(K).as_posix()
    if p.name in ("BentoIcons.kt", "LineIcons.kt") or is_bento_document(relative):
        continue
    for match in re.finditer(r"(?<![A-Za-z])Icon\(", p.read_text(encoding="utf-8")):
        if relative == "ui/markets/MarketsScreen.kt" and any(start <= match.start() < end for start, end in chart_icon_sections):
            continue
        icon_offenders.append(relative)
assert not icon_offenders, f"Classic-only icons outside the chart remain: {icon_offenders}"

# ------------------------------------------- the exact mobile Bento document
bento_design = read(BENTO_DOCUMENT + "BentoDesign.kt")
bento_glyphs = read(BENTO_DOCUMENT + "BentoGlyphs.kt")
bento_screens = [
    BENTO_DOCUMENT + "BentoNativeScreen.kt",
    BENTO_DOCUMENT + "BentoTradeScreens.kt",
    BENTO_DOCUMENT + "BentoToolScreens.kt",
    BENTO_DOCUMENT + "BentoSystemScreens.kt",
]
assert "lobes: Int = 9" in bento_design, "the exact nine-lobe flower was lost"
assert "val BENTO_ROUTES" in bento_design and "fun BentoDrawer(" in bento_design
assert "BentoGlyphPaths" in bento_glyphs, "the web glyph paths are missing"
for rel in bento_screens:
    assert "BentoPage" in read(rel), f"{rel} is not a native Bento tile page"

# ------------------------------------------------------ every screen under a tab
SCREENS = {
    "markets": "ui/markets/MarketsScreen.kt",
    "alerts": "ui/alerts/AlertScreen.kt",
    "journal": "ui/journal/JournalScreen.kt",
    "news": "ui/news/NewsScreen.kt",
    "sessions": "ui/sessions/SessionsScreen.kt",
    "checklist": "ui/checklist/ChecklistScreen.kt",
    "ai": "ui/ai/AiScreen.kt",
    "inbox": "ui/admin/InboxScreen.kt",
    "feedback": "ui/admin/FeedbackScreen.kt",
    "settings": "ui/settings/SettingsScreen.kt",
}
ADAPTED = (
    "Dossier.corner", "Dossier.corners", "BentoIcon(", "Dossier.bentoMode",
    "Dossier.bento", "rememberChartSkin", "forBento", "labelBg",
)
for route, rel in SCREENS.items():
    source = read(rel)
    assert any(token in source for token in ADAPTED), f"{route} screen stayed Classic-only: {rel}"

# -------------------------------------------------------------- nested panels
NESTED = {
    "ui/alerts/AlertConditionPicker.kt": "Dossier.corner",
    "ui/ai/MarkdownContent.kt": "Dossier.corner",
    "ui/admin/InboxArticleSheet.kt": "Dossier.corner",
    "ui/admin/AdminScreens.kt": "Dossier.corner",
    "ui/journal/JournalShareCard.kt": "Dossier.corner",
    "ui/journal/SendToJournalSheet.kt": "Dossier.corner",
    "ui/markets/ChartModes.kt": "Dossier.corner",
    "ui/markets/ReplayOverlay.kt": "Dossier.corner",
    "ui/common/DossierConfirmDialog.kt": "Dossier.corner",
    "ui/components/ColorPickerDialog.kt": "Dossier.corner",
    "ui/remote/RemoteAccessPane.kt": "Settings → Appearance → Interface style",
}
for rel, token in NESTED.items():
    assert token in read(rel), f"nested panel {rel} missed its Bento adaptation"

# ---------------------------------------------------------- charts & indicators
assert "fun ChartSkinColors.forBento(b: BentoColors)" in chart_style
assert "fun rememberChartSkin(" in chart_style
assert "fun chartSkinOptions()" in chart_style
assert "BENTO_CANDLE_THEME" in chart_style and "fun candleThemeOptions()" in chart_style
assert "rememberChartSkin(" in price_chart
assert "indicatorBg" in price_chart and "chartFurniture" in price_chart
assert "rewardDefault" in price_chart and "riskDefault" in price_chart
assert "drawIndicatorOverlay(" in price_chart and "indicatorBg)" in price_chart
assert "rewardDefault: Color" in price_chart and "riskDefault: Color" in price_chart
assert "chartFurniture: Color" in price_chart
assert "fonts: com.pricealert.dossier.ui.theme.AppFontFaces" in markdown
assert "labelBg: Color" in indicator_render
assert "scrim" in indicators_panel and "swatchFallback" in indicators_panel
for token in ("rememberChartSkin", "chartSkinOptions", "candleThemeOptions", "autoInk", "chartSkin"):
    assert token in markets, token

# ------------------------------------------ alarm + crash are phone surfaces too
assert "fun alarmColors(): AlarmColors" in alarm
assert "uiStyle = settings.uiStyle" in alarm
assert "crashSettings" in main_activity and "uiStyle = crashSettings.uiStyle" in main_activity
assert "Dossier.corner" in crash
assert "## Nested sections" in docs

adapted_files = sum(
    1 for p in K.rglob("*.kt")
    if any(token in p.read_text(encoding="utf-8") for token in ADAPTED)
)
print(f"OK — nested Bento reaches {len(SCREENS)} screen trees, "
      f"{len(NESTED)} named panels, the exact mobile document, charts/indicators, "
      f"alarm and crash ({adapted_files} adapted Kotlin files; Classic icons scoped to the chart)")
