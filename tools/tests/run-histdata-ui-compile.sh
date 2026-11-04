#!/usr/bin/env bash
# Compiles actual Kotlin with minimal Android/Compose stubs; not an Android build.
set -euo pipefail
cd "$(dirname "$0")/../.."
tmp="$(mktemp -d)"; trap 'rm -rf "$tmp"' EXIT
compiler="${KOTLINC:-node_modules/kotlin-compiler/bin/kotlinc}"
lib="$(dirname "$compiler")/../lib/kotlinx-coroutines-core-jvm.jar"
bash "$compiler" -nowarn -cp "$lib" tools/tests/histdata-android-stubs/*.kt tools/tests/histdata-protocol/Candle.kt app/src/main/java/com/pricealert/dossier/backtest/*.kt app/src/main/java/com/pricealert/dossier/ui/markets/HistoricalBacktest.kt -d "$tmp/out.jar"
echo 'OK — historical download, storage and replay UI compile against JVM stubs (not Android)'
