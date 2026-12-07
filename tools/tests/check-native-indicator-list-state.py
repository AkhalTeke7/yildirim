#!/usr/bin/env python3
"""Check the per-pane list preference is read and written independently of feed."""
from pathlib import Path
screen = (Path(__file__).resolve().parents[2] / 'app/src/main/java/com/pricealert/dossier/ui/markets/MarketsScreen.kt').read_text()
part = screen.split('private fun rememberPaneIndicators(', 1)[1].split('/** Pane 0', 1)[0]
assert 'getSharedPreferences("chart_indicator_list", Context.MODE_PRIVATE)' in part
assert 'val listKey = "pane_$index"' in part
assert 'listPreferences.getBoolean(listKey, false)' in part
assert 'listPreferences.edit().putBoolean(listKey, expanded).apply()' in part
assert part.count('remember(listPreferences, index)') == 1
assert 'rememberPaneIndicators(index, rememberReplaySnapshot(snapshot, replayState, primary = index == 0))' in screen
print('OK — native indicator list uses a persisted per-pane preference')
