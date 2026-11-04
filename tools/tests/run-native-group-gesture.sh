#!/usr/bin/env bash
# Compiles the production multi-selection and group drag block with pointer stubs.
set -euo pipefail
cd "$(dirname "$0")/../.."
tmp="$(mktemp -d)"; trap 'rm -rf "$tmp"' EXIT
python3 - "$tmp/Production.kt" <<'PY'
from pathlib import Path
import sys
source = Path('app/src/main/java/com/pricealert/dossier/ui/markets/PriceChart.kt').read_text()
start = source.index('// In add/remove mode a tap toggles an entire group as one unit.')
end = source.index('val hit = if (handle != null) selected else hitTest(down.position, box)', start)
block = source[start:end]
Path(sys.argv[1]).write_text('''package com.pricealert.dossier.ui.markets
fun exerciseGroupGesture(drawingsState: List<ChartDrawing>, multiSelectState: Boolean, resize: Boolean = false) {
    val box = Box()
    val down = Change(1, Position(0f, 0f), true, false)
    val handle: Pair<String, Position>? = null
    val selected = drawingsState.firstOrNull()
    val groupHandle: Pair<String, Position>? = if (resize) "group-right" to Position(0f, 0f) else null
    val frame: Frame? = if (resize) Frame() else null
    val selectedIdsState = emptySet<String>()
    val viewConfiguration = Config()
    var crosshair: Position? = null
    fun hitTest(position: Position, box: Box): ChartDrawing? = drawingsState.firstOrNull()
    awaitEachGesture {
''' + block + '''
    }
}
''')
PY
compiler="${KOTLINC:-node_modules/kotlin-compiler/bin/kotlinc}"
bash "$compiler" tools/tests/native-group-gesture/GroupGestureTest.kt "$tmp/Production.kt" -include-runtime -d "$tmp/test.jar"
"${JAVA_HOME:+$JAVA_HOME/bin/}java" -jar "$tmp/test.jar"
