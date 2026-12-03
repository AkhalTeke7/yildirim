#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/../.."
tmp="$(mktemp -d)"; trap 'rm -rf "$tmp"' EXIT
bash "${KOTLINC:-node_modules/kotlin-compiler/bin/kotlinc}" tools/tests/journal-position-native/*.kt \
  app/src/main/java/com/pricealert/dossier/ui/markets/PositionTrace.kt \
  app/src/main/java/com/pricealert/dossier/data/journal/JournalPositionBoxes.kt \
  app/src/main/java/com/pricealert/dossier/journal/JournalPositionVerdict.kt \
  -include-runtime -d "$tmp/test.jar"
"${JAVA_HOME:+$JAVA_HOME/bin/}java" -jar "$tmp/test.jar"
