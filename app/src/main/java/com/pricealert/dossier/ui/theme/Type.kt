@file:OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)

package com.pricealert.dossier.ui.theme

import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import com.pricealert.dossier.R

/**
 * The website loads Inter, Space Grotesk, Fraunces, JetBrains Mono,
 * Vazirmatn and Noto Sans Old Turkic. The same TTFs are bundled here
 * (variable fonts, weights selected through FontVariation on API 26+).
 */
@OptIn(ExperimentalTextApi::class)
object AppFonts {
    val inter = FontFamily(
        Font(R.font.inter_variable, FontWeight.Normal,
            variationSettings = FontVariation.Settings(FontVariation.weight(400))),
        Font(R.font.inter_variable, FontWeight.Medium,
            variationSettings = FontVariation.Settings(FontVariation.weight(500))),
    )

    val spaceGrotesk = FontFamily(
        Font(R.font.space_grotesk_variable, FontWeight.Medium,
            variationSettings = FontVariation.Settings(FontVariation.weight(500))),
        Font(R.font.space_grotesk_variable, FontWeight.SemiBold,
            variationSettings = FontVariation.Settings(FontVariation.weight(600))),
        Font(R.font.space_grotesk_variable, FontWeight.Bold,
            variationSettings = FontVariation.Settings(FontVariation.weight(700))),
    )

    val fraunces = FontFamily(
        Font(R.font.fraunces_variable, FontWeight.Normal,
            variationSettings = FontVariation.Settings(FontVariation.weight(400))),
        Font(R.font.fraunces_variable, FontWeight.Medium,
            variationSettings = FontVariation.Settings(FontVariation.weight(500))),
        Font(R.font.fraunces_variable, FontWeight.SemiBold,
            variationSettings = FontVariation.Settings(FontVariation.weight(600))),
        Font(R.font.fraunces_variable, FontWeight.Bold,
            variationSettings = FontVariation.Settings(FontVariation.weight(700))),
    )

    val jetbrainsMono = FontFamily(
        Font(R.font.jetbrains_mono_variable, FontWeight.Normal,
            variationSettings = FontVariation.Settings(FontVariation.weight(400))),
        Font(R.font.jetbrains_mono_variable, FontWeight.Medium,
            variationSettings = FontVariation.Settings(FontVariation.weight(500))),
    )

    /** Persian/Arabic script for journal notes and Persian trade fields. */
    val vazirmatn = FontFamily(
        Font(R.font.vazirmatn_variable, FontWeight.Normal,
            variationSettings = FontVariation.Settings(FontVariation.weight(400))),
        Font(R.font.vazirmatn_variable, FontWeight.Medium,
            variationSettings = FontVariation.Settings(FontVariation.weight(500))),
        Font(R.font.vazirmatn_variable, FontWeight.SemiBold,
            variationSettings = FontVariation.Settings(FontVariation.weight(600))),
        Font(R.font.vazirmatn_variable, FontWeight.Bold,
            variationSettings = FontVariation.Settings(FontVariation.weight(700))),
    )

    val orkhon = FontFamily(Font(R.font.noto_sans_old_turkic))
}

/**
 * The named faces the screens ask for. Classic keeps Fraunces and the Orkhon
 * rune font; Bento swaps both for its own geometric / mono voices, so a nested
 * heading or rune cannot drag the serif/Old-Turkic look into a tile screen.
 */
data class AppFontFaces(
    val inter: FontFamily,
    val spaceGrotesk: FontFamily,
    val fraunces: FontFamily,
    val jetbrainsMono: FontFamily,
    val vazirmatn: FontFamily,
    val orkhon: FontFamily,
)

val ClassicFonts = AppFontFaces(
    inter = AppFonts.inter,
    spaceGrotesk = AppFonts.spaceGrotesk,
    fraunces = AppFonts.fraunces,
    jetbrainsMono = AppFonts.jetbrainsMono,
    vazirmatn = AppFonts.vazirmatn,
    orkhon = AppFonts.orkhon,
)

val BentoFonts = ClassicFonts.copy(
    fraunces = AppFonts.spaceGrotesk,
    orkhon = AppFonts.jetbrainsMono,
)
