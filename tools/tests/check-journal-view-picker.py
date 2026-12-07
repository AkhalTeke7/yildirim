#!/usr/bin/env python3
"""Keep Capture views actions legible and surface-specific on phone and web."""
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
assets = ROOT / "app/src/main/assets/remote"
native_picker = (ROOT / "app/src/main/java/com/pricealert/dossier/ui/journal/JournalViewPicker.kt").read_text()
native_sheet = (ROOT / "app/src/main/java/com/pricealert/dossier/ui/journal/SendToJournalSheet.kt").read_text()
web_picker = (assets / "js/journal-view-picker.js").read_text()
web_css = (assets / "styles/ui-style.css").read_text()

# Native Bento uses a contrasting surface pill on the bright capture tile;
# Classic uses its filled/outlined pair. Selected timeframes stay enabled, so
# Material does not dim their labels as a disabled control.
assert 'text = if (open) "Cancel" else "Capture views"' in native_picker
assert "variant = if (primary) ButtonVariant.BONE else ButtonVariant.GHOST" in native_picker
assert "variant = BentoButtonVariant.GHOST" in native_picker
assert "variant = if (choice == option) ButtonVariant.BONE else ButtonVariant.GHOST" in native_picker
assert "enabled = !busy," in native_picker
assert "modifier = Modifier.heightIn(min = 44.dp)" in native_picker
assert "fun LimeChip(" in native_sheet and "enabled: Boolean = true" in native_sheet
assert '"Done"' not in native_picker

# Web surfaces have distinct type/shape treatments, and both paint the
# timeframe foreground/background instead of inheriting theme/hover colors.
assert "journal-view-picker__timeframe" in web_picker
assert "journal-view-picker__action--cancel" in web_picker
assert "action('Cancel'" in web_picker and "action('Done'" not in web_picker
assert ".send-journal__capture-card .journal-view-picker__timeframe" in web_css
assert ".b-send-card--lime .journal-view-picker__timeframe" in web_css
assert ".send-journal__capture-card .journal-view-picker__timeframe option" in web_css
assert ".b-send-card--lime .journal-view-picker__timeframe option" in web_css
assert "font:600 10px/1.2 'JetBrains Mono',monospace" in web_css
assert "font:700 12px/1.2 'Space Grotesk',Inter,sans-serif" in web_css
assert "min-height:44px" in web_css and "@media (max-width:480px)" in web_css
assert "#141806" in web_css and "#deff62" in web_css

# The focused web flows cover the renamed action and its separate surface classes.
assert "button('Cancel')" in (ROOT / "tools/tests/timeframe-capture.mjs").read_text()
assert "viewAction('Cancel')" in (ROOT / "tools/tests/bento-timeframe-capture.mjs").read_text()
print("OK — phone and web Capture views controls stay legible in Classic and Bento")
