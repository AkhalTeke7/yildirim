#!/usr/bin/env python3
"""Guards that every instrument picker can be searched, not just scrolled.

The merged catalog put ~100 markets behind three controls — the Bento sheet,
the classic `<select>` and the phone's `ChartMarketSelect` — and a hundred rows
of scrolling is not a way to find `EUR / SEK`. Each picker therefore carries its
own search field with one shared rule: the display name, the full symbol and the
family are one lowercase haystack, matched as a substring — so `xauusd` finds
`OANDA:XAUUSD` without typing its prefix (a prefix is part of the symbol, so it
is searchable for free and never hides the code behind it), `sek` finds every
SEK cross, and `crypto` finds the crypto family. It is the rule the replay
picker's search has always used. This guard pins the shape on all three
surfaces:

  * bento sheet    — search inside the sheet, families with no match hidden,
                     a words-not-blank empty state
  * classic select — search inside the instrument control, the open instrument
                     never dropped by a filter, a disabled "no match" row
  * phone menu     — search inside the dropdown, filtered rows, empty note

The behaviour half — what each query actually leaves on screen, in both web
skins — runs in `check-instrument-families.py` (jsdom, real view + real sheet).

Run: python3 tools/tests/check-instrument-search.py
"""
from __future__ import annotations

import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
WEB = ROOT / "app/src/main/assets/remote"
KOTLIN = ROOT / "app/src/main/java/com/pricealert/dossier"

bento_picker = (WEB / "js/bento/market-instrument.js").read_text(encoding="utf-8")
bento_css = (WEB / "styles/bento.css").read_text(encoding="utf-8")
markets_view = (WEB / "js/views/markets.js").read_text(encoding="utf-8")
classic_css = (WEB / "styles/dossier.css").read_text(encoding="utf-8")
chart_modes = (KOTLIN / "ui/markets/ChartModes.kt").read_text(encoding="utf-8")

problems: list[str] = []


def check(needle: str, source: str, label: str) -> None:
    if needle not in source:
        problems.append(f"{label}: missing {needle!r}")


# --- Bento sheet: the field lives inside the sheet ---------------------------
check("'aria-label': 'Search instruments'", bento_picker, "bento sheet search field")
check("class: 'b-instrument-search'", bento_picker, "bento sheet search field class")
check("el('div', { class: 'b-instrument-search__wrap' }, icon('search', 18), search)", bento_picker,
      "the sheet mounts the field with its glyph")
check("`${pair.pair || ''} ${pair.symbol || ''} ${pair.kind || ''}`.toLowerCase().includes(q)",
      bento_picker, "name, symbol and family are one haystack")
check("function matchesQuery(pair, q) {", bento_picker, "one matching rule")
check("const shown = state.pairs.filter((pair) => matchesQuery(pair, q));", bento_picker,
      "the rows come from the filtered set")
check("class: 'b-instrument-empty'", bento_picker, "a dead end is said in words")
check("'No matching instruments.'", bento_picker, "…with the replay picker's own sentence")
check("search.focus({ preventScroll: true });", bento_picker, "opening the sheet puts the cursor in the field")
# Line-anchored: a media-query or state override that merely mentions the class
# must not stand in for the rule that draws the field.
for needle in ("\n.b-instrument-search__wrap {", "\n.b-instrument-search {", "\n.b-instrument-empty {"):
    check(needle, bento_css, "bento css")

# --- classic: the field lives inside the instrument control ------------------
check("const instrumentSearchInput = el('input', { type: 'search', class: 'chart-instrument__search',",
      markets_view, "classic search field")
check("el('div', { class: 'chart-instrument__control' }, instrumentPicker)", markets_view, "the control mounts the picker")
check("instrumentSearchInput, instrumentOptions), instrumentSelect)", markets_view, "the picker carries the search and selection")
check("`${pair.pair || ''} ${pair.symbol || ''} ${pair.kind || ''}`.toLowerCase().includes(query)",
      markets_view, "name, symbol and family are one haystack")
check("onChange: (e) => { clearInstrumentQuery(); openChart({ symbol: e.target.value }); }", markets_view,
      "picking a market ends the search")
check("const matched = pairs.filter(matches);", markets_view, "the options come from the filtered set")
check("const active = pairs.find((pair) => pair.symbol === current.symbol);", markets_view,
      "the open instrument is found before filtering drops it")
check("? [active, ...matched] : matched;", markets_view, "…and pinned so a filter never blanks the control")
check("el('option', { text: 'No matching instrument', disabled: true })", markets_view,
      "a dead end row exists")
for needle in ("\n.chart-instrument__search {", "\n.chart-instrument__search::placeholder",
               "\n.chart-card:not(.chart-card--full) .chart-instrument__search {"):
    check(needle, classic_css, "classic css")
check(".chart-instrument__control { position: relative; display: flex;", classic_css,
      "the field and the select share one row")
check("  .chart-instrument__control { flex-direction: column;", classic_css,
      "a narrow card stacks them instead of squeezing")

# --- phone: the field lives inside the market menu ----------------------------
check("var query by remember { mutableStateOf(\"\") }", chart_modes, "phone menu keeps its query")
check("DossierTextField(", chart_modes, "phone menu carries a real text field")
check("placeholder = \"Gold, XAUUSD, SEK…\"", chart_modes, "…with the same examples as the web")
check("meta.kind.name.lowercase().contains(wanted)", chart_modes,
      "name, symbol and family are one haystack")
check("val shown = TRACKED_PAIRS.filter { meta ->", chart_modes, "the rows come from the filtered set")
check("\"No matching instrument\",", chart_modes, "a dead end is said in words")
check("onDismissRequest = { open = false; query = \"\" }", chart_modes, "closing the menu clears the query")

picker = chart_modes.split("internal fun ChartMarketSelect(", 1)[1].split("internal val BAR_CHOICES_LIST", 1)[0]
menu = picker.split("DropdownMenu(", 1)[1]
check("modifier = Modifier.heightIn(max = 400.dp)", menu, "bounded market popup")
if ".verticalScroll(" in menu or "LazyColumn(" in menu:
    problems.append("Market menu must have one vertical scroll owner (DropdownMenu itself)")

if problems:
    for line in problems:
        print(f"  {line}")
    print(f"{len(problems)} problem(s)")
    sys.exit(1)

print("OK — every instrument picker (Bento sheet, classic select, phone menu) carries a search over name, symbol and family")
