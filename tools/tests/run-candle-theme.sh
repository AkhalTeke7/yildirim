#!/usr/bin/env bash
# Test the real preset definitions and CandleAppearance on the JVM with a JSON compile stub.
set -euo pipefail
cd "$(dirname "$0")/../.."
tmp="$(mktemp -d)"; trap 'rm -rf "$tmp"' EXIT
python3 - "$tmp/Themes.kt" <<'PY'
from pathlib import Path
import sys
s=Path('app/src/main/java/com/pricealert/dossier/ui/markets/ChartStyle.kt').read_text()
s=s[s.index('/** A selectable bull/bear'):s.index('/** Tools offered')]
Path(sys.argv[1]).write_text('package com.pricealert.dossier.ui.markets\nimport com.pricealert.dossier.data.CandleAppearance\n'+s)
PY
compiler="${KOTLINC:-node_modules/kotlin-compiler/bin/kotlinc}"
bash "$compiler" app/src/main/java/com/pricealert/dossier/data/CandleAppearance.kt tools/tests/candle-theme/*.kt "$tmp/Themes.kt" -include-runtime -d "$tmp/test.jar"
"${JAVA_HOME:+$JAVA_HOME/bin/}java" -jar "$tmp/test.jar"
