#!/usr/bin/env python3
"""Pin the receiver contract behind #153's failed Android compilation.

DossierCard accepts a receiverless composable. CardSurfaceShell's slots require
ColumnScope, so the Classic branch must provide an explicit Column inside the
card. The real Compose compiler in CI remains the authoritative build check.
"""
from pathlib import Path
import re

ROOT = Path(__file__).resolve().parents[2]
UI = ROOT / "app/src/main/java/com/pricealert/dossier/ui"
markets = (UI / "markets/MarketsScreen.kt").read_text(encoding="utf-8")
components = (UI / "components/DossierComponents.kt").read_text(encoding="utf-8")
shell = markets.split("private fun CardSurfaceShell(", 1)[1].split(
    "private fun MarketCard(", 1
)[0]

assert "content: @Composable () -> Unit" in components.split("fun DossierCard(", 1)[1].split(
    ") {", 1
)[0], "Review this guard if DossierCard's receiver contract changes"
for slot in ("topControls", "plotControls"):
    assert f"{slot}: @Composable ColumnScope.() -> Unit" in shell

# Ignore comments, then pin both slot calls inside the Classic branch's Column.
shell = re.sub(r"//[^\n]*", "", shell)
assert re.search(
    r"DossierCard\(modifier = Modifier\.fillMaxWidth\(\)\)\s*\{\s*"
    r"Column\(Modifier\.fillMaxWidth\(\)\)\s*\{\s*"
    r"topControls\(\)\s*Spacer\(Modifier\.height\(8\.dp\)\)\s*"
    r"plotControls\(\)\s*\}",
    shell,
), "Classic chart slots need an explicit ColumnScope inside receiverless DossierCard"
print("OK - Classic chart card supplies ColumnScope to both control slots")
