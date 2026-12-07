#!/usr/bin/env python3
"""Guard the chart's dismantled DOM and the alert empty-state composition."""
from pathlib import Path

root = Path(__file__).resolve().parents[2] / 'app/src/main/assets/remote'
app = (root / 'js/bento/app.js').read_text()
alerts = (root / 'js/bento/views/alerts.js').read_text()
classic_alerts = (root / 'js/views/alerts.js').read_text()
native_alerts = (Path(__file__).resolve().parents[2] / 'app/src/main/java/com/pricealert/dossier/ui/bento/BentoTradeScreens.kt').read_text()
native_design = (Path(__file__).resolve().parents[2] / 'app/src/main/java/com/pricealert/dossier/ui/bento/BentoDesign.kt').read_text()
kit = (root / 'js/bento/kit.js').read_text()
icons = (root / 'js/bento/icons.js').read_text()
css = (root / 'styles/bento.css').read_text()
nav = app.split('async function navigate(', 1)[1]
assert nav.index('disposeView()') < nav.index("shown.classList.contains('b-route-view--markets')") < nav.index('if (cold) render(mainEl, loading(') < nav.index('await ')
assert "if (ticket !== generation)" in nav, 'stale navigation must not replace the destination'
assert "title: 'No alerts armed', icon: 'alertBell', shape: 'flower'" in alerts
assert 'glyphColor: \'var(--accent)\'' in alerts
web_empty = alerts.split("emptyState({ title: 'No alerts armed'", 1)[1].split('}))))', 1)[0]
assert 'text:' not in web_empty and 'action:' not in web_empty
assert "circleBtn('plus', { variant: 'accent', label: 'New alert'" in alerts
assert 'b-alert-add' not in alerts
assert 'BentoEmptyState("No alerts armed", null)' in native_alerts
native_empty = native_alerts.split('if (alerts.isEmpty()) {', 1)[1].split('} else {', 1)[0]
assert 'BentoPillButton' not in native_empty
assert 'Pick an instrument, a level and a delivery channel.' not in native_alerts
assert 'Pick an instrument, a level and a delivery channel.' not in alerts
assert 'Create one: pick an instrument, a level and a delivery channel.' not in classic_alerts
classic_empty = classic_alerts.split('if (!alerts.length) {', 1)[1].split('return;', 1)[0]
assert 'action:' not in classic_empty and 'New alert' not in classic_empty
assert "button('New alert'" in classic_alerts
assert "alertBell: ['M6 17V11" in icons and 'M3.5 7.5' in icons
empty = kit.split('export function emptyState(', 1)[1].split('/* ---', 1)[0]
assert 'opts.text ? hint(opts.text) : null' in empty
assert 'if (!text.isNullOrBlank()) BentoHint(text)' in native_design
assert empty.count('shape: opts.shape') == 3
assert 'size: 116' in empty and 'size: 40' in empty and 'size: 26' in empty
assert '.b-alert-document .b-armed-alerts .b-empty { width: 100%' in css
print('OK - chart loading transition and centered alert empty artwork')
