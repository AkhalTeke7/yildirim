package com.pricealert.dossier.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.unit.sp

val LocalDossier = staticCompositionLocalOf { NightPalette }

@Composable
fun PriceAlertTheme(
    mode: ThemeMode,
    content: @Composable () -> Unit,
) {
    val palette = when (mode) {
        ThemeMode.NIGHT -> NightPalette
        ThemeMode.DAY -> DayPalette
        ThemeMode.DAWN -> DawnPalette
        ThemeMode.NAVY -> NavyPalette
    }
    val scheme = if (palette.dark) {
        darkColorScheme(
            primary = palette.filled,
            onPrimary = palette.onFilled,
            secondary = palette.accent,
            background = palette.bg,
            onBackground = palette.bone,
            surface = palette.panel,
            onSurface = palette.bone,
            surfaceVariant = palette.panel2,
            onSurfaceVariant = palette.muted,
            outline = palette.lineStrong,
            error = palette.red,
        )
    } else {
        lightColorScheme(
            primary = palette.filled,
            onPrimary = palette.onFilled,
            secondary = palette.accent,
            background = palette.bg,
            onBackground = palette.bone,
            surface = palette.panel,
            onSurface = palette.bone,
            surfaceVariant = palette.panel2,
            onSurfaceVariant = palette.muted,
            outline = palette.lineStrong,
            error = palette.red,
        )
    }
    val typography = Typography(
        bodyLarge = TextStyle(fontFamily = AppFonts.inter, fontSize = 15.sp, lineHeight = 22.sp),
        bodyMedium = TextStyle(fontFamily = AppFonts.inter, fontSize = 13.sp, lineHeight = 19.sp),
        titleLarge = TextStyle(fontFamily = AppFonts.spaceGrotesk, fontSize = 22.sp, lineHeight = 28.sp),
        titleMedium = TextStyle(fontFamily = AppFonts.spaceGrotesk, fontSize = 17.sp, lineHeight = 23.sp),
        labelSmall = TextStyle(
            fontFamily = AppFonts.jetbrainsMono,
            fontSize = 10.5.sp,
            lineHeight = 15.sp,
            lineBreak = LineBreak.Simple,
        ),
        labelMedium = TextStyle(fontFamily = AppFonts.jetbrainsMono, fontSize = 12.sp, lineHeight = 17.sp),
    )
    CompositionLocalProvider(LocalDossier provides palette) {
        MaterialTheme(
            colorScheme = scheme,
            typography = typography,
            content = content,
        )
    }
}

object Dossier {
    val colors: DossierColors
        @Composable get() = LocalDossier.current
    val fonts
        @Composable get() = AppFonts
}
