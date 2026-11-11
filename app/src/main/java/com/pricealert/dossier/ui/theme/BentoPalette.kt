package com.pricealert.dossier.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * The second UI's own palette axis. Classic keeps the phone's `ThemeMode`; Bento
 * maps the SAME five modes to the kit's violet / lime / teal / plum / navy tile
 * voices. Both styles therefore have themes, but a Bento Night is not a Classic
 * Night with a different name: the page, the tiles and the action colour are all
 * drawn from this palette instead.
 */
enum class UiStyle { CLASSIC, BENTO }

data class BentoColors(
    val page: Color,
    val surface: Color,
    val surface2: Color,
    val ink: Color,
    val inkSoft: Color,
    val inkDim: Color,
    val violet: Color,
    val action: Color,
    val teal: Color,
    val plum: Color,
    val navyTile: Color,
    val rose: Color,
    val hairline: Color,
    val onAction: Color,
    val onViolet: Color,
    val dark: Boolean,
)

val BentoNight = BentoColors(
    page = Color(0xFF16131F),
    surface = Color(0xFF211D2B),
    surface2 = Color(0xFF2A2536),
    ink = Color(0xFFF5F2FF),
    inkSoft = Color(0xFFC9C3D8),
    inkDim = Color(0xFF8A839C),
    violet = Color(0xFF6C4DF6),
    action = Color(0xFFC9FF36),
    teal = Color(0xFF0E6B5C),
    plum = Color(0xFF7A2B4E),
    navyTile = Color(0xFF15305A),
    rose = Color(0xFFFF5F7E),
    hairline = Color(0x33F5F2FF),
    onAction = Color(0xFF16131F),
    onViolet = Color(0xFFFFFFFF),
    dark = true,
)

val BentoDay = BentoColors(
    page = Color(0xFFF4F3EC),
    surface = Color(0xFFFFFFFF),
    surface2 = Color(0xFFEDEBE2),
    ink = Color(0xFF14121C),
    inkSoft = Color(0xFF5B5666),
    inkDim = Color(0xFF8B8694),
    violet = Color(0xFF8B6CF6),
    action = Color(0xFFB7E600),
    teal = Color(0xFF0E6B5C),
    plum = Color(0xFF7A2B4E),
    navyTile = Color(0xFF15305A),
    rose = Color(0xFFE84B6B),
    hairline = Color(0x1A14121C),
    onAction = Color(0xFF14121C),
    onViolet = Color(0xFFFFFFFF),
    dark = false,
)

val BentoDawn = BentoColors(
    page = Color(0xFFFFD9C2),
    surface = Color(0xFFFFE9DA),
    surface2 = Color(0xFFFFC9AE),
    ink = Color(0xFF2A1414),
    inkSoft = Color(0xFF6E4238),
    inkDim = Color(0xFF9A6A5C),
    violet = Color(0xFF8B5CF6),
    action = Color(0xFFC9FF36),
    teal = Color(0xFF0E6B5C),
    plum = Color(0xFF7A2B4E),
    navyTile = Color(0xFF15305A),
    rose = Color(0xFFFF3B5C),
    hairline = Color(0x262A1414),
    onAction = Color(0xFF2A1414),
    onViolet = Color(0xFFFFFFFF),
    dark = false,
)

val BentoNavy = BentoColors(
    page = Color(0xFF152B4A),
    surface = Color(0xFF1D3A60),
    surface2 = Color(0xFF274A76),
    ink = Color(0xFFEAF4FF),
    inkSoft = Color(0xFFB8CDE6),
    inkDim = Color(0xFF7E9CC0),
    violet = Color(0xFF8AA8FF),
    action = Color(0xFFA8D6FF),
    teal = Color(0xFF0E6B5C),
    plum = Color(0xFF7A2B4E),
    navyTile = Color(0xFF103A63),
    rose = Color(0xFFFF807A),
    hairline = Color(0x33EAF4FF),
    onAction = Color(0xFF152B4A),
    onViolet = Color(0xFF071725),
    dark = true,
)

/** The same five named themes as Classic, in Bento's own colour language. */
fun bentoPalette(mode: ThemeMode, backgroundHex: String, filledHex: String): BentoColors = when (mode) {
    ThemeMode.NIGHT -> BentoNight
    ThemeMode.DAY -> BentoDay
    ThemeMode.DAWN -> BentoDawn
    ThemeMode.NAVY -> BentoNavy
    ThemeMode.CUSTOM -> bentoCustom(backgroundHex, filledHex) ?: BentoNight
}

/**
 * A custom Bento theme is still two colours: the page and the filled action.
 * Everything else is derived, with the same contrast arithmetic as the web
 * `js/bento/theme.js`, so a label can never disappear into its own button.
 */
private fun bentoCustom(backgroundHex: String, filledHex: String): BentoColors? {
    val page = parseHexColor(backgroundHex) ?: return null
    val action = parseHexColor(filledHex) ?: return null
    val dark = wcagLuminance(page) <= 0.5f
    val ink = bestInk(page, Color(0xFFF5F2FF), Color(0xFF14121C))
    val onAction = bestInk(action, Color.White, Color(0xFF14121C))
    val violet = mix(action, page, 0.42f)
    val surface = mix(page, ink, if (dark) 0.08f else 0.05f)
    val surface2 = mix(page, ink, if (dark) 0.14f else 0.09f)
    return BentoColors(
        page = page,
        surface = surface,
        surface2 = surface2,
        ink = ink,
        inkSoft = mix(ink, page, 0.35f),
        inkDim = mix(ink, page, 0.58f),
        violet = violet,
        action = action,
        teal = mix(action, Color(0xFF0E6B5C), 0.55f),
        plum = mix(action, Color(0xFF7A2B4E), 0.55f),
        navyTile = mix(page, Color(0xFF15305A), 0.45f),
        rose = Color(0xFFFF5F7E),
        hairline = ink.copy(alpha = if (dark) 0.16f else 0.12f),
        onAction = onAction,
        onViolet = bestInk(violet, Color.White, Color(0xFF14121C)),
        dark = dark,
    )
}

private fun bestInk(surface: Color, a: Color, b: Color): Color =
    if (contrastRatio(a, surface) >= contrastRatio(b, surface)) a else b

/**
 * The existing screens read `Dossier.colors`. In Bento mode that local returns
 * this bridge instead of the classic palette, so every shared component — cards,
 * buttons, fields, labels, charts — inherits the second style without being
 * duplicated. The Bento-only composables read the richer [BentoColors] directly.
 */
fun bentoDossierColors(b: BentoColors): DossierColors = DossierColors(
    bg = b.page,
    panel = b.surface,
    panel2 = b.surface2,
    bone = b.ink,
    muted = b.inkSoft,
    dim = b.inkDim,
    red = b.rose,
    up = b.action,
    line = b.hairline,
    lineStrong = b.hairline,
    lineMid = b.hairline,
    lineFaint = b.hairline,
    grainAlpha = 0.02f,
    dark = b.dark,
    accent = b.violet,
    onAccent = b.onViolet,
    filled = b.action,
    onFilled = b.onAction,
    feature = b.violet,
    onFeature = b.onViolet,
    featureUp = b.teal,
    featureDown = b.plum,
    onDanger = Color.White,
)
