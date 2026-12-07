#!/usr/bin/env python3
"""Guard the Bento field tile and the few explicitly styled composites.

The user's rule for the form-fields sheet (screen 10) was one sentence long:
"wherever the app takes input from the user, use this input-field style" — not
one screen fixed while the next keeps a bare box. So this guard is about
*coverage*, not about a pretty field somewhere:

  * ordinary web forms use `kit.js` — `input()`, `textarea()`, `select()`,
    `search()` and `numberTile()`; compact picker searches and journal filters
    are allowed only as named, CSS-backed composites;
  * the phone uses `BentoInput`, `BentoTextArea`, `BentoSelectField` and
    `BentoNumberTile`; the compact journal search and settings pill are the two
    named custom composites, and no other screen may hold a bare `BasicTextField`;
  * the shared tile itself is the sheet's: badge, mono label, big value, a 4 px
    focus halo in the action colour, the badge turning with it, rose errors and
    dashed disabled state.

Usage: python3 tools/tests/check-bento-fields.py
"""
from __future__ import annotations

import re
from pathlib import Path

root = Path(__file__).resolve().parents[2]
remote = root / "app/src/main/assets/remote"
css = (remote / "styles/bento.css").read_text(encoding="utf-8")
kit_js = (remote / "js/bento/kit.js").read_text(encoding="utf-8")
icons_js = (remote / "js/bento/icons.js").read_text(encoding="utf-8")
flows_js = (remote / "js/bento/flows.js").read_text(encoding="utf-8")

kotlin = root / "app/src/main/java/com/pricealert/dossier"
design_kt = (kotlin / "ui/bento/BentoDesign.kt").read_text(encoding="utf-8")
palette_kt = (kotlin / "ui/theme/BentoPalette.kt").read_text(encoding="utf-8")
glyphs_kt = (kotlin / "ui/bento/BentoGlyphs.kt").read_text(encoding="utf-8")

bento_sources = sorted((remote / "js/bento").rglob("*.js"))

# ------------------------------------------------------------------ the tile
# The form-fields sheet's own anatomy, in this document's palette tokens.
for piece in (".b-field {", ".b-field__badge", ".b-field__label", ".b-field__value",
              ".b-field__hint", ".b-field__key", ".b-field__chev"):
    assert piece in css, f"bento.css is missing the field tile's {piece}"
assert "border-radius: 28px" in css, "the tile is the sheet's soft rounded slab"
assert "min-height: 74px" in css, "the tile is a touch target, not a hairline box"
assert ".b-field:focus-within {" in css, "a focused field must be visible as a whole tile"
assert "border-color: var(--accent)" in css and "box-shadow: 0 0 0 4px var(--bento-field-ring)" in css, (
    "focus is the action colour and a 4 px halo, exactly as printed"
)
assert ".b-field:focus-within .b-icon-badge {" in css and "--i-badge-fill: var(--accent)" in css, (
    "the badge turns with the tile on focus"
)
assert ".b-field.is-error" in css and "--rose" in css, "the sheet's rose error state"
assert ".b-field.is-off" in css and "border-style: dashed" in css, "the sheet's dashed disabled state"
assert ".b-field--pick .b-select" in css and "opacity: 0" in css, (
    "a picker keeps the phone's own wheel under an invisible select"
)
assert ".b-field--search" in css and "border-radius: 999px" in css, "the sheet's search pill"
assert ".b-numtile" in css and ".b-numtile__btn" in css, "the sheet's −/+ number tile"
for token in ("--bento-field:", "--bento-field-focus:", "--bento-field-ring:",
              "--bento-field-ring-error:"):
    assert token in css, f"bento.css is missing {token}"

# The control inside a tile is chrome-free: the tile owns the border and fill.
base = re.search(r"\.b-field :is\(\.b-input, \.b-textarea, \.b-select\) \{(.*?)\}", css, re.S)
assert base, "the control inside the tile must be styled once"
assert "border: 0" in base.group(1) and "background: transparent" in base.group(1), (
    "the tile draws the box; the control inside it does not draw a second one"
)

# ------------------------------------------------------------- the web helpers
for helper in ("export function field(", "export function input(", "export function textarea(",
               "export function select(", "export function search(", "export function numberTile("):
    assert helper in kit_js, f"kit.js is missing {helper}"
assert "const classes = ['b-field'," in kit_js, "`field()` builds the tile, not a bare control"
assert "host.inputEl = control;" in kit_js, "the tile forwards the control it wraps"
assert "'value', 'type', 'files', 'checked'" in kit_js, (
    "a caller that reads or writes `.value` still reaches the control"
)
assert "fieldIcon(opts = {})" in kit_js and "FIELD_ICONS" in kit_js, (
    "a field's badge comes from the sheet's catalogue, not from a guess at the call site"
)
assert "chevron: true" in kit_js and "b-field__chev" in kit_js, "a picker wears the chevron badge"
assert "b-field--search" in kit_js, "the search helper returns the search tile"
assert "b-numtile" in kit_js and "'--tint'" in kit_js, "the number tile takes its sheet tint"
assert "icon(badge, opts.badgeSize || 34, { bare: !!opts.plainIcon })" in kit_js, (
    "every tile carries its catalog badge while preserving the plain-icon option"
)
# The journal's four levels are the sheet's number tiles, not generic inputs.
for level, tone in (("entry", "sk"), ("stop", "ro"), ("target", "mi"), ("exit", "la")):
    assert f"{level}: numberTile({{ value: draft.{level}, label:" in flows_js, (
        f"the journal's {level} level must be the sheet's number tile"
    )
    assert f"icon: '{level}', tone: '{tone}'" in flows_js, (
        f"the {level} tile wears its own badge and the {tone} tint"
    )

# Standard form fields go through the kit. A few compact controls are deliberate
# composites instead: the hidden native select behind the replay picker, searches
# inside the replay/market sheets, the journal's filter bar, and the provider
# settings dialog. Keep this allowlist narrow and require each composite's own CSS;
# a new bare control anywhere else is still a failure.
custom_controls = {
    "b-replay-instrument__native",
    "b-replay-instrument-modal__search-input",
    "b-filter-bar__search-input",
    "b-filter-bar__select",
    "b-instrument-search",
    "b-s-pill-field__input",
    "b-provider-dialog__input",
}
seen_custom_controls: set[str] = set()
raw_text = []
for path in bento_sources:
    if path.name == "kit.js":
        continue
    source = path.read_text(encoding="utf-8")
    for match in re.finditer(r"el\('(input|textarea|select)'", source):
        start = match.start()
        snippet = source[start:start + 160]
        if "type: 'file'" in snippet or "type: 'color'" in snippet or "hidden: true" in snippet:
            continue
        styled = next((name for name in custom_controls if name in snippet), None)
        if styled:
            seen_custom_controls.add(styled)
            continue
        raw_text.append(f"{path.name}: {snippet.splitlines()[0][:80]}")
assert seen_custom_controls == custom_controls, (
    f"the special controls changed without updating their styling guard: {seen_custom_controls}"
)
assert not raw_text, "a field outside the kit or documented composite would be bare:\n" + "\n".join(raw_text)

# Every allowed composite has an explicit visual treatment. The replay native
# select is clipped and non-interactive; all user-facing searches/filters retain
# their sheet or toolbar wrapper, and settings inputs keep their own labeled UI.
for selector in (".b-replay-instrument__native {", ".b-replay-instrument-modal__search {",
                 ".b-replay-instrument-modal__search-input {", ".b-filter-bar__search {",
                 ".b-filter-bar__select {", ".b-instrument-search__wrap {",
                 ".b-instrument-search {", ".b-s-pill-field__input {",
                 ".b-provider-dialog__input {"):
    assert selector in css, f"a custom field needs its component style: {selector}"
replay_select_style = css.split(".b-replay-instrument__native {", 1)[1].split("}", 1)[0]
assert "clip: rect" in replay_select_style and "pointer-events: none" in replay_select_style

# ----------------------------------------------------------------- the phone
for composable in ("fun BentoInput(", "fun BentoTextArea(", "fun BentoSelectField(",
                   "fun BentoNumberTile(", "fun BentoSearchField("):
    assert composable in design_kt, f"BentoDesign.kt is missing {composable}"
assert 'fun bentoFieldIcon(label: String, placeholder: String = ""): String' in design_kt, (
    "the phone reads the same field catalogue as the web"
)
assert design_kt.count("b.fieldFocus") >= 3, "every field state uses the palette's focused tile"
assert ".background(if (focused) b.fieldFocus else if (enabled) b.field else b.surface)" in design_kt, (
    "disabled fields fall back to the flat surface"
)
assert "flower = if (focused) b.accent else null" in design_kt or "focused -> b.accent" in design_kt, (
    "the phone's badge turns with the tile on focus"
)
assert "error -> b.rose" in design_kt, "the phone's rose error state"
assert "maxLength > 0" in design_kt and "\"${value.length} / $maxLength\"" in design_kt, (
    "the notes tile counts what the user typed, as the sheet prints it"
)
assert "onStep(-step)" in design_kt and "onStep(step)" in design_kt, "the number tile's −/+ pair"
assert "bentoFieldIcon(label)" in design_kt, "a picker's badge comes from the catalogue too"

# The palette carries the same two washes the stylesheet's color-mix produces.
assert "val field: Color get() = ink.copy(alpha = 0.04f).compositeOver(surface2)" in palette_kt, (
    "the phone's `field` is the web's `--bento-field`"
)
assert "val fieldFocus: Color get() = ink.copy(alpha = 0.08f).compositeOver(surface2)" in palette_kt, (
    "the phone's `fieldFocus` is the web's `--bento-field-focus`"
)

# Ordinary forms go through the shared composables. Two compact, purpose-built
# controls remain: the search inside the journal filter bar and the dark settings
# pill used by provider/bot configuration. They are complete styled composites,
# not bare BasicTextFields; no other Bento screen may bypass the field kit.
offenders = []
for path in sorted((kotlin / "ui/bento").glob("*.kt")):
    if path.name == "BentoDesign.kt":
        continue
    if "BasicTextField" in path.read_text(encoding="utf-8") and path.name not in {
        "BentoJournalFilterBar.kt", "BentoSystemScreens.kt",
    }:
        offenders.append(path.name)
assert not offenders, f"a bare text field outside the tile or documented composite: {offenders}"
filter_bar = (kotlin / "ui/bento/BentoJournalFilterBar.kt").read_text(encoding="utf-8")
assert 'BasicTextField(filters.search' in filter_bar and 'background(b.surface2)' in filter_bar
assert 'contentDescription = "Search trades"' in filter_bar
settings_screens = (kotlin / "ui/bento/BentoSystemScreens.kt").read_text(encoding="utf-8")
assert 'private fun BentoSettingsDarkPillInput(' in settings_screens
assert 'BasicTextField(' in settings_screens and '.clip(RoundedCornerShape(999.dp))' in settings_screens
assert '.background(Color(0xA60B0A10))' in settings_screens

# A badge catalogue that names a glyph neither the sheet nor the line paths
# draw is a silent fallback in the corner of a field — check both registries.
sheet_js = (remote / "js/bento/icon-sheet.js").read_text(encoding="utf-8")
sheet_names = set(re.findall(r"\n  ([a-z][a-z0-9]*): \{", sheet_js.split("export const SHEET = {", 1)[1]))
assert len(sheet_names) >= 60, f"the sheet names did not parse: {sorted(sheet_names)[:5]}"

field_icons_block = kit_js.split("const FIELD_ICONS = [", 1)[1].split("];", 1)[0]
targets = re.findall(r", '([a-z][A-Za-z0-9]*)'\]", field_icons_block)
assert len(targets) >= 20, f"the catalogue did not parse: {targets[:5]}"
# Field badges resolve against both Bento's decorative sheet and its line-glyph
# paths. Some meanings (for example candles and RSI activity) are paths only.
path_block = icons_js.split("const PATHS = {", 1)[1].split("\n};", 1)[0]
path_names = set(re.findall(r"^\s{2}([a-z][A-Za-z0-9]*): \[", path_block, re.M))
web_glyph_names = sheet_names | path_names
bad = sorted(set(targets) - web_glyph_names)
assert not bad, f"FIELD_ICONS names glyphs absent from both the sheet and line paths: {bad}"

sheet_kt = (kotlin / "ui/bento/BentoIconSheet.kt").read_text(encoding="utf-8")
kt_names = set(re.findall(r'\n\s+"([a-z][A-Za-z0-9]*)" to BentoSheetGlyph', sheet_kt))
assert len(kt_names) >= 60, f"the phone's sheet names did not parse: {len(kt_names)}"
kt_path_block = glyphs_kt.split("val PATHS: Map<String, List<String>> = mapOf(", 1)[1].split("\n    )", 1)[0]
kt_path_names = set(re.findall(r'^\s+"([a-z][A-Za-z0-9]*)" to listOf\(', kt_path_block, re.M))
kt_glyph_names = kt_names | kt_path_names
kt_block = design_kt.split("internal fun bentoFieldIcon", 1)[1].split("\n}\n", 1)[0]
kt_targets = re.findall(r'-> "([a-z][A-Za-z0-9]*)"', kt_block)
assert len(kt_targets) >= 20, f"the phone's catalogue did not parse: {kt_targets[:5]}"
bad_kt = sorted(set(kt_targets) - kt_glyph_names)
assert not bad_kt, f"bentoFieldIcon names glyphs absent from both the sheet and line paths: {bad_kt}"

# Nothing may have been left behind as a "temporary" input style.
for legacy in (".b-input, .b-textarea, .b-select {"):
    assert legacy in css, "the control names stay, so old selectors still resolve"
assert ".b-search .b-input" in css, "the legacy search rule still resolves instead of dangling"

print("OK — shared field tiles for forms, styled search/filter/settings composites, "
      "and matching focus, error and disabled states on the web and phone")
