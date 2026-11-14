package com.pricealert.dossier.ui.bento

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.scale
import com.pricealert.dossier.ui.theme.Dossier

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

/**
 * Draw the flower behind, not instead of, the caller's glyph. The box is
 * decorative and does not create a click target or change an action's meaning.
 */
@Composable
internal fun BentoBadgeFrame(
    style: BentoBadgeStyle,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.matchParentSize()) {
            val factor = size.minDimension / 100f
            scale(factor, factor, pivot = Offset.Zero) {
                flowerPetals.forEach { (cx, cy, r) ->
                    drawCircle(style.background, r, Offset(cx, cy))
                }
            }
        }
        content()
    }
}
