#!/usr/bin/env python3
"""The approved Bento icon sheet — sixteen silhouettes, sixty-nine pairs.

The sheet the user approved (`Bento Journal` · screen 5 · "Icon set") is a set,
not a single mark: sixteen badge silhouettes and sixty-nine two-tone glyphs, and
**no two icons share the same pair**. The glyph is a 28 % backing tone under the
sheet's one 2.2 line, drawn in the sheet's deep ink, so a pictogram can never
sink into the shape behind it — on night, day, dawn, navy and a derived Custom
pair alike.

Those are the things that are easy to undo by accident: letting a tint drift
between the web and the phone, giving two icons the same silhouette-and-tint
pair, tinting a glyph with the page instead of the sheet's ink, or letting the
badge leak into Classic's kit. This guard checks all of them, and checks the
drawing is vectors end to end — the sheet's own answer to "make it bigger
without getting soft".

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
sheet_js = (remote / "js/bento/icon-sheet.js").read_text(encoding="utf-8")
chart_js = (remote / "js/chart.js").read_text(encoding="utf-8")
ui_js = (remote / "js/ui.js").read_text(encoding="utf-8")
market_js = (remote / "js/views/markets.js").read_text(encoding="utf-8")
kotlin = root / "app/src/main/java/com/pricealert/dossier"
palette_kt = (kotlin / "ui/theme/BentoPalette.kt").read_text(encoding="utf-8")
badge_kt = (kotlin / "ui/bento/BentoIconBadge.kt").read_text(encoding="utf-8")
glyphs_kt = (kotlin / "ui/bento/BentoGlyphs.kt").read_text(encoding="utf-8")
sheet_kt = (kotlin / "ui/bento/BentoIconSheet.kt").read_text(encoding="utf-8")
bento_icons_kt = (kotlin / "ui/components/BentoIcons.kt").read_text(encoding="utf-8")
line_icons_kt = (kotlin / "ui/components/LineIcons.kt").read_text(encoding="utf-8")

TOKENS = [
    "flower", "flower-ink", "on", "on-ink",
    "danger", "danger-ink", "off", "off-ink",
]
STATE_TOKENS = [("flower", "flower-ink"), ("on", "on-ink"), ("danger", "danger-ink")]

#: The sheet's sixteen silhouettes, in its own order (`sh0`…`sh15`), plus the
#: kit's one-line scalloped flower that the brand and the dossier already wear.
SHEET_SHAPES = [
    "flower", "blob", "squircle", "cloud", "circle", "diamond", "hex", "rosette",
    "bloom", "leaf", "pill", "octagon", "shield", "quarter", "sun", "cross",
]
TONES = {"pe": "#ffb08a", "am": "#ffc65c", "mi": "#6fe0b4",
         "la": "#cfc3ff", "sk": "#a9c8ff", "ro": "#ff9db8"}
TONE_INK = "#1b1426"
TONE_KT = {"pe": "PEACH", "am": "AMBER", "mi": "MINT",
           "la": "LILAC", "sk": "SKY", "ro": "ROSE"}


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
    block = re.search(rf"\[data-bento-theme='{theme}'\] \{{(.*?)\n\}}", css, re.S)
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
    assert 2.4 <= dim < 4.5, f"{theme}: the disabled pair must be dim, not invisible ({dim:.2f})"
assert len({tokens["flower"] for tokens in presets.values()}) >= 4, (
    "the quiet voice is adjusted for every palette; it must not be the night value four times"
)

# -------------------------------------------------------------- the sheet itself
shapes_line = re.search(r"export const SHEET_SHAPES = \[(.*?)\];", sheet_js, re.S)
assert shapes_line, "icon-sheet.js must name its silhouettes once"
web_shapes = re.findall(r"'([a-z]+)'", shapes_line.group(1))
assert web_shapes == SHEET_SHAPES, f"the sheet's sixteen silhouettes, in its order: {web_shapes}"

parts_block = re.search(r"export const SHAPE_PARTS = \{(.*?)\n\};", sheet_js, re.S)
assert parts_block, "the sheet's silhouettes must be drawn, not described"
parts_body = parts_block.group(1)
for name in SHEET_SHAPES:
    assert re.search(rf"\n  {name}: \[", parts_body), f"silhouette {name} has no parts"
# Three primitives only: circles, rounded squares and closed paths. No bitmaps —
# that is what lets the same icon be drawn at 22 px and at 120 px.
assert "data:image" not in sheet_js and "<image" not in sheet_js and "base64" not in sheet_js, (
    "the sheet is vectors; a raster badge would go soft the moment it is enlarged"
)
assert parts_body.count("['dot'") >= 30, "the lobed silhouettes are circles, as the sheet draws them"

tones_line = re.search(r"export const SHEET_TONES = \[(.*?)\];", sheet_js)
assert tones_line, "the six soft tints are a named set"
assert re.findall(r"'([a-z]+)'", tones_line.group(1)) == list(TONES), "six tints, in the sheet's order"
assert f"export const TONE_INK = '{TONE_INK}';" in sheet_js, "one ink sits on every tint"
for tone, value in TONES.items():
    assert contrast(value, TONE_INK) >= 4.5, f"ink on the {tone} tint is unreadable"

glyph_pairs_web = re.findall(r"\n  (\w+): \{\n    shape: '([a-z]+)', tone: '([a-z]+)',", sheet_js)
assert glyph_pairs_web, "the sheet must carry its glyphs"
assert all(shape in SHEET_SHAPES for _, shape, _ in glyph_pairs_web), "every glyph names a sheet silhouette"
assert all(tone in TONES for _, _, tone in glyph_pairs_web), "every glyph names a sheet tint"
assert len(glyph_pairs_web) >= 69, f"the sheet's sixty-nine glyphs ({len(glyph_pairs_web)} found)"
pairs = [(shape, tone) for _, shape, tone in glyph_pairs_web]
assert len(pairs) == len(set(pairs)), "no two icons share the same silhouette-and-tint pair"
assert len({shape for shape, _ in pairs}) == len(SHEET_SHAPES), "every silhouette is used at least once"

# The two-tone drawing: a 28 % backing under the sheet's 2.2 line, and a glyph
# big enough to read. The sheet prints a pictogram, not a stamp: it fills 70 % of
# the badge and sits centred in it. (The old middle-half geometry is what made a
# whole column of icons look like the same smudge.)
assert "'fill-opacity': '.28'" in badge_js, "the backing tone is the sheet's 28 %"
glyph_scale = float(re.search(r"const GLYPH_SCALE = ([0-9.]+)", badge_js).group(1))
assert glyph_scale >= 2.5, f"the badge glyph fills {24 * glyph_scale:.0f} % of the box — too small to read"
assert 24 * glyph_scale <= 78, "a glyph wider than the badge spills past its silhouette"
origin = float(re.search(r"const GLYPH_ORIGIN = Number\(\(\(100 - 24 \* GLYPH_SCALE\) / 2\)\.toFixed\(1\)\)", badge_js) and
               str((100 - 24 * glyph_scale) / 2))
assert abs((100 - 24 * glyph_scale) / 2 - origin) < 0.06, "the glyph is centred, not pushed into a corner"
assert "strokeWidth = 2.2" in badge_js or "strokeWidth = 2.3" in badge_js, "one stroke weight"
assert "data-badge-tone" in badge_js, "the tint is inspectable, not implied"
assert "data-badge-shape" in badge_js, "the silhouette is inspectable, not implied"

# The badge hooks and the six tints in CSS.
assert "--i-badge-fill" in css and "--i-badge-ink" in css
for token in ("--bento-icon-flower", "--bento-icon-danger", "--bento-icon-off", "--bento-tint-ink"):
    assert token in css, f"bento.css must carry {token}"
for tone in TONES:
    assert f"--bento-tint-{tone}:" in css, f"bento.css must carry the {tone} tint"
    assert f"[data-badge-tone='{tone}']" in css, f"the {tone} tint needs its rule"
assert ".b-icon-badge.is-on" in css and ".b-icon-badge.is-danger" in css and ".b-icon-badge.is-off" in css
assert "[aria-pressed='true']" in css, "an active control must move its badge to the on voice"
assert "button:disabled" in css, "a disabled control must fall back to the off voice"
assert "[data-badge-tone='quiet']" in css, "dense chrome needs the sheet's quiet row"
assert ":is(.b-tool, .b-tool-rail__btn, .b-tools" in css, "a tool rail goes quiet instead of sixteen tints"

# ------------------------------------------------------------------- Bento only
# Classic's own line stays bare on Classic's document; on the Bento document the
# very same call draws the sheet's badge, so the chart rail and every shared
# surface wear the same marks as the phone. The delegation must be a runtime
# branch — never an unconditional badge — and the bare path must survive.
assert "export function icon(name, size = 15)" in ui_js
assert "if (isBentoDocument()) {" in ui_js, (
    "Classic's icon() must choose its drawing from the document, not always badge"
)
assert "const svg = document.createElementNS('http://www.w3.org/2000/svg', 'svg');" in ui_js, (
    "Classic's own bare glyph must still be drawn on the Classic dashboard"
)
assert "svg.setAttribute('stroke-width', '1.6')" in ui_js, "the Classic stroke weight is unchanged"
assert ui_js.index("if (isBentoDocument()) {") < ui_js.index("const svg = document.createElementNS"), (
    "the Bento branch is the one that returns early"
)
assert "document.documentElement.dataset.bentoUi === 'bento'" in chart_js, (
    "the shared chart must choose its glyph style from the document"
)
assert "iconBadge" not in market_js, "Classic's interval star must not import the Bento badge"
assert "iconBadge(name, art ? [] :" in icons_js, "Bento's icon() hands the badge the sheet's own drawing"
assert "sheetGlyph(art, size, 2)" in icons_js, "a bare sheet glyph skips the badge but keeps the drawing"

# The sheet is the whole vocabulary: the chart's drawing tools ask for marks, and
# a mark the sheet owns must never fall back to a line icon.
sheet_names = {name for name, _, _ in glyph_pairs_web}
legacy_names = set(re.findall(r"^\s{2}(\w+): \[", icons_js, re.M))
chart_icons = set(re.findall(r"icon: '([A-Za-z][\w]*)'", chart_js))
assert chart_icons <= (sheet_names | legacy_names), (
    f"the chart asks for marks the sheet lacks: {sorted(chart_icons - sheet_names - legacy_names)}"
)
market_screen_kt = (kotlin / "ui/markets/MarketsScreen.kt").read_text(encoding="utf-8")
chart_modes_kt = (kotlin / "ui/markets/ChartModes.kt").read_text(encoding="utf-8")
phone_tools = set(re.findall(r'DrawingTool\.[A-Z]+ to "(\w+)"', market_screen_kt))
assert phone_tools and phone_tools <= (sheet_names | legacy_names), (
    f"the phone rail asks for marks the sheet lacks: {sorted(phone_tools - sheet_names - legacy_names)}"
)
assert len(legacy_names) >= 150, "the kit's own fallback vocabulary is still complete"
assert "BENTO_SHEET_GLYPHS.containsKey(name) || PATHS.containsKey(name)" in glyphs_kt, (
    "the phone's `has()` counts the sheet, so the chart rail never falls back for a sheet mark"
)
assert "BentoGlyphPaths.has(icon)" in chart_modes_kt and "BentoGlyph(" in chart_modes_kt, (
    "Bento's chart rail draws the sheet's badge and falls back to LineIcon"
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
assert palette_kt.count("badgePair(") >= 3, "Custom derives its quiet pair with the web's contrast solve"
assert len(re.findall(r"val Bento(?:Night|Day|Dawn|Navy) = BentoColors\(", palette_kt)) == 4

for tone, value in TONES.items():
    assert f'{TONE_KT[tone]}(Color(0xFF{value[1:].upper()}))' in sheet_kt, (
        f"the phone's {TONE_KT[tone]} tint is the sheet's {value}"
    )
assert "internal val BENTO_TINT_INK = Color(0xFF1B1426)" in sheet_kt, "the same ink on the phone"
for name in SHEET_SHAPES:
    assert f"BentoBadgeShape.{name.upper()}" in sheet_kt, f"the phone draws the {name} silhouette"
assert sheet_kt.count("BentoShapePart.Dot(") >= 30, "the phone's lobed silhouettes are circles too"

glyph_pairs_kt = re.findall(
    r'"(\w+)" to BentoSheetGlyph\(\s*\n?\s*BentoBadgeShape\.([A-Z]+), BentoTint\.([A-Z]+),',
    sheet_kt,
)
assert len(glyph_pairs_kt) == len(glyph_pairs_web), (
    f"the phone carries {len(glyph_pairs_kt)} glyphs, the web {len(glyph_pairs_web)}"
)
web_by_name = {name: (shape, tone) for name, shape, tone in glyph_pairs_web}
for name, shape, tone in glyph_pairs_kt:
    assert name in web_by_name, f"the phone draws {name}, which the web does not"
    web_shape, web_tone = web_by_name[name]
    assert shape.lower() == web_shape, f"{name}: phone silhouette {shape} vs web {web_shape}"
    assert TONE_KT[web_tone] == tone, f"{name}: phone tint {tone} vs web {web_tone}"
assert set(web_by_name) == {name for name, _, _ in glyph_pairs_kt}, "one sheet, both documents"

assert "enum class BentoBadgeShape {" in badge_kt
for name in SHEET_SHAPES:
    assert f" {name.upper()}," in badge_kt or f"    {name.upper()}," in badge_kt, (
        f"the phone's shape enum is missing {name}"
    )
assert "WAVE," in badge_kt, "the scalloped brand flower is still a shape"
assert "enum class BentoGlyphState { DEFAULT, ON, DANGER, OFF }" in badge_kt
assert "palette.iconFlowerInk" in badge_kt and "palette.iconDangerInk" in badge_kt
assert "bentoGlyphState(name, state)" in badge_kt, "meaning still picks danger, a caller can override"
assert "badge.state == BentoGlyphState.DANGER -> BentoBadgeShape.SQUIRCLE" in glyphs_kt, (
    "the phone's danger rule matches the web's"
)
assert "BENTO_SHEET_GLYPHS[name]" in glyphs_kt, "the phone's badge draws the sheet's pair"
assert "art.fill.forEach { d -> drawPath(sheetPath(d), backing) }" in glyphs_kt, (
    "the phone's backing tone is drawn under the line, not over it"
)
assert "ink.alpha * 0.28f" in glyphs_kt, "the phone's backing is the sheet's 28 %"
kt_glyph = re.search(r"Modifier\.fillMaxSize\(([0-9.]+)f\)", glyphs_kt)
assert kt_glyph, "the phone draws the sheet's glyph inside the badge"
assert float(kt_glyph.group(1)) >= 0.65, (
    f"the phone's badge glyph fills {float(kt_glyph.group(1)):.0%} of the box — the web's is 70 %"
)
assert abs(float(kt_glyph.group(1)) - 24 * glyph_scale / 100) < 0.03, (
    "the phone and the web put the same-sized glyph in the badge"
)
assert "BentoBadgeFrame" not in line_icons_kt, "Classic's line icons are bare"
assert "LocalBentoMode.current" in bento_icons_kt, "the shared icon follows the UI style"
assert "BentoGlyph(glyph" in bento_icons_kt

print("OK — the sheet's sixteen silhouettes and sixty-nine two-tone pairs, "
      "one ink on six tints, vectors on both documents, Bento-only")
