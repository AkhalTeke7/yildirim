#!/usr/bin/env python3
"""Cross-surface preset/alert-line wiring. Source checks, not a device test."""
from pathlib import Path
root = Path(__file__).resolve().parents[2] / 'app/src/main'
def read(path): return (root / path).read_text()
markets = read('java/com/pricealert/dossier/ui/markets/MarketsScreen.kt')
engine = read('java/com/pricealert/dossier/alert/MarketStructure.kt')
codec = read('java/com/pricealert/dossier/alert/StructureCodec.kt')
native = read('java/com/pricealert/dossier/ui/alerts/AlertConditionPicker.kt')
web = read('assets/remote/js/confirmation-presets.js')
classic = read('assets/remote/js/alert-condition.js')
bento = read('assets/remote/js/bento/confirmation.js')
for label in ('Any size', 'Small', 'Medium', 'Large', 'Very large', 'Sensitive', 'Balanced', 'Strict'):
    assert label in engine and label in web
for key in ('minFvgAtr', 'minIfvgAtr'):
    assert f'val {key}: Double = 0.0' in engine
    assert f'{key} = o.optDouble("{key}", 0.0)' in codec
    assert f'.put("{key}", it.{key})' in codec
    assert key in classic and key in native and key in web
assert 'cfg.minFvgAtr * atr' in engine, 'MSS displacement gaps use the size setting too'
assert 'minGapAtr * priorAtr' in engine, 'standalone gaps filter actual candles'
assert 'Channel<ChartCommand>(Channel.BUFFERED)' in markets
command = markets.split('ChartCommand.ARM_ALERT_LINE ->', 1)[1].split('ChartCommand.OPEN_TOOLS', 1)[0]
assert 'tool = DrawingTool.NONE' in command and 'onFocusPane(0)' in command
assert 'lastOrNull()?.close' in command, 'arming immediately previews a level'
assert markets.count('onPlaceAlert = if (drawOpen)') == 2, 'card single and split both place alerts'
assert markets.count('onPlaceAlert = if (alertArmed)') == 2, 'fullscreen single and split both place alerts'
grid = markets.split('private fun SplitChartGrid(', 1)[1].split('private fun RowScope.FeedPane(', 1)[0]
assert 'alertLine = alertLine, onPlaceAlert = onPlaceAlert' in grid
assert 'alertLine = alertLine, onPlaceAlert = onPlaceAlert' in markets.split('private fun RowScope.PaneChart(', 1)[1]
for path in ('ui/bento/BentoTradeScreens.kt', 'ui/bento/BentoWorkspaces.kt', 'ui/alerts/AlertScreen.kt', 'ui/markets/MarketsScreen.kt'):
    assert 'AlertConditionPicker(' in read('java/com/pricealert/dossier/' + path)
assert 'namedConfirmationFields' in classic and 'namedConfirmationFields' in bento
assert 'CompactParamField(' not in native and 'numberField(' not in bento
print('OK — native alert-line queue, tools, single/split placement and shared preset editors/codec are wired')
