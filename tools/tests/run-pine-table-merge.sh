#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/../.."
compiler="${KOTLINC:-node_modules/kotlin-compiler/bin/kotlinc}"
jar="$(mktemp -t yildirim-pine-table-XXXXXX.jar)"
trap 'rm -f "$jar"' EXIT
bash "$compiler" app/src/main/java/com/pricealert/dossier/pine/*.kt tools/tests/pine-table-merge/PineTableMergeTest.kt -include-runtime -d "$jar"
"${JAVA_HOME:+$JAVA_HOME/bin/}java" -jar "$jar"
