#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/../.."
tmp="$(mktemp -d)"; trap 'rm -rf "$tmp"' EXIT
python3 - "$tmp/NativeCandleRender.kt" <<'PY'
import sys
from pathlib import Path
s=Path('app/src/main/java/com/pricealert/dossier/ui/markets/PriceChart.kt').read_text()
a=s.index('        // Current price and its candle\'s countdown share the axis chip.')
b=s.index('        // Right price scale.',a)
Path(sys.argv[1]).write_text('''package com.pricealert.dossier.ui.markets
import kotlin.math.roundToInt
internal fun renderPriceChip(now: Long, end: Int, loading: Boolean, intervalMs: Long) {
    val window = listOf(Candle(1_000_000,100.0,101.0))
    val total = 2
    val visualClose: Pair<Long, Double>? = null
    val forming: Candle? = null
    val nowTick = now; val plotTop = 0f; val indBottom = 400f; val plotRight = 200f
    val bull = Color(); val bear = Color(); val density = Density(); val axisWidthPx = 62f
    val chipHeight = 18f; val chipRadius = CornerRadius(3f); val size = Size(262f, 400f)
    val axisScale = AxisScale(); val chipPaint = Paint(); val countdownPaint = Paint()
    val nativeCanvas = Canvas(); val skin = Skin()
''' + s[a:b] + '''
}
class AxisScale { val decimals = 2 }
class Skin { val chipText = ColorArgb() }
class ColorArgb { fun toArgb() = 7 }
''')
PY
compiler="${KOTLINC:-node_modules/kotlin-compiler/bin/kotlinc}"
bash "$compiler" tools/tests/native-candle-render/CandleRenderTest.kt app/src/main/java/com/pricealert/dossier/ui/markets/CandleCountdown.kt "$tmp/NativeCandleRender.kt" -include-runtime -d "$tmp/test.jar"
"${JAVA_HOME:+$JAVA_HOME/bin/}java" -jar "$tmp/test.jar"
