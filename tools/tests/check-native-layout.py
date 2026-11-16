#!/usr/bin/env python3
"""Source guards only; not a Compose measurement test or Android build."""
from pathlib import Path

root = Path(__file__).resolve().parents[2]
ui = root / 'app/src/main/java/com/pricealert/dossier/ui'
shell = (ui / 'nav/AppScaffold.kt').read_text()
journal = (ui / 'journal/JournalScreen.kt').read_text()
manifest = (root / 'app/src/main/AndroidManifest.xml').read_text()
assert 'android:windowSoftInputMode="adjustResize"' in manifest
assert 'import androidx.compose.foundation.layout.imePadding' in shell
assert 'Column(Modifier.fillMaxSize().imePadding())' in shell
# The bar that had to be hidden under the keyboard is gone: the menu is a side drawer,
# so opening the composer can no longer take the navigation away.
assert 'keyboardOpen' not in shell and 'fun BottomNav(' not in shell
assert 'imePadding()' in shell
calendar = journal.split('val monthDays = dailyStats.values.filter', 1)[1].split('CalendarGrid(month', 1)[0]
assert 'BoxWithConstraints(' in calendar
assert 'maxWidth / LocalDensity.current.fontScale' in calendar
assert 'effectiveWidth < 200.dp -> 1' in calendar
assert 'effectiveWidth < 360.dp -> 2' in calendar
assert 'else -> 4' in calendar
assert 'metrics.chunked(columns)' in calendar
assert 'softWrap = false, overflow = TextOverflow.Ellipsis' in calendar
assert 'fontSize = 20.sp, color = palette.onFeature, maxLines = 1' in calendar
print('OK — native calendar and IME source guards (device measurement still required)')
