#!/usr/bin/env python3
"""Source guard for the active native/web dossiers and real replay wiring.

The browser test exercises DOM events and payloads. This is not an Android build
or a visual/contrast test of the Compose screen.
"""
from pathlib import Path
import re

ROOT = Path(__file__).resolve().parents[2]
W = ROOT / 'app/src/main/assets/remote/js/bento'
K = ROOT / 'app/src/main/java/com/pricealert/dossier/ui'
dossier = (W / 'dossier.js').read_text()
art = (W / 'dossier-art.js').read_text()
native = (K / 'journal/JournalBentoPresentation.kt').read_text()
trade = (K / 'bento/BentoTradeScreens.kt').read_text()
journal_screen = (K / 'bento/BentoJournalScreen.kt').read_text()
flows = (W / 'flows.js').read_text()
journal = (W / 'views/journal.js').read_text()

for token in ('Chart evidence', 'Execution · planned vs filled', 'Exit · actual',
              'Trade thesis · notes', 'Copy summary', 'Delete'):
    assert token in dossier, f'Web dossier information missing: {token}'
for token in ('JournalBentoDossier(', 'JournalDetailTile(', 'EXIT · ACTUAL',
              'JournalChartImage(', 'Copy summary', 'onShare', 'onEdit', 'onDelete'):
    assert token in native, f'Native dossier information missing: {token}'
for source in (dossier, native):
    assert 'sampleBentoCandles' not in source and 'sampleBars' not in source
assert 'Dispatchers.IO' in native and 'loadCachedJournalImage' in native
assert 'journalImageSlots(trade)' in native and 'ImageLightbox(' in journal_screen
assert 'pendingDeleteTrade = trade' in journal_screen and 'DossierConfirmDialog(' in journal_screen

# All ten different symbols are shared with the active native presentation.
for glyph in ('Date', 'Time', 'Entry', 'Stop', 'Target', 'Risk', 'Strategy', 'Tag', 'Chart', 'Note'):
    assert f'dossier{glyph}' in native and f'dossier{glyph}' in art, glyph
for number, name in enumerate(('DATE', 'TIMEFRAME', 'ENTRY', 'STOP', 'TARGET', 'RISK', 'STRATEGIES', 'TAGS'), 1):
    assert re.search(rf'JournalDetailTile\("{name}",\s*{number}\b', native), name
for token in ('JournalBadgeShape.SCALLOP', 'JournalBadgeShape.SQUIRCLE', 'JournalBadgeShape.FLOWER',
              'JournalBadgeShape.CLOUD', 'JournalBadgeShape.ROSETTE', 'JournalArt.GAUGE',
              'JournalArt.STRATEGY', 'JournalArt.TAGS'):
    assert token in native, token
for field in ('entryReason', 'exitReason', 'emotion', 'mistake'):
    assert f'trade.{field}' in dossier and f'trade.{field}' in native, field
assert 'slots.size' in native and 'overflow' in dossier
assert 'openTradeDetailSheet(ctx, trade' in journal
assert 'b-journal-inspector' not in journal and 'paintDetail' not in journal
assert 'stack: true' in flows and 'await refresh?.()' in flows
for token in ('openHistoryTrade', 'closeHistoryTrade', 'paintInspector', 'Move levels',
              'SIMULATED ONLY', "journal: 'backtest'", 'simulation.position.quantity'):
    assert token in flows, f'Replay simulation not wired: {token}'
print('OK — numbered native/web dossier marks, saved evidence, overlay callbacks and real replay simulation')
