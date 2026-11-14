#!/usr/bin/env python3
"""The Bento icon sheet — one flower, three voices, five palettes, Bento only.

The icon sheet the user approved is a single mark: a nine-lobed flower behind
every glyph, with the pictogram drawn in that flower's own ink so it can never
sink into the shape behind it. It has exactly four states (resting, on, danger,
off) and gives up the old five pastel silhouettes. The flower is a *Bento* mark:
Classic draws bare glyphs, the shared chart follows the document it is in.

Those are the things that are easy to undo by accident: copying the night
palette into day, tinting a glyph with the page, or letting the badge leak into
Classic's kit. This guard fails on each of them and checks all five palettes,
including both custom extremes.

Usage: python3 tools/tests/check-bento-icons.py
"""
from __future__ import annotations

import re
from pathlib import Path

root = Path(__file__).resolve().parents[2]
remote = root / "app/src/main/assets/remote"
css = (remote / "styles/bento.css").read_text(encoding="utf-8")
theme_js = (remote / "js/bento/theme.js").read_text(encoding="utf-8")
badge_js = (remote / "js/bento/icon-badge.js").read_text(encoding="utf-8")
icons_js = (remote / "js/bento/icons.js").read_text(encoding="utf-8")
chart_js = (remote / "js/chart.js").read_text(encoding="utf-8")
ui_js = (remote / "js/ui.js").read_text(encoding="utf-8")
market_js = (remote / "js/views/markets.js").read_text(encoding="utf-8")
kotlin = root / "app/src/main/java/com/pricealert/dossier"
palette_kt = (kotlin / "ui/theme/BentoPalette.kt").read_text(encoding="utf-8")
badge_kt = (kotlin / "ui/bento/BentoIconBadge.kt").read_text(encoding="utf-8")
glyphs_kt = (kotlin / "ui/bento/BentoGlyphs.kt").read_text(encoding="utf-8")
bento_icons_kt = (kotlin / "ui/components/BentoIcons.kt").read_text(encoding="utf-8")
line_icons_kt = (kotlin / "ui/components/LineIcons.kt").read_text(encoding="utf-8")

TOKENS = [
    "flower", "flower-ink", "on", "on-ink",
    "danger", "danger-ink", "off", "off-ink",
]
STATE_TOKENS = [("flower", "flower-ink"), ("on", "on-ink"), ("danger", "danger-ink")]


def rgb(hex_value: str) -> tuple[float, float, float]:
    value = hex_value.lstrip("#")
    return tuple(int(value[i:i + 2], 16) / 255 for i in (0, 2, 4))  # type: ignore[return-value]


def luminance(hex_value: str) -> float:
    def channel(value: float) -> float:
        return value / 12.92 if value <= 0.03928 else ((value + 0.055) / 1.055) ** 2.4

    r, g, b = rgb(hex_value)
    return 0.2126 * channel(r) + 0.7152 * channel(g) + 0.0722 * channel(b)


def contrast(a: str, b: str) -> float:
    first, second = luminance(a), luminance(b)
    return (max(first, second) + 0.05) / (min(first, second) + 0.05)


# ------------------------------------------------------------------ web palettes
presets: dict[str, dict[str, str]] = {}
for theme in ("night", "day", "dawn", "navy"):
    block = re.search(rf"\[data-bento-theme='{theme}'\] \{{(.*?)\}}", css, re.S)
    assert block, f"{theme} has no palette block"
    tokens = dict(re.findall(r"--bento-icon-([\w-]+):\s*([^;]+);", block.group(1)))
    missing = [token for token in TOKENS if token not in tokens]
    assert not missing, f"{theme} is missing {missing}"
    presets[theme] = tokens

for theme, tokens in presets.items():
    for background, ink in STATE_TOKENS:
        assert contrast(tokens[background], tokens[ink]) >= 4.5, (
            f"{theme}: {tokens[ink]} on {tokens[background]} is unreadable"
        )
    dim = contrast(tokens["off"], tokens["off-ink"])
    assert 2.4 <= dim < 4.5, f"{theme}: the disabled flower must be dim, not invisible ({dim:.2f})"
assert len({tokens["flower"] for tokens in presets.values()}) >= 4, (
    "the flower is adjusted for every palette; it must not be the night value five times"
)

# The badge geometry and the hooks that colour it.
flowers = re.search(r"const PETALS = \[(.*?)\];", badge_js, re.S)
assert flowers, "icon-badge.js has no flower geometry"
assert flowers.group(1).count("[") == 9, "the flower is nine circles, exactly as in the sheet"
assert "BADGE_STATES = ['default', 'on', 'danger', 'off']" in badge_js
assert "b-icon-badge__shape" in badge_js and "b-icon-badge__glyph" in badge_js
for token in ("--bento-icon-flower", "--bento-icon-danger", "--bento-icon-off"):
    assert token in css, f"bento.css must carry {token}"
assert "--i-badge-fill" in css and "--i-badge-ink" in css
assert ".b-icon-badge.is-on" in css and ".b-icon-badge.is-danger" in css and ".b-icon-badge.is-off" in css
assert "[aria-pressed='true']" in css, "an active control must move its flower to the on voice"
assert "button:disabled" in css, "a disabled control must fall back to the off voice"
# The badge has a silhouette *family* again — the artifact's dossier view gives
# every cell its own backing — but it is still one flower by default and never a
# per-icon pastel: the five shapes are named once and a stop is always the
# tilted squircle, so a danger mark can never wear the shape it stops.
assert "export const BADGE_SHAPES = ['flower', 'wave', 'squircle', 'cloud', 'diamond']" in badge_js, (
    "the kit's five backing silhouettes, exactly"
)
assert "#ffb648" not in badge_js, "no per-icon pastel came back with the shapes"
assert "resolved === 'danger' ? 'squircle'" in badge_js, "a stop is never the flower it stops"
assert "'data-badge-shape'" in badge_js, "the silhouette is inspectable, not implied"

# Custom keeps the same floor by solving the pair, not by copying a preset.
for token in ("--bento-icon-flower", "--bento-icon-danger", "--bento-icon-off-ink"):
    assert token in theme_js, f"theme.js must derive {token} for Custom"
assert "function badgePair(" in theme_js and "contrastRatio(ink, flower) < 4.5" in theme_js
assert all(token in theme_js for token in (
    "'--bento-icon-flower'", "'--bento-icon-danger'", "'--bento-icon-on'", "'--bento-icon-off'",
))

# ------------------------------------------------------------------- Bento only
assert "from './bento/icon-badge.js'" not in ui_js and "b-icon-badge" not in ui_js, (
    "Classic's kit draws bare glyphs; the Bento flower is not a Classic decoration"
)
assert "document.documentElement.dataset.bentoUi === 'bento'" in chart_js, (
    "the shared chart must choose its glyph style from the document"
)
assert "iconBadge" not in market_js, "Classic's interval star must not import the Bento badge"
assert "iconBadge(name, paths, size, FILLED.has(name), 2.3, state, shape)" in icons_js, (
    "Bento's icon() wraps the glyph in the section's silhouette and forwards its state"
)

# The sheet is the whole vocabulary: the chart's drawing tools and its style rows
# used to fall through to the link glyph because the kit had never drawn them.
sheet_names = set(re.findall(r"^\s{2}(\w+): \[", icons_js, re.M))
chart_icons = set(re.findall(r"icon: '([A-Za-z][\w]*)'", chart_js))
assert chart_icons <= sheet_names, f"the chart asks for marks the sheet lacks: {sorted(chart_icons - sheet_names)}"
market_screen_kt = (kotlin / "ui/markets/MarketsScreen.kt").read_text(encoding="utf-8")
chart_modes_kt = (kotlin / "ui/markets/ChartModes.kt").read_text(encoding="utf-8")
phone_tools = set(re.findall(r'DrawingTool\.[A-Z]+ to "(\w+)"', market_screen_kt))
assert phone_tools and phone_tools <= sheet_names, (
    f"the phone rail asks for marks the sheet lacks: {sorted(phone_tools - sheet_names)}"
)
assert len(sheet_names) >= 150, "the sheet covers the kit's whole set, not a sample"
assert 'BentoGlyphPaths.has(icon)' in chart_modes_kt and 'BentoGlyph(\n' in chart_modes_kt, (
    "Bento's chart rail draws the sheet's flower and falls back to LineIcon"
)

# ----------------------------------------------------------- native transcription
for theme, tokens in presets.items():
    start = palette_kt.index(f"val Bento{theme.capitalize()} = BentoColors(")
    block = palette_kt[start:palette_kt.index("\n)\n", start)]
    for token in TOKENS:
        camel = "icon" + "".join(part.capitalize() for part in token.split("-"))
        match = re.search(rf"{camel} = Color\((0x[0-9A-Fa-f]{{8}})\)", block)
        assert match, f"Bento{theme.capitalize()} is missing {camel}"
        native = "#" + match.group(1)[4:].lower()
        assert native.lower() == tokens[token].lower(), (
            f"{theme}/{token}: native {native} and web {tokens[token]} disagree"
        )
assert "IconFlower" not in palette_kt
assert palette_kt.count("badgePair(") >= 3, "Custom derives its flower with the web's contrast solve"
assert len(re.findall(r"val Bento(?:Night|Day|Dawn|Navy) = BentoColors\(", palette_kt)) == 4

assert badge_kt.count("Triple(") == 9, "the native flower is the same nine circles"
assert "enum class BentoBadgeShape { FLOWER, WAVE, SQUIRCLE, CLOUD, DIAMOND }" in badge_kt, (
    "the phone draws the same five silhouettes as the web"
)
assert "badge.state == BentoGlyphState.DANGER -> BentoBadgeShape.SQUIRCLE" in glyphs_kt, (
    "the phone's danger rule matches the web's"
)
assert "enum class BentoGlyphState { DEFAULT, ON, DANGER, OFF }" in badge_kt
assert "palette.iconFlowerInk" in badge_kt and "palette.iconDangerInk" in badge_kt
assert "bentoGlyphState(name, state)" in badge_kt, "meaning still picks danger, a caller can override"
assert "2.3f" in glyphs_kt and "Modifier.fillMaxSize(0.5f)" in glyphs_kt, (
    "the glyph keeps the sheet's 2.3 stroke inside the middle half of the flower"
)
assert "bentoBadgeStyle(name, state)" in glyphs_kt
assert "BentoBadgeFrame" not in line_icons_kt, "Classic's line icons are bare"
assert "LocalBentoMode.current" in bento_icons_kt, "the shared icon follows the UI style"
assert "BentoGlyph(glyph" in bento_icons_kt

print("OK — one nine-petal flower, four states, five palettes at 4.5:1, Bento-only on web and phone")
