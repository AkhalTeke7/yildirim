#!/usr/bin/env python3
"""Structural guard; actual DOM events/payloads live in bento-desktop-browser.cjs."""
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
W = ROOT / 'app/src/main/assets/remote/js/bento'
N = ROOT / 'app/src/main/java/com/pricealert/dossier/ui/bento'
dossier = (W / 'dossier.js').read_text()
native = (N / 'BentoDossierDetail.kt').read_text()
flows = (W / 'flows.js').read_text()
journal = (W / 'views/journal.js').read_text()
for token in ('Chart evidence', 'Execution · planned vs filled', 'Target', 'Exit · actual',
              'Trade thesis · notes', 'Copy summary', 'Delete dossier'):
    assert token in dossier and token in native, f'Dossier information missing: {token}'
for source in (dossier, native):
    assert 'sampleBentoCandles' not in source and 'sampleBars' not in source
assert 'Dispatchers.IO' in native and 'inSampleSize' in native
assert 'journalImages(trade)' in native and 'Confirm delete' in native
for token in ('tradeDetailContent', "region('detail', detailHost)", "onDesktopEnter(paint)"):
    assert token in journal
for token in ('openHistoryTrade', 'closeHistoryTrade', 'paintInspector', 'Move levels',
              'SIMULATED ONLY', "journal: 'backtest'", 'simulation.position.quantity'):
    assert token in flows, f'Replay simulation not wired: {token}'
print('OK — web/native dossier hierarchy, saved evidence, bounded image loading, inline detail and real replay simulation')
