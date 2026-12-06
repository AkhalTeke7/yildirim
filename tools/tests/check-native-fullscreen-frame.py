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
price_chart = (root / 'ui/markets/PriceChart.kt').read_text()
assert 'LocalFullscreenPlot provides true' in host and 'LocalFullscreenPlot.current' in price_chart
assert 'if (!chartMoved && mode == GESTURE_BODY && !fullscreenPlot)' in price_chart
assert 'if (abs(drag.y) > abs(drag.x) || change.isConsumed) return@awaitEachGesture' in price_chart
assert 'onFullscreenChange' not in source, 'the page must not keep a second scroll lock'
assert 'onClick = openLandscape' in source and 'onClick = onLandscape' in chart
assert 'if (fullscreen && landscapeRequested)' in source
assert 'SCREEN_ORIENTATION_SENSOR_LANDSCAPE' in source and 'activity.requestedOrientation = previous' in source
print('OK — one activity-sized chart layer; the page stays alive but does not draw')
