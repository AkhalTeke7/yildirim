#!/usr/bin/env python3
"""Guard the unauthenticated Bento boot and auto-start entry points."""
from pathlib import Path

root = Path(__file__).resolve().parents[2]
app = (root / 'app/src/main/assets/remote/js/bento/app.js').read_text()
boot = app[app.index('async function boot()'):app.index("on('auth:required'")]
assert 'answer = await getStatus();' in boot
assert 'if (answer.paired) payload = await getFeatures();' in boot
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
