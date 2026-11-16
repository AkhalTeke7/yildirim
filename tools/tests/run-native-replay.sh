#!/usr/bin/env bash
# Compiles the production replay state against JVM fakes; not an Android build.
set -euo pipefail
cd "$(dirname "$0")/../.."
tmp="$(mktemp -d)"; trap 'rm -rf "$tmp"' EXIT
compiler="${KOTLINC:-node_modules/kotlin-compiler/bin/kotlinc}"
lib="$(dirname "$compiler")/../lib/kotlinx-coroutines-core-jvm.jar"
bash "$compiler" -nowarn -cp "$lib" \
  tools/tests/native-replay/*.kt tools/tests/native-replay-ui/*.kt tools/tests/histdata-android-stubs/{Android,Platform}.kt \
  tools/tests/history-route/{Candle,Journal}.kt \
  app/src/main/java/com/pricealert/dossier/data/local/ChartTimeframes.kt \
  app/src/main/java/com/pricealert/dossier/backtest/{ReplayClock,ReplayAggregation,SimulatedPosition,HistDataImport}.kt \
  app/src/main/java/com/pricealert/dossier/ui/markets/{ChartReplay,ReplayOverlay,BentoReplayStartSheet}.kt \
  -include-runtime -d "$tmp/test.jar"
"${JAVA_HOME:+$JAVA_HOME/bin/}java" -cp "$tmp/test.jar:$lib" com.pricealert.dossier.ui.markets.ReplayTestKt
