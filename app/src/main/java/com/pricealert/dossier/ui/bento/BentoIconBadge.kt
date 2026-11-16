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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import com.pricealert.dossier.ui.theme.Dossier
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Bento's icon badge — the sheet's sixteen silhouettes, four voices.
 *
 * Keep the geometry, the state names and the tokens in sync with
 * `js/bento/icon-badge.js`, `js/bento/icon-sheet.js` and the `--bento-icon-*`
 * block in `bento.css`.
 *
 * Every icon on the approved sheet owns a *pair*: one silhouette and one soft
 * tint, and no two icons share it (see `BentoIconSheet.kt`). The glyph is the
 * sheet's two-tone drawing in the sheet's deep ink, so the pictogram always has
 * at least 8:1 against the tint behind it and never sinks into its own badge.
 *
 * The palette's flower is still the *quiet* voice — dense chrome, a tool rail, a
 * disabled control — and the action rose is still the danger voice. The badge is
 * Bento-only: Classic keeps its bare line/Material glyphs.
 */
/** The four voices a flower can be painted in. Public because [BentoGlyph] is
 * public and takes one; everything that *resolves* a state stays internal. */
enum class BentoGlyphState { DEFAULT, ON, DANGER, OFF }

/**
 * The silhouettes the kit draws behind a glyph: the sheet's sixteen, plus the
 * scalloped wave the brand and the dossier's date cells were drawn with.
 *
 * The sheet gives each icon its own backing — a date sits on the diamond, a
 * trend line on the shield, a journal on the blob — and one rule survives from
 * the kit: a **stop/danger** mark is always the tilted squircle, so it can never
 * be confused with the thing it stops.
 *
 * Keep these in sync with `BADGE_SHAPES` in `js/bento/icon-badge.js`.
 */
enum class BentoBadgeShape {
    FLOWER, BLOB, SQUIRCLE, CLOUD, CIRCLE, DIAMOND, HEX, ROSETTE,
    BLOOM, LEAF, PILL, OCTAGON, SHIELD, QUARTER, SUN, CROSS,
    WAVE,
}

private val badgeDangerNames = setOf(
    "trash", "delete", "alert", "warning", "warn", "bug", "stop", "dossierRisk", "linkOff", "eyeOff",
)

internal data class BentoBadgeStyle(val background: Color, val ink: Color, val state: BentoGlyphState)

/** The state an icon earns from its meaning; an explicit state wins. */
internal fun bentoGlyphState(name: String, requested: BentoGlyphState = BentoGlyphState.DEFAULT): BentoGlyphState =
    if (requested != BentoGlyphState.DEFAULT) requested
    else if (name in badgeDangerNames) BentoGlyphState.DANGER
    else BentoGlyphState.DEFAULT

/**
 * Silhouette + ink for [state].
 *
 * A resting icon wears the pair the sheet printed beside it; an icon the sheet
 * does not name — and every *quiet* context the caller asks for — keeps the
 * palette's flower. `on`, `danger` and `off` are the kit's three voices and
 * still win, because they mean "chosen", "stop" and "unavailable" rather than
 * "this is the markets icon".
 */
@Composable
internal fun bentoBadgeStyle(
    name: String,
    state: BentoGlyphState = BentoGlyphState.DEFAULT,
    quiet: Boolean = false,
): BentoBadgeStyle {
    val palette = Dossier.bento
    val resolved = bentoGlyphState(name, state)
    val sheetTone = BENTO_SHEET_GLYPHS[name]?.tone
    val background = when (resolved) {
        BentoGlyphState.ON -> palette.iconOn
        BentoGlyphState.DANGER -> palette.iconDanger
        BentoGlyphState.OFF -> palette.iconOff
        BentoGlyphState.DEFAULT -> if (quiet || sheetTone == null) palette.iconFlower else sheetTone.fill
    }
    val ink = when (resolved) {
        BentoGlyphState.ON -> palette.iconOnInk
        BentoGlyphState.DANGER -> palette.iconDangerInk
        BentoGlyphState.OFF -> palette.iconOffInk
        BentoGlyphState.DEFAULT -> if (quiet || sheetTone == null) palette.iconFlowerInk else BENTO_TINT_INK
    }
    return BentoBadgeStyle(background, ink, resolved)
}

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
 * Paint one silhouette in the badge's own 100-unit box.
 *
 * The sheet's shapes are three primitives (see [BentoShapePart]); `WAVE` keeps
 * the computed scallop the brand mark is drawn from. Shared by the badge frame
 * and the letter marks, so a section's shape is one drawing, not two.
 */
internal fun DrawScope.drawBentoBadgeShape(shape: BentoBadgeShape, color: Color, lobes: Int = 9) {
    val factor = size.minDimension / 100f
    scale(factor, factor, pivot = Offset.Zero) {
        if (shape == BentoBadgeShape.WAVE) {
            drawPath(wavePath(lobes), color)
            return@scale
        }
        val parts = BENTO_SHAPE_PARTS[shape] ?: BENTO_SHAPE_PARTS.getValue(BentoBadgeShape.FLOWER)
        parts.forEach { part ->
            when (part) {
                is BentoShapePart.Dot -> drawCircle(color, part.r, Offset(part.cx, part.cy))
                is BentoShapePart.Rounded -> rotate(degrees = part.rotate, pivot = Offset(50f, 50f)) {
                    drawRoundRect(
                        color,
                        Offset(part.x, part.y),
                        Size(part.w, part.h),
                        CornerRadius(part.r, part.r),
                    )
                }
                is BentoShapePart.Closed -> {
                    val path = shapePathCache.getOrPut(part.d) {
                        PathParser().parsePathString(part.d).toPath()
                    }
                    if (part.stroke > 0f) {
                        drawPath(
                            path,
                            color,
                            style = Stroke(
                                width = part.stroke,
                                join = StrokeJoin.Round,
                                cap = StrokeCap.Round,
                            ),
                        )
                    }
                    drawPath(path, color)
                }
            }
        }
    }
}

/** Parsed shape outlines, so a badge drawn every frame is parsed once. */
private val shapePathCache = mutableMapOf<String, Path>()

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
