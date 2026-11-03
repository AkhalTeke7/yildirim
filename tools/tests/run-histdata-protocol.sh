#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/../.."
tmp="$(mktemp -d)"; trap 'rm -rf "$tmp"' EXIT
compiler="${KOTLINC:-node_modules/kotlin-compiler/bin/kotlinc}"
bash "$compiler" tools/tests/histdata-protocol/*.kt app/src/main/java/com/pricealert/dossier/backtest/HistDataProtocol.kt app/src/main/java/com/pricealert/dossier/backtest/HistDataDownload.kt app/src/main/java/com/pricealert/dossier/backtest/HistDataRetry.kt app/src/main/java/com/pricealert/dossier/backtest/HistDataImport.kt app/src/main/java/com/pricealert/dossier/backtest/ReplayAggregation.kt -include-runtime -d "$tmp/test.jar"
"${JAVA_HOME:+$JAVA_HOME/bin/}java" -jar "$tmp/test.jar" HISTDATA_COM_NT_EURUSD_M12000.zip
