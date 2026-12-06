#!/usr/bin/env python3
"""Guard Activity-root hosting; actual notch dimensions still need a device."""
from pathlib import Path
root = Path(__file__).resolve().parents[2] / 'app/src/main/java/com/pricealert/dossier'
source = (root / 'ui/markets/MarketsScreen.kt').read_text()
activity = (root / 'MainActivity.kt').read_text()
host = (root / 'ui/markets/FullscreenChartHost.kt').read_text()
chart = source.split('private fun FullscreenChartDialog(', 1)[1].split('/**\n * The "Draw alert line" page', 1)[0]
assert 'FullscreenChartHost { AppScaffold(appViewModel) }' in activity
assert 'LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS' in activity and 'enableEdgeToEdge()' in activity
assert 'FullscreenChartLayer {' in chart and 'DialogProperties' not in chart
assert 'Box(Modifier.fillMaxSize()' in host and '.drawWithContent { }' in host
assert 'if (layer.entry.value === entry) layer.entry.value = null' in host
assert 'BackHandler(onBack = onClose)' in chart and 'if (fullscreen) ImmersiveSystemBars()' in source
assert 'controller.hide(bars)' in source and 'controller.show(bars)' in source
assert 'cutoutInsets.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top)' in chart
assert 'cutoutInsets.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)' in chart
print('OK — one activity-sized chart layer; the page stays alive but does not draw')
