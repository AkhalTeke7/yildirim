#!/usr/bin/env python3
"""The phone chart's three modes, and the rule that keeps them one design.

The reference the trader sent is one chart in three frames — the card, the whole
window, the whole window with the tools open. This guard holds that shape:

  * every piece of chrome is declared once in `ChartModes.kt` and used by both
    surfaces, so a control cannot be restyled in the card and left alone in the
    full window;
  * no colour in that chrome is a literal: all of it is theme tokens, so Day,
    Night, Dawn, Navy and a custom palette repaint the same shapes;
  * the three frames' contents are actually present (segment pair, timeframe row
    with an accent underline, bars select, indicators chip, legend line, the
    bottom tool bar with `Alert line` at its end, the vertical rail with its
    eight rows, the floating pencil/bell pair, the accent close).
"""
from pathlib import Path
import re

root = Path(__file__).resolve().parents[2]
markets = (root / 'app/src/main/java/com/pricealert/dossier/ui/markets/MarketsScreen.kt').read_text()
modes = (root / 'app/src/main/java/com/pricealert/dossier/ui/markets/ChartModes.kt').read_text()

# ------------------------------------------------------------ one set of controls
for function in (
    'ChartSegmentedPair',   # Live | Historical replay
    'ChartTimeframeRow',    # 10S … 15M, active underlined in the accent
    'ChartBarsSelect',      # 300 ⌄
    'ChartIndicatorsChip',  # ⌇ Indicators · 2 ⌄
    'ChartLegendLine',      # XAUUSD · 5M  H … L …
    'ChartToolBar',         # the card's bottom rail + Alert line
    'ChartToolRail',        # the full window's vertical rail
    'ChartNavBar',          # layout · camera · LIVE
    'ChartCardHeader',      # h  Live market chart  ● LIVE
    'ChartMarketSelect',    # MARKET Gold / USD ⌄
):
    assert f'internal fun {function}(' in modes, function

# Nothing declared in the chrome file may go unused: a dead control is the other
# way the two surfaces drift (someone restyles the dead one and nothing changes).
declared = set(re.findall(r'internal fun (Chart\w+)\(', modes))
used = set(re.findall(r'(Chart\w+)\(', markets))
assert declared, 'the chrome file declares its controls'
assert not (declared - used), f'declared but never drawn: {sorted(declared - used)}'

# Both surfaces draw the same declarations; no second copy of a control exists in
# the card or the dialog.
# Every one of these is declared once and used by both surfaces. The pair is the
# exception in one direction only: the whole window *is* the chart, so it carries
# no Live/Replay switch — but it is still the card's declaration, not a second one.
for name in ('ChartTimeframeRow(', 'ChartBarsSelect(',
             'ChartIndicatorsChip(', 'ChartLegendLine('):
    assert markets.count(name) == 2, (name, markets.count(name))
assert markets.count('ChartSegmentedPair(') == 1
assert markets.count('ChartToolRail(') == 2, 'rail in the card and in the whole window'
assert markets.count('ChartToolBar(') == 1, 'the bottom rail is the card\'s alone'
assert markets.count('ChartNavBar(') == 1, 'and the nav strip too'

# --------------------------------------------------------------- no literal colour
# Strip comments: the file explains itself with names of colours that no longer
# exist, and a scan that reads those would fail on its own documentation.
bare = re.sub(r'/\*.*?\*/', '', modes, flags=re.S)
bare = re.sub(r'//[^\n]*', '', bare)
literals = re.findall(r'Color\(0x[0-9A-Fa-f]{6,8}', bare)
assert not literals, f'chart chrome must use theme tokens, not literals: {literals[:6]}'
assert 'palette.accent' in modes and 'palette.onAccent' in modes
assert 'palette.filled' in modes and 'palette.onFilled' in modes
assert 'palette.bone' in modes and 'palette.lineStrong' in modes

# ------------------------------------------------------------------- the three modes
# Mode 1 (card): the frames' order, top to bottom.
card = markets.split('// ── The card: mode 1 of three', 1)[1].split('    if (drawOpen) {', 1)[0]
order = ['ChartCardHeader(', 'ChartMarketSelect(', 'ChartSegmentedPair(', 'ChartTimeframeRow(',
         'ChartBarsSelect(', 'ChartIndicatorsChip(', 'ChartLegendLine(', 'PriceChart(',
         'ChartToolBar(', 'ChartNavBar(']
positions = [card.index(token) for token in order]
assert positions == sorted(positions), 'the card stacks its controls in the reference order'
# The card's rail carries its own way out (so the corner can hold the accent close
# like the full window's floating button does), and it is fed the same tool table.
assert 'allTools = ChartDrawingTools' in card, 'the card rail lists every tool'
assert 'onClose = { toolsOpen = false }' in card, 'and the card can put the rail away'
toolbar = modes.split('internal fun ChartToolBar(', 1)[1].split('\n}\n', 1)[0]
assert 'label = "Alert line"' in toolbar, 'the bottom rail carries the pill'
last_chrome = toolbar.rindex('ChartIconButton(')
assert toolbar.index('label = "Alert line"') > last_chrome, (
    'and it is the last control on the row, at the far right'
)

# Mode 2 (whole window): timeframes + pencil + close, then the command rows.
full = markets.split('private fun FullscreenChartDialog(', 1)[1]
top = full.split('Box(Modifier.fillMaxWidth().weight(1f))', 1)[0]
assert 'ChartTimeframeRow(' in top and 'variant = ChartPill.Accent' in top, (
    'the full window puts the accent pencil at the end of its timeframe row'
)
assert 'contentDescription = "Close the full screen chart"' in top
assert 'ChartBarsSelect(' in top and 'ChartIndicatorsChip(' in top and 'ChartLegendLine(' in top
assert 'ChartSegmentedPair(' not in top, 'the whole window is the chart: no Live/Replay pair'
# Mode 2's floating pair, bottom-left, and mode 3's accent close in the same corner.
assert 'ChartPillButton(\n                                    icon = "pencil"' in full or \
       'contentDescription = "Drawing tools"' in full
assert 'contentDescription = "Close the drawing tools"' in full
assert 'variant = ChartPill.Filled' in full, 'the floating pencil is the black tile'
# Mode 3: the rail floats over the plot's left edge and has the eight rows.
assert 'ChartToolRail(' in full
rail = modes.split('internal fun ChartToolRail(', 1)[1].split('@Composable\nprivate fun ToolRow(', 1)[0]
# The eight rows the reference frame draws.
for row in ('"cursor"', '"trend"', '"rect"', '"arrowUpBar"', '"arrowDownBar"',
            '"pencil"', '"bell"', '"undo"', '"redo"', '"trash"'):
    assert row in rail, row
# ...and the pencil row is the column of every other tool, so the reference's short
# rail does not cost the chart nine tools it already supported.
assert 'allTools.filterNot { it.first.id in pinnedTools }' in rail
assert 'onLongClick = { onTogglePin(kind) }' in rail, 'a long press stars a tool'
assert 'pinned.forEach { (kind, icon) ->' in rail, 'starred tools rise to the head'
assert 'onClose != null' in modes, 'the rail can put itself away'

# ------------------------------------------------------- the shared icon vocabulary
icons = (root / 'app/src/main/java/com/pricealert/dossier/ui/components/LineIcons.kt').read_text()
ui_js = (root / 'app/src/main/assets/remote/js/ui.js').read_text()
body = ui_js.split('const ICONS = {', 1)[1].split('\n};', 1)[0]
web = {name: re.findall(r"'([^']*)'", raw) for name, raw in re.findall(r'(\w+): \[([^\]]*)\]', body)}
for name in ('arrowUpBar', 'arrowDownBar', 'columns'):
    assert f'"{name}" to listOf(' in icons, name
    assert name in web, f'the browser cannot draw {name}, which the phone rail needs'
print('OK — one chart chrome shared by the card and the full window, three modes as '
      'drawn, token-only colours, eight-row rail, Alert line at the end of the bottom bar')

# --------------------------------------------------------------- contrast, no device
# The chrome is theme tokens, so the only way to know it is readable in all four
# palettes without a phone is to measure the tokens. The floors follow the same
# rule as the rest of the app: 4.5:1 for a label, 3:1 for a secondary label or an
# icon, 1.4:1 for an accent underline (a shape, not text).
import re as _re
_color_src = (root / 'app/src/main/java/com/pricealert/dossier/ui/theme/Color.kt').read_text()

def _palette(name):
    body = _re.search(r'val %s = DossierColors\((.*?)\n\)' % name, _color_src, _re.S).group(1)
    values = {}
    for field, raw in _re.findall(r'(\w+) = Color\(0x([0-9A-Fa-f]{8})\)', body):
        alpha = int(raw[:2], 16) / 255
        values[field] = (int(raw[2:4], 16), int(raw[4:6], 16), int(raw[6:8], 16), alpha)
    values.setdefault('accent', values['red'])
    values.setdefault('onAccent', (255, 255, 255, 1.0))
    values.setdefault('filled', values['bone'])
    values.setdefault('onFilled', values['bg'])
    return values

def _opaque(color):
    return color if len(color) == 4 else (color[0], color[1], color[2], 1.0)

def _over(fg, bg):
    fg, bg = _opaque(fg), _opaque(bg)
    return tuple(fg[i] * fg[3] + bg[i] * (1 - fg[3]) for i in range(3)) + (1.0,)

def _mix(a, b, t):
    a, b = _opaque(a), _opaque(b)
    return tuple(a[i] * (1 - t) + b[i] * t for i in range(3)) + (1.0,)

def _luminance(color):
    channels = []
    for value in _opaque(color)[:3]:
        v = value / 255
        channels.append(v / 12.92 if v <= 0.03928 else ((v + 0.055) / 1.055) ** 2.4)
    return 0.2126 * channels[0] + 0.7152 * channels[1] + 0.0722 * channels[2]

def _contrast(a, b):
    # The sorted pair matters: the inverted form silently accepts everything.
    lo, hi = sorted((_luminance(a), _luminance(b)))
    return (hi + 0.05) / (lo + 0.05)

problems = []
for theme in ('NightPalette', 'DayPalette', 'DawnPalette', 'NavyPalette'):
    palette = _palette(theme)
    panel = _over(palette['panel'], palette['bg'])
    field = _over(_mix(palette['panel'], palette['bone'], 0.045), panel)
    checks = (
        ('header title', palette['bone'], panel, 4.5),
        ('header LIVE', palette['muted'], panel, 3.0),
        ('market eyebrow', palette['muted'], field, 3.0),
        ('market pair', palette['bone'], field, 4.5),
        ('timeframe idle', palette['muted'], panel, 3.0),
        ('timeframe active', palette['bone'], panel, 4.5),
        ('active underline', palette['accent'], panel, 1.4),
        ('bars label', palette['bone'], panel, 4.5),
        ('indicators label', palette['bone'], panel, 4.5),
        ('indicators count', palette['accent'], panel, 3.0),
        ('legend symbol', palette['red'], panel, 3.0),
        ('legend numbers', palette['muted'], panel, 3.0),
        ('filled tile icon', palette['onFilled'], palette['filled'], 4.5),
        ('rail icon', palette['muted'], panel, 3.0),
        ('rail icon on tile', palette['onFilled'], palette['filled'], 4.5),
    )
    for name, fg, bg, floor in checks:
        value = _contrast(_over(fg, bg), bg)
        if value < floor:
            problems.append(f'{theme}: {name} is {value:.2f}:1, under {floor}:1')
    # The accent pill (the pencil and the rail's close button) is the one control
    # whose label the theme must state: Day/Dawn/Navy's accents are light.
    value = _contrast(_opaque(palette['onAccent']), _opaque(palette['accent']))
    if value < 4.5:
        problems.append(f'{theme}: the accent label is {value:.2f}:1, under 4.5:1')
assert not problems, '\n  ' + '\n  '.join(problems)
print('OK — chart chrome measured in Night, Day, Dawn and Navy: labels ≥4.5:1, '
      'secondary labels and icons ≥3:1, accent underline visible')

# The dashboard states the same pair in CSS; the two surfaces render one theme, so
# a label that is unreadable on the phone is unreadable in the browser too.
css = (root / 'app/src/main/assets/remote/styles/dossier.css').read_text()
assert "[data-theme='dawn'] { --on-accent: #121614; }" in css, (
    'the browser must ink Dawn accents the way the phone does'
)
phone_dawn = _palette('DawnPalette')
assert phone_dawn['onAccent'][:3] == (0x12, 0x16, 0x14), phone_dawn['onAccent']
print('OK — Dawn accents carry the page ink in both the phone theme and the dashboard CSS')
