#!/usr/bin/env python3
"""Native source wiring guard; an Android device test is still required."""
from pathlib import Path
root = Path(__file__).resolve().parents[2]
source = (root / 'app/src/main/java/com/pricealert/dossier/ui/markets/PriceChart.kt').read_text(encoding="utf-8")
alert = source.split('// ── Alert line (placed from the panel or by dragging)', 1)[1].split('// ──', 1)[0]
assert 'val alertColor = Color.Black' in alert
assert 'color = alertColor' in alert and 'chipPaint.color = onColorArgb(alertColor)' in alert
print('OK — native alert placement line and price chip are black with contrasting label')
