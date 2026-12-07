package com.pricealert.dossier.ui.markets

import kotlin.math.abs
import kotlin.math.hypot

/** Centre of an unrotated note block placed in a sloped line's local 3×3 frame. */
internal data class LineNoteCenter(val x: Float, val y: Float)

/**
 * Map the note's horizontal side to a station on the segment and its vertical
 * side to the segment's local normal. This keeps diagonal labels attached to
 * actual points instead of combining x/y extrema that do not lie on the line.
 */
internal fun lineNoteBlockCenter(
    x1: Float,
    y1: Float,
    x2: Float,
    y2: Float,
    horizontal: String,
    vertical: String,
    textWidth: Float,
    textHeight: Float,
    gap: Float,
): LineNoteCenter? {
    if (!listOf(x1, y1, x2, y2, textWidth, textHeight, gap).all { it.isFinite() } ||
        textWidth < 0f || textHeight < 0f || gap < 0f
    ) return null

    // Left/right are stable in screen space even when the segment was drawn in
    // reverse. A vertical segment has no left endpoint, so use its top endpoint.
    val nearVertical = abs(x2 - x1) <= 0.001f
    var ax = x1
    var ay = y1
    var bx = x2
    var by = y2
    if (bx < ax || (nearVertical && by < ay)) {
        val swapX = ax; ax = bx; bx = swapX
        val swapY = ay; ay = by; by = swapY
    }

    val dx = bx - ax
    val dy = by - ay
    val length = hypot(dx, dy)
    if (!length.isFinite() || length < 0.001f) return null
    val tx = dx / length
    val ty = dy / length

    // Screen-up normal; for an exactly vertical segment use its left side as
    // the deterministic equivalent of "top".
    var nx = ty
    var ny = -tx
    if (ny > 0f || (abs(ny) <= 0.001f && nx > 0f)) {
        nx = -nx
        ny = -ny
    }

    // Project the horizontal text block onto both local axes. Insets keep the
    // label clear of each endpoint where space permits, but cap at the midpoint
    // so short segments cannot push a note away from the drawing.
    val halfAlong = (abs(tx) * textWidth + abs(ty) * textHeight) / 2f
    val halfNormal = (abs(nx) * textWidth + abs(ny) * textHeight) / 2f
    val inset = minOf(length / 2f, halfAlong + gap)
    val along = when (horizontal) {
        "right" -> length - inset
        "center" -> length / 2f
        else -> inset
    }
    val side = when (vertical) {
        "bottom" -> -(halfNormal + gap)
        "middle" -> 0f
        else -> halfNormal + gap
    }

    val x = ax + tx * along + nx * side
    val y = ay + ty * along + ny * side
    return if (x.isFinite() && y.isFinite()) LineNoteCenter(x, y) else null
}
