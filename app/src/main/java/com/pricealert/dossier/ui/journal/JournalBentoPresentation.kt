package com.pricealert.dossier.ui.journal

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.pricealert.dossier.data.db.TradeEntity
import com.pricealert.dossier.ui.components.BentoIcon
import com.pricealert.dossier.ui.i18n.Text
import com.pricealert.dossier.ui.theme.Dossier
import com.pricealert.dossier.ui.theme.corner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * The expanded journal card language used by both native UI styles.
 *
 * Every field and chart comes from the Room [TradeEntity]. The decorative marks
 * (rings, calendar dots, clock, grid, target, ascending bars, notes rule) are
 * drawn here and are deliberately different per tile; no illustrative candles
 * are ever substituted for a missing journal image.
 */
internal enum class JournalArt {
    RINGS, GRID, BARS, FALL, DOTS, CLOCK, ARROW, TARGET, NOTES, PLAIN,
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
    return when (outcome.trim().uppercase(Locale.ROOT)) {
        "OPEN" -> JournalSkin(b.violet, b.onViolet, b.accent, JournalArt.RINGS)
        "ANALYSIS" -> JournalSkin(b.navyTile, b.onNavy, b.accent, JournalArt.GRID)
        "WIN" -> JournalSkin(b.teal, b.onTeal, b.accent, JournalArt.BARS)
        "LOSS" -> JournalSkin(b.plum, b.onPlum, b.rose, JournalArt.FALL)
        else -> JournalSkin(b.surface2, b.ink, b.accent, JournalArt.RINGS)
    }
}

@Composable
private fun JournalArtwork(
    art: JournalArt,
    ink: Color,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val quiet = ink.copy(alpha = 0.10f)
        val line = ink.copy(alpha = 0.18f)
        val stroke = 1.4f.dp.toPx()
        when (art) {
            JournalArt.RINGS -> {
                val center = Offset(w * 0.86f, h * 0.20f)
                listOf(0.32f, 0.50f, 0.70f, 0.92f).forEach { scale ->
                    drawCircle(
                        color = line,
                        radius = w * scale,
                        center = center,
                        style = Stroke(width = stroke),
                    )
                }
                drawCircle(
                    color = accent.copy(alpha = 0.09f),
                    radius = w * 0.20f,
                    center = Offset(w * 0.84f, h * 0.31f),
                )
            }
            JournalArt.GRID -> {
                for (i in 1..7) {
                    val x = w * i / 8f
                    drawLine(line, Offset(x, 0f), Offset(x, h), stroke * 0.55f)
                }
                for (i in 1..5) {
                    val y = h * i / 6f
                    drawLine(line, Offset(0f, y), Offset(w, y), stroke * 0.55f)
                }
                val dashed = Path().apply {
                    moveTo(w * 0.52f, h * 0.64f)
                    lineTo(w * 0.66f, h * 0.51f)
                    lineTo(w * 0.76f, h * 0.53f)
                    lineTo(w * 0.94f, h * 0.24f)
                }
                drawPath(
                    dashed,
                    line,
                    style = Stroke(width = stroke * 1.2f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 9f), 0f)),
                )
                drawRoundRect(
                    color = line,
                    topLeft = Offset(w * 0.66f, h * 0.24f),
                    size = Size(w * 0.26f, h * 0.24f),
                    cornerRadius = CornerRadius(14f.dp.toPx()),
                    style = Stroke(width = stroke, pathEffect = PathEffect.dashPathEffect(floatArrayOf(9f, 8f), 0f)),
                )
            }
            JournalArt.BARS -> {
                val heights = listOf(0.30f, 0.44f, 0.59f, 0.75f, 0.92f)
                heights.forEachIndexed { index, value ->
                    val barW = w * 0.085f
                    val left = w * (0.43f + index * 0.115f)
                    drawRoundRect(
                        color = accent.copy(alpha = 0.13f),
                        topLeft = Offset(left, h * (1f - value)),
                        size = Size(barW, h * value),
                        cornerRadius = CornerRadius(barW / 2f),
                    )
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
                for (row in 0..2) {
                    for (column in 0..6) {
                        val active = row == 1 && column == 3
                        drawCircle(
                            color = if (active) accent else quiet.copy(alpha = 0.65f),
                            radius = if (active) 5.2f.dp.toPx() else 3.4f.dp.toPx(),
                            center = Offset(w * (0.19f + column * 0.105f), h * (0.30f + row * 0.14f)),
                        )
                    }
                }
            }
            JournalArt.CLOCK -> {
                val center = Offset(w * 0.78f, h * 0.48f)
                val radius = minOf(w, h) * 0.25f
                drawCircle(line, radius, center, style = Stroke(width = 3f.dp.toPx()))
                drawLine(accent, center, Offset(center.x, center.y - radius * 0.62f), 3.5f.dp.toPx())
                drawLine(accent, center, Offset(center.x + radius * 0.47f, center.y + radius * 0.34f), 3.5f.dp.toPx())
            }
            JournalArt.ARROW -> {
                val dash = Path().apply { moveTo(w * 0.58f, h * 0.48f); lineTo(w * 0.94f, h * 0.48f) }
                drawPath(dash, line, style = Stroke(width = 2f.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f), 0f)))
                val tip = Offset(w * 0.84f, h * 0.76f)
                drawLine(accent.copy(alpha = 0.72f), Offset(w * 0.84f, h * 0.51f), tip, 2.5f.dp.toPx())
                drawLine(accent.copy(alpha = 0.72f), tip, Offset(w * 0.77f, h * 0.68f), 2.5f.dp.toPx())
                drawLine(accent.copy(alpha = 0.72f), tip, Offset(w * 0.91f, h * 0.68f), 2.5f.dp.toPx())
            }
            JournalArt.TARGET -> {
                val center = Offset(w * 0.50f, h * 0.62f)
                listOf(0.19f, 0.30f, 0.42f).forEach { scale ->
                    drawCircle(accent.copy(alpha = 0.38f), w * scale, center, style = Stroke(width = 4f.dp.toPx()))
                }
                drawCircle(accent.copy(alpha = 0.62f), w * 0.09f, center)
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
        }
    }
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
            BentoIcon(icon, null, tint = ink, modifier = Modifier.size(15.dp))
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
    val shape = Dossier.corner(14.dp)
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
            .clip(Dossier.corner(18.dp))
            .background(b.surface)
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
    onDuplicate: () -> Unit,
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
    val rawPnl = journalPnl(trade.pnl) ?: 0.0
    val pnlText = String.format(Locale.US, "%+.2f%%", rawPnl)
    val strategies = journalStrategies(trade)
    val slots = remember(trade.imagesJson, trade.imagePath) { journalImageSlots(trade).take(3) }
    val filled = slots.count { it != null }
    val names = listOf("1 MIN", "15 MIN", "1 H")
    var chartIndex by remember(trade.id) { mutableStateOf(0) }
    var reloadTick by remember(trade.id) { mutableStateOf(0) }
    val image = slots.getOrNull(chartIndex)
    val shape = Dossier.corner(28.dp)
    val panel = b.page2.copy(alpha = 0.72f)
    val short = trade.direction.equals("Short", ignoreCase = true)
    val outcomeGround = when (outcome) {
        "WIN" -> b.mint
        "LOSS" -> b.rose
        "ANALYSIS" -> b.surface2
        else -> b.accent
    }
    val outcomeInk = when (outcome) {
        "WIN", "OPEN" -> b.onAccent
        "LOSS" -> b.onRose
        else -> b.ink
    }
    Box(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(skin.ground)
            .border(1.dp, if (outcome == "ANALYSIS") b.accent.copy(alpha = 0.55f) else b.hairline, shape),
    ) {
        JournalArtwork(skin.art, skin.ink, skin.accent, Modifier.matchParentSize())
        Column(Modifier.fillMaxWidth().padding(18.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                JournalPill(outcome, outcomeGround, outcomeInk)
                Spacer(Modifier.width(8.dp))
                JournalPill(
                    if (short) "SHORT" else "LONG",
                    panel,
                    if (short) b.rose else b.accent,
                    icon = if (short) Icons.Filled.TrendingDown else Icons.Filled.TrendingUp,
                )
                Spacer(Modifier.weight(1f))
                Text(
                    rankLabel,
                    fontFamily = Dossier.fonts.jetbrainsMono,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 11.sp,
                    letterSpacing = 1.sp,
                    color = skin.ink.copy(alpha = 0.72f),
                )
                if (showActions) {
                    Spacer(Modifier.width(8.dp))
                    JournalCircle(
                        Icons.Filled.ContentCopy,
                        "Duplicate dossier",
                        panel,
                        skin.ink,
                        onDuplicate,
                        size = 36.dp,
                    )
                }
            }
            Spacer(Modifier.height(18.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                Text(
                    trade.pair.singleLineDisplay(),
                    Modifier.weight(0.58f),
                    fontFamily = Dossier.fonts.spaceGrotesk,
                    fontWeight = FontWeight.Bold,
                    fontSize = 34.sp,
                    lineHeight = 33.sp,
                    letterSpacing = (-1.5).sp,
                    color = skin.ink,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Column(Modifier.weight(0.42f), horizontalAlignment = Alignment.End) {
                    JournalSmallLabel("RESULT", skin.ink.copy(alpha = 0.56f))
                    Spacer(Modifier.height(4.dp))
                    if (outcome == "ANALYSIS") {
                        // An unfilled chart has no realised result yet: the card prints
                        // the same dashed line the analysis motif uses, never +0.00%.
                        Box(
                            Modifier
                                .width(74.dp)
                                .height(22.dp)
                                .clip(Dossier.corner(8.dp))
                                .border(1.dp, skin.ink.copy(alpha = 0.34f), Dossier.corner(8.dp)),
                        )
                    } else {
                        Text(
                            pnlText,
                            fontFamily = Dossier.fonts.spaceGrotesk,
                            fontWeight = FontWeight.Bold,
                            fontSize = 25.sp,
                            letterSpacing = (-1.2).sp,
                            color = if (rawPnl < 0) b.rose else b.accent,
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
                (trade.target.takeIf(String::isNotBlank) ?: trade.exit.takeIf(String::isNotBlank))?.let { "TP" to it },
            )
            if (levels.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    levels.forEach { (label, value) ->
                        val levelModifier = if (levels.size == 1) Modifier.width(112.dp) else Modifier.weight(1f)
                        JournalLevel(label, value, panel, skin.ink, levelModifier)
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            Box(Modifier.fillMaxWidth().height(1.dp).background(skin.ink.copy(alpha = 0.18f)))
            Spacer(Modifier.height(14.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                JournalSmallLabel("CHARTS · $filled", skin.ink.copy(alpha = 0.62f))
                Spacer(Modifier.weight(1f))
                Text(
                    "0${chartIndex + 1} / 03",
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
                    { chartIndex = (chartIndex + 2) % 3 },
                    size = 34.dp,
                )
                Spacer(Modifier.width(6.dp))
                JournalCircle(
                    Icons.Filled.KeyboardArrowRight,
                    "Next chart",
                    b.accent,
                    b.onAccent,
                    { chartIndex = (chartIndex + 1) % 3 },
                    size = 34.dp,
                )
            }
            Spacer(Modifier.height(13.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                JournalSmallLabel("0${chartIndex + 1} · ${names[chartIndex]}", skin.ink.copy(alpha = 0.66f))
                Spacer(Modifier.weight(1f))
                if (image?.src?.startsWith("http", ignoreCase = true) == true) {
                    JournalCircle(
                        Icons.Filled.Refresh,
                        "Reload image from its link",
                        panel,
                        skin.ink,
                        {
                            scope.launch(Dispatchers.IO) { reloadJournalImage(context, image.src) }
                            reloadTick++
                        },
                        size = 28.dp,
                    )
                }
            }
            Spacer(Modifier.height(7.dp))
            Box(Modifier.fillMaxWidth().height(178.dp)) {
                if (image != null) {
                    JournalChartImage(
                        image.src,
                        Modifier.fillMaxSize(),
                        reloadTick,
                        false,
                    ) { onViewImage(image.src) }
                    JournalCircle(
                        Icons.Filled.Fullscreen,
                        "Open image full screen",
                        b.page2,
                        b.ink,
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
                JournalSmallLabel("${chartIndex + 1}M", skin.ink.copy(alpha = 0.70f))
                Spacer(Modifier.weight(1f))
                JournalChartDots(chartIndex, 3, b.accent, skin.ink.copy(alpha = 0.30f))
            }
            Spacer(Modifier.height(14.dp))
            Box(Modifier.fillMaxWidth().height(1.dp).background(skin.ink.copy(alpha = 0.18f)))
            Spacer(Modifier.height(14.dp))
            JournalSmallLabel("NOTES", skin.ink.copy(alpha = 0.62f))
            Spacer(Modifier.height(8.dp))
            Text(
                trade.note.ifBlank { "—" }.singleLineDisplay(),
                Modifier.fillMaxWidth(),
                fontFamily = Dossier.fonts.spaceGrotesk,
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                color = skin.ink,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                textAlign = if (isPersianText(trade.note)) TextAlign.Right else TextAlign.Left,
            )
            if (showActions) {
                Spacer(Modifier.height(16.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (onOpen != null) {
                        JournalAction("View dossier", Icons.Filled.Visibility, b.accent, b.onAccent, onOpen, Modifier.weight(1f))
                    } else {
                        Spacer(Modifier.weight(1f))
                    }
                    JournalAction("Share result", Icons.Filled.IosShare, panel, skin.ink, onShare, Modifier.weight(1f))
                }
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    JournalAction("Edit", Icons.Filled.Edit, panel, skin.ink, onEdit, Modifier.weight(1f))
                    JournalAction("Delete", Icons.Filled.Delete, panel, b.rose, onDelete, Modifier.weight(1f))
                }
            }
        }
    }
}

private fun isPersianText(value: String): Boolean =
    value.any { ch -> ch in '\u0590'..'\u08FF' || ch in '\uFB1D'..'\uFDFF' || ch in '\uFE70'..'\uFEFF' }

@Composable
private fun JournalDetailTile(
    label: String,
    ground: Color,
    ink: Color,
    art: JournalArt,
    accent: Color,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = Dossier.corner(24.dp)
    Box(
        modifier
            .height(150.dp)
            .clip(shape)
            .background(ground)
            .border(1.dp, Dossier.bento.hairline, shape),
    ) {
        JournalArtwork(art, ink, accent, Modifier.matchParentSize())
        Column(Modifier.fillMaxSize().padding(15.dp)) {
            JournalSmallLabel(label, ink.copy(alpha = 0.72f))
            Spacer(Modifier.weight(1f))
            content()
        }
    }
}

@Composable
private fun JournalDetailValue(value: String, ink: Color) {
    Text(
        value,
        fontFamily = Dossier.fonts.spaceGrotesk,
        fontWeight = FontWeight.Bold,
        fontSize = 20.sp,
        letterSpacing = (-0.8).sp,
        color = ink,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
internal fun JournalBentoDossier(
    trade: TradeEntity,
    rankLabel: String,
    folderName: String,
    onDismiss: () -> Unit,
    onViewImage: (String) -> Unit,
    onShare: () -> Unit,
    onDuplicate: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val b = Dossier.bento
    val outcome = journalOutcome(trade)
    val strategies = journalStrategies(trade)
    val tags = trade.tags.split(',').map(String::trim).filter(String::isNotBlank)
    val slots = remember(trade.imagesJson, trade.imagePath) { journalImageSlots(trade).take(3) }
    val names = listOf("1 MIN", "15 MIN", "1 H")
    var chartIndex by remember(trade.id) { mutableStateOf(0) }
    val image = slots.getOrNull(chartIndex)
    val dark = b.surface2.copy(alpha = 0.72f)
    val short = trade.direction.equals("Short", ignoreCase = true)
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
                    JournalCircle(Icons.Filled.KeyboardArrowLeft, "Back", b.surface, b.ink, onDismiss, size = 44.dp)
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
                    JournalCircle(Icons.Filled.Close, "Close dossier", b.surface, b.ink, onDismiss, size = 44.dp)
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    JournalPill(outcome, b.surface, b.ink)
                    Spacer(Modifier.width(8.dp))
                    JournalPill(
                        if (short) "SHORT" else "LONG",
                        b.accent,
                        b.onAccent,
                        icon = if (short) Icons.Filled.TrendingDown else Icons.Filled.TrendingUp,
                    )
                    Spacer(Modifier.weight(1f))
                    JournalSmallLabel("RESULT", b.inkDim)
                    Spacer(Modifier.width(8.dp))
                    Box(Modifier.size(22.dp, 5.dp).clip(Dossier.corner(999.dp)).background(b.accent))
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    JournalDetailTile("DATE", b.violet, b.onViolet, JournalArt.DOTS, b.accent, Modifier.weight(1f)) {
                        JournalDetailValue(journalTradeDate(trade), b.onViolet)
                    }
                    JournalDetailTile("TIMEFRAME", b.navyTile, b.onNavy, JournalArt.CLOCK, b.accent, Modifier.weight(1f)) {
                        JournalDetailValue(trade.timeframe.ifBlank { "1M" }.uppercase(Locale.ROOT), b.onNavy)
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    JournalDetailTile("ENTRY", dark, b.ink, JournalArt.PLAIN, b.accent, Modifier.weight(1f)) {
                        JournalDetailValue(trade.entry.ifBlank { "—" }, b.ink)
                    }
                    JournalDetailTile("STOP", b.plum, b.onPlum, JournalArt.ARROW, b.rose, Modifier.weight(1f)) {
                        JournalDetailValue(trade.stop.ifBlank { "—" }, b.onPlum)
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    JournalDetailTile("TARGET", b.teal, b.onTeal, JournalArt.TARGET, b.mint, Modifier.weight(1f)) {
                        JournalDetailValue((trade.target.ifBlank { trade.exit }).ifBlank { "—" }, b.onTeal)
                    }
                    JournalDetailTile("RISK", dark, b.ink, JournalArt.PLAIN, b.accent, Modifier.weight(1f)) {
                        JournalDetailValue(trade.risk.ifBlank { "—" }, b.ink)
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    JournalDetailTile("STRATEGIES", b.violet, b.onViolet, JournalArt.PLAIN, b.accent, Modifier.weight(1f)) {
                        JournalDetailValue(strategies.joinToString(" · ").ifBlank { "—" }, b.onViolet)
                    }
                    JournalDetailTile("TAGS", dark, b.ink, JournalArt.PLAIN, b.accent, Modifier.weight(1f)) {
                        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            (tags.ifEmpty { listOf("—") }).take(2).forEach { tag ->
                                JournalPill(tag, b.page2, b.ink, modifier = Modifier.heightIn(min = 26.dp))
                            }
                        }
                    }
                }
                val chartShape = Dossier.corner(24.dp)
                Box(
                    Modifier
                        .fillMaxWidth()
                        .clip(chartShape)
                        .background(b.navyTile)
                        .border(1.dp, b.hairline, chartShape),
                ) {
                    JournalArtwork(JournalArt.GRID, b.onNavy, b.accent, Modifier.matchParentSize())
                    Column(Modifier.fillMaxWidth().padding(16.dp)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            JournalSmallLabel("CHARTS · ${slots.count { it != null }}", b.onNavy.copy(alpha = 0.72f))
                            Spacer(Modifier.weight(1f))
                            Text(
                                "0${chartIndex + 1} / 03",
                                fontFamily = Dossier.fonts.jetbrainsMono,
                                fontSize = 10.sp,
                                color = b.onNavy.copy(alpha = 0.76f),
                            )
                            Spacer(Modifier.width(8.dp))
                            JournalCircle(Icons.Filled.KeyboardArrowLeft, "Previous chart", b.page2, b.ink, { chartIndex = (chartIndex + 2) % 3 }, size = 34.dp)
                            Spacer(Modifier.width(6.dp))
                            JournalCircle(Icons.Filled.KeyboardArrowRight, "Next chart", b.accent, b.onAccent, { chartIndex = (chartIndex + 1) % 3 }, size = 34.dp)
                        }
                        Spacer(Modifier.height(14.dp))
                        JournalSmallLabel("0${chartIndex + 1} · ${names[chartIndex]}", b.onNavy.copy(alpha = 0.72f))
                        Spacer(Modifier.height(8.dp))
                        Box(Modifier.fillMaxWidth().height(190.dp)) {
                            if (image != null) {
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
                            } else {
                                Box(
                                    Modifier.fillMaxSize().clip(Dossier.corner(18.dp)).background(b.page2.copy(alpha = 0.75f)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    JournalSmallLabel("NO CHART ATTACHED", b.inkDim)
                                }
                            }
                        }
                        Spacer(Modifier.height(9.dp))
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            JournalSmallLabel("${chartIndex + 1}M", b.onNavy.copy(alpha = 0.72f))
                            Spacer(Modifier.weight(1f))
                            JournalChartDots(chartIndex, 3, b.accent, b.onNavy.copy(alpha = 0.30f))
                        }
                    }
                }
                Box(
                    Modifier
                        .fillMaxWidth()
                        .clip(Dossier.corner(24.dp))
                        .background(b.teal)
                        .border(1.dp, b.hairline, Dossier.corner(24.dp)),
                ) {
                    JournalArtwork(JournalArt.NOTES, b.onTeal, b.accent, Modifier.matchParentSize())
                    Column(Modifier.fillMaxWidth().padding(16.dp)) {
                        JournalSmallLabel("NOTES", b.onTeal.copy(alpha = 0.72f))
                        Spacer(Modifier.height(9.dp))
                        Text(
                            trade.note.ifBlank { "—" },
                            Modifier.fillMaxWidth(),
                            fontFamily = Dossier.fonts.spaceGrotesk,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp,
                            lineHeight = 20.sp,
                            color = b.onTeal,
                            textAlign = if (isPersianText(trade.note)) TextAlign.Right else TextAlign.Left,
                        )
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    JournalAction("Share result", Icons.Filled.IosShare, b.accent, b.onAccent, onShare, Modifier.weight(1f))
                    JournalAction("Duplicate", Icons.Filled.ContentCopy, b.violet, b.onViolet, onDuplicate, Modifier.weight(1f))
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    JournalAction("Edit", Icons.Filled.Edit, dark, b.ink, onEdit, Modifier.weight(1f))
                    JournalAction("Delete", Icons.Filled.Delete, b.plum, b.rose, onDelete, Modifier.weight(1f))
                }
                Spacer(Modifier.height(18.dp))
            }
        }
    }
}
