#!/usr/bin/env bash
# Production parser against a strict JSON test adapter (no Android runtime).
set -euo pipefail
cd "$(dirname "$0")/../.."
tmp="$(mktemp -d)"; trap 'rm -rf "$tmp"' EXIT
compiler="${KOTLINC:-node_modules/kotlin-compiler/bin/kotlinc}"
bash "$compiler" app/src/main/java/com/pricealert/dossier/data/ai/ToolProtocol.kt app/src/main/java/com/pricealert/dossier/data/ai/AiAlertIntent.kt app/src/main/java/com/pricealert/dossier/ui/ai/StreamContent.kt tools/tests/tool-protocol/*.kt -include-runtime -d "$tmp/test.jar"
"${JAVA_HOME:+$JAVA_HOME/bin/}java" -jar "$tmp/test.jar"
