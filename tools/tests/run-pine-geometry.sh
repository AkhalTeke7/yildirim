#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/../.."
tmp="$(mktemp -d)"; trap 'rm -rf "$tmp"' EXIT
python3 - "$tmp/Geometry.kt" <<'PY'
from pathlib import Path
import sys
s=Path('app/src/main/java/com/pricealert/dossier/ui/indicators/IndicatorRender.kt').read_text()
a=s.index('internal class PlotGeometry(')
b=s.index('private fun Color.of(',a)
Path(sys.argv[1]).write_text('package test\n'+s[a:b])
PY
compiler="${KOTLINC:-node_modules/kotlin-compiler/bin/kotlinc}"
bash "$compiler" tools/tests/order-block-script/geometry/GeometryTest.kt "$tmp/Geometry.kt" -include-runtime -d "$tmp/test.jar"
"${JAVA_HOME:+$JAVA_HOME/bin/}java" -jar "$tmp/test.jar"
