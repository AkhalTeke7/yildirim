#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/../.."
tmp="$(mktemp -d)"; trap 'rm -rf "$tmp"' EXIT
compiler="${KOTLINC:-node_modules/kotlin-compiler/bin/kotlinc}"
bash "$compiler" app/src/main/java/com/pricealert/dossier/ui/markets/ChartViewportRecovery.kt tools/tests/native-chart-viewport/ChartViewportTest.kt -include-runtime -d "$tmp/test.jar"
java -jar "$tmp/test.jar"
