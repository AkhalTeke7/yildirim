#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/../.."
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT
# Compile the actual shared geometry functions with a tiny Offset stand-in. This
# tests extended-line math and the Fibonacci 100% -> 0% placement on the JVM;
# it is not a substitute for an Android UI test.
python3 - "$tmp/Geometry.kt" <<'PY'
import sys
from pathlib import Path
s = Path('app/src/main/java/com/pricealert/dossier/ui/markets/PriceChart.kt').read_text()
start = s.index('private val FIB_LEVELS')
end = s.index('/** Distance from a tap', start)
s = s[start:end].replace('private val FIB_LEVELS', 'val FIB_LEVELS').replace('private fun extendedDrawingEnds', 'fun extendedDrawingEnds')
Path(sys.argv[1]).write_text('package com.pricealert.dossier.ui.markets\n\n' + s)
PY
compiler="${KOTLINC:-node_modules/kotlin-compiler/bin/kotlinc}"
bash "$compiler" tools/tests/native-drawing/*.kt "$tmp/Geometry.kt" -include-runtime -d "$tmp/test.jar"
"${JAVA_HOME:+$JAVA_HOME/bin/}java" -jar "$tmp/test.jar"
