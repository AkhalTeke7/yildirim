#!/usr/bin/env python3
"""Source-level guard only; real Android dialog sizing/IME requires device tests."""
from pathlib import Path

root = Path(__file__).resolve().parents[2]
markets = (root / 'app/src/main/java/com/pricealert/dossier/ui/markets/MarketsScreen.kt').read_text(encoding="utf-8")
full = markets.split('private fun FullscreenChartDialog(', 1)[1].split('private fun DrawingRail(', 1)[0]
assert 'usePlatformDefaultWidth = false' in full and 'decorFitsSystemWindows = false' in full
assert 'dialogRoot?.elevation = 0f' in full
assert 'WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT' in full
assert 'window.decorView.post(fillWindow)' in full and 'removeCallbacks(fillWindow)' in full
assert 'WindowInsetsCompat.Type.systemBars()' in full and 'window.decorView.setPadding(0, 0, 0, 0)' in full
assert 'Box(frameModifier.background(palette.bg))' in full
assert 'if (alertEditorOpen)' in full and 'BackHandler' in full and 'imePadding()' in full
assert 'AlertDrawPanel(' in full and 'inOverlay = true' in full
assert 'onCreate(market.pair, target, note, channel, condition)' in full
css = (root / 'app/src/main/assets/remote/styles/dossier.css').read_text(encoding="utf-8")
import re
modal = re.search(r'\.modal-backdrop\s*\{([^}]+)\}', css).group(1)
toast = re.search(r'\.toasts\s*\{([^}]+)\}', css).group(1)
z = lambda style: int(re.search(r'z-index:\s*(\d+)', style).group(1))
assert z(toast) > z(modal) > 950
print('OK — fullscreen window and alert overlay source guards (Android device test still required)')
