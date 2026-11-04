#!/usr/bin/env bash
# Compile the actual drawing branch against rendering stubs; not an Android build.
set -euo pipefail
cd "$(dirname "$0")/../.."
tmp="$(mktemp -d)"; trap 'rm -rf "$tmp"' EXIT
python3 - "$tmp/Renderer.kt" <<'PY'
from pathlib import Path
import sys
s=Path('app/src/main/java/com/pricealert/dossier/ui/indicators/IndicatorRender.kt').read_text()
a=s.index('private fun DrawScope.drawTable(')
b=s.index('/** Auto-scale for a non-overlay pane',a)
s=s[a:b].replace('private fun DrawScope.drawTable(', 'fun DrawScope.testDrawTable(', 1)
Path(sys.argv[1]).write_text('package test\nimport com.pricealert.dossier.pine.*\n'+s)
PY
compiler="${KOTLINC:-node_modules/kotlin-compiler/bin/kotlinc}"
bash "$compiler" app/src/main/java/com/pricealert/dossier/pine/PineModels.kt app/src/main/java/com/pricealert/dossier/pine/PineTableLayout.kt tools/tests/native-pine-table/TableRenderTest.kt "$tmp/Renderer.kt" -include-runtime -d "$tmp/test.jar"
"${JAVA_HOME:+$JAVA_HOME/bin/}java" -jar "$tmp/test.jar"
