"""Structural regression: native replay controls reserve space, never overlay plots.
This is a source guard, not an Android layout/instrumentation test.
"""
from pathlib import Path
import re
root = Path(__file__).resolve().parents[2]
source = (root / 'app/src/main/java/com/pricealert/dossier/ui/markets/MarketsScreen.kt').read_text()
# Preserve offsets while masking comments and strings for reliable brace matching.
mask = re.sub(r'"""[\s\S]*?"""|"(?:\\.|[^"\\])*"|//[^\n]*|/\*[\s\S]*?\*/',
              lambda m: re.sub(r'[^\n]', ' ', m.group()), source)
def end_of_block(start):
    depth = 1
    for i in range(start + 1, len(mask)):
        depth += (mask[i] == '{') - (mask[i] == '}')
        if depth == 0:
            return i
    raise AssertionError('unclosed block')
calls = [m.start() for m in re.finditer(r'\bReplayOverlay\(', mask)]
assert len(calls) == 2, 'card and fullscreen each have one replay transport'
# Capture lambdas include candles, axes and floating drawing controls only.
captures = []
for match in re.finditer(r'\bChartSnapshotCaptureArea\(', mask):
    body = re.search(r'\n\s*\)\s*\{', mask[match.end():])
    assert body
    start = match.end() + body.end() - 1
    end = end_of_block(start)
    captures.append((start, end))
    assert all(not start < call < end for call in calls), 'replay transport must be outside chart capture'
assert len(captures) == 3, 'card, fullscreen, and per-pane charts each expose a capture surface'
# Fullscreen chart consumes only remaining height after measuring the footer.
chart = mask.index('Box(Modifier.fillMaxWidth().weight(1f)) {')
chart_start = mask.index('{', chart)
chart_end = end_of_block(chart_start)
assert chart_end < calls[1], 'fullscreen footer follows the weighted chart, not inside it'
assert captures[0][1] < calls[0] < mask.index('if (alertEditorOpen)', calls[0])
for call in calls:
    args_end = mask.index(')', call)
    args = source[call:args_end]
    assert '.align(' not in args and 'bottom = 30.dp' not in args, 'no absolute bottom placement'
print('OK — native card/fullscreen replay transports are separate footer siblings outside chart captures')
