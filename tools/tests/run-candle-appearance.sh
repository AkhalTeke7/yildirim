#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/../.."
: "${JSON_CLASSES:?Set JSON_CLASSES to a directory or jar containing org.json}"
tmp="$(mktemp -d)"; trap 'rm -rf "$tmp"' EXIT
compiler="${KOTLINC:-node_modules/kotlin-compiler/bin/kotlinc}"
bash "$compiler" -cp "$JSON_CLASSES" app/src/main/java/com/pricealert/dossier/data/CandleAppearance.kt tools/tests/candle-appearance/CandleAppearanceTest.kt -include-runtime -d "$tmp/test.jar"
"${JAVA_HOME:+$JAVA_HOME/bin/}java" -cp "$tmp/test.jar:$JSON_CLASSES" CandleAppearanceTestKt
