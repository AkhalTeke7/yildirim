#!/usr/bin/env bash
# The phone's indicator list must start collapsed, like the dashboard's.
#
# Reads the real `indicatorListExpanded` default out of MarketsScreen.kt and
# fails if it is not `false`, then compiles the rule with kotlinc so the check
# cannot rot into a string compare that nobody runs.
set -euo pipefail
cd "$(dirname "$0")/../.."
tmp="$(mktemp -d)"; trap 'rm -rf "$tmp"' EXIT

default="$(python3 - <<'PY'
import re
from pathlib import Path
text = Path('app/src/main/java/com/pricealert/dossier/ui/markets/MarketsScreen.kt').read_text()
match = re.search(r'var indicatorListExpanded by remember \{[^}]*mutableStateOf\((true|false)\)', text)
if not match:
    raise SystemExit('indicatorListExpanded default not found — did it move or get renamed?')
print(match.group(1))
PY
)"

compiler="${KOTLINC:-node_modules/kotlin-compiler/bin/kotlinc}"
"${JAVA_HOME:+$JAVA_HOME/bin/}java" -version >/dev/null 2>&1 || export JAVA_HOME="${JAVA_HOME:-/usr/local/lib/python3.11/dist-packages/jdk4py/java-runtime}"
bash "$compiler" tools/tests/native-indicator-collapse/IndicatorCollapseTest.kt \
  -include-runtime -d "$tmp/test.jar" 2>&1 | grep -v '^warning:' || true
"${JAVA_HOME:+$JAVA_HOME/bin/}java" -jar "$tmp/test.jar" "$default"
