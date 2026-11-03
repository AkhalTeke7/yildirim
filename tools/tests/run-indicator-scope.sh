#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/../.."
compiler="${KOTLINC:-node_modules/kotlin-compiler/bin/kotlinc}"
coroutines="$(dirname "$compiler")/../lib/kotlinx-coroutines-core-jvm.jar"
jar="$(mktemp -t yildirim-indicators-XXXXXX.jar)"
trap 'rm -f "$jar"' EXIT
bash "$compiler" -cp "$coroutines" \
  tools/tests/indicator-scope/*.kt \
  app/src/main/java/com/pricealert/dossier/data/db/IndicatorEntities.kt \
  app/src/main/java/com/pricealert/dossier/data/indicators/IndicatorStore.kt \
  app/src/main/java/com/pricealert/dossier/data/indicators/IndicatorScopeMigration.kt \
  app/src/main/java/com/pricealert/dossier/data/indicators/OrderBlockCompatibility.kt \
  -include-runtime -d "$jar"
"${JAVA_HOME:+$JAVA_HOME/bin/}java" -cp "$jar:$coroutines" com.pricealert.dossier.data.indicators.ScopeTestKt
