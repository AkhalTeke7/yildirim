package com.pricealert.dossier.ui.bento

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pricealert.dossier.data.admin.FeatureGate
import com.pricealert.dossier.data.admin.InboxStore
import com.pricealert.dossier.ui.i18n.Text
import com.pricealert.dossier.ui.theme.Dossier
import com.pricealert.dossier.ui.theme.ThemeMode
import com.pricealert.dossier.ui.theme.UiStyle
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * The mobile-first Bento document, transcribed from `styles/bento.css` and
 * `js/bento/kit.js`.
 *
 * This is deliberately a separate package from the shared "recolour" helpers in
 * `ui.components`: the phone draws its own brand header, tile grid, flower
 * mark, pill controls, bottom navigation, drawer and sheets. Bento routes are
 * native controls against the hoisted ViewModels — never a Classic screen in a
 * coloured box, an "Expand" escape hatch or a redirect to the other style.
 * The one shared element is the live chart card, because it is the chart itself.
 */

/* ------------------------------------------------------------------ routes */

data class BentoRoute(
    val id: String,
    val title: String,
    val sub: String,
    val group: String,
    val icon: String,
)

val BENTO_ROUTES = listOf(
    BentoRoute("markets", "Markets", "Markets", "Trade", "trend"),
    BentoRoute("alerts", "Alerts", "Create & Track Alerts", "Trade", "bell"),
    BentoRoute("journal", "Journal", "Trading Journal", "Journal", "book"),
    BentoRoute("analysis", "Analyze", "Trading Journal", "Journal", "activity"),
    BentoRoute("checklist", "Checklist", "Pre-trade Checklist", "Journal", "checkCircle"),
    BentoRoute("sessions", "Sessions", "Market Sessions", "Tools", "clock"),
    BentoRoute("news", "News", "Weekly Economic Pulse", "Tools", "news"),
    BentoRoute("indicators", "Indicators", "Live market chart", "Tools", "code"),
    BentoRoute("chart-style", "Chart style", "Live market chart", "Tools", "palette"),
    BentoRoute("ai", "AI console", "AI Console · Dossier Mode", "Tools", "sparkles"),
    BentoRoute("settings", "Settings", "Settings & API Keys", "System", "sliders"),
    BentoRoute("inbox", "Inbox", "Announcements", "System", "inbox"),
    BentoRoute("feedback", "Feedback", "Send Feedback", "System", "send"),
    BentoRoute("server", "Desktop mode", "Settings & API Keys", "System", "device"),
    BentoRoute("capabilities", "Every endpoint", "Settings & API Keys", "System", "database"),
)

val BENTO_GROUPS = listOf("Trade", "Journal", "Tools", "System")
val BENTO_TABS = listOf(
    BentoRoute("markets", "Markets", "Markets", "", "trend"),
    BentoRoute("alerts", "Alerts", "", "", "bell"),
    BentoRoute("journal", "Journal", "", "", "calendar"),
    BentoRoute("ai", "AI", "", "", "sparkles"),
)

/**
 * The Classic shell wraps each destination in `Gated(feature)`. Bento has more
 * routes than Classic, so its extra chart / analysis pages inherit the gate of
 * the Classic destination they belong to. A null key means Classic does not
 * gate that destination (Settings and the desktop / registry pages).
 */
fun bentoGateFor(route: String): String? = when (bentoRouteFor(route)) {
    "markets", "chart-style", "indicators" -> "markets"
    "alerts" -> "alerts"
    "journal", "analysis" -> "journal"
    "news" -> "news"
    "sessions" -> "sessions"
    "checklist" -> "checklist"
    "ai" -> "ai"
    "inbox" -> "inbox"
    "feedback" -> "feedback"
    else -> null
}

private fun gateAllows(route: String, gate: com.pricealert.dossier.data.admin.GateState): Boolean =
    bentoGateFor(route)?.let { gate.enabled(it) } ?: true

fun bentoRouteFor(raw: String?): String {
    val path = raw.orEmpty().trim().trimStart('/')
    val first = path.substringBefore('/')
    val last = path.substringAfterLast('/')
    if (first == "journal" && last == "analyze") return "analysis"
    return BENTO_ROUTES.firstOrNull { it.id == first }?.id
        ?: BENTO_ROUTES.firstOrNull { it.id == last }?.id
        ?: "markets"
}

fun bentoSubtitleFor(route: String): String =
    BENTO_ROUTES.firstOrNull { it.id == bentoRouteFor(route) }?.sub ?: "Markets"

/** Everything after the destination, e.g. `settings/appearance` -> `appearance`. */
fun bentoRouteParts(raw: String): List<String> =
    raw.trim().trimStart('/').split('/').filter { it.isNotBlank() }.drop(1)

/* -------------------------------------------------------------- tile tokens */

/** The tile's own ink is composed down, so BentoLabel/BentoHint stay readable on lime. */
val LocalBentoTileInk = staticCompositionLocalOf<Color?> { null }

@Composable
private fun bentoInk(): Color = LocalBentoTileInk.current ?: Dossier.bento.ink

enum class BentoTone { SURFACE, INK, FLAT, LIME, VIOLET, PLUM, TEAL, NAVY, ROSE, DASHED }
enum class BentoPad(val dp: Dp) { SMALL(15.dp), NORMAL(19.dp), LARGE(22.dp) }
enum class BentoButtonVariant { ACTION, VIOLET, GHOST, QUIET, ROSE }
enum class BentoCircleVariant { DEFAULT, ACCENT, VIOLET, PLAIN }

@Composable
private fun tileColors(tone: BentoTone): Pair<Color, Color> {
    val b = Dossier.bento
    return when (tone) {
        BentoTone.SURFACE, BentoTone.INK, BentoTone.DASHED -> b.surface to b.ink
        BentoTone.FLAT -> b.ghost to b.ink
        BentoTone.LIME -> b.accent to b.onAccent
        BentoTone.VIOLET -> b.violet to b.onViolet
        BentoTone.PLUM -> b.plum to b.onPlum
        BentoTone.TEAL -> b.teal to b.onTeal
        BentoTone.NAVY -> b.navyTile to b.onNavy
        BentoTone.ROSE -> b.rose to b.onRose
    }
}

/* ------------------------------------------------------------- flower mark */

/**
 * The kit's scalloped flower: a smooth nine-lobe polar wave, not twelve circles.
 * The old native mark read as a gear; this is the same path `icons.js` draws.
 */
@Composable
fun BentoFlowerMark(
    modifier: Modifier = Modifier,
    size: Dp = 48.dp,
    color: Color = Dossier.bento.accent,
    glyph: String? = null,
    glyphIcon: String? = null,
    glyphColor: Color = Dossier.bento.onAccent,
    lobes: Int = 9,
) {
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.matchParentSize()) {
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
            val factor = this.size.minDimension / 100f
            scale(scaleX = factor, scaleY = factor, pivot = Offset.Zero) {
                drawPath(path = path, color = color)
            }
        }
        if (glyph != null) {
            Text(
                glyph,
                fontFamily = Dossier.fonts.spaceGrotesk,
                fontWeight = FontWeight.Bold,
                fontSize = (size.value * 0.38f).sp,
                color = glyphColor,
                textAlign = TextAlign.Center,
                maxLines = 1,
            )
        } else if (glyphIcon != null) {
            BentoGlyph(glyphIcon, size = size * 0.46f, tint = glyphColor)
        }
    }
}

/* -------------------------------------------------------------------- tile */

private fun DrawScope.drawBlob(center: Offset, radius: Float, color: Color, rotation: Float, alpha: Float) {
    rotate(rotation, pivot = center) {
        drawOval(
            color = color.copy(alpha = alpha),
            topLeft = Offset(center.x - radius, center.y - radius * 0.9f),
            size = Size(radius * 2f, radius * 1.8f),
        )
    }
}

@Composable
fun BentoTileCard(
    modifier: Modifier = Modifier,
    tone: BentoTone = BentoTone.SURFACE,
    wide: Boolean = false,
    tall: Boolean = false,
    hero: Boolean = false,
    selected: Boolean = false,
    art: String = "",
    pad: BentoPad = BentoPad.NORMAL,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val b = Dossier.bento
    val (bg, fg) = tileColors(tone)
    val shape = RoundedCornerShape(28.dp)
    val minHeight: Dp = when {
        hero -> 218.dp
        tall -> 150.dp
        else -> 0.dp
    }
    Box(
        modifier
            .then(if (wide) Modifier.fillMaxWidth() else Modifier)
            .defaultMinSize(minHeight = minHeight)
            .clip(shape)
            .background(bg)
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = when {
                    selected -> b.accent
                    tone == BentoTone.DASHED -> b.hairlineStrong
                    else -> b.hairline
                },
                shape = shape,
            )
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
    ) {
        if (art.isNotEmpty()) {
            Canvas(Modifier.matchParentSize()) {
                val w = size.width
                val h = size.height
                val blob = fg.copy(alpha = if (b.dark) 0.10f else 0.085f)
                val ink = Color(0xFF0A0814).copy(alpha = 0.16f)
                if (art.contains('a')) {
                    drawBlob(Offset(w * 0.85f, h * 0.04f), w * 0.31f, blob, 18f, 1f)
                }
                if (art.contains('b')) {
                    drawBlob(Offset(w * 0.78f, h * 1.05f), w * 0.23f, if (b.dark) ink else blob, -24f, 0.8f)
                }
                if (art.contains('c')) {
                    drawBlob(Offset(w * 0.06f, h * 1.02f), w * 0.24f, if (b.dark) ink else blob, 32f, 0.65f)
                }
            }
        }
        CompositionLocalProvider(LocalBentoTileInk provides fg) {
            Column(
                Modifier.padding(pad.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) { content() }
        }
    }
}

/* ------------------------------------------------------------------ layouts */

class BentoGridScope {
    internal val cells = mutableListOf<@Composable () -> Unit>()
    fun cell(content: @Composable () -> Unit) { cells.add(content) }
}

@Composable
fun BentoStack(
    modifier: Modifier = Modifier,
    gap: Dp = 13.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(gap)) { content() }
}

@Composable
fun BentoGrid(
    modifier: Modifier = Modifier,
    columns: Int = 2,
    gap: Dp = 12.dp,
    content: @Composable BentoGridScope.() -> Unit,
) {
    val scope = BentoGridScope()
    scope.content()
    Column(modifier, verticalArrangement = Arrangement.spacedBy(gap)) {
        scope.cells.chunked(columns).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                row.forEach { cell -> Box(Modifier.weight(1f)) { cell() } }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
fun BentoScrollRow(
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit,
) {
    Row(
        modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) { content() }
}

@Composable
fun BentoPage(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .imePadding()
            .navigationBarsPadding()
            .padding(horizontal = 22.dp)
            .padding(bottom = 116.dp),
        verticalArrangement = Arrangement.spacedBy(13.dp),
    ) { content() }
}

/* ------------------------------------------------------------------- type */

@Composable
fun BentoLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text.uppercase(),
        modifier,
        fontFamily = Dossier.fonts.jetbrainsMono,
        fontWeight = FontWeight.SemiBold,
        fontSize = 10.sp,
        letterSpacing = 2.sp,
        color = bentoInk().copy(alpha = 0.68f),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
fun BentoMono(text: String, modifier: Modifier = Modifier, color: Color = bentoInk()) {
    Text(
        text.uppercase(),
        modifier,
        fontFamily = Dossier.fonts.jetbrainsMono,
        fontWeight = FontWeight.SemiBold,
        fontSize = 10.sp,
        letterSpacing = 1.8.sp,
        color = color,
        maxLines = 1,
    )
}

@Composable
fun BentoEyebrow(text: String, modifier: Modifier = Modifier) {
    Text(
        text.uppercase(),
        modifier,
        fontFamily = Dossier.fonts.jetbrainsMono,
        fontWeight = FontWeight.SemiBold,
        fontSize = 10.sp,
        letterSpacing = 2.4.sp,
        color = Dossier.bento.inkDim,
    )
}

@Composable
fun BentoHint(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier,
        fontFamily = Dossier.fonts.inter,
        fontSize = 13.sp,
        lineHeight = 20.sp,
        color = bentoInk().copy(alpha = 0.78f),
    )
}

@Composable
fun BentoTitle(
    text: String,
    modifier: Modifier = Modifier,
    fontSize: TextUnit = 38.sp,
) {
    Text(
        text,
        modifier,
        fontFamily = Dossier.fonts.spaceGrotesk,
        fontWeight = FontWeight.Bold,
        fontSize = fontSize,
        letterSpacing = (-1.5).sp,
        lineHeight = (fontSize.value * 1.04f).sp,
        color = bentoInk(),
    )
}

@Composable
fun BentoValue(
    text: String,
    modifier: Modifier = Modifier,
    fontSize: TextUnit = 42.sp,
    unit: String? = null,
) {
    Row(modifier, verticalAlignment = Alignment.Bottom) {
        Text(
            text,
            fontFamily = Dossier.fonts.spaceGrotesk,
            fontWeight = FontWeight.Bold,
            fontSize = fontSize,
            letterSpacing = (-1.7).sp,
            lineHeight = (fontSize.value * 1.02f).sp,
            color = bentoInk(),
        )
        if (unit != null) {
            Text(
                unit,
                fontFamily = Dossier.fonts.spaceGrotesk,
                fontWeight = FontWeight.Bold,
                fontSize = (fontSize.value * 0.42f).sp,
                letterSpacing = (-0.4).sp,
                color = bentoInk(),
            )
        }
    }
}

@Composable
fun BentoTitleRow(
    title: String,
    modifier: Modifier = Modifier,
    fontSize: TextUnit = 38.sp,
    back: (() -> Unit)? = null,
    right: @Composable () -> Unit = {},
) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        if (back != null) {
            BentoCircleButton("chevronLeft", onClick = back, size = 42.dp, variant = BentoCircleVariant.DEFAULT)
            Spacer(Modifier.width(12.dp))
        }
        Box(Modifier.weight(1f)) { BentoTitle(title, fontSize = fontSize) }
        right()
    }
}

@Composable
fun BentoCrumb(text: String, onBack: (() -> Unit)? = null, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        if (onBack != null) {
            BentoCircleButton("chevronLeft", onClick = onBack, size = 42.dp, variant = BentoCircleVariant.DEFAULT)
            Spacer(Modifier.width(12.dp))
        }
        BentoMono(text, color = Dossier.bento.inkDim)
    }
}

/* --------------------------------------------------------------- controls */

@Composable
fun BentoChip(
    text: String,
    modifier: Modifier = Modifier,
    active: Boolean = false,
    outline: Boolean = false,
    dot: Boolean = false,
    sm: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    val b = Dossier.bento
    val shape = RoundedCornerShape(999.dp)
    Row(
        modifier
            .clip(shape)
            .background(
                when {
                    active -> b.accent
                    outline -> Color.Transparent
                    else -> b.surface
                }
            )
            .border(
                1.dp,
                when {
                    outline -> b.accent
                    active -> Color.Transparent
                    else -> b.hairline
                },
                shape,
            )
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = if (sm) 11.dp else 15.dp, vertical = if (sm) 6.dp else 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        if (dot) {
            Box(Modifier.size(7.dp).clip(CircleShape).background(if (active) b.onAccent else b.accent))
        }
        Text(
            text,
            fontFamily = Dossier.fonts.inter,
            fontWeight = if (active) FontWeight.Bold else FontWeight.SemiBold,
            fontSize = if (sm) 11.sp else 12.sp,
            color = when {
                active -> b.onAccent
                outline -> b.accent
                else -> b.inkSoft
            },
            maxLines = 1,
        )
    }
}

@Composable
fun BentoPillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    variant: BentoButtonVariant = BentoButtonVariant.ACTION,
    leadingIcon: String? = null,
    enabled: Boolean = true,
) {
    val b = Dossier.bento
    val bg = when (variant) {
        BentoButtonVariant.ACTION -> b.accent
        BentoButtonVariant.VIOLET -> b.violet
        BentoButtonVariant.GHOST -> b.surface
        BentoButtonVariant.QUIET -> b.ghost
        BentoButtonVariant.ROSE -> b.rose
    }
    val fg = when (variant) {
        BentoButtonVariant.ACTION -> b.onAccent
        BentoButtonVariant.VIOLET -> b.onViolet
        BentoButtonVariant.GHOST -> b.ink
        BentoButtonVariant.QUIET -> b.inkSoft
        BentoButtonVariant.ROSE -> b.onRose
    }
    Row(
        modifier
            .height(52.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(bg)
            .border(
                if (variant == BentoButtonVariant.GHOST) 1.dp else 0.dp,
                if (variant == BentoButtonVariant.GHOST) b.hairline else Color.Transparent,
                RoundedCornerShape(999.dp),
            )
            .alpha(if (enabled) 1f else 0.45f)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 22.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (leadingIcon != null) {
            BentoGlyph(leadingIcon, size = 17.dp, tint = fg)
            Spacer(Modifier.width(9.dp))
        }
        Text(
            text,
            fontFamily = Dossier.fonts.inter,
            fontWeight = FontWeight.Bold,
            fontSize = 14.sp,
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun BentoCircleButton(
    icon: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 54.dp,
    variant: BentoCircleVariant = BentoCircleVariant.DEFAULT,
) {
    val b = Dossier.bento
    val bg = when (variant) {
        BentoCircleVariant.DEFAULT -> b.surface
        BentoCircleVariant.ACCENT -> b.accent
        BentoCircleVariant.VIOLET -> b.violetSoft
        BentoCircleVariant.PLAIN -> b.ghost
    }
    val fg = when (variant) {
        BentoCircleVariant.ACCENT -> b.onAccent
        BentoCircleVariant.VIOLET -> b.accent
        else -> b.ink
    }
    Box(
        modifier
            .size(size)
            .clip(CircleShape)
            .background(bg)
            .border(
                if (variant == BentoCircleVariant.DEFAULT) 1.dp else 0.dp,
                b.hairline,
                CircleShape,
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        BentoGlyph(icon, size = size * 0.37f, tint = fg)
    }
}

@Composable
fun BentoToggle(checked: Boolean, onCheckedChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    val b = Dossier.bento
    Box(
        modifier
            .size(62.dp, 34.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(if (checked) b.accent else b.surface2)
            .border(1.dp, if (checked) Color.Transparent else b.hairline, RoundedCornerShape(999.dp))
            .clickable { onCheckedChange(!checked) }
            .padding(4.dp),
    ) {
        Box(
            Modifier
                .size(24.dp)
                .offset(x = if (checked) 27.dp else 0.dp)
                .clip(CircleShape)
                .background(if (checked) b.onAccent else b.inkDim),
        )
    }
}

data class BentoSegmentItem(val id: String, val label: String)

@Composable
fun BentoSegment(
    items: List<BentoSegmentItem>,
    selected: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val b = Dossier.bento
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(999.dp))
            .background(b.surface)
            .border(1.dp, b.hairline, RoundedCornerShape(999.dp))
            .padding(5.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        items.forEach { item ->
            val active = item.id == selected
            Box(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(999.dp))
                    .background(if (active) b.accent else Color.Transparent)
                    .clickable { onSelect(item.id) }
                    .padding(vertical = 10.dp, horizontal = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    item.label,
                    fontFamily = Dossier.fonts.inter,
                    fontWeight = if (active) FontWeight.Bold else FontWeight.SemiBold,
                    fontSize = 12.sp,
                    color = if (active) b.onAccent else b.inkDim,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
fun BentoInput(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    password: Boolean = false,
    singleLine: Boolean = true,
    minLines: Int = 1,
) {
    val b = Dossier.bento
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.fillMaxWidth(),
        label = { BentoLabel(label) },
        placeholder = {
            Text(placeholder, fontFamily = Dossier.fonts.inter, fontSize = 13.sp, color = b.inkDim)
        },
        singleLine = singleLine,
        minLines = minLines,
        textStyle = TextStyle(fontFamily = Dossier.fonts.inter, fontSize = 14.sp, color = b.ink),
        visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
        shape = RoundedCornerShape(20.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = b.accent,
            unfocusedBorderColor = b.hairline,
            cursorColor = b.ink,
            focusedLabelColor = b.inkSoft,
            unfocusedLabelColor = b.inkDim,
            focusedTextColor = b.ink,
            unfocusedTextColor = b.ink,
            focusedContainerColor = b.surface,
            unfocusedContainerColor = b.surface,
        ),
    )
}

@Composable
fun BentoTextArea(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String = "",
) {
    BentoInput(
        value,
        onValueChange,
        label,
        modifier,
        placeholder,
        singleLine = false,
        minLines = 5,
    )
}

@Composable
fun BentoSwatch(
    color: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    round: Boolean = false,
) {
    val b = Dossier.bento
    val shape = if (round) CircleShape else RoundedCornerShape(20.dp)
    Box(
        modifier
            .aspectRatio(1f)
            .clip(shape)
            .background(color)
            .border(
                if (selected) 2.dp else 1.dp,
                if (selected) b.accent else b.hairline,
                shape,
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) BentoGlyph("check", size = 17.dp, tint = b.onAccent)
    }
}

@Composable
fun BentoBar(percent: Float, modifier: Modifier = Modifier, color: Color = Dossier.bento.accent) {
    val b = Dossier.bento
    Box(
        modifier
            .fillMaxWidth()
            .height(12.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(b.ghost),
    ) {
        Box(
            Modifier
                .fillMaxWidth((percent / 100f).coerceIn(0f, 1f))
                .height(12.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(color),
        )
    }
}

@Composable
fun BentoListRow(
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit,
) {
    val b = Dossier.bento
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(b.surface)
            .border(1.dp, b.hairline, RoundedCornerShape(24.dp))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(15.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(13.dp),
    ) { content() }
}

@Composable
fun BentoTag(text: String, modifier: Modifier = Modifier, tone: BentoTone = BentoTone.SURFACE) {
    val (bg, fg) = tileColors(tone)
    Box(
        modifier
            .clip(RoundedCornerShape(999.dp))
            .background(bg)
            .padding(horizontal = 11.dp, vertical = 6.dp),
    ) {
        Text(
            text.uppercase(),
            fontFamily = Dossier.fonts.jetbrainsMono,
            fontWeight = FontWeight.SemiBold,
            fontSize = 10.sp,
            letterSpacing = 0.8.sp,
            color = fg,
        )
    }
}

@Composable
fun BentoCheckRow(checked: Boolean, text: String, onToggle: () -> Unit, modifier: Modifier = Modifier) {
    val b = Dossier.bento
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onToggle)
            .padding(vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(13.dp),
    ) {
        Box(
            Modifier
                .size(26.dp)
                .clip(CircleShape)
                .background(if (checked) b.mint else Color.Transparent)
                .border(2.dp, b.mint, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (checked) BentoGlyph("check", size = 14.dp, tint = b.onAccent)
        }
        Text(
            text,
            fontFamily = Dossier.fonts.inter,
            fontSize = 14.sp,
            color = b.ink.copy(alpha = if (checked) 0.6f else 1f),
            textDecoration = if (checked) TextDecoration.LineThrough else null,
        )
    }
}

/* ------------------------------------------------------------- brand / nav */

@Composable
fun BentoBrandHeader(subtitle: String, onMenu: () -> Unit, modifier: Modifier = Modifier) {
    val b = Dossier.bento
    Row(
        modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 22.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BentoCircleButton("menu", onMenu, size = 54.dp)
        Spacer(Modifier.width(13.dp))
        BentoFlowerMark(size = 48.dp, color = b.accent, glyphIcon = "bolt", glyphColor = b.onAccent)
        Spacer(Modifier.width(13.dp))
        Column(Modifier.weight(1f)) {
            Text(
                "Yildirim",
                fontFamily = Dossier.fonts.spaceGrotesk,
                fontWeight = FontWeight.Bold,
                fontSize = 23.sp,
                letterSpacing = (-0.8).sp,
                color = b.ink,
            )
            Text(
                subtitle.uppercase(),
                fontFamily = Dossier.fonts.jetbrainsMono,
                fontWeight = FontWeight.SemiBold,
                fontSize = 9.sp,
                letterSpacing = 2.sp,
                color = b.inkDim,
                maxLines = 1,
            )
        }
    }
}

@Composable
fun BentoBottomNav(
    currentRoute: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val b = Dossier.bento
    val gate by FeatureGate.state.collectAsState()
    val tabs = BENTO_TABS.filter { gateAllows(it.id, gate) }
    val active = tabs.firstOrNull { it.id == bentoRouteFor(currentRoute) }?.id
    Box(
        modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 14.dp, vertical = 14.dp),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(999.dp))
                .background(b.surface.copy(alpha = 0.94f))
                .border(1.dp, b.hairline, RoundedCornerShape(999.dp))
                .padding(horizontal = 12.dp, vertical = 9.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            tabs.forEach { tab ->
                val isActive = tab.id == active
                Row(
                    Modifier
                        .weight(1f)
                        .height(48.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(if (isActive) b.accent else Color.Transparent)
                        .clickable { onSelect(tab.id) }
                        .padding(horizontal = 13.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    BentoGlyph(tab.icon, size = 19.dp, tint = if (isActive) b.onAccent else b.inkDim)
                    if (isActive) {
                        Spacer(Modifier.width(8.dp))
                        Text(
                            tab.title,
                            fontFamily = Dossier.fonts.inter,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            color = b.onAccent,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

/* ------------------------------------------------------------ drawer/sheet */

@Composable
fun BentoDrawer(
    open: Boolean,
    currentRoute: String,
    onNavigate: (String) -> Unit,
    onDismiss: () -> Unit,
    uiStyle: UiStyle,
    onUiStyle: (UiStyle) -> Unit,
    themeMode: ThemeMode,
    onTheme: (ThemeMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    val b = Dossier.bento
    val gate by FeatureGate.state.collectAsState()
    val inbox by InboxStore.items.collectAsState()
    val unread = inbox.count { !it.read }
    Box(modifier.fillMaxSize()) {
        AnimatedVisibility(
            visible = open,
            enter = slideInHorizontally { -it },
            exit = slideOutHorizontally { -it },
        ) {
            Box(Modifier.fillMaxSize().background(Color(0xAD040308)).clickable(onClick = onDismiss))
        }
        AnimatedVisibility(
            visible = open,
            enter = slideInHorizontally { -it },
            exit = slideOutHorizontally { -it },
            modifier = Modifier.align(Alignment.CenterStart),
        ) {
            Column(
                Modifier
                    .fillMaxWidth(0.86f)
                    .fillMaxHeight()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .background(b.page2)
                    .border(1.dp, b.hairline)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp, vertical = 20.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BentoFlowerMark(size = 44.dp, color = b.accent, glyphIcon = "bolt", glyphColor = b.onAccent)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        BentoTitle("Yildirim", fontSize = 23.sp)
                        BentoMono("Bento UI", color = b.inkDim)
                    }
                    BentoCircleButton("close", onDismiss, size = 42.dp, variant = BentoCircleVariant.DEFAULT)
                }
                BENTO_GROUPS.forEach { group ->
                    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        BentoEyebrow(group)
                        BENTO_ROUTES.filter { it.group == group && gateAllows(it.id, gate) }.forEach { route ->
                            val isActive = bentoRouteFor(currentRoute) == route.id
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(if (isActive) b.violet else b.ghost)
                                    .clickable { onNavigate(route.id); onDismiss() }
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                BentoGlyph(route.icon, size = 17.dp, tint = if (isActive) b.onViolet else b.inkSoft)
                                Text(
                                    route.title,
                                    Modifier.weight(1f),
                                    fontFamily = Dossier.fonts.inter,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 14.sp,
                                    color = if (isActive) b.onViolet else b.inkSoft,
                                )
                                if (route.id == "capabilities") BentoMono("API", color = b.inkDim)
                                if (route.id == "inbox" && unread > 0) {
                                    BentoMono("$unread NEW", color = b.accent)
                                }
                            }
                        }
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    BentoEyebrow("Interface style")
                    Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                        BentoChip("Classic", active = uiStyle == UiStyle.CLASSIC, onClick = { onUiStyle(UiStyle.CLASSIC) })
                        BentoChip("Bento", active = uiStyle == UiStyle.BENTO, onClick = { onUiStyle(UiStyle.BENTO) })
                    }
                    BentoHint("Each style keeps its own theme. Bento is the phone document.")
                    BentoEyebrow("Bento theme")
                    BentoThemeSwatches(themeMode, onTheme)
                }
                BentoHint("Served by the phone. Nothing leaves this device except what the API already sends.")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BentoSheet(
    title: String,
    eyebrow: String?,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val b = Dossier.bento
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = b.page,
        contentColor = b.ink,
        scrimColor = Color(0xB8040308),
        tonalElevation = 0.dp,
        shape = RoundedCornerShape(topStart = 34.dp, topEnd = 34.dp),
        dragHandle = {
            Box(
                Modifier
                    .width(46.dp)
                    .height(5.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(b.hairlineStrong),
            )
        },
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    if (eyebrow != null) BentoEyebrow(eyebrow)
                    BentoTitle(title, fontSize = 32.sp)
                }
                BentoCircleButton("close", onDismiss, size = 42.dp)
            }
            content()
        }
    }
}

/**
 * A full-height Bento workspace sheet. Shared capability surfaces keep their own
 * scrolling; wrapping them in the native sheet's vertical scroller would nest
 * two same-direction scrollers, so this variant gives them a plain Bento-styled
 * column and lets each own its list.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BentoWorkspaceSheet(
    title: String,
    eyebrow: String?,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val b = Dossier.bento
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = b.page,
        contentColor = b.ink,
        scrimColor = Color(0xB8040308),
        tonalElevation = 0.dp,
        shape = RoundedCornerShape(topStart = 34.dp, topEnd = 34.dp),
        dragHandle = {
            Box(
                Modifier
                    .width(46.dp)
                    .height(5.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(b.hairlineStrong),
            )
        },
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                // A ModalBottomSheet measures its content with an unbounded
                // height. Shared screens are LazyColumns/vertical scrollers and
                // throw when measured inside infinity; give the shared panel a
                // finite sheet-height box instead of a second scroll container.
                .heightIn(max = 640.dp)
                .navigationBarsPadding()
                .padding(horizontal = 18.dp)
                .padding(bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val columnScope = this
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    if (eyebrow != null) BentoEyebrow(eyebrow)
                    BentoTitle(title, fontSize = 26.sp)
                }
                BentoCircleButton("close", onDismiss, size = 42.dp)
            }
            Box(Modifier.weight(1f)) { columnScope.content() }
        }
    }
}

/* ------------------------------------------------------------ theme cards */

private data class BentoThemeCardSpec(
    val mode: ThemeMode,
    val label: String,
    val background: Color,
    val ink: Color,
    val pill: Color,
    val lines: Color,
)

private val BENTO_THEME_CARDS = listOf(
    BentoThemeCardSpec(ThemeMode.NIGHT, "Night", Color(0xFF16131F), Color(0xFFF5F2FF), Color(0xFFC9FF36), Color(0xFF6C6678)),
    BentoThemeCardSpec(ThemeMode.DAY, "Day", Color(0xFFF4F3EC), Color(0xFF14121C), Color(0xFFA28FFF), Color(0xFFB8B5AB)),
    BentoThemeCardSpec(ThemeMode.DAWN, "Dawn", Color(0xFFFFD9C2), Color(0xFF2A1414), Color(0xFFFF6F8B), Color(0xFFD8A48D)),
    BentoThemeCardSpec(ThemeMode.NAVY, "Navy", Color(0xFF152B4A), Color(0xFFEAF4FF), Color(0xFFA8D6FF), Color(0xFF40587B)),
    BentoThemeCardSpec(ThemeMode.CUSTOM, "Custom", Color(0xFFF2F8F2), Color(0xFF14121C), Color(0xFFA28FFF), Color(0xFFB9C6B9)),
)

@Composable
fun BentoThemeCard(
    specIndex: Int,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spec = BENTO_THEME_CARDS[specIndex]
    val b = Dossier.bento
    Box(
        modifier
            .height(158.dp)
            .clip(RoundedCornerShape(26.dp))
            .background(spec.background)
            .border(
                if (active) 2.dp else 1.dp,
                if (active) b.accent else b.hairline,
                RoundedCornerShape(26.dp),
            )
            .clickable(onClick = onClick)
            .padding(17.dp),
    ) {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
            Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Box(Modifier.width(54.dp).height(7.dp).clip(RoundedCornerShape(999.dp)).background(spec.lines))
                Box(Modifier.width(36.dp).height(7.dp).clip(RoundedCornerShape(999.dp)).background(spec.lines))
            }
            Box(
                Modifier
                    .fillMaxWidth(0.78f)
                    .height(26.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(spec.pill),
            )
            Text(
                spec.label,
                fontFamily = Dossier.fonts.spaceGrotesk,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp,
                color = spec.ink,
            )
        }
        if (active) {
            Box(
                Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(b.accent)
                    .align(Alignment.TopEnd),
                contentAlignment = Alignment.Center,
            ) {
                BentoGlyph("check", size = 16.dp, tint = b.onAccent)
            }
        }
    }
}

@Composable
fun BentoThemeSwatches(active: ThemeMode, onTheme: (ThemeMode) -> Unit, modifier: Modifier = Modifier) {
    val b = Dossier.bento
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        BENTO_THEME_CARDS.forEach { spec ->
            val selected = active == spec.mode
            Box(
                Modifier
                    .weight(1f)
                    .aspectRatio(1f)
                    .clip(CircleShape)
                    .background(spec.pill)
                    .border(
                        if (selected) 2.dp else 1.dp,
                        if (selected) b.accent else b.hairline,
                        CircleShape,
                    )
                    .clickable { onTheme(spec.mode) },
                contentAlignment = Alignment.Center,
            ) {
                if (selected) BentoGlyph("check", size = 14.dp, tint = b.onAccent)
            }
        }
    }
}

@Composable
fun BentoUiStyleCard(
    label: String,
    hint: String,
    selected: Boolean,
    onClick: () -> Unit,
    bento: Boolean,
    modifier: Modifier = Modifier,
) {
    val b = Dossier.bento
    BentoTileCard(
        modifier,
        tone = if (bento) BentoTone.VIOLET else BentoTone.SURFACE,
        selected = selected,
        art = if (bento) "ab" else "c",
        pad = BentoPad.LARGE,
        onClick = onClick,
    ) {
        BentoFlowerMark(
            size = 44.dp,
            color = if (bento) b.accent else b.inkSoft,
            glyphIcon = if (bento) "grid" else "layers",
            glyphColor = if (bento) b.onAccent else b.page,
        )
        BentoValue(label, fontSize = 22.sp)
        BentoHint(hint)
    }
}

/* ------------------------------------------------------------ empty state */

@Composable
fun BentoEmptyState(title: String, text: String, modifier: Modifier = Modifier, action: @Composable () -> Unit = {}) {
    val b = Dossier.bento
    Column(
        modifier.fillMaxWidth().padding(vertical = 34.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(Modifier.size(168.dp), contentAlignment = Alignment.Center) {
            BentoFlowerMark(size = 130.dp, color = b.violet, glyphIcon = "bell", glyphColor = b.accent)
            BentoFlowerMark(
                Modifier.align(Alignment.TopEnd).size(44.dp),
                size = 44.dp,
                color = b.accent,
                glyphColor = b.onAccent,
            )
            BentoFlowerMark(
                Modifier.align(Alignment.BottomStart).size(30.dp),
                size = 30.dp,
                color = b.rose,
                glyphColor = b.onRose,
            )
        }
        BentoTitle(title, fontSize = 22.sp)
        BentoHint(text)
        action()
    }
}
