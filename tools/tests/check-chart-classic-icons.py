#!/usr/bin/env python3
"""Source-level chart icon contracts; not an Android build or device test.

The phone and web keep the Classic paths for chart controls in either UI style.
Bento badges remain available everywhere outside the shared chart.
"""
import re
from pathlib import Path

root = Path(__file__).resolve().parents[2]
remote = root / 'app/src/main/assets/remote'
android = root / 'app/src/main/java/com/pricealert/dossier/ui'
ui = (remote / 'js/ui.js').read_text()
markets = (remote / 'js/views/markets.js').read_text()
chart = (remote / 'js/chart.js').read_text()
modes = (android / 'markets/ChartModes.kt').read_text()
screen = (android / 'markets/MarketsScreen.kt').read_text()
lines = (android / 'components/LineIcons.kt').read_text()

web_table = ui.split('const ICONS = {', 1)[1].split('\n};', 1)[0]
web = {
    name: re.findall(r"'([^']*)'", paths)
    for name, paths in re.findall(r'^\s*(\w+): \[([^\]]*)\]', web_table, re.M)
}
native_table = lines.split('val PATHS: Map<String, List<String>> = mapOf(', 1)[1].split('\n    )', 1)[0]
native = {
    name: re.findall(r'"([^"]*)"', paths)
    for name, paths in re.findall(r'"(\w+)" to listOf\((.*?)\)', native_table, re.S)
}
tools = set(re.findall(r'DrawingTool\.[A-Z]+ to "(\w+)"', screen))
# Also cover rail/command controls that are not named in the tool list.
shared = tools | {
    'arrowUpBar', 'arrowDownBar', 'pencil', 'bell', 'undo', 'redo', 'trash',
    'close', 'indicators', 'chevron', 'columns', 'expand', 'image', 'sliders', 'clock',
}
assert len(tools) >= 14, f'Expected actual chart tools, got {sorted(tools)}'
for name in sorted(shared):
    assert name in web, f'{name} is missing from the Classic web set'
    assert name in native, f'{name} is missing from the Classic phone set'
    assert native[name] == web[name], f'{name} must have the same Classic paths on phone and web'

# Eraser reads as a tilted, two-piece rubber with a distinct baseline at small sizes.
assert len(web['eraser']) == 3 and web['eraser'][1] == 'M9 9l6 6' and web['eraser'][2] == 'M12 18h8'

web_tools = set(re.findall(r"icon: '([A-Za-z][\w]*)'", chart))
assert len(web_tools) >= 16 and web_tools <= web.keys(), 'Each web tool needs a real Classic path'
assert 'classicIcon as icon' in markets
assert 'sharedIconButton(name, { ...options, iconFactory: chartBarIcon })' in markets
reload_action = markets.split('function renderChartActions()', 1)[1].split('\n  }', 1)[0]
assert "iconButton('refresh'," in reload_action, 'recreated reload uses the chart icon factory'
for name in ('rewind', 'image', 'alert'):
    assert re.search(rf"icon: '{name}', iconFactory: chartBarIcon", markets), \
        f'{name} toolbar must draw through the strip factory'
# The strip factory is where the two documents differ: Bento wears the supplied
# seals, Classic keeps the bare glyphs every other chart control still uses.
assert 'export function chartBarIcon(name, size = 18) {' in ui
assert 'if (isBentoDocument()) return iconArt(BAR_ART[BAR_ART_NAMES[name]], size)' in ui
assert '  return classicIcon(name, size);\n}' in ui.split('export function chartBarIcon', 1)[1], \
    'Classic must keep its own glyphs in the strip'
# Drawing tools are the one place both documents share the supplied mono set.
assert 'export function toolIcon(name, size = 18) {' in ui and 'const TOOL_ART_NAMES = {' in ui
for name in ('entry.icon', 'tools[0].icon'):
    assert f'toolIcon({name}' in markets, f'{name} must be drawn by the mono set'
assert 'iconFactory = icon' in ui, 'Shared buttons retain document-aware icons by default'
assert 'return iconBadge(' in ui and 'return classicIcon(name, size)' in ui
assert 'iconBadge' not in chart and 'iconFactory: chartIcon' in chart
assert "svg.setAttribute('stroke-width', String(strokeWidth))" in chart
assert "svg.setAttribute('stroke-width', '1.6')" in ui

button = modes.split('internal fun ChartIconButton(', 1)[1].split('\n}\n', 1)[0]
rail = modes.split('internal fun ChartToolRail(', 1)[1].split('\n}\n', 1)[0]
row = modes.split('private fun ToolRow(', 1)[1].split('\n}\n', 1)[0]
# The strip's own marks (appearance, undo, redo, the pencil, layout, journal,
# full screen) are the handset's mono set in both modes — never Bento's badges.
assert 'ChartBarMark(' in button and 'BentoGlyph(' not in button, 'the strip must draw the bar\'s mono marks'
for name, section in [('rail', rail), ('tool row', row)]:
    assert 'LineIcon(' in section and 'BentoGlyph(' not in section, f'{name} must use Classic glyphs'
assert 'chartActiveInk(' in button and 'chartActiveInk(' in rail and 'chartActiveInk(' in row
assert 'size = size * 0.55f' in button and 'size = ChartModeSpec.activeTile * 0.55f' in rail
assert 'size = ChartModeSpec.activeTile * 0.52f' in row
assert 'combinedClickable(onClick = { onTool(kind) }, onLongClick = onLongClick)' in row
assert 'onTogglePin(kind)' in rail and 'pinnedTools' in rail
assert 'import androidx.compose.material3.Icon' in screen
for name in ('QuickIndicatorList', 'DrawingMenuCard', 'DrawingMenuItem'):
    section = screen.split(f'private fun {name}(', 1)[1].split('\n}\n', 1)[0]
    assert 'Icon(' in section and 'BentoIcon(' not in section, f'{name} must use Classic icons'
appearance = screen.split('private fun ChartLookDialog(', 1)[1].split('\n}\n', 1)[0]
assert 'BentoIcon(' in appearance, 'the Bento appearance dialog keeps its own icon style'
assert 'BentoGlyph(' not in modes

# The selected glyph replaces the old filled badge, so its color must remain
# legible on both chart surfaces in each bundled Bento palette.
palettes = (android / 'theme/BentoPalette.kt').read_text()
def luminance(hex_rgb):
    channels = [int(hex_rgb[i:i + 2], 16) / 255 for i in (0, 2, 4)]
    linear = [c / 12.92 if c <= 0.04045 else ((c + 0.055) / 1.055) ** 2.4 for c in channels]
    return sum(v * weight for v, weight in zip(linear, (0.2126, 0.7152, 0.0722)))
def contrast(first, second):
    light, dark = sorted((luminance(first), luminance(second)), reverse=True)
    return (light + 0.05) / (dark + 0.05)
for theme in ('Night', 'Day', 'Dawn', 'Navy'):
    body = palettes.split(f'val Bento{theme} = BentoColors(', 1)[1].split('\n)', 1)[0]
    colors = dict(re.findall(r'(surface2?|accent|violet|ink) = Color\(0xFF([0-9A-Fa-f]{6})\)', body))
    assert len(colors) == 5, f'{theme} is missing chart color tokens'
    dark = re.search(r'\bdark = (true|false)', body).group(1) == 'true'
    candidate = colors['accent'] if dark else colors['violet']
    selected = candidate if all(contrast(candidate, colors[s]) >= 3 for s in ('surface', 'surface2')) else colors['ink']
    assert all(contrast(selected, colors[s]) >= 3 for s in ('surface', 'surface2')), f'{theme}: active line must be visible'
assert 'contrastRatio(candidate, b.surface) >= 3f && contrastRatio(candidate, b.surface2) >= 3f' in modes
print(f'OK — {len(shared)} native/web Classic chart paths agree; scoped factories, selected ink, pin/long-click and bare native menus')
