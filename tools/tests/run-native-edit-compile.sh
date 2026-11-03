#!/usr/bin/env bash
# Compiles the real selection/edit gesture block with Kotlin/JVM and pointer stubs.
# This tests nullability and control flow, not Compose or an Android device.
set -euo pipefail
cd "$(dirname "$0")/../.."
tmp="$(mktemp -d)"; trap 'rm -rf "$tmp"' EXIT
python3 - "$tmp/ProductionGesture.kt" <<'PY'
from pathlib import Path
import sys
source = Path('app/src/main/java/com/pricealert/dossier/ui/markets/PriceChart.kt').read_text()
start = source.index('val hit = if (handle != null) selected else hitTest(down.position, box)')
end = source.index('if (selected != null) selectDrawingState(null)', start) + len('if (selected != null) selectDrawingState(null)')
block = source[start:end]
Path(sys.argv[1]).write_text('''package com.pricealert.dossier.ui.markets
fun exerciseProductionGesture(selected: ChartDrawing?) {
    val box = Box()
    val down = Change(1, Position(0f, 0f), true, false)
    val handle: Pair<String, Position>? = null
    val viewConfiguration = Config()
    var crosshair: Position? = null
    fun hitTest(position: Position, box: Box): ChartDrawing? = selected
    awaitEachGesture {
''' + block + '''
    }
}
''')
PY
compiler="${KOTLINC:-node_modules/kotlin-compiler/bin/kotlinc}"
bash "$compiler" tools/tests/native-edit-compile/NativeEditCompileTest.kt "$tmp/ProductionGesture.kt" -include-runtime -d "$tmp/test.jar"
"${JAVA_HOME:+$JAVA_HOME/bin/}java" -jar "$tmp/test.jar"
