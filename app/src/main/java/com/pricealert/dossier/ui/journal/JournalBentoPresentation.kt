package com.pricealert.dossier.ui.journal

import android.graphics.Bitmap
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.IosShare
import androidx.compose.material.icons.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.TrendingDown
import androidx.compose.material.icons.filled.TrendingUp
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.pricealert.dossier.R
import com.pricealert.dossier.data.db.TradeEntity
import com.pricealert.dossier.ui.bento.BentoBadgeShape
import com.pricealert.dossier.ui.bento.BentoCornerClose
import com.pricealert.dossier.ui.bento.BentoGlyph
import com.pricealert.dossier.ui.components.BentoIcon
import com.pricealert.dossier.ui.i18n.Text
import com.pricealert.dossier.ui.theme.Dossier
import com.pricealert.dossier.ui.theme.contrastRatio
import com.pricealert.dossier.ui.theme.corner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.random.Random

/**
 * The expanded journal card language used by both native UI styles.
 *
 * Every field and chart comes from the Room [TradeEntity]. The decorative marks
 * (rings, calendar dots, clock, grid, target, ascending bars, notes rule) are
 * drawn here and are deliberately different per tile; no illustrative candles
 * are ever substituted for a missing journal image.
 */
internal enum class JournalArt {
    RINGS, GRID, BARS, FALL, DOTS, CLOCK, ENTRY, ARROW, TARGET, GAUGE, STRATEGY, TAGS, NOTES, PLAIN,
    LEAF_01, LEAF_02, LEAF_03, LEAF_04, LEAF_05, LEAF_06, LEAF_07, LEAF_08,
    LEAF_09, LEAF_10, LEAF_11, LEAF_12, LEAF_13, LEAF_14, LEAF_15, LEAF_16,
    LEAF_17, LEAF_18, LEAF_19, LEAF_20, LEAF_21, LEAF_22, LEAF_23, LEAF_24,
}

internal data class JournalSkin(
    val ground: Color,
    val ink: Color,
    val accent: Color,
    val art: JournalArt,
)

@Composable
internal fun journalSkin(outcome: String): JournalSkin {
    val b = Dossier.bento
    // The reference uses deep, gently shaded card surfaces even on a light
    // page. Derive their hues from the selected theme instead of using the
    // much brighter general-purpose tile colours directly.
    val darkPage = b.dark
    val skin = when (outcome.trim().uppercase(Locale.ROOT)) {
        "ANALYSIS" -> JournalSkin(
            lerp(b.navyTile, Color(0xFF0D1033), if (darkPage) 0.08f else 0.43f),
            Color(0xFFEAF3FF), b.accent, JournalArt.GRID,
        )
        "WIN" -> JournalSkin(
            lerp(b.teal, Color(0xFF0C281F), if (darkPage) 0.08f else 0.50f),
            Color(0xFFE7FFF5), b.accent, JournalArt.BARS,
        )
        "LOSS" -> JournalSkin(
            lerp(b.plum, Color(0xFF30101F), if (darkPage) 0.25f else 0.40f),
            Color(0xFFFFE6F0), b.rose, JournalArt.FALL,
        )
        else -> JournalSkin(
            lerp(b.violet, Color(0xFF1C2852), 0.40f),
            Color(0xFFF5F2FF), b.accent, JournalArt.RINGS,
        )
    }
    // A custom action colour can make even a dark-page tile quite pale. Keep
    // the reference's light lettering legible without changing named themes.
    return skin.copy(ground = journalReadableGround(skin.ground, skin.ink))
}

private fun journalReadableGround(ground: Color, ink: Color): Color {
    var readable = ground
    repeat(12) {
        if (contrastRatio(ink, readable) >= 7f) return readable
        readable = lerp(readable, Color.Black, 0.20f)
    }
    return readable
}

/** A custom theme can choose a dark accent; lift it only when it is text on a dark card. */
private fun journalReadableAccent(accent: Color, ground: Color): Color {
    var readable = accent
    repeat(12) {
        if (contrastRatio(readable, ground) >= 4.5f) return readable
        readable = lerp(readable, Color.White, 0.18f)
    }
    return readable
}

private data class JournalLeafPlacement(
    val alignment: Alignment,
    val widthFactor: Float,
    val rotation: Float,
    val mirrored: Boolean,
)

@Composable
private fun JournalArtwork(
    art: JournalArt,
    ink: Color,
    accent: Color,
    modifier: Modifier = Modifier,
    placementSeed: Int = 0,
) {
    if (art.ordinal >= JournalArt.LEAF_01.ordinal) {
        val layout = remember(placementSeed) {
            val random = Random(placementSeed)
            JournalLeafPlacement(
                alignment = listOf(Alignment.TopEnd, Alignment.TopStart, Alignment.BottomEnd, Alignment.BottomStart)
                    .let { it[random.nextInt(it.size)] },
                widthFactor = 0.66f + random.nextFloat() * 0.20f,
                rotation = -14f + random.nextFloat() * 28f,
                mirrored = random.nextBoolean(),
            )
        }
        BoxWithConstraints(modifier) {
            Image(
                painter = painterResource(journalLeafDrawable(art)),
                contentDescription = null,
                contentScale = ContentScale.FillBounds,
                colorFilter = ColorFilter.tint(ink),
                alpha = 0.18f,
                modifier = Modifier
                    .align(layout.alignment)
                    .width(maxWidth * layout.widthFactor)
                    .aspectRatio(0.75f)
                    .graphicsLayer {
                        rotationZ = layout.rotation
                        scaleX = if (layout.mirrored) -1f else 1f
                    },
            )
        }
        return
    }
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val quiet = ink.copy(alpha = 0.10f)
        val line = ink.copy(alpha = 0.18f)
        val stroke = 1.4f.dp.toPx()
        when (art) {
            JournalArt.RINGS -> {
                // Four fine concentric rings in the upper-right of the card,
                // with no opaque blob behind the chart or the notes.
                val center = Offset(w * 0.89f, h * 0.48f)
                listOf(0.095f, 0.185f, 0.275f, 0.365f).forEach { scale ->
                    drawCircle(line, radius = w * scale, center = center, style = Stroke(width = stroke * 0.8f))
                }
            }
            JournalArt.GRID -> {
                for (i in 1..7) {
                    val x = w * i / 8f
                    drawLine(line, Offset(x, 0f), Offset(x, h), stroke * 0.45f)
                }
                for (i in 1..4) {
                    val y = h * i / 5f
                    drawLine(line, Offset(0f, y), Offset(w, y), stroke * 0.45f)
                }
                val dashed = Path().apply {
                    moveTo(w * 0.50f, h * 0.74f)
                    lineTo(w * 0.66f, h * 0.52f)
                    lineTo(w * 0.76f, h * 0.59f)
                    lineTo(w * 0.96f, h * 0.20f)
                }
                drawPath(
                    dashed,
                    line,
                    style = Stroke(width = stroke, pathEffect = PathEffect.dashPathEffect(floatArrayOf(7f, 8f), 0f)),
                )
                drawRoundRect(
                    color = line,
                    topLeft = Offset(w * 0.67f, h * 0.29f),
                    size = Size(w * 0.29f, h * 0.20f),
                    cornerRadius = CornerRadius(8f.dp.toPx()),
                    style = Stroke(width = stroke, pathEffect = PathEffect.dashPathEffect(floatArrayOf(7f, 7f), 0f)),
                )
            }
            JournalArt.BARS -> {
                val heights = listOf(0.28f, 0.42f, 0.52f, 0.66f, 0.82f)
                val bottom = h * 0.92f
                heights.forEachIndexed { index, value ->
                    val barW = w * 0.078f
                    val left = w * (0.43f + index * 0.12f)
                    val barHeight = h * value
                    val barColor = accent.copy(alpha = if (index == heights.lastIndex) 0.24f else 0.13f)
                    val top = bottom - barHeight
                    val radius = minOf(barW / 2f, barHeight / 2f)
                    // One translucent path avoids a darker overlap at the base.
                    // Only the tops are rounded, as in the reference.
                    val bar = Path().apply {
                        moveTo(left, bottom)
                        lineTo(left, top + radius)
                        cubicTo(left, top + radius * 0.45f, left + radius * 0.45f, top, left + radius, top)
                        lineTo(left + barW - radius, top)
                        cubicTo(left + barW - radius * 0.45f, top, left + barW, top + radius * 0.45f, left + barW, top + radius)
                        lineTo(left + barW, bottom)
                        close()
                    }
                    drawPath(bar, barColor)
                }
            }
            JournalArt.FALL -> {
                val falling = Path().apply {
                    moveTo(w * 0.46f, h * 0.22f)
                    lineTo(w * 0.60f, h * 0.34f)
                    lineTo(w * 0.71f, h * 0.30f)
                    lineTo(w * 0.92f, h * 0.66f)
                }
                drawPath(falling, line, style = Stroke(width = stroke * 2f))
                drawCircle(accent.copy(alpha = 0.16f), w * 0.055f, Offset(w * 0.92f, h * 0.66f))
            }
            JournalArt.DOTS -> {
                // The calendar pattern sits behind the value, as in the reference.
                for (row in 0..2) for (column in 0..6) {
                    drawCircle(
                        color = ink.copy(alpha = 0.18f),
                        radius = 3.2f.dp.toPx(),
                        center = Offset(w * (0.18f + column * 0.115f), h * (0.60f + row * 0.13f)),
                    )
                }
            }
            JournalArt.CLOCK -> {
                val center = Offset(w * 0.90f, h * 0.80f)
                val radius = minOf(w, h) * 0.42f
                drawCircle(ink.copy(alpha = 0.22f), radius, center, style = Stroke(width = 3f.dp.toPx()))
                drawLine(ink.copy(alpha = 0.32f), center, Offset(center.x, center.y - radius * 0.62f), 3.5f.dp.toPx(), cap = StrokeCap.Round)
                drawLine(ink.copy(alpha = 0.32f), center, Offset(center.x + radius * 0.47f, center.y + radius * 0.34f), 3.5f.dp.toPx(), cap = StrokeCap.Round)
            }
            JournalArt.ENTRY -> {
                val y = h * 0.71f
                val dashed = Path().apply { moveTo(w * 0.12f, y); lineTo(w, y) }
                drawPath(dashed, line, style = Stroke(width = 2f.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)))
                drawCircle(ink.copy(alpha = 0.30f), w * 0.08f, Offset(w * 0.73f, y), style = Stroke(width = 3f.dp.toPx()))
                drawCircle(ink.copy(alpha = 0.30f), w * 0.025f, Offset(w * 0.73f, y))
                val arrow = Path().apply {
                    moveTo(w * 0.45f, y - h * 0.20f); lineTo(w * 0.45f, y - h * 0.04f)
                    moveTo(w * 0.38f, y - h * 0.11f); lineTo(w * 0.45f, y - h * 0.04f); lineTo(w * 0.52f, y - h * 0.11f)
                }
                drawPath(arrow, line, style = Stroke(width = 3f.dp.toPx(), cap = StrokeCap.Round))
            }
            JournalArt.ARROW -> {
                val dash = Path().apply { moveTo(w * 0.16f, h * 0.62f); lineTo(w * 0.92f, h * 0.62f) }
                drawPath(dash, accent.copy(alpha = 0.35f), style = Stroke(width = 2f.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f), 0f)))
                val tip = Offset(w * 0.78f, h * 0.89f)
                drawLine(accent.copy(alpha = 0.42f), Offset(w * 0.78f, h * 0.69f), tip, 3f.dp.toPx(), cap = StrokeCap.Round)
                drawLine(accent.copy(alpha = 0.42f), tip, Offset(w * 0.70f, h * 0.81f), 3f.dp.toPx(), cap = StrokeCap.Round)
                drawLine(accent.copy(alpha = 0.42f), tip, Offset(w * 0.86f, h * 0.81f), 3f.dp.toPx(), cap = StrokeCap.Round)
            }
            JournalArt.TARGET -> {
                val center = Offset(w * 0.87f, h * 0.84f)
                listOf(0.24f, 0.38f).forEach { scale ->
                    drawCircle(accent.copy(alpha = 0.26f), w * scale, center, style = Stroke(width = 3f.dp.toPx()))
                }
                drawCircle(accent.copy(alpha = 0.42f), w * 0.10f, center)
            }
            JournalArt.GAUGE -> {
                val gauge = Size(w * 0.70f, w * 0.70f)
                val origin = Offset(w * 0.31f, h * 0.59f)
                drawArc(accent.copy(alpha = 0.18f), 180f, 180f, false, origin, gauge, style = Stroke(width = 11f.dp.toPx(), cap = StrokeCap.Round))
                drawArc(accent.copy(alpha = 0.45f), 180f, 70f, false, origin, gauge, style = Stroke(width = 11f.dp.toPx(), cap = StrokeCap.Round))
                val pivot = Offset(origin.x + gauge.width / 2f, origin.y + gauge.height / 2f)
                drawLine(accent.copy(alpha = 0.55f), pivot, Offset(pivot.x + gauge.width * 0.22f, pivot.y - gauge.height * 0.34f), 3f.dp.toPx(), cap = StrokeCap.Round)
                drawCircle(accent.copy(alpha = 0.55f), 5f.dp.toPx(), pivot)
            }
            JournalArt.STRATEGY -> {
                val route = Path().apply {
                    moveTo(w * 0.15f, h * 0.86f)
                    cubicTo(w * 0.42f, h * 0.86f, w * 0.40f, h * 0.62f, w * 0.65f, h * 0.62f)
                    cubicTo(w * 0.75f, h * 0.62f, w * 0.83f, h * 0.52f, w * 0.94f, h * 0.52f)
                }
                drawPath(route, ink.copy(alpha = 0.24f), style = Stroke(width = 3f.dp.toPx(), cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(2f, 9f), 0f)))
                drawCircle(ink.copy(alpha = 0.28f), 4f.dp.toPx(), Offset(w * 0.15f, h * 0.86f))
                drawCircle(ink.copy(alpha = 0.28f), 4f.dp.toPx(), Offset(w * 0.65f, h * 0.62f))
                drawCircle(accent.copy(alpha = 0.65f), 6f.dp.toPx(), Offset(w * 0.94f, h * 0.52f))
            }
            JournalArt.TAGS -> {
                rotate(-10f, pivot = Offset(w * 0.70f, h * 0.72f)) {
                    listOf(0.55f to 0.50f, 0.66f to 0.66f, 0.50f to 0.82f).forEach { (x, y) ->
                        drawRoundRect(ink.copy(alpha = 0.23f), Offset(w * x, h * y), Size(w * 0.48f, h * 0.12f),
                            CornerRadius(20f.dp.toPx()), style = Stroke(width = 2f.dp.toPx()))
                    }
                }
            }
            JournalArt.NOTES -> {
                for (i in 0..2) {
                    drawRoundRect(
                        color = accent.copy(alpha = 0.13f),
                        topLeft = Offset(w * (0.60f + i * 0.02f), h * (0.20f + i * 0.09f)),
                        size = Size(w * (0.30f - i * 0.06f), 7f.dp.toPx()),
                        cornerRadius = CornerRadius(4f.dp.toPx()),
                    )
                }
            }
            JournalArt.PLAIN -> {
                drawRoundRect(
                    color = quiet,
                    topLeft = Offset(w * 0.10f, h * 0.77f),
                    size = Size(w * 0.10f, 3f.dp.toPx()),
                    cornerRadius = CornerRadius(2f.dp.toPx()),
                )
            }
            else -> Unit
        }
    }
}

private fun journalLeafDrawable(art: JournalArt): Int = when (art) {
    JournalArt.LEAF_01 -> R.drawable.journal_leaf_motif_01
    JournalArt.LEAF_02 -> R.drawable.journal_leaf_motif_02
    JournalArt.LEAF_03 -> R.drawable.journal_leaf_motif_03
    JournalArt.LEAF_04 -> R.drawable.journal_leaf_motif_04
    JournalArt.LEAF_05 -> R.drawable.journal_leaf_motif_05
    JournalArt.LEAF_06 -> R.drawable.journal_leaf_motif_06
    JournalArt.LEAF_07 -> R.drawable.journal_leaf_motif_07
    JournalArt.LEAF_08 -> R.drawable.journal_leaf_motif_08
    JournalArt.LEAF_09 -> R.drawable.journal_leaf_motif_09
    JournalArt.LEAF_10 -> R.drawable.journal_leaf_motif_10
    JournalArt.LEAF_11 -> R.drawable.journal_leaf_motif_11
    JournalArt.LEAF_12 -> R.drawable.journal_leaf_motif_12
    JournalArt.LEAF_13 -> R.drawable.journal_leaf_motif_13
    JournalArt.LEAF_14 -> R.drawable.journal_leaf_motif_14
    JournalArt.LEAF_15 -> R.drawable.journal_leaf_motif_15
    JournalArt.LEAF_16 -> R.drawable.journal_leaf_motif_16
    JournalArt.LEAF_17 -> R.drawable.journal_leaf_motif_17
    JournalArt.LEAF_18 -> R.drawable.journal_leaf_motif_18
    JournalArt.LEAF_19 -> R.drawable.journal_leaf_motif_19
    JournalArt.LEAF_20 -> R.drawable.journal_leaf_motif_20
    JournalArt.LEAF_21 -> R.drawable.journal_leaf_motif_21
    JournalArt.LEAF_22 -> R.drawable.journal_leaf_motif_22
    JournalArt.LEAF_23 -> R.drawable.journal_leaf_motif_23
    JournalArt.LEAF_24 -> R.drawable.journal_leaf_motif_24
    else -> R.drawable.journal_leaf_motif_01
}

@Composable
private fun JournalPill(
    text: String,
    ground: Color,
    ink: Color,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    onClick: (() -> Unit)? = null,
) {
    val shape = Dossier.corner(999.dp)
    Box(
        modifier
            .clip(shape)
            .background(ground)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 13.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (icon != null) BentoIcon(icon, null, tint = ink, modifier = Modifier.size(14.dp))
            Text(
                text,
                fontFamily = Dossier.fonts.jetbrainsMono,
                fontWeight = FontWeight.Bold,
                fontSize = 10.sp,
                letterSpacing = 1.sp,
                color = ink,
                maxLines = 1,
            )
        }
    }
}

/** The two halves form one mark; outcome and position direction are independent. */
@Composable
private fun JournalResultDirection(outcome: String, short: Boolean) {
    val b = Dossier.bento
    val resultColor = when (outcome) {
        "WIN" -> Color(0xFFB9E828)
        "LOSS" -> Color(0xFFFF9D8E)
        else -> b.accent
    }
    val resultInk = if (outcome == "WIN" || outcome == "LOSS") Color(0xFF10291F) else b.onAccent
    val directionGround = if (outcome == "WIN" || outcome == "LOSS") Color(0xFF0C3026)
        else Color(0xFF0F0D2D).copy(alpha = 0.62f)
    val badge = if (outcome.startsWith("ANAL")) "ANAL" else outcome.take(4)
    val directionColor = if (short) Color(0xFFFF9D8E) else Color(0xFFC4F03A)
    Row(Modifier.clip(RoundedCornerShape(10.dp)), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.height(32.dp).background(resultColor).padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
            Text(badge, fontFamily = Dossier.fonts.jetbrainsMono, fontWeight = FontWeight.Bold,
                fontSize = 10.sp, letterSpacing = 1.sp, color = resultInk, maxLines = 1)
        }
        Row(Modifier.height(32.dp).background(directionGround).padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            BentoGlyph(if (short) "trendDown" else "trendUp", size = 14.dp, tint = directionColor, decorated = false)
            Text(if (short) "SHORT" else "LONG", fontFamily = Dossier.fonts.jetbrainsMono,
                fontWeight = FontWeight.Bold, fontSize = 10.sp, letterSpacing = 1.sp,
                color = directionColor, maxLines = 1)
        }
    }
}

@Composable
private fun JournalSmallLabel(text: String, color: Color, modifier: Modifier = Modifier) {
    Text(
        text.uppercase(Locale.ROOT),
        modifier,
        fontFamily = Dossier.fonts.jetbrainsMono,
        fontWeight = FontWeight.SemiBold,
        fontSize = 9.sp,
        letterSpacing = 1.7.sp,
        color = color,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun JournalAction(
    text: String,
    icon: ImageVector,
    ground: Color,
    ink: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    iconTint: Color = ink,
) {
    val shape = Dossier.corner(999.dp)
    Box(
        modifier
            .height(48.dp)
            .clip(shape)
            .background(ground)
            .border(1.dp, Dossier.bento.hairline, shape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BentoIcon(icon, null, tint = iconTint, modifier = Modifier.size(15.dp))
            Text(
                text,
                fontFamily = Dossier.fonts.spaceGrotesk,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp,
                color = ink,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun JournalCircle(
    icon: ImageVector,
    description: String,
    ground: Color,
    ink: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: androidx.compose.ui.unit.Dp = 38.dp,
) {
    val shape = Dossier.corner(999.dp)
    Box(
        modifier
            .size(size)
            .clip(shape)
            .background(ground)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        BentoIcon(icon, description, tint = ink, modifier = Modifier.size(17.dp))
    }
}

@Composable
private fun JournalLevel(label: String, value: String, ground: Color, ink: Color, modifier: Modifier = Modifier) {
    val shape = Dossier.corner(5.dp)
    Box(
        modifier
            .clip(shape)
            .background(ground)
            .padding(horizontal = 12.dp, vertical = 9.dp),
    ) {
        Column {
            JournalSmallLabel(label, ink.copy(alpha = 0.62f))
            Spacer(Modifier.height(4.dp))
            Text(
                value,
                fontFamily = Dossier.fonts.spaceGrotesk,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp,
                color = ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun JournalChartImage(
    src: String,
    modifier: Modifier = Modifier,
    reloadKey: Int = 0,
    highResolution: Boolean = false,
    backdrop: Color? = null,
    tintOverlay: Color = Color.Transparent,
    onClick: () -> Unit,
) {
    val context = LocalContext.current
    var bitmap by remember(src, reloadKey, highResolution) { mutableStateOf<Bitmap?>(null) }
    var finished by remember(src, reloadKey, highResolution) { mutableStateOf(false) }
    LaunchedEffect(src, reloadKey, highResolution, context) {
        finished = false
        bitmap = withContext(Dispatchers.IO) { loadCachedJournalImage(context, src, highResolution) }
        finished = true
    }
    val b = Dossier.bento
    Box(
        modifier
            .clip(Dossier.corner(7.dp))
            .background(backdrop ?: b.surface)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        bitmap?.let {
            Image(
                it.asImageBitmap(),
                null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize(),
            )
            if (tintOverlay != Color.Transparent) {
                // The subtle card tint is preview-only; the lightbox still opens
                // the original, unmodified image at full resolution.
                Box(Modifier.matchParentSize().background(tintOverlay))
            }
        } ?: Text(
            if (finished) "IMAGE UNAVAILABLE · TAP TO OPEN" else "LOADING IMAGE…",
            fontFamily = Dossier.fonts.jetbrainsMono,
            fontSize = 9.sp,
            color = b.inkDim,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(12.dp),
        )
    }
}

@Composable
private fun JournalChartDots(active: Int, count: Int = 3, accent: Color, dim: Color) {
    Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
        repeat(count) { index ->
            Box(
                Modifier
                    .size(if (index == active) 21.dp else 8.dp, 8.dp)
                    .clip(Dossier.corner(999.dp))
                    .background(if (index == active) accent else dim),
            )
        }
    }
}

@Composable
internal fun JournalBentoCard(
    trade: TradeEntity,
    rankLabel: String,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onViewImage: (String) -> Unit,
    onShare: () -> Unit,
    onOpen: (() -> Unit)?,
    showActions: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val b = Dossier.bento
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val outcome = journalOutcome(trade)
    val skin = journalSkin(outcome)
    // Same full motif pool as the web Bento journal; keep each trade's art and
    // randomized placement stable through Compose recompositions.
    val cardArt = remember(trade.id) {
        val choices = JournalArt.values()
        choices[Random(trade.id.hashCode()).nextInt(choices.size)]
    }
    val cardAccent = remember(b.accent, skin.ground) { journalReadableAccent(b.accent, skin.ground) }
    val lossAccent = remember(b.rose, skin.ground) { journalReadableAccent(b.rose, skin.ground) }
    val artAccent = remember(skin.accent, skin.ground) { journalReadableAccent(skin.accent, skin.ground) }
    // A plan's projected return is not a realised result. Keep the same
    // decided-only rule as Classic and never invent +0.00% for an empty value.
    val rawPnl = journalPnl(trade.pnl).takeIf { outcome in DECIDED_OUTCOMES }
    val pnlText = rawPnl?.let { String.format(Locale.US, "%+.2f%%", it) } ?: "—"
    val strategies = journalStrategies(trade)
    val slots = remember(trade.imagesJson, trade.imagePath) { journalImageSlots(trade) }
    val filled = slots.count { it != null }
    val names = listOf("1 MIN", "15 MIN", "1 H")
    var chartIndex by remember(trade.id) { mutableStateOf(0) }
    var reloadTick by remember(trade.id) { mutableStateOf(0) }
    val image = slots.getOrNull(chartIndex)
    val shape = Dossier.corner(28.dp)
    // Dark translucent controls belong to the coloured card, not the light or
    // dark page behind it. This keeps their white labels legible in every theme.
    val panel = Color.Black.copy(alpha = 0.30f)
    val short = trade.direction.equals("Short", ignoreCase = true)
    val long = trade.direction.equals("Long", ignoreCase = true)
    val outcomeGround = when (outcome) {
        "WIN" -> journalReadableAccent(if (b.dark) b.mint else lerp(b.mint, Color.White, 0.40f), Color(0xFF103329))
        "LOSS" -> b.rose
        "ANALYSIS" -> panel
        else -> b.accent
    }
    val outcomeInk = when (outcome) {
        "WIN" -> Color(0xFF103329)
        "OPEN" -> b.onAccent
        "LOSS" -> b.onRose
        "ANALYSIS" -> skin.ink
        else -> b.onAccent
    }
    Box(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Brush.verticalGradient(listOf(skin.ground, lerp(skin.ground, Color.Black, 0.17f))))
            .border(1.dp, skin.ink.copy(alpha = 0.06f), shape),
    ) {
        // Artwork is a header accent, not a pattern stretched over the full
        // height of an arbitrarily long card. Clip it before drawing the text.
        JournalArtwork(
            cardArt, skin.ink, artAccent,
            Modifier.fillMaxWidth().height(220.dp).clipToBounds(),
            placementSeed = trade.id.hashCode(),
        )
        Column(Modifier.fillMaxWidth().padding(18.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (short || long) {
                    JournalResultDirection(outcome, short)
                } else {
                    JournalPill(outcome, outcomeGround, outcomeInk)
                    Spacer(Modifier.width(8.dp))
                    JournalPill(
                        trade.direction.ifBlank { "—" }.uppercase(Locale.ROOT),
                        panel,
                        if (short) lossAccent else cardAccent,
                        icon = when { short -> Icons.Filled.TrendingDown; long -> Icons.Filled.TrendingUp; else -> null },
                    )
                }
                Spacer(Modifier.weight(1f))
                Text(
                    rankLabel,
                    fontFamily = Dossier.fonts.jetbrainsMono,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 11.sp,
                    letterSpacing = 1.sp,
                    color = skin.ink.copy(alpha = 0.72f),
                )
            }
            Spacer(Modifier.height(18.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                Text(
                    trade.pair.singleLineDisplay(),
                    Modifier.weight(if (outcome == "ANALYSIS") 0.68f else 0.48f),
                    fontFamily = Dossier.fonts.spaceGrotesk,
                    fontWeight = FontWeight.Bold,
                    fontSize = 36.sp,
                    lineHeight = 35.sp,
                    letterSpacing = (-1.5).sp,
                    color = skin.ink,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Column(Modifier.weight(if (outcome == "ANALYSIS") 0.32f else 0.52f), horizontalAlignment = Alignment.End) {
                    JournalSmallLabel("RESULT", skin.ink.copy(alpha = 0.56f))
                    Spacer(Modifier.height(4.dp))
                    if (outcome == "ANALYSIS") {
                        // An unfilled chart has no realised result yet: the card prints
                        // the same dashed line the analysis motif uses, never +0.00%.
                        Canvas(Modifier.width(74.dp).height(30.dp)) {
                            val dim = skin.ink.copy(alpha = 0.35f)
                            drawRoundRect(
                                color = dim,
                                cornerRadius = CornerRadius(7.dp.toPx()),
                                style = Stroke(width = 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(7f, 6f), 0f)),
                            )
                            drawLine(dim, Offset(size.width * 0.64f, size.height * 0.82f), Offset(size.width * 0.95f, size.height * 0.82f), 2.dp.toPx())
                        }
                    } else {
                        Text(
                            pnlText,
                            fontFamily = Dossier.fonts.spaceGrotesk,
                            fontWeight = FontWeight.Bold,
                            fontSize = 34.sp,
                            letterSpacing = (-1.2).sp,
                            color = when {
                                rawPnl == null -> skin.ink.copy(alpha = 0.82f)
                                rawPnl < 0 -> lossAccent
                                else -> cardAccent
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    strategies.joinToString(" · ").ifBlank { "—" },
                    Modifier.weight(1f),
                    fontFamily = Dossier.fonts.spaceGrotesk,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp,
                    color = skin.ink.copy(alpha = 0.88f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    journalTradeDate(trade),
                    fontFamily = Dossier.fonts.jetbrainsMono,
                    fontSize = 9.5.sp,
                    color = skin.ink.copy(alpha = 0.66f),
                    maxLines = 1,
                )
            }
            // A partly closed group of boxes already has a realised figure: what
            // the closed boxes earned. The RESULT above stays a dash until the
            // whole group is decided.
            journalPartial(trade)?.let { partial ->
                Spacer(Modifier.height(10.dp))
                Text(
                    journalPartialText(partial),
                    fontFamily = Dossier.fonts.jetbrainsMono,
                    fontSize = 10.sp,
                    color = if (partial.rMultiple < 0) lossAccent else cardAccent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            val tags = trade.tags.split(',').map(String::trim).filter(String::isNotBlank)
            if (tags.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    JournalSmallLabel("TAGS", skin.ink.copy(alpha = 0.60f), Modifier.align(Alignment.CenterVertically))
                    tags.forEach { tag -> JournalPill(tag, panel, skin.ink.copy(alpha = 0.86f)) }
                }
            }
            val levels = listOfNotNull(
                trade.entry.takeIf(String::isNotBlank)?.let { "ENTRY" to it },
                trade.stop.takeIf(String::isNotBlank)?.let { "SL" to it },
                trade.target.takeIf(String::isNotBlank)?.let { "TP" to it }
                    ?: trade.exit.takeIf(String::isNotBlank)?.let { "EXIT" to it },
            )
            if (levels.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    levels.forEach { (label, value) ->
                        val levelModifier = if (levels.size == 1) Modifier.width(88.dp) else Modifier.weight(1f)
                        JournalLevel(label, value, panel, skin.ink, levelModifier)
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Column(Modifier.fillMaxWidth().clip(Dossier.corner(14.dp)).background(panel).padding(12.dp)) {
                JournalSmallLabel("NOTES", Color.White.copy(alpha = 0.7f))
                Spacer(Modifier.height(4.dp))
                Text(trade.note.ifBlank { "—" }, Modifier.fillMaxWidth(), fontFamily = Dossier.fonts.vazirmatn,
                    fontSize = 14.sp, lineHeight = 22.sp, color = Color.White,
                    textAlign = if (isPersianText(trade.note)) TextAlign.Right else TextAlign.Left)
            }
            Spacer(Modifier.height(16.dp))
            Box(Modifier.fillMaxWidth().height(1.dp).background(skin.ink.copy(alpha = 0.18f)))
            Spacer(Modifier.height(14.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                JournalSmallLabel("CHARTS · $filled", skin.ink.copy(alpha = 0.62f))
                Spacer(Modifier.weight(1f))
                Text(
                    "0${chartIndex + 1} / 0${slots.size}",
                    fontFamily = Dossier.fonts.jetbrainsMono,
                    fontSize = 10.sp,
                    letterSpacing = 1.sp,
                    color = skin.ink.copy(alpha = 0.70f),
                )
                Spacer(Modifier.width(8.dp))
                JournalCircle(
                    Icons.Filled.KeyboardArrowLeft,
                    "Previous chart",
                    panel,
                    skin.ink,
                    { chartIndex = (chartIndex + slots.size - 1) % slots.size },
                    size = 34.dp,
                )
                Spacer(Modifier.width(6.dp))
                JournalCircle(
                    Icons.Filled.KeyboardArrowRight,
                    "Next chart",
                    b.accent,
                    b.onAccent,
                    { chartIndex = (chartIndex + 1) % slots.size },
                    size = 34.dp,
                )
            }
            Spacer(Modifier.height(13.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                JournalSmallLabel("0${chartIndex + 1} · ${image?.caption?.ifBlank { null } ?: names.getOrElse(chartIndex) { "CHART" }}", skin.ink.copy(alpha = 0.66f))
                Spacer(Modifier.weight(1f))
                if (image?.src?.startsWith("http", ignoreCase = true) == true) {
                    JournalCircle(
                        Icons.Filled.Refresh,
                        "Reload image from its link",
                        panel,
                        skin.ink,
                        {
                            scope.launch {
                                withContext(Dispatchers.IO) { reloadJournalImage(context, image.src) }
                                reloadTick++
                            }
                        },
                        size = 28.dp,
                    )
                }
            }
            Spacer(Modifier.height(7.dp))
            Box(Modifier.fillMaxWidth().aspectRatio(2f)) {
                if (image != null) {
                    JournalChartImage(
                        src = image.src,
                        modifier = Modifier.fillMaxSize(),
                        reloadKey = reloadTick,
                        backdrop = lerp(skin.ground, Color.White, 0.62f),
                        tintOverlay = skin.ground.copy(alpha = 0.13f),
                    ) { onViewImage(image.src) }
                    JournalCircle(
                        Icons.Filled.Fullscreen,
                        "Open image full screen",
                        Color.Black.copy(alpha = 0.82f),
                        cardAccent,
                        { onViewImage(image.src) },
                        Modifier.align(Alignment.BottomEnd).padding(10.dp),
                        38.dp,
                    )
                } else {
                    val dashShape = Dossier.corner(18.dp)
                    Box(
                        Modifier
                            .fillMaxSize()
                            .clip(dashShape)
                            .background(skin.ink.copy(alpha = 0.06f))
                            .border(
                                1.4f.dp,
                                skin.ink.copy(alpha = 0.25f),
                                dashShape,
                            )
                            .clickable(enabled = showActions, onClick = onEdit),
                        contentAlignment = Alignment.Center,
                    ) {
                        JournalSmallLabel("NO CHART ATTACHED", skin.ink.copy(alpha = 0.55f))
                    }
                }
            }
            Spacer(Modifier.height(9.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                JournalSmallLabel(image?.caption?.ifBlank { null } ?: names.getOrElse(chartIndex) { "CHART" }, skin.ink.copy(alpha = 0.70f))
                Spacer(Modifier.weight(1f))
                JournalChartDots(chartIndex, slots.size, cardAccent, skin.ink.copy(alpha = 0.30f))
            }
            Spacer(Modifier.height(14.dp))
            Box(Modifier.fillMaxWidth().height(1.dp).background(skin.ink.copy(alpha = 0.18f)))
            Spacer(Modifier.height(14.dp))
            if (showActions) {
                Spacer(Modifier.height(16.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (onOpen != null) {
                        JournalAction("View dossier", Icons.Filled.Visibility, b.accent, b.onAccent, onOpen, Modifier.weight(1f))
                    } else {
                        Spacer(Modifier.weight(1f))
                    }
                    JournalAction("Share result", Icons.Filled.IosShare, panel, skin.ink, onShare, Modifier.weight(1f), iconTint = cardAccent)
                }
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    JournalAction("Edit", Icons.Filled.Edit, panel, skin.ink, onEdit, Modifier.weight(1f))
                    JournalAction("Delete", Icons.Filled.Delete, panel, lossAccent, onDelete, Modifier.weight(1f))
                }
            }
        }
    }
}

private fun isPersianText(value: String): Boolean =
    value.any { ch -> ch in '\u0590'..'\u08FF' || ch in '\uFB1D'..'\uFDFF' || ch in '\uFE70'..'\uFEFF' }

/** Organic badge silhouettes from the dossier reference. Glyphs are the same
 * 24-unit paths as the web, not a repeated star or a text symbol. */
private enum class JournalBadgeShape { SCALLOP, SQUIRCLE, FLOWER, CLOUD, ROSETTE }

@Composable
private fun JournalDossierBadge(
    glyph: String,
    shape: JournalBadgeShape,
    color: Color,
    ink: Color,
    size: Dp = 46.dp,
) {
    val scallop = remember {
        PathParser().parsePathString(
            "M50 3c6 0 9 6 14 8s12-1 16 4 1 11 3 16 8 8 8 14-6 9-8 14 1 12-4 16-11 1-16 3-8 8-14 8-9-6-14-8-12 1-16-4-1-11-3-16-8-8-8-14 6-9 8-14-1-12 4-16 11-1 16-3 8-8 14-8z",
        ).toPath()
    }
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.matchParentSize()) {
            val factor = this.size.minDimension / 100f
            scale(factor, factor, pivot = Offset.Zero) {
                when (shape) {
                    JournalBadgeShape.SCALLOP -> translate(0.5f, 5.5f) { drawPath(scallop, color) }
                    JournalBadgeShape.SQUIRCLE -> rotate(14f, pivot = Offset(50f, 50f)) {
                        drawRoundRect(color, Offset(12f, 12f), Size(76f, 76f), CornerRadius(28f))
                    }
                    JournalBadgeShape.FLOWER -> {
                        drawCircle(color, 31f, Offset(50f, 50f))
                        listOf(
                            Offset(83f, 50f), Offset(73.3f, 73.3f), Offset(50f, 83f), Offset(26.7f, 73.3f),
                            Offset(17f, 50f), Offset(26.7f, 26.7f), Offset(50f, 17f), Offset(73.3f, 26.7f),
                        ).forEach { drawCircle(color, 16f, it) }
                    }
                    JournalBadgeShape.CLOUD -> translate(0f, 2f) {
                        drawCircle(color, 22f, Offset(30f, 58f))
                        drawCircle(color, 26f, Offset(52f, 42f))
                        drawCircle(color, 20f, Offset(74f, 58f))
                        drawRoundRect(color, Offset(30f, 56f), Size(44f, 24f), CornerRadius(12f))
                    }
                    JournalBadgeShape.ROSETTE -> {
                        drawRoundRect(color, Offset(18f, 18f), Size(64f, 64f), CornerRadius(18f))
                        rotate(45f, pivot = Offset(50f, 50f)) {
                            drawRoundRect(color, Offset(18f, 18f), Size(64f, 64f), CornerRadius(18f))
                        }
                    }
                }
            }
        }
        BentoGlyph(glyph, size = size * 0.48f, tint = ink, decorated = false)
    }
}

@Composable
private fun JournalDetailTile(
    label: String,
    number: Int,
    ground: Color,
    ink: Color,
    art: JournalArt,
    accent: Color,
    glyph: String,
    badgeShape: JournalBadgeShape,
    badgeColor: Color,
    badgeInk: Color,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = Dossier.corner(28.dp)
    val shaded = lerp(ground, Color.Black, 0.12f)
    val end = if (contrastRatio(ink, shaded) >= 4.5f) shaded else ground
    Box(
        modifier
            .heightIn(min = 164.dp)
            .clip(shape)
            .background(Brush.verticalGradient(listOf(ground, end))),
    ) {
        JournalArtwork(art, ink, accent, Modifier.matchParentSize())
        Column(
            Modifier.fillMaxWidth().heightIn(min = 164.dp).padding(16.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                JournalDossierBadge(glyph, badgeShape, badgeColor, badgeInk)
                Spacer(Modifier.weight(1f))
                Text(
                    String.format(Locale.ROOT, "%02d", number),
                    fontFamily = Dossier.fonts.jetbrainsMono,
                    fontWeight = FontWeight.Medium,
                    fontSize = 11.sp,
                    letterSpacing = 1.sp,
                    color = ink.copy(alpha = 0.65f),
                )
            }
            Spacer(Modifier.height(14.dp))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                JournalSmallLabel(label, ink.copy(alpha = 0.72f))
                content()
            }
        }
    }
}

@Composable
private fun JournalDetailValue(value: String, ink: Color, maxLines: Int = 2) {
    Text(
        value,
        fontFamily = Dossier.fonts.spaceGrotesk,
        fontWeight = FontWeight.Bold,
        fontSize = 20.sp,
        letterSpacing = (-0.8).sp,
        color = ink,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun JournalDossierShareCard(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val b = Dossier.bento
    val shape = Dossier.corner(26.dp)
    Box(
        modifier
            .height(142.dp)
            .clip(shape)
            .background(b.accent)
            .clickable(onClick = onClick)
            .padding(16.dp),
    ) {
        Canvas(Modifier.matchParentSize()) {
            val mark = b.onAccent.copy(alpha = 0.20f)
            val center = Offset(size.width * 0.78f, size.height * 0.36f)
            val outerR = size.minDimension * 0.56f
            val innerR = size.minDimension * 0.42f
            drawCircle(
                mark,
                radius = outerR,
                center = center,
                style = Stroke(width = 2.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 14f), 0f)),
            )
            drawCircle(mark, radius = innerR, center = center, style = Stroke(width = 2.5.dp.toPx()))
            val span = innerR * 0.42f
            val p0 = Offset(center.x - span, center.y + span)
            val p1 = Offset(center.x + span, center.y - span)
            drawLine(mark, p0, p1, strokeWidth = 3.2.dp.toPx(), cap = StrokeCap.Round)
            val head = Path().apply {
                moveTo(p1.x - span * 1.05f, p1.y)
                lineTo(p1.x, p1.y)
                lineTo(p1.x, p1.y + span * 1.05f)
            }
            drawPath(head, mark, style = Stroke(width = 3.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        Column(
            Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Box(Modifier.size(46.dp), contentAlignment = Alignment.Center) {
                Canvas(Modifier.matchParentSize()) {
                    val f = this.size.minDimension / 100f
                    scale(f, f, pivot = Offset.Zero) {
                        drawCircle(b.onAccent, 31f, Offset(50f, 50f))
                        listOf(
                            Offset(83f, 50f), Offset(73.3f, 73.3f), Offset(50f, 83f), Offset(26.7f, 73.3f),
                            Offset(17f, 50f), Offset(26.7f, 26.7f), Offset(50f, 17f), Offset(73.3f, 26.7f),
                        ).forEach { drawCircle(b.onAccent, 16f, it) }
                    }
                    val cx = this.size.width / 2f
                    val cy = this.size.height / 2f
                    val arm = this.size.minDimension * 0.14f
                    val top = cy - this.size.minDimension * 0.18f
                    val bot = cy + this.size.minDimension * 0.18f
                    drawLine(b.accent, Offset(cx, bot), Offset(cx, top), strokeWidth = 2.4.dp.toPx(), cap = StrokeCap.Round)
                    val tip = Path().apply {
                        moveTo(cx - arm, top + arm)
                        lineTo(cx, top)
                        lineTo(cx + arm, top + arm)
                    }
                    drawPath(tip, b.accent, style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                }
            }
            Text(
                "Share result",
                fontFamily = Dossier.fonts.spaceGrotesk,
                fontWeight = FontWeight.Bold,
                fontSize = 20.sp,
                letterSpacing = (-0.6).sp,
                color = b.onAccent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun JournalDossierEditCard(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val ground = Color(0xFF1D3A66)
    val ink = Color(0xFFFFFFFF)
    val badgeBg = Color(0xFFD5E6FF)
    val shape = Dossier.corner(26.dp)
    Box(
        modifier
            .height(142.dp)
            .clip(shape)
            .background(ground)
            .clickable(onClick = onClick)
            .padding(16.dp),
    ) {
        Canvas(Modifier.matchParentSize()) {
            val mark = ink.copy(alpha = 0.18f)
            val w = size.width
            val h = size.height
            val pen = Path().apply {
                moveTo(w * 0.80f, h * 0.14f)
                lineTo(w * 0.92f, h * 0.28f)
                lineTo(w * 0.62f, h * 0.68f)
                lineTo(w * 0.48f, h * 0.72f)
                lineTo(w * 0.51f, h * 0.54f)
                close()
            }
            drawPath(pen, mark, style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            drawLine(
                mark,
                Offset(w * 0.36f, h * 0.86f),
                Offset(w * 0.94f, h * 0.86f),
                strokeWidth = 2.4.dp.toPx(),
                cap = StrokeCap.Round,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 12f), 0f),
            )
        }
        Column(
            Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Box(
                Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(badgeBg),
                contentAlignment = Alignment.Center,
            ) {
                BentoIcon(Icons.Filled.Edit, "Edit dossier", tint = ground, modifier = Modifier.size(19.dp))
            }
            Text(
                "Edit",
                fontFamily = Dossier.fonts.spaceGrotesk,
                fontWeight = FontWeight.Bold,
                fontSize = 20.sp,
                letterSpacing = (-0.6).sp,
                color = ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun JournalDossierAuxCard(
    text: String,
    icon: ImageVector,
    ground: Color,
    ink: Color,
    badgeBg: Color,
    badgeInk: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = Dossier.corner(24.dp)
    Row(
        modifier
            .height(74.dp)
            .clip(shape)
            .background(ground)
            .clickable(onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            Modifier
                .size(42.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(badgeBg),
            contentAlignment = Alignment.Center,
        ) {
            BentoIcon(icon, null, tint = badgeInk, modifier = Modifier.size(18.dp))
        }
        Text(
            text,
            fontFamily = Dossier.fonts.spaceGrotesk,
            fontWeight = FontWeight.Bold,
            fontSize = 15.sp,
            letterSpacing = (-0.4).sp,
            color = ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun JournalBentoDossier(
    trade: TradeEntity,
    rankLabel: String,
    folderName: String,
    onDismiss: () -> Unit,
    onViewImage: (String) -> Unit,
    onShare: () -> Unit,
    onEdit: () -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit,
) {
    val b = Dossier.bento
    val outcome = journalOutcome(trade)
    val strategies = journalStrategies(trade)
    val tags = trade.tags.split(',').map(String::trim).filter(String::isNotBlank)
    val slots = remember(trade.imagesJson, trade.imagePath) { journalImageSlots(trade) }
    val names = listOf("1 MIN", "15 MIN", "1 H")
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    var chartIndex by remember(trade.id) { mutableStateOf(0) }
    val image = slots.getOrNull(chartIndex)
    val dark = b.surface2.copy(alpha = 0.72f)
    val short = trade.direction.equals("Short", ignoreCase = true)
    val long = trade.direction.equals("Long", ignoreCase = true)
    val lightInk = Color(0xFFF5F2FF)
    val navyInk = Color(0xFFEAF3FF)
    val mintInk = Color(0xFFE7FFF5)
    val plumInk = Color(0xFFFFE6F0)
    val dateGround = journalReadableGround(lerp(b.violet, Color(0xFF211D50), 0.40f), lightInk)
    val timeGround = journalReadableGround(lerp(b.navyTile, Color(0xFF14224A), 0.24f), navyInk)
    val stopGround = journalReadableGround(lerp(b.plum, Color(0xFF3C1730), 0.40f), plumInk)
    val targetGround = journalReadableGround(lerp(b.teal, Color(0xFF10342B), 0.30f), mintInk)
    val riskGround = journalReadableGround(lerp(b.plum, Color(0xFF5A2F20), 0.80f), lightInk)
    val strategyGround = journalReadableGround(lerp(b.violet, Color(0xFF221658), 0.60f), lightInk)
    val tagsGround = journalReadableGround(lerp(b.violet, Color(0xFF302C5A), 0.78f), lightInk)
    val result = journalPnl(trade.pnl).takeIf { outcome in DECIDED_OUTCOMES }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(Modifier.fillMaxSize().background(b.page)) {
            Column(
                Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Spacer(Modifier.size(44.dp))
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            "DOSSIER · $rankLabel · ${folderName.uppercase(Locale.ROOT)}",
                            fontFamily = Dossier.fonts.jetbrainsMono,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 9.sp,
                            letterSpacing = 1.4.sp,
                            color = b.rose,
                            maxLines = 1,
                        )
                        Text(
                            "${trade.pair.singleLineDisplay()} · ${trade.direction.ifBlank { "—" }}",
                            fontFamily = Dossier.fonts.spaceGrotesk,
                            fontWeight = FontWeight.Bold,
                            fontSize = 21.sp,
                            letterSpacing = (-0.8).sp,
                            color = b.ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    BentoCornerClose(onDismiss, label = "Close dossier", size = 44.dp, cornerRadius = 14.dp)
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    if (short || long) {
                        JournalResultDirection(outcome, short)
                    } else {
                        JournalPill(outcome, b.surface, b.ink)
                        Spacer(Modifier.width(8.dp))
                        JournalPill(
                            trade.direction.ifBlank { "—" }.uppercase(Locale.ROOT),
                            b.accent,
                            b.onAccent,
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    // A partly closed group of boxes: what the closed ones earned.
                    journalPartial(trade)?.let { partial ->
                        Text(
                            journalPartialText(partial),
                            fontFamily = Dossier.fonts.jetbrainsMono,
                            fontSize = 10.sp,
                            color = if (partial.rMultiple < 0) b.rose else b.accent,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.width(10.dp))
                    }
                    JournalSmallLabel("RESULT", b.inkDim)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        result?.let { String.format(Locale.US, "%+.2f%%", it) } ?: "—",
                        fontFamily = Dossier.fonts.spaceGrotesk,
                        fontWeight = FontWeight.Bold,
                        fontSize = 20.sp,
                        color = if (result != null && result < 0) b.rose else b.accent,
                    )
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    JournalDetailTile("DATE", 1, dateGround, lightInk, JournalArt.DOTS, b.accent,
                        "dossierDate", JournalBadgeShape.SCALLOP, b.accent, b.onAccent, Modifier.weight(1f)) {
                        JournalDetailValue(journalTradeDate(trade), lightInk)
                    }
                    JournalDetailTile("TIMEFRAME", 2, timeGround, navyInk, JournalArt.CLOCK, b.accent,
                        "dossierTime", JournalBadgeShape.SQUIRCLE, Color(0xFFDBE6FF), Color(0xFF14224A), Modifier.weight(1f)) {
                        JournalDetailValue(trade.timeframe.ifBlank { "—" }.uppercase(Locale.ROOT), navyInk)
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    JournalDetailTile("ENTRY", 3, b.accent, b.onAccent, JournalArt.ENTRY, b.onAccent,
                        "dossierEntry", JournalBadgeShape.FLOWER, b.onAccent, b.accent, Modifier.weight(1f)) {
                        JournalDetailValue(trade.entry.ifBlank { "—" }, b.onAccent)
                    }
                    JournalDetailTile("STOP", 4, stopGround, plumInk, JournalArt.ARROW, Color(0xFFFF8FB0),
                        "dossierStop", JournalBadgeShape.SQUIRCLE, Color(0xFFFFC2D6), Color(0xFF3C1730), Modifier.weight(1f)) {
                        JournalDetailValue(trade.stop.ifBlank { "—" }, plumInk)
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    JournalDetailTile("TARGET", 5, targetGround, mintInk, JournalArt.TARGET, Color(0xFF6FE0B4),
                        "dossierTarget", JournalBadgeShape.SCALLOP, Color(0xFF6FE0B4), Color(0xFF10342B), Modifier.weight(1f)) {
                        JournalDetailValue(trade.target.ifBlank { "—" }, mintInk)
                    }
                    JournalDetailTile("RISK", 6, riskGround, lightInk, JournalArt.GAUGE, Color(0xFFFFB08A),
                        "dossierRisk", JournalBadgeShape.FLOWER, Color(0xFFFFB08A), Color(0xFF341A12), Modifier.weight(1f)) {
                        JournalDetailValue(trade.risk.ifBlank { "—" }, lightInk)
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    JournalDetailTile("STRATEGIES", 7, strategyGround, lightInk, JournalArt.STRATEGY, b.accent,
                        "dossierStrategy", JournalBadgeShape.CLOUD, Color(0xFFB9A9FF), Color(0xFF271C63), Modifier.weight(1f)) {
                        JournalDetailValue(strategies.joinToString(" · ").ifBlank { "—" }, lightInk, maxLines = Int.MAX_VALUE)
                    }
                    JournalDetailTile("TAGS", 8, tagsGround, lightInk, JournalArt.TAGS, b.accent,
                        "dossierTag", JournalBadgeShape.ROSETTE, Color(0xFFE6E0FF), Color(0xFF2A2554), Modifier.weight(1f)) {
                        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            (tags.ifEmpty { listOf("—") }).forEach { tag ->
                                JournalPill(tag, Color.Black.copy(alpha = 0.32f), lightInk, modifier = Modifier.heightIn(min = 26.dp))
                            }
                        }
                    }
                }
                if (trade.exit.isNotBlank()) {
                    Row(
                        Modifier.fillMaxWidth().clip(Dossier.corner(18.dp)).background(b.surface).padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        JournalSmallLabel("EXIT · ACTUAL", b.inkDim)
                        JournalDetailValue(trade.exit, b.ink)
                    }
                }
                val chartShape = Dossier.corner(24.dp)
                Box(
                    Modifier
                        .fillMaxWidth()
                        .clip(chartShape)
                        .background(timeGround)
                        .border(1.dp, b.hairline, chartShape),
                ) {
                    JournalArtwork(JournalArt.GRID, navyInk, b.accent, Modifier.matchParentSize())
                    Column(Modifier.fillMaxWidth().padding(16.dp)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            JournalDossierBadge("dossierChart", JournalBadgeShape.SQUIRCLE, Color(0xFFDBE6FF), Color(0xFF14224A), 38.dp)
                            Spacer(Modifier.width(10.dp))
                            JournalSmallLabel("CHARTS · ${slots.count { it != null }}", navyInk.copy(alpha = 0.72f))
                            Spacer(Modifier.weight(1f))
                            Text(
                                String.format(Locale.ROOT, "%02d / %02d", chartIndex + 1, slots.size),
                                fontFamily = Dossier.fonts.jetbrainsMono,
                                fontSize = 10.sp,
                                color = navyInk.copy(alpha = 0.76f),
                            )
                            Spacer(Modifier.width(8.dp))
                            JournalCircle(Icons.Filled.KeyboardArrowLeft, "Previous chart", b.page2, b.ink, { chartIndex = (chartIndex + slots.size - 1) % slots.size }, size = 34.dp)
                            Spacer(Modifier.width(6.dp))
                            JournalCircle(Icons.Filled.KeyboardArrowRight, "Next chart", b.accent, b.onAccent, { chartIndex = (chartIndex + 1) % slots.size }, size = 34.dp)
                        }
                        Spacer(Modifier.height(14.dp))
                        JournalSmallLabel("${String.format(Locale.ROOT, "%02d", chartIndex + 1)} · ${names.getOrElse(chartIndex) { "CHART" }}", navyInk.copy(alpha = 0.72f))
                        Spacer(Modifier.height(8.dp))
                        if (image != null) {
                            Box(Modifier.fillMaxWidth().height(190.dp)) {
                                JournalChartImage(image.src, Modifier.fillMaxSize(), 0, true) { onViewImage(image.src) }
                                JournalCircle(
                                    Icons.Filled.Fullscreen,
                                    "Open image full screen",
                                    b.page2,
                                    b.ink,
                                    { onViewImage(image.src) },
                                    Modifier.align(Alignment.BottomEnd).padding(10.dp),
                                    38.dp,
                                )
                            }
                        } else {
                            val emptyShape = Dossier.corner(20.dp)
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 172.dp)
                                    .clip(emptyShape)
                                    .background(Color(0xFF080F22).copy(alpha = 0.28f))
                                    .border(1.dp, Color(0xFFB9CAEE).copy(alpha = 0.24f), emptyShape)
                                    .padding(horizontal = 16.dp, vertical = 20.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
                            ) {
                                BentoGlyph(
                                    "image",
                                    size = 44.dp,
                                    shape = BentoBadgeShape.FLOWER,
                                    flower = Color(0xFFA9C8FF),
                                    flowerInk = Color(0xFF1B1426),
                                )
                                Text(
                                    "No chart snapshot",
                                    fontFamily = Dossier.fonts.spaceGrotesk,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp,
                                    color = navyInk,
                                    textAlign = TextAlign.Center,
                                )
                                Text(
                                    "Add your chart from Edit; no chart is invented here.",
                                    fontFamily = Dossier.fonts.inter,
                                    fontSize = 12.sp,
                                    lineHeight = 17.sp,
                                    color = Color(0xFFDBE6FF).copy(alpha = 0.74f),
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                        Spacer(Modifier.height(9.dp))
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            JournalSmallLabel(image?.caption?.ifBlank { null } ?: listOf("1M", "15M", "1H").getOrElse(chartIndex) { "CHART" }, navyInk.copy(alpha = 0.72f))
                            Spacer(Modifier.weight(1f))
                            JournalChartDots(chartIndex, slots.size, b.accent, navyInk.copy(alpha = 0.30f))
                        }
                    }
                }
                Box(
                    Modifier
                        .fillMaxWidth()
                        .clip(Dossier.corner(24.dp))
                        .background(targetGround)
                        .border(1.dp, b.hairline, Dossier.corner(24.dp)),
                ) {
                    JournalArtwork(JournalArt.NOTES, mintInk, Color(0xFF6FE0B4), Modifier.matchParentSize())
                    Column(Modifier.fillMaxWidth().padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            JournalDossierBadge("dossierNote", JournalBadgeShape.SCALLOP, Color(0xFF6FE0B4), Color(0xFF10342B), 38.dp)
                            Spacer(Modifier.width(10.dp))
                            JournalSmallLabel("NOTES", mintInk.copy(alpha = 0.72f))
                        }
                        Spacer(Modifier.height(9.dp))
                        Text(
                            trade.note.ifBlank { "—" },
                            Modifier.fillMaxWidth(),
                            fontFamily = Dossier.fonts.spaceGrotesk,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp,
                            lineHeight = 20.sp,
                            color = mintInk,
                            textAlign = if (isPersianText(trade.note)) TextAlign.Right else TextAlign.Left,
                        )
                    }
                }
                listOf(
                    "ENTRY REASON" to trade.entryReason,
                    "EXIT REASON" to trade.exitReason,
                    "EMOTION" to trade.emotion,
                    "LESSON / MISTAKE" to trade.mistake,
                ).filter { it.second.isNotBlank() }.forEach { (title, text) ->
                    Column(
                        Modifier.fillMaxWidth().clip(Dossier.corner(20.dp)).background(b.surface).padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        JournalSmallLabel(title, b.inkDim)
                        Text(text, fontSize = 14.sp, lineHeight = 20.sp, color = b.ink,
                            textAlign = if (isPersianText(text)) TextAlign.Right else TextAlign.Left)
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    JournalDossierShareCard(onShare, Modifier.weight(1f))
                    JournalDossierEditCard(onEdit, Modifier.weight(1f))
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    JournalDossierAuxCard(
                        text = "Copy summary",
                        icon = Icons.Filled.ContentCopy,
                        ground = Color(0xFFFFFDF9),
                        ink = Color(0xFF17151F),
                        badgeBg = Color(0xFFFFE0A3),
                        badgeInk = Color(0xFF4A3208),
                        onClick = {
                            val summary = buildString {
                                appendLine("${trade.pair} · ${trade.direction} · $outcome")
                                result?.let { appendLine("Result ${String.format(Locale.US, "%+.2f%%", it)}") }
                                appendLine("${journalTradeDate(trade)} · ${trade.timeframe} · $folderName")
                                appendLine("Entry ${trade.entry} / Stop ${trade.stop} / Target ${trade.target} / Exit ${trade.exit}")
                                if (strategies.isNotEmpty()) appendLine(strategies.joinToString(" · "))
                                if (trade.tags.isNotBlank()) appendLine(trade.tags)
                                if (trade.note.isNotBlank()) append(trade.note)
                            }
                            clipboard.setText(AnnotatedString(summary.trim()))
                            Toast.makeText(context, "Dossier copied", Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.weight(1f),
                    )
                    JournalDossierAuxCard(
                        text = "Duplicate",
                        icon = Icons.Filled.ContentCopy,
                        ground = Color(0xFFE6E0FF),
                        ink = Color(0xFF2A2554),
                        badgeBg = Color(0xFF2A2554),
                        badgeInk = Color(0xFFE6E0FF),
                        onClick = onDuplicate,
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(Modifier.fillMaxWidth()) {
                    JournalDossierAuxCard(
                        text = "Delete",
                        icon = Icons.Filled.Delete,
                        ground = Color(0xFFFFD6E2),
                        ink = Color(0xFF6E2749),
                        badgeBg = Color(0xFF6E2749),
                        badgeInk = Color(0xFFFFD6E2),
                        onClick = onDelete,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Spacer(Modifier.height(18.dp))
            }
        }
    }
}
