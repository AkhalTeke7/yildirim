#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/../.."
tmp="$(mktemp -d)"; trap 'rm -rf "$tmp"' EXIT
compiler="${KOTLINC:-node_modules/kotlin-compiler/bin/kotlinc}"
bash "$compiler" tools/tests/histdata-protocol/Candle.kt app/src/main/java/com/pricealert/dossier/backtest/SimulatedPosition.kt tools/tests/histdata-parity/SimulationParity.kt -include-runtime -d "$tmp/test.jar"
"${JAVA_HOME:+$JAVA_HOME/bin/}java" -jar "$tmp/test.jar" > "$tmp/results"
node --experimental-default-type=module tools/tests/histdata-parity/check.mjs "$tmp/results"
