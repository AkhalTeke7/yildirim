#!/usr/bin/env bash
# Pure Kotlin test; no Android SDK is required. Set JAVA_HOME/KOTLINC if needed.
set -euo pipefail
cd "$(dirname "$0")/../.."
compiler="${KOTLINC:-node_modules/kotlin-compiler/bin/kotlinc}"
jar="$(mktemp -t yildirim-pine-inputs-XXXXXX.jar)"
trap 'rm -f "$jar"' EXIT
bash "$compiler" app/src/main/java/com/pricealert/dossier/pine/*.kt tools/tests/pine-input-discovery/PineInputDiscoveryTest.kt -include-runtime -d "$jar"
"${JAVA_HOME:+$JAVA_HOME/bin/}java" -jar "$jar"
