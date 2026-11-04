#!/usr/bin/env bash
# Production AlertEngine and MarketStructure with in-memory Room/app adapters; not an Android instrumentation test.
set -euo pipefail
cd "$(dirname "$0")/../.."
tmp="$(mktemp -d)"; trap 'rm -rf "$tmp"' EXIT
compiler="${KOTLINC:-node_modules/kotlin-compiler/bin/kotlinc}"
coroutines="$(dirname "$compiler")/../lib/kotlinx-coroutines-core-jvm.jar"
bash "$compiler" -cp "$coroutines" app/src/main/java/com/pricealert/dossier/alert/{AlertEngine,AlertFactory,MarketStructure}.kt \
  tools/tests/kotlin/CandleStub.kt tools/tests/alert-engine/*.kt -include-runtime -d "$tmp/test.jar"
"${JAVA_HOME:+$JAVA_HOME/bin/}java" -cp "$tmp/test.jar:$coroutines" com.pricealert.dossier.alert.EngineTestKt
