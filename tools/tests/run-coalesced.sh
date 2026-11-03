#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/../.."
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT
# Compile the production flow with the real coroutines runtime, independently of Android.
python3 - "$tmp/Coalesced.kt" <<'PY'
import sys
from pathlib import Path
s = Path('app/src/main/java/com/pricealert/dossier/remote/RemoteSync.kt').read_text()
start = s.index('    private fun <T> Flow<T>.coalesced(')
end = s.index('\n\n}', start)
body = s[start:end].replace('private fun <T> Flow<T>.coalesced(', 'fun <T> Flow<T>.coalesced(', 1)
imports = '''package com.pricealert.dossier.remote
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
private val NOTHING = Any()
'''
Path(sys.argv[1]).write_text(imports + body + '\n')
PY
compiler="${KOTLINC:-node_modules/kotlin-compiler/bin/kotlinc}"
coroutines="$(dirname "$compiler")/../lib/kotlinx-coroutines-core-jvm.jar"
bash "$compiler" -cp "$coroutines" "$tmp/Coalesced.kt" tools/tests/coalesced/CoalescedTest.kt -include-runtime -d "$tmp/test.jar"
"${JAVA_HOME:+$JAVA_HOME/bin/}java" -cp "$tmp/test.jar:$coroutines" com.pricealert.dossier.remote.CoalescedTestKt
