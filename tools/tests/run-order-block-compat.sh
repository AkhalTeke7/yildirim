#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/../.."
compiler="${KOTLINC:-node_modules/kotlin-compiler/bin/kotlinc}"
jar="$(mktemp -t yildirim-ob-compat-XXXXXX.jar)"
trap 'rm -f "$jar"' EXIT
bash "$compiler" tools/tests/indicator-scope/RoomStub.kt app/src/main/java/com/pricealert/dossier/data/db/IndicatorEntities.kt app/src/main/java/com/pricealert/dossier/data/indicators/OrderBlockCompatibility.kt app/src/main/java/com/pricealert/dossier/pine/*.kt tools/tests/order-block-compat/CompatibilityTest.kt -cp "$(dirname "$compiler")/../lib/kotlinx-coroutines-core-jvm.jar" -include-runtime -d "$jar"
"${JAVA_HOME:+$JAVA_HOME/bin/}java" -jar "$jar"
