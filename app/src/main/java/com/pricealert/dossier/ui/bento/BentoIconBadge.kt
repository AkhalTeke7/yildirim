package com.pricealert.dossier.ui.bento

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser

/** The dossier's five organic silhouettes, used for icons in every section.
 * Keep the geometry, semantic groups and colours in sync with icon-badge.js. */
internal enum class BentoBadgeShape { SCALLOP, SQUIRCLE, FLOWER, CLOUD, ROSETTE }

internal data class BentoBadgeStyle(val shape: BentoBadgeShape, val background: Color, val ink: Color)

private val badgeStyles = listOf(
    BentoBadgeStyle(BentoBadgeShape.SCALLOP, Color(0xFFFFB648), Color(0xFF241206)),
    BentoBadgeStyle(BentoBadgeShape.SQUIRCLE, Color(0xFFDBE6FF), Color(0xFF14224A)),
    BentoBadgeStyle(BentoBadgeShape.FLOWER, Color(0xFFFFA783), Color(0xFF35150F)),
    BentoBadgeStyle(BentoBadgeShape.CLOUD, Color(0xFFE6D7FF), Color(0xFF321D5A)),
    BentoBadgeStyle(BentoBadgeShape.ROSETTE, Color(0xFF6FE0B4), Color(0xFF10342B)),
)
private val dangerBadges = setOf("trash", "delete", "alert", "warning", "bug", "stop", "dossierRisk")
private val positiveBadges = setOf("check", "checkCircle", "target", "dossierTarget")
private val navigationBadges = setOf("menu", "close", "chevron", "chevronLeft", "chevronRight", "chevronUp", "chevronDown", "back", "clock", "dossierTime")
private val actionBadges = setOf("plus", "plusCircle", "pencil", "edit", "copy", "share", "send", "calendar", "dossierDate")

internal fun bentoBadgeStyle(name: String): BentoBadgeStyle = when (name) {
    in dangerBadges -> BentoBadgeStyle(BentoBadgeShape.SQUIRCLE, Color(0xFFFFC1D6), Color(0xFF481A32))
    in positiveBadges -> badgeStyles[4]
    in navigationBadges -> badgeStyles[1]
    in actionBadges -> badgeStyles[0]
    else -> badgeStyles[name.sumOf { it.code } % badgeStyles.size]
}

/** Draw behind, not instead of, the original icon. The box is decorative and
 * does not create an extra click target or change an action's semantics. */
@Composable
internal fun BentoBadgeFrame(
    style: BentoBadgeStyle,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val scallop = remember {
        PathParser().parsePathString(
            "M50 3c6 0 9 6 14 8s12-1 16 4 1 11 3 16 8 8 8 14-6 9-8 14 1 12-4 16-11 1-16 3-8 8-14 8-9-6-14-8-12 1-16-4-1-11-3-16-8-8-8-14 6-9 8-14-1-12 4-16 11-1 16-3 8-8 14-8z",
        ).toPath()
    }
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.matchParentSize()) {
            val factor = size.minDimension / 100f
            scale(factor, factor, pivot = Offset.Zero) {
                when (style.shape) {
                    BentoBadgeShape.SCALLOP -> drawPath(scallop, style.background)
                    BentoBadgeShape.SQUIRCLE -> rotate(14f, pivot = Offset(50f, 50f)) {
                        drawRoundRect(style.background, Offset(12f, 12f), Size(76f, 76f), CornerRadius(28f))
                    }
                    BentoBadgeShape.FLOWER -> {
                        drawCircle(style.background, 31f, Offset(50f, 50f))
                        listOf(
                            Offset(83f, 50f), Offset(73.3f, 73.3f), Offset(50f, 83f), Offset(26.7f, 73.3f),
                            Offset(17f, 50f), Offset(26.7f, 26.7f), Offset(50f, 17f), Offset(73.3f, 26.7f),
                        ).forEach { drawCircle(style.background, 16f, it) }
                    }
                    BentoBadgeShape.CLOUD -> {
                        drawCircle(style.background, 22f, Offset(30f, 58f))
                        drawCircle(style.background, 26f, Offset(52f, 42f))
                        drawCircle(style.background, 20f, Offset(74f, 58f))
                        drawRoundRect(style.background, Offset(30f, 56f), Size(44f, 24f), CornerRadius(12f))
                    }
                    BentoBadgeShape.ROSETTE -> {
                        drawRoundRect(style.background, Offset(18f, 18f), Size(64f, 64f), CornerRadius(18f))
                        rotate(45f, pivot = Offset(50f, 50f)) {
                            drawRoundRect(style.background, Offset(18f, 18f), Size(64f, 64f), CornerRadius(18f))
                        }
                    }
                }
            }
        }
        content()
    }
}
