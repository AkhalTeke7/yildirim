#!/usr/bin/env python3
"""Source-level guard for the full-window chart; device tests still required.

Two things are checked here that are not "does it compile":

  1. the dialog still owns the whole window (edge-to-edge, no status-bar inset,
     no dim behind it, cutout reaches the glass edge);
  2. **the rotation loop is gone.** The window used to be resized from an insets
     listener whose callback then triggered another resize, which the trader saw
     as the whole screen strobing after rotating into the full chart. The window
     is now sized exactly once per configuration, and nothing re-applies a size
     from an insets callback.
"""
from pathlib import Path
import re

root = Path(__file__).resolve().parents[2]
markets = (root / 'app/src/main/java/com/pricealert/dossier/ui/markets/MarketsScreen.kt').read_text()
full = markets.split('private fun FullscreenChartDialog(', 1)[1].split('/**\n * The "Draw alert line" page', 1)[0]

assert 'usePlatformDefaultWidth = false' in full and 'decorFitsSystemWindows = false' in full
assert 'dialogRoot?.elevation = 0f' in full
assert 'WindowInsets.displayCutout' in full and 'WindowInsets.safeDrawing' not in full, (
    'fullscreen immersive layout must pad only for the hardware displayCutout, never '
    'safeDrawing/systemBars (which drops down ~48dp while statusBars is visible and jumps up when hidden)'
)
assert 'windowAnimations = 0' in full, 'disable floating-dialog enter/exit slide animation on fullscreen chart'
assert 'SideEffect' not in full, 'do not re-apply window attributes on every recomposition'
assert 'OnWindowFocusChangeListener' in full, 'hide system bars immediately when the dialog window receives focus'
# One window setup, keyed on the configuration: a rotation tears it down instead of
# leaving an insets callback behind that writes a size from the old orientation.
assert 'val configuration = LocalConfiguration.current' in full
assert 'DisposableEffect(dialogView, configuration)' in full, (
    'the window setup is keyed on the configuration, so a rotation rebuilds it'
)
body = full.split('DisposableEffect(dialogView, configuration)', 1)[1]
assert 'window.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT)' in body
assert 'fillWindow' not in full, (
    'the resize helper is what the insets listener called; a size is written once now'
)
assert 'setOnApplyWindowInsetsListener' not in full, (
    'no insets callback: hiding bars from one re-dispatches insets, and resizing '
    'from one re-lays the window — either loop is the reported flicker'
)
assert 'postDelayed(rehide, 120L)' in full, 'the bars are hidden once, after the rotation settles'
assert 'WindowInsetsCompat.Type.systemBars()' in full and 'window.decorView.setPadding(0, 0, 0, 0)' in full
assert 'Box(frameModifier.background(palette.bg))' in full
assert 'if (alertEditorOpen)' in full and 'BackHandler' in full and 'imePadding()' in full
assert 'AlertDrawPanel(' in full and 'inOverlay = true' in full
assert 'onCreate(market.pair, target, note, channel, condition)' in full

css = (root / 'app/src/main/assets/remote/styles/dossier.css').read_text()
modal = re.search(r'\.modal-backdrop\s*\{([^}]+)\}', css).group(1)
toast = re.search(r'\.toasts\s*\{([^}]+)\}', css).group(1)
z = lambda style: int(re.search(r'z-index:\s*(\d+)', style).group(1))
assert z(toast) > z(modal) > 950
print('OK — full-window chart: one window per configuration, no resize loop, no dim, '
      'cutout and gesture bar handled (Android device test still required)')
