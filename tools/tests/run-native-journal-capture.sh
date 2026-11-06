#!/usr/bin/env bash
# Compiles the real JournalCaptureService.kt against small stubs and runs it.
# This is the check that would have caught "the stop is not stored" and
# "the strategy is empty" before the APK was built.
set -euo pipefail
cd "$(dirname "$0")/../.."
tmp="$(mktemp -d)"; trap 'rm -rf "$tmp"' EXIT

compiler="${KOTLINC:-node_modules/kotlin-compiler/bin/kotlinc}"
if ! command -v java >/dev/null 2>&1; then
  export JAVA_HOME="${JAVA_HOME:-/usr/local/lib/python3.11/dist-packages/jdk4py/java-runtime}"
  export PATH="$JAVA_HOME/bin:$PATH"
fi

# positionSummary lives in JournalChartRenderer.kt, which needs android.graphics.
# Extract the real extension and the type it returns instead of re-implementing.
python3 tools/tests/native-journal-capture/extract_position.py "$tmp/Position.kt"

# org.json is Android-only; give kotlinc the minimal JSONArray it needs.
cat > "$tmp/Json.kt" <<'EOF'
package org.json
class JSONArray(private val items: List<Any?> = emptyList()) {
    constructor(collection: Collection<Any?>) : this(collection.toList())
    override fun toString(): String = items.joinToString(",", "[", "]") { "\"" + it.toString() + "\"" }
}
EOF

bash "$compiler" \
  app/src/main/java/com/pricealert/dossier/journal/JournalCaptureService.kt \
  app/src/main/java/com/pricealert/dossier/data/sessions/MarketSessions.kt \
  tools/tests/native-journal-capture/*.kt \
  "$tmp/Position.kt" \
  "$tmp/Json.kt" \
  -include-runtime -d "$tmp/test.jar" 2>&1 | grep -v '^warning:' || true

[ -f "$tmp/test.jar" ] || { echo "FAILED to compile JournalCaptureService"; exit 1; }
java -jar "$tmp/test.jar"
