#!/usr/bin/env bash
# JSON_CLASSES points to compiled org.json; Android supplies it at runtime.
set -euo pipefail
cd "$(dirname "$0")/../.."
: "${JSON_CLASSES:?Set JSON_CLASSES to a directory or jar containing org.json}"
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT
# ChartStyle's drawing model has no Compose dependencies; extract it unchanged
# so its production JSON codec is exercised on the JVM without an Android SDK.
python3 - "$tmp/Model.kt" <<'PY'
from pathlib import Path
import sys
s=Path('app/src/main/java/com/pricealert/dossier/ui/markets/ChartStyle.kt').read_text()
model=s[s.index('enum class DrawingTool'):s.index('/**\n * One chart surface:')]
Path(sys.argv[1]).write_text('package com.pricealert.dossier.ui.markets\nimport org.json.JSONArray\nimport org.json.JSONObject\n\n'+model)
PY
compiler="${KOTLINC:-node_modules/kotlin-compiler/bin/kotlinc}"
bash "$compiler" -cp "$JSON_CLASSES" "$tmp/Model.kt" app/src/main/java/com/pricealert/dossier/ui/markets/ChartDrawingEditing.kt tools/tests/drawing-edit/DrawingEditTest.kt -include-runtime -d "$tmp/test.jar"
"${JAVA_HOME:+$JAVA_HOME/bin/}java" -cp "$tmp/test.jar:$JSON_CLASSES" com.pricealert.dossier.ui.markets.DrawingEditTestKt
