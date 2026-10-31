#!/usr/bin/env python3
"""Native-led field contract source guards; not a runtime Android/API test."""
from pathlib import Path
root = Path(__file__).resolve().parents[2]
main = root / 'app/src/main'
native = (main / 'java/com/pricealert/dossier/ui/journal/JournalScreen.kt').read_text().split('private fun JournalTradeForm(', 1)[1].split('private fun emptyTrade()', 1)[0]
web = (main / 'assets/remote/js/views/journal.js').read_text().split('  function openEditor(trade)', 1)[1].split('// -------------------------------------------------------------- strategies', 1)[0]
routes = (main / 'java/com/pricealert/dossier/remote/FeatureRoutes.kt').read_text()
for label in ['Pair', 'Date', 'Quick add strategy', 'PnL (USD)', 'Tags', 'Notes']:
    assert f'"{label}"' in native, label
    assert f"label: '{label}'" in web, label
for label in ['01 — 1MIN CHART', '02 — 15MIN CHART', '03 — 1H CHART']:
    assert label in native and label in web
assert 'initial?.let(::journalOutcome) ?: "WIN"' in native
assert "result: trade?.outcome || trade?.result || 'WIN'" in web
assert 'selectedStrategies.isEmpty()' in native and '!selected.size' in web
assert 'notes.isBlank() && images.none' in native and '!draft.note.trim() && !slots.some' in web
assert 'val savedImages = finalImages + overflowImages' in native
assert '...slots.filter(Boolean), ...overflow' in web
for key in ['entry', 'exit', 'timeframe', 'risk', 'entryReason', 'exitReason', 'emotion', 'mistake']:
    assert f"label: '{key}'" not in web
    assert f'{key} = field("{key}", initial?.{key} ?: "",' in routes, key
assert 'if (rawSrc.startsWith("data:image/"))' in routes
assert 'app.journal.storeImageDataUrl(rawSrc)' in routes
assert 'rawSrc.length <= Limits.IMAGE' in routes
print('OK — native-led editor field/default/validation/slot contract and legacy-field API preservation guards')
