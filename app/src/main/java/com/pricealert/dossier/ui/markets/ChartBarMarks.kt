package com.pricealert.dossier.ui.markets

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import com.pricealert.dossier.R
import com.pricealert.dossier.ui.components.LineIcon

/**
 * The chart's action bar: eight marks, mono, in both modes.
 *
 * The browser's Bento strip wears the supplied seals and Classic keeps its own
 * line glyphs, but the handset's strip is a compact row of small marks inside a
 * pill — a coloured seal there is a badge inside a badge. So this row takes the
 * mono form in Classic *and* Bento, which is also what keeps it steady: the same
 * eight shapes at the same weight whether the frame around them is Classic's
 * bordered bar or Bento's pill.
 *
 * The drawings are vector drawables built by `tools/build-chart-bar-art.py` on
 * the mono set's own grid (48 units, 3.4 stroke, round caps). They carry white
 * ink and are tinted here, so one file serves the muted, soft and active inks —
 * and the active state (the pencil's accent circle) needs no second copy.
 *
 * A name this table does not know is not an error: the strip and the rail share
 * `ChartIconButton`, and the bell, the bin and the close cross are not part of
 * the bar. They keep their line glyphs.
 */
private val CHART_BAR_MARKS: Map<String, Int> = mapOf(
    "sliders" to R.drawable.ic_chart_bar_settings,
    "indicators" to R.drawable.ic_chart_bar_indicators,
    "undo" to R.drawable.ic_chart_bar_undo,
    "redo" to R.drawable.ic_chart_bar_redo,
    "pencil" to R.drawable.ic_chart_bar_draw,
    "columns" to R.drawable.ic_chart_bar_layout,
    "image" to R.drawable.ic_chart_bar_journal,
    "expand" to R.drawable.ic_chart_bar_fullscreen,
)

/**
 * One mark of the bar at [size], inked with [tint].
 *
 * [contentDescription] is deliberately absent: every caller already describes
 * the button around it, and a second announcement would read the same control
 * twice to a screen reader.
 */
@Composable
internal fun ChartBarMark(name: String, size: Dp, tint: Color) {
    val drawable = CHART_BAR_MARKS[name]
    if (drawable == null) {
        LineIcon(name, size = size, tint = tint)
        return
    }
    Image(
        painter = painterResource(drawable),
        contentDescription = null,
        colorFilter = ColorFilter.tint(tint),
        modifier = Modifier.size(size),
    )
}
