#!/usr/bin/env bash
# Compiles the real ChartHeight.kt and checks the rules that keep the phone's price
# chart proportional to the window it sits in:
#   * the height follows the window instead of being a flat 336dp;
#   * it is bounded at both ends, so it never swallows the screen or collapses;
#   * a landscape window, which is short, gets a larger share of its height;
#   * split layouts with more than two panes get more height than a single chart.
#
# The old rule was `(if (landscape) 300.dp else 336.dp)`, which looked unfinished on
# a large phone and crowded a small one. ChartHeight.kt is pure arithmetic for
# exactly this reason — it can be compiled with kotlinc and run here.
set -euo pipefail
cd "$(dirname "$0")/../.."
tmp="$(mktemp -d)"; trap 'rm -rf "$tmp"' EXIT

compiler="${KOTLINC:-node_modules/kotlin-compiler/bin/kotlinc}"
if ! command -v java >/dev/null 2>&1; then
  export JAVA_HOME="${JAVA_HOME:-/usr/local/lib/python3.11/dist-packages/jdk4py/java-runtime}"
  export PATH="$JAVA_HOME/bin:$PATH"
fi

bash "$compiler" \
  app/src/main/java/com/pricealert/dossier/ui/markets/ChartHeight.kt \
  tools/tests/native-chart-sizing/ChartHeightTest.kt \
  -include-runtime -d "$tmp/test.jar" 2>&1 | grep -v '^warning:' || true

[ -f "$tmp/test.jar" ] || { echo "FAILED to compile ChartHeight"; exit 1; }
java -jar "$tmp/test.jar"
