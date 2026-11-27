#!/usr/bin/env python3
"""Source-level guards; double-tap and dialogs need device UI testing."""
from pathlib import Path
root = Path(__file__).resolve().parents[2] / 'app/src/main/java/com/pricealert/dossier/ui'
chart = (root / 'markets/PriceChart.kt').read_text()
screen = (root / 'markets/MarketsScreen.kt').read_text()
icons = (root / 'components/LineIcons.kt').read_text()
assert 'previous.first == id' in chart
assert 'viewConfiguration.doubleTapTimeoutMillis' in chart
assert '(previous.third - at).getDistance() <= viewConfiguration.touchSlop * 2f' in chart
assert chart.count('if (completed && !moved && !multiTouch) recordDrawingTap(') == 2
assert 'onDrawingMenuRequested = { drawingMenuOpen = true }' in screen
assert 'onDrawingMenuRequested = onDrawingMenuRequested' in screen
assert 'drawingMenuOpen && selectedDrawings.size > 1' in screen
assert 'drawingMenuOpen && selectedDrawing != null' in screen
assert 'drawingMenuOpen && selected.size > 1' in screen
assert 'contentDescription = "Close drawing menu"' in screen
assert screen.count('onClose = onClose,') >= 2
assert 'if (drawing.tool != DrawingTool.ELLIPSE) DrawingMenuItem(' in screen
assert '"15%", "16%", "30%"' in screen
for name in ('copy', 'group', 'ungroup', 'lock', 'unlock', 'alert', 'droplet', 'lineWeight', 'lineStyle', 'channelWidth'):
    assert f'"{name}" to listOf(' in icons, name
print('OK — native drawing menu double-tap wiring, close control and web icon/row guards')
