#!/usr/bin/env python3
"""Bento's badge set: the sheet's silhouettes, letters where a sign does not exist.

The kit used to put every icon on the same flower, and four things came out
wrong at once on a real screen:

  * the checklist's group marks were a black flower with black ink on a dark
    card, so MARKET / SETUP / RISK were three invisible smudges;
  * "Long" was drawn with the *drawing tool's* glyph — a bare diagonal with two
    handles — which says nothing about a direction and reads as "a line";
  * the S&P 500 and USD/CHF had no sign, so their mark was a slash and a plus;
  * every section looked identical, while the artifact's dossier view gives each
    of its eight cells its own backing shape.

This guard holds the answers in place: the approved sheet's silhouettes and no
invented seventh, danger always on the tilted squircle, letters instead of a
fallback glyph, the Long/Short arrows, and the checklist mark as a shadow under a
light glyph on a 26 %-black plaque the ornament can be read through.

Usage: python3 tools/tests/check-bento-badges.py
"""
from __future__ import annotations

from pathlib import Path

root = Path(__file__).resolve().parents[2]
remote = root / "app/src/main/assets/remote"
css = (remote / "styles/bento.css").read_text(encoding="utf-8")
badge_js = (remote / "js/bento/icon-badge.js").read_text(encoding="utf-8")
icons_js = (remote / "js/bento/icons.js").read_text(encoding="utf-8")
market_js = (remote / "js/bento/market-instrument.js").read_text(encoding="utf-8")
dossier_js = (remote / "js/bento/dossier.js").read_text(encoding="utf-8")
art_js = (remote / "js/bento/dossier-art.js").read_text(encoding="utf-8")
journal_js = (remote / "js/bento/views/journal.js").read_text(encoding="utf-8")
alerts_js = (remote / "js/bento/views/alerts.js").read_text(encoding="utf-8")

kotlin = root / "app/src/main/java/com/pricealert/dossier"
badge_kt = (kotlin / "ui/bento/BentoIconBadge.kt").read_text(encoding="utf-8")
glyphs_kt = (kotlin / "ui/bento/BentoGlyphs.kt").read_text(encoding="utf-8")
design_kt = (kotlin / "ui/bento/BentoDesign.kt").read_text(encoding="utf-8")
tools_kt = (kotlin / "ui/bento/BentoToolScreens.kt").read_text(encoding="utf-8")
trade_kt = (kotlin / "ui/bento/BentoTradeScreens.kt").read_text(encoding="utf-8")

# ------------------------------------------------------------ the sheet shapes
assert "export const BADGE_SHAPES = [...SHEET_SHAPES, 'wave'];" in badge_js, (
    "the silhouettes are the sheet's sixteen plus the kit's scallop, named once"
)
sheet_js = (remote / "js/bento/icon-sheet.js").read_text(encoding="utf-8")
assert "['box', 10, 10, 80, 80, 28, 14]" in sheet_js, (
    "the squircle is the sheet's 80-unit square, 28 radius, tilted 14°"
)
assert "['box', 14, 14, 72, 72, 22, 45]" in sheet_js, (
    "the diamond is the sheet's square turned 45°"
)
assert "'data-badge-shape'" in badge_js, "every badge says which silhouette it wears"
assert "resolved === 'danger'" in badge_js and "? 'squircle'" in badge_js, (
    "a danger mark is never the silhouette it marks"
)
assert "enum class BentoBadgeShape {" in badge_kt, "the phone draws the same set"
assert "badge.state == BentoGlyphState.DANGER -> BentoBadgeShape.SQUIRCLE" in glyphs_kt, (
    "and applies the same danger rule"
)
assert "fun DrawScope.drawBentoBadgeShape" in badge_kt and "drawBentoBadgeShape(shape, color, lobes)" in design_kt, (
    "the badge frame and the letter marks share one drawing"
)

# ---------------------------------------------------- each section its own mark
assert "'squircle'" in market_js, "markets wear the squircle"
assert "shape: 'cloud'" in alerts_js, "alerts wear the cloud"
assert "shape: 'diamond'" in journal_js, "journal cards wear the diamond"
assert "BentoBadgeShape.SQUIRCLE" in trade_kt, "the phone's market marks do too"
assert "BentoBadgeShape.CLOUD" in trade_kt, "the phone's alert marks do too"
assert "appendBadgeShape" in art_js and "BADGES = {" in art_js, (
    "the dossier's eight cells keep their own backings, from the shared set"
)
for kind, shape in (
    ("date", "wave"), ("time", "squircle"), ("entry", "flower"), ("stop", "squircle"),
    ("target", "wave"), ("risk", "flower"), ("strategy", "cloud"), ("tags", "diamond"),
    ("chart", "squircle"), ("notes", "wave"),
):
    assert f"{kind}: ['{shape}'" in art_js, f"the dossier's {kind} cell wears the {shape}"

# --------------------------------------------------------- the Long / Short mark
LONG_PATH = "m3 17 6-6 4 4 8-8"
SHORT_PATH = "M3 7l6 6 4-4 8 8"
assert f'"{("trendUp")}" to listOf("{LONG_PATH}", "M15 7h6v6")' in glyphs_kt, (
    "the phone's Long is the artifact's trail-plus-corner-arrow"
)
assert f'"{("trendDown")}" to listOf(' in glyphs_kt
assert f"trendUp: ['{LONG_PATH}', 'M15 7h6v6']" in icons_js, "and so is the web's"
assert "trendDown:" in icons_js
assert "? 'trendUp'" in dossier_js and "? 'trendUp'" in journal_js, (
    "both documents draw a direction with it, not with the drawing tool's diagonal"
)
# The drawing tool keeps its own glyph: a trend line is still a line.
assert "'trend'" not in dossier_js and "icon('trend', " not in (
    remote / "js/bento/views/indicators.js"
).read_text(encoding="utf-8"), "the bare diagonal is the tool, not a direction or a signal"

# ------------------------------------------------- letters instead of a fallback
assert "glyphIcon: 'plus'" not in market_js, "no market is a plus sign any more"
assert "glyphIcon: 'trend'" not in market_js, "and none is a slash"
for pattern, glyph in (
    ("XAU|GOLD", "Au"), ("SPX|SP500|US500", "SPX"), ("CHF", "Fr"), ("CAD", "C$"),
    ("AUD", "A$"), ("NZD", "NZ$"), ("EUR", "€"), ("GBP", "£"), ("^JPY|JPY$", "¥"),
):
    assert f"[/{pattern}/, '{glyph}']" in market_js, f"the web names {glyph} for {pattern}"
assert "symbol.slice(0, 3)" in market_js, "an unknown instrument shows its own letters, not a globe"
# The phone spells the S&P and the indices out; `when` arms also carry the
# compound checks (`SPX` or `US500`, `DOW` or `DJI` or `US30`).
assert 'ticker.contains("CHF") -> "Fr"' in design_kt
assert 'ticker.contains("CAD") -> "C$"' in design_kt
assert 'ticker.contains("AUD") -> "A$"' in design_kt
assert 'ticker.contains("NZD") -> "NZ$"' in design_kt
assert 'ticker.contains("SPX") || ticker.contains("US500") -> "SPX"' in design_kt
assert 'ticker.contains("NAS") || ticker.contains("NDX") -> "NAS"' in design_kt
assert 'ticker.contains("DOW") || ticker.contains("DJI") || ticker.contains("US30") -> "DJ"' in design_kt
assert 'ticker.contains("USD") -> "$"' in design_kt
assert "ticker.take(3)" in design_kt, "and falls back to the ticker's own letters"
assert "glyph.length > 2) 0.3f else 0.38f" in design_kt, (
    "three letters step down to stay inside the petals"
)

# --------------------------------------------------- the checklist group mark
assert "--i-badge-ink: var(--cg-ink)" in css, (
    "the group glyph takes the card's own ink, never black on a dark card"
)
assert "--i-badge-fill: color-mix(in srgb, #000 32%, transparent)" in css, (
    "the flower behind it is the artifact's 32 % shadow"
)
assert "flowerInk = ink," in tools_kt, "the phone agrees: light glyph, shadow flower"
assert "Color.Black.copy(alpha = 0.44f)" not in tools_kt, (
    "the invisible black ink is gone from the phone"
)
assert "--cg-row: color-mix(in srgb, #000 26%, transparent)" in css, (
    "rows sit on a 26 %-black plaque so the group's ornament reads through them"
)
assert "background: color-mix(in srgb, #000 34%, transparent)" in css, (
    "hover deepens that plaque instead of brightening the card"
)

print("OK — the sheet's silhouettes, danger on the squircle, letters over signs, "
      "a readable checklist mark, and the artifact's translucent plaque")
