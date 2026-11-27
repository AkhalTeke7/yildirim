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
receiver = (root / 'app/src/main/java/com/pricealert/dossier/alert/BootReceiver.kt').read_text()
assert 'app.server.store.configOnce().autoStart' in receiver
assert 'app.server.requestStart(app)' in receiver
screen = (root / 'app/src/main/java/com/pricealert/dossier/ui/bento/BentoSystemScreens.kt').read_text()
assert 'viewModel.setAutoStart(!status.autoStart)' in screen
print('OK — Bento pairing and auto-start entry points')
