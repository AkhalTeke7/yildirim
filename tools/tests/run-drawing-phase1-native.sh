#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/../.."
tmp="$(mktemp -d)"; trap 'rm -rf "$tmp"' EXIT
compiler="${KOTLINC:-node_modules/kotlin-compiler/bin/kotlinc}"
bash "$compiler" tools/tests/drawing-phase1/NativeDrawingPhase1Test.kt \
  app/src/main/java/com/pricealert/dossier/ui/markets/ChartDrawingEditing.kt \
  app/src/main/java/com/pricealert/dossier/ui/markets/DrawingGroups.kt \
  app/src/main/java/com/pricealert/dossier/ui/markets/DrawingHistory.kt \
  app/src/main/java/com/pricealert/dossier/ui/markets/DrawingTime.kt -include-runtime -d "$tmp/test.jar"
"${JAVA_HOME:+$JAVA_HOME/bin/}java" -jar "$tmp/test.jar"
