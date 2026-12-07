#!/usr/bin/env python3
"""Source-level guards for the Bento visual polish, not an Android build.

Run alongside bento-visual-polish-browser.cjs; Kotlin and web glyph paths must
stay in sync, and the native screen wiring must not fall back to generic marks.
"""
from pathlib import Path
import re

root = Path(__file__).resolve().parents[2]
web = root / "app/src/main/assets/remote/js/bento"
native = root / "app/src/main/java/com/pricealert/dossier/ui/bento"
read = lambda path: path.read_text(encoding="utf-8")
sheet_js = read(web / "icon-sheet.js")
sheet_kt = read(native / "BentoIconSheet.kt")
icons_js = read(web / "icons.js")
glyphs_kt = read(native / "BentoGlyphs.kt")
design = read(native / "BentoDesign.kt")
system = read(native / "BentoSystemScreens.kt")
workspaces = read(native / "BentoWorkspaces.kt")
trade = read(native / "BentoTradeScreens.kt")
journal = read(native / "BentoJournalScreen.kt")
tools = read(native / "BentoToolScreens.kt")


def sheet_paths(name):
    web_block = sheet_js.split(f"  {name}: {{\n", 1)[1].split("\n  },", 1)[0]
    native_block = sheet_kt.split(f'    "{name}" to BentoSheetGlyph(\n', 1)[1].split("\n    ),", 1)[0]
    web_strokes = re.search(r"stroke: \[(.*?)\]", web_block).group(1)
    native_strokes = re.search(r"stroke = listOf\((.*?)\)", native_block).group(1)
    web_widths = re.search(r"widths: \[(.*?)\]", web_block).group(1)
    native_widths = re.search(r"widths = listOf\((.*?)\)", native_block).group(1)
    assert re.findall(r"'([^']+)'", web_strokes) == re.findall(r'"([^"]+)"', native_strokes), name
    assert [float(x) for x in web_widths.split(",")] == [float(x.strip().rstrip("f")) for x in native_widths.split(",")], name
    return re.findall(r"'([^']+)'", web_strokes)


# These outlines need a full-strength stroke, not just a translucent fill.
for glyph, count in (("desktop", 3), ("ring", 3), ("send", 3), ("bell", 4), ("globe", 2), ("tag", 1)):
    assert len(sheet_paths(glyph)) >= count, f"{glyph} should have a readable outline and details"
web_phone = re.search(r"^  phone: \[(.*?)\],$", icons_js, re.M).group(1)
native_phone = re.search(r'^\s+"phone" to listOf\((.*?)\),$', glyphs_kt, re.M).group(1)
assert re.findall(r"'([^']+)'", web_phone) == re.findall(r'"([^"]+)"', native_phone)

# The handset uses the same distinct silhouettes and composites the artwork as
# a whole, so the flower's overlapping petals do not become dark bubbles.
for shape in ("CIRCLE", "FLOWER", "CLOUD"):
    assert f"BentoBadgeShape.{shape}" in design
assert "BentoCardPatternField.deal(art.length)" in design
assert "Modifier.matchParentSize().alpha(motifs.first().opacity)" in design
assert "drawBentoBadgeShape(motif.shape, fg)" in design
assert '"Local name", icon = "globe"' in system
assert 'placeholder = "yildirim", icon = "globe"' in workspaces
assert 'BentoSettingsPane("remote", "Desktop mode", "Connection", BentoTone.INK, "desktop"' in system
assert "leadingIconBare = true" in system and "decorated = !leadingIconBare" in design
for label, icon in (("Pair", "markets"), ("Outcome", "tick"), ("Strategy", "tag")):
    assert f'BentoFilterLabel("{label}", "{icon}")' in journal
    assert f'BentoFilterLabel("{label}", "{icon}")' in tools
assert 'BentoFilterLabel("Journal", "journal")' in journal
news_filters = tools.split("// 17_P6 2 Filter Pills side-by-side", 1)[1].split("// 17_P6 Plum error card", 1)[0]
assert 'BentoGlyph("bell", size = 14.dp)' in news_filters
assert 'BentoGlyph("globe", size = 14.dp)' in news_filters
print("OK — Bento visual polish: native/web glyph outlines, card motifs, hostname, feedback and filter wiring")
