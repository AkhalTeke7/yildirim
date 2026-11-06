package com.pricealert.dossier.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pricealert.dossier.ui.theme.Dossier

/**
 * The website's line icons, on the phone.
 *
 * The app used to draw its navigation and its row actions with Material's filled
 * glyphs — solid lumps that belong to someone else's design language and read as
 * heavier than every hairline on the page. The browser's sidebar has always used a
 * 24-unit line set: 1.6 stroke, round caps, no fill. These are *the same path
 * strings*, drawn with the same stroke, so a destination cannot look like one thing
 * on the phone and another in the browser. `tools/tests/check-nav-icons.py` compares
 * the two tables name for name.
 *
 * Paths are parsed once and remembered per icon; drawing is a plain `drawPath` with
 * a stroked brush, so nothing here allocates a vector resource per frame.
 */
object LineIconPaths {

    /** name -> SVG path data, viewBox 0 0 24 24. Mirrors `ICONS` in `js/ui.js`. */
    val PATHS: Map<String, List<String>> = mapOf(
        "activity" to listOf("M2 12h5l3-8 4 16 3-8h5"),
        "bell" to listOf(
            "M12 3a6 6 0 0 0-6 6c0 5-2 6.5-2 6.5h16S18 14 18 9a6 6 0 0 0-6-6z",
            "M10 20a2.2 2.2 0 0 0 4 0",
        ),
        "bug" to listOf(
            "M12 9.5a3.5 4 0 0 1 3.5 4v3a3.5 4 0 0 1-7 0v-3a3.5 4 0 0 1 3.5-4z",
            "M12 9.5V7",
            "M9.6 6.2L8 3.8",
            "M14.4 6.2L16 3.8",
            "M8.5 12.5H5",
            "M19 12.5h-3.5",
            "M9 16.5l-2.4 2.4",
            "M15 16.5l2.4 2.4",
        ),
        "book" to listOf("M4 5h7v15H4z", "M13 5h7v15h-7z"),
        "check" to listOf("M4 12l6 6L20 6"),
        "chevron" to listOf("M9 6l6 6-6 6"),
        // The web header's drawer button; the app has one in its header too, so the sets
        // stay identical so neither can drift into an icon the other cannot draw.
        "menu" to listOf("M4 7h16", "M4 12h16", "M4 17h16"),
        "clock" to listOf("M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18z", "M12 7v5l3 2"),
        "checklist" to listOf(
            "M4 6.5l2 2 3-3.5",
            "M4 13l2 2 3-3.5",
            "M13 7h7",
            "M13 15h7",
            "M4 19.5h16",
        ),
        "close" to listOf("M6 6l12 12", "M18 6L6 18"),
        "image" to listOf(
            "M3 5h18v14H3z",
            "M8.5 10.5v.01",
            "M3.5 16.5l5-4.5 4 3.5 3.5-3 4.5 4",
        ),
        "inbox" to listOf("M3 13l3-8h12l3 8", "M3 13v6h18v-6", "M3 13h5l1 3h6l1-3h5"),
        "indicators" to listOf("M3 17l5-8 5 5 8-11", "M3 21h18"),
        "link" to listOf(
            "M10 14a4 4 0 0 0 5.7 0l2.3-2.3a4 4 0 1 0-5.7-5.7L11 7.3",
            "M14 10a4 4 0 0 0-5.7 0L6 12.3a4 4 0 1 0 5.7 5.7l1.2-1.2",
        ),
        "news" to listOf(
            "M4 5h12v14.5H5.5A1.5 1.5 0 0 1 4 18z",
            "M16 8.5h4v9a1.5 1.5 0 0 1-1.5 1.5H16",
            "M7 9h6",
            "M7 12h6",
            "M7 15.5h4",
        ),
        "pencil" to listOf("M4 20h4L20 8l-4-4L4 16z", "M14 6l4 4"),
        "plus" to listOf("M12 5v14", "M5 12h14"),
        "refresh" to listOf("M20 12a8 8 0 1 1-2.6-5.9", "M20 4v5h-5"),
        "send" to listOf("M4 12l16-8-6 16-2.5-7.5z"),
        "sliders" to listOf(
            "M4 8h10",
            "M18 8h2",
            "M4 16h4",
            "M12 16h8",
            "M14 5.5v5",
            "M8 13.5v5",
        ),
        "sparkles" to listOf("M12 2l3 7 7 3-7 3-3 7-3-7-7-3 7-3z"),
        "trash" to listOf("M3 6h18", "M8 6V4h8v2", "M6 6l1 14h10l1-14"),
    )

    /** Parsed paths, kept between frames: parsing a string is not a per-frame job. */
    private val cache = mutableMapOf<String, List<Path>>()

    fun paths(name: String): List<Path> = synchronized(cache) {
        cache.getOrPut(name) {
            (PATHS[name] ?: PATHS.getValue("link")).map { data ->
                PathParser().parsePathString(data).toPath()
            }
        }
    }
}

/**
 * One line icon at [size], stroked in [tint].
 *
 * The canvas is laid out at the icon's size and the 24-unit paths are scaled into it,
 * so [strokeWidth] is in viewBox units — 1.6, exactly what the browser draws.
 */
@Composable
fun LineIcon(
    name: String,
    modifier: Modifier = Modifier,
    size: Dp = 20.dp,
    tint: Color = Dossier.colors.muted,
    strokeWidth: Float = 1.6f,
) {
    val paths = remember(name) { LineIconPaths.paths(name) }
    Canvas(modifier.size(size)) {
        val factor = this.size.minDimension / 24f
        scale(scaleX = factor, scaleY = factor, pivot = Offset.Zero) {
            val stroke = Stroke(width = strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round)
            paths.forEach { path -> drawPath(path = path, color = tint, style = stroke) }
        }
    }
}
