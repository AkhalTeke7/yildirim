#!/usr/bin/env bash
# Runs the production session clock on a JVM; no Android or Compose dependencies.
set -euo pipefail
cd "$(dirname "$0")/../.."
tmp="$(mktemp -d)"; trap 'rm -rf "$tmp"' EXIT
compiler="${KOTLINC:-node_modules/kotlin-compiler/bin/kotlinc}"
bash "$compiler" -nowarn \
  app/src/main/java/com/pricealert/dossier/data/sessions/MarketSessions.kt \
  tools/tests/sessions/MarketSessionsTest.kt -include-runtime -d "$tmp/test.jar"
"${JAVA_HOME:+$JAVA_HOME/bin/}java" -jar "$tmp/test.jar"
