package com.pricealert.dossier.ui.components
import com.pricealert.dossier.ui.theme.corner

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import com.pricealert.dossier.ui.i18n.Text
import com.pricealert.dossier.ui.i18n.tr
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pricealert.dossier.ui.theme.Dossier
import kotlin.random.Random

/** Film-grain noise — the fixed fractalNoise overlay every web page draws with body::before. */
@Composable
fun GrainOverlay(modifier: Modifier = Modifier) {
    val palette = Dossier.colors
    val noise = remember {
        val bmp = android.graphics.Bitmap.createBitmap(160, 160, android.graphics.Bitmap.Config.ARGB_8888)
        val px = IntArray(160 * 160)
        for (i in px.indices) {
            val v = Random.nextInt(12, 38)
            px[i] = (v shl 24) or (if (palette.dark) 0xE9E4D6.toInt() else 0x141413.toInt())
        }
        bmp.setPixels(px, 0, 160, 0, 0, 160, 160)
        bmp.asImageBitmap()
    }
    androidx.compose.foundation.Canvas(modifier.fillMaxSize()) {
        var y = 0
        while (y < size.height) {
            var x = 0f
            while (x < size.width) {
                drawImage(noise, topLeft = Offset(x, y.toFloat()), alpha = palette.grainAlpha)
                x += 160f
            }
            y += 160
        }
    }
}

/** Ambient drifting orbs + faint grid — the AI page's ai-bg layer, reusable as a backdrop. */
@Composable
fun AmbientBackground(
    modifier: Modifier = Modifier,
    showGrid: Boolean = true,
    content: @Composable () -> Unit,
) {
    val palette = Dossier.colors
    val transition = rememberInfiniteTransition(label = "ambient")
    val driftA by transition.animateFloat(
        initialValue = -30f, targetValue = 40f,
        animationSpec = infiniteRepeatable(tween(26_000, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "orbA",
    )
    val driftB by transition.animateFloat(
        initialValue = 30f, targetValue = -40f,
        animationSpec = infiniteRepeatable(tween(32_000, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "orbB",
    )
    val gridPan by transition.animateFloat(
        initialValue = 0f, targetValue = 80f,
        animationSpec = infiniteRepeatable(tween(80_000), RepeatMode.Restart),
        label = "grid",
    )
    val breathe by transition.animateFloat(
        initialValue = 0.55f, targetValue = 0.9f,
        animationSpec = infiniteRepeatable(tween(9_000, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "breathe",
    )
    Box(modifier.fillMaxSize().background(palette.bg)) {
        if (showGrid) {
            androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
                val step = 42.dp.toPx()
                val pan = gridPan % step
                var x = -step + pan
                while (x < size.width) {
                    drawLine(palette.lineFaint, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1f)
                    x += step
                }
                var y = -step + pan
                while (y < size.height) {
                    drawLine(palette.lineFaint, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
                    y += step
                }
            }
        }
        Box(
            Modifier
                .size(300.dp)
                .align(Alignment.TopStart)
                .graphicsLayer {
                    translationX = driftA * 2.2f
                    translationY = driftA * 1.4f
                    alpha = breathe * 0.5f
                }
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(
                        listOf(palette.accent.copy(alpha = 0.22f), Color.Transparent)
                    )
                )
        )
        Box(
            Modifier
                .size(360.dp)
                .align(Alignment.BottomEnd)
                .graphicsLayer {
                    translationX = driftB * 2f
                    translationY = driftB * 1.2f
                    alpha = breathe * 0.45f
                }
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(
                        listOf(palette.up.copy(alpha = 0.14f), Color.Transparent)
                    )
                )
        )
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.radialGradient(
                        colors = listOf(Color.Transparent, palette.bg.copy(alpha = 0.72f)),
                        radius = 1_400f,
                    )
                )
        )
        content()
    }
}

/** `𐱅 · Markets` mono tag followed by a hairline rule — the website's .section-label. */
@Composable
fun SectionLabel(rune: String, text: String, modifier: Modifier = Modifier) {
    val palette = Dossier.colors
    if (Dossier.bentoMode) {
        val b = Dossier.bento
        Row(
            modifier = modifier.fillMaxWidth().padding(vertical = 10.dp).revealed(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BentoFlower(Modifier.size(18.dp), color = b.action, glyphColor = b.onAction)
            Spacer(Modifier.width(8.dp))
            Text(
                "· ${tr(text)}",
                fontFamily = Dossier.fonts.jetbrainsMono,
                color = b.inkDim,
                fontSize = 10.sp,
                letterSpacing = 2.sp,
            )
            Spacer(Modifier.width(12.dp))
            Box(
                Modifier
                    .weight(1f)
                    .height(1.dp)
                    .background(Brush.horizontalGradient(listOf(b.hairline, Color.Transparent)))
            )
        }
        return
    }
    Row(
        modifier = modifier.fillMaxWidth().padding(vertical = 10.dp).revealed(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            rune,
            fontFamily = Dossier.fonts.orkhon,
            color = palette.accent,
            fontSize = 14.sp,
        )
        Spacer(Modifier.width(8.dp))
        Text(
            "· ${tr(text)}",
            fontFamily = Dossier.fonts.jetbrainsMono,
            color = palette.muted,
            fontSize = 11.sp,
            letterSpacing = 1.6.sp,
        )
        Spacer(Modifier.width(12.dp))
        Box(
            Modifier
                .weight(1f)
                .height(1.dp)
                .background(Brush.horizontalGradient(listOf(palette.lineStrong, Color.Transparent)))
        )
    }
}

@Composable
fun MonoLabel(text: String, color: Color = Dossier.colors.dim, modifier: Modifier = Modifier) {
    if (Dossier.bentoMode) {
        Text(
            text.uppercase(),
            modifier = modifier,
            fontFamily = Dossier.fonts.jetbrainsMono,
            fontSize = 10.sp,
            letterSpacing = 2.sp,
            color = color,
        )
        return
    }
    Text(
        text.uppercase(),
        modifier = modifier,
        fontFamily = Dossier.fonts.jetbrainsMono,
        fontSize = 10.5.sp,
        letterSpacing = 1.8.sp,
        color = color,
    )
}

/** Fade-and-rise entrance, matching ai-fade-up (0.5s, cubic-bezier(0.2,0.8,0.2,1)). */
@Composable
fun FadeUp(
    modifier: Modifier = Modifier,
    delayMs: Int = 0,
    content: @Composable () -> Unit,
) {
    var started by remember { androidx.compose.runtime.mutableStateOf(false) }
    LaunchedEffect(Unit) { started = true }
    val progress by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (started) 1f else 0f,
        animationSpec = tween(durationMillis = 520, delayMillis = delayMs, easing = FastOutSlowInEasing),
        label = "fadeUp",
    )
    Box(
        modifier.graphicsLayer {
            alpha = progress
            translationY = (1f - progress) * 26f
        }
    ) { content() }
}

/**
 * A section of a page, revealed in order — the phone's answer to the browser's
 * `ai-fade-up` staggering.
 *
 * Every tab is rebuilt from nothing when it is opened: the NavHost disposes the
 * destination it leaves, so a new [TabReveal] hands out indices from zero again and
 * the page assembles itself, top to bottom, every single visit. The counter lives in
 * a composition local so the pieces do not have to know their own position — a card
 * asks for the next index when it enters composition, and the order it was written in
 * is the order it appears in.
 */
class RevealCursor {
    internal var next = 0
}

private val LocalReveal = staticCompositionLocalOf<RevealCursor?> { null }

private const val REVEAL_STEP_MS = 45
private const val REVEAL_STEPS = 12
private const val REVEAL_DURATION_MS = 460

/** Wraps one screen so its cards animate in sequence, starting from zero each visit. */
@Composable
fun TabReveal(content: @Composable () -> Unit) {
    val cursor = remember { RevealCursor() }
    // The page itself comes up from nothing first. Screens that keep their content in
    // a LazyColumn hand out their own items, so the card queue below cannot reach them
    // — this is what guarantees *every* tab is built rather than switched on.
    var started by remember { androidx.compose.runtime.mutableStateOf(false) }
    LaunchedEffect(Unit) { started = true }
    val page by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (started) 1f else 0f,
        animationSpec = tween(durationMillis = 420, easing = FastOutSlowInEasing),
        label = "pageReveal",
    )
    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer {
                alpha = page
                translationY = (1f - page) * 14f
            }
    ) {
        CompositionLocalProvider(LocalReveal provides cursor) { content() }
    }
}

/** The delay this piece waits for, or 0 outside a [TabReveal]. */
@Composable
private fun revealDelay(): Int {
    val cursor = LocalReveal.current ?: return 0
    return remember { (cursor.next++).coerceAtMost(REVEAL_STEPS) * REVEAL_STEP_MS }
}

/** Fade and lift, on this piece's own turn in the queue. Layout is untouched. */
@Composable
private fun Modifier.revealed(): Modifier {
    val delay = revealDelay()
    var started by remember { androidx.compose.runtime.mutableStateOf(false) }
    LaunchedEffect(Unit) { started = true }
    val progress by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (started) 1f else 0f,
        animationSpec = tween(durationMillis = REVEAL_DURATION_MS, delayMillis = delay, easing = FastOutSlowInEasing),
        label = "reveal",
    )
    return graphicsLayer {
        alpha = progress
        translationY = (1f - progress) * 28f
    }
}

@Composable
fun PulseDot(color: Color = Dossier.colors.up, size: androidx.compose.ui.unit.Dp = 8.dp) {
    val transition = rememberInfiniteTransition(label = "dot")
    val alpha by transition.animateFloat(
        initialValue = 1f, targetValue = 0.3f,
        animationSpec = infiniteRepeatable(tween(1_200), RepeatMode.Reverse),
        label = "dotAlpha",
    )
    Box(
        Modifier
            .size(size)
            .graphicsLayer { this.alpha = alpha }
            .clip(CircleShape)
            .background(color)
    )
}

@Composable
fun DossierButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    variant: ButtonVariant = ButtonVariant.BONE,
    enabled: Boolean = true,
    leadingIcon: androidx.compose.ui.graphics.vector.ImageVector? = null,
) {
    val palette = Dossier.colors
    if (Dossier.bentoMode) {
        val b = Dossier.bento
        val bg = when (variant) {
            ButtonVariant.BONE -> b.action
            ButtonVariant.GHOST -> Color.Transparent
            ButtonVariant.RED -> b.rose
        }
        val fg = when (variant) {
            ButtonVariant.BONE -> b.onAction
            ButtonVariant.GHOST -> b.ink
            ButtonVariant.RED -> Color.White
        }
        val shape = Dossier.corner(999.dp)
        val label: @Composable () -> Unit = {
            if (leadingIcon != null) {
                BentoIcon(leadingIcon, null, Modifier.size(16.dp)); Spacer(Modifier.width(8.dp))
            }
            Text(
                text,
                fontFamily = Dossier.fonts.spaceGrotesk,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                color = fg,
            )
        }
        if (variant == ButtonVariant.GHOST) {
            OutlinedButton(
                onClick = onClick,
                modifier = modifier.height(48.dp),
                enabled = enabled,
                shape = shape,
                border = BorderStroke(1.dp, b.hairline),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = fg),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
            ) { label() }
        } else {
            Button(
                onClick = onClick,
                modifier = modifier.height(48.dp),
                enabled = enabled,
                shape = shape,
                colors = ButtonDefaults.buttonColors(containerColor = bg, contentColor = fg),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
            ) { label() }
        }
        return
    }
    val bg = when (variant) {
        ButtonVariant.BONE -> palette.filled
        ButtonVariant.GHOST -> Color.Transparent
        ButtonVariant.RED -> palette.red
    }
    val fg = when (variant) {
        ButtonVariant.BONE -> palette.onFilled
        ButtonVariant.GHOST -> palette.bone
        ButtonVariant.RED -> palette.onDanger
    }
    if (variant == ButtonVariant.GHOST) {
        OutlinedButton(
            onClick = onClick,
            modifier = modifier.height(46.dp),
            enabled = enabled,
            shape = Dossier.corner(4.dp),
            border = BorderStroke(1.dp, palette.lineStrong),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = fg),
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
        ) {
            if (leadingIcon != null) {
                BentoIcon(leadingIcon, null, Modifier.size(16.dp)); Spacer(Modifier.width(8.dp))
            }
            Text(
                text,
                fontFamily = Dossier.fonts.jetbrainsMono,
                fontSize = 10.5.sp,
                letterSpacing = 1.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        }
    } else {
        Button(
            onClick = onClick,
            modifier = modifier.height(46.dp),
            enabled = enabled,
            shape = Dossier.corner(4.dp),
            colors = ButtonDefaults.buttonColors(containerColor = bg, contentColor = fg),
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
        ) {
            if (leadingIcon != null) {
                BentoIcon(leadingIcon, null, Modifier.size(16.dp)); Spacer(Modifier.width(8.dp))
            }
            Text(
                text,
                fontFamily = Dossier.fonts.jetbrainsMono,
                fontSize = 10.5.sp,
                letterSpacing = 1.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

enum class ButtonVariant { BONE, GHOST, RED }

@Composable
fun DossierTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    password: Boolean = false,
    singleLine: Boolean = true,
    minLines: Int = 1,
    placeholder: String = "",
    trailing: @Composable (() -> Unit)? = null,
) {
    val palette = Dossier.colors
    if (Dossier.bentoMode) {
        val b = Dossier.bento
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = modifier.fillMaxWidth(),
            label = {
                Text(
                    label,
                    fontFamily = Dossier.fonts.jetbrainsMono,
                    fontSize = 10.sp,
                    letterSpacing = 2.sp,
                    color = b.inkDim,
                )
            },
            placeholder = {
                Text(
                    placeholder,
                    fontFamily = Dossier.fonts.inter,
                    fontSize = 13.sp,
                    color = b.inkDim,
                )
            },
            singleLine = singleLine,
            minLines = minLines,
            textStyle = TextStyle(textDirection = TextDirection.Content, color = b.ink),
            visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
            trailingIcon = trailing,
            shape = Dossier.corner(18.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = b.action,
                unfocusedBorderColor = b.hairline,
                cursorColor = b.ink,
                focusedLabelColor = b.inkSoft,
                unfocusedLabelColor = b.inkDim,
                focusedTextColor = b.ink,
                unfocusedTextColor = b.ink,
                focusedContainerColor = b.surface2,
                unfocusedContainerColor = b.surface,
            ),
        )
        return
    }
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.fillMaxWidth(),
        label = {
            Text(
                label,
                fontFamily = Dossier.fonts.jetbrainsMono,
                fontSize = 10.5.sp,
                letterSpacing = 1.2.sp,
            )
        },
        placeholder = {
            Text(
                placeholder,
                fontFamily = Dossier.fonts.inter,
                fontSize = 13.sp,
                color = palette.dim,
            )
        },
        singleLine = singleLine,
        minLines = minLines,
        textStyle = TextStyle(textDirection = TextDirection.Content),
        visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
        trailingIcon = trailing,
        shape = Dossier.corner(4.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = palette.lineStrong,
            unfocusedBorderColor = palette.line,
            cursorColor = palette.bone,
            focusedLabelColor = palette.muted,
            unfocusedLabelColor = palette.dim,
            focusedTextColor = palette.bone,
            unfocusedTextColor = palette.bone,
            focusedContainerColor = palette.panel2,
            unfocusedContainerColor = palette.panel,
        ),
    )
}

/** Hairline dossier card with the website's 1px bone border and panel ground. */
@Composable
fun DossierCard(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val palette = Dossier.colors
    if (Dossier.bentoMode) {
        // The same card call every native screen already makes becomes a Bento
        // tile: 28dp corners, clipped blob art and the tile's own content ink.
        BentoTile(modifier.revealed()) { content() }
        return
    }
    Column(
        modifier
            .revealed()
            .clip(Dossier.corner(6.dp))
            .background(palette.panel)
            .border(1.dp, palette.line, Dossier.corner(6.dp))
            .padding(16.dp)
    ) { content() }
}
