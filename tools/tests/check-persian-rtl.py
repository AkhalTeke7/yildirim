#!/usr/bin/env python3
"""Shared English/Persian setting, bundled font, and RTL source guards."""
from pathlib import Path
import json, re
root = Path(__file__).resolve().parents[2]
read = lambda p: (root/p).read_text(encoding='utf-8')
catalog = json.loads(read('app/src/main/assets/remote/i18n/fa.json'))
assert catalog['Settings'] == 'تنظیمات' and catalog['Language'] == 'زبان'
assert catalog['Remote access'] == 'دسترسی از راه دور'
assert all(isinstance(k,str) and isinstance(v,str) and v for k,v in catalog.items())
store = read('app/src/main/java/com/pricealert/dossier/data/SettingsStore.kt')
assert 'stringPreferencesKey("ui_language")' in store and 'AppLanguage.fromTag' in store
assert 'suspend fun setLanguage' in store
theme = read('app/src/main/java/com/pricealert/dossier/ui/theme/Theme.kt')
assert 'LocalLayoutDirection provides language.layoutDirection' in theme
assert 'LocalAppLanguage provides language' in theme
assert 'AppFonts.vazirmatn' in theme
font = read('app/src/main/java/com/pricealert/dossier/ui/theme/Type.kt')
assert 'R.font.vazirmatn_variable' in font and 'FontVariation.weight(700)' in font
assert (root/'app/src/main/res/font/vazirmatn_variable.ttf').stat().st_size > 200_000
assert 'Vazirmatn' in read('app/src/main/assets/remote/licenses/Vazirmatn-OFL.txt') or 'vazirmatn' in read('app/src/main/assets/remote/licenses/Vazirmatn-OFL.txt').lower()
routes = read('app/src/main/java/com/pricealert/dossier/remote/FeatureRoutes.kt')
assert 'body.has("language")' in routes and 'setLanguage(language)' in routes
assert '"language", settings.language.tag' in read('app/src/main/java/com/pricealert/dossier/remote/RemoteJson.kt')
assert 'vazirmatn.ttf" to R.font.vazirmatn_variable' in read('app/src/main/java/com/pricealert/dossier/remote/ServerRoutes.kt')
native_settings = read('app/src/main/java/com/pricealert/dossier/ui/settings/SettingsScreen.kt')
assert 'AppLanguage.entries.forEach' in native_settings and 'onLanguage(option)' in native_settings
web_settings = read('app/src/main/assets/remote/js/views/settings.js')
assert "save({ language: id }" in web_settings and "language()" in web_settings
css = read('app/src/main/assets/remote/styles/dossier.css')
assert "html[dir='rtl']" in css and "'Vazirmatn'" in css
assert 'inset-inline-start' in css and 'border-inline-start' in css
assert "html[dir='rtl'] .nav { transform: translateX(100%); }" in css
assert '.ltr-isolate' in css and 'unicode-bidi: isolate' in css
shell = read('app/src/main/java/com/pricealert/dossier/ui/nav/AppScaffold.kt')
assert 'val closedOffset = if (rtl) widthPx else -widthPx' in shell
assert 'LaunchedEffect(open, widthPx, rtl)' in shell
print(f'OK — shared fa/en setting, {len(catalog)} Persian UI strings, bundled variable Vazirmatn, native/web RTL and LTR technical islands')
