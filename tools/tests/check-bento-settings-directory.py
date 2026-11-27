#!/usr/bin/env python3
"""Native and web must expose the catalogue without a duplicate settings menu."""
from pathlib import Path
root = Path(__file__).resolve().parents[2]
native = (root / 'app/src/main/java/com/pricealert/dossier/ui/bento/BentoSystemScreens.kt').read_text()
web = (root / 'app/src/main/assets/remote/js/bento/views/settings.js').read_text()
shell = (root / 'app/src/main/assets/remote/js/bento/app.js').read_text()
assert 'else PROVIDER_CATALOG\n' in native
assert 'else PROVIDER_CATALOG.filter { it.keyless' not in native
assert 'entry.id === focusedProviderId) : allRows' in web
assert "class: 'b-settings-index__card'" in web
assert 'b-settings-nav b-desktop-only' not in shell
assert 'enabled = !isActive && (saved || catalog.keyless)' in native
assert 'if (!catalog.keyless)' in native
print('OK — single Bento settings directory and complete provider catalogue')
