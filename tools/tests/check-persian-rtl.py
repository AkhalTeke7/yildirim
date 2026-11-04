#!/usr/bin/env python3
"""The UI is English-only; Persian remains user data, not a UI language."""
from pathlib import Path
root = Path(__file__).resolve().parents[2]
read = lambda p: (root/p).read_text(encoding='utf-8')

assert not (root/'app/src/main/assets/remote/i18n/fa.json').exists(), 'the Persian UI catalog is removed'
lang = read('app/src/main/java/com/pricealert/dossier/ui/i18n/AppLanguage.kt')
assert 'EN("en", "English")' in lang and 'FA(' not in lang
assert 'fun fromTag(value: String?): AppLanguage = EN' in lang
store = read('app/src/main/java/com/pricealert/dossier/data/SettingsStore.kt')
assert 'val language: AppLanguage = AppLanguage.EN' in store and 'suspend fun setLanguage' not in store
theme = read('app/src/main/java/com/pricealert/dossier/ui/theme/Theme.kt')
assert 'language: AppLanguage = AppLanguage.EN' in theme
assert 'val bodyFont = AppFonts.inter' in theme
settings = read('app/src/main/java/com/pricealert/dossier/ui/settings/SettingsScreen.kt')
assert 'AppLanguage.entries.forEach' not in settings and 'onLanguage' not in settings
web_settings = read('app/src/main/assets/remote/js/views/settings.js')
assert 'renderLanguage' not in web_settings and 'languageRoot' not in web_settings
i18n = read('app/src/main/assets/remote/js/i18n.js')
assert "return 'en'" in i18n and "dir = 'ltr'" in i18n and 'fa.json' not in i18n
html = read('app/src/main/assets/remote/index.html')
assert '<html lang="en" dir="ltr"' in html
routes = read('app/src/main/java/com/pricealert/dossier/remote/FeatureRoutes.kt')
assert 'The UI is English-only' in routes
# Vazirmatn stays bundled for user-authored Persian notes/share cards.
font = read('app/src/main/java/com/pricealert/dossier/ui/theme/Type.kt')
assert 'R.font.vazirmatn_variable' in font
assert (root/'app/src/main/res/font/vazirmatn_variable.ttf').stat().st_size > 200_000
print('OK — English-only UI, no language switch, Persian font retained for user data')
