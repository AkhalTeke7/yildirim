package com.pricealert.dossier.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver

/**
 * The native Bento document's palette — a literal transcription of the five
 * `data-bento-theme` blocks in `styles/bento.css`.
 *
 * The first native Bento pass used "Bento-inspired" colours: a lighter charcoal
 * page, a different violet and a different teal. On a phone that reads as a
 * recolour of Classic. These values are the mobile-first kit's real tokens, so
 * the native tiles, hairlines, flower marks, chart voices and grain match the
 * web document the user approved. Classic still reads `ThemeMode` from its own
 * palette set; only `UiStyle.BENTO` reads these.
 */
enum class UiStyle { CLASSIC, BENTO }

data class BentoColors(
    val page: Color,
    val page2: Color,
    val surface: Color,
    val surface2: Color,
    val hairline: Color,
    val hairlineStrong: Color,
    val ink: Color,
    val inkSoft: Color,
    val inkDim: Color,
    val accent: Color,
    val onAccent: Color,
    val accentDeep: Color,
    val violet: Color,
    val onViolet: Color,
    val violetSoft: Color,
    /** Ink guaranteed to read on the violet-soft bubble (the AI board's user
     *  bubble in every theme — Night/Dawn/Navy are dark tiles, Day is pale). */
    val violetSoftInk: Color,
    val plum: Color,
    val onPlum: Color,
    val teal: Color,
    val onTeal: Color,
    val navyTile: Color,
    val onNavy: Color,
    val rose: Color,
    val onRose: Color,
    val mint: Color,
    val gold: Color,
    val up: Color,
    val down: Color,
    val ghost: Color,
    val ring: Color,
    val shadow: Color,
    val grain: Float,
    /** Icon flowers. Same eight tokens as bento.css: the surround and the glyph
     * ink that is guaranteed to read on it, for the resting / on / danger / off
     * states. A theme never tints a glyph with the page. */
    val iconFlower: Color,
    val iconFlowerInk: Color,
    val iconOn: Color,
    val iconOnInk: Color,
    val iconDanger: Color,
    val iconDangerInk: Color,
    val iconOff: Color,
    val iconOffInk: Color,
    /** The checklist's extra card styles — the drawing's "Style 04 · Rust",
     * "Style 05 · Slate" and "Style 06 · Olive", used by the 4th, 5th and 6th
     * group. Like every other voice a card is a token with its own ink. */
    val rust: Color,
    val onRust: Color,
    val slate: Color,
    val onSlate: Color,
    val olive: Color,
    val onOlive: Color,
    /** A group card's title, printed in a pale tint of that card. Solved for
     * 4.5:1 against both ends of the card's gradient in every palette. */
    val ckMint: Color,
    val ckSky: Color,
    val ckBlush: Color,
    val ckPeach: Color,
    val ckLilac: Color,
    val ckLime: Color,
    val dark: Boolean,
) {
    /** Older shared components still ask for the kit's "action" names. */
    val action: Color get() = accent
    val onAction: Color get() = onAccent

    /**
     * A field tile's fill: a 4 % wash of the palette's own ink over the raised
     * surface — the native twin of `--bento-field` in bento.css, which is the
     * same `color-mix`. On Day the ink is dark, so the tile still lifts off the
     * paper instead of needing a fifth hand-picked colour.
     */
    val field: Color get() = ink.copy(alpha = 0.04f).compositeOver(surface2)

    /** The tile once it has focus: the same wash at 8 %. */
    val fieldFocus: Color get() = ink.copy(alpha = 0.08f).compositeOver(surface2)
}

/* ------------------------------------------------------------------ Night */
val BentoNight = BentoColors(
    page = Color(0xFF0B0A10),
    page2 = Color(0xFF100E17),
    surface = Color(0xFF16141E),
    surface2 = Color(0xFF1D1A28),
    hairline = Color(0x1CEEE8FF),
    hairlineStrong = Color(0x38EEE8FF),
    ink = Color(0xFFF5F2FF),
    inkSoft = Color(0xFFB9B3C9),
    inkDim = Color(0xFF77718A),
    accent = Color(0xFFC9FF36),
    onAccent = Color(0xFF10100A),
    accentDeep = Color(0xFF9ECB1A),
    violet = Color(0xFF5B34EE),
    onViolet = Color(0xFFFFFFFF),
    violetSoft = Color(0xFF38257E),
    violetSoftInk = Color(0xFFEEE9FF),
    plum = Color(0xFF6A2647),
    onPlum = Color(0xFFFFE6F0),
    teal = Color(0xFF124A3D),
    onTeal = Color(0xFFE7FFF5),
    navyTile = Color(0xFF17335C),
    onNavy = Color(0xFFEAF3FF),
    rose = Color(0xFFFF6C8E),
    onRose = Color(0xFF2A0C18),
    mint = Color(0xFF76E7C4),
    gold = Color(0xFFE5C15A),
    up = Color(0xFFC9FF36),
    down = Color(0xFFFF5F7E),
    ghost = Color(0x0EFFFFFF),
    ring = Color(0xFFC9FF36),
    shadow = Color(0xFF000000),
    grain = 0.045f,
    iconFlower = Color(0xFF221B30),
    iconFlowerInk = Color(0xFFF2EEFC),
    iconOn = Color(0xFFC9FF36),
    iconOnInk = Color(0xFF17210A),
    iconDanger = Color(0xFF3C1730),
    iconDangerInk = Color(0xFFFF9FBE),
    iconOff = Color(0xFF1A1524),
    iconOffInk = Color(0xFF6B6380),
    rust = Color(0xFF5A2F20),
    onRust = Color(0xFFFFE9DD),
    slate = Color(0xFF3A3470),
    onSlate = Color(0xFFE9E6FF),
    olive = Color(0xFF3B4A14),
    onOlive = Color(0xFFF2F9D6),
    ckMint = Color(0xFF8FD9BD),
    ckSky = Color(0xFF9FB4E6),
    ckBlush = Color(0xFFFF8FB0),
    ckPeach = Color(0xFFFFB08A),
    ckLilac = Color(0xFFCFC8FF),
    ckLime = Color(0xFFC8F43C),
    dark = true,
)

/* -------------------------------------------------------------------- Day */
val BentoDay = BentoColors(
    page = Color(0xFFF1EFE8),
    page2 = Color(0xFFE9E6DC),
    surface = Color(0xFFFFFFFF),
    surface2 = Color(0xFFF7F5EF),
    hairline = Color(0x1F12101A),
    hairlineStrong = Color(0x4212101A),
    ink = Color(0xFF14121C),
    inkSoft = Color(0xFF514C5E),
    inkDim = Color(0xFF8B8593),
    accent = Color(0xFFB6E927),
    onAccent = Color(0xFF14121C),
    accentDeep = Color(0xFF7EA80F),
    violet = Color(0xFF6540EE),
    onViolet = Color(0xFFFFFFFF),
    violetSoft = Color(0xFFDED3FF),
    violetSoftInk = Color(0xFF241A3F),
    plum = Color(0xFFA43A68),
    onPlum = Color(0xFFFFF2F8),
    teal = Color(0xFF166B56),
    onTeal = Color(0xFFF0FFF9),
    navyTile = Color(0xFF204A7E),
    onNavy = Color(0xFFF0F7FF),
    rose = Color(0xFFF0617F),
    onRose = Color(0xFF2A0C18),
    mint = Color(0xFF2FA886),
    gold = Color(0xFF9A7512),
    up = Color(0xFF3F8F1F),
    down = Color(0xFFC83555),
    ghost = Color(0x0D14121C),
    ring = Color(0xFF14121C),
    shadow = Color(0xFF30281C),
    grain = 0.025f,
    iconFlower = Color(0xFFE2D8FF),
    iconFlowerInk = Color(0xFF241A3F),
    iconOn = Color(0xFFB6E927),
    iconOnInk = Color(0xFF14121C),
    iconDanger = Color(0xFFFFD9E3),
    iconDangerInk = Color(0xFF4B1229),
    iconOff = Color(0xFFE7E2D8),
    iconOffInk = Color(0xFF8E8778),
    rust = Color(0xFF8C4327),
    onRust = Color(0xFFFFEEDF),
    slate = Color(0xFF4A4290),
    onSlate = Color(0xFFF0ECFF),
    olive = Color(0xFF59661C),
    onOlive = Color(0xFFF6FFD9),
    ckMint = Color(0xFFBCE8D7),
    ckSky = Color(0xFFAEC0EA),
    ckBlush = Color(0xFFFFD7E3),
    ckPeach = Color(0xFFFFC9AF),
    ckLilac = Color(0xFFCFC8FF),
    ckLime = Color(0xFFC8F43C),
    dark = false,
)

/* ------------------------------------------------------------------- Dawn */
val BentoDawn = BentoColors(
    page = Color(0xFF16101A),
    page2 = Color(0xFF1C1422),
    surface = Color(0xFF231A2B),
    surface2 = Color(0xFF2C2036),
    hairline = Color(0x1FFFE8DC),
    hairlineStrong = Color(0x40FFE8DC),
    ink = Color(0xFFFFF3E9),
    inkSoft = Color(0xFFD5B9B3),
    inkDim = Color(0xFF9B7F83),
    accent = Color(0xFFFFB648),
    onAccent = Color(0xFF241206),
    accentDeep = Color(0xFFC9811C),
    violet = Color(0xFF7A49E6),
    onViolet = Color(0xFFFFF8EE),
    violetSoft = Color(0xFF402A70),
    violetSoftInk = Color(0xFFF1E9FF),
    plum = Color(0xFF813054),
    onPlum = Color(0xFFFFF0F6),
    teal = Color(0xFF1C5A49),
    onTeal = Color(0xFFECFFF7),
    navyTile = Color(0xFF26436E),
    onNavy = Color(0xFFEFF5FF),
    rose = Color(0xFFFF8098),
    onRose = Color(0xFF2A0C18),
    mint = Color(0xFF8EE2C0),
    gold = Color(0xFFF0C964),
    up = Color(0xFFFFB648),
    down = Color(0xFFFF6D84),
    ghost = Color(0x0EFFEEE1),
    ring = Color(0xFFFFB648),
    shadow = Color(0xFF140610),
    grain = 0.05f,
    iconFlower = Color(0xFF33203A),
    iconFlowerInk = Color(0xFFFFF3E9),
    iconOn = Color(0xFFFFB648),
    iconOnInk = Color(0xFF241206),
    iconDanger = Color(0xFF45182F),
    iconDangerInk = Color(0xFFFFA3BD),
    iconOff = Color(0xFF241A2B),
    iconOffInk = Color(0xFF776774),
    rust = Color(0xFF66301C),
    onRust = Color(0xFFFFEADC),
    slate = Color(0xFF3C3577),
    onSlate = Color(0xFFF0ECFF),
    olive = Color(0xFF414E16),
    onOlive = Color(0xFFF4FBD5),
    ckMint = Color(0xFF8FD9BD),
    ckSky = Color(0xFF9FB4E6),
    ckBlush = Color(0xFFFFAAC3),
    ckPeach = Color(0xFFFFB08A),
    ckLilac = Color(0xFFCFC8FF),
    ckLime = Color(0xFFC8F43C),
    dark = true,
)

/* ------------------------------------------------------------------- Navy */
val BentoNavy = BentoColors(
    page = Color(0xFF07121F),
    page2 = Color(0xFF0A192A),
    surface = Color(0xFF102237),
    surface2 = Color(0xFF162C46),
    hairline = Color(0x1FD6EEFF),
    hairlineStrong = Color(0x42D6EEFF),
    ink = Color(0xFFECF7FF),
    inkSoft = Color(0xFFA9C6D9),
    inkDim = Color(0xFF6F92A8),
    accent = Color(0xFF4FE0FF),
    onAccent = Color(0xFF04202B),
    accentDeep = Color(0xFF2199BA),
    violet = Color(0xFF4A52D8),
    onViolet = Color(0xFFF4F6FF),
    violetSoft = Color(0xFF2B3179),
    violetSoftInk = Color(0xFFE9ECFF),
    plum = Color(0xFF773A63),
    onPlum = Color(0xFFFFEDF8),
    teal = Color(0xFF125A58),
    onTeal = Color(0xFFE8FFFD),
    navyTile = Color(0xFF1C4B7D),
    onNavy = Color(0xFFF1F9FF),
    rose = Color(0xFFFF7893),
    onRose = Color(0xFF2A0C18),
    mint = Color(0xFF6EE6D5),
    gold = Color(0xFFD9B95C),
    up = Color(0xFF4FE0FF),
    down = Color(0xFFFF7893),
    ghost = Color(0x0EDCF2FF),
    ring = Color(0xFF4FE0FF),
    shadow = Color(0xFF000814),
    grain = 0.035f,
    iconFlower = Color(0xFF13263D),
    iconFlowerInk = Color(0xFFECF7FF),
    iconOn = Color(0xFF4FE0FF),
    iconOnInk = Color(0xFF04202B),
    iconDanger = Color(0xFF33182F),
    iconDangerInk = Color(0xFFFF9FBE),
    iconOff = Color(0xFF0E1F31),
    iconOffInk = Color(0xFF5A7689),
    rust = Color(0xFF5F3322),
    onRust = Color(0xFFFFECDF),
    slate = Color(0xFF38366F),
    onSlate = Color(0xFFEEF0FF),
    olive = Color(0xFF3C4A1B),
    onOlive = Color(0xFFF2F9D8),
    ckMint = Color(0xFF8FD9BD),
    ckSky = Color(0xFFAEC0EA),
    ckBlush = Color(0xFFFFB3C9),
    ckPeach = Color(0xFFFFB08A),
    ckLilac = Color(0xFFCFC8FF),
    ckLime = Color(0xFFC8F43C),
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
 * Everything else is derived with contrast checks, exactly the family of
 * arithmetic the web `theme.js` uses, so no label disappears into its button.
 */
private fun bentoCustom(backgroundHex: String, filledHex: String): BentoColors? {
    val page = parseHexColor(backgroundHex) ?: return null
    val action = parseHexColor(filledHex) ?: return null
    val dark = wcagLuminance(page) <= 0.52f
    val ink = bestInk(page, Color(0xFFF7F4FF), Color(0xFF101018))
    val onAccent = bestInk(action, Color(0xFFF7F4FF), Color(0xFF101018))
    val violet = mix(action, Color(0xFF5B34EE), 0.45f)
    val plum = mix(action, Color(0xFF6A2647), 0.52f)
    val teal = mix(action, Color(0xFF124A3D), 0.55f)
    val navyTile = mix(action, Color(0xFF17335C), 0.55f)
    val rose = mix(action, Color(0xFFFF6C8E), 0.62f)
    // The checklist's extra card styles follow the same rule as the kit voices.
    val rust = mix(action, Color(0xFF5A2F20), 0.55f)
    val slate = mix(action, Color(0xFF3A3470), 0.55f)
    val olive = mix(action, Color(0xFF3B4A14), 0.55f)
    // A group title: the most saturated white tint of its own card that still
    // clears 4.5:1. The gradient only darkens from the token, so one check holds.
    fun titleTint(card: Color): Color {
        var step = 0.30f
        while (step <= 0.96f) {
            val candidate = mix(card, Color.White, step)
            if (contrastRatio(candidate, card) >= 4.7f) return candidate
            step += 0.04f
        }
        return Color.White
    }
    val surface = mix(page, ink, if (dark) 0.07f else 0.04f)
    val surface2 = mix(page, ink, if (dark) 0.12f else 0.08f)
    // The same solve as js/bento/theme.js: a flower and the ink that reads on
    // it, pushed apart until the pair clears 4.5:1.
    val iconInkLight = mix(Color.White, violet, 0.06f)
    val iconInkDark = mix(Color(0xFF101018), violet, 0.08f)
    val iconFlower = badgePair(mix(page, violet, if (dark) 0.20f else 0.16f), iconInkLight, iconInkDark)
    // The kit's rose, not a rotation of the action colour: delete must stay
    // recognisable on a Custom palette too.
    val iconDanger = badgePair(mix(page, Color(0xFFFF6C8E), if (dark) 0.24f else 0.26f), Color(0xFFFFB4C8), Color(0xFF4A1024))
    val iconOff = mix(page, ink, if (dark) 0.07f else 0.05f)
    // Dim on purpose, never invisible: the first step that clears 2.4:1 wins.
    var iconOffInk = mix(ink, iconOff, 0.58f)
    var offStep = 0.56f
    while (offStep >= 0.24f) {
        val candidate = mix(ink, iconOff, offStep)
        iconOffInk = candidate
        if (contrastRatio(candidate, iconOff) >= 2.4f) break
        offStep -= 0.04f
    }
    return BentoColors(
        page = page,
        page2 = mix(page, ink, if (dark) 0.04f else 0.025f),
        surface = surface,
        surface2 = surface2,
        hairline = ink.copy(alpha = if (dark) 0.12f else 0.13f),
        hairlineStrong = ink.copy(alpha = if (dark) 0.26f else 0.28f),
        ink = ink,
        inkSoft = mix(ink, page, 0.28f),
        inkDim = mix(ink, page, 0.55f),
        accent = action,
        onAccent = onAccent,
        accentDeep = mix(action, page, 0.28f),
        violet = violet,
        onViolet = bestInk(violet, Color.White, Color(0xFF101018)),
        violetSoft = mix(violet, page, 0.6f),
        violetSoftInk = bestInk(mix(violet, page, 0.6f), Color.White, Color(0xFF101018)),
        plum = plum,
        onPlum = bestInk(plum, Color.White, Color(0xFF101018)),
        teal = teal,
        onTeal = bestInk(teal, Color.White, Color(0xFF101018)),
        navyTile = navyTile,
        onNavy = bestInk(navyTile, Color.White, Color(0xFF101018)),
        rose = rose,
        onRose = bestInk(rose, Color.White, Color(0xFF101018)),
        mint = mix(action, Color(0xFF76E7C4), 0.55f),
        gold = mix(action, Color(0xFFE5C15A), 0.55f),
        up = action,
        down = rose,
        ghost = ink.copy(alpha = if (dark) 0.06f else 0.05f),
        ring = action,
        shadow = if (dark) Color(0xFF000000) else Color(0xFF28221A),
        grain = if (dark) 0.045f else 0.025f,
        iconFlower = iconFlower.first,
        iconFlowerInk = iconFlower.second,
        iconOn = action,
        iconOnInk = onAccent,
        iconDanger = iconDanger.first,
        iconDangerInk = iconDanger.second,
        iconOff = iconOff,
        iconOffInk = iconOffInk,
        rust = rust,
        onRust = bestInk(rust, Color.White, Color(0xFF101018)),
        slate = slate,
        onSlate = bestInk(slate, Color.White, Color(0xFF101018)),
        olive = olive,
        onOlive = bestInk(olive, Color.White, Color(0xFF101018)),
        ckMint = titleTint(teal),
        ckSky = titleTint(navyTile),
        ckBlush = titleTint(plum),
        ckPeach = titleTint(rust),
        ckLilac = titleTint(slate),
        ckLime = titleTint(olive),
        dark = dark,
    )
}

private fun bestInk(surface: Color, a: Color, b: Color): Color =
    if (contrastRatio(a, surface) >= contrastRatio(b, surface)) a else b

/** Flower + ink, with the same 4.5:1 floor the web derivation enforces. */
private fun badgePair(base: Color, light: Color, dark: Color): Pair<Color, Color> {
    var flower = base
    fun pick(): Color = if (contrastRatio(light, flower) >= contrastRatio(dark, flower)) light else dark
    var ink = pick()
    var step = 0
    while (contrastRatio(ink, flower) < 4.5f && step < 16) {
        flower = mix(flower, if (ink == light) Color.Black else Color.White, 0.12f)
        ink = pick()
        step += 1
    }
    return flower to ink
}

/**
 * The existing shared screens read `Dossier.colors`. In Bento mode that local
 * returns this bridge instead of the classic palette, so nested cards, fields,
 * buttons and charts that are not part of the new document still inherit the
 * kit's actual page/ink/voice colours.
 */
fun bentoDossierColors(b: BentoColors): DossierColors = DossierColors(
    bg = b.page,
    panel = b.surface,
    panel2 = b.surface2,
    bone = b.ink,
    muted = b.inkSoft,
    dim = b.inkDim,
    red = b.rose,
    up = b.up,
    line = b.hairline,
    lineStrong = b.hairlineStrong,
    lineMid = b.hairline,
    lineFaint = b.hairline,
    grainAlpha = b.grain,
    dark = b.dark,
    accent = b.violet,
    onAccent = b.onViolet,
    filled = b.accent,
    onFilled = b.onAccent,
    feature = b.violet,
    onFeature = b.onViolet,
    featureUp = b.teal,
    featureDown = b.plum,
    onDanger = b.onRose,
)
