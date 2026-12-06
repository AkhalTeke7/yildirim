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
        "copy" to listOf("M9 9h11v11H9z", "M4 15V4h11"),
        "group" to listOf("M3 3h8v8H3z", "M13 13h8v8h-8z", "M13 7h4v4M7 13v4h4"),
        "ungroup" to listOf("M3 3h8v8H3z", "M13 13h8v8h-8z", "M14 5l5 5M19 5l-5 5"),
        "lock" to listOf("M5 10h14v11H5z", "M8 10V7a4 4 0 0 1 8 0v3"),
        "unlock" to listOf("M5 10h14v11H5z", "M8 10V7a4 4 0 0 1 7-2"),
        "alert" to listOf("M12 4l9 16H3z", "M12 10v4", "M12 17.5v.5"),
        "droplet" to listOf("M12 3s6.2 6.6 6.2 10.9a6.2 6.2 0 1 1-12.4 0C5.8 9.6 12 3 12 3z"),
        "lineWeight" to listOf("M5 9h14", "M5 15h14", "M3 5v4", "M21 5v4", "M3 13v4", "M21 13v4"),
        "lineStyle" to listOf("M3 12h5", "M10 12h4", "M16 12h5"),
        "channelWidth" to listOf("M4 19L16 7", "M8 22L20 10", "M14 5l2.5-2.5", "M17 13l2.5-2.5"),
        "activity" to listOf("M2 12h5l3-8 4 16 3-8h5"),
        "bell" to listOf(
            "M12 3a6 6 0 0 0-6 6c0 5-2 6.5-2 6.5h16S18 14 18 9a6 6 0 0 0-6-6z",
            "M10 20a2.2 2.2 0 0 0 4 0",
        ),
        "cursor" to listOf("M5 3l14 8-6 2-2 6z"),
        "trend" to listOf("M6.8 17.2 17.2 6.8", "M3.8 18.7a2.1 2.1 0 1 0 4.2 0 2.1 2.1 0 0 0-4.2 0z", "M16 5.3a2.1 2.1 0 1 0 4.2 0 2.1 2.1 0 0 0-4.2 0z"),
        "ray" to listOf("M6 18L20 5", "M16 5h4v4", "M3 19a2 2 0 1 0 4 0 2 2 0 0 0-4 0"),
        "extended" to listOf("M3 20L21 4", "M3 16v4h4", "M17 4h4v4"),
        "hline" to listOf("M3 12h18", "M7 9v6", "M17 9v6"),
        "vline" to listOf("M12 3v18", "M9 7h6", "M9 17h6"),
        "rect" to listOf("M4 6h16v12H4z"),
        "ellipse" to listOf("M12 5c4.4 0 8 3.1 8 7s-3.6 7-8 7-8-3.1-8-7 3.6-7 8-7z"),
        "fib" to listOf("M5 4h14", "M5 8h10", "M5 11h14", "M5 14h10", "M5 17h14", "M5 20h10"),
        "channel" to listOf("M4 14L19 5", "M5 20l15-9", "M4 14l1 6", "M19 5l1 6"),
        "columns" to listOf("M4 5h16v14H4z", "M12 5v14"),
        "landscape" to listOf("M5 8h14a2 2 0 0 1 2 2v9a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-9a2 2 0 0 1 2-2Z", "M17 11v7", "M5 5a6 6 0 0 1 9-1l2 2", "M16 2v4h-4"),
        "expand" to listOf("M9 4H4v5", "M15 4h5v5", "M15 20h5v-5", "M9 20H4v-5"),
        "text" to listOf("M5 6h14", "M12 6v13", "M9 19h6"),
        "longPosition" to listOf("M4 4h16v16H4z", "M4 13h16", "M12 11V6", "M9.5 8.5L12 6l2.5 2.5"),
        "shortPosition" to listOf("M4 4h16v16H4z", "M4 11h16", "M12 13v5", "M9.5 15.5L12 18l2.5-2.5"),
        "measure" to listOf("M4 18L18 4", "M4 18h5", "M4 18v-5", "M18 4h-5", "M18 4v5"),
        "eraser" to listOf("M4 14l9-9a2 2 0 0 1 2.8 0l3.2 3.2a2 2 0 0 1 0 2.8L12 18H8z", "M9 9l6 6", "M12 18h8"),
        "undo" to listOf("M8 5L3 10l5 5", "M3 10h11a6 6 0 0 1 0 12h-3"),
        "redo" to listOf("M16 5l5 5-5 5", "M21 10H10a6 6 0 0 0 0 12h3"),
        "multiselect" to listOf("M3 4h8v8H3z", "M13 12h8v8h-8z", "M6 8h3M7.5 6.5v3"),
        "rewind" to listOf("M11 5 3 12l8 7z", "M21 5l-8 7 8 7z"),
        "attach" to listOf("M12 3v10", "M8 9l4 4 4-4", "M5 15v4h14v-4"),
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
        "arrowUp" to listOf(
            "M12 19V5",
            "M5 12l7-7 7 7",
        ),
        "arrowUpBar" to listOf(
            "M4 4h16",
            "M12 21V9",
            "M6.5 14.5L12 9l5.5 5.5",
        ),
        "arrowDownBar" to listOf(
            "M4 20h16",
            "M12 3v12",
            "M6.5 9.5L12 15l5.5-5.5",
        ),
        "playTrail" to listOf(
            "M8 5l11 7-11 7z",
        ),
        "pencil" to listOf("M4 20h4L20 8l-4-4L4 16z", "M14 6l4 4"),
        // A pen: the rail's "more drawings" family mark, and the freehand tool
        // behind it. An outlined nib tapering to a point, with the slit between —
        // the same drawing the web's mono set carries for `brush`. It used to be a
        // paintbrush, whose flared bristles read as a smudge at this size and, as
        // the family mark, as a different tool from the pen it opens.
        "brush" to listOf(
            "M4 20l1.6-5.4L14 6.2a2.7 2.7 0 0 1 3.8 3.8L9.4 18.4Z",
            "M5.6 14.6l3.8 3.8",
        ),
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
        "columns" to listOf("M4 5h16v14H4z", "M12 5v14"),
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
    LineIconCanvas(paths, tint, strokeWidth, modifier.size(size))
}

/** The caller's modifier owns the size. */
@Composable
fun LineIconAt(
    name: String,
    modifier: Modifier = Modifier,
    tint: Color = Dossier.colors.muted,
    strokeWidth: Float = 1.6f,
) {
    val paths = remember(name) { LineIconPaths.paths(name) }
    LineIconCanvas(paths, tint, strokeWidth, modifier)
}

@Composable
private fun LineIconCanvas(paths: List<Path>, tint: Color, strokeWidth: Float, modifier: Modifier) {
    Canvas(modifier) {
        val factor = this.size.minDimension / 24f
        scale(scaleX = factor, scaleY = factor, pivot = Offset.Zero) {
            val stroke = Stroke(width = strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round)
            paths.forEach { path -> drawPath(path = path, color = tint, style = stroke) }
        }
    }
}
