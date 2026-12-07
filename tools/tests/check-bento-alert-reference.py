#!/usr/bin/env python3
"""Source guard for the phone half of the supplied Bento alert reference.

Not a Kotlin compile or an Android UI test. Browser behavior is exercised by
bento-alert-reference-browser.cjs; AlertFactory remains the direction authority.
"""
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
native = (ROOT / 'app/src/main/java/com/pricealert/dossier/ui/bento/BentoTradeScreens.kt').read_text()
alerts = native.split('fun BentoAlertsScreen(', 1)[1].split('/* ------------------------------------------------------------------ Journal */', 1)[0]
factory = (ROOT / 'app/src/main/java/com/pricealert/dossier/alert/AlertFactory.kt').read_text()
web = (ROOT / 'app/src/main/assets/remote/js/bento/views/alerts.js').read_text()

assert 'BentoLabel("Channels")' not in alerts, 'Standalone channel status strip was explicitly removed'
assert 'var direction' not in alerts and 'BentoSegmentItem("above"' not in alerts, 'Direction must not be a form option'
assert 'null, "", "target" -> if (livePrice == null || livePrice < target) "up" else "down"' in factory
assert 'TRACKED_PAIRS.indexOf(pair) + 1' not in alerts, 'Tapping the picker must never cycle the instrument'
for token in ('DropdownMenu(', 'expanded = pairPickerOpen', 'DropdownMenuItem(', 'TRACKED_PAIRS.forEach { option ->',
              'pair = option', 'pairPickerOpen = false', 'if (alert.note.isNotBlank())', 'alert.note,',
              'BentoEyebrow("Deliver via")', 'viewModel.save(', 'note,', 'channel,'):
    assert token in alerts, f'Native reference behavior missing: {token}'
assert '4070.59' not in alerts and 'live + 4.41' not in alerts, 'Never invent a live quote or offset'
assert "region('channels'" not in web and "region('engine'" not in web
assert 'Never detach an active editor on a quote tick' in web
assert 'alert.note?.trim()' in web and "class: 'b-alert-note'" in web
print('OK - native Bento alerts remove the channel strip/manual direction, open a real picker, and display notes; shared factory infers direction')
