#!/usr/bin/env bash
# Test the actual time-scale functions extracted from the Compose chart.
set -euo pipefail
cd "$(dirname "$0")/../.."
tmp="$(mktemp -d)"; trap 'rm -rf "$tmp"' EXIT
python3 - "$tmp/TimeScale.kt" <<'PY'
from pathlib import Path
import sys
s=Path('app/src/main/java/com/pricealert/dossier/ui/markets/PriceChart.kt').read_text()
a=s.index('    /** Re-anchors the time scale,'); b=s.index('    /**\n     * Dragging the price axis', a)
func=s[a:b]
a=s.index('private fun visibleCount(');b=s.index('private fun fittedRange(',a)
helpers=s[a:b].replace('private fun ', 'fun ')
Path(sys.argv[1]).write_text('package com.pricealert.dossier.ui.markets\nimport kotlin.math.ceil\nimport kotlin.math.exp\nimport kotlin.math.roundToInt\n\n'+func+'\n'+helpers)
PY
compiler="${KOTLINC:-node_modules/kotlin-compiler/bin/kotlinc}"
bash "$compiler" tools/tests/native-time-scale/TimeScaleTest.kt "$tmp/TimeScale.kt" -include-runtime -d "$tmp/test.jar"
"${JAVA_HOME:+$JAVA_HOME/bin/}java" -jar "$tmp/test.jar"
