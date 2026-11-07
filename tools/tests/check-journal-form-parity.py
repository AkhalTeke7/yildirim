#!/usr/bin/env python3
"""Native-led field contract source guards; not a runtime Android/API test."""
import re
from pathlib import Path
root = Path(__file__).resolve().parents[2]
main = root / 'app/src/main'
native = (main / 'java/com/pricealert/dossier/ui/journal/JournalScreen.kt').read_text().split('private fun JournalTradeForm(', 1)[1].split('private fun emptyTrade()', 1)[0]
web = (main / 'assets/remote/js/views/journal.js').read_text().split('  function openEditor(trade)', 1)[1].split('// -------------------------------------------------------------- strategies', 1)[0]
routes = (main / 'java/com/pricealert/dossier/remote/FeatureRoutes.kt').read_text()
# PnL is no longer "(USD)": the entry can also carry the plan's R:R as a percent.
for label in ['Pair', 'Date', 'Quick add strategy', 'PnL', 'Tags', 'Notes',
              'Entry', 'Stop', 'Target', 'Exit', 'Risk']:
    assert f'"{label}"' in native, label
    assert f"label: '{label}'" in web, label
for label in ['01 — 1MIN CHART', '02 — 15MIN CHART', '03 — 1H CHART']:
    assert label in native and label in web
# A new entry is undecided on both surfaces. This used to assert "WIN", which is
# how every hand-typed trade got filed as a profit; the parity contract is that
# the two agree, and the correct shared value is OPEN.
assert 'initial?.let(::journalOutcome) ?: "OPEN"' in native
assert "result: trade?.outcome || trade?.result || 'OPEN'" in web
assert 'selectedStrategies.isEmpty()' in native and '!selected.size' in web
assert 'notes.isBlank() && images.none' in native and '!draft.note.trim() && !slots.some' in web
assert 'val savedImages = finalImages + overflowImages' in native
assert '...slots.filter(Boolean), ...overflow' in web
# Fields the Add-Trade form does not collect must not appear in the view either.
# `entry`/`stop`/`exit`/`risk` are collected now, so they are asserted present above.
for key in ['timeframe', 'entryReason', 'exitReason', 'emotion', 'mistake']:
    assert f"label: '{key}'" not in web
    assert f'{key} = field("{key}", initial?.{key} ?: "",' in routes, key
LEVELS = {'entry': 'Entry', 'stop': 'Stop', 'exit': 'Exit', 'risk': 'Risk'}
for key, label in LEVELS.items():
    # Route persists it…
    assert f'{key} = field("{key}", initial?.{key} ?: "",' in routes, key
    # …the phone form collects it under that label…
    assert f'"{label}"' in native, key
    # …and the browser form offers the same label.
    assert f"label: '{label}'" in web, key
assert 'if (rawSrc.startsWith("data:image/"))' in routes
assert 'app.journal.storeImageDataUrl(rawSrc)' in routes
assert 'rawSrc.length <= Limits.IMAGE' in routes
# --------------------------------------------------------------- dossier numbers
# The number a dossier prints is its place in the journal, newest date first — never the
# database row. A row id keeps counting after a delete, so a journal that had one trade
# removed started its next trade at #02 on the phone and in the browser.
sheet = (main / 'java/com/pricealert/dossier/ui/journal/JournalScreen.kt').read_text()
models = (main / 'java/com/pricealert/dossier/ui/journal/JournalModels.kt').read_text()
journal_js = (main / 'assets/remote/js/views/journal.js').read_text()
assert 'fun journalRanks(trades: List<TradeEntity>): Map<Long, Int>' in models, (
    'the app must derive dossier numbers from the journal order'
)
assert 'compareByDescending<TradeEntity> { journalTradeDate(it) }' in models, (
    'newest journal date first, the same order the list shows'
)
assert 'fun journalRankLabel(rank: Int?): String' in models and 'padStart(2, \'0\')' in models, (
    'numbers print as #01, never as #1'
)
assert 'val ranks = remember(trades) { journalRanks(trades) }' in sheet, (
    'the list numbers from the whole journal, so a filter cannot renumber it'
)
assert sheet.count('rank = ranks[trade.id]') >= 2, (
    'both the journal list and the analysis list pass the dossier number in'
)
assert 'journalRankLabel(rank)' in sheet, 'the card prints the journal number'
assert 'externalId.takeLast(5)' not in sheet, (
    'the card prints the journal number, not five characters of a UUID'
)
assert 'function dossierNumbers()' in journal_js and 'function orderedTrades()' in journal_js, (
    'the web derives the same numbers from the same order'
)
assert 'const effectiveDate = (trade) => trade.journalDate || fmt.date(trade.createdAt)' in journal_js and (
    'String(effectiveDate(b)).localeCompare(String(effectiveDate(a)))' in journal_js
), (
    'the web list sorts the way the phone list does'
)
assert 'padStart(2, \'0\')' in journal_js, 'the web prints #01 too'
assert '`#${trade.id}`' not in journal_js, 'the web does not print the row id as the number'

# ------------------------------------------------------------ one dossier, one row
# The journal reads as one line per trade, with the charts side by side and big enough to
# recognise without opening the dossier. Styles are the page's own; only the layout moved.
css = (main / 'assets/remote/styles/dossier.css').read_text()
assert '.journal-trades { display: grid; grid-template-columns: minmax(0, 1fr); gap: 14px; }' in css, (
    'the journal is one row per dossier, not a grid of cards'
)
assert ".journal-trade__line { display: flex; align-items: center;" in css, (
    'the number, pair and facts share one header row'
)
assert '.journal-trade .journal-charts { display: grid; grid-template-columns: repeat(auto-fit, minmax(200px, 1fr));' in css, (
    'the charts share the row instead of wrapping under each other'
)
assert '.journal-trade .journal-thumb { width: 100%; height: auto; aspect-ratio: 16 / 9;' in css, (
    'a chart is a wide preview, not a 140x95 thumbnail'
)
assert '.journal-trade .journal-thumb img { object-fit: contain; }' in css, (
    'the list shows the whole chart, never a crop of it'
)
assert "el('figure', { class: 'journal-chart' }" in journal_js, 'each chart is a figure'
assert "el('figcaption', { class: 'journal-chart__label' }" in journal_js, (
    'and it names its slot, like the phone card does'
)

print('OK — native-led editor field/default/validation/slot contract, journal-order dossier '
      'numbers on both surfaces, and the one-row dossier layout with whole charts')

# ------------------------------------------------------- no orphaned detail fields
# A field the Add-Trade form never collects cannot be shown in the detail view: it
# would print "—" forever. Emotion, Entry reason, Exit reason and Mistake did
# exactly that until they were removed. This reads the detail block and the editor
# block and requires the first to be a subset of what the second offers.
detail_block = journal_js.split("class: 'trade-detail'", 1)[1].split('images.length', 1)[0]
editor_block = journal_js.split('function openEditor', 1)[1].split(
    '// -------------------------------------------------------------- strategies', 1)[0]
shown = set(re.findall(r"kvCell\('([^']+)'", detail_block))
offered = set(re.findall(r"label: '([^']+)'", editor_block))
# Fields that are not editable by nature, plus the two that ride along with the form.
inherent = {'Date', 'Timeframe', 'Result', 'Strategies', 'Tags', 'Note', 'P/L', 'Stop'}
orphans = {field for field in shown if field not in offered and field not in inherent}
assert not orphans, f'detail shows fields the form never collects: {sorted(orphans)}'
