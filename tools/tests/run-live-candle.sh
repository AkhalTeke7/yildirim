#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/../.."
compiler="${KOTLINC:-node_modules/kotlin-compiler/bin/kotlinc}"
jar="$(mktemp -t yildirim-live-candle-XXXXXX.jar)"
trap 'rm -f "$jar"' EXIT
bash "$compiler" app/src/main/java/com/pricealert/dossier/ui/markets/LiveCandleTransition.kt \
  tools/tests/live-candle/LiveCandleTransitionTest.kt -include-runtime -d "$jar"
"${JAVA_HOME:+$JAVA_HOME/bin/}java" -jar "$jar"
