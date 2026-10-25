package com.pricealert.dossier.ui.theme

import androidx.compose.ui.graphics.Color

/** Palettes mirror the website's :root / theme.css custom properties 1:1. */
data class DossierColors(
    val bg: Color,
    val panel: Color,
    val panel2: Color,
    val bone: Color,
    val muted: Color,
    val dim: Color,
    val red: Color,
    val up: Color,
    val line: Color,
    val lineStrong: Color,
    val lineMid: Color,
    val lineFaint: Color,
    val grainAlpha: Float,
    val dark: Boolean,
)

val NightPalette = DossierColors(
    bg = Color(0xFF0A0A0A),
    panel = Color(0xFF101010),
    panel2 = Color(0xFF141414),
    bone = Color(0xFFE9E4D6),
    muted = Color(0xFF8B877B),
    dim = Color(0xFF5B584F),
    red = Color(0xFFD13B2F),
    up = Color(0xFF3BC47A),
    line = Color(0x24E9E4D6),
    lineStrong = Color(0x4DE9E4D6),
    lineMid = Color(0x2EE9E4D6),
    lineFaint = Color(0x14E9E4D6),
    grainAlpha = 0.05f,
    dark = true,
)

val DayPalette = DossierColors(
    bg = Color(0xFFF5F1E8),
    panel = Color(0xFFFFFFFF),
    panel2 = Color(0xFFFBFAF6),
    bone = Color(0xFF141413),
    muted = Color(0xFF7A756A),
    dim = Color(0xFFA8A49A),
    red = Color(0xFFC0392B),
    up = Color(0xFF1A9E5E),
    line = Color(0x1A141413),
    lineStrong = Color(0x38141413),
    lineMid = Color(0x24141413),
    lineFaint = Color(0x12141413),
    grainAlpha = 0.035f,
    dark = false,
)

val DawnPalette = DossierColors(
    bg = Color(0xFF121614),
    panel = Color(0xFF1A211E),
    panel2 = Color(0xFF1F2B26),
    bone = Color(0xFFE8E0C7),
    muted = Color(0xFF9AB0A8),
    dim = Color(0xFF6B7A74),
    red = Color(0xFFE67E22),
    up = Color(0xFF2ECC71),
    line = Color(0x21E8E0C7),
    lineStrong = Color(0x47E8E0C7),
    lineMid = Color(0x2EE8E0C7),
    lineFaint = Color(0x14E8E0C7),
    grainAlpha = 0.045f,
    dark = true,
)

enum class ThemeMode { NIGHT, DAY, DAWN }
