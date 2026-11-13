#!/usr/bin/env bash
# Compile production image loading and receipt batching against tiny Android/HTTP stubs.
set -euo pipefail
cd "$(dirname "$0")/../.."
tmp="$(mktemp -d)"; trap 'rm -rf "$tmp"' EXIT
compiler="${KOTLINC:-$(command -v kotlinc || true)}"
if [[ -z "$compiler" ]]; then echo 'Set KOTLINC to a Kotlin compiler.' >&2; exit 1; fi
python3 - "$tmp" <<'PY'
from pathlib import Path
import sys
out = Path(sys.argv[1])
store = Path('app/src/main/java/com/pricealert/dossier/data/admin/InboxStore.kt').read_text()
start = store.index('    @Synchronized\n    fun queueReceipt')
end = store.index('    // ---- storage', start)
methods = store[start:end]
(out / 'ReceiptStore.kt').write_text('''package com.pricealert.dossier.data.admin
import android.content.Context
import android.content.Prefs
import org.json.JSONArray
import org.json.JSONObject
object InboxStore {
    private const val KEY_PENDING = "pending"
    private fun prefs(context: Context) = Prefs(context)
    private fun readPending(context: Context) = JSONObject(prefs(context).getString(KEY_PENDING, null) ?: "{}")
''' + methods + '\n}\n')
sync = Path('app/src/main/java/com/pricealert/dossier/data/admin/AdminSync.kt').read_text()
start = sync.index('    private fun flushReceipts()')
end = sync.index('    /** Sends the previous run', start)
method = sync[start:end].replace('private fun flushReceipts()', 'fun flush()')
(out / 'ReceiptSync.kt').write_text('''package com.pricealert.dossier.data.admin
import android.content.Context
import org.json.JSONObject
import org.json.JSONArray
class ReceiptSync(private val context: Context, private val sender: (JSONObject) -> Boolean) {
    private fun post(path: String, body: JSONObject): Boolean { check(path == "/api/receipt"); return sender(body) }
''' + method + '\n}\n')
PY
lib="$(dirname "$compiler")/../lib/kotlinx-coroutines-core-jvm.jar"
bash "$compiler" -nowarn -cp "$lib" tools/tests/admin-images/*.kt app/src/main/java/com/pricealert/dossier/data/admin/AdminImages.kt "$tmp/ReceiptStore.kt" "$tmp/ReceiptSync.kt" -include-runtime -d "$tmp/test.jar"
"${JAVA_HOME:+$JAVA_HOME/bin/}java" -cp "$tmp/test.jar:$lib" com.pricealert.dossier.data.admin.AdminTestKt
