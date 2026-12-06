package com.pricealert.dossier.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pricealert.dossier.ui.i18n.AppLanguage
import com.pricealert.dossier.ui.i18n.LocalAppLanguage
import androidx.compose.ui.text.style.LineBreak

val LocalDossier = staticCompositionLocalOf { NightPalette }
/** True while the second UI's shell and shared components are on screen. */
val LocalBentoMode = staticCompositionLocalOf { false }
val LocalBentoColors = staticCompositionLocalOf { BentoNight }

/** Material3 dialogs, cards and menus also answer the second UI. */
private val BentoMaterialShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(16.dp),
    medium = RoundedCornerShape(22.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

/** One radius in dp, scaled up to the kit's tile language in Bento mode. */
private fun bentoRadius(base: Dp): Dp = when {
    base <= 0.dp -> 0.dp
    base >= 999.dp -> 999.dp
    base >= 28.dp -> 28.dp
    else -> (base * 3f).coerceAtLeast(14.dp).coerceAtMost(28.dp)
}

/**
 * Every nested panel, chip, sheet, chart control and dialog calls this instead
 * of `RoundedCornerShape` directly. Classic gets the exact radius it asked for;
 * Bento gets a rounded tile/pill radius. Pills (`999.dp`) stay pills.
 */
@Composable
fun Dossier.corner(size: Dp): RoundedCornerShape {
    val radius = if (LocalBentoMode.current) bentoRadius(size) else size
    return RoundedCornerShape(radius)
}

/** Asymmetric corners (settings pane cards) get the same treatment. */
@Composable
fun Dossier.corners(
    topStart: Dp = 0.dp,
    topEnd: Dp = 0.dp,
    bottomEnd: Dp = 0.dp,
    bottomStart: Dp = 0.dp,
): RoundedCornerShape {
    if (!LocalBentoMode.current) {
        return RoundedCornerShape(topStart, topEnd, bottomEnd, bottomStart)
    }
    return RoundedCornerShape(
        topStart = bentoRadius(topStart),
        topEnd = bentoRadius(topEnd),
        bottomEnd = bentoRadius(bottomEnd),
        bottomStart = bentoRadius(bottomStart),
    )
}

@Composable
fun PriceAlertTheme(
    mode: ThemeMode,
    uiStyle: UiStyle = UiStyle.BENTO,
    language: AppLanguage = AppLanguage.EN,
    customBackground: String = "",
    customFilled: String = "",
    content: @Composable () -> Unit,
) {
    val bento = bentoPalette(mode, customBackground, customFilled)
    val classicPalette = when (mode) {
        ThemeMode.NIGHT -> NightPalette
        ThemeMode.DAY -> DayPalette
        ThemeMode.DAWN -> DawnPalette
        ThemeMode.NAVY -> NavyPalette
        ThemeMode.CUSTOM -> customPalette(customBackground, customFilled) ?: NightPalette
    }
    val palette = if (uiStyle == UiStyle.BENTO) bentoDossierColors(bento) else classicPalette
    val scheme = if (palette.dark) {
        darkColorScheme(
            primary = palette.filled,
            onPrimary = palette.onFilled,
            secondary = palette.accent,
            onSecondary = palette.onAccent,
            background = palette.bg,
            onBackground = palette.bone,
            surface = palette.panel,
            onSurface = palette.bone,
            surfaceVariant = palette.panel2,
            onSurfaceVariant = palette.muted,
            outline = palette.lineStrong,
            error = palette.red,
            onError = palette.onDanger,
        )
    } else {
        lightColorScheme(
            primary = palette.filled,
            onPrimary = palette.onFilled,
            secondary = palette.accent,
            onSecondary = palette.onAccent,
            background = palette.bg,
            onBackground = palette.bone,
            surface = palette.panel,
            onSurface = palette.bone,
            surfaceVariant = palette.panel2,
            onSurfaceVariant = palette.muted,
            outline = palette.lineStrong,
            error = palette.red,
            onError = palette.onDanger,
        )
    }
    val bodyFont = AppFonts.inter
    val titleFont = AppFonts.spaceGrotesk
    val labelFont = AppFonts.jetbrainsMono
    val typography = Typography(
        bodyLarge = TextStyle(fontFamily = bodyFont, fontSize = 15.sp, lineHeight = 22.sp),
        bodyMedium = TextStyle(fontFamily = bodyFont, fontSize = 13.sp, lineHeight = 19.sp),
        titleLarge = TextStyle(fontFamily = titleFont, fontSize = 22.sp, lineHeight = 28.sp),
        titleMedium = TextStyle(fontFamily = titleFont, fontSize = 17.sp, lineHeight = 23.sp),
        labelSmall = TextStyle(
            fontFamily = labelFont,
            fontSize = 10.5.sp,
            lineHeight = 15.sp,
            lineBreak = LineBreak.Simple,
        ),
        labelMedium = TextStyle(fontFamily = labelFont, fontSize = 12.sp, lineHeight = 17.sp),
    )
    CompositionLocalProvider(
        LocalContentColor provides palette.bone,
        LocalDossier provides classicPalette,
        LocalBentoMode provides (uiStyle == UiStyle.BENTO),
        LocalBentoColors provides bento,
        LocalAppLanguage provides language,
        LocalLayoutDirection provides language.layoutDirection,
    ) {
        MaterialTheme(
            colorScheme = scheme,
            typography = typography,
            shapes = if (uiStyle == UiStyle.BENTO) BentoMaterialShapes else Shapes(),
            content = content,
        )
    }
}

object Dossier {
    /** Classic palette, or the Bento bridge when the second UI is active. */
    val colors: DossierColors
        @Composable get() = if (LocalBentoMode.current) bentoDossierColors(LocalBentoColors.current) else LocalDossier.current
    /** The full tile palette, used only by Bento's own composables. */
    val bento: BentoColors
        @Composable get() = LocalBentoColors.current
    val bentoMode: Boolean
        @Composable get() = LocalBentoMode.current
    /** The same six names, but Bento substitutes its own display / rune faces. */
    val fonts: AppFontFaces
        @Composable get() = if (LocalBentoMode.current) BentoFonts else ClassicFonts
}
