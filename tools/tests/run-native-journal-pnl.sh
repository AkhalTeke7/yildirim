#!/usr/bin/env bash
# Compiles the real journalPnl/journalPnlIsPercent out of JournalModels.kt and
# runs them against currency, percent, Persian and ratio inputs.
set -euo pipefail
cd "$(dirname "$0")/../.."
tmp="$(mktemp -d)"; trap 'rm -rf "$tmp"' EXIT

python3 - "$tmp/Pnl.kt" <<'PY'
import re, sys
from pathlib import Path
s = Path('app/src/main/java/com/pricealert/dossier/ui/journal/JournalModels.kt').read_text()

def grab(start_marker, end_marker):
    a = s.index(start_marker)
    b = s.index(end_marker, a)
    return s[a:b]

part = grab('fun journalPnl(raw: String): Double? {', 'fun journalHasPnl')
# `part` already runs through journalPnlIsPercent, up to the next declaration.
# The doc comment in front of journalPnl documents the contract; keep it out of
# the extracted file so a doc change never breaks the build.
Path(sys.argv[1]).write_text(
    'package com.pricealert.dossier.ui.journal\n\n'
    'fun normalizeNumber(raw: String): String = raw\n'
    '    .map { ch ->\n'
    "        when (ch) {\n"
    "            in '۰'..'۹' -> ('0' + (ch - '۰'))\n"
    "            in '٠'..'٩' -> ('0' + (ch - '٠'))\n"
    "            '٫' -> '.'\n"
    "            ',', '٬', ' ' -> \"\"\n"
    '            else -> ch\n'
    '        }\n'
    '    }.joinToString("")\n\n'
    + part
)
PY

compiler="${KOTLINC:-node_modules/kotlin-compiler/bin/kotlinc}"
if ! command -v java >/dev/null 2>&1; then
  export JAVA_HOME="${JAVA_HOME:-/usr/local/lib/python3.11/dist-packages/jdk4py/java-runtime}"
  export PATH="$JAVA_HOME/bin:$PATH"
fi
bash "$compiler" tools/tests/native-journal-pnl/JournalPnlTest.kt "$tmp/Pnl.kt" \
  -include-runtime -d "$tmp/test.jar" 2>&1 | grep -v '^warning:' || true
java -jar "$tmp/test.jar"
