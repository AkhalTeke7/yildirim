#!/usr/bin/env bash
# Compile the real PriceChart placement builder with a small Kotlin/JVM model.
set -euo pipefail
cd "$(dirname "$0")/../.."
tmp="$(mktemp -d)"; trap 'rm -rf "$tmp"' EXIT
python3 - "$tmp/ProductionPositionPlacement.kt" <<'PY'
from pathlib import Path
import sys
source = Path('app/src/main/java/com/pricealert/dossier/ui/markets/PriceChart.kt').read_text()
start = source.index('    fun buildDrawing(kind: DrawingTool')
end = source.index('    /** Nearest drawing', start)
builder = source[start:end]
# Guard the real touch gesture around the extracted builder; this is not a Compose device test.
gesture = source[source.index('                    if (tool != DrawingTool.NONE) {'):source.index('                    // Tap a drawing to select it;')]
assert '|| isPosition(tool)' in gesture
assert 'completed && !multiTouch' in gesture
assert 'if (isPosition(current.tool) && !moved) current = buildDrawing(tool, downPoint, downPoint)' in gesture
assert 'current.copy(t2 = current.t1 + intervalMs.coerceAtLeast(1L) * 10)' in gesture
assert 'toolChangeState(DrawingTool.NONE)' in gesture
Path(sys.argv[1]).write_text('''package com.pricealert.dossier.ui.markets
private fun drawingId() = "test-id"
private fun activeRange() = 0.0 to 40.0
''' + builder + '''
fun main() {
    val entry = 1000L to 100.0
    val l = buildDrawing(DrawingTool.LONG, entry, 2000L to 95.0)
    check(l.p1 == 100.0 && l.p2 == 105.0 && l.stopPrice == 95.0 && l.t2 == 2000L)
    val s = buildDrawing(DrawingTool.SHORT, entry, 2000L to 105.0)
    check(s.p1 == 100.0 && s.p2 == 95.0 && s.stopPrice == 105.0)
    val flat = buildDrawing(DrawingTool.LONG, entry, entry)
    check(flat.p2 == 102.0 && flat.stopPrice == 98.0 && flat.t1 == flat.t2)
    val flatShort = buildDrawing(DrawingTool.SHORT, entry, entry)
    check(flatShort.p2 == 98.0 && flatShort.stopPrice == 102.0)
    println("OK — production native position placement builder")
}
''')
PY
# Reuse the phase-1 model stub without its executable main.
sed '/^fun main()/,$d' tools/tests/drawing-phase1/NativeDrawingPhase1Test.kt > "$tmp/Model.kt"
compiler="${KOTLINC:-node_modules/kotlin-compiler/bin/kotlinc}"
bash "$compiler" "$tmp/Model.kt" "$tmp/ProductionPositionPlacement.kt" \
  app/src/main/java/com/pricealert/dossier/ui/markets/ChartDrawingEditing.kt -include-runtime -d "$tmp/test.jar"
"${JAVA_HOME:+$JAVA_HOME/bin/}java" -jar "$tmp/test.jar"
