#!/usr/bin/env bash
# Compiles the production price geometry and price-axis scaling with JVM stubs.
set -euo pipefail
cd "$(dirname "$0")/../.."
tmp="$(mktemp -d)"; trap 'rm -rf "$tmp"' EXIT
python3 - "$tmp/PriceArea.kt" <<'PY'
from pathlib import Path
import sys
s=Path('app/src/main/java/com/pricealert/dossier/ui/markets/PriceChart.kt').read_text()
a=s.index('private class ChartBox('); b=s.index('/** Bars that fit',a)
geometry=s[a:b].replace('private class ChartBox','class ChartBox').replace('private class PriceBand','class PriceBand').replace('private fun pricePlotBottom','fun pricePlotBottom').replace('private fun priceBand','fun priceBand')
a=s.index('    fun scalePrice(dyPixels: Float, pivotY: Float, box: ChartBox)'); b=s.index('    /** The chart follows',a)
scale=s[a:b].replace('    fun scalePrice','fun scalePrice')
Path(sys.argv[1]).write_text('package com.pricealert.dossier.ui.markets\nimport kotlin.math.abs\nimport kotlin.math.exp\n\n'+geometry+'\n'+scale)
PY
compiler="${KOTLINC:-node_modules/kotlin-compiler/bin/kotlinc}"
bash "$compiler" tools/tests/native-price-area/PriceAreaTest.kt "$tmp/PriceArea.kt" -include-runtime -d "$tmp/test.jar"
"${JAVA_HOME:+$JAVA_HOME/bin/}java" -jar "$tmp/test.jar"
