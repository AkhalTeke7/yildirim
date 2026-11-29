package com.pricealert.dossier.ui.bento

import androidx.compose.ui.graphics.Color

/**
 * The Bento icon sheet, adapted — sixteen silhouettes and sixty-nine two-tone
 * glyphs, with key outlines reinforced for legibility.
 *
 * This is the phone's copy of `js/bento/icon-sheet.js`; the two files carry the
 * same numbers, in the sheet's own 100-unit badge box and 24-unit glyph grid, so
 * a badge on the handset and the same badge in the browser are one drawing. The
 * sheet is vectors end to end: `BentoGlyph` paints these paths at whatever size
 * a caller asks for, which is why a 120 dp mark is as clean as a 22 dp one and
 * nothing here is ever scaled up from a small bitmap.
 *
 * The six tints are the sheet's pastels and the ink on them is the sheet's one
 * deep ink, [BENTO_TINT_INK]. A tint is a backing for a drawing, never a page
 * colour, so the pair does not change with the palette.
 */
internal enum class BentoTint(val fill: Color) {
    PEACH(Color(0xFFFFB08A)),
    AMBER(Color(0xFFFFC65C)),
    MINT(Color(0xFF6FE0B4)),
    LILAC(Color(0xFFCFC3FF)),
    SKY(Color(0xFFA9C8FF)),
    ROSE(Color(0xFFFF9DB8)),
}

/** The ink every tinted glyph takes — the sheet's own `#1b1426`. */
internal val BENTO_TINT_INK = Color(0xFF1B1426)

/**
 * One silhouette built from the three primitives the sheet uses.
 *
 *   [Dot]      a circle — the whole vocabulary of lobes
 *   [Rounded]  a rounded square, with the sheet's rotation where it has one
 *   [Closed]   a closed path, stroked fat and round-joined when [Closed.stroke]
 *              is non-zero (the hexagon, the octagon, the shield)
 */
internal sealed interface BentoShapePart {
    data class Dot(val cx: Float, val cy: Float, val r: Float) : BentoShapePart
    data class Rounded(
        val x: Float,
        val y: Float,
        val w: Float,
        val h: Float,
        val r: Float,
        val rotate: Float = 0f,
    ) : BentoShapePart
    data class Closed(val d: String, val stroke: Float = 0f) : BentoShapePart
}

/**
 * The sheet's glyph: its pair, and the three layers of the drawing.
 *
 * `stroke` is the 2.2 line (with the sheet's few thinner accents in `widths`),
 * `fill` the 28 % backing tone and `solid` the full-strength ink dots.
 */
internal data class BentoSheetGlyph(
    val shape: BentoBadgeShape,
    val tone: BentoTint,
    val stroke: List<String> = emptyList(),
    val widths: List<Float> = emptyList(),
    val fill: List<String> = emptyList(),
    val solid: List<String> = emptyList(),
)

/** The silhouettes, `sh0`…`sh15` of the sheet, in its order. */
internal val BENTO_SHAPE_PARTS: Map<BentoBadgeShape, List<BentoShapePart>> = mapOf(
    BentoBadgeShape.FLOWER to listOf(
        BentoShapePart.Dot(50f, 50f, 31f),
        BentoShapePart.Dot(83f, 50f, 16f),
        BentoShapePart.Dot(73.3f, 73.3f, 16f),
        BentoShapePart.Dot(50f, 83f, 16f),
        BentoShapePart.Dot(26.7f, 73.3f, 16f),
        BentoShapePart.Dot(17f, 50f, 16f),
        BentoShapePart.Dot(26.7f, 26.7f, 16f),
        BentoShapePart.Dot(50f, 17f, 16f),
        BentoShapePart.Dot(73.3f, 26.7f, 16f),
    ),
    BentoBadgeShape.BLOB to listOf(
        BentoShapePart.Closed("M50 3c6 0 9 6 14 8s12-1 16 4 1 11 3 16 8 8 8 14-6 9-8 14 1 12-4 16-11 1-16 3-8 8-14 8-9-6-14-8-12 1-16-4-1-11-3-16-8-8-8-14 6-9 8-14-1-12 4-16 11-1 16-3 8-8 14-8z"),
    ),
    BentoBadgeShape.SQUIRCLE to listOf(
        BentoShapePart.Rounded(10f, 10f, 80f, 80f, 28f, 14f),
    ),
    BentoBadgeShape.CLOUD to listOf(
        BentoShapePart.Dot(28f, 62f, 20f),
        BentoShapePart.Dot(50f, 44f, 25f),
        BentoShapePart.Dot(73f, 62f, 19f),
        BentoShapePart.Rounded(28f, 54f, 45f, 28f, 0f),
    ),
    BentoBadgeShape.CIRCLE to listOf(
        BentoShapePart.Dot(50f, 50f, 46f),
    ),
    BentoBadgeShape.DIAMOND to listOf(
        BentoShapePart.Rounded(14f, 14f, 72f, 72f, 22f),
        BentoShapePart.Rounded(14f, 14f, 72f, 72f, 22f, 45f),
    ),
    BentoBadgeShape.HEX to listOf(
        BentoShapePart.Closed("M50 12 82 31V69L50 88 18 69V31z", 12f),
    ),
    BentoBadgeShape.ROSETTE to listOf(
        BentoShapePart.Dot(50f, 50f, 27f),
        BentoShapePart.Dot(79f, 50f, 18f),
        BentoShapePart.Dot(64.5f, 75.1f, 18f),
        BentoShapePart.Dot(35.5f, 75.1f, 18f),
        BentoShapePart.Dot(21f, 50f, 18f),
        BentoShapePart.Dot(35.5f, 24.9f, 18f),
        BentoShapePart.Dot(64.5f, 24.9f, 18f),
    ),
    BentoBadgeShape.BLOOM to listOf(
        BentoShapePart.Dot(50f, 50f, 28f),
        BentoShapePart.Dot(50f, 26f, 25f),
        BentoShapePart.Dot(74f, 50f, 25f),
        BentoShapePart.Dot(50f, 74f, 25f),
        BentoShapePart.Dot(26f, 50f, 25f),
    ),
    BentoBadgeShape.LEAF to listOf(
        BentoShapePart.Closed("M52 6C70 4 92 16 94 38c2 20-8 28-8 42 0 10-12 16-26 14C42 92 34 98 20 88 4 76 8 60 8 46 8 24 30 8 52 6z"),
    ),
    BentoBadgeShape.PILL to listOf(
        BentoShapePart.Rounded(8f, 22f, 84f, 56f, 28f, -18f),
    ),
    BentoBadgeShape.OCTAGON to listOf(
        BentoShapePart.Closed("M34 10h32l24 24v32L66 90H34L10 66V34z", 8f),
    ),
    BentoBadgeShape.SHIELD to listOf(
        BentoShapePart.Closed("M50 8 86 20v28c0 22-15 35-36 44C29 83 14 70 14 48V20z", 6f),
    ),
    BentoBadgeShape.QUARTER to listOf(
        BentoShapePart.Closed("M8 8h42a42 42 0 0 1 42 42v42H50A42 42 0 0 1 8 50z"),
    ),
    BentoBadgeShape.SUN to listOf(
        BentoShapePart.Dot(50f, 50f, 36f),
        BentoShapePart.Dot(89f, 50f, 10f),
        BentoShapePart.Dot(81.6f, 72.9f, 10f),
        BentoShapePart.Dot(62.1f, 87.1f, 10f),
        BentoShapePart.Dot(37.9f, 87.1f, 10f),
        BentoShapePart.Dot(18.4f, 72.9f, 10f),
        BentoShapePart.Dot(11f, 50f, 10f),
        BentoShapePart.Dot(18.4f, 27.1f, 10f),
        BentoShapePart.Dot(37.9f, 12.9f, 10f),
        BentoShapePart.Dot(62.1f, 12.9f, 10f),
        BentoShapePart.Dot(81.6f, 27.1f, 10f),
    ),
    BentoBadgeShape.CROSS to listOf(
        BentoShapePart.Rounded(34f, 6f, 32f, 88f, 16f),
        BentoShapePart.Rounded(6f, 34f, 88f, 32f, 16f),
        BentoShapePart.Dot(50f, 50f, 30f),
    ),
)

/** The sheet's glyphs, by the name the kit calls them. */
internal val BENTO_SHEET_GLYPHS: Map<String, BentoSheetGlyph> = mapOf(
    "ai" to BentoSheetGlyph(
        BentoBadgeShape.CLOUD, BentoTint.MINT,
        stroke = listOf("M18 16v5M15.5 18.5h5"),
        widths = listOf(1.9f),
        fill = listOf("M11 3c.6 4 2 5.4 6 6-4 .6-5.4 2-6 6-.6-4-2-5.4-6-6 4-.6 5.4-2 6-6z"),
        solid = listOf("M17.8 4.8a1.2 1.2 0 1 0 2.4 0a1.2 1.2 0 1 0 -2.4 0z"),
    ),
    "analyze" to BentoSheetGlyph(
        BentoBadgeShape.LEAF, BentoTint.PEACH,
        stroke = listOf("M3 12h4l3-8 4 16 3-8h4"),
        widths = listOf(2.2f),
        fill = listOf("M3 12h4l3-8 4 16 3-8h4V21H3z"),
        solid = listOf("M8.5 4a1.5 1.5 0 1 0 3 0a1.5 1.5 0 1 0 -3 0z"),
    ),
    "back" to BentoSheetGlyph(
        BentoBadgeShape.ROSETTE, BentoTint.PEACH,
        stroke = listOf("m17.5 5.5-7 6.5 7 6.5M6.5 8v8"),
        widths = listOf(2.2f),
        fill = listOf("M17.5 5.5v13l-7-6.5z"),
    ),
    "bell" to BentoSheetGlyph(
        BentoBadgeShape.BLOB, BentoTint.AMBER,
        stroke = listOf("M12 3.6c-3.3 0-5.5 2.4-5.5 5.7v3.1c0 1.2-.5 2.3-1.4 3.2L4 16.7h16l-1.1-1.1c-.9-.9-1.4-2-1.4-3.2V9.3c0-3.3-2.2-5.7-5.5-5.7z", "M12 2v1.6", "M9 9.6a3.1 3.1 0 0 1 2-2.4", "M2.8 9.2c.3-1.8 1-3.2 2-4.2M21.2 9.2c-.3-1.8-1-3.2-2-4.2"),
        widths = listOf(2f, 2.2f, 1.6f, 1.8f),
        fill = listOf("M12 3.6c-3.3 0-5.5 2.4-5.5 5.7v3.1c0 1.2-.5 2.3-1.4 3.2L4 16.7h16l-1.1-1.1c-.9-.9-1.4-2-1.4-3.2V9.3c0-3.3-2.2-5.7-5.5-5.7z"),
        solid = listOf("M10.3 19.8a1.7 1.7 0 1 0 3.4 0a1.7 1.7 0 1 0 -3.4 0z"),
    ),
    "bolt" to BentoSheetGlyph(
        BentoBadgeShape.SQUIRCLE, BentoTint.PEACH,
        fill = listOf("M13 3 6 13.5h5L10 21l8-11h-5z"),
        solid = listOf("M3.5 6.5a1 1 0 1 0 2 0a1 1 0 1 0 -2 0z", "M18.5 17.5a1 1 0 1 0 2 0a1 1 0 1 0 -2 0z"),
    ),
    "cal" to BentoSheetGlyph(
        BentoBadgeShape.SUN, BentoTint.LILAC,
        stroke = listOf("M4 10.5h16M8.5 3.5v3.5M15.5 3.5v3.5"),
        widths = listOf(2.2f),
        fill = listOf("M7.5 5.5h9a3.5 3.5 0 0 1 3.5 3.5v7.5a3.5 3.5 0 0 1 -3.5 3.5h-9a3.5 3.5 0 0 1 -3.5 -3.5v-7.5a3.5 3.5 0 0 1 3.5 -3.5z"),
        solid = listOf("M7.3 14.5a1.2 1.2 0 1 0 2.4 0a1.2 1.2 0 1 0 -2.4 0z", "M10.8 14.5a1.2 1.2 0 1 0 2.4 0a1.2 1.2 0 1 0 -2.4 0z", "M14.3 14.5a1.2 1.2 0 1 0 2.4 0a1.2 1.2 0 1 0 -2.4 0z", "M7.3 17.2a1.2 1.2 0 1 0 2.4 0a1.2 1.2 0 1 0 -2.4 0z"),
    ),
    "check" to BentoSheetGlyph(
        BentoBadgeShape.FLOWER, BentoTint.MINT,
        stroke = listOf("m7.5 11.6 1.3 1.3 2.2-2.4M13 12h4M7.5 16.6l1.3 1.3 2.2-2.4M13 17h4"),
        widths = listOf(1.9f),
        fill = listOf("M8 5H6a2 2 0 0 0-2 2v12a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V7a2 2 0 0 0-2-2h-2", "M9.6 3h4.8a1.6 1.6 0 0 1 1.6 1.6v0.8a1.6 1.6 0 0 1 -1.6 1.6h-4.8a1.6 1.6 0 0 1 -1.6 -1.6v-0.8a1.6 1.6 0 0 1 1.6 -1.6z"),
    ),
    "chevd" to BentoSheetGlyph(
        BentoBadgeShape.DIAMOND, BentoTint.SKY,
        stroke = listOf("m5.5 6.5 6.5 7 6.5-7M8.5 18h7"),
        widths = listOf(2.2f),
        fill = listOf("M5.5 6.5h13L12 13.5z"),
    ),
    "chevr" to BentoSheetGlyph(
        BentoBadgeShape.HEX, BentoTint.LILAC,
        stroke = listOf("m6.5 5.5 7 6.5-7 6.5M17.5 8v8"),
        widths = listOf(2.2f),
        fill = listOf("M6.5 5.5v13l7-6.5z"),
    ),
    "clock" to BentoSheetGlyph(
        BentoBadgeShape.SQUIRCLE, BentoTint.SKY,
        stroke = listOf("M3 12a9 9 0 1 0 18 0a9 9 0 1 0 -18 0z", "M12 7v5.3l3.3 2"),
        widths = listOf(2.2f, 2.2f),
        fill = listOf("M12 3a9 9 0 0 1 0 18z"),
    ),
    "close" to BentoSheetGlyph(
        BentoBadgeShape.BLOOM, BentoTint.ROSE,
        stroke = listOf("m8.8 8.8 6.4 6.4M15.2 8.8l-6.4 6.4"),
        widths = listOf(2.2f),
        fill = listOf("M3 12a9 9 0 1 0 18 0a9 9 0 1 0 -18 0z"),
    ),
    "copy" to BentoSheetGlyph(
        BentoBadgeShape.PILL, BentoTint.AMBER,
        stroke = listOf("M5.5 15V6.5A2.5 2.5 0 0 1 8 4h8.5", "M12.5 14h5M12.5 17h3"),
        widths = listOf(2.2f, 1.8f),
        fill = listOf("M12 9h5.5a3 3 0 0 1 3 3v5.5a3 3 0 0 1 -3 3h-5.5a3 3 0 0 1 -3 -3v-5.5a3 3 0 0 1 3 -3z"),
    ),
    "cursor" to BentoSheetGlyph(
        BentoBadgeShape.SUN, BentoTint.AMBER,
        stroke = listOf("M16.2 20.3a4.6 4.6 0 0 0 4.1-4.1"),
        widths = listOf(1.8f),
        fill = listOf("M5 3.5l13.5 6.2-5.6 1.9-2 5.9z"),
    ),
    "db" to BentoSheetGlyph(
        BentoBadgeShape.BLOOM, BentoTint.SKY,
        stroke = listOf("M5 12c0 1.7 3.1 3 7 3s7-1.3 7-3"),
        widths = listOf(2.2f),
        fill = listOf("M5 6v12c0 1.7 3.1 3 7 3s7-1.3 7-3V6", "M5 6a7 3 0 1 0 14 0a7 3 0 1 0 -14 0z"),
        solid = listOf("M15 18a1 1 0 1 0 2 0a1 1 0 1 0 -2 0z"),
    ),
    "desktop" to BentoSheetGlyph(
        BentoBadgeShape.QUARTER, BentoTint.MINT,
        stroke = listOf("M5.5 4.5h13A2.5 2.5 0 0 1 21 7v7a2.5 2.5 0 0 1-2.5 2.5h-13A2.5 2.5 0 0 1 3 14V7a2.5 2.5 0 0 1 2.5-2.5z", "M3 13h18", "M12 16.5V20M8.5 20h7"),
        widths = listOf(2f, 1.6f, 2f),
        fill = listOf("M5.5 4.5h13A2.5 2.5 0 0 1 21 7v7a2.5 2.5 0 0 1-2.5 2.5h-13A2.5 2.5 0 0 1 3 14V7a2.5 2.5 0 0 1 2.5-2.5z"),
    ),
    "edit" to BentoSheetGlyph(
        BentoBadgeShape.BLOB, BentoTint.SKY,
        stroke = listOf("m13.5 7.1 3.4 3.4M12.5 20.2h7"),
        widths = listOf(2.2f),
        fill = listOf("m4.5 19.5.9-4.3L16 4.6 19.4 8 8.8 18.6z"),
    ),
    "entry" to BentoSheetGlyph(
        BentoBadgeShape.SQUIRCLE, BentoTint.MINT,
        stroke = listOf("M4 12h9M9.5 8.5 13 12l-3.5 3.5"),
        widths = listOf(2.2f),
        fill = listOf("M18 5h0a2 2 0 0 1 2 2v10a2 2 0 0 1 -2 2h-0a2 2 0 0 1 -2 -2v-10a2 2 0 0 1 2 -2z"),
    ),
    "eraser" to BentoSheetGlyph(
        BentoBadgeShape.PILL, BentoTint.ROSE,
        stroke = listOf("m9.5 10.5 5 5M12 21h8"),
        widths = listOf(2.2f),
        fill = listOf("M5 15 14 6l5 5-7 7H8z"),
    ),
    "exit" to BentoSheetGlyph(
        BentoBadgeShape.SHIELD, BentoTint.ROSE,
        stroke = listOf("M14.5 8l4 4-4 4M18.5 12H9.5"),
        widths = listOf(2.2f),
        fill = listOf("M10 4H6.5a2 2 0 0 0-2 2v12a2 2 0 0 0 2 2H10"),
    ),
    "expand" to BentoSheetGlyph(
        BentoBadgeShape.OCTAGON, BentoTint.SKY,
        stroke = listOf("M4 9V4h5M20 9V4h-5M4 15v5h5M20 15v5h-5"),
        widths = listOf(2.2f),
        fill = listOf("M9.5 7h5a2.5 2.5 0 0 1 2.5 2.5v5a2.5 2.5 0 0 1 -2.5 2.5h-5a2.5 2.5 0 0 1 -2.5 -2.5v-5a2.5 2.5 0 0 1 2.5 -2.5z"),
    ),
    "eye" to BentoSheetGlyph(
        BentoBadgeShape.QUARTER, BentoTint.PEACH,
        stroke = listOf("M8.6 12a3.4 3.4 0 1 0 6.8 0a3.4 3.4 0 1 0 -6.8 0z"),
        widths = listOf(2.2f),
        fill = listOf("M2 12s3.6-7 10-7 10 7 10 7-3.6 7-10 7S2 12 2 12z"),
        solid = listOf("M10.7 12a1.3 1.3 0 1 0 2.6 0a1.3 1.3 0 1 0 -2.6 0z"),
    ),
    "fx" to BentoSheetGlyph(
        BentoBadgeShape.LEAF, BentoTint.AMBER,
        stroke = listOf("M4 3.5V20.5H20.5", "M7 15c1.6-5.2 3.2-6.2 4.8-3.2s3 2.8 5.9-4.8", "M7 18c4-.4 7-2.8 10.7-7.5"),
        widths = listOf(2.2f, 2.2f, 1.9f),
        fill = listOf("M15.4 7a2.3 2.3 0 1 0 4.6 0a2.3 2.3 0 1 0 -4.6 0z"),
    ),
    "globe" to BentoSheetGlyph(
        BentoBadgeShape.ROSETTE, BentoTint.SKY,
        stroke = listOf("M3.5 12a8.5 8.5 0 1 0 17 0a8.5 8.5 0 1 0 -17 0z", "M4.2 9.3h15.6M4.2 14.7h15.6", "M12 3.5c2.4 2.3 3.5 5.2 3.5 8.5s-1.1 6.2-3.5 8.5c-2.4-2.3-3.5-5.2-3.5-8.5s1.1-6.2 3.5-8.5z"),
        widths = listOf(2.1f, 1.8f, 2f),
        fill = listOf("M12 3.5a8.5 8.5 0 0 1 0 17c-2.4-2.3-3.5-5.2-3.5-8.5s1.1-6.2 3.5-8.5z"),
    ),
    "history" to BentoSheetGlyph(
        BentoBadgeShape.CROSS, BentoTint.SKY,
        stroke = listOf("M3 12a9 9 0 1 0 3-6.7L3 8M3 3v5h5M12 8v4l3 2"),
        widths = listOf(2.2f),
        fill = listOf("M4 12a8 8 0 1 0 16 0a8 8 0 1 0 -16 0z"),
        solid = listOf("M10.8 12a1.2 1.2 0 1 0 2.4 0a1.2 1.2 0 1 0 -2.4 0z"),
    ),
    "image" to BentoSheetGlyph(
        BentoBadgeShape.OCTAGON, BentoTint.PEACH,
        stroke = listOf("M7 4.5h10a3.5 3.5 0 0 1 3.5 3.5v8a3.5 3.5 0 0 1 -3.5 3.5h-10a3.5 3.5 0 0 1 -3.5 -3.5v-8a3.5 3.5 0 0 1 3.5 -3.5z", "m3.8 17 5-4 3.4 2.8L15.5 12l4.7 4.5"),
        widths = listOf(2f, 2.2f),
        fill = listOf("M7 4.5h10a3.5 3.5 0 0 1 3.5 3.5v8a3.5 3.5 0 0 1 -3.5 3.5h-10a3.5 3.5 0 0 1 -3.5 -3.5v-8a3.5 3.5 0 0 1 3.5 -3.5z"),
        solid = listOf("M7.3 9.8a1.7 1.7 0 1 0 3.4 0a1.7 1.7 0 1 0 -3.4 0z"),
    ),
    "inbox" to BentoSheetGlyph(
        BentoBadgeShape.ROSETTE, BentoTint.MINT,
        stroke = listOf("M4 13.5h5l1 2.5h4l1-2.5h5", "M12 7v4.5M9.8 9.6l2.2 2.2 2.2-2.2"),
        widths = listOf(2.2f, 1.9f),
        fill = listOf("M4 13.5 6.4 5.5h11.2L20 13.5V19a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1z"),
    ),
    "journal" to BentoSheetGlyph(
        BentoBadgeShape.DIAMOND, BentoTint.PEACH,
        stroke = listOf("M9 15h6"),
        widths = listOf(1.9f),
        fill = listOf("M5 4h10a4 4 0 0 1 4 4v12H9a4 4 0 0 1-4-4z"),
        solid = listOf("M14.5 4v6.5l-1.75-1.4L11 10.5V4z"),
    ),
    "layout" to BentoSheetGlyph(
        BentoBadgeShape.BLOB, BentoTint.LILAC,
        stroke = listOf("M7.5 4h9a3.5 3.5 0 0 1 3.5 3.5v9a3.5 3.5 0 0 1 -3.5 3.5h-9a3.5 3.5 0 0 1 -3.5 -3.5v-9a3.5 3.5 0 0 1 3.5 -3.5z", "M10 4v16M10 11.5h10"),
        widths = listOf(2.2f, 2.2f),
        fill = listOf("M10 4H7.5A3.5 3.5 0 0 0 4 7.5v9A3.5 3.5 0 0 0 7.5 20H10z"),
    ),
    "lines" to BentoSheetGlyph(
        BentoBadgeShape.HEX, BentoTint.MINT,
        stroke = listOf("M14.5 4v4.5H19", "M8.5 12.5h7M8.5 16h4.5"),
        widths = listOf(2.2f, 1.9f),
        fill = listOf("M5 4h9.5L19 8.5V20H5z"),
    ),
    "live" to BentoSheetGlyph(
        BentoBadgeShape.CIRCLE, BentoTint.MINT,
        stroke = listOf("M7.6 7.6a6.2 6.2 0 0 0 0 8.8M16.4 7.6a6.2 6.2 0 0 1 0 8.8M4.6 4.8a10.4 10.4 0 0 0 0 14.4M19.4 4.8a10.4 10.4 0 0 1 0 14.4"),
        widths = listOf(2.2f),
        fill = listOf("M6.8 12a5.2 5.2 0 1 0 10.4 0a5.2 5.2 0 1 0 -10.4 0z"),
        solid = listOf("M9.7 12a2.3 2.3 0 1 0 4.6 0a2.3 2.3 0 1 0 -4.6 0z"),
    ),
    "long" to BentoSheetGlyph(
        BentoBadgeShape.SUN, BentoTint.MINT,
        stroke = listOf("M3 17l6-6 4 4 8-8M15 7h6v6"),
        widths = listOf(2.2f),
        fill = listOf("M3 17l6-6 4 4 8-8V21H3z"),
    ),
    "markets" to BentoSheetGlyph(
        BentoBadgeShape.CIRCLE, BentoTint.SKY,
        stroke = listOf("M4 4v16h16", "M8 6v10M13 4v13M18 8v9"),
        widths = listOf(1.8f, 1.7f),
        fill = listOf("M6.5 9h3v5h-3z", "M11.5 7h3v7h-3z", "M16.5 10h3v4h-3z"),
        solid = listOf("M6.5 9h3v5h-3z", "M16.5 10h3v4h-3z"),
    ),
    "settings" to BentoSheetGlyph(
        BentoBadgeShape.CIRCLE, BentoTint.LILAC,
        stroke = listOf("M12 3v2M12 19v2M3 12h2M19 12h2M5.6 5.6l1.4 1.4M17 17l1.4 1.4M18.4 5.6L17 7M7 17l-1.4 1.4", "M6.5 12a5.5 5.5 0 1 0 11 0a5.5 5.5 0 0 0 -11 0z"),
        widths = listOf(2f, 1.8f),
        solid = listOf("M10.5 12a1.5 1.5 0 1 0 3 0a1.5 1.5 0 0 0 -3 0z"),
    ),
    "menu" to BentoSheetGlyph(
        BentoBadgeShape.FLOWER, BentoTint.SKY,
        stroke = listOf("M4 6.5h16M4 12h10M4 17.5h14"),
        widths = listOf(2.2f),
        fill = listOf("M5.5 9.5h9a2.5 2.5 0 0 1 2.5 2.5v0a2.5 2.5 0 0 1 -2.5 2.5h-9a2.5 2.5 0 0 1 -2.5 -2.5v-0a2.5 2.5 0 0 1 2.5 -2.5z"),
        solid = listOf("M17.4 12a1.6 1.6 0 1 0 3.2 0a1.6 1.6 0 1 0 -3.2 0z"),
    ),
    "minus" to BentoSheetGlyph(
        BentoBadgeShape.CIRCLE, BentoTint.ROSE,
        stroke = listOf("M8.5 12h7"),
        widths = listOf(2.2f),
        fill = listOf("M10 4h4a6 6 0 0 1 6 6v4a6 6 0 0 1 -6 6h-4a6 6 0 0 1 -6 -6v-4a6 6 0 0 1 6 -6z"),
    ),
    "moon" to BentoSheetGlyph(
        BentoBadgeShape.CLOUD, BentoTint.LILAC,
        fill = listOf("M20 14.5A8 8 0 0 1 9.5 4 8 8 0 1 0 20 14.5z"),
        solid = listOf("M16.3 5.5a1.2 1.2 0 1 0 2.4 0a1.2 1.2 0 1 0 -2.4 0z", "M19.5 9a0.8 0.8 0 1 0 1.6 0a0.8 0.8 0 1 0 -1.6 0z"),
    ),
    "news" to BentoSheetGlyph(
        BentoBadgeShape.HEX, BentoTint.AMBER,
        stroke = listOf("M14.5 8.5h2.5M14.5 12h2.5M7 15.8h10"),
        widths = listOf(1.9f),
        fill = listOf("M6.5 4.5h11a3 3 0 0 1 3 3v9a3 3 0 0 1 -3 3h-11a3 3 0 0 1 -3 -3v-9a3 3 0 0 1 3 -3z", "M8 8h3a1 1 0 0 1 1 1v2.5a1 1 0 0 1 -1 1h-3a1 1 0 0 1 -1 -1v-2.5a1 1 0 0 1 1 -1z"),
    ),
    "note" to BentoSheetGlyph(
        BentoBadgeShape.PILL, BentoTint.MINT,
        stroke = listOf("M14.5 4v4.5H19", "M8.5 12.5h7M8.5 16h4.5"),
        widths = listOf(2.2f, 1.9f),
        fill = listOf("M5 4h9.5L19 8.5V20H5z"),
    ),
    "pen" to BentoSheetGlyph(
        BentoBadgeShape.CLOUD, BentoTint.SKY,
        stroke = listOf("m12.2 6.8 5 5"),
        widths = listOf(2.2f),
        fill = listOf("M4.5 19h9a1.5 1.5 0 0 1 1.5 1.5v0a1.5 1.5 0 0 1 -1.5 1.5h-9a1.5 1.5 0 0 1 -1.5 -1.5v-0a1.5 1.5 0 0 1 1.5 -1.5z", "m14 5 5 5-8 8H6v-5z"),
    ),
    "plus" to BentoSheetGlyph(
        BentoBadgeShape.LEAF, BentoTint.MINT,
        stroke = listOf("M12 8.5v7M8.5 12h7"),
        widths = listOf(2.2f),
        fill = listOf("M10 4h4a6 6 0 0 1 6 6v4a6 6 0 0 1 -6 6h-4a6 6 0 0 1 -6 -6v-4a6 6 0 0 1 6 -6z"),
    ),
    "posdown" to BentoSheetGlyph(
        BentoBadgeShape.BLOB, BentoTint.ROSE,
        stroke = listOf("M8 4h8a4 4 0 0 1 4 4v8a4 4 0 0 1 -4 4h-8a4 4 0 0 1 -4 -4v-8a4 4 0 0 1 4 -4z", "M4 10h16", "M12 12.2V17M9.7 14.8l2.3 2.3 2.3-2.3", "M9 6.7h6"),
        widths = listOf(2.2f, 2.2f, 1.9f, 1.9f),
        fill = listOf("M4 10v6a4 4 0 0 0 4 4h8a4 4 0 0 0 4-4v-6z"),
        solid = listOf("M10.6 10a1.4 1.4 0 1 0 2.8 0a1.4 1.4 0 1 0 -2.8 0z"),
    ),
    "posup" to BentoSheetGlyph(
        BentoBadgeShape.BLOB, BentoTint.MINT,
        stroke = listOf("M8 4h8a4 4 0 0 1 4 4v8a4 4 0 0 1 -4 4h-8a4 4 0 0 1 -4 -4v-8a4 4 0 0 1 4 -4z", "M4 14h16", "M12 11.8V7M9.7 9.2 12 6.9l2.3 2.3", "M9 17.3h6"),
        widths = listOf(2.2f, 2.2f, 1.9f, 1.9f),
        fill = listOf("M4 14V8a4 4 0 0 1 4-4h8a4 4 0 0 1 4 4v6z"),
        solid = listOf("M10.6 14a1.4 1.4 0 1 0 2.8 0a1.4 1.4 0 1 0 -2.8 0z"),
    ),
    "ray" to BentoSheetGlyph(
        BentoBadgeShape.ROSETTE, BentoTint.LILAC,
        stroke = listOf("M6.8 17.2 19.5 4.5M13.5 4.5h6v6"),
        widths = listOf(2.2f),
        fill = listOf("M2.8 19a2.2 2.2 0 1 0 4.4 0a2.2 2.2 0 1 0 -4.4 0z"),
    ),
    "rect" to BentoSheetGlyph(
        BentoBadgeShape.CROSS, BentoTint.AMBER,
        fill = listOf("M7 6.5h10a2.5 2.5 0 0 1 2.5 2.5v6a2.5 2.5 0 0 1 -2.5 2.5h-10a2.5 2.5 0 0 1 -2.5 -2.5v-6a2.5 2.5 0 0 1 2.5 -2.5z"),
        solid = listOf("M2.9 6.5a1.6 1.6 0 1 0 3.2 0a1.6 1.6 0 1 0 -3.2 0z", "M17.9 6.5a1.6 1.6 0 1 0 3.2 0a1.6 1.6 0 1 0 -3.2 0z", "M2.9 17.5a1.6 1.6 0 1 0 3.2 0a1.6 1.6 0 1 0 -3.2 0z", "M17.9 17.5a1.6 1.6 0 1 0 3.2 0a1.6 1.6 0 1 0 -3.2 0z"),
    ),
    "redo" to BentoSheetGlyph(
        BentoBadgeShape.QUARTER, BentoTint.SKY,
        stroke = listOf("m15 14 5-5-5-5M20 9H10a6 6 0 0 0 0 12h3"),
        widths = listOf(2.2f),
        fill = listOf("M4.9 15a5.6 5.6 0 1 0 11.2 0a5.6 5.6 0 1 0 -11.2 0z"),
    ),
    "replay" to BentoSheetGlyph(
        BentoBadgeShape.DIAMOND, BentoTint.MINT,
        stroke = listOf("M4 20h16"),
        widths = listOf(2.2f),
        fill = listOf("M11 4.5 4 10l7 5.5zM20 4.5 13 10l7 5.5z"),
        solid = listOf("M12.3 20a1.7 1.7 0 1 0 3.4 0a1.7 1.7 0 1 0 -3.4 0z"),
    ),
    "ring" to BentoSheetGlyph(
        BentoBadgeShape.SHIELD, BentoTint.PEACH,
        stroke = listOf("M10 3.5h4a3 3 0 0 1 3 3v11a3 3 0 0 1-3 3h-4a3 3 0 0 1-3-3v-11a3 3 0 0 1 3-3z", "M10.5 6.8h3", "M3.8 8.5c-.8 2.2-.8 4.8 0 7M20.2 8.5c.8 2.2.8 4.8 0 7"),
        widths = listOf(2f, 1.6f, 1.9f),
        fill = listOf("M10 3.5h4a3 3 0 0 1 3 3v11a3 3 0 0 1 -3 3h-4a3 3 0 0 1 -3 -3v-11a3 3 0 0 1 3 -3z"),
        solid = listOf("M11 17.2a1 1 0 1 0 2 0a1 1 0 1 0 -2 0z"),
    ),
    "save" to BentoSheetGlyph(
        BentoBadgeShape.ROSETTE, BentoTint.AMBER,
        stroke = listOf("M8.5 4v4h6.5V4M8.5 20v-5.5h7V20"),
        widths = listOf(2.2f),
        fill = listOf("M5 6a2 2 0 0 1 2-2h9l3.5 3.5V18a2 2 0 0 1-2 2H7a2 2 0 0 1-2-2z"),
    ),
    "search" to BentoSheetGlyph(
        BentoBadgeShape.BLOB, BentoTint.PEACH,
        stroke = listOf("m20 20-4.2-4.2", "M8.3 10.2a3 3 0 0 1 2.4-2.1"),
        widths = listOf(2.2f, 1.6f),
        fill = listOf("M4.2 11a6.8 6.8 0 1 0 13.6 0a6.8 6.8 0 1 0 -13.6 0z"),
    ),
    "send" to BentoSheetGlyph(
        BentoBadgeShape.OCTAGON, BentoTint.AMBER,
        stroke = listOf("M21 3 3 10l7 3 3 7z", "M10 13 21 3", "M3 16h3M5 19.5h3"),
        widths = listOf(2f, 1.8f, 1.6f),
        fill = listOf("M21 3 3 10l7 3 3 7z"),
    ),
    "share" to BentoSheetGlyph(
        BentoBadgeShape.BLOOM, BentoTint.MINT,
        stroke = listOf("M12 15V3.5M7.8 7.7 12 3.5l4.2 4.2"),
        widths = listOf(2.2f),
        fill = listOf("M5 12.5V19a2 2 0 0 0 2 2h10a2 2 0 0 0 2-2v-6.5"),
    ),
    "short" to BentoSheetGlyph(
        BentoBadgeShape.CLOUD, BentoTint.ROSE,
        stroke = listOf("M3 7l6 6 4-4 8 8M15 17h6v-6"),
        widths = listOf(2.2f),
        fill = listOf("M3 7l6 6 4-4 8 8V21H3z"),
    ),
    "shot" to BentoSheetGlyph(
        BentoBadgeShape.CIRCLE, BentoTint.PEACH,
        stroke = listOf("M4 8.5V6.5A2.5 2.5 0 0 1 6.5 4H8.5M15.5 4h2A2.5 2.5 0 0 1 20 6.5v2M20 15.5v2a2.5 2.5 0 0 1-2.5 2.5h-2M8.5 20h-2A2.5 2.5 0 0 1 4 17.5v-2"),
        widths = listOf(2.2f),
        fill = listOf("M8.4 12a3.6 3.6 0 1 0 7.2 0a3.6 3.6 0 1 0 -7.2 0z"),
        solid = listOf("M10.8 12a1.2 1.2 0 1 0 2.4 0a1.2 1.2 0 1 0 -2.4 0z"),
    ),
    "sliders" to BentoSheetGlyph(
        BentoBadgeShape.PILL, BentoTint.LILAC,
        stroke = listOf("M4 6h8.6M17.4 6H20M4 12h1.6M10.4 12H20M4 18h10.6M19.4 18H20"),
        widths = listOf(2.2f),
        fill = listOf("M12.6 6a2.4 2.4 0 1 0 4.8 0a2.4 2.4 0 1 0 -4.8 0z", "M5.6 12a2.4 2.4 0 1 0 4.8 0a2.4 2.4 0 1 0 -4.8 0z", "M14.6 18a2.4 2.4 0 1 0 4.8 0a2.4 2.4 0 1 0 -4.8 0z"),
    ),
    "sort" to BentoSheetGlyph(
        BentoBadgeShape.CLOUD, BentoTint.AMBER,
        stroke = listOf("M8 5v13M5.2 15.2 8 18l2.8-2.8M16 19V6M13.2 8.8 16 6l2.8 2.8"),
        widths = listOf(2.2f),
        fill = listOf("M8.5 3.5h7a5 5 0 0 1 5 5v7a5 5 0 0 1 -5 5h-7a5 5 0 0 1 -5 -5v-7a5 5 0 0 1 5 -5z"),
    ),
    "star" to BentoSheetGlyph(
        BentoBadgeShape.QUARTER, BentoTint.AMBER,
        fill = listOf("m12 3.5 2.6 5.4 5.9.8-4.3 4.1 1 5.9L12 16.9l-5.2 2.8 1-5.9-4.3-4.1 5.9-.8z"),
    ),
    "starfill" to BentoSheetGlyph(
        BentoBadgeShape.SUN, BentoTint.PEACH,
        stroke = listOf("M19.5 2.5v3M18 4h3"),
        widths = listOf(1.7f),
        solid = listOf("m12 3.5 2.6 5.4 5.9.8-4.3 4.1 1 5.9L12 16.9l-5.2 2.8 1-5.9-4.3-4.1 5.9-.8z"),
    ),
    "stop" to BentoSheetGlyph(
        BentoBadgeShape.HEX, BentoTint.ROSE,
        stroke = listOf("M8.5 12h7"),
        widths = listOf(2.2f),
        fill = listOf("M8.5 3.5h7l5 5v7l-5 5h-7l-5-5v-7z"),
    ),
    "sun" to BentoSheetGlyph(
        BentoBadgeShape.SQUIRCLE, BentoTint.AMBER,
        stroke = listOf("M12 2.5v2.6M12 18.9v2.6M2.5 12h2.6M18.9 12h2.6M5.3 5.3l1.6 1.6M17.1 17.1l1.6 1.6M5.3 18.7l1.6-1.6M17.1 6.9l1.6-1.6"),
        widths = listOf(2.2f),
        fill = listOf("M7.8 12a4.2 4.2 0 1 0 8.4 0a4.2 4.2 0 1 0 -8.4 0z"),
    ),
    "sync" to BentoSheetGlyph(
        BentoBadgeShape.SHIELD, BentoTint.MINT,
        stroke = listOf("M20 11a8 8 0 0 0-14-4L4 9M4 4v5h5M4 13a8 8 0 0 0 14 4l2-2M20 20v-5h-5"),
        widths = listOf(2.2f),
        fill = listOf("M6.5 12a5.5 5.5 0 1 0 11 0a5.5 5.5 0 1 0 -11 0z"),
        solid = listOf("M10.4 12a1.6 1.6 0 1 0 3.2 0a1.6 1.6 0 1 0 -3.2 0z"),
    ),
    "tag" to BentoSheetGlyph(
        BentoBadgeShape.LEAF, BentoTint.ROSE,
        stroke = listOf("M3.5 12.2V5.5a2 2 0 0 1 2-2h6.7l8.3 8.3a2 2 0 0 1 0 2.8l-5.9 5.9a2 2 0 0 1-2.8 0z"),
        widths = listOf(2f),
        fill = listOf("M3.5 12.2V5.5a2 2 0 0 1 2-2h6.7l8.3 8.3a2 2 0 0 1 0 2.8l-5.9 5.9a2 2 0 0 1-2.8 0z"),
        solid = listOf("M6.4 8a1.6 1.6 0 1 0 3.2 0a1.6 1.6 0 1 0 -3.2 0z"),
    ),
    "target" to BentoSheetGlyph(
        BentoBadgeShape.BLOOM, BentoTint.AMBER,
        stroke = listOf("M7.5 12a4.5 4.5 0 1 0 9 0a4.5 4.5 0 1 0 -9 0z", "M12 2v3M12 19v3M2 12h3M19 12h3"),
        widths = listOf(2.2f, 1.8f),
        fill = listOf("M3.5 12a8.5 8.5 0 1 0 17 0a8.5 8.5 0 1 0 -17 0z"),
        solid = listOf("M10.5 12a1.5 1.5 0 1 0 3 0a1.5 1.5 0 1 0 -3 0z"),
    ),
    "text" to BentoSheetGlyph(
        BentoBadgeShape.OCTAGON, BentoTint.LILAC,
        stroke = listOf("M5 6.5h14M12 6.5V19M9 19h6"),
        widths = listOf(2.2f),
        fill = listOf("M7 5h10a2 2 0 0 1 2 2v0a2 2 0 0 1 -2 2h-10a2 2 0 0 1 -2 -2v-0a2 2 0 0 1 2 -2z"),
    ),
    "tick" to BentoSheetGlyph(
        BentoBadgeShape.LEAF, BentoTint.LILAC,
        stroke = listOf("m7.8 12.4 2.9 2.9 5.6-6.3"),
        widths = listOf(2.7f),
        fill = listOf("M3 12a9 9 0 1 0 18 0a9 9 0 1 0 -18 0z"),
    ),
    "timer" to BentoSheetGlyph(
        BentoBadgeShape.CROSS, BentoTint.LILAC,
        stroke = listOf("M12 9.5v4l2.5 1.5M9.5 3h5M12 3v3M18.6 6.4l1.4-1.4"),
        widths = listOf(2.2f),
        fill = listOf("M4.5 13.5a7.5 7.5 0 1 0 15 0a7.5 7.5 0 1 0 -15 0z"),
        solid = listOf("M10.7 13.5a1.3 1.3 0 1 0 2.6 0a1.3 1.3 0 1 0 -2.6 0z"),
    ),
    "trash" to BentoSheetGlyph(
        BentoBadgeShape.SQUIRCLE, BentoTint.ROSE,
        stroke = listOf("M4 7h16M9.5 7V4h5v3M10 11v5.5M14 11v5.5"),
        widths = listOf(2.2f),
        fill = listOf("M6 7.5 7 20h10l1-12.5z"),
    ),
    "trend" to BentoSheetGlyph(
        BentoBadgeShape.SHIELD, BentoTint.SKY,
        stroke = listOf("M6.4 17.6 17.6 6.4"),
        widths = listOf(2.2f),
        fill = listOf("M4.5 15.5 15.5 4.5l4 4L8.5 19.5z", "M4 17.8a2.2 2.2 0 1 0 4.4 0a2.2 2.2 0 1 0 -4.4 0z", "M15.6 6.2a2.2 2.2 0 1 0 4.4 0a2.2 2.2 0 1 0 -4.4 0z"),
    ),
    "undo" to BentoSheetGlyph(
        BentoBadgeShape.FLOWER, BentoTint.LILAC,
        stroke = listOf("M9 14 4 9l5-5M4 9h10a6 6 0 0 1 0 12h-3"),
        widths = listOf(2.2f),
        fill = listOf("M7.9 15a5.6 5.6 0 1 0 11.2 0a5.6 5.6 0 1 0 -11.2 0z"),
    ),
    "upright" to BentoSheetGlyph(
        BentoBadgeShape.HEX, BentoTint.SKY,
        stroke = listOf("M11 5H7a3 3 0 0 0-3 3v9a3 3 0 0 0 3 3h9a3 3 0 0 0 3-3v-4", "M12.5 11.5 20 4M14.5 4H20v5.5"),
        widths = listOf(2.2f, 2.2f),
        fill = listOf("M7 5h9a3 3 0 0 1 3 3v9a3 3 0 0 1 -3 3h-9a3 3 0 0 1 -3 -3v-9a3 3 0 0 1 3 -3z"),
    ),
    "warn" to BentoSheetGlyph(
        BentoBadgeShape.SUN, BentoTint.ROSE,
        stroke = listOf("M12 10v4"),
        widths = listOf(2.2f),
        fill = listOf("M12 4.2 21 19.6H3z"),
        solid = listOf("M10.8 17a1.2 1.2 0 1 0 2.4 0a1.2 1.2 0 1 0 -2.4 0z"),
    ),
)

