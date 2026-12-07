#!/usr/bin/env python3
"""Guards for rectangle outline and midline styles across chart renderers."""
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
chart = (ROOT / "app/src/main/assets/remote/js/chart.js").read_text()
markets = (ROOT / "app/src/main/assets/remote/js/views/markets.js").read_text()
native = (ROOT / "app/src/main/java/com/pricealert/dossier/ui/markets/PriceChart.kt").read_text()
journal = (ROOT / "app/src/main/java/com/pricealert/dossier/journal/JournalChartRenderer.kt").read_text()
rect = chart.split("case 'rect':", 1)[1].split("case 'ellipse':", 1)[0]
assert "ctx.setLineDash(dashOf(d.dash))" in rect
assert "ctx.strokeRect(" in rect
assert "ctx.setLineDash([])" in rect
assert "ctx.setLineDash(midLineDash(d.midLine))" in rect
assert "ctx.lineCap = d.midLine === 'dot' ? 'round' : 'butt'" in rect
assert "return value === 'dot' ? [1, 4] : value === 'dash' ? [8, 6]" in chart
assert "supportsDashStyle = selection.some((item) => !['brush', 'ellipse', 'text'].includes(item.tool))" in markets

native_rect = native.split("DrawingTool.RECT -> {", 1)[1].split("else -> Unit", 1)[0]
assert "style = androidx.compose.ui.graphics.drawscope.Stroke(width = stroke, pathEffect = dash)" in native_rect
assert '"dot" -> PathEffect.dashPathEffect(floatArrayOf(1.dp.toPx(), 4.dp.toPx()))' in native_rect
assert '"dash" -> PathEffect.dashPathEffect(floatArrayOf(8.dp.toPx(), 6.dp.toPx()))' in native_rect
assert 'cap = if (isDot) StrokeCap.Round else StrokeCap.Butt' in native_rect

journal_rect = journal.split("DrawingTool.RECT -> {", 1)[1].split("else -> Unit", 1)[0]
assert "strokeOn(drawing, 0.85f)" in journal_rect
assert '"dot" -> DashPathEffect(floatArrayOf(1f, 4f), 0f)' in journal_rect
assert '"dash" -> DashPathEffect(floatArrayOf(8f, 6f), 0f)' in journal_rect
assert 'paint.strokeCap = if (style == "dot") Paint.Cap.ROUND else Paint.Cap.BUTT' in journal_rect
print("OK — rectangle midline dot/dash styles stay distinct on web, Android and journal renders")
