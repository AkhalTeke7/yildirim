package com.pricealert.dossier.ui.bento

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pricealert.dossier.R
import com.pricealert.dossier.data.admin.FeatureGate
import com.pricealert.dossier.data.admin.InboxStore
import com.pricealert.dossier.ui.i18n.Text
import com.pricealert.dossier.ui.theme.Dossier
import com.pricealert.dossier.ui.theme.ThemeMode

/**
 * The mobile-first Bento document, transcribed from `styles/bento.css` and
 * `js/bento/kit.js`.
 *
 * This is deliberately a separate package from the shared "recolour" helpers in
 * `ui.components`: the phone draws its own brand header, tile grid, flower
 * mark, pill controls, bottom navigation, drawer and sheets. Bento routes are
 * native controls against the hoisted ViewModels — never a Classic screen in a
 * coloured box, an "Expand" escape hatch or a redirect to the other style.
 * The live chart and the journal's complete, theme-aware editor form are shared
 * components; the enclosing routes and sheets remain Bento.
 */

/* ------------------------------------------------------------------ routes */

data class BentoRoute(
    val id: String,
    val title: String,
    val sub: String,
    val group: String,
    val icon: String,
    /**
     * Whether the destination appears in the drawer. The chart-scoped pages
     * (indicators, chart style) live on the chart itself — the indicators chip
     * and the "sliders" appearance button — so the menu does not repeat them.
     */
    val menu: Boolean = true,
)

val BENTO_ROUTES = listOf(
    BentoRoute("markets", "Markets", "Markets", "Trade", "markets"),
    BentoRoute("alerts", "Alerts", "Create & Track Alerts", "Trade", "bell"),
    BentoRoute("journal", "Journal", "Trading Journal", "Journal", "journal"),
    BentoRoute("analysis", "Analyze", "Trading Journal", "Journal", "analyze"),
    BentoRoute("checklist", "Checklist", "Pre-trade Checklist", "Journal", "checklist"),
    BentoRoute("sessions", "Sessions", "Market Sessions", "Tools", "clock"),
    BentoRoute("news", "News", "Weekly Economic Pulse", "Tools", "news"),
    BentoRoute("indicators", "Indicators", "Live market chart", "Tools", "code", menu = false),
    BentoRoute("chart-style", "Chart style", "Live market chart", "Tools", "palette", menu = false),
    BentoRoute("ai", "AI console", "AI Console · Dossier Mode", "Tools", "ai"),
    BentoRoute("settings", "Settings", "Settings & API Keys", "System", "settings"),
    BentoRoute("inbox", "Inbox", "Announcements", "System", "inbox"),
    BentoRoute("feedback", "Feedback", "Send Feedback", "System", "send"),
    BentoRoute("server", "Desktop mode", "Settings & API Keys", "System", "desktop"),
    BentoRoute("capabilities", "Every endpoint", "Settings & API Keys", "System", "db"),
)

val BENTO_GROUPS = listOf("Trade", "Journal", "Tools", "System")
val BENTO_TABS = listOf(
    BentoRoute("markets", "Markets", "Markets", "", "markets"),
    BentoRoute("alerts", "Alerts", "", "", "bell"),
    BentoRoute("journal", "Journal", "", "", "journal"),
    BentoRoute("ai", "AI", "", "", "ai"),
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

enum class BentoTone {
    SURFACE, INK, FLAT, LIME, VIOLET, PLUM, TEAL, NAVY, ROSE, RUST, SLATE, OLIVE, DASHED,
}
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
        BentoTone.RUST -> b.rust to b.onRust
        BentoTone.SLATE -> b.slate to b.onSlate
        BentoTone.OLIVE -> b.olive to b.onOlive
    }
}

/**
 * The pale hue a checklist card prints its group title in — the voice's own
 * `--ck-*` token, solved for 4.5:1 against both ends of the card.
 */
@Composable
fun bentoToneTitle(tone: BentoTone): Color {
    val b = Dossier.bento
    return when (tone) {
        BentoTone.TEAL -> b.ckMint
        BentoTone.NAVY -> b.ckSky
        BentoTone.PLUM -> b.ckBlush
        BentoTone.RUST -> b.ckPeach
        BentoTone.SLATE -> b.ckLilac
        BentoTone.OLIVE -> b.ckLime
        else -> bentoToneInk(tone)
    }
}

/** The ink a tone's card paints its text in — for a caller drawing art behind it. */
@Composable
fun bentoToneInk(tone: BentoTone): Color = tileColors(tone).second

@Composable
fun bentoToneSurface(tone: BentoTone): Color = tileColors(tone).first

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
    /** The backing silhouette; sections differ, the kit's wave is the default. */
    shape: BentoBadgeShape = BentoBadgeShape.WAVE,
    lobes: Int = 9,
) {
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.matchParentSize()) { drawBentoBadgeShape(shape, color, lobes) }
        if (glyph != null) {
            Text(
                glyph,
                fontFamily = Dossier.fonts.spaceGrotesk,
                fontWeight = FontWeight.Bold,
                // Three letters ("SPX", "NZ$") are the widest mark the kit
                // prints, so they step down to stay inside the petals.
                fontSize = (size.value * if (glyph.length > 2) 0.3f else 0.38f).sp,
                color = glyphColor,
                textAlign = TextAlign.Center,
                maxLines = 1,
            )
        } else if (glyphIcon != null) {
            BentoGlyph(glyphIcon, size = size * 0.46f, tint = glyphColor, decorated = false)
        }
    }
}

/* --------------------------------------------------------------- app icon */

/**
 * The app icon, drawn from the approved app-icon sheet (screen 11, variant A).
 *
 * The sheet keeps the original's heavy rounded bolt and its offset shadow — so
 * the app still reads as Yildirim — and dresses it as a Bento badge: the kit's
 * scalloped flower in two lime tones, with a soft lower edge. It is one 512-unit
 * vector, so the same four layers draw the 20 pt favicon and the 128 pt tile.
 * `js/bento/app-icon.js` holds the identical numbers for the browser.
 */
private const val BENTO_APP_ICON_SCALLOP =
    "M50 3c6 0 9 6 14 8s12-1 16 4 1 11 3 16 8 8 8 14-6 9-8 14 1 12-4 16-11 1-16 3" +
        "-8 8-14 8-9-6-14-8-12 1-16-4-1-11-3-16-8-8-8-14 6-9 8-14-1-12 4-16 11-1 16-3" +
        " 8-8 14-8z"
private const val BENTO_APP_ICON_BOLT = "M292 102 150 275H236L206 408 366 218H282z"
private val BentoAppIconLime = Color(0xFFC8F43C)
private val BentoAppIconLimeDeep = Color(0xFF7F9C14)
private val BentoAppIconInk = Color(0xFF17210A)

@Composable
fun BentoAppIcon(
    size: Dp = 48.dp,
    modifier: Modifier = Modifier,
    // Only when the mark stands alone: beside the word it is decorative.
    label: String? = null,
) {
    val scallop = remember { PathParser().parsePathString(BENTO_APP_ICON_SCALLOP).toPath() }
    val bolt = remember { PathParser().parsePathString(BENTO_APP_ICON_BOLT).toPath() }
    val spoken = label?.let { text -> Modifier.semantics { contentDescription = text } } ?: Modifier
    Canvas(modifier.size(size).then(spoken)) {
        val unit = this.size.minDimension / 512f
        // The scallop is printed twice: its darker self six units lower makes the
        // soft lower edge, the lime copy sits three units up. Then the bolt — the
        // shadow at 26 %, the main one up and to the left of it.
        fun layer(path: Path, dx: Float, dy: Float, scaleBy: Float, color: Color, alpha: Float = 1f, stroke: Float = 0f) {
            withTransform({
                translate(dx * unit, dy * unit)
                scale(scaleBy * unit, scaleBy * unit, pivot = Offset.Zero)
            }) {
                if (stroke > 0f) {
                    drawPath(
                        path,
                        color,
                        alpha = alpha,
                        style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round),
                    )
                }
                drawPath(path, color, alpha = alpha)
            }
        }
        layer(scallop, 0f, 6f, 5.12f, BentoAppIconLimeDeep)
        layer(scallop, 0f, -3f, 5.12f, BentoAppIconLime)
        layer(bolt, 8f, -2f, 1f, BentoAppIconInk, alpha = 0.26f, stroke = 24f)
        layer(bolt, -8f, -20f, 1f, BentoAppIconInk, stroke = 24f)
    }
}

/* -------------------------------------------------------------------- tile */

@Composable
fun BentoTileCard(
    modifier: Modifier = Modifier,
    tone: BentoTone = BentoTone.SURFACE,
    wide: Boolean = false,
    tall: Boolean = false,
    hero: Boolean = false,
    selected: Boolean = false,
    art: String = "",
    /** A quiet top-to-bottom voice, as the design paints its group cards. */
    gradient: Boolean = false,
    /** Decorative drawing behind the content — the checklist's group ornaments. */
    ornament: (DrawScope.() -> Unit)? = null,
    /** The design's big document cards are 34dp where the kit's grid tiles are 28dp. */
    radius: Dp = 28.dp,
    pad: BentoPad = BentoPad.NORMAL,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val b = Dossier.bento
    val (bg, fg) = tileColors(tone)
    val shape = RoundedCornerShape(radius)
    val minHeight: Dp = when {
        hero -> 218.dp
        tall -> 150.dp
        else -> 0.dp
    }
    val colored = tone != BentoTone.SURFACE && tone != BentoTone.INK && tone != BentoTone.DASHED
    val borderWidth = when {
        selected -> 2.dp
        tone == BentoTone.DASHED -> 0.dp
        colored -> 0.dp
        else -> 1.dp
    }
    val borderColor = when {
        selected -> b.accent
        colored -> Color.Transparent
        else -> b.hairline
    }
    Box(
        modifier
            .then(if (wide) Modifier.fillMaxWidth() else Modifier)
            .defaultMinSize(minHeight = minHeight)
            .clip(shape)
            .background(
                when {
                    gradient -> Brush.verticalGradient(listOf(lerp(bg, Color.White, 0.05f), bg))
                    tone == BentoTone.DASHED -> SolidColor(b.surface.copy(alpha = 0.35f))
                    else -> SolidColor(bg)
                }
            )
            .then(
                if (borderWidth > 0.dp) Modifier.border(borderWidth, borderColor, shape) else Modifier,
            )
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
    ) {
        if (tone == BentoTone.DASHED && !selected) {
            Canvas(Modifier.matchParentSize()) {
                val stroke = 1.5.dp.toPx()
                val cr = 28.dp.toPx()
                drawRoundRect(
                    color = b.hairlineStrong,
                    topLeft = Offset(stroke / 2f, stroke / 2f),
                    size = Size(size.width - stroke, size.height - stroke),
                    cornerRadius = CornerRadius(cr, cr),
                    style = Stroke(
                        width = stroke,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 12f), 0f),
                    ),
                )
            }
        }
        if (art.isNotEmpty()) {
            // Deal once per card: recomposition must not move the artwork.
            // The original 3 silhouettes and 24 journal motifs share one pool.
            val motifs = remember(art) { BentoCardPatternField.deal(art.length) }
            if (art == "news") {
                // Diagonally opposite bounded slots cannot overlap, even on a
                // narrow phone. Remember the deal across recompositions.
                val pair = remember(art) {
                    listOf(motifs, BentoCardPatternField.deal(1)).map { marks ->
                        // One silhouette per slot, including classic shapes.
                        listOf(marks.first().copy(x = 0.5f, y = 0.5f, size = 0.8f))
                    }
                }
                val flip = remember { kotlin.random.Random.nextBoolean() }
                Box(Modifier.matchParentSize().padding(8.dp)) {
                    pair.forEachIndexed { index, marks ->
                        val start = (index == 0) == flip
                        Box(
                            Modifier.align(if (start) Alignment.TopStart else Alignment.BottomEnd)
                                .fillMaxWidth(0.42f).fillMaxHeight(0.64f)
                                .clipToBounds(),
                        ) { BentoTileArtwork(marks, fg) }
                    }
                }
            } else {
                BentoTileArtwork(motifs, fg)
            }
        }

        if (ornament != null) {
            Canvas(Modifier.matchParentSize()) { ornament() }
        }
        CompositionLocalProvider(LocalBentoTileInk provides fg, LocalContentColor provides fg) {
            Column(
                Modifier.padding(pad.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) { content() }
        }
    }
}

/** Draw into the caller's bounded artwork slot, never over another slot. */
@Composable
private fun BoxScope.BentoTileArtwork(motifs: List<BentoCardMotif>, fg: Color) {
    val leafDrawable = motifs.first().leafDrawable
    val journalPattern = motifs.first().motifName
    if (leafDrawable != null) {
        // Use a regular Box rather than BoxWithConstraints here. Bento
        // tiles can sit inside IntrinsicSize rows; BoxWithConstraints is
        // a SubcomposeLayout and cannot answer those intrinsic queries.
        Box(Modifier.matchParentSize()) {
            Image(
                painter = painterResource(leafDrawable),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                colorFilter = ColorFilter.tint(fg),
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .fillMaxWidth(0.78f)
                    .fillMaxHeight(0.92f)
                    .alpha(motifs.first().opacity),
            )
        }
    } else if (journalPattern != null) {
        Canvas(Modifier.matchParentSize().alpha(motifs.first().opacity)) {
            drawBentoCardMotif(journalPattern, fg)
        }
    } else {
        // Composite overlapping flowers once so they remain one quiet silhouette.
        Canvas(Modifier.matchParentSize().alpha(motifs.first().opacity)) {
            val dimension = size.minDimension
            motifs.forEach { motif ->
                // A wide, shallow card should not reduce a silhouette to a tiny dot.
                val diameter = (motif.size * size.width).coerceAtMost(150.dp.toPx())
                if (dimension > 0f && diameter > 0f) {
                    withTransform({
                        translate(size.width * motif.x - diameter / 2f, size.height * motif.y - diameter / 2f)
                        scale(diameter / dimension, diameter / dimension, pivot = Offset.Zero)
                    }) {
                        drawBentoBadgeShape(motif.shape, fg)
                    }
                }
            }
        }
    }
}

/** A quiet, non-interactive silhouette on a tile's ground. */
internal data class BentoCardMotif(
    val x: Float,
    val y: Float,
    val size: Float,
    val opacity: Float,
    val shape: BentoBadgeShape,
    val leafDrawable: Int? = null,
    val motifName: String? = null,
)

/**
 * A random starting pattern followed by a rotation through the original
 * circle/flower/cloud silhouettes, the journal's vector line motifs, and its
 * 24 botanical/weather illustrations. Adjacent cards therefore differ, while
 * `remember` keeps a card's arrangement stable during recomposition.
 */
internal object BentoCardPatternField {
    private val random = kotlin.random.Random(System.nanoTime())
    private val classicPatterns = listOf(BentoBadgeShape.CIRCLE, BentoBadgeShape.FLOWER, BentoBadgeShape.CLOUD)
    private val journalPatterns = listOf("rings", "grid", "bars", "fall", "dots", "clock", "arrow", "target", "notes", "plain")
    private val leafMotifs = listOf(
        R.drawable.journal_leaf_motif_01, R.drawable.journal_leaf_motif_02,
        R.drawable.journal_leaf_motif_03, R.drawable.journal_leaf_motif_04,
        R.drawable.journal_leaf_motif_05, R.drawable.journal_leaf_motif_06,
        R.drawable.journal_leaf_motif_07, R.drawable.journal_leaf_motif_08,
        R.drawable.journal_leaf_motif_09, R.drawable.journal_leaf_motif_10,
        R.drawable.journal_leaf_motif_11, R.drawable.journal_leaf_motif_12,
        R.drawable.journal_leaf_motif_13, R.drawable.journal_leaf_motif_14,
        R.drawable.journal_leaf_motif_15, R.drawable.journal_leaf_motif_16,
        R.drawable.journal_leaf_motif_17, R.drawable.journal_leaf_motif_18,
        R.drawable.journal_leaf_motif_19, R.drawable.journal_leaf_motif_20,
        R.drawable.journal_leaf_motif_21, R.drawable.journal_leaf_motif_22,
        R.drawable.journal_leaf_motif_23, R.drawable.journal_leaf_motif_24,
    )
    private val patternCount = classicPatterns.size + journalPatterns.size + leafMotifs.size
    private var nextPattern = random.nextInt(patternCount)

    @Synchronized
    fun deal(count: Int): List<BentoCardMotif> {
        val selectedPattern = nextPattern
        nextPattern = (nextPattern + 1) % patternCount
        if (selectedPattern >= classicPatterns.size + journalPatterns.size) {
            return listOf(
                BentoCardMotif(
                    x = 0.76f,
                    y = 0.5f,
                    size = 0.84f,
                    opacity = 0.16f,
                    shape = BentoBadgeShape.CIRCLE,
                    leafDrawable = leafMotifs[selectedPattern - classicPatterns.size - journalPatterns.size],
                ),
            )
        }
        if (selectedPattern >= classicPatterns.size) {
            return listOf(
                BentoCardMotif(
                    x = 0.76f,
                    y = 0.5f,
                    size = 0.84f,
                    opacity = 0.16f,
                    shape = BentoBadgeShape.CIRCLE,
                    motifName = journalPatterns[selectedPattern - classicPatterns.size],
                ),
            )
        }
        val shape = classicPatterns[selectedPattern]
        val opacity = 0.11f + random.nextFloat() * 0.05f
        val spots = mutableListOf<BentoCardMotif>()
        repeat((count + 1).coerceIn(2, 4)) { index ->
            var x: Float
            var y: Float
            var diameter: Float
            var tries = 0
            do {
                x = if (index == 0) 0.68f + random.nextFloat() * 0.14f else 0.12f + random.nextFloat() * 0.76f
                y = if (index == 0) 0.28f + random.nextFloat() * 0.18f else 0.12f + random.nextFloat() * 0.76f
                diameter = if (index == 0) 0.38f + random.nextFloat() * 0.10f else 0.20f + random.nextFloat() * 0.20f
                tries++
            } while (tries < 20 && spots.any { spot ->
                val dx = spot.x - x
                val dy = spot.y - y
                val minDistance = (spot.size + diameter) * 0.42f
                dx * dx + dy * dy < minDistance * minDistance
            })
            spots.add(BentoCardMotif(x, y, diameter, opacity, shape))
        }
        return spots
    }
}

private fun DrawScope.drawBentoCardMotif(name: String, ink: Color) {
    val w = size.width
    val h = size.height
    val stroke = (size.minDimension * 0.008f).coerceAtLeast(1.dp.toPx())
    val quiet = ink.copy(alpha = 0.85f)
    val faint = ink.copy(alpha = 0.55f)
    val dashed = PathEffect.dashPathEffect(floatArrayOf(stroke * 4f, stroke * 3f))
    fun point(x: Float, y: Float) = Offset(w * x, h * y)

    when (name) {
        "rings" -> listOf(0.22f, 0.36f, 0.50f, 0.64f).forEach { radius ->
            drawCircle(quiet, radius = w * radius, center = point(0.88f, 0.18f), style = Stroke(stroke))
        }
        "grid" -> {
            (1..4).forEach { index ->
                val x = w * index / 5f
                drawLine(faint, Offset(x, 0f), Offset(x, h), stroke)
            }
            (1..3).forEach { index ->
                val y = h * index / 4f
                drawLine(faint, Offset(0f, y), Offset(w, y), stroke)
            }
            drawLine(quiet, point(0.52f, 0.72f), point(0.68f, 0.58f), stroke, pathEffect = dashed)
            drawLine(quiet, point(0.68f, 0.58f), point(0.78f, 0.63f), stroke, pathEffect = dashed)
            drawLine(quiet, point(0.78f, 0.63f), point(0.92f, 0.30f), stroke, pathEffect = dashed)
        }
        "bars" -> listOf(0.22f, 0.34f, 0.48f, 0.62f, 0.76f).forEachIndexed { index, height ->
            val left = w * (0.60f + index * 0.075f)
            val barHeight = h * height
            drawRoundRect(faint, Offset(left, h * 0.94f - barHeight), Size(w * 0.045f, barHeight),
                CornerRadius(stroke * 3f, stroke * 3f))
        }
        "fall" -> {
            val path = Path().apply {
                moveTo(w * 0.52f, h * 0.22f); cubicTo(w * 0.63f, h * 0.35f, w * 0.72f, h * 0.28f, w * 0.82f, h * 0.46f)
                lineTo(w * 0.95f, h * 0.70f)
            }
            drawPath(path, quiet, style = Stroke(stroke * 1.5f))
            drawCircle(quiet, stroke * 3f, point(0.95f, 0.70f))
        }
        "dots" -> repeat(21) { index ->
            val x = 0.20f + (index % 7) * 0.09f
            val y = 0.38f + (index / 7) * 0.12f
            drawCircle(if (index == 10) quiet else faint, if (index == 10) stroke * 3f else stroke * 1.5f, point(x, y))
        }
        "clock" -> {
            val center = point(0.80f, 0.48f)
            drawCircle(quiet, w * 0.17f, center, style = Stroke(stroke * 2f))
            drawLine(quiet, center, point(0.80f, 0.34f), stroke * 2f, cap = StrokeCap.Round)
            drawLine(quiet, center, point(0.90f, 0.56f), stroke * 2f, cap = StrokeCap.Round)
        }
        "arrow" -> {
            drawLine(quiet, point(0.54f, 0.35f), point(0.94f, 0.35f), stroke, pathEffect = dashed)
            drawLine(quiet, point(0.80f, 0.42f), point(0.80f, 0.78f), stroke * 1.5f, cap = StrokeCap.Round)
            drawLine(quiet, point(0.80f, 0.78f), point(0.74f, 0.69f), stroke * 1.5f, cap = StrokeCap.Round)
            drawLine(quiet, point(0.80f, 0.78f), point(0.86f, 0.69f), stroke * 1.5f, cap = StrokeCap.Round)
        }
        "target" -> listOf(0.13f, 0.24f, 0.35f).forEach { radius ->
            drawCircle(quiet, w * radius, point(0.76f, 0.54f), style = Stroke(stroke * 1.6f))
        }
        "notes" -> repeat(3) { index ->
            val top = h * (0.36f + index * 0.15f)
            drawRoundRect(faint, Offset(w * (0.62f + index * 0.04f), top), Size(w * (0.30f - index * 0.07f), stroke * 2.2f),
                CornerRadius(stroke, stroke))
        }
        else -> drawRoundRect(faint, Offset(w * 0.18f, h * 0.82f), Size(w * 0.16f, stroke * 2.5f), CornerRadius(stroke, stroke))
    }
}

/* ------------------------------------------------------------------ layouts */

internal class BentoGridCell(
    val wide: Boolean,
    val content: @Composable () -> Unit,
)

class BentoGridScope {
    internal val cells = mutableListOf<BentoGridCell>()
    fun cell(wide: Boolean = false, content: @Composable () -> Unit) {
        cells.add(BentoGridCell(wide = wide, content = content))
    }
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
    val rows = mutableListOf<List<BentoGridCell>>()
    val pending = mutableListOf<BentoGridCell>()
    scope.cells.forEach { item ->
        if (item.wide) {
            if (pending.isNotEmpty()) {
                rows.add(pending.toList())
                pending.clear()
            }
            rows.add(listOf(item))
        } else {
            pending.add(item)
            if (pending.size == columns) {
                rows.add(pending.toList())
                pending.clear()
            }
        }
    }
    if (pending.isNotEmpty()) rows.add(pending.toList())

    Column(modifier, verticalArrangement = Arrangement.spacedBy(gap)) {
        rows.forEach { row ->
            if (row.size == 1 && row[0].wide) {
                Box(Modifier.fillMaxWidth(), propagateMinConstraints = true) { row[0].content() }
            } else {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                    row.forEach { item -> Box(Modifier.weight(1f), propagateMinConstraints = true) { item.content() } }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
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
            .padding(horizontal = 18.dp)
            .padding(bottom = 24.dp),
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
        // The kit was drawn on a 1440px board where a 10px mono label reads; a
        // phone in daylight is not that board. One step up, tracking eased.
        fontSize = 11.sp,
        letterSpacing = 1.7.sp,
        color = bentoInk().copy(alpha = 0.72f),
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
        fontSize = 11.sp,
        letterSpacing = 1.6.sp,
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
        fontSize = 11.sp,
        letterSpacing = 2.2.sp,
        color = Dossier.bento.inkDim,
    )
}

@Composable
fun BentoHint(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier,
        fontFamily = Dossier.fonts.inter,
        fontSize = 14.sp,
        lineHeight = 21.sp,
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

/** A filter section's badge identifies its meaning even when every choice says “All”. */
@Composable
fun BentoFilterLabel(text: String, icon: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        BentoGlyph(icon, size = 18.dp)
        BentoLabel(text)
    }
}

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
    /** Filled buttons can use a full-contrast inline glyph instead of a badge. */
    leadingIconBare: Boolean = false,
    /** Optional end affordance, used by the native route link to match the web card. */
    trailingIcon: String? = null,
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
        horizontalArrangement = if (trailingIcon == null) Arrangement.Center else Arrangement.Start,
    ) {
        if (leadingIcon != null) {
            BentoGlyph(
                leadingIcon,
                size = if (leadingIconBare) 19.dp else 17.dp,
                tint = fg,
                decorated = !leadingIconBare,
                plain = leadingIconBare,
            )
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
        if (trailingIcon != null) {
            Spacer(Modifier.weight(1f))
            Box(
                Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(fg.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center,
            ) {
                BentoGlyph(trailingIcon, size = 18.dp, tint = fg, decorated = false)
            }
        }
    }
}

/**
 * True transparent concave top-end cutout matching the web Bento sheet/drawer
 * geometry: convex outer ears (`earRadius`) curve smoothly into a concentric
 * inner fillet (`buttonRadius + gap`) around [BentoCornerClose].
 */
class BentoCornerCutoutShape(
    private val topStart: Dp = 32.dp,
    private val bottomCorners: Dp = 0.dp,
    private val buttonSize: Dp = 46.dp,
    private val gap: Dp = 8.dp,
    private val buttonRadius: Dp = 15.dp,
    private val earRadius: Dp = 18.dp,
) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val w = size.width
        val h = size.height
        val b = with(density) { buttonSize.toPx() }
        val g = with(density) { gap.toPx() }
        val rBtn = with(density) { buttonRadius.toPx() }
        val ear = with(density) { earRadius.toPx() }
        val n = b + g
        val rIn = rBtn + g
        if (w <= n + ear + 1f || h <= n + ear + 1f) {
            return RoundedCornerShape(
                topStart = topStart,
                topEnd = 0.dp,
                bottomEnd = bottomCorners,
                bottomStart = bottomCorners,
            ).createOutline(size, layoutDirection, density)
        }
        val rBot = with(density) { bottomCorners.toPx() }
            .coerceAtMost(w / 2f)
            .coerceAtMost((h - n - ear).coerceAtLeast(0f))
        val rStart = with(density) { topStart.toPx() }
            .coerceAtMost((w - n - ear).coerceAtLeast(0f))
            .coerceAtMost((h - rBot).coerceAtLeast(0f))

        val path = Path().apply {
            if (layoutDirection == LayoutDirection.Ltr) {
                moveTo(rStart, 0f)
                lineTo(w - n - ear, 0f)
                arcTo(Rect(w - n - 2f * ear, 0f, w - n, 2f * ear), -90f, 90f, false)
                lineTo(w - n, n - rIn)
                arcTo(Rect(w - n, n - 2f * rIn, w - n + 2f * rIn, n), 180f, -90f, false)
                lineTo(w - ear, n)
                arcTo(Rect(w - 2f * ear, n, w, n + 2f * ear), -90f, 90f, false)
                lineTo(w, h - rBot)
                if (rBot > 0f) arcTo(Rect(w - 2f * rBot, h - 2f * rBot, w, h), 0f, 90f, false)
                lineTo(rBot, h)
                if (rBot > 0f) arcTo(Rect(0f, h - 2f * rBot, 2f * rBot, h), 90f, 90f, false)
                lineTo(0f, rStart)
                if (rStart > 0f) arcTo(Rect(0f, 0f, 2f * rStart, 2f * rStart), 180f, 90f, false)
                close()
            } else {
                moveTo(n + ear, 0f)
                lineTo(w - rStart, 0f)
                if (rStart > 0f) arcTo(Rect(w - 2f * rStart, 0f, w, 2f * rStart), -90f, 90f, false)
                lineTo(w, h - rBot)
                if (rBot > 0f) arcTo(Rect(w - 2f * rBot, h - 2f * rBot, w, h), 0f, 90f, false)
                lineTo(rBot, h)
                if (rBot > 0f) arcTo(Rect(0f, h - 2f * rBot, 2f * rBot, h), 90f, 90f, false)
                lineTo(0f, n + ear)
                arcTo(Rect(0f, n, 2f * ear, n + 2f * ear), 180f, 90f, false)
                lineTo(n - rIn, n)
                arcTo(Rect(n - 2f * rIn, n - 2f * rIn, n, n), 90f, -90f, false)
                lineTo(n, ear)
                arcTo(Rect(n, 0f, n + 2f * ear, 2f * ear), 180f, 90f, false)
                close()
            }
        }
        return Outline.Generic(path)
    }
}

/** Shared header for native chart overlays that need the sheet's cut-out X. */
@Composable
fun BentoCornerHeader(
    onClose: () -> Unit,
    label: String = "Close",
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val b = Dossier.bento
    val shape = remember { BentoCornerCutoutShape(topStart = 26.dp, bottomCorners = 16.dp) }
    Box(modifier.fillMaxWidth()) {
        Spacer(Modifier.matchParentSize().background(b.surface, shape).border(1.dp, b.hairline, shape))
        Column(
            Modifier.fillMaxWidth().defaultMinSize(minHeight = 76.dp)
                .padding(start = 18.dp, top = 14.dp, end = 78.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            content = content,
        )
        BentoCornerClose(onClose, Modifier.align(Alignment.TopEnd), label = label)
    }
}

/** Close affordance: theme-matched rounded-square button with a pure stroke X. */
@Composable
fun BentoCornerClose(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    label: String = "Close",
    size: Dp = 46.dp,
    cornerRadius: Dp = 15.dp,
) {
    val b = Dossier.bento
    Box(
        modifier
            .size(size)
            .clip(RoundedCornerShape(cornerRadius))
            .background(b.accent)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        BentoGlyph(
            "close",
            size = size * 0.56f,
            tint = b.onAccent,
            decorated = false,
            plain = true,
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
    if (icon == "close") {
        BentoCornerClose(onClick, modifier)
        return
    }
    val b = Dossier.bento
    val tileInk = LocalBentoTileInk.current
    val bg = when (variant) {
        BentoCircleVariant.DEFAULT -> b.surface
        BentoCircleVariant.ACCENT -> b.accent
        BentoCircleVariant.VIOLET -> b.violetSoft
        BentoCircleVariant.PLAIN -> if (tileInk != null) Color.Black.copy(alpha = 0.22f) else b.ghost
    }
    val fg = when (variant) {
        BentoCircleVariant.ACCENT -> b.onAccent
        BentoCircleVariant.VIOLET -> b.accent
        BentoCircleVariant.PLAIN -> tileInk ?: b.ink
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
        // The menu mark is a seal that fills its own box, so it is drawn at the
        // size a line glyph would need a backing badge for, not at the glyph's
        // smaller inset.
        BentoGlyph(icon, size = size * (if (icon == "menu") 0.52f else 0.37f), tint = fg)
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
                    softWrap = false,
                )
            }
        }
    }
}

/**
 * The badge a field wears, from the sheet's catalogue.
 *
 * The form-fields sheet prints the instrument field on the markets mark, the
 * date on the calendar, the levels on entry/stop/target/exit — so a field's
 * badge is its meaning. This mirrors `FIELD_ICONS` in `js/bento/kit.js`; a
 * caller that knows better passes `icon =`.
 */
internal fun bentoFieldIcon(label: String, placeholder: String = ""): String {
    val haystack = "$label $placeholder"
    fun has(vararg needles: String) = needles.any { haystack.contains(it, ignoreCase = true) }
    return when {
        // Alert-confirmation controls use distinct marks for the measured thing.
        has("zone radius") -> "circle"
        has("pivot length") -> "candles"
        has("min pivot separation") && has("atr") -> "trend"
        has("min pivot separation") && has("bars") -> "levels"
        has("min break distance") -> "arrowUpRight"
        has("fvg lookback", "displacement lookback") -> "clock"
        has("rsi period") -> "activity"
        has("rsi buy", "buy at") -> "trendUp"
        has("rsi sell", "sell at") -> "trendDown"
        // Order matters: a pairing code is not an instrument, and an endpoint is
        // not a market. The narrow meanings come first.
        has("pairing", "token", "secret", "passcode") -> "ring"
        has("endpoint", "webhook", "api key", "url", "host") -> "db"
        has("search", "filter") -> "search"
        has("instrument", "pair", "symbol", "market") -> "markets"
        has("date", "day", "calendar") -> "cal"
        has("time", "hour", "timeframe") -> "timer"
        has("entry", "open price") -> "entry"
        has("stop", "risk") -> "stop"
        has("target", "take profit") -> "target"
        has("exit", "close price") -> "exit"
        has("strategy", "tag", "label") -> "tag"
        has("note", "reason", "comment", "message") -> "note"
        has("emotion", "feeling") -> "journal"
        has("mistake", "lesson") -> "warn"
        has("size", "amount", "quantity", "lots") -> "posup"
        has("p&l", "profit", "result", "outcome") -> "tick"
        has("code", "pine", "script") -> "fx"
        has("caption", "image", "photo") -> "image"
        has("sort", "order") -> "sort"
        has("country", "globe", "language", "region") -> "globe"
        has("direction") -> "posup"
        has("alert", "ring", "channel", "delivery") -> "bolt"
        has("prompt", "system", "tagline") -> "ai"
        has("folder", "journal") -> "journal"
        else -> "note"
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
    keyboardType: KeyboardType = KeyboardType.Text,
    icon: String = "",
    error: Boolean = false,
    enabled: Boolean = true,
    compact: Boolean = false,
    darkPill: Boolean = false,
    /** Optical badge size can be matched to number tiles inside compact forms. */
    iconSize: Dp? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val b = Dossier.bento
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(if (darkPill) 999.dp else 28.dp)
    val border = when {
        darkPill -> if (focused) b.accent else Color.Transparent
        !enabled -> b.hairline
        error -> b.rose
        focused -> b.accent
        else -> b.hairline
    }
    Row(
        modifier
            .fillMaxWidth()
            .then(if (darkPill) Modifier.defaultMinSize(minHeight = 54.dp) else Modifier)
            .clip(shape)
            .background(
                when {
                    darkPill -> Color(0xA60B0A10)
                    focused -> b.fieldFocus
                    enabled -> b.field
                    else -> b.surface
                },
            )
            .border(1.dp, border, shape)
            .padding(
                horizontal = if (darkPill) 20.dp else 11.dp,
                vertical = if (darkPill) 14.dp else if (compact) 7.dp else 11.dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 12.dp),
    ) {
        if (!darkPill) {
            BentoGlyph(
                icon.ifBlank { bentoFieldIcon(label, placeholder) },
                size = iconSize ?: if (compact) 24.dp else 42.dp,
                flower = when {
                    !enabled -> b.iconOff
                    focused -> b.accent
                    else -> null
                },
                flowerInk = when {
                    !enabled -> b.iconOffInk
                    focused -> b.onAccent
                    else -> null
                },
            )
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            if (label.isNotBlank()) {
                Text(
                    label.uppercase(),
                    fontFamily = Dossier.fonts.jetbrainsMono,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 9.5.sp,
                    letterSpacing = 1.9.sp,
                    color = if (error) b.rose else if (darkPill) Color(0xFFD5D3DD) else b.inkDim,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Box(Modifier.fillMaxWidth()) {
                if (value.isEmpty() && placeholder.isNotEmpty()) {
                    Text(
                        placeholder,
                        fontFamily = if (darkPill) Dossier.fonts.jetbrainsMono else Dossier.fonts.spaceGrotesk,
                        fontWeight = if (darkPill) FontWeight.Medium else FontWeight.SemiBold,
                        fontSize = if (darkPill || compact) 15.sp else 19.sp,
                        letterSpacing = if (darkPill) 0.sp else (-0.4).sp,
                        color = if (darkPill) Color.White.copy(alpha = 0.62f) else b.inkDim,
                        maxLines = if (singleLine) 1 else 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(if (!singleLine) Modifier.heightIn(min = (minLines * 22).dp) else Modifier),
                    enabled = enabled,
                    singleLine = singleLine,
                    interactionSource = interaction,
                    textStyle = TextStyle(
                        fontFamily = if (darkPill) Dossier.fonts.jetbrainsMono else Dossier.fonts.spaceGrotesk,
                        fontWeight = if (darkPill) FontWeight.Medium else FontWeight.Bold,
                        fontSize = if (darkPill) 16.sp else if (compact) 15.sp else 19.sp,
                        letterSpacing = if (darkPill) 0.sp else (-0.4).sp,
                        lineHeight = if (darkPill || compact) 20.sp else 25.sp,
                        color = if (darkPill) Color.White else b.ink,
                    ),
                    cursorBrush = SolidColor(b.accent),
                    keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
                    visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
                )
            }
        }
        trailing?.invoke()
    }
}

/** One selectable skill inside the composer's compact picker. */
data class BentoSkillOption(val id: String, val name: String, val tagline: String = "")

private val BENTO_PERSIAN = Regex("[\u0600-\u06FF\uFB50-\uFDFF\uFE70-\uFEFF]")

/**
 * Chat composer shared by Bento AI screens: context, reply field and actions in one dock.
 *
 * The "+" button is the upload affordance (image or text-like file); the skill
 * chip opens a short inline picker; the model button hugs its label so its
 * touch target never stretches across the row.
 */
@Composable
fun BentoChatComposer(
    value: String,
    onValueChange: (String) -> Unit,
    skillName: String,
    skillTagline: String,
    modelLabel: String,
    placeholder: String,
    onAdd: () -> Unit,
    onChooseModel: () -> Unit,
    onSend: () -> Unit,
    sending: Boolean,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    attachments: List<com.pricealert.dossier.data.ai.AiAttachment> = emptyList(),
    onRemoveAttachment: (Int) -> Unit = {},
    skillOptions: List<BentoSkillOption> = emptyList(),
    activeSkillId: String? = null,
    onSelectSkill: (String) -> Unit = {},
) {
    val b = Dossier.bento
    val shape = RoundedCornerShape(22.dp)
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val canSend = enabled && !sending && (value.isNotBlank() || attachments.isNotEmpty())
    var skillMenuOpen by remember { mutableStateOf(false) }
    val persianInput = BENTO_PERSIAN.containsMatchIn(value) || BENTO_PERSIAN.containsMatchIn(placeholder)
    val fieldFamily = if (persianInput) Dossier.fonts.vazirmatn else Dossier.fonts.inter
    Column(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(b.surface)
            .border(1.dp, if (focused) b.accent else b.hairline, shape)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Meta row: skill chip (short picker) · provider tagline. Persian copy uses Vazirmatn.
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box {
                Row(
                    Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(b.rose.copy(alpha = .12f).compositeOver(b.surface))
                        .clickable(role = Role.Button) { skillMenuOpen = true }
                        .semantics { contentDescription = "Skill: $skillName. Choose skill." }
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    BentoGlyph("sparkles", size = 14.dp, tint = b.rose, decorated = false)
                    Text(
                        skillName.ifBlank { "Choose a skill" },
                        fontFamily = Dossier.fonts.inter,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.sp,
                        color = b.rose,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    BentoGlyph("chevronDown", size = 11.dp, tint = b.rose, decorated = false)
                }
                DropdownMenu(
                    expanded = skillMenuOpen,
                    onDismissRequest = { skillMenuOpen = false },
                    modifier = Modifier.background(b.surface2),
                ) {
                    skillOptions.forEach { option ->
                        val active = option.id == activeSkillId
                        DropdownMenuItem(
                            text = {
                                Column {
                                    Text(option.name, color = b.ink, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    if (option.tagline.isNotBlank()) {
                                        Text(option.tagline, color = b.inkDim, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            },
                            onClick = { skillMenuOpen = false; onSelectSkill(option.id) },
                            leadingIcon = { BentoGlyph("sparkles", size = 16.dp, tint = b.rose, decorated = false) },
                            trailingIcon = if (active) ({ BentoTickMark(size = 24.dp) }) else null,
                        )
                    }
                }
            }
            Spacer(Modifier.width(8.dp))
            Box(Modifier.size(4.dp).clip(CircleShape).background(b.inkDim))
            Spacer(Modifier.width(8.dp))
            Text(
                skillTagline.ifBlank { "AI brief" },
                Modifier.weight(1f),
                fontFamily = Dossier.fonts.vazirmatn,
                fontSize = 12.sp,
                color = b.inkDim,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Box(Modifier.fillMaxWidth().heightIn(min = 40.dp, max = 118.dp)) {
            if (value.isEmpty()) {
                Text(
                    placeholder,
                    fontFamily = if (BENTO_PERSIAN.containsMatchIn(placeholder)) Dossier.fonts.vazirmatn else Dossier.fonts.inter,
                    fontWeight = FontWeight.Normal,
                    fontSize = 15.sp,
                    lineHeight = 21.sp,
                    color = b.inkDim,
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                modifier = Modifier.fillMaxWidth().heightIn(min = 40.dp, max = 118.dp),
                enabled = enabled && !sending,
                interactionSource = interaction,
                textStyle = TextStyle(
                    fontFamily = fieldFamily,
                    fontWeight = FontWeight.Normal,
                    fontSize = 15.sp,
                    lineHeight = 21.sp,
                    color = b.ink,
                ),
                cursorBrush = SolidColor(b.accent),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { if (canSend) onSend() }),
            )
        }
        // Staged attachments — tap the x to remove one before sending.
        if (attachments.isNotEmpty()) {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                attachments.forEachIndexed { index, attachment ->
                    Row(
                        Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(b.surface2)
                            .border(1.dp, b.hairline, RoundedCornerShape(12.dp))
                            .padding(start = 6.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        BentoAttachmentThumb(attachment)
                        Text(
                            attachment.name,
                            fontFamily = Dossier.fonts.inter,
                            fontSize = 11.sp,
                            color = b.inkSoft,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = 140.dp),
                        )
                        Box(
                            Modifier
                                .size(22.dp)
                                .clip(RoundedCornerShape(7.dp))
                                .clickable(role = Role.Button) { onRemoveAttachment(index) }
                                .semantics { contentDescription = "Remove ${attachment.name}" },
                            contentAlignment = Alignment.Center,
                        ) { BentoGlyph("close", size = 12.dp, tint = b.inkDim, decorated = false, plain = true) }
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            // Upload: image or text-like file, picked from the phone or pasted into the field.
            Box(
                Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(b.surface)
                    .border(1.dp, b.hairline, RoundedCornerShape(13.dp))
                    .clickable(role = Role.Button, onClick = onAdd)
                    .semantics { contentDescription = "Attach image or file" },
                contentAlignment = Alignment.Center,
            ) {
                BentoGlyph("paperclip", size = 19.dp, tint = b.inkSoft, decorated = false)
            }
            Spacer(Modifier.width(8.dp))
            // Hover/touch target hugs the label — never stretches across the row.
            Row(
                Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(role = Role.Button, onClick = onChooseModel)
                    .semantics { contentDescription = "AI model: $modelLabel. Change model." }
                    .padding(horizontal = 8.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                Text(
                    modelLabel,
                    fontFamily = Dossier.fonts.vazirmatn,
                    fontWeight = FontWeight.Medium,
                    fontSize = 13.sp,
                    color = b.inkSoft,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                BentoGlyph("chevronDown", size = 15.dp, tint = b.inkDim, decorated = false)
            }
            Spacer(Modifier.weight(1f))
            Box(
                Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(if (canSend) b.ink else b.surface2)
                    .clickable(enabled = canSend, role = Role.Button, onClick = onSend)
                    .semantics { contentDescription = "Send message" },
                contentAlignment = Alignment.Center,
            ) {
                BentoGlyph("arrowUp", size = 20.dp, tint = if (canSend) b.page else b.inkDim, decorated = false)
            }
        }
    }
}

/** Thumbnail for an image attachment; a paperclip glyph for text files. */
@Composable
private fun BentoAttachmentThumb(attachment: com.pricealert.dossier.data.ai.AiAttachment) {
    if (attachment.kind != com.pricealert.dossier.data.ai.AiAttachment.KIND_IMAGE) {
        Box(Modifier.size(30.dp), contentAlignment = Alignment.Center) {
            BentoGlyph("paperclip", size = 18.dp, tint = Dossier.bento.inkDim, decorated = false)
        }
        return
    }
    val thumb by androidx.compose.runtime.produceState<androidx.compose.ui.graphics.ImageBitmap?>(initialValue = null, attachment.payload) {
        value = runCatching {
            val bytes = android.util.Base64.decode(attachment.payload, android.util.Base64.NO_WRAP)
            val bitmap = android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            bitmap?.asImageBitmap()
        }.getOrNull()
    }
    val image = thumb
    if (image == null) {
        Box(Modifier.size(30.dp), contentAlignment = Alignment.Center) {
            BentoGlyph("image", size = 18.dp, tint = Dossier.bento.inkDim, decorated = false)
        }
    } else {
        androidx.compose.foundation.Image(
            bitmap = image,
            contentDescription = attachment.name,
            modifier = Modifier.size(30.dp).clip(RoundedCornerShape(8.dp)),
        )
    }
}

/**
 * A picker with the field tile's body: badge, mono label, the chosen value and
 * a chevron badge, over the phone's own menu.
 */
@Composable
fun BentoSelectField(
    label: String,
    value: String,
    options: List<String>,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    icon: String = "",
    enabled: Boolean = true,
    iconSize: Dp = 42.dp,
    chevronSize: Dp = 28.dp,
) {
    val b = Dossier.bento
    var open by remember { mutableStateOf(false) }
    val focused = open
    val shape = RoundedCornerShape(28.dp)
    Box(modifier) {
        Row(
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(if (focused) b.fieldFocus else if (enabled) b.field else b.surface)
                .border(1.dp, if (focused) b.accent else b.hairline, shape)
                .clickable(enabled = enabled) { open = true }
                .padding(horizontal = 11.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            BentoGlyph(
                icon.ifBlank { bentoFieldIcon(label) },
                size = iconSize,
                flower = when {
                    !enabled -> b.iconOff
                    focused -> b.accent
                    else -> null
                },
                flowerInk = when {
                    !enabled -> b.iconOffInk
                    focused -> b.onAccent
                    else -> null
                },
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                if (label.isNotBlank()) {
                    Text(
                        label.uppercase(),
                        fontFamily = Dossier.fonts.jetbrainsMono,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 9.5.sp,
                        letterSpacing = 1.9.sp,
                        color = b.inkDim,
                        maxLines = 1,
                    )
                }
                Text(
                    value,
                    fontFamily = Dossier.fonts.spaceGrotesk,
                    fontWeight = FontWeight.Bold,
                    fontSize = 19.sp,
                    letterSpacing = (-0.4).sp,
                    color = b.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            BentoGlyph("chevd", size = chevronSize, quiet = true)
        }
        DropdownMenu(
            expanded = open,
            onDismissRequest = { open = false },
            modifier = Modifier.background(b.surface),
        ) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(option, color = b.ink, fontFamily = Dossier.fonts.inter) },
                    trailingIcon = if (option == value) ({ BentoTickMark(size = 24.dp) }) else null,
                    onClick = {
                        open = false
                        onSelect(option)
                    },
                )
            }
        }
    }
}

@Composable
fun BentoSearchField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    initialFocus: Boolean = false,
) {
    val b = Dossier.bento
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(initialFocus) { if (initialFocus) focusRequester.requestFocus() }
    val shape = RoundedCornerShape(999.dp)
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 62.dp)
            .clip(shape)
            .background(if (focused) b.fieldFocus else b.field)
            .border(1.dp, if (focused) b.accent else b.hairline, shape)
            .padding(start = 8.dp, end = 14.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        BentoGlyph(
            "search",
            size = 34.dp,
            flower = if (focused) b.accent else null,
            flowerInk = if (focused) b.onAccent else null,
        )
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) {
                Text(
                    placeholder,
                    fontFamily = Dossier.fonts.spaceGrotesk,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 17.sp,
                    color = b.inkDim,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester),
                singleLine = true,
                interactionSource = interaction,
                textStyle = TextStyle(
                    fontFamily = Dossier.fonts.spaceGrotesk,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 17.sp,
                    color = b.ink,
                ),
                cursorBrush = SolidColor(b.accent),
            )
        }
        if (value.isNotEmpty()) {
            Box(
                Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(b.ghost)
                    .clickable { onValueChange("") },
                contentAlignment = Alignment.Center,
            ) {
                BentoGlyph("close", size = 12.dp, tint = b.inkSoft, decorated = false, plain = true)
            }
        }
    }
}

@Composable
fun BentoTextArea(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    maxLength: Int = 0,
    icon: String = "note",
) {
    val b = Dossier.bento
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(30.dp)
    Row(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (focused) b.fieldFocus else b.field)
            .border(1.dp, if (focused) b.accent else b.hairline, shape)
            .padding(horizontal = 11.dp, vertical = 13.dp),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        BentoGlyph(
            icon,
            size = 28.dp,
            flower = if (focused) b.accent else null,
            flowerInk = if (focused) b.onAccent else null,
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (label.isNotBlank()) {
                    Text(
                        label.uppercase(),
                        fontFamily = Dossier.fonts.jetbrainsMono,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 9.5.sp,
                        letterSpacing = 1.9.sp,
                        color = b.inkDim,
                        maxLines = 1,
                        modifier = Modifier.weight(1f),
                    )
                }
                if (maxLength > 0) {
                    Text(
                        "${value.length} / $maxLength",
                        fontFamily = Dossier.fonts.jetbrainsMono,
                        fontSize = 9.5.sp,
                        letterSpacing = 1.4.sp,
                        color = b.inkDim,
                    )
                }
            }
            Box(Modifier.fillMaxWidth()) {
                if (value.isEmpty() && placeholder.isNotEmpty()) {
                    Text(
                        placeholder,
                        fontFamily = Dossier.fonts.spaceGrotesk,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 16.sp,
                        lineHeight = 23.sp,
                        color = b.inkDim,
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                BasicTextField(
                    value = value,
                    onValueChange = { next -> if (maxLength <= 0 || next.length <= maxLength) onValueChange(next) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 104.dp),
                    interactionSource = interaction,
                    textStyle = TextStyle(
                        fontFamily = Dossier.fonts.spaceGrotesk,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 16.sp,
                        lineHeight = 23.sp,
                        color = b.ink,
                    ),
                    cursorBrush = SolidColor(b.accent),
                )
            }
        }
    }
}

/**
 * The sheet's level tile: a tinted wash, its own badge, a mono value and a −/+
 * pair. Entry, stop, target and exit are the four it is printed for.
 */
@Composable
internal fun BentoNumberTile(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    icon: String = "",
    tint: BentoTint = BentoTint.SKY,
    iconSize: Dp = 26.dp,
    placeholder: String = "",
    onStep: (Double) -> Unit = {},
    step: Double = 0.5,
    keyboardType: KeyboardType = KeyboardType.Decimal,
) {
    val b = Dossier.bento
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(28.dp)
    Column(
        modifier
            .clip(shape)
            .background(tint.fill.copy(alpha = 0.16f).compositeOver(b.surface2))
            .border(1.dp, if (focused) b.accent else b.hairline, shape)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            BentoGlyph(icon.ifBlank { bentoFieldIcon(label) }, size = iconSize, quiet = true)
            Text(
                label.uppercase(),
                fontFamily = Dossier.fonts.jetbrainsMono,
                fontWeight = FontWeight.SemiBold,
                fontSize = 9.5.sp,
                letterSpacing = 1.9.sp,
                color = b.inkSoft,
                maxLines = 1,
            )
        }
        Box(Modifier.fillMaxWidth()) {
            if (value.isEmpty() && placeholder.isNotEmpty()) {
                Text(
                    placeholder, fontFamily = Dossier.fonts.jetbrainsMono,
                    fontWeight = FontWeight.Medium, fontSize = 22.sp,
                    letterSpacing = (-0.8).sp, color = b.inkDim, maxLines = 1,
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                interactionSource = interaction,
                keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
                textStyle = TextStyle(
                    fontFamily = Dossier.fonts.jetbrainsMono,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 26.sp,
                    letterSpacing = (-1).sp,
                    color = b.ink,
                ),
                cursorBrush = SolidColor(b.accent),
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            BentoStepButton("−") { onStep(-step) }
            BentoStepButton("+") { onStep(step) }
        }
    }
}

@Composable
private fun BentoStepButton(text: String, onClick: () -> Unit) {
    val b = Dossier.bento
    Box(
        Modifier
            .size(width = 38.dp, height = 28.dp)
            .clip(RoundedCornerShape(99.dp))
            .background(b.ink.copy(alpha = 0.1f))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            fontFamily = Dossier.fonts.spaceGrotesk,
            fontWeight = FontWeight.Bold,
            fontSize = 16.sp,
            color = b.ink,
        )
    }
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
    val shape = if (round) CircleShape else RoundedCornerShape(18.dp)
    Box(
        modifier
            .aspectRatio(1f)
            .clip(shape)
            .background(color)
            .border(
                if (selected) 2.5.dp else 1.dp,
                if (selected) b.accent else b.hairline,
                shape,
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) BentoTickMark(size = 24.dp)
    }
}

@Composable
fun BentoBar(percent: Float, modifier: Modifier = Modifier, color: Color = Dossier.bento.accent) {
    val b = Dossier.bento
    Box(
        modifier
            .fillMaxWidth()
            .height(10.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(b.ghost),
    ) {
        Box(
            Modifier
                .fillMaxWidth((percent / 100f).coerceIn(0f, 1f))
                .height(10.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(color),
        )
    }
}

@Composable
fun BentoRatioBar(
    leftFraction: Float,
    leftColor: Color,
    rightColor: Color,
    modifier: Modifier = Modifier,
    height: Dp = 8.dp,
) {
    val f = leftFraction.coerceIn(0f, 1f)
    Row(
        modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(999.dp))
            .background(rightColor.copy(alpha = 0.35f)),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        if (f > 0f) {
            Box(Modifier.weight(f).fillMaxHeight().clip(RoundedCornerShape(999.dp)).background(leftColor))
        }
        if (1f - f > 0f) {
            Box(Modifier.weight(1f - f).fillMaxHeight().clip(RoundedCornerShape(999.dp)).background(rightColor))
        }
    }
}

@Composable
fun BentoGradientLegendBar(
    leftColor: Color = Dossier.bento.rose,
    rightColor: Color = Dossier.bento.accent,
    modifier: Modifier = Modifier,
    height: Dp = 8.dp,
) {
    Box(
        modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(999.dp))
            .background(Brush.horizontalGradient(listOf(leftColor, Dossier.bento.surface2, rightColor))),
    )
}

@Composable
fun BentoSignalBars(
    level: Int,
    activeColor: Color = Dossier.bento.accent,
    modifier: Modifier = Modifier,
) {
    val b = Dossier.bento
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(2.5.dp), verticalAlignment = Alignment.Bottom) {
        listOf(7.dp, 10.dp, 13.dp).forEachIndexed { idx, h ->
            Box(
                Modifier
                    .width(3.5.dp)
                    .height(h)
                    .clip(RoundedCornerShape(2.dp))
                    .background(if (idx < level) activeColor else b.ink.copy(alpha = 0.2f)),
            )
        }
    }
}

@Composable
fun BentoDualCircleMark(c1: Color, c2: Color, size: Dp = 36.dp, modifier: Modifier = Modifier) {
    val r = size * 0.56f
    Box(modifier.width(size).height(r)) {
        Box(Modifier.size(r).clip(CircleShape).background(c1).border(1.dp, Color.White.copy(alpha = 0.25f), CircleShape))
        Box(Modifier.offset(x = size - r).size(r).clip(CircleShape).background(c2).border(1.dp, Color.White.copy(alpha = 0.25f), CircleShape))
    }
}

/** First two letters of the instrument ticker, consistently with the web picker. */
fun bentoPairGlyph(symbol: String, pair: String = ""): String {
    val ticker = symbol.substringAfter(':').filter { it.isLetterOrDigit() }.uppercase()
    val base = ticker.ifBlank { pair.substringBefore('/').filter { it.isLetterOrDigit() }.uppercase() }
    return base.take(2).ifBlank { "FX" }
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

/** Compact trailing action for continuous input-and-add controls. */
@Composable
fun BentoInlineAdd(text: String, onClick: () -> Unit, enabled: Boolean = true) {
    val b = Dossier.bento
    Row(
        Modifier.height(42.dp).clip(RoundedCornerShape(999.dp)).background(b.accent)
            .alpha(if (enabled) 1f else .45f).clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        BentoGlyph("plus", size = 14.dp, tint = b.onAccent, decorated = false)
        Text(text, fontFamily = Dossier.fonts.inter, fontWeight = FontWeight.Bold, fontSize = 11.sp,
            color = b.onAccent, maxLines = 1)
    }
}

@Composable
fun BentoCheckRow(
    checked: Boolean,
    text: String,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    ringColor: Color = Dossier.bento.mint,
    /** A plaque under the row (the checklist cards); null keeps the bare row. */
    plaque: Color? = null,
    /** The checklist keeps its questions readable, so it does not strike them. */
    strike: Boolean = true,
    box: Dp = 25.dp,
) {
    val ink = bentoInk()
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(if (plaque != null) 22.dp else 14.dp))
            .background(plaque ?: Color.Transparent)
            .toggleable(value = checked, role = Role.Checkbox, onValueChange = { onToggle() })
            .defaultMinSize(minHeight = if (plaque != null) 60.dp else 0.dp)
            .padding(horizontal = if (plaque != null) 16.dp else 0.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(13.dp),
    ) {
        if (checked) {
            BentoTickMark(size = box)
        } else {
            Box(
                Modifier
                    .size(box)
                    .clip(CircleShape)
                    .border(2.dp, ringColor.copy(alpha = 0.55f), CircleShape),
            )
        }
        Text(
            text,
            modifier = Modifier.weight(1f),
            textAlign = TextAlign.Left,
            fontFamily = if (plaque != null && text.any { it in '\u0600'..'\u06ff' }) Dossier.fonts.vazirmatn else Dossier.fonts.inter,
            // The checklist is read while a trade is being decided, one step up
            // from the toggles that share this row.
            fontSize = if (plaque != null) 15.sp else 14.sp,
            color = ink.copy(alpha = if (checked && strike) 0.56f else 0.94f),
            textDecoration = if (checked && strike) TextDecoration.LineThrough else null,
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
            .padding(horizontal = 18.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BentoCircleButton("menu", onMenu, size = 50.dp)
        Spacer(Modifier.width(12.dp))
        BentoAppIcon(size = 45.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                "Yildirim",
                fontFamily = Dossier.fonts.spaceGrotesk,
                fontWeight = FontWeight.Bold,
                fontSize = 22.sp,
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
            .padding(horizontal = 14.dp, vertical = 12.dp),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(999.dp))
                .background(b.surface.copy(alpha = 0.96f))
                .border(1.dp, b.hairline, RoundedCornerShape(999.dp))
                .padding(horizontal = 8.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            tabs.forEach { tab ->
                val isActive = tab.id == active
                Row(
                    Modifier
                        .weight(if (isActive) 1.95f else 1f)
                        .height(48.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(if (isActive) b.accent else Color.Transparent)
                        .clickable { onSelect(tab.id) }
                        .padding(horizontal = if (isActive) 16.dp else 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    // The same seals the web's bottom bar wears: the four tabs are
                    // destinations, not controls, so they keep their own drawing in
                    // both states and the pill carries the selection.
                    if (hasNavSeal(tab.id)) {
                        BentoNavSeal(tab.id, size = if (isActive) 26.dp else 24.dp)
                    } else {
                        BentoGlyph(
                            tab.icon,
                            size = 19.dp,
                            tint = if (isActive) b.onAccent else b.inkDim,
                            state = if (isActive) BentoGlyphState.ON else BentoGlyphState.DEFAULT,
                        )
                    }
                    if (isActive) {
                        Spacer(Modifier.width(8.dp))
                        Text(
                            tab.title,
                            fontFamily = Dossier.fonts.inter,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            color = b.onAccent,
                            maxLines = 1,
                            softWrap = false,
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
            val drawerCutout = remember { BentoCornerCutoutShape(topStart = 0.dp, bottomCorners = 0.dp) }
            Box(
                Modifier
                    .fillMaxWidth(0.86f)
                    .fillMaxHeight()
                    .statusBarsPadding()
                    .navigationBarsPadding(),
            ) {
                Column(
                    Modifier
                        .fillMaxSize()
                        .clip(drawerCutout)
                        .background(b.page2)
                        .border(1.dp, b.hairline, drawerCutout),
                ) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 76.dp)
                            .padding(start = 18.dp, top = 18.dp, end = 80.dp, bottom = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        BentoAppIcon(size = 44.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            BentoTitle("Yildirim", fontSize = 23.sp)
                            BentoMono("Bento UI", color = b.inkDim)
                        }
                    }
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .verticalScroll(rememberScrollState())
                            .padding(start = 18.dp, end = 18.dp, bottom = 20.dp),
                        verticalArrangement = Arrangement.spacedBy(18.dp),
                    ) {
                        BENTO_GROUPS.forEach { group ->
                            Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                                BentoEyebrow(group)
                                BENTO_ROUTES.filter { it.group == group && it.menu && gateAllows(it.id, gate) }.forEach { route ->
                                    val isActive = bentoRouteFor(currentRoute) == route.id
                                    Row(
                                        Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(if (isActive) b.accent else Color.Transparent)
                                            .clickable { onNavigate(route.id); onDismiss() }
                                            .padding(horizontal = 14.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    ) {
                                        // The supplied seal, the same drawing the web
                                        // drawer wears; the two chart pages that stay
                                        // out of the menu keep the kit's glyph.
                                        if (hasNavSeal(route.id)) {
                                            BentoNavSeal(route.id, size = 30.dp)
                                        } else {
                                            BentoGlyph(
                                                route.icon,
                                                size = 26.dp,
                                                tint = if (isActive) b.onAccent else b.inkSoft,
                                                flower = if (isActive) b.onAccent else null,
                                                flowerInk = if (isActive) b.accent else null,
                                            )
                                        }
                                        Text(
                                            route.title,
                                            Modifier.weight(1f),
                                            fontFamily = Dossier.fonts.inter,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 14.sp,
                                            color = if (isActive) b.onAccent else b.inkSoft,
                                        )
                                        if (route.id == "inbox" && unread > 0) BentoMono("$unread NEW", color = if (isActive) b.onAccent else b.accent)
                                        // Every row keeps its arrow: the unread badge
                                        // sits *beside* the chevron, never in its place — a row
                                        // without an arrow read as a row that cannot be opened.
                                        BentoGlyph("chevronRight", size = 17.dp, tint = if (isActive) b.onAccent else b.inkDim, quiet = true)
                                    }
                                }
                            }
                        }
                        // No UI style or theme switcher here. Settings → Appearance is the
                        // one place both live; the drawer is a map of the app, not a second
                        // settings page.
                    }
                }
                BentoCornerClose(
                    onClick = onDismiss,
                    modifier = Modifier.align(Alignment.TopEnd),
                    label = "Close the menu",
                )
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
    val sheetCutout = remember { BentoCornerCutoutShape(topStart = 32.dp, bottomCorners = 0.dp) }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Color.Transparent,
        contentColor = b.ink,
        scrimColor = Color(0xB8040308),
        tonalElevation = 0.dp,
        shape = RoundedCornerShape(0.dp),
        dragHandle = null,
    ) {
        // Draw the concave cutout surface on a sibling backdrop instead of
        // path-clipping the scrolling Column: Outline.Generic(Path) forces Skia
        // stencil clipping on every scroll frame, whereas graphicsLayer { clip = true }
        // on the body below the header uses a zero-cost hardware RenderNode clip.
        Box(Modifier.fillMaxWidth().weight(1f, fill = false)) {
            Spacer(
                Modifier
                    .matchParentSize()
                    .graphicsLayer()
                    .background(b.page, sheetCutout)
                    .border(1.dp, b.hairline, sheetCutout),
            )
            Column(
                Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding(),
            ) {
                Box(
                    Modifier
                        .padding(top = 12.dp)
                        .align(Alignment.CenterHorizontally)
                        .width(46.dp)
                        .height(5.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(b.hairlineStrong),
                )
                Column(
                    Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 60.dp)
                        .padding(start = 22.dp, top = 6.dp, end = 82.dp, bottom = 14.dp),
                ) {
                    if (eyebrow != null) BentoEyebrow(eyebrow)
                    BentoTitle(title, fontSize = 32.sp)
                }
                Column(
                    Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .graphicsLayer { clip = true }
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 22.dp)
                        .padding(bottom = 28.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    content = content,
                )
            }
            BentoCornerClose(
                onClick = onDismiss,
                modifier = Modifier.align(Alignment.TopEnd),
            )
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
    val sheetCutout = remember { BentoCornerCutoutShape(topStart = 32.dp, bottomCorners = 0.dp) }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Color.Transparent,
        contentColor = b.ink,
        scrimColor = Color(0xB8040308),
        tonalElevation = 0.dp,
        shape = RoundedCornerShape(0.dp),
        dragHandle = null,
    ) {
        Box(Modifier.fillMaxWidth()) {
            Spacer(
                Modifier
                    .matchParentSize()
                    .graphicsLayer()
                    .background(b.page, sheetCutout)
                    .border(1.dp, b.hairline, sheetCutout),
            )
            Column(
                Modifier
                    .fillMaxWidth()
                    // A ModalBottomSheet measures its content with an unbounded
                    // height. Shared screens are LazyColumns/vertical scrollers and
                    // throw when measured inside infinity; give the shared panel a
                    // finite sheet-height box instead of a second scroll container.
                    .heightIn(max = 640.dp)
                    .navigationBarsPadding(),
            ) {
                Box(
                    Modifier
                        .padding(top = 12.dp)
                        .align(Alignment.CenterHorizontally)
                        .width(46.dp)
                        .height(5.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(b.hairlineStrong),
                )
                Column(
                    Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 60.dp)
                        .padding(start = 18.dp, top = 6.dp, end = 80.dp, bottom = 12.dp),
                ) {
                    if (eyebrow != null) BentoEyebrow(eyebrow)
                    BentoTitle(title, fontSize = 26.sp)
                }
                Column(
                    Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .graphicsLayer { clip = true }
                        .padding(horizontal = 18.dp)
                        .padding(bottom = 18.dp),
                ) {
                    val columnScope = this
                    Box(Modifier.weight(1f)) { columnScope.content() }
                }
            }
            BentoCornerClose(
                onClick = onDismiss,
                modifier = Modifier.align(Alignment.TopEnd),
            )
        }
    }
}

/* ------------------------------------------------------------ theme cards & settings primitives */

enum class BentoSettingsVoice(val start: Color, val end: Color) {
    SLATE(Color(0xFF6B6F76), Color(0xFF4A4A66)),
    FOREST(Color(0xFF55823C), Color(0xFF123428)),
    OCEAN(Color(0xFF2C5A70), Color(0xFF14204A)),
    DEEP_TEAL(Color(0xFF2C6A66), Color(0xFF102F3A)),
    EMBER(Color(0xFF74492A), Color(0xFF3D1C24)),
    INDIGO(Color(0xFF57527A), Color(0xFF332A66)),
    ACCENT(Color.Unspecified, Color.Unspecified),
}

@Composable
fun bentoSettingsBrush(voice: BentoSettingsVoice): Brush {
    val accent = Dossier.bento.accent
    return remember(voice, accent) {
        if (voice == BentoSettingsVoice.ACCENT) {
            SolidColor(accent)
        } else {
            Brush.linearGradient(
                colors = listOf(voice.start, voice.end),
                start = Offset(0f, 0f),
                end = Offset(420f, 1200f),
            )
        }
    }
}

@Composable
fun bentoSettingsInk(voice: BentoSettingsVoice): Color =
    if (voice == BentoSettingsVoice.ACCENT) Dossier.bento.onAccent else Color.White

private val settingsMoonPath: Path by lazy {
    PathParser().parsePathString("M31 29a9 9 0 0 1-11-11 9 9 0 1 0 11 11z").toPath()
}
private val settingsWavesPath: Path by lazy {
    PathParser().parsePathString("M14 22q5.5-5 11 0t11 0M14 30q5.5-5 11 0t11 0").toPath()
}

@Composable
fun BentoSettingsFlowerBadge(
    kind: String,
    fill: Color,
    ink: Color,
    size: Dp = 50.dp,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier.size(size)) {
        val s = this.size.minDimension / 50f
        when (kind) {
            "dawn" -> {
                drawCircle(fill, radius = 17f * s, center = Offset(25f * s, 25f * s))
                listOf(25f to 10f, 39f to 20f, 34f to 37f, 16f to 37f, 11f to 20f).forEach { (cx, cy) ->
                    drawCircle(fill, radius = 10f * s, center = Offset(cx * s, cy * s))
                }
            }
            "waves" -> {
                withTransform({ rotate(12f, pivot = Offset(25f * s, 25f * s)) }) {
                    drawRoundRect(
                        color = fill,
                        topLeft = Offset(6f * s, 6f * s),
                        size = Size(38f * s, 38f * s),
                        cornerRadius = CornerRadius(13f * s, 13f * s),
                    )
                }
            }
            else -> {
                drawCircle(fill, radius = 19f * s, center = Offset(25f * s, 25f * s))
                listOf(
                    25f to 8f, 37f to 13f, 42f to 25f, 37f to 37f,
                    25f to 42f, 13f to 37f, 8f to 25f, 13f to 13f,
                ).forEach { (cx, cy) ->
                    drawCircle(fill, radius = 7f * s, center = Offset(cx * s, cy * s))
                }
            }
        }
        val stroke = Stroke(width = 2.5f * s, cap = StrokeCap.Round, join = StrokeJoin.Round)
        when (kind) {
            "sliders" -> {
                listOf(18f, 25f, 32f).forEach { y ->
                    drawLine(ink, Offset(15f * s, y * s), Offset(35f * s, y * s), strokeWidth = 2.6f * s, cap = StrokeCap.Round)
                }
                drawCircle(ink, radius = 2.6f * s, center = Offset(21f * s, 18f * s))
                drawCircle(ink, radius = 2.6f * s, center = Offset(30f * s, 25f * s))
                drawCircle(ink, radius = 2.6f * s, center = Offset(23f * s, 32f * s))
            }
            "tune" -> {
                drawLine(ink, Offset(16f * s, 19f * s), Offset(34f * s, 19f * s), strokeWidth = 2.6f * s, cap = StrokeCap.Round)
                drawLine(ink, Offset(16f * s, 31f * s), Offset(34f * s, 31f * s), strokeWidth = 2.6f * s, cap = StrokeCap.Round)
                drawLine(ink, Offset(21f * s, 15f * s), Offset(21f * s, 23f * s), strokeWidth = 2.6f * s, cap = StrokeCap.Round)
                drawLine(ink, Offset(29f * s, 27f * s), Offset(29f * s, 35f * s), strokeWidth = 2.6f * s, cap = StrokeCap.Round)
            }
            "pulse" -> {
                val p = Path().apply {
                    moveTo(13f * s, 26f * s); lineTo(19f * s, 26f * s); lineTo(23f * s, 16f * s)
                    lineTo(28f * s, 35f * s); lineTo(32f * s, 26f * s); lineTo(37f * s, 26f * s)
                }
                drawPath(p, ink, style = stroke)
            }
            "send" -> {
                val p = Path().apply {
                    moveTo(34f * s, 16f * s); lineTo(15f * s, 24f * s); lineTo(23f * s, 27f * s)
                    lineTo(26f * s, 35f * s); close()
                }
                drawPath(p, ink, style = stroke)
                drawLine(ink, Offset(23f * s, 27f * s), Offset(34f * s, 16f * s), strokeWidth = 2.4f * s, cap = StrokeCap.Round)
            }
            "key" -> {
                // Ring bow, shaft, two teeth — the same drawing as flowerSvg("key") in
                // settings.js, so the AI providers badge reads as a key on both documents.
                drawCircle(ink, radius = 6.5f * s, center = Offset(31f * s, 18f * s), style = stroke)
                drawCircle(ink, radius = 1.9f * s, center = Offset(31f * s, 18f * s))
                drawLine(ink, Offset(26.4f * s, 22.6f * s), Offset(14f * s, 35f * s), strokeWidth = 2.6f * s, cap = StrokeCap.Round)
                drawLine(ink, Offset(18.5f * s, 30.5f * s), Offset(21.5f * s, 33.5f * s), strokeWidth = 2.6f * s, cap = StrokeCap.Round)
                drawLine(ink, Offset(14f * s, 35f * s), Offset(17f * s, 38f * s), strokeWidth = 2.6f * s, cap = StrokeCap.Round)
            }
            "sparkles", "star" -> {
                val cx = if (kind == "sparkles") 23f else 25f
                val star = Path().apply {
                    moveTo(cx * s, 13f * s); lineTo((cx + 3f) * s, 22f * s); lineTo((cx + 12f) * s, 25f * s)
                    lineTo((cx + 3f) * s, 28f * s); lineTo(cx * s, 37f * s); lineTo((cx - 3f) * s, 28f * s)
                    lineTo((cx - 12f) * s, 25f * s); lineTo((cx - 3f) * s, 22f * s); close()
                }
                drawPath(star, ink, style = stroke)
                if (kind == "sparkles") {
                    drawLine(ink, Offset(35f * s, 33f * s), Offset(35f * s, 41f * s), strokeWidth = 2.4f * s, cap = StrokeCap.Round)
                    drawLine(ink, Offset(31f * s, 37f * s), Offset(39f * s, 37f * s), strokeWidth = 2.4f * s, cap = StrokeCap.Round)
                }
            }
            "moon" -> {
                withTransform({ scale(s, s, Offset.Zero) }) { drawPath(settingsMoonPath, ink, style = Stroke(width = 2.6f, cap = StrokeCap.Round, join = StrokeJoin.Round)) }
            }
            "sun" -> {
                drawCircle(ink, radius = 5f * s, center = Offset(25f * s, 25f * s), style = stroke)
                listOf(
                    25f to 13f to (25f to 16f), 25f to 34f to (25f to 37f),
                    13f to 25f to (16f to 25f), 34f to 25f to (37f to 25f),
                    16.5f to 16.5f to (18.7f to 18.7f), 31.3f to 31.3f to (33.5f to 33.5f),
                    33.5f to 16.5f to (31.3f to 18.7f), 18.7f to 31.3f to (16.5f to 33.5f),
                ).forEach { (a, bPt) ->
                    drawLine(ink, Offset(a.first * s, a.second * s), Offset(bPt.first * s, bPt.second * s), strokeWidth = 2.4f * s, cap = StrokeCap.Round)
                }
            }
            "dawn" -> {
                drawLine(ink, Offset(15f * s, 31f * s), Offset(35f * s, 31f * s), strokeWidth = 2.5f * s, cap = StrokeCap.Round)
                drawArc(ink, startAngle = 180f, sweepAngle = 180f, useCenter = false, topLeft = Offset(19f * s, 25f * s), size = Size(12f * s, 12f * s), style = stroke)
                drawLine(ink, Offset(25f * s, 17f * s), Offset(25f * s, 21f * s), strokeWidth = 2.5f * s, cap = StrokeCap.Round)
                drawLine(ink, Offset(16f * s, 21f * s), Offset(19f * s, 24f * s), strokeWidth = 2.5f * s, cap = StrokeCap.Round)
                drawLine(ink, Offset(34f * s, 21f * s), Offset(31f * s, 24f * s), strokeWidth = 2.5f * s, cap = StrokeCap.Round)
            }
            "waves" -> {
                withTransform({ scale(s, s, Offset.Zero) }) { drawPath(settingsWavesPath, ink, style = Stroke(width = 2.6f, cap = StrokeCap.Round)) }
            }
            "pen" -> {
                val p = Path().apply {
                    moveTo(18f * s, 32f * s); lineTo(20f * s, 26f * s); lineTo(30f * s, 16f * s)
                    lineTo(34f * s, 20f * s); lineTo(24f * s, 30f * s); close()
                }
                drawPath(p, ink, style = stroke)
            }
            "tokenPhone" -> {
                drawRoundRect(ink, Offset(18f * s, 14f * s), Size(14f * s, 22f * s), CornerRadius(3f * s, 3f * s), style = stroke)
                drawLine(ink, Offset(23f * s, 31f * s), Offset(27f * s, 31f * s), strokeWidth = 2.4f * s, cap = StrokeCap.Round)
            }
            "chatCard" -> {
                drawRoundRect(ink, Offset(17f * s, 15f * s), Size(16f * s, 20f * s), CornerRadius(3f * s, 3f * s), style = stroke)
                drawLine(ink, Offset(21f * s, 22f * s), Offset(29f * s, 22f * s), strokeWidth = 2.4f * s, cap = StrokeCap.Round)
                drawLine(ink, Offset(21f * s, 28f * s), Offset(29f * s, 28f * s), strokeWidth = 2.4f * s, cap = StrokeCap.Round)
            }
            "desktop", "globe" -> {
                drawRoundRect(ink, Offset(15f * s, 16f * s), Size(20f * s, 14f * s), CornerRadius(2.5f * s, 2.5f * s), style = stroke)
                drawLine(ink, Offset(25f * s, 30f * s), Offset(25f * s, 35f * s), strokeWidth = 2.4f * s, cap = StrokeCap.Round)
                drawLine(ink, Offset(20f * s, 35f * s), Offset(30f * s, 35f * s), strokeWidth = 2.4f * s, cap = StrokeCap.Round)
            }
        }
    }
}

@Composable
fun BentoSettingsWatermark(
    kind: String,
    tint: Color = Color.White,
    alpha: Float = 0.20f,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier.alpha(alpha)) {
        val w = size.width
        val h = size.height
        val s = minOf(w, h) / 150f
        val st = Stroke(width = 2.5f * s, cap = StrokeCap.Round, join = StrokeJoin.Round)
        when (kind) {
            "dots" -> {
                for (row in 0..1) {
                    for (col in 0..4) {
                        drawCircle(tint, radius = 4.5f * s, center = Offset((18f + col * 24f) * s, (38f + row * 26f) * s))
                    }
                }
            }
            "sunRays" -> {
                val c = Offset(92f * s, 92f * s)
                drawCircle(tint, radius = 26f * s, center = c, style = st)
                for (deg in 0 until 360 step 45) {
                    val rad = Math.toRadians(deg.toDouble())
                    val cos = kotlin.math.cos(rad).toFloat()
                    val sin = kotlin.math.sin(rad).toFloat()
                    drawLine(tint, Offset(c.x + cos * 36f * s, c.y + sin * 36f * s), Offset(c.x + cos * 50f * s, c.y + sin * 50f * s), strokeWidth = 2.8f * s, cap = StrokeCap.Round)
                }
            }
            "sunriseArc" -> {
                drawLine(tint, Offset(18f * s, 120f * s), Offset(142f * s, 120f * s), strokeWidth = 2.8f * s, cap = StrokeCap.Round)
                drawArc(tint, 180f, 180f, false, Offset(32f * s, 72f * s), Size(96f * s, 96f * s), style = st)
                drawLine(tint, Offset(80f * s, 50f * s), Offset(80f * s, 62f * s), strokeWidth = 2.8f * s, cap = StrokeCap.Round)
            }
            "sonarRings" -> {
                val c = Offset(105f * s, 105f * s)
                listOf(22f, 40f, 58f).forEach { r -> drawCircle(tint, radius = r * s, center = c, style = st) }
            }
            "sliders" -> {
                listOf(42f to 44f, 68f to 96f, 94f to 62f).forEach { (y, kx) ->
                    drawLine(tint, Offset(20f * s, y * s), Offset(130f * s, y * s), strokeWidth = 2.8f * s, cap = StrokeCap.Round)
                    drawCircle(tint, radius = 7f * s, center = Offset(kx * s, y * s), style = st)
                }
            }
            "heroClock", "clock" -> {
                val c = Offset(92f * s, 84f * s)
                drawCircle(tint, radius = 54f * s, center = c, style = st)
                drawLine(tint, c, Offset(c.x, c.y - 32f * s), strokeWidth = 2.6f * s, cap = StrokeCap.Round)
                drawLine(tint, c, Offset(c.x + 22f * s, c.y + 14f * s), strokeWidth = 2.6f * s, cap = StrokeCap.Round)
            }
            "phone" -> {
                drawRoundRect(tint, Offset(52f * s, 18f * s), Size(74f * s, 126f * s), CornerRadius(16f * s, 16f * s), style = st)
                drawLine(tint, Offset(79f * s, 128f * s), Offset(99f * s, 128f * s), strokeWidth = 2.6f * s, cap = StrokeCap.Round)
            }
            "plane" -> {
                val p = Path().apply {
                    moveTo(136f * s, 26f * s); lineTo(28f * s, 74f * s); lineTo(72f * s, 90f * s)
                    lineTo(88f * s, 134f * s); close()
                }
                drawPath(p, tint, style = st)
                drawLine(tint, Offset(72f * s, 90f * s), Offset(136f * s, 26f * s), strokeWidth = 2.4f * s, cap = StrokeCap.Round)
            }
            "bubble" -> {
                val p = Path().apply {
                    moveTo(32f * s, 36f * s); lineTo(128f * s, 36f * s); lineTo(128f * s, 102f * s)
                    lineTo(74f * s, 102f * s); lineTo(46f * s, 124f * s); lineTo(46f * s, 102f * s)
                    lineTo(32f * s, 102f * s); close()
                }
                drawPath(p, tint, style = st)
            }
            "globe" -> {
                val c = Offset(86f * s, 86f * s)
                drawCircle(tint, radius = 50f * s, center = c, style = st)
                drawOval(tint, Offset(62f * s, 36f * s), Size(48f * s, 100f * s), style = st)
                drawLine(tint, Offset(36f * s, 86f * s), Offset(136f * s, 86f * s), strokeWidth = 2.4f * s)
            }
            "target" -> {
                val c = Offset(86f * s, 86f * s)
                listOf(50f, 30f, 10f).forEach { r -> drawCircle(tint, radius = r * s, center = c, style = st) }
            }
            "levels" -> {
                listOf(54f to 64f, 84f to 104f, 114f to 50f).forEach { (y, cx) ->
                    drawLine(tint, Offset(30f * s, y * s), Offset(130f * s, y * s), strokeWidth = 2.5f * s, cap = StrokeCap.Round)
                    drawCircle(tint, radius = 6f * s, center = Offset(cx * s, y * s), style = st)
                }
            }
            "journal" -> {
                drawRoundRect(tint, Offset(44f * s, 32f * s), Size(76f * s, 96f * s), CornerRadius(10f * s, 10f * s), style = st)
                listOf(58f to 104f, 78f to 104f, 98f to 88f).forEach { (y, x2) ->
                    drawLine(tint, Offset(60f * s, y * s), Offset(x2 * s, y * s), strokeWidth = 2.4f * s, cap = StrokeCap.Round)
                }
            }
            "news" -> {
                drawRoundRect(tint, Offset(34f * s, 42f * s), Size(96f * s, 80f * s), CornerRadius(10f * s, 10f * s), style = st)
                drawRoundRect(tint, Offset(48f * s, 56f * s), Size(32f * s, 26f * s), CornerRadius(4f * s, 4f * s), style = st)
                drawLine(tint, Offset(90f * s, 60f * s), Offset(116f * s, 60f * s), strokeWidth = 2.4f * s, cap = StrokeCap.Round)
                drawLine(tint, Offset(90f * s, 76f * s), Offset(116f * s, 76f * s), strokeWidth = 2.4f * s, cap = StrokeCap.Round)
                drawLine(tint, Offset(48f * s, 98f * s), Offset(116f * s, 98f * s), strokeWidth = 2.4f * s, cap = StrokeCap.Round)
            }
            "candles" -> {
                listOf(52f to (58f to 38f), 86f to (68f to 34f), 120f to (50f to 46f)).forEach { (x, box) ->
                    drawLine(tint, Offset(x * s, 36f * s), Offset(x * s, 122f * s), strokeWidth = 2.4f * s, cap = StrokeCap.Round)
                    drawRoundRect(tint, Offset((x - 8f) * s, box.first * s), Size(16f * s, box.second * s), CornerRadius(3f * s, 3f * s), style = st)
                }
            }
            else -> {
                val c = Offset(94f * s, 88f * s)
                drawCircle(tint, radius = 50f * s, center = c, style = st)
                drawCircle(tint, radius = 26f * s, center = c, style = st)
            }
        }
    }
}

private data class BentoThemeCardSpec(
    val mode: ThemeMode,
    val idx: String,
    val label: String,
    val start: Color,
    val end: Color,
    val ink: Color,
    val pill: Color,
    val badgeKind: String,
    val badgeFill: Color,
    val badgeInk: Color,
    val watermark: String,
    val watermarkTint: Color,
    val watermarkAlpha: Float,
)

private val BENTO_THEME_CARDS = listOf(
    BentoThemeCardSpec(
        mode = ThemeMode.NIGHT, idx = "01", label = "Night",
        start = Color(0xFF6B6F76), end = Color(0xFF4A4A66), ink = Color(0xFFF4F3F8),
        pill = Color(0xFFC9FF36), badgeKind = "moon", badgeFill = Color(0xFFC9FF36), badgeInk = Color(0xFF14131A),
        watermark = "dots", watermarkTint = Color(0xFFC9CEFF), watermarkAlpha = 0.30f,
    ),
    BentoThemeCardSpec(
        mode = ThemeMode.DAY, idx = "02", label = "Day",
        start = Color(0xFFF6F3EA), end = Color(0xFFD9D5C6), ink = Color(0xFF17161D),
        pill = Color(0xFF8FBF0F), badgeKind = "sun", badgeFill = Color(0xFF17161D), badgeInk = Color(0xFFB6E82A),
        watermark = "sunRays", watermarkTint = Color(0xFF4D6A00), watermarkAlpha = 0.22f,
    ),
    BentoThemeCardSpec(
        mode = ThemeMode.DAWN, idx = "03", label = "Dawn",
        start = Color(0xFF74492A), end = Color(0xFF3D1C24), ink = Color(0xFFFFF3E8),
        pill = Color(0xFFFFB54A), badgeKind = "dawn", badgeFill = Color(0xFFFFB08A), badgeInk = Color(0xFF3D1C14),
        watermark = "sunriseArc", watermarkTint = Color(0xFFFFB54A), watermarkAlpha = 0.34f,
    ),
    BentoThemeCardSpec(
        mode = ThemeMode.NAVY, idx = "04", label = "Navy",
        start = Color(0xFF2C5A70), end = Color(0xFF14204A), ink = Color(0xFFEEF6FF),
        pill = Color(0xFF52E0FF), badgeKind = "waves", badgeFill = Color(0xFFDBE7FF), badgeInk = Color(0xFF14204A),
        watermark = "sonarRings", watermarkTint = Color(0xFF52E0FF), watermarkAlpha = 0.30f,
    ),
    BentoThemeCardSpec(
        mode = ThemeMode.CUSTOM, idx = "05", label = "Custom",
        start = Color(0xFF57527A), end = Color(0xFF332A66), ink = Color(0xFFF3F0FF),
        pill = Color(0xFFA592FF), badgeKind = "pen", badgeFill = Color(0xFFB9A8FF), badgeInk = Color(0xFF221A4D),
        watermark = "sliders", watermarkTint = Color(0xFFC3B5FF), watermarkAlpha = 0.30f,
    ),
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
    val outerShape = RoundedCornerShape(37.dp)
    val cardShape = RoundedCornerShape(34.dp)
    Box(
        modifier
            .fillMaxWidth()
            .then(
                if (active) Modifier.border(3.dp, b.accent, outerShape).padding(3.dp)
                else Modifier,
            )
            .height(200.dp)
            .clip(cardShape)
            .background(
                Brush.linearGradient(
                    colors = listOf(spec.start, spec.end),
                    start = Offset(0f, 0f),
                    end = Offset(340f, 640f),
                ),
            )
            .clickable(onClick = onClick)
            .padding(20.dp),
    ) {
        BentoSettingsWatermark(
            kind = spec.watermark,
            tint = spec.watermarkTint,
            alpha = spec.watermarkAlpha,
            modifier = Modifier.size(112.dp).align(Alignment.BottomEnd),
        )
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top,
            ) {
                BentoSettingsFlowerBadge(
                    kind = spec.badgeKind,
                    fill = spec.badgeFill,
                    ink = spec.badgeInk,
                    size = 50.dp,
                )
                Text(
                    spec.idx,
                    fontFamily = Dossier.fonts.jetbrainsMono,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp,
                    letterSpacing = 3.sp,
                    color = spec.ink.copy(alpha = 0.86f),
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    Modifier
                        .width(56.dp)
                        .height(8.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(spec.pill),
                )
                Text(
                    spec.label,
                    fontFamily = Dossier.fonts.spaceGrotesk,
                    fontWeight = FontWeight.Bold,
                    fontSize = 26.sp,
                    letterSpacing = (-0.5).sp,
                    color = spec.ink,
                )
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
                if (selected) BentoTickMark(size = 22.dp)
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
    val outerShape = RoundedCornerShape(39.dp)
    val cardShape = RoundedCornerShape(36.dp)
    val cardBg = if (bento) Color(0xFF644DF4) else Color(0xFFFFFFFF)
    val cardInk = if (bento) Color(0xFFFFFFFF) else Color(0xFF17161D)
    val previewShape = RoundedCornerShape(if (bento) 16.dp else 4.dp)
    val tileShape = RoundedCornerShape(if (bento) 14.dp else 4.dp)

    Column(
        modifier
            .fillMaxWidth()
            .then(
                if (selected) Modifier.border(3.dp, b.accent, outerShape).padding(3.dp)
                else Modifier,
            )
            .defaultMinSize(minHeight = 236.dp)
            .clip(cardShape)
            .background(cardBg)
            .clickable(onClick = onClick)
            .padding(start = 14.dp, top = 18.dp, end = 14.dp, bottom = 22.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .height(126.dp)
                .clip(previewShape)
                .background(if (bento) Color(0xFFF0EFE8) else Color(0xFF19181B))
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(
                    Modifier
                        .size(9.dp)
                        .clip(CircleShape)
                        .background(if (bento) Color(0xFFB4DA1F) else Color(0xFFD4604F)),
                )
                Box(
                    Modifier
                        .width(44.dp)
                        .height(6.dp)
                        .clip(CircleShape)
                        .background(if (bento) Color(0xFFFFFFFF) else Color(0xFF9B999C)),
                )
            }
            Row(
                Modifier.weight(1f).fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(
                    Modifier
                        .weight(1.42f)
                        .fillMaxHeight()
                        .clip(tileShape)
                        .background(if (bento) Color(0xFF644DF4) else Color(0xFF3A3537)),
                )
                Column(
                    Modifier.weight(1f).fillMaxHeight(),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(
                        Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .clip(tileShape)
                            .background(if (bento) Color(0xFFB4DA1F) else Color(0xFF684642)),
                    )
                    Box(
                        Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .clip(tileShape)
                            .background(if (bento) Color(0xFF126156) else Color(0xFF3A3537)),
                    )
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        Text(
            label,
            fontFamily = Dossier.fonts.spaceGrotesk,
            fontWeight = FontWeight.Bold,
            fontSize = 28.sp,
            letterSpacing = (-0.5).sp,
            color = cardInk,
            maxLines = 1,
        )
    }
}

/* ------------------------------------------------------------ empty state */

@Composable
fun BentoEmptyState(title: String, text: String?, modifier: Modifier = Modifier, action: @Composable () -> Unit = {}) {
    val b = Dossier.bento
    Column(
        modifier.fillMaxWidth().padding(vertical = 34.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // One box, one mark, two satellites — everything inside its frame.
        Box(Modifier.size(172.dp), contentAlignment = Alignment.Center) {
            BentoFlowerMark(size = 116.dp, color = b.violet, glyphIcon = "bell", glyphColor = b.accent)
            BentoFlowerMark(
                Modifier.align(Alignment.TopEnd).size(40.dp),
                size = 40.dp,
                color = b.accent,
                glyphColor = b.onAccent,
            )
            BentoFlowerMark(
                Modifier.align(Alignment.BottomStart).size(26.dp),
                size = 26.dp,
                color = b.rose,
                glyphColor = b.onRose,
            )
        }
        BentoTitle(title, fontSize = 22.sp)
        if (!text.isNullOrBlank()) BentoHint(text)
        action()
    }
}
