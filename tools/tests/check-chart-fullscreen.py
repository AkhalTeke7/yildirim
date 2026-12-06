#!/usr/bin/env python3
"""Source-level guard for the full-window chart; device tests still required.

Checks the content and web stacking; check-native-fullscreen-frame covers the Activity host.
"""
from pathlib import Path
import re

root = Path(__file__).resolve().parents[2]
markets = (root / 'app/src/main/java/com/pricealert/dossier/ui/markets/MarketsScreen.kt').read_text()
full = markets.split('private fun FullscreenChartDialog(', 1)[1].split('/**\n * The "Draw alert line" page', 1)[0]

assert 'FullscreenChartLayer {' in full and 'DialogProperties' not in full
assert 'WindowInsets.displayCutout' in full and 'WindowInsets.safeDrawing' not in full
assert 'setOnApplyWindowInsetsListener' not in full, 'no recursive inset resizes'
assert 'Box(frameModifier.background(if (b != null) b.page else palette.bg))' in full
assert 'if (alertEditorOpen)' in full and 'BackHandler' in full and 'imePadding()' in full
assert 'AlertDrawPanel(' in full and 'inOverlay = true' in full
assert 'onCreate(market.pair, target, note, channel, condition)' in full

css = (root / 'app/src/main/assets/remote/styles/dossier.css').read_text()
modal = re.search(r'\.modal-backdrop\s*\{([^}]+)\}', css).group(1)
toast = re.search(r'\.toasts\s*\{([^}]+)\}', css).group(1)
z = lambda style: int(re.search(r'z-index:\s*(\d+)', style).group(1))
assert z(toast) > z(modal) > 950
print('OK — Activity-root chart: no floating window or resize loop, '
      'cutout and gesture bar handled (Android device test still required)')
