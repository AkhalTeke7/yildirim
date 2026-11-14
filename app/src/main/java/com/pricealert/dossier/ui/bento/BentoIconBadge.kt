package com.pricealert.dossier.ui.bento

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import com.pricealert.dossier.ui.theme.Dossier
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Bento's icon flower — one silhouette, three voices.
 *
 * Keep the geometry, the state names and the tokens in sync with
 * `js/bento/icon-badge.js` and the `--bento-icon-*` block in `bento.css`.
 *
 * Every Bento glyph sits in the same nine-lobed flower. The petals come from
 * the active palette (`BentoColors.iconFlower*`) and the glyph is drawn in that
 * flower's own ink, so the pictogram always has at least 4.5:1 against the shape
 * behind it — on night, day, dawn, navy and a derived Custom pair alike. The
 * badge is Bento-only: Classic keeps its bare line/Material glyphs.
 */
/** The four voices a flower can be painted in. Public because [BentoGlyph] is
 * public and takes one; everything that *resolves* a state stays internal. */
enum class BentoGlyphState { DEFAULT, ON, DANGER, OFF }

/**
 * The five silhouettes the kit draws behind a glyph.
 *
 * The artifact's dossier view gives each cell its own backing — a date on the
 * wave, a timeframe on the tilted squircle, strategies on the cloud, tags on the
 * diamond — and the user's rule for the rest of the app follows it: a section
 * wears one silhouette, and a **stop/danger** mark is always the squircle, so it
 * can never be confused with the thing it stops.
 *
 * Keep these in sync with `BADGE_SHAPES` in `js/bento/icon-badge.js`.
 */
enum class BentoBadgeShape { FLOWER, WAVE, SQUIRCLE, CLOUD, DIAMOND }

private val badgeDangerNames = setOf(
    "trash", "delete", "alert", "warning", "warn", "bug", "stop", "dossierRisk", "linkOff", "eyeOff",
)

internal data class BentoBadgeStyle(val background: Color, val ink: Color, val state: BentoGlyphState)

/** The state an icon earns from its meaning; an explicit state wins. */
internal fun bentoGlyphState(name: String, requested: BentoGlyphState = BentoGlyphState.DEFAULT): BentoGlyphState =
    if (requested != BentoGlyphState.DEFAULT) requested
    else if (name in badgeDangerNames) BentoGlyphState.DANGER
    else BentoGlyphState.DEFAULT

/** Flower + ink for [state], read from the active Bento palette. */
@Composable
internal fun bentoBadgeStyle(
    name: String,
    state: BentoGlyphState = BentoGlyphState.DEFAULT,
): BentoBadgeStyle {
    val palette = Dossier.bento
    val resolved = bentoGlyphState(name, state)
    val background = when (resolved) {
        BentoGlyphState.ON -> palette.iconOn
        BentoGlyphState.DANGER -> palette.iconDanger
        BentoGlyphState.OFF -> palette.iconOff
        BentoGlyphState.DEFAULT -> palette.iconFlower
    }
    val ink = when (resolved) {
        BentoGlyphState.ON -> palette.iconOnInk
        BentoGlyphState.DANGER -> palette.iconDangerInk
        BentoGlyphState.OFF -> palette.iconOffInk
        BentoGlyphState.DEFAULT -> palette.iconFlowerInk
    }
    return BentoBadgeStyle(background, ink, resolved)
}

/** The nine soft circles of the icon sheet, in its 100-unit box. */
private val flowerPetals: List<Triple<Float, Float, Float>> = listOf(
    Triple(50f, 50f, 31f),
    Triple(83f, 50f, 16f),
    Triple(73.3f, 73.3f, 16f),
    Triple(50f, 83f, 16f),
    Triple(26.7f, 73.3f, 16f),
    Triple(17f, 50f, 16f),
    Triple(26.7f, 26.7f, 16f),
    Triple(50f, 17f, 16f),
    Triple(73.3f, 26.7f, 16f),
)

/** The kit's scalloped flower as one closed path, in the 100-unit badge box. */
private fun wavePath(lobes: Int = 9): Path {
    val path = Path()
    val inner = 38f
    val outer = 49f
    val steps = 144
    for (i in 0..steps) {
        val angle = (i.toFloat() / steps) * 2f * PI.toFloat() - PI.toFloat() / 2f
        val radius = (inner + outer) / 2f + ((outer - inner) / 2f) * cos(lobes * angle)
        val x = 50f + radius * cos(angle)
        val y = 50f + radius * sin(angle)
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    path.close()
    return path
}

/**
 * Paint one silhouette in the badge's own 100-unit box. Shared by the badge
 * frame and the letter marks, so a section's shape is one drawing, not two.
 */
internal fun DrawScope.drawBentoBadgeShape(shape: BentoBadgeShape, color: Color, lobes: Int = 9) {
    val factor = size.minDimension / 100f
    scale(factor, factor, pivot = Offset.Zero) {
        when (shape) {
            BentoBadgeShape.FLOWER -> flowerPetals.forEach { (cx, cy, r) -> drawCircle(color, r, Offset(cx, cy)) }
            BentoBadgeShape.WAVE -> drawPath(wavePath(lobes), color)
            // A 76-unit square at 28 radius, tilted 14° — the artifact's squircle.
            BentoBadgeShape.SQUIRCLE -> rotate(degrees = 14f, pivot = Offset(50f, 50f)) {
                drawRoundRect(color, Offset(12f, 12f), Size(76f, 76f), CornerRadius(28f, 28f))
            }
            BentoBadgeShape.CLOUD -> {
                drawCircle(color, 22f, Offset(30f, 58f))
                drawCircle(color, 26f, Offset(52f, 42f))
                drawCircle(color, 20f, Offset(74f, 58f))
                drawRoundRect(color, Offset(30f, 56f), Size(44f, 24f), CornerRadius(12f, 12f))
            }
            // Two rounded squares, one turned 45°: the artifact's tag rosette.
            BentoBadgeShape.DIAMOND -> {
                drawRoundRect(color, Offset(18f, 18f), Size(64f, 64f), CornerRadius(18f, 18f))
                rotate(degrees = 45f, pivot = Offset(50f, 50f)) {
                    drawRoundRect(color, Offset(18f, 18f), Size(64f, 64f), CornerRadius(18f, 18f))
                }
            }
        }
    }
}

/**
 * Draw the silhouette behind, not instead of, the caller's glyph. The box is
 * decorative and does not create a click target or change an action's meaning.
 */
@Composable
internal fun BentoBadgeFrame(
    style: BentoBadgeStyle,
    modifier: Modifier = Modifier,
    shape: BentoBadgeShape = BentoBadgeShape.FLOWER,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.matchParentSize()) { drawBentoBadgeShape(shape, style.background) }
        content()
    }
}
