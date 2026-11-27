#!/usr/bin/env python3
"""Guard the native fullscreen window lifecycle; device insets still need on-device testing."""
from pathlib import Path

source = (Path(__file__).resolve().parents[2] / 'app/src/main/java/com/pricealert/dossier/ui/markets/MarketsScreen.kt').read_text()
chart = source[source.index('private fun FullscreenChartDialog('):source.index('/**\n * The "Draw alert line" page')]
configure = chart[chart.index('fun configureFullscreenWindow()'):chart.index('remember(dialogView, configuration)')]
assert 'usePlatformDefaultWidth = false' in chart
assert 'decorFitsSystemWindows = false' in chart
assert 'WindowCompat.setDecorFitsSystemWindows(window, false)' in configure
assert 'FLAG_DIM_BEHIND or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS' in configure
flags = configure[configure.index('window.addFlags('):configure.index('window.statusBarColor')]
assert 'FLAG_LAYOUT_NO_LIMITS' not in flags
assert 'LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS' in configure
assert 'LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES' in configure
assert 'width = WindowManager.LayoutParams.MATCH_PARENT' in configure
assert 'height = WindowManager.LayoutParams.MATCH_PARENT' in configure
assert 'if (hasFocus) fillDisplayAndHideBars()' in chart
assert 'decorView?.post(rehide)' in chart
assert 'decorView.removeCallbacks(rehide)' in chart
assert 'window?.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT)' in chart
assert 'Modifier.fillMaxSize()' in chart and 'cutoutInsets.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top)' in chart
assert 'cutoutInsets.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)' in chart
assert 'WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE' in chart
print('OK — fullscreen sizing is reasserted after attachment and focus, without NO_LIMITS')
