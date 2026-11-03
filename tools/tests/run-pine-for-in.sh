#!/usr/bin/env bash
# Pure Kotlin test; set JAVA_HOME and KOTLINC when the compiler isn't in node_modules.
set -euo pipefail
cd "$(dirname "$0")/../.."
compiler="${KOTLINC:-node_modules/kotlin-compiler/bin/kotlinc}"
jar="$(mktemp -t yildirim-pine-for-in-XXXXXX.jar)"
trap 'rm -f "$jar"' EXIT
bash "$compiler" app/src/main/java/com/pricealert/dossier/pine/*.kt tools/tests/pine-for-in/PineForInTest.kt -include-runtime -d "$jar"
"${JAVA_HOME:+$JAVA_HOME/bin/}java" -jar "$jar"
