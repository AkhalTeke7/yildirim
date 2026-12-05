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
# One tap ARMS a drawing (selection + handles, so the next handle drag resizes);
# until it is armed a stray finger must not deform it — an unselected drawing
# takes the tap only and a drag on it pans the chart. The second tap of a
# double-tap still opens the menu for colour and style.
assert 'suspend fun AwaitPointerEventScope.armDrawing(id: String)' in chart, \
    'the arm helper must be an extension on the restricted gesture scope'
assert 'import androidx.compose.ui.input.pointer.AwaitPointerEventScope' in chart
assert 'if (hit != null && hit.id != selectedIdState) {' in chart
assert 'groupHit.id != selectedIdState' in chart
arm = chart.split('AwaitPointerEventScope.armDrawing(', 1)[1].split('// Tap a drawing to select it', 1)[0]
assert 'selectDrawingState(id)' in arm and 'pan(dx, dy, box)' in arm
assert 'recordDrawingTap(id, down.position, down.uptimeMillis)' in arm
assert 'editChartDrawing(' not in arm and 'moveDrawingUnit(' not in arm, \
    'an unselected drawing must not be edited by a stray drag'
print('OK — native drawing menu double-tap wiring, close control and web icon/row guards')
