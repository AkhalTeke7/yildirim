package com.pricealert.dossier.ui.bento

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pricealert.dossier.ui.theme.Dossier

/**
 * The exact 24-unit line glyphs from `js/bento/icons.js`, drawn with Compose.
 *
 * The first native Bento pass reused the Classic line set, which made the flower
 * marks and toolbar buttons look like a recolour. These path strings are copied
 * from the mobile-first web kit, so the phone document and the kit share one
 * stroke grid, one cap style and one set of glyph names.
 */
object BentoGlyphPaths {
    val PATHS: Map<String, List<String>> = mapOf(
        "menu" to listOf("M4 7h16M4 12h16M4 17h16"),
        "bolt" to listOf("M13 3 6 13h5l-1 8 8-11h-5z"),
        "bell" to listOf("M6 17V11a6 6 0 0 1 12 0v6l2 2H4z", "M10 21h4"),
        "alertBell" to listOf("M6 17V11a6 6 0 0 1 12 0v6l2 2H4z", "M10 21h4", "M3.5 7.5C2.4 8.8 2 10.1 2 11.5", "M20.5 7.5c1.1 1.3 1.5 2.6 1.5 4", "M12 3v2"),
        "trend" to listOf("M6 18 18 6", "M3.5 18.5a2 2 0 1 0 4 0a2 2 0 1 0 -4 0z", "M16.5 5.5a2 2 0 1 0 4 0a2 2 0 1 0 -4 0z"),
        "circle" to listOf("M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18z"),
        "journalAnalyze" to listOf("M5 19V11M12 19V4M19 19V9"),
        "chart" to listOf("M4 20V9", "M10 20V4", "M16 20v-7", "M22 20H2"),
        "candles" to listOf("M7 6v12", "M7 8h3v6H7z", "M14 4v12", "M14 7h3v6h-3z"),
        "calendar" to listOf("M4 6h16v15H4z", "M4 10h16", "M8 3v4", "M16 3v4"),
        "dossierDate" to listOf("M7.5 4.5h9a4 4 0 0 1 4 4V16a4 4 0 0 1-4 4h-9a4 4 0 0 1-4-4V8.5a4 4 0 0 1 4-4z", "M8 2.5v4M16 2.5v4M3.5 10h17"),
        "dossierTime" to listOf("M12 3.5a8.5 8.5 0 1 0 0 17 8.5 8.5 0 0 0 0-17z", "M12 7v5l3.2 2"),
        "dossierEntry" to listOf("M3 12h12M11 7l5 5-5 5M20 5v14"),
        "dossierStop" to listOf("M8.5 3h7L21 8.5v7L15.5 21h-7L3 15.5v-7z", "M8 12h8"),
        "dossierTarget" to listOf("M12 3.5a8.5 8.5 0 1 0 0 17 8.5 8.5 0 0 0 0-17z", "M12 8a4 4 0 1 0 0 8 4 4 0 0 0 0-8z", "M12 11.5v1"),
        "dossierRisk" to listOf("M12 2.5 21.5 19h-19z", "M12 9v4.5M12 16.4v.1"),
        "dossierStrategy" to listOf("M6 3.6a2.4 2.4 0 1 0 0 4.8 2.4 2.4 0 0 0 0-4.8z", "M6 15.6a2.4 2.4 0 1 0 0 4.8 2.4 2.4 0 0 0 0-4.8z", "M18 5.6a2.4 2.4 0 1 0 0 4.8 2.4 2.4 0 0 0 0-4.8z", "M6 8.4v7.2M18 10.4c0 4.2-5.5 3.2-11 6"),
        "dossierTag" to listOf("M3.5 11.5V3.5h8l9 9-8 8z", "M8 7v1"),
        "dossierChart" to listOf("M3 18.5h18M5 13.5l4-5 4 3 6-8"),
        "dossierNote" to listOf("M8.5 3.5h7a4 4 0 0 1 4 4v9a4 4 0 0 1-4 4h-7a4 4 0 0 1-4-4v-9a4 4 0 0 1 4-4z", "M9 8h6M9 12h6M9 16h3"),
        "sparkles" to listOf("M11 3l1.8 5.2L18 10l-5.2 1.8L11 17l-1.8-5.2L4 10l5.2-1.8z", "M19 16v5M16.5 18.5h5"),
        "sliders" to listOf("M4 7h10M18 7h2M4 17h2M10 17h10", "M14 7a2 2 0 1 0 4 0a2 2 0 1 0 -4 0z", "M6 17a2 2 0 1 0 4 0a2 2 0 1 0 -4 0z"),
        "home" to listOf("M4 11l8-7 8 7", "M6 10v10h12V10"),
        "plus" to listOf("M12 5v14M5 12h14"),
        "minus" to listOf("M5 12h14"),
        "close" to listOf("M6 6l12 12M18 6 6 18"),
        "check" to listOf("m4.8 12.3 4.6 4.7 9.8-10.2"),
        "chevronLeft" to listOf("M15 6l-6 6 6 6"),
        "chevronRight" to listOf("m9 6 6 6-6 6"),
        "chevronDown" to listOf("m6 9 6 6 6-6"),
        "chevronUp" to listOf("M6 15l6-6 6 6"),
        "refresh" to listOf("M20 12a8 8 0 1 1-2.6-5.9", "M20 4v5h-5"),
        "pencil" to listOf("M4 20h4L20 8l-4-4L4 16z", "M14 6l4 4"),
        "trash" to listOf("M4 7h16M9 7V4h6v3M6 7l1 13h10l1-13"),
        "share" to listOf("M12 3v13M7 8l5-5 5 5", "M5 12v7a2 2 0 0 0 2 2h10a2 2 0 0 0 2-2v-7"),
        "eye" to listOf("M2 12s3.6-7 10-7 10 7 10 7-3.6 7-10 7S2 12 2 12z", "M9 12a3 3 0 1 0 6 0a3 3 0 1 0 -6 0z"),
        "copy" to listOf("M12 9h5a3 3 0 0 1 3 3v5a3 3 0 0 1 -3 3h-5a3 3 0 0 1 -3 -3v-5a3 3 0 0 1 3 -3z", "M5 15V6a2 2 0 0 1 2-2h8"),
        "send" to listOf("M21 3 3 10l7 3 3 7z"),
        "clock" to listOf("M3 12a9 9 0 1 0 18 0a9 9 0 1 0 -18 0z", "M12 7v5l3 2"),
        "search" to listOf("M4 11a7 7 0 1 0 14 0a7 7 0 1 0 -14 0z", "m20 20-4-4"),
        "key" to listOf("M14 6a4 4 0 1 0 0 8 4 4 0 0 0 0-8", "M11 13l-8 8M5 19l-2-2M8 16l-2-2"),
        "book" to listOf("M5 4h10a4 4 0 0 1 4 4v12H9a4 4 0 0 1-4-4z", "M9 8h6M9 12h6"),
        "news" to listOf("M7 5h10a3 3 0 0 1 3 3v8a3 3 0 0 1 -3 3h-10a3 3 0 0 1 -3 -3v-8a3 3 0 0 1 3 -3z", "M8 9h8M8 13h8M8 16h4"),
        "inbox" to listOf("M4 13 6 5h12l2 8v6H4z", "M4 13h5l1 2h4l1-2h5"),
        "device" to listOf("M6 4h12a3 3 0 0 1 3 3v6a3 3 0 0 1 -3 3h-12a3 3 0 0 1 -3 -3v-6a3 3 0 0 1 3 -3z", "M8 20h8M12 16v4"),
        "image" to listOf("M7 4.5h10a3.5 3.5 0 0 1 3.5 3.5v8a3.5 3.5 0 0 1 -3.5 3.5h-10a3.5 3.5 0 0 1 -3.5 -3.5v-8a3.5 3.5 0 0 1 3.5 -3.5z", "M7.4 10a1.6 1.6 0 1 0 3.2 0a1.6 1.6 0 1 0 -3.2 0z", "m4 17 5-4 4 3 3-2 4 3"),
        "code" to listOf("M9 7l-5 5 5 5", "M15 7l5 5-5 5"),
        "activity" to listOf("M3 12h4l3-8 4 16 3-8h4"),
        "alert" to listOf("M12 4 21 19H3z", "M12 10v4M12 16.5v.01"),
        "lock" to listOf("M5 10h14v11H5z", "M8 10V7a4 4 0 0 1 8 0v3"),
        "globe" to listOf("M12 20.5a8.5 8.5 0 1 0 0-17 8.5 8.5 0 0 0 0 17z", "M4.2 9.5h15.6M4.2 14.5h15.6", "M12 3.5a13.5 13.5 0 0 1 0 17", "M12 3.5a13.5 13.5 0 0 0 0 17"),
        "fullscreen" to listOf("M4 9V4h5M20 9V4h-5M4 15v5h5M20 15v5h-5"),
        "undo" to listOf("M9 14 4 9l5-5", "M4 9h10a6 6 0 0 1 0 12h-3"),
        "redo" to listOf("m15 14 5-5-5-5", "M20 9H10a6 6 0 0 0 0 12h3"),
        "cursor" to listOf("M5 3l14 7-6 2-2 6z"),
        // The artifact's Long / Short mark: a trail that turns into a corner
        // arrow. "line" is the *drawing tool* — a bare diagonal — and read as
        // "a line" wherever it stood for a direction.
        "trendUp" to listOf("m3 17 6-6 4 4 8-8", "M15 7h6v6"),
        "trendDown" to listOf("M3 7l6 6 4-4 8 8", "M15 17h6v-6"),
        "arrowUpRight" to listOf("M6 18L18 6", "M9 6h9v9"),
        "arrowUp" to listOf("M12 19V5", "M5 12l7-7 7 7"),
        "arrowDown" to listOf("M12 5v14", "M5 12l7 7 7-7"),
        "hline" to listOf("M3 12h18", "M7 9v6", "M17 9v6"),
        "rect" to listOf("M7 6h10a3 3 0 0 1 3 3v6a3 3 0 0 1 -3 3h-10a3 3 0 0 1 -3 -3v-6a3 3 0 0 1 3 -3z"),
        "line" to listOf("M4 18L20 6"),
        "text" to listOf("M5 6h14M12 6v13"),
        "levels" to listOf("M4 7h16", "M4 12h10", "M4 17h16"),
        "target" to listOf("M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18z", "M12 8a4 4 0 1 0 0 8 4 4 0 0 0 0-8z", "M12 11.5a.5.5 0 1 0 0 1 .5.5 0 0 0 0-1z"),
        "moon" to listOf("M20 14.5A8 8 0 0 1 9.5 4 8 8 0 1 0 20 14.5z"),
        "sun" to listOf("M8 12a4 4 0 1 0 8 0a4 4 0 1 0 -8 0z", "M12 2.5v2M12 19.5v2M4.9 4.9l1.4 1.4M17.7 17.7l1.4 1.4M2.5 12h2M19.5 12h2M4.9 19.1l1.4-1.4M17.7 6.3l1.4-1.4"),
        "brush" to listOf("M14 4l6 6-8 8-6-6z", "M6 12c-6 0 0 10-5 9 6 2 10-2 7-5"),
        "palette" to listOf("M12 3a9 9 0 0 0 0 18h1.5a2 2 0 0 0 0-4H12a2 2 0 0 1 0-4h6a3 3 0 0 0 3-3 7 7 0 0 0-9-7z", "M7 9v.01M9.5 6.5v.01M14 6.5v.01"),
        "layers" to listOf("M12 3l9 5-9 5-9-5z", "M3 13l9 5 9-5", "M3 17l9 5 9-5"),
        "info" to listOf("M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18z", "M12 11v6", "M12 7.5v.5"),
        "phone" to listOf("M9 3h6a3 3 0 0 1 3 3v12a3 3 0 0 1-3 3H9a3 3 0 0 1-3-3V6a3 3 0 0 1 3-3z", "M10.5 6h3", "M11 18h2"),
        "telegram" to listOf("M4 12l16-8-6 16-2.5-7.5z"),
        "bale" to listOf("M4 12h16", "M8 7l-4 5 4 5", "M16 7l4 5-4 5"),
        "bug" to listOf("M12 9.5a3.5 4 0 0 1 3.5 4v3a3.5 4 0 0 1-7 0v-3a3.5 4 0 0 1 3.5-4z", "M12 9.5V7", "M9.6 6.2L8 3.8", "M14.4 6.2L16 3.8", "M8.5 12.5H5", "M19 12.5h-3.5"),
        "star" to listOf("M12 3l2.6 5.5 6 .8-4.4 4.2 1.1 6-5.3-2.9-5.3 2.9 1.1-6L3.4 9.3l6-.8z"),
        "pin" to listOf("M12 21v-7", "M8 3h8l-1 6 3 3H6l3-3z"),
        "more" to listOf("M6 12h.01", "M12 12h.01", "M18 12h.01"),
        "download" to listOf("M12 4v11M7 11l5 5 5-5M5 20h14"),
        "upload" to listOf("M12 17V3", "M7 8l5-5 5 5", "M4 21h16"),
        "help" to listOf("M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18z", "M9.5 9a2.5 2.5 0 0 1 5 0c0 2-2.5 2.5-2.5 4", "M12 17v.1"),
        "link" to listOf("M10 14a4 4 0 0 0 5.7 0l2.3-2.3a4 4 0 0 0-5.7-5.7L11 7.3", "M14 10a4 4 0 0 0-5.7 0L6 12.3a4 4 0 0 0 5.7 5.7l1.2-1.2"),
        "linkOff" to listOf("M4 4l16 16", "M10 14a4 4 0 0 0 5.7 0", "M14 10a4 4 0 0 0-5.7 0L6 12.3a4 4 0 0 0 5.7 5.7l1.2-1.2", "M13 5a4 4 0 0 1 5.7 5.7l-1.2 1.2"),
        "lockOpen" to listOf("M5 10h14v11H5z", "M8 10V7a4 4 0 0 1 7-2.6"),
        "memory" to listOf("M6 6h12v12H6z", "M9 9h6v6H9z", "M9 3v3M15 3v3M9 18v3M15 18v3M3 9h3M3 15h3M18 9h3M18 15h3"),
        "moreVertical" to listOf("M12 6v.01", "M12 12v.01", "M12 18v.01"),
        "droplet" to listOf("M12 3C9 7 6 10 6 14a6 6 0 0 0 12 0c0-4-3-7-6-11z"),
        "swapHorizontal" to listOf("M4 8h15", "M16 5l3 3-3 3", "M20 16H5", "M8 13l-3 3 3 3"),
        "eyeOff" to listOf("M3 3l18 18", "M10 6.2A12 12 0 0 1 12 6c6.4 0 10 6 10 6a16 16 0 0 1-3 3.3", "M6 7.5A16 16 0 0 0 2 12s3.6 6 10 6c1.4 0 2.7-.3 3.8-.7"),
        "filter" to listOf("M4 6h16", "M7 12h10", "M10 18h4"),
        "grid" to listOf("M4 5h16v14H4z", "M4 12h16", "M12 5v14"),
        "play" to listOf("M7 4l13 8-13 8z"),
        "pause" to listOf("M8 5v14", "M16 5v14"),
        "back" to listOf("m15 6-6 6 6 6"),
        "wifi" to listOf("M3 9a14 14 0 0 1 18 0", "M6.5 12.5a9 9 0 0 1 11 0", "M10 16a4 4 0 0 1 4 0", "M12 19.5v.01"),
        "checkCircle" to listOf("M3 12a9 9 0 1 0 18 0a9 9 0 1 0 -18 0z", "m8 12 3 3 5-6"),
        "plusCircle" to listOf("M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18z", "M12 8v8", "M8 12h8"),
        "database" to listOf("M5.0 6.0a7.0 3.0 0 1 0 14.0 0a7.0 3.0 0 1 0 -14.0 0z", "M5 6v12c0 1.7 3.1 3 7 3s7-1.3 7-3V6M5 12c0 1.7 3.1 3 7 3s7-1.3 7-3"),
        "live" to listOf("M9.6 12a2.4 2.4 0 1 0 4.8 0a2.4 2.4 0 1 0 -4.8 0z", "M7.5 7.5a6.4 6.4 0 0 0 0 9M16.5 7.5a6.4 6.4 0 0 1 0 9"),
        "ai" to listOf("M11 3l1.8 5.2L18 10l-5.2 1.8L11 17l-1.8-5.2L4 10l5.2-1.8z", "M19 16v5M16.5 18.5h5"),
        "tick" to listOf("m5 12 5 5 9-10"),
        "checklist" to listOf("M3 12a9 9 0 1 0 18 0a9 9 0 1 0 -18 0z", "m8 12 3 3 5-6"),
        "journal" to listOf("M5 4h10a4 4 0 0 1 4 4v12H9a4 4 0 0 1-4-4z", "M9 8h6M9 12h6"),
        "desktop" to listOf("M6 4h12a3 3 0 0 1 3 3v6a3 3 0 0 1 -3 3h-12a3 3 0 0 1 -3 -3v-6a3 3 0 0 1 3 -3z", "M8 20h8M12 16v4"),
        "analyze" to listOf("M3 12h4l3-8 4 16 3-8h4"),
        "markets" to listOf("M7 4v16M17 4v13M12 7v11", "M6.2 9h1.6a1.2 1.2 0 0 1 1.2 1.2v4.6a1.2 1.2 0 0 1 -1.2 1.2h-1.6a1.2 1.2 0 0 1 -1.2 -1.2v-4.6a1.2 1.2 0 0 1 1.2 -1.2z", "M16.2 7h1.6a1.2 1.2 0 0 1 1.2 1.2v3.6a1.2 1.2 0 0 1 -1.2 1.2h-1.6a1.2 1.2 0 0 1 -1.2 -1.2v-3.6a1.2 1.2 0 0 1 1.2 -1.2z"),
        "warn" to listOf("M12 4 21 19H3z", "M12 10v4M12 16.5v.01"),
        "expand" to listOf("M4 9V4h5M20 9V4h-5M4 15v5h5M20 15v5h-5"),
        "lines" to listOf("M5 6h14M5 11h14M5 16h9"),
        "sync" to listOf("M20 11a8 8 0 0 0-14-4L4 9M4 4v5h5M4 13a8 8 0 0 0 14 4l2-2M20 20v-5h-5"),
        "edit" to listOf("M4 20l4-1 11-11-3-3L5 16z"),
        "pen" to listOf("m14 5 5 5-8 8H6v-5z", "M4 21h8"),
        "eraser" to listOf("M5 15 14 6l5 5-7 7H8z", "M12 18h8"),
        "ray" to listOf("M4 20 20 4M14 4h6v6"),
        "position" to listOf("M7 4h10a3 3 0 0 1 3 3v10a3 3 0 0 1 -3 3h-10a3 3 0 0 1 -3 -3v-10a3 3 0 0 1 3 -3z", "M12 16V8M8.5 11.5 12 8l3.5 3.5"),
        "replay" to listOf("M11 6 4 12l7 6zM20 6l-7 6 7 6z"),
        "layout" to listOf("M7 4h10a3 3 0 0 1 3 3v10a3 3 0 0 1 -3 3h-10a3 3 0 0 1 -3 -3v-10a3 3 0 0 1 3 -3z", "M12 4v16"),
        "shot" to listOf("M4 9V4h5M20 9V4h-5M4 15v5h5M20 15v5h-5", "M9.5 12a2.5 2.5 0 1 0 5 0a2.5 2.5 0 1 0 -5 0z"),
        "ring" to listOf("M7 17v-5a5 5 0 0 1 10 0v5l1.5 1.5h-13z", "M3 8c.5-2 1.6-3.4 3-4.4M21 8c-.5-2-1.6-3.4-3-4.4M10.5 21h3"),
        "upright" to listOf("M7 17 17 7M8 7h9v9"),
        "history" to listOf("M3 12a9 9 0 1 0 3-6.7L3 8", "M3 3v5h5M12 8v4l3 2"),
        "long" to listOf("M3 17l6-6 4 4 8-8", "M15 7h6v6"),
        "short" to listOf("M3 7l6 6 4-4 8 8", "M15 17h6v-6"),
        "fx" to listOf("M10 20c1.4 0 2-1 2.4-3l1.6-9c.4-2 1-3 2.6-3M8.5 12h6", "M15.5 15.5l4 4M19.5 15.5l-4 4"),
        "db" to listOf("M5.0 6.0a7.0 3.0 0 1 0 14.0 0a7.0 3.0 0 1 0 -14.0 0z", "M5 6v12c0 1.7 3.1 3 7 3s7-1.3 7-3V6M5 12c0 1.7 3.1 3 7 3s7-1.3 7-3"),
        "vline" to listOf("M12 3v18", "M9 7h6", "M9 17h6"),
        "extended" to listOf("M3 21 21 3", "M3 17v4h4", "M17 3h4v4"),
        "ellipse" to listOf("M12 5c4.4 0 8 3.1 8 7s-3.6 7-8 7-8-3.1-8-7 3.6-7 8-7z"),
        "fib" to listOf("M5 3v18", "M19 3v18", "M5 8h14", "M5 13h14", "M5 18h14"),
        "channel" to listOf("M4 18 12 6h8L12 18z"),
        "measure" to listOf("M4 20 20 4", "M4 20h5", "M4 20v-5", "M20 4h-5", "M20 4v5"),
        "longPosition" to listOf("M7 3h10a3 3 0 0 1 3 3v12a3 3 0 0 1 -3 3H7a3 3 0 0 1 -3 -3V6a3 3 0 0 1 3 -3z", "M4 16h16", "M12 13V8", "M9.5 10.5 12 8l2.5 2.5"),
        "shortPosition" to listOf("M7 3h10a3 3 0 0 1 3 3v12a3 3 0 0 1 -3 3H7a3 3 0 0 1 -3 -3V6a3 3 0 0 1 3 -3z", "M4 8h16", "M12 11v5", "M9.5 13.5 12 16l2.5-2.5"),
        "arrowUpBar" to listOf("M4 3h16", "M12 21V8", "M6.5 13.5 12 8l5.5 5.5"),
        "arrowDownBar" to listOf("M4 21h16", "M12 3v13", "M6.5 10.5 12 16l5.5-5.5"),
        "group" to listOf("M5 3h3a2 2 0 0 1 2 2v3a2 2 0 0 1 -2 2H5a2 2 0 0 1 -2 -2V5a2 2 0 0 1 2 -2z", "M16 14h3a2 2 0 0 1 2 2v3a2 2 0 0 1 -2 2h-3a2 2 0 0 1 -2 -2v-3a2 2 0 0 1 2 -2z", "M14 7h4v4", "M7 14v4h3"),
        "ungroup" to listOf("M5 3h3a2 2 0 0 1 2 2v3a2 2 0 0 1 -2 2H5a2 2 0 0 1 -2 -2V5a2 2 0 0 1 2 -2z", "M16 14h3a2 2 0 0 1 2 2v3a2 2 0 0 1 -2 2h-3a2 2 0 0 1 -2 -2v-3a2 2 0 0 1 2 -2z", "M14 4l5 5", "M19 4l-5 5"),
        "multiselect" to listOf("M5 3h3a2 2 0 0 1 2 2v3a2 2 0 0 1 -2 2H5a2 2 0 0 1 -2 -2V5a2 2 0 0 1 2 -2z", "M16 14h3a2 2 0 0 1 2 2v3a2 2 0 0 1 -2 2h-3a2 2 0 0 1 -2 -2v-3a2 2 0 0 1 2 -2z", "M17 4v5", "M14.5 6.5h5"),
        "lineStyle" to listOf("M3 12h3", "M8 12h3", "M13 12h3", "M18 12h3"),
        "lineWeight" to listOf("M5 9h14", "M5 15h14", "M3 5v4M21 5v4", "M3 13v4M21 13v4"),
        "channelWidth" to listOf("M4 19 16 7", "M8 22 20 10", "M14 5l2.5-2.5", "M17 13l2.5-2.5"),
        "attach" to listOf("M12 3v10", "M8 9l4 4 4-4", "M5 16v3a2 2 0 0 0 2 2h10a2 2 0 0 0 2 -2v-3"),
        "paperclip" to listOf("M21 11.5 12.8 19.7a5.5 5.5 0 0 1 -7.8 -7.8l8.2 -8.2a3.7 3.7 0 0 1 5.2 5.2l-8.2 8.2a1.9 1.9 0 0 1 -2.6 -2.6l7.6 -7.6"),
        "indicators" to listOf("M3 17l5-8 5 5 8-11", "M4 20h16"),
        "candle" to listOf("M12 3v4M12 17v4", "M10.5 7h3a1.5 1.5 0 0 1 1.5 1.5v7a1.5 1.5 0 0 1 -1.5 1.5h-3a1.5 1.5 0 0 1 -1.5 -1.5v-7a1.5 1.5 0 0 1 1.5 -1.5z"),
        "stop" to listOf("M7 7h10v10H7z"),
        "chevron" to listOf("m9 6 6 6-6 6"),
        "columns" to listOf("M7 4h10a3 3 0 0 1 3 3v10a3 3 0 0 1 -3 3h-10a3 3 0 0 1 -3 -3v-10a3 3 0 0 1 3 -3z", "M12 4v16"),
        "monitor" to listOf("M6 4h12a3 3 0 0 1 3 3v6a3 3 0 0 1 -3 3h-12a3 3 0 0 1 -3 -3v-6a3 3 0 0 1 3 -3z", "M8 20h8M12 16v4"),
        "unlock" to listOf("M5 10h14v11H5z", "M8 10V7a4 4 0 0 1 7-2.6"),
        "function" to listOf("M10 20c1.4 0 2-1 2.4-3l1.6-9c.4-2 1-3 2.6-3M8.5 12h6", "M15.5 15.5l4 4M19.5 15.5l-4 4"),
        "playTrail" to listOf("M7 4l13 8-13 8z"),
        "rewind" to listOf("M11 6 4 12l7 6zM20 6l-7 6 7 6z"),
        "smile" to listOf("M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18z", "M8.5 10v.5", "M15.5 10v.5", "M8.5 14.5c1 1.4 2.2 2 3.5 2s2.5-.6 3.5-2"),
    )

    val FILLED: Set<String> = setOf("bolt", "play", "playTrail", "star", "pause")

    private val cache = mutableMapOf<String, List<Path>>()

    /**
     * True when the icon sheet really draws this mark; callers use it to fall
     * back to Classic. The approved sheet's sixty-nine glyphs count even when
     * the legacy 24-unit map does not name them, which is what keeps the chart
     * rail from falling back to a line icon for a mark the sheet owns.
     */
    fun has(name: String): Boolean = BENTO_SHEET_GLYPHS.containsKey(name) || PATHS.containsKey(name)

    fun paths(name: String): List<Path> = synchronized(cache) {
        cache.getOrPut(name) {
            (PATHS[name] ?: PATHS.getValue("info")).map { data ->
                PathParser().parsePathString(data).toPath()
            }
        }
    }
}

/**
 * The menu mark — the same artwork as `js/bento/icons.js`, drawn with Compose.
 *
 * Not a line glyph on a badge: a sixteen-lobed seal in the accent with three ink
 * bars printed across it, the third one shorter. The seal is the supplied
 * icon's own 64-unit outline (240 points, four-fold symmetric); the bars are the
 * same box, five units wide with round caps. Colours are the palette's `accent`
 * and `onAccent`, so the mark is the lime in the dark themes and takes the
 * theme's action colour where the palette says so — never a hard-coded hex.
 */
private val MENU_SEAL_D = (
    "M 32.00 1.90 L 32.79 1.97 L 33.56 2.17 L 34.32 2.49 L 35.06 2.92 L 35.76 3.45 L 36.43 4.05 L 37.06 4.69 L 37.66 5.37 L 38.23 6.04 L 38.78 6.69 L 39.32 7.30 "+
    "L 39.85 7.85 L 40.39 8.32 L 40.94 8.70 L 41.53 9.00 L 42.15 9.20 L 42.82 9.32 L 43.53 9.37 L 44.29 9.36 L 45.10 9.31 L 45.95 9.24 L 46.83 9.16 L 47.73 9.11 "+
    "L 48.64 9.10 L 49.53 9.15 L 50.40 9.28 L 51.23 9.49 L 51.99 9.80 L 52.68 10.21 L 53.28 10.72 L 53.79 11.32 L 54.20 12.01 L 54.51 12.77 L 54.72 13.60 L 54.85 14.47 "+
    "L 54.90 15.36 L 54.89 16.27 L 54.84 17.17 L 54.76 18.05 L 54.69 18.90 L 54.64 19.71 L 54.63 20.47 L 54.68 21.18 L 54.80 21.85 L 55.00 22.47 L 55.30 23.06 L 55.68 23.61 "+
    "L 56.15 24.15 L 56.70 24.68 L 57.31 25.22 L 57.96 25.77 L 58.63 26.34 L 59.31 26.94 L 59.95 27.57 L 60.55 28.24 L 61.08 28.94 L 61.51 29.68 L 61.83 30.44 L 62.03 31.21 "+
    "L 62.10 32.00 L 62.03 32.79 L 61.83 33.56 L 61.51 34.32 L 61.08 35.06 L 60.55 35.76 L 59.95 36.43 L 59.31 37.06 L 58.63 37.66 L 57.96 38.23 L 57.31 38.78 L 56.70 39.32 "+
    "L 56.15 39.85 L 55.68 40.39 L 55.30 40.94 L 55.00 41.53 L 54.80 42.15 L 54.68 42.82 L 54.63 43.53 L 54.64 44.29 L 54.69 45.10 L 54.76 45.95 L 54.84 46.83 L 54.89 47.73 "+
    "L 54.90 48.64 L 54.85 49.53 L 54.72 50.40 L 54.51 51.23 L 54.20 51.99 L 53.79 52.68 L 53.28 53.28 L 52.68 53.79 L 51.99 54.20 L 51.23 54.51 L 50.40 54.72 L 49.53 54.85 "+
    "L 48.64 54.90 L 47.73 54.89 L 46.83 54.84 L 45.95 54.76 L 45.10 54.69 L 44.29 54.64 L 43.53 54.63 L 42.82 54.68 L 42.15 54.80 L 41.53 55.00 L 40.94 55.30 L 40.39 55.68 "+
    "L 39.85 56.15 L 39.32 56.70 L 38.78 57.31 L 38.23 57.96 L 37.66 58.63 L 37.06 59.31 L 36.43 59.95 L 35.76 60.55 L 35.06 61.08 L 34.32 61.51 L 33.56 61.83 L 32.79 62.03 "+
    "L 32.00 62.10 L 31.21 62.03 L 30.44 61.83 L 29.68 61.51 L 28.94 61.08 L 28.24 60.55 L 27.57 59.95 L 26.94 59.31 L 26.34 58.63 L 25.77 57.96 L 25.22 57.31 L 24.68 56.70 "+
    "L 24.15 56.15 L 23.61 55.68 L 23.06 55.30 L 22.47 55.00 L 21.85 54.80 L 21.18 54.68 L 20.47 54.63 L 19.71 54.64 L 18.90 54.69 L 18.05 54.76 L 17.17 54.84 L 16.27 54.89 "+
    "L 15.36 54.90 L 14.47 54.85 L 13.60 54.72 L 12.77 54.51 L 12.01 54.20 L 11.32 53.79 L 10.72 53.28 L 10.21 52.68 L 9.80 51.99 L 9.49 51.23 L 9.28 50.40 L 9.15 49.53 "+
    "L 9.10 48.64 L 9.11 47.73 L 9.16 46.83 L 9.24 45.95 L 9.31 45.10 L 9.36 44.29 L 9.37 43.53 L 9.32 42.82 L 9.20 42.15 L 9.00 41.53 L 8.70 40.94 L 8.32 40.39 "+
    "L 7.85 39.85 L 7.30 39.32 L 6.69 38.78 L 6.04 38.23 L 5.37 37.66 L 4.69 37.06 L 4.05 36.43 L 3.45 35.76 L 2.92 35.06 L 2.49 34.32 L 2.17 33.56 L 1.97 32.79 "+
    "L 1.90 32.00 L 1.97 31.21 L 2.17 30.44 L 2.49 29.68 L 2.92 28.94 L 3.45 28.24 L 4.05 27.57 L 4.69 26.94 L 5.37 26.34 L 6.04 25.77 L 6.69 25.22 L 7.30 24.68 "+
    "L 7.85 24.15 L 8.32 23.61 L 8.70 23.06 L 9.00 22.47 L 9.20 21.85 L 9.32 21.18 L 9.37 20.47 L 9.36 19.71 L 9.31 18.90 L 9.24 18.05 L 9.16 17.17 L 9.11 16.27 "+
    "L 9.10 15.36 L 9.15 14.47 L 9.28 13.60 L 9.49 12.77 L 9.80 12.01 L 10.21 11.32 L 10.72 10.72 L 11.32 10.21 L 12.01 9.80 L 12.77 9.49 L 13.60 9.28 L 14.47 9.15 "+
    "L 15.36 9.10 L 16.27 9.11 L 17.17 9.16 L 18.05 9.24 L 18.90 9.31 L 19.71 9.36 L 20.47 9.37 L 21.18 9.32 L 21.85 9.20 L 22.47 9.00 L 23.06 8.70 L 23.61 8.32 "+
    "L 24.15 7.85 L 24.68 7.30 L 25.22 6.69 L 25.77 6.04 L 26.34 5.37 L 26.94 4.69 L 27.57 4.05 L 28.24 3.45 L 28.94 2.92 L 29.68 2.49 L 30.44 2.17 L 31.21 1.97 "
).trim()
private const val MENU_BARS_D = "M20 23h24M20 32h24M20 41h15"
/** The box both halves are drawn in. */
private const val MENU_BOX = 64f

@Composable
fun BentoMenuMark(
    modifier: Modifier = Modifier,
    size: Dp = 26.dp,
    seal: Color? = null,
    ink: Color? = null,
) {
    val b = Dossier.bento
    val sealColor = seal ?: b.accent
    val inkColor = ink ?: b.onAccent
    val sealPath = remember { sheetPath(MENU_SEAL_D) }
    val barPath = remember { sheetPath(MENU_BARS_D) }
    Canvas(modifier.size(size)) {
        val factor = this.size.minDimension / MENU_BOX
        scale(scaleX = factor, scaleY = factor, pivot = Offset.Zero) {
            drawPath(sealPath, color = sealColor, style = Fill)
            // Five units of the 64 box — the supplied stroke weight, proportionally.
            drawPath(barPath, color = inkColor, style = Stroke(width = 5f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

private val BENTO_TICK_FILL = Color(0xFFB9E92B)
private val BENTO_TICK_INK = Color(0xFF17151F)
private val BENTO_TICK_CIRCLES = arrayOf(
    floatArrayOf(26f, 26f, 18f),
    floatArrayOf(26f, 9f, 8f),
    floatArrayOf(38f, 14f, 8f),
    floatArrayOf(43f, 26f, 8f),
    floatArrayOf(38f, 38f, 8f),
    floatArrayOf(26f, 43f, 8f),
    floatArrayOf(14f, 38f, 8f),
    floatArrayOf(9f, 26f, 8f),
    floatArrayOf(14f, 14f, 8f),
)

/** The 8-petal lime tick mark (`tick.svg`, 52-unit viewBox). */
@Composable
fun BentoTickMark(
    modifier: Modifier = Modifier,
    size: Dp = 36.dp,
) {
    Canvas(modifier.size(size)) {
        val unit = this.size.minDimension / 52f
        for (circle in BENTO_TICK_CIRCLES) {
            drawCircle(
                color = BENTO_TICK_FILL,
                radius = circle[2] * unit,
                center = Offset(circle[0] * unit, circle[1] * unit),
            )
        }
        val check = Path().apply {
            moveTo(16f * unit, 27f * unit)
            lineTo(23f * unit, 34f * unit)
            lineTo(37f * unit, 19f * unit)
        }
        drawPath(
            path = check,
            color = BENTO_TICK_INK,
            style = Stroke(width = 5f * unit, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
    }
}

/** Parsed sheet outlines, so a two-tone glyph is parsed once, not every frame. */
private val sheetPathCache = mutableMapOf<String, Path>()

private fun sheetPath(d: String): Path = synchronized(sheetPathCache) {
    sheetPathCache.getOrPut(d) { PathParser().parsePathString(d).toPath() }
}

/**
 * The sheet's glyph — a 28 % backing tone, its solid ink dots and one 2.2 line.
 *
 * It is drawn straight into a 24-unit box and scaled by the caller's size, so
 * the same drawing serves a 14 dp inline mark and a 120 dp hero badge: vectors
 * do not get soft when they get big.
 */
@Composable
private fun BentoSheetGlyphCanvas(
    art: BentoSheetGlyph,
    ink: Color,
    modifier: Modifier,
) {
    Canvas(modifier) {
        val factor = this.size.minDimension / 24f
        scale(scaleX = factor, scaleY = factor, pivot = Offset.Zero) {
            val backing = ink.copy(alpha = ink.alpha * 0.28f)
            art.fill.forEach { d -> drawPath(sheetPath(d), backing) }
            art.solid.forEach { d -> drawPath(sheetPath(d), ink) }
            art.stroke.forEachIndexed { index, d ->
                drawPath(
                    sheetPath(d),
                    ink,
                    style = Stroke(
                        width = art.widths.getOrElse(index) { 2.2f },
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round,
                    ),
                )
            }
        }
    }
}

/**
 * One icon of the sheet: its pair, its two-tone drawing.
 *
 * `quiet` asks for the palette's resting flower instead of the sheet's tint —
 * the sheet's own "quiet" row, for dense chrome where sixteen tints would read
 * as a swatch board rather than a toolbar. A caller's `shape` still wins for a
 * section that dresses all of its marks alike, and danger still forces the
 * tilted squircle.
 */
@Composable
fun BentoGlyph(
    name: String,
    modifier: Modifier = Modifier,
    size: Dp = 20.dp,
    tint: Color = Dossier.colors.muted,
    decorated: Boolean = true,
    state: BentoGlyphState = BentoGlyphState.DEFAULT,
    /** Which silhouette this section wears; null keeps the sheet's own pair. */
    shape: BentoBadgeShape? = null,
    /** Print the silhouette as a watermark on a coloured card (the checklist groups). */
    flower: Color? = null,
    flowerInk: Color? = null,
    /** Dense chrome: the palette's resting flower, not the icon's own tint. */
    quiet: Boolean = false,
    /** Pure stroke vector path without the icon sheet's translucent backing fill. */
    plain: Boolean = false,
) {
    // The menu button is the seal, not a glyph on a badge: the artwork carries
    // its own silhouette and its own two inks.
    if (name == "menu") {
        BentoMenuMark(modifier.size(size))
        return
    }
    val art = remember(name) { BENTO_SHEET_GLYPHS[name] }
    val paths = remember(name) { BentoGlyphPaths.paths(name) }
    val filled = remember(name) { name in BentoGlyphPaths.FILLED }
    if (decorated && !plain) {
        val base = bentoBadgeStyle(name, state, quiet)
        val badge = if (flower != null) base.copy(background = flower, ink = flowerInk ?: flower) else base
        // A danger mark is the tilted squircle whatever the section asked for.
        val silhouette = when {
            badge.state == BentoGlyphState.DANGER -> BentoBadgeShape.SQUIRCLE
            else -> shape ?: art?.shape ?: BentoBadgeShape.FLOWER
        }
        BentoBadgeFrame(badge, modifier.size(size * 1.35f).alpha(tint.alpha), silhouette) {
            if (art != null) {
                BentoSheetGlyphCanvas(art, badge.ink, Modifier.fillMaxSize(0.70f))
            } else {
                BentoGlyphCanvas(paths, filled, badge.ink, Modifier.fillMaxSize(0.70f), 2.3f)
            }
        }
    } else if (art != null && !plain) {
        BentoSheetGlyphCanvas(art, tint, modifier.size(size))
    } else {
        BentoGlyphCanvas(paths, filled, tint, modifier.size(size), if (plain) 2.3f else 1.8f)
    }
}

@Composable
private fun BentoGlyphCanvas(
    paths: List<Path>,
    filled: Boolean,
    tint: Color,
    modifier: Modifier,
    strokeWidth: Float,
) {
    Canvas(modifier) {
        val factor = this.size.minDimension / 24f
        scale(scaleX = factor, scaleY = factor, pivot = Offset.Zero) {
            val style = if (filled) Fill else Stroke(
                width = strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round,
            )
            paths.forEach { path -> drawPath(path = path, color = tint, style = style) }
        }
    }
}
