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
assert "d.tool === 'text'" in chart[chart.index("function hitTest("):chart.index("return best;", chart.index("function hitTest("))]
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
print("OK — Text is one-shot, draggable, Persian RTL, and has a non-alert font/color toolbar")
