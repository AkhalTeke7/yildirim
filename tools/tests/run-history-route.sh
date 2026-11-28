#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/../.."
tmp="$(mktemp -d)"; trap 'rm -rf "$tmp"' EXIT
python3 - "$tmp/Route.kt" <<'PY'
from pathlib import Path
import sys
s=Path('app/src/main/java/com/pricealert/dossier/remote/FeatureRoutes.kt').read_text()
a=s.index('        /** Historical data remains in the phone')
b=s.index('        /** The watchlist:',a)
Path(sys.argv[1]).write_text('''package com.pricealert.dossier.remote
import io.ktor.server.routing.*
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.*
import com.pricealert.dossier.backtest.*
import com.pricealert.dossier.data.local.Candle
import com.pricealert.dossier.data.journal.JournalResolver
import java.io.File
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset
import java.net.SocketTimeoutException
import java.util.concurrent.ConcurrentHashMap
private val historyDownloadMutex=Mutex()
private val historyDownloadProgress=ConcurrentHashMap<String,String>()
private val historyDownloadStops=ConcurrentHashMap.newKeySet<String>()
private class HistoryDownloadCancelled:Exception("History download cancelled")
private const val MAX_REPLAY_BURST=240
private const val MAX_REPLAY_BURST_BARS=2000
fun Route.testHistoryRoutes(deps:ServerDeps) {
''' + s[a:b] + '\n}\n')
PY
compiler="${KOTLINC:-node_modules/kotlin-compiler/bin/kotlinc}"
lib="$(dirname "$compiler")/../lib/kotlinx-coroutines-core-jvm.jar"
bash "$compiler" -nowarn -cp "$lib" tools/tests/history-route/*.kt \
  app/src/main/java/com/pricealert/dossier/data/local/ChartTimeframes.kt \
  app/src/main/java/com/pricealert/dossier/backtest/{ReplayClock,ReplayAggregation}.kt \
  "$tmp/Route.kt" -include-runtime -d "$tmp/test.jar"
"${JAVA_HOME:+$JAVA_HOME/bin/}java" -cp "$tmp/test.jar:$lib" com.pricealert.dossier.remote.HistoryRouteTestKt
