#!/usr/bin/env python3
"""Guard the unauthenticated Bento boot and auto-start entry points."""
from pathlib import Path

root = Path(__file__).resolve().parents[2]
app = (root / 'app/src/main/assets/remote/js/bento/app.js').read_text()
boot = app[app.index('async function boot()'):app.index("on('auth:required'")]
# Each request is bounded: a television browser waiting on a dead socket must
# not sit on the "Talking to the phone" card forever.
assert 'answer = await withTimeout(getStatus()' in boot
assert 'if (answer.paired) payload = await withTimeout(getFeatures()' in boot
assert "'The phone did not answer in time.'" in boot
# A failed shell is explained on screen with the two ways out, never a blank page.
assert 'The Bento shell could not be drawn' in boot and 'This page could not be drawn' in boot
assert "btn('Open Classic UI'" in app
assert 'render(root, pairingGate(answer))' in boot
assert "codeField.querySelector('input')" in app
pairing = app[app.index('function pairingGate('):]
assert "'autocomplete', 'one-time-code'" in pairing
assert "'inputmode', 'numeric'" in pairing
assert "codeControl.addEventListener('input'" in pairing
assert "codeControl.addEventListener('keydown'" in pairing
assert "paintDigits(draft.code, false)" in pairing
assert "aria-hidden': 'true'" in pairing
css = (root / 'app/src/main/assets/remote/styles/bento.css').read_text()
assert '@keyframes b-pairing-digit-in' in css
assert '@media (prefers-reduced-motion: reduce) { .b-pairing-digit.is-entering' in css
receiver = (root / 'app/src/main/java/com/pricealert/dossier/alert/BootReceiver.kt').read_text()
assert 'app.server.store.configOnce().autoStart' in receiver
assert 'app.server.requestStart(app)' in receiver
screen = (root / 'app/src/main/java/com/pricealert/dossier/ui/bento/BentoSystemScreens.kt').read_text()
assert 'viewModel.setAutoStart(!status.autoStart)' in screen
print('OK — Bento pairing and auto-start entry points')
