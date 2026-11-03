#!/usr/bin/env bash
# Pure Kotlin tests; point JAVA_HOME at a JRE and install kotlin-compiler as a local dev dependency.
set -euo pipefail
cd "$(dirname "$0")/../.."
compiler="${KOTLINC:-node_modules/kotlin-compiler/bin/kotlinc}"
jar="$(mktemp -t yildirim-structure-XXXXXX.jar)"
trap 'rm -f "$jar"' EXIT
bash "$compiler" app/src/main/java/com/pricealert/dossier/pine/*.kt \
  app/src/main/java/com/pricealert/dossier/alert/MarketStructure.kt \
  tools/tests/kotlin/*.kt -include-runtime -d "$jar"
"${JAVA_HOME:+$JAVA_HOME/bin/}java" -jar "$jar"
