#!/usr/bin/env bash
# Compile the actual position drawing branch with small JVM drawing stubs.
set -euo pipefail
cd "$(dirname "$0")/../.."
tmp="$(mktemp -d)"; trap 'rm -rf "$tmp"' EXIT
python3 - "$tmp/PositionRender.kt" <<'PY'
from pathlib import Path
import sys
s=Path('app/src/main/java/com/pricealert/dossier/ui/markets/PriceChart.kt').read_text()
a=s.index('        DrawingTool.LONG, DrawingTool.SHORT -> {\n            val stop = drawing.stopPrice ?: return')
b=s.index('        DrawingTool.ELLIPSE -> {',a)
branch=s[a:b]
Path(sys.argv[1]).write_text('''package com.pricealert.dossier.ui.markets
import java.util.Locale
import kotlin.math.abs
internal fun renderPosition(drawing: ChartDrawing, selected: Boolean, trace: PositionTrace?, visualPrice: Double?) {
    fun xOf(t: Long) = t.toFloat() / 10f
    fun yOf(p: Double) = p.toFloat()
    val color = Color(0xff888888); val drawingColor = color; val stroke = 1f; val pricePrecision = 2
    val rewardDefault = Color(0xff22a86d); val riskDefault = Color(0xffe34f57)
    val chartFurniture = Color(0xff0b0e14)
    val plotLeft = 0f; val plotRight = 600f; val plotTop = 0f; val plotBottom = 400f
    fun onColorArgb(background: Color): Int =
        if (background.argb == 0xff22a86d.toLong() || background.argb == 0xffe34f57.toLong()) 0xFFFFFFFF.toInt() else 0xFF0B0E14.toInt()
    when (drawing.tool) {
''' + branch + '''
    }
}
''')
PY
compiler="${KOTLINC:-node_modules/kotlin-compiler/bin/kotlinc}"
bash "$compiler" tools/tests/native-position-trace/Candle.kt tools/tests/native-position-render/AndroidGraphics.kt \
  tools/tests/native-position-render/NativePositionRenderTest.kt \
  app/src/main/java/com/pricealert/dossier/ui/markets/PositionTrace.kt "$tmp/PositionRender.kt" -include-runtime -d "$tmp/test.jar"
"${JAVA_HOME:+$JAVA_HOME/bin/}java" -jar "$tmp/test.jar"
