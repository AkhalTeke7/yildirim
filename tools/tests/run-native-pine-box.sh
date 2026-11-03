#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/../.."
tmp="$(mktemp -d)"; trap 'rm -rf "$tmp"' EXIT
python3 - "$tmp/Renderer.kt" <<'PY'
from pathlib import Path
import sys
s=Path('app/src/main/java/com/pricealert/dossier/ui/indicators/IndicatorRender.kt').read_text()
a=s.index('private fun DrawScope.drawBox('); b=s.index('private fun DrawScope.drawHLine(',a)
s=s[a:b].replace('private fun DrawScope.drawBox(', 'fun DrawScope.testDrawBox(',1)
Path(sys.argv[1]).write_text('package test\nimport com.pricealert.dossier.pine.PineBox\n'+s)
PY
compiler="${KOTLINC:-node_modules/kotlin-compiler/bin/kotlinc}"
bash "$compiler" app/src/main/java/com/pricealert/dossier/pine/PineModels.kt tools/tests/order-block-script/render/RenderTest.kt "$tmp/Renderer.kt" -include-runtime -d "$tmp/test.jar"
"${JAVA_HOME:+$JAVA_HOME/bin/}java" -jar "$tmp/test.jar"
