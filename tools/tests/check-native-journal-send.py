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
# The Send-to-Journal sheet may route to an existing journal, but journal
# creation remains on the general Journal screens rather than this page.
assert 'creatingJournal' not in sheet and 'newJournalName' not in sheet
assert 'repository.createFolder' not in sheet and '"+ New"' not in sheet
# Note is a clean editor with a 2dp dashed outline, and the compact plus menu
# exposes both native clipboard paste and the system image picker.
assert 'OutlinedTextField(' in sheet and 'label = "Note"' not in sheet
assert 'width = 2.dp.toPx()' in sheet and 'PathEffect.dashPathEffect(' in sheet
assert 'LineIcon("plus"' in sheet and '.size(52.dp)' in sheet
assert 'Text("Paste from clipboard")' in sheet and 'Text("Choose photo")' in sheet
assert 'clipboardImageUri(context)' in sheet and 'PickVisualMedia.ImageOnly' in sheet
web = ROOT / "app/src/main/assets/remote/js/bento/flows.js"
web_css = ROOT / "app/src/main/assets/remote/styles/bento.css"
flow = web.read_text().split('export function openSendToJournalSheet', 1)[1]
css = web_css.read_text()
assert "createFolder" not in flow and "Add journal" not in flow
assert "createFolder" in (ROOT / "app/src/main/java/com/pricealert/dossier/ui/bento/BentoJournalScreen.kt").read_text()
assert "class: 'b-send-note__field'" in flow and "target.addEventListener('paste', pasteAttachment)" in flow
assert "contenteditable: 'true'" in flow and "icon('plus', 22, { bare: true })" in flow
assert "border: 2px dashed rgba(255,255,255,.42)" in css
assert ".b-send-attach {" in css and "width: 52px;" in css and "height: 52px;" in css
print("OK — journal send stays selection-only, Note and attachment controls match on web and phone")
