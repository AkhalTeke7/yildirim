package com.pricealert.dossier.ui.bento

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pricealert.dossier.ui.ai.LocalMarkdownTone
import com.pricealert.dossier.ui.ai.MarkdownTone
import com.pricealert.dossier.ui.ai.StreamUi
import com.pricealert.dossier.ui.theme.Dossier

/* ------------------------------------------------------------------ hues */

/** Scale a token's channels (factors > 1 brighten, < 1 darken), clamped to [0,1]. */
private fun shade(color: Color, factor: Float): Color = Color(
    red = (color.red * factor).coerceIn(0f, 1f),
    green = (color.green * factor).coerceIn(0f, 1f),
    blue = (color.blue * factor).coerceIn(0f, 1f),
    alpha = 1f,
)

/** Linear blend between two tokens, for label inks solved against tinted tiles. */
private fun mix(from: Color, to: Color, t: Float): Color = Color(
    red = from.red + (to.red - from.red) * t,
    green = from.green + (to.green - from.green) * t,
    blue = from.blue + (to.blue - from.blue) * t,
    alpha = 1f,
)

private val DECK_EASING = CubicBezierEasing(0.22f, 0.61f, 0.36f, 1f)

/** Compact deck height — the motion board's `.deck` is ~236px on a phone; the
 *  chat keeps its own room, so the cards are sized to the smallest readable box. */
val BentoAiDeckHeight = 176.dp

/* -------------------------------------------------------------- phases */

/** The four phases one AI turn can be in, exactly the four cards of the board. */
internal enum class AiTurnPhase { THINKING, PROCESSING, TOOL, RESPONDING }

/**
 * Which card (if any) represents this stream right now.
 *
 * A plain "hello" never touches a tool, so it only ever shows THINKING — never
 * all four cards. A turn that fetches data shows THINKING until the tool call
 * starts, TOOL while it runs, PROCESSING once the result is back with the model,
 * and RESPONDING while the answer streams. When the turn completes the stream
 * resets and the whole deck unmounts.
 */
internal fun aiTurnPhase(stream: StreamUi): AiTurnPhase? = when {
    stream.tool != null -> AiTurnPhase.TOOL
    com.pricealert.dossier.ui.ai.readableStream(stream.text).isNotBlank() -> AiTurnPhase.RESPONDING
    stream.sending && stream.tools.isNotEmpty() -> AiTurnPhase.PROCESSING
    stream.sending -> AiTurnPhase.THINKING
    else -> null
}

/* ----------------------------------------------------------------- deck */

/**
 * The AI turn deck — the four cards of the motion board, stacked so the newest
 * covers the previous one (`.card { animation: b-over … }` in the export).
 *
 * Covered cards stay mounted underneath, dimmed and inset (`x = depth × 8px`,
 * `filter: brightness(1 − depth × .12)`), which is what makes a phase change
 * read as one card sliding over another instead of a blink. Nothing here plays
 * unless it is the current phase of the turn.
 */
@Composable
internal fun AiPhaseDeck(phase: AiTurnPhase, stream: StreamUi) {
    // The phases of this turn in the order they happened. A new turn remounts a
    // fresh deck (the parent keys on stream.turnId), and the list is capped at
    // the four cards the board defines.
    var stack by remember { mutableStateOf(listOf(phase)) }
    LaunchedEffect(phase) {
        if (stack.lastOrNull() != phase) stack = (stack + phase).takeLast(4)
    }
    Box(
        Modifier
            .fillMaxWidth()
            .height(BentoAiDeckHeight),
    ) {
        stack.forEachIndexed { index, entry ->
            val depth = stack.lastIndex - index
            key(index) {
                DeckCardShell(depth = depth, enters = index > 0) {
                    when (entry) {
                        AiTurnPhase.THINKING -> ThinkingCard()
                        AiTurnPhase.PROCESSING -> ProcessingCard(stream)
                        AiTurnPhase.TOOL -> ToolCallCard(stream)
                        AiTurnPhase.RESPONDING -> RespondingCard(stream)
                    }
                }
            }
        }
    }
}

/** One stacked card: inset + scrim by depth, slide-up entrance for non-root cards. */
@Composable
private fun DeckCardShell(depth: Int, enters: Boolean, content: @Composable () -> Unit) {
    val inset by animateDpAsState((depth * 8).dp, tween(350, easing = DECK_EASING), label = "deck-inset")
    val scrim by animateFloatAsState(depth * 0.14f, tween(350, easing = DECK_EASING), label = "deck-scrim")
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(22.dp)
    if (enters) {
        AnimatedVisibility(
            visible = true,
            enter = slideInVertically(tween(460, easing = DECK_EASING)) { fullHeight -> fullHeight } +
                fadeIn(tween(240)),
            exit = fadeOut(tween(120)),
        ) {
            DeckCardBody(inset, scrim, shape, content)
        }
    } else {
        DeckCardBody(inset, scrim, shape, content)
    }
}

@Composable
private fun DeckCardBody(
    inset: androidx.compose.ui.unit.Dp,
    scrim: Float,
    shape: androidx.compose.foundation.shape.RoundedCornerShape,
    content: @Composable () -> Unit,
) {
    Box(Modifier.fillMaxSize().padding(horizontal = inset)) {
        content()
        if (scrim > 0.001f) {
            Box(Modifier.fillMaxSize().clip(shape).background(Color.Black.copy(alpha = scrim)))
        }
        Box(Modifier.fillMaxSize().clip(shape).border(1.dp, Color.White.copy(alpha = 0.07f), shape))
    }
}

/* ------------------------------------------------------------- scaffold */

@Composable
private fun PhaseCardScaffold(
    gradient: Brush,
    label: String,
    labelColor: Color,
    pill: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        Modifier
            .fillMaxSize()
            .clip(androidx.compose.foundation.shape.RoundedCornerShape(22.dp))
            .background(gradient)
            .padding(horizontal = 15.dp, vertical = 11.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            DeckMonoLabel(label, color = labelColor)
            Spacer(Modifier.weight(1f))
            PhasePill(pill)
        }
        content()
    }
}

@Composable
private fun DeckMonoLabel(text: String, color: Color) {
    androidx.compose.material3.Text(
        text.uppercase(),
        fontFamily = Dossier.fonts.jetbrainsMono,
        fontWeight = FontWeight.SemiBold,
        fontSize = 10.sp,
        letterSpacing = 1.9.sp,
        color = color,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun PhasePill(text: String) {
    Box(
        Modifier
            .clip(androidx.compose.foundation.shape.RoundedCornerShape(999.dp))
            .background(Color.Black.copy(alpha = 0.32f))
            .padding(horizontal = 10.dp, vertical = 4.dp),
    ) {
        DeckMonoLabel(text, color = Color.White.copy(alpha = 0.92f))
    }
}

/** The board's `.run` bar — an indeterminate lime sweep, used while the turn waits. */
@Composable
private fun IndeterminateBar(fill: Color) {
    val transition = rememberInfiniteTransition(label = "bento-ai-bar")
    val sweep by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1_400, easing = LinearEasing)),
        label = "bento-ai-bar-sweep",
    )
    Canvas(Modifier.fillMaxWidth().height(6.dp)) {
        val radius = CornerRadius(size.height / 2f, size.height / 2f)
        drawRoundRect(Color.Black.copy(alpha = 0.30f), cornerRadius = radius)
        val segment = size.width * 0.38f
        val left = -segment + (size.width + segment) * sweep
        drawRoundRect(fill, topLeft = Offset(left, 0f), size = Size(segment, size.height), cornerRadius = radius)
    }
}

/* --------------------------------------------------- envelope helpers */

private fun smoothstep(t: Float): Float = t * t * (3f - 2f * t)

private fun keyframe(t: Float, stops: FloatArray, values: FloatArray): Float {
    if (t <= stops[0]) return values[0]
    for (i in 1 until stops.size) {
        if (t <= stops[i]) {
            val local = (t - stops[i - 1]) / (stops[i] - stops[i - 1])
            return values[i - 1] + (values[i] - values[i - 1]) * smoothstep(local)
        }
    }
    return values[values.size - 1]
}

/** Lightning-strike scale envelope, matching `b-bolt-strike` (2.6s). */
private fun boltScale(t: Float, delay: Float): Float {
    val u = (((t - delay) % 1f) + 1f) % 1f
    return keyframe(u, floatArrayOf(0f, 0.03f, 0.07f, 0.11f, 0.18f, 1f), floatArrayOf(1f, 1.16f, 0.98f, 1.07f, 1f, 1f))
}

/** Flash burst synced to the first bolt, `b-flash` (2.6s). */
private fun flashAlpha(t: Float): Float {
    val u = t % 1f
    return keyframe(u, floatArrayOf(0f, 0.04f, 0.10f, 0.16f, 0.24f, 1f), floatArrayOf(0f, 0.9f, 0.12f, 0.55f, 0f, 0f))
}

/** Expanding ring visibility for the thinking art, `b-ring` (2.6s). */
private fun ringFrame(t: Float, index: Int): Pair<Float, Float> {
    val u = (((t - index * 0.18f) % 1f) + 1f) % 1f
    val eased = 1f - (1f - u) * (1f - u)   // easeOutQuad
    return (0.30f + 0.46f * eased) to (0.55f * (1f - eased))
}

private val BOLT = listOf(
    Offset(13f, 3f), Offset(6f, 13f), Offset(11f, 13f),
    Offset(10f, 21f), Offset(18f, 10f), Offset(13f, 10f),
)

private fun boltPath(origin: Offset, scale: Float): Path = Path().apply {
    BOLT.forEachIndexed { index, point ->
        val x = origin.x + point.x * scale
        val y = origin.y + point.y * scale
        if (index == 0) moveTo(x, y) else lineTo(x, y)
    }
    close()
}

/* ----------------------------------------------------------- 01 thinking */

@Composable
private fun ThinkingCard() {
    val b = Dossier.bento
    val gradient = Brush.linearGradient(listOf(shade(b.violet, 0.74f), shade(b.violetSoft, 0.82f)))
    val labelInk = mix(b.violet, Color.White, 0.80f)
    val transition = rememberInfiniteTransition(label = "bento-ai-thinking")
    val t by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2_600, easing = LinearEasing)),
        label = "bento-ai-thinking-t",
    )
    PhaseCardScaffold(gradient, "01 · Thinking", labelInk, pill = "Awaiting") {
        Canvas(Modifier.fillMaxWidth().weight(1f)) {
            drawThinkingArt(t, accent = b.accent, cloud = mix(b.violet, Color.White, 0.88f), ring = labelInk)
        }
        androidx.compose.material3.Text(
            "Thinking through your request…",
            fontFamily = Dossier.fonts.inter,
            fontWeight = FontWeight.ExtraBold,
            fontSize = 15.5.sp,
            letterSpacing = (-0.4).sp,
            lineHeight = 19.sp,
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        androidx.compose.material3.Text(
            "AWAITING FIRST TOKEN",
            fontFamily = Dossier.fonts.jetbrainsMono,
            fontWeight = FontWeight.SemiBold,
            fontSize = 9.5.sp,
            letterSpacing = 1.6.sp,
            color = labelInk,
        )
        IndeterminateBar(b.accent)
    }
}

private fun DrawScope.drawThinkingArt(t: Float, accent: Color, cloud: Color, ring: Color) {
    val center = Offset(size.width / 2f, size.height / 2f)
    // Ambient disc behind everything.
    drawCircle(cloud.copy(alpha = 0.12f), radius = size.height * 0.34f, center = center)
    // Staggered expanding rings (the third one carries the lime).
    for (i in 0 until 3) {
        val (fraction, alpha) = ringFrame(t, i)
        if (alpha <= 0.01f) continue
        drawCircle(
            color = if (i == 2) accent else ring,
            alpha = alpha,
            radius = size.height * fraction,
            center = center,
            style = Stroke(width = 1.5.dp.toPx()),
        )
    }
    // Flash synced to the first bolt.
    val flash = flashAlpha(t)
    if (flash > 0.01f) {
        drawCircle(accent, alpha = flash * 0.22f, radius = size.height * 0.46f, center = center)
    }
    // Cloud, drifting slowly.
    val drift = kotlin.math.sin(t * 2f * Math.PI).toFloat() * 2.4f.dp.toPx()
    val cloudCenterY = size.height * 0.34f
    val cloudTop = cloudCenterY - 11.dp.toPx() + drift
    drawCircle(cloud, radius = 11.5.dp.toPx(), center = Offset(center.x - 21.dp.toPx(), cloudCenterY + drift))
    drawCircle(cloud, radius = 15.5.dp.toPx(), center = Offset(center.x, cloudTop))
    drawCircle(cloud, radius = 10.5.dp.toPx(), center = Offset(center.x + 20.dp.toPx(), cloudCenterY + drift))
    drawRect(
        cloud,
        topLeft = Offset(center.x - 21.dp.toPx(), cloudCenterY - 5.dp.toPx() + drift),
        size = Size(42.dp.toPx(), 17.dp.toPx()),
    )
    // Bolts — both hang straight under the cloud, riding the same drift as it.
    // The small one strikes a beat later and trails the big one's right edge,
    // the same two-strike composition the web board draws.
    val big = boltScale(t, delay = 0f)
    val small = boltScale(t, delay = 0.09f)
    val cloudBottom = cloudCenterY + 12.dp.toPx() + drift
    drawPath(boltPath(Offset(center.x - 18.6.dp.toPx(), cloudBottom - 4.7.dp.toPx()), 1.55f * big), color = accent)
    drawPath(
        boltPath(Offset(center.x - 2.2.dp.toPx(), cloudBottom - 3.6.dp.toPx()), 1.18f * small),
        color = mix(Color(0xFF7A5CFF), Color.White, 0.35f),
    )
}

/* ------------------------------------------------- 02 processing (real) */

@Composable
private fun ProcessingCard(stream: StreamUi) {
    val b = Dossier.bento
    val gradient = Brush.linearGradient(listOf(b.navyTile, shade(b.navyTile, 0.52f)))
    val labelInk = mix(b.navyTile, Color.White, 0.78f)
    val done = stream.tools.size
    val pulse = rememberInfiniteTransition(label = "bento-ai-pulse")
    val glow by pulse.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1_000), androidx.compose.animation.core.RepeatMode.Reverse),
        label = "bento-ai-pulse-glow",
    )
    val spinner = rememberInfiniteTransition(label = "bento-ai-spin")
    val spin by spinner.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing)),
        label = "bento-ai-spin-angle",
    )
    PhaseCardScaffold(gradient, "02 · Processing", labelInk, pill = if (done == 1) "1 tool" else "$done tools") {
        // Three segment fills; the in-flight segment pulses lime.
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            repeat(3) { index ->
                val filled = index < done
                val active = index == done
                Box(
                    Modifier
                        .weight(1f)
                        .height(7.dp)
                        .clip(androidx.compose.foundation.shape.RoundedCornerShape(999.dp))
                        .background(
                            when {
                                filled -> b.mint
                                active -> b.accent.copy(alpha = glow)
                                else -> Color.Black.copy(alpha = 0.30f)
                            },
                        ),
                )
            }
        }
        // What actually ran this turn — real tool names from the runner.
        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            stream.tools.takeLast(2).forEach { name ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .height(26.dp)
                        .clip(androidx.compose.foundation.shape.RoundedCornerShape(999.dp))
                        .background(Color.Black.copy(alpha = 0.25f))
                        .padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(9.dp),
                ) {
                    Canvas(Modifier.size(16.dp)) {
                        drawCircle(b.mint, radius = size.minDimension / 2f)
                        val check = Path().apply {
                            moveTo(size.width * 0.26f, size.height * 0.54f)
                            lineTo(size.width * 0.44f, size.height * 0.70f)
                            lineTo(size.width * 0.76f, size.height * 0.34f)
                        }
                        drawPath(
                            check,
                            color = shade(b.mint, 0.28f),
                            style = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                        )
                    }
                    androidx.compose.material3.Text(
                        name,
                        Modifier.weight(1f),
                        fontFamily = Dossier.fonts.jetbrainsMono,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.sp,
                        color = Color.White.copy(alpha = 0.92f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    androidx.compose.material3.Text(
                        "OK",
                        fontFamily = Dossier.fonts.jetbrainsMono,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 9.5.sp,
                        letterSpacing = 1.4.sp,
                        color = labelInk,
                    )
                }
            }
            // The model is working through the results — live row.
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(26.dp)
                    .clip(androidx.compose.foundation.shape.RoundedCornerShape(999.dp))
                    .background(Color.Black.copy(alpha = 0.38f))
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(9.dp),
            ) {
                Canvas(Modifier.size(16.dp)) {
                    drawArc(
                        color = b.accent,
                        startAngle = spin,
                        sweepAngle = 270f,
                        useCenter = false,
                        style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round),
                    )
                }
                androidx.compose.material3.Text(
                    "Processing tool results…",
                    Modifier.weight(1f),
                    fontFamily = Dossier.fonts.inter,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.5.sp,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                androidx.compose.material3.Text(
                    "NOW",
                    fontFamily = Dossier.fonts.jetbrainsMono,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 9.5.sp,
                    letterSpacing = 1.4.sp,
                    color = b.accent,
                )
            }
        }
    }
}

/* ------------------------------------------------------ 03 tool call */

@Composable
private fun ToolCallCard(stream: StreamUi) {
    val b = Dossier.bento
    val gradient = Brush.linearGradient(listOf(shade(b.plum, 0.88f), shade(b.plum, 0.46f)))
    val labelInk = mix(b.plum, Color.White, 0.82f)
    val toolName = stream.tool.orEmpty()
    PhaseCardScaffold(gradient, "03 · Tool call", labelInk, pill = "Running") {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            // Terminal chip, tilted like the board's `rotate(8deg)` glyph.
            Box(
                Modifier
                    .size(40.dp)
                    .clip(androidx.compose.foundation.shape.RoundedCornerShape(14.dp))
                    .background(mix(b.plum, Color.White, 0.80f)),
                contentAlignment = Alignment.Center,
            ) {
                Canvas(Modifier.size(20.dp)) {
                    val stroke = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                    val path = Path().apply {
                        moveTo(size.width * 0.18f, size.height * 0.28f)
                        lineTo(size.width * 0.42f, size.height * 0.48f)
                        lineTo(size.width * 0.18f, size.height * 0.68f)
                    }
                    drawPath(path, color = shade(b.plum, 0.42f), style = stroke)
                    drawLine(
                        shade(b.plum, 0.42f),
                        start = Offset(size.width * 0.50f, size.height * 0.70f),
                        end = Offset(size.width * 0.84f, size.height * 0.70f),
                        strokeWidth = 2.4.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                }
            }
            Spacer(Modifier.weight(1f))
            androidx.compose.material3.Text(
                toolName,
                fontFamily = Dossier.fonts.jetbrainsMono,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
                color = b.rose,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 210.dp),
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            ToolChip("CALL ${stream.tools.size}", labelInk)
            ToolChip("LOCAL", labelInk)
        }
        Spacer(Modifier.weight(1f))
        androidx.compose.material3.Text(
            "RUNNING ON YOUR PHONE",
            fontFamily = Dossier.fonts.jetbrainsMono,
            fontWeight = FontWeight.SemiBold,
            fontSize = 9.sp,
            letterSpacing = 1.5.sp,
            color = labelInk,
        )
        IndeterminateBar(b.accent)
    }
}

@Composable
private fun ToolChip(text: String, ink: Color) {
    Box(
        Modifier
            .clip(androidx.compose.foundation.shape.RoundedCornerShape(999.dp))
            .background(Color.Black.copy(alpha = 0.28f))
            .padding(horizontal = 10.dp, vertical = 3.dp),
    ) {
        DeckMonoLabel(text, color = Color.White.copy(alpha = 0.85f))
    }
}

/* ------------------------------------------------------- 04 responding */

@Composable
private fun RespondingCard(stream: StreamUi) {
    val b = Dossier.bento
    val gradient = Brush.linearGradient(listOf(shade(b.teal, 1.28f), shade(b.teal, 0.72f)))
    val labelInk = mix(b.teal, Color.White, 0.72f)
    val answer = com.pricealert.dossier.ui.ai.readableStream(stream.text)
    val scroll = rememberScrollState()
    LaunchedEffect(answer.length) { scroll.animateScrollTo(scroll.maxValue) }
    PhaseCardScaffold(gradient, "04 · Responding", labelInk, pill = "Streaming") {
        Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(scroll)) {
            androidx.compose.runtime.CompositionLocalProvider(
                LocalMarkdownTone provides MarkdownTone(
                    ink = b.onTeal, soft = b.onTeal.copy(alpha = 0.82f), dim = b.onTeal.copy(alpha = 0.62f),
                    codeBackground = Color(0x3D000000), codeBar = Color(0x52000000), codeCell = Color(0x2E000000),
                    divider = b.onTeal.copy(alpha = 0.18f),
                ),
            ) {
                com.pricealert.dossier.ui.ai.MarkdownContent(answer.ifBlank { "Preparing the next step…" })
            }
            androidx.compose.material3.Text("▌", color = b.accent)
        }
    }
}

/* --------------------------------------------------- answer tile (final) */

/**
 * The AI answer once the turn is complete — the «04 · Responding» voice from
 * the motion board, kept as the plain Bento chat surface: teal gradient, no
 * header row, no caret. Only whitespace and the answer remain.
 */
@Composable
internal fun BentoAiAnswerTile(content: @Composable () -> Unit) {
    val b = Dossier.bento
    val gradient = Brush.linearGradient(listOf(shade(b.teal, 1.28f), shade(b.teal, 0.72f)))
    val onTeal = b.onTeal
    Box(
        Modifier
            .fillMaxWidth()
            .clip(androidx.compose.foundation.shape.RoundedCornerShape(24.dp))
            .background(gradient)
            .border(1.dp, Color.White.copy(alpha = 0.07f), androidx.compose.foundation.shape.RoundedCornerShape(24.dp))
            .padding(horizontal = 17.dp, vertical = 15.dp),
    ) {
        androidx.compose.runtime.CompositionLocalProvider(
            LocalMarkdownTone provides MarkdownTone(
                ink = onTeal,
                soft = onTeal.copy(alpha = 0.82f),
                dim = onTeal.copy(alpha = 0.62f),
                codeBackground = Color(0x3D000000),
                codeBar = Color(0x52000000),
                codeCell = Color(0x2E000000),
                divider = onTeal.copy(alpha = 0.18f),
            ),
        ) {
            content()
        }
    }
}
