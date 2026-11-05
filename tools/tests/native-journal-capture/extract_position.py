"""Extract the position-summary code from JournalChartRenderer.kt.

The renderer file itself pulls in android.graphics, which this test cannot compile,
but `positionSummary` and `PositionSummary` are plain Kotlin. Pulling them out of
the real file — rather than re-writing them here — keeps the test honest: if the
production rule changes, the test compiles the change.
"""
import sys
from pathlib import Path

source = Path('app/src/main/java/com/pricealert/dossier/journal/JournalChartRenderer.kt').read_text()

start = source.index('internal data class PositionSummary(')
end = source.index('/** The drawing tools the position summary understands')
body = source[start:end]
# The one-line extension that follows is part of the same contract.
tail_start = source.index('internal fun ChartDrawing.isPositionTool()')
tail_end = source.index('\n', tail_start) + 1
body += '\n' + source[tail_start:tail_end]

header = (
    'package com.pricealert.dossier.journal\n\n'
    'import com.pricealert.dossier.ui.markets.ChartDrawing\n'
    'import com.pricealert.dossier.ui.markets.DrawingTool\n'
    'import com.pricealert.dossier.ui.markets.isPosition\n\n'
)
Path(sys.argv[1]).write_text(header + body)
