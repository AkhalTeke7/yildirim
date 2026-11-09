#!/usr/bin/env python3
"""Keep phone journal strategy choice and position geometry aligned with web."""
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
java = ROOT / "app/src/main/java/com/pricealert/dossier"
renderer = (java / "journal/JournalChartRenderer.kt").read_text()
capture = (java / "journal/JournalCaptureService.kt").read_text()
sheet = (java / "ui/journal/SendToJournalSheet.kt").read_text()
assert "val boxLeft = min(anchor1X, anchor2X)" in renderer
assert "val boxRight = max(anchor1X, anchor2X)" in renderer
assert "canvas.drawRect(boxLeft, min(entryY, targetY), boxRight, max(entryY, targetY), paint)" in renderer
assert "canvas.drawRect(boxLeft, min(entryY, stopY), boxRight, max(entryY, stopY), paint)" in renderer
assert "canvas.drawLine(boxLeft, entryY, boxRight, entryY, paint)" in renderer
assert "canvas.drawRect(plot.left, min(entryY, targetY), plot.right, max(entryY, targetY), paint)" not in renderer
assert "val strategies = capture.strategies.filter { it.isNotBlank() }\n            .ifEmpty { DEFAULT_JOURNAL_STRATEGIES.take(1) }" in capture
assert "repository.strategiesOnce().map { it.name }" not in capture
assert 'if (selected.isEmpty()) {\n                                    strategyError = "Choose at least one strategy before sending."' in sheet
assert 'Text(strategyError, color = palette.red' in sheet
print("OK — phone journal requires explicit strategy and position zones stay within their time anchors")
