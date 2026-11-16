package com.pricealert.dossier.ui.components
import com.pricealert.dossier.ui.theme.corner

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pricealert.dossier.ui.i18n.Text
import com.pricealert.dossier.ui.theme.Dossier
import com.pricealert.dossier.ui.theme.ThemeMode
import com.pricealert.dossier.ui.theme.UiStyle
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * The phone's Bento kit — a real second design system, not a recolour.
 *
 * Scalloped flower marks, 28dp tiles with clipped blob art, pill controls,
 * oversized Space Grotesk values and tracked mono labels are composed here once,
 * then shared by the Bento shell, the destination sheet and the Settings cards.
 * Classic never reads these composables; it keeps its hairline dossier cards.
 */

data class BentoNavItem(val route: String, val label: String, val icon: String)

enum class BentoTone { SURFACE, VIOLET, ACTION, TEAL, PLUM, NAVY, ROSE }

/** Text inside a coloured tile uses that tile's own ink, not the page ink. */
val LocalBentoContent = staticCompositionLocalOf<Color?> { null }

@Composable
private fun bentoContentColor(): Color = LocalBentoContent.current ?: Dossier.bento.ink

@Composable
fun BentoFlower(
    modifier: Modifier = Modifier,
    color: Color = Dossier.bento.action,
    glyph: String? = null,
    glyphColor: Color? = null,
) {
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.matchParentSize()) {
            val r = size.minDimension / 2f
            val petal = r * 0.28f
            val ring = r * 0.72f
            for (i in 0 until 12) {
                val a = i * (2f * PI.toFloat() / 12f)
                drawCircle(
                    color = color,
                    radius = petal,
                    center = center + Offset(cos(a) * ring, sin(a) * ring),
                )
            }
            drawCircle(color = color, radius = r * 0.68f, center = center)
        }
        if (glyph != null) {
            // The flower defaults to the action voice, so an unspecified glyph
            // must use that voice's contrast ink — page ink disappears on a
            // lime/cyan/amber flower in the light themes.
            LineIcon(glyph, size = 18.dp, tint = glyphColor ?: Dossier.bento.onAccent)
        }
    }
}

@Composable
fun BentoTile(
    modifier: Modifier = Modifier,
    tone: BentoTone = BentoTone.SURFACE,
    selected: Boolean = false,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val b = Dossier.bento
    val bg = when (tone) {
        BentoTone.SURFACE -> b.surface
        BentoTone.VIOLET -> b.violet
        BentoTone.ACTION -> b.action
        BentoTone.TEAL -> b.teal
        BentoTone.PLUM -> b.plum
        BentoTone.NAVY -> b.navyTile
        BentoTone.ROSE -> b.rose
    }
    val fg = when (tone) {
        BentoTone.ACTION -> b.onAction
        BentoTone.VIOLET -> b.onViolet
        BentoTone.TEAL, BentoTone.PLUM, BentoTone.NAVY, BentoTone.ROSE -> Color.White
        BentoTone.SURFACE -> b.ink
    }
    Box(
        modifier
            .clip(Dossier.corner(28.dp))
            .background(bg)
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = if (selected) b.action else b.hairline,
                shape = Dossier.corner(28.dp),
            )
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
    ) {
        // The clipped organic blob that every large kit tile carries.
        Canvas(Modifier.matchParentSize()) {
            drawCircle(
                color = fg.copy(alpha = 0.07f),
                radius = size.minDimension * 0.42f,
                center = Offset(size.width * 0.88f, size.height * 0.12f),
            )
        }
        CompositionLocalProvider(LocalBentoContent provides fg) {
            Column(Modifier.padding(19.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                content()
            }
        }
    }
}

@Composable
fun BentoLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text.uppercase(),
        modifier = modifier,
        fontFamily = Dossier.fonts.jetbrainsMono,
        fontSize = 10.sp,
        letterSpacing = 2.sp,
        color = bentoContentColor().copy(alpha = 0.62f),
    )
}

@Composable
fun BentoTitle(text: String, modifier: Modifier = Modifier, fontSize: TextUnit = 34.sp) {
    Text(
        text,
        modifier = modifier,
        fontFamily = Dossier.fonts.spaceGrotesk,
        fontWeight = FontWeight.Bold,
        fontSize = fontSize,
        color = bentoContentColor(),
    )
}

@Composable
fun BentoValue(text: String, modifier: Modifier = Modifier, fontSize: TextUnit = 38.sp) {
    Text(
        text,
        modifier = modifier,
        fontFamily = Dossier.fonts.spaceGrotesk,
        fontWeight = FontWeight.Bold,
        fontSize = fontSize,
        color = bentoContentColor(),
    )
}

@Composable
fun BentoHint(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier = modifier,
        fontFamily = Dossier.fonts.inter,
        fontSize = 13.sp,
        lineHeight = 19.sp,
        color = bentoContentColor().copy(alpha = 0.72f),
    )
}

@Composable
fun BentoChip(text: String, active: Boolean = false, onClick: () -> Unit = {}) {
    val b = Dossier.bento
    Row(
        Modifier
            .clip(Dossier.corner(999.dp))
            .background(if (active) b.action else b.surface)
            .border(1.dp, if (active) b.action else b.hairline, Dossier.corner(999.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text,
            fontFamily = Dossier.fonts.spaceGrotesk,
            fontWeight = FontWeight.Bold,
            fontSize = 12.sp,
            color = if (active) b.onAction else bentoContentColor(),
        )
    }
}

@Composable
fun BentoCircleButton(icon: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val b = Dossier.bento
    Box(
        modifier
            .size(54.dp)
            .clip(CircleShape)
            .background(b.surface)
            .border(1.dp, b.hairline, CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        LineIcon(icon, size = 20.dp, tint = b.ink)
    }
}

@Composable
fun BentoHeader(subtitle: String, onMenu: () -> Unit) {
    val b = Dossier.bento
    Row(
        Modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.statusBars)
            .padding(horizontal = 22.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BentoCircleButton("menu", onMenu)
        Spacer(Modifier.width(13.dp))
        BentoFlower(Modifier.size(48.dp), glyph = "sparkles", glyphColor = b.onAction)
        Spacer(Modifier.width(13.dp))
        Column {
            Text(
                "Yildirim",
                fontFamily = Dossier.fonts.spaceGrotesk,
                fontWeight = FontWeight.Bold,
                fontSize = 23.sp,
                color = b.ink,
            )
            Text(
                subtitle.uppercase(),
                fontFamily = Dossier.fonts.jetbrainsMono,
                fontSize = 9.sp,
                letterSpacing = 2.sp,
                color = b.inkDim,
                maxLines = 1,
            )
        }
    }
}

@Composable
fun BentoFloatingNav(
    items: List<BentoNavItem>,
    currentRoute: String,
    onSelect: (String) -> Unit,
    onMore: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val b = Dossier.bento
    Row(
        modifier
            .fillMaxWidth()
            .clip(Dossier.corner(999.dp))
            .background(b.surface)
            .border(1.dp, b.hairline, Dossier.corner(999.dp))
            .padding(8.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items.forEach { item ->
            val active = currentRoute == item.route || currentRoute.startsWith("${item.route}/")
            Row(
                Modifier
                    .weight(1f)
                    .clip(Dossier.corner(999.dp))
                    .background(if (active) b.action else Color.Transparent)
                    .clickable { onSelect(item.route) }
                    .padding(vertical = 12.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LineIcon(item.icon, size = 18.dp, tint = if (active) b.onAction else b.inkDim)
                if (active) {
                    Spacer(Modifier.width(6.dp))
                    Text(
                        item.label,
                        fontFamily = Dossier.fonts.spaceGrotesk,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        color = b.onAction,
                        maxLines = 1,
                    )
                }
            }
        }
        Box(
            Modifier
                .weight(1f)
                .clip(Dossier.corner(999.dp))
                .clickable(onClick = onMore)
                .padding(vertical = 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            LineIcon("menu", size = 18.dp, tint = b.inkDim)
        }
    }
}

@Composable
fun RowScope.BentoUiStyleCard(
    label: String,
    hint: String,
    selected: Boolean,
    onClick: () -> Unit,
    bento: Boolean,
) {
    val b = Dossier.bento
    BentoTile(
        Modifier.weight(1f),
        tone = if (bento) BentoTone.VIOLET else BentoTone.SURFACE,
        selected = selected,
        onClick = onClick,
    ) {
        BentoFlower(
            Modifier.size(44.dp),
            color = if (bento) b.action else b.inkDim,
            glyph = if (bento) "sparkles" else "columns",
            glyphColor = if (bento) b.onAction else b.ink,
        )
        BentoValue(label, fontSize = 18.sp)
        BentoHint(hint)
    }
}

@Composable
fun BentoThemeSwatches(active: ThemeMode, onTheme: (ThemeMode) -> Unit) {
    val b = Dossier.bento
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        ThemeMode.entries.forEach { mode ->
            val swatch = when (mode) {
                ThemeMode.NIGHT -> Color(0xFF16131F)
                ThemeMode.DAY -> Color(0xFFF4F3EC)
                ThemeMode.DAWN -> Color(0xFFFFD9C2)
                ThemeMode.NAVY -> Color(0xFF152B4A)
                ThemeMode.CUSTOM -> b.action
            }
            Column(
                Modifier
                    .weight(1f)
                    .clip(Dossier.corner(18.dp))
                    .background(if (active == mode) b.surface2 else Color.Transparent)
                    .border(
                        width = if (active == mode) 2.dp else 1.dp,
                        color = if (active == mode) b.action else b.hairline,
                        shape = Dossier.corner(18.dp),
                    )
                    .clickable { onTheme(mode) }
                    .padding(vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(swatch)
                        .border(1.dp, b.hairline, CircleShape),
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    mode.name.lowercase().replaceFirstChar { it.uppercase() },
                    fontFamily = Dossier.fonts.jetbrainsMono,
                    fontSize = 9.sp,
                    color = bentoContentColor(),
                )
            }
        }
    }
}

@Composable
fun BentoMoreSheet(
    open: Boolean,
    items: List<BentoNavItem>,
    currentRoute: String,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit,
    themeMode: ThemeMode,
    onTheme: (ThemeMode) -> Unit,
    uiStyle: UiStyle,
    onUiStyle: (UiStyle) -> Unit,
) {
    if (!open) return
    val b = Dossier.bento
    Box(
        Modifier
            .fillMaxSize()
            .background(b.page.copy(alpha = 0.72f))
            .clickable(onClick = onDismiss),
    ) {
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .clip(Dossier.corner(32.dp))
                .background(b.surface)
                .clickable { }
                .padding(22.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            Box(
                Modifier
                    .width(44.dp)
                    .height(5.dp)
                    .clip(Dossier.corner(99.dp))
                    .background(b.hairline)
                    .align(Alignment.CenterHorizontally),
            )
            Spacer(Modifier.height(16.dp))
            BentoTitle("Every destination", fontSize = 28.sp)
            BentoHint("Ten places, one phone. Both UIs stay available.")
            Spacer(Modifier.height(16.dp))
            items.chunked(2).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    row.forEach { item ->
                        val active = currentRoute == item.route || currentRoute.startsWith("${item.route}/")
                        BentoTile(
                            Modifier.weight(1f),
                            tone = if (active) BentoTone.ACTION else BentoTone.SURFACE,
                            onClick = { onSelect(item.route); onDismiss() },
                        ) {
                            BentoFlower(
                                Modifier.size(38.dp),
                                color = if (active) b.onAction else b.violet,
                                glyph = item.icon,
                                glyphColor = if (active) b.action else b.onViolet,
                            )
                            BentoValue(item.label, fontSize = 18.sp)
                        }
                    }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
                Spacer(Modifier.height(12.dp))
            }
            BentoLabel("Interface style")
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                BentoUiStyleCard("Classic", "Original dossier", uiStyle == UiStyle.CLASSIC, { onUiStyle(UiStyle.CLASSIC) }, bento = false)
                BentoUiStyleCard("Bento", "Tiles & flowers", uiStyle == UiStyle.BENTO, { onUiStyle(UiStyle.BENTO) }, bento = true)
            }
            Spacer(Modifier.height(16.dp))
            BentoLabel("Theme · each style keeps its own")
            BentoThemeSwatches(themeMode, onTheme)
            Spacer(Modifier.height(24.dp))
        }
    }
}
