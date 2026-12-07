#!/usr/bin/env python3
"""Text tool should be one-shot, moveable, Persian-friendly and directly styleable."""
from pathlib import Path
ROOT = Path(__file__).resolve().parents[2]
chart = (ROOT / "app/src/main/assets/remote/js/chart.js").read_text()
menu = (ROOT / "app/src/main/assets/remote/js/views/markets.js").read_text()
styles = (ROOT / "app/src/main/assets/remote/styles/dossier.css").read_text()
assert "const resetTextTool = () =>" in chart
assert "onToolChange?.('none')" in chart[chart.index("const resetTextTool = () =>"):chart.index("if (tool !== 'none')", chart.index("const resetTextTool = () =>"))]
assert "setSelection([drawing.id], drawing.id, 'draw')" in chart
hit_test_start = chart.index("function hitTest(")
hit_test_marker = "return returnStack ? candidates : best;"
hit_test_end = chart.index(hit_test_marker, hit_test_start) + len(hit_test_marker)
hit_test = chart[hit_test_start:hit_test_end]
assert "d.tool === 'text'" in hit_test and "returnStack ? candidates : best" in hit_test
assert "return [{ part: 'move'" in chart
assert "TEXT_FONTS.includes(drawing?.fontFamily) ? drawing.fontFamily : 'Vazirmatn'" in chart
assert "ctx.direction = rtl ? 'rtl' : 'ltr'" in chart
assert "setSelectedText(text)" in chart
for field in ("Font family", "Font size", "Font style", "Edit text", "Text color"):
    assert field in menu
assert "Vazirmatn" in menu
text_menu = menu.split("if (single && drawing.tool === 'text') {", 1)[1].split("// Equilibrium line", 1)[0]
assert "label: 'Font family'" in text_menu
assert "label: 'Font size'" in text_menu
assert "label: 'Font style'" in text_menu
assert "Alert" not in text_menu and "alert" not in text_menu.lower()
assert "font-family: 'Vazirmatn'" in styles

# The note is typed in the chart's own editor card, never in a browser prompt:
# `window.prompt` blocks the page, ignores the theme and cannot style the note.
editor = (ROOT / "app/src/main/assets/remote/js/drawing/text-editor.js").read_text()
assert "window.prompt" not in chart, "the text tool must not fall back to a browser prompt"
assert "from './drawing/text-editor.js'" in chart and "createTextEditor(" in chart
assert "export function createTextEditor(" in editor
assert "export const TEXT_NOTE_LIMIT = 160" in editor
# The editor stays a leaf module: no component kit, no view code.
assert "import " not in editor, "drawing/text-editor.js must not import other dashboard modules"
assert ".chart-text-editor {" in styles
# "Edit text" reopens that same card on the stored note instead of a modal.
assert "editText(id)" in chart
edit_text = menu.split("const editDrawingText = () => {", 1)[1].split("const editPosition", 1)[0]
assert ".editText(id)" in edit_text and "modal(" not in edit_text
print("OK — Text is one-shot, typed in its own editor, draggable, Persian RTL, and has a non-alert font/color toolbar")
