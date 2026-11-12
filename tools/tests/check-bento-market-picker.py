#!/usr/bin/env python3
"""Native source contracts for the simplified Bento instrument sheet/navigation.

This is not a Kotlin compile or an Android UI test. Web interaction coverage:
bento-market-picker-browser.cjs. Keep actual chart actions, not picker shortcuts.
"""
from pathlib import Path
ROOT = Path(__file__).resolve().parents[2]
K = ROOT / 'app/src/main/java/com/pricealert/dossier'
trade = (K / 'ui/bento/BentoTradeScreens.kt').read_text()
markets = trade.split('fun BentoMarketsScreen(', 1)[1].split('/* ------------------------------------------------------------------- Alerts */', 1)[0]
sheet = markets.split('if (pairSheet)', 1)[1]
for name in ('Tools', 'Fullscreen', 'Journal', 'Style', 'More'):
    assert f'BentoChip("{name}"' not in sheet, f'{name} must not clutter instrument selection'
assert 'BentoListRow(onClick = {' in sheet and 'viewModel.selectChart(market.symbol' in sheet
assert 'visibleMarkets.forEach' in sheet and 'visibleMarkets.take(' not in sheet
shell = (K / 'ui/nav/BentoAppScaffold.kt').read_text()
assert 'BentoBottomNav(' not in shell
assert 'BentoBrandHeader(' in shell and 'BentoDrawer(' in shell
page = (K / 'ui/bento/BentoDesign.kt').read_text().split('fun BentoPage(', 1)[1].split('/* ------------------------------------------------------------------- type */', 1)[0]
assert '112.dp' not in page and 'navigationBarsPadding()' in page
chart = (K / 'ui/markets/MarketsScreen.kt').read_text()
for token in ('toolsOpen = !toolsOpen', 'colorSheet = true', 'onClick = { setFullscreen(true) }', 'onClick = { openJournalSheet() }'):
    assert token in chart, f'Removing picker shortcuts must not remove the actual chart action: {token}'
print('OK - native picker is instrument-only, lists all available markets, retains real chart actions and drawer, and removes floating navigation/padding')
