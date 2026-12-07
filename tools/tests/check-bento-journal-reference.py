#!/usr/bin/env python3
"""Phone journal regression guard. The companion shell test runs real Kotlin.

This verifies the UI wiring and the reference-card geometry at source level; it
is not a substitute for checking the Compose layout on an Android device.
"""
from pathlib import Path
import re

root = Path(__file__).resolve().parents[2]
k = root / 'app/src/main/java/com/pricealert/dossier'
trade = (k / 'ui/bento/BentoJournalScreen.kt').read_text()
workspace = (k / 'ui/bento/BentoWorkspaces.kt').read_text().split('/* ------------------------------------------------------------------ Journal */', 1)[1].split('/* ----------------------------------------------------------------- Analysis */', 1)[0]
editor = (k / 'ui/journal/JournalScreen.kt').read_text()
models = (k / 'ui/journal/JournalModels.kt').read_text()
card = (k / 'ui/journal/JournalBentoPresentation.kt').read_text()
icons = (k / 'ui/components/BentoIcons.kt').read_text()
glyphs = (k / 'ui/bento/BentoGlyphs.kt').read_text()
web_glyphs = (root / 'app/src/main/assets/remote/js/bento/icons.js').read_text()
remote = (k / 'remote/FeatureRoutes.kt').read_text()
remote_json = (k / 'remote/RemoteJson.kt').read_text()

# The list's pinned controls row (including New trade) is composed before the
# virtual dossier rows, so the actions stay reachable regardless of journal size.
list_ui = trade.split('private fun BentoJournalList(', 1)[1].split('@Composable\nprivate fun BentoJournalMenu(', 1)[0]
menu_ui = trade.split('private fun BentoJournalMenu(', 1)[1].split('@Composable\nprivate fun BentoJournalMenuButton(', 1)[0]
assert list_ui.index('BentoJournalMenu(') < list_ui.index('items(shown,')
assert list_ui.index('if (activeFilterCount > 0) "Filter') < list_ui.index('items(shown,')
assert 'BentoJournalMenuButton("New trade"' in menu_ui
for value in ('filters.journal', 'filters.pair', 'filters.outcome', 'filters.strategy', 'filters.search'):
    assert value in trade, value
assert 'filterJournalTrades(trades, filters)' in trade
assert 'viewModel.prepareBentoFilters()' in trade
assert 'viewModel.clearRequestedEdit()' in trade and 'workspaceSheet = false' in trade
assert 'strategies.take(8)' not in trade
assert 'JournalFilters(journal = "")' in trade and 'JournalFilters(journal = "")' in workspace
assert 'items(shown, key = { it.id })' in trade  # unique Room IDs, separate from static string keys
assert 'folders.filter { it.builtin == 0 }' in workspace
for token in ('pendingFolder', 'pendingStrategy', 'pendingTrade', 'DossierConfirmDialog('):
    assert token in workspace, token
for token in ('journalMatchesSearch(it, filters.search)', 'journalOutcome(it)',
              'journalStrategies(it)', 'it.journal == filters.journal', 'journalTradeDate(it)'):
    assert token in models, token

# Both add and edit must actually use the shared editor, not a mock or partial form.
assert 'if (ui.editorOpen)' in trade and 'BentoJournalTradeEditor(' in trade
for token in ('onStoreImage = { viewModel.storeImage(it) }',
              'onSave = { trade -> viewModel.saveTrade(trade); dismissEditor() }',
              'initial = ui.editingTrade', 'defaultJournal = filters.journal.ifBlank'):
    assert token in trade, token
for token in ('private fun JournalTradeForm(', 'includeBentoFields = true',
              'selectedStrategies.isEmpty()', 'notes.isBlank() && images.none',
              'onStoreImage(pasted)', 'pickMedia.launch(', 'encodeJournalImages(savedImages)',
              'overflowImages.none', 'fun optionalDetail(',
              'strategiesJson = encodeJournalStrategies(selected)', '(initial ?: emptyTrade()).copy('):
    assert token in editor, token
assert 'stableJournalImageSlots(journalImageSlots(initial ?: emptyTrade()))' in editor
assert 'ChoiceChip("Analysis", direction.equals("Analysis", ignoreCase = true)' in editor
assert 'if (includeBentoFields) {' in editor and 'ChoiceChip("ANALYSIS", outcome == "ANALYSIS"' in editor
assert 'direction = direction,' in editor  # unchanged analysis/legacy direction is retained
assert 'val direction = journalDirection(' in remote and 'initial?.direction,' in remote
assert '.put("winRate", journalWinRate(stats.wins, stats.losses) ?: JSONObject.NULL)' in remote_json

# Material names have a style prefix and need the exact, directional kit glyphs.
assert "name.substringAfterLast('.')" in icons
assert '?: "sparkles"' not in icons
assert 'Icon(imageVector, contentDescription' in icons  # unknown vectors fall back to themselves
assert 'this.contentDescription = description' in icons
mapping = dict(re.findall(r'"([a-z]+)" to "(\w+)"', icons))
for name, expected in {'contentcopy': 'copy', 'fullscreen': 'fullscreen', 'visibility': 'eye',
                       'iosshare': 'share', 'keyboardarrowleft': 'chevronLeft',
                       'keyboardarrowright': 'chevronRight', 'trendingdown': 'trendDown',
                       'edit': 'pencil', 'delete': 'trash'}.items():
    assert mapping.get(name) == expected, name
native_paths = {name: re.findall(r'"([^"]*)"', paths)
                for name, paths in re.findall(r'"(\w+)" to listOf\(([^)]*)\)', glyphs)}
web_paths = {name: re.findall(r"'([^']*)'", paths)
             for name, paths in re.findall(r'^\s{2}(\w+): \[([^]]*)\]', web_glyphs, re.M)}
assert set(mapping.values()) <= set(native_paths), set(mapping.values()) - set(native_paths)
assert native_paths == web_paths, 'native/web icon names or paths differ'

# The three outcomes get different restrained motifs in the header, not one
# full-height pattern; source screenshots stay fitted and the lightbox is clean.
for token in ('JournalArt.RINGS', 'JournalArt.GRID', 'JournalArt.BARS',
              'Brush.verticalGradient', 'height(220.dp).clipToBounds()',
              'ContentScale.Fit', 'aspectRatio(2f)', 'journalReadableAccent', 'journalReadableGround',
              'listOf("1M", "15M", "1H").getOrElse(chartIndex) { "CHART" }',
              'journalPnl(trade.pnl).takeIf { outcome in DECIDED_OUTCOMES }'):
    assert token in card, token
assert 'radius = w * 0.20f' not in card.split('JournalArt.GRID ->', 1)[0], 'remove the large opaque circle'
assert 'trade.exit.takeIf(String::isNotBlank)?.let { "EXIT" to it }' in card
print('OK — journal actions and complete editor are reachable, filter state is shared, icon mapping and reference motifs are wired')
