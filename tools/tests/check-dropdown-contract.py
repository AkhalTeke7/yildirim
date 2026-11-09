#!/usr/bin/env python3
"""Source checks for click-open dropdowns and contextual spotlight treatments."""
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
markets = (ROOT / "app/src/main/assets/remote/js/views/markets.js").read_text()
css = (ROOT / "app/src/main/assets/remote/styles/dossier.css").read_text()
compose = ROOT / "app/src/main/java/com/pricealert/dossier/ui"
helper = (compose / "components/SpotlightDropdownMenuItem.kt").read_text()
for path in [
    compose / "markets/ChartModes.kt",
    compose / "checklist/ChecklistScreen.kt",
    compose / "journal/JournalScreen.kt",
    compose / "alerts/AlertScreen.kt",
]:
    assert "SpotlightDropdownMenuItem" in path.read_text(), f"missing spotlight menu style: {path.name}"
row = markets.split("function dmenuRow(", 1)[1].split("function buildDrawingMenu(", 1)[0]
assert "pointerenter" not in row and "pointerleave" not in row
assert "row.classList.toggle('open', willOpen)" in row
assert "onOutsideMenuPointer" in markets and "closeDrawingChoiceMenus" in markets
assert "event.key !== 'Escape'" in markets
assert "collectIsHoveredAsState" in helper and ".blur(blur)" in helper
assert "overscroll-behavior: contain" in css
assert "mask-image: linear-gradient(to bottom" in css
print("OK — menu triggers are click/tap-driven, choices use V3 spotlight, long lists use V5 scrolling/fades")
