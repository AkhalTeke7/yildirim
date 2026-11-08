package com.pricealert.dossier.ui.theme

import androidx.compose.ui.graphics.Color
import kotlin.math.pow

/**
 * The user's pair — page colour + filled-control colour — and everything derived
 * from it. The twin of `assets/remote/js/theme-custom.js`; both implement the
 * same arithmetic so the dashboard and the phone render the same theme.
 *
 * Two colours are picked, never eleven: text, panels, lines, the feature tint
 * and the button label are derived, so the label can never land on a surface of
 * the same family. Contrast floors are enforced at derivation time.
 *
 * Returns null when either hex does not parse; callers fall back to [NightPalette].
 */
fun customPalette(backgroundHex: String, filledHex: String): DossierColors? {
    val bg = parseHexColor(backgroundHex) ?: return null
    val filledInput = parseHexColor(filledHex) ?: return null

    val (h, s, l) = bg.toHsl()
    val dark = l <= 0.52f
    val hue = h
    val sat = s.coerceIn(0.04f, 0.34f)

    val panel = hslToColor(hue, sat, (l + if (dark) 0.045f else -0.045f).coerceIn(0.04f, 0.96f))
    val panel2 = hslToColor(hue, sat, (l + if (dark) 0.082f else -0.082f).coerceIn(0.04f, 0.96f))

    // Whichever end of the ink scale reads better on this page wins.
    val sInk = s.coerceIn(0f, 0.16f)
    val inkLight = hslToColor(hue, sInk, 0.93f)
    val inkDark = hslToColor(hue, sInk, 0.10f)
    val bone = bestInk(bg, inkLight, inkDark)
    val muted = mix(bone, bg, 0.40f)
    val dim = mix(bone, bg, 0.66f)

    // The filled control must stay findable on the page.
    val direction = if (dark) 1f else -1f
    var filled = filledInput
    var filledHsl = filled.toHsl()
    var steps = 0
    while (contrastRatio(filled, bg) < 2.4f && steps < 12) {
        steps += 1
        filledHsl = Triple(
            filledHsl.first,
            filledHsl.second,
            (filledHsl.third + direction * 0.06f).coerceIn(0.04f, 0.96f),
        )
        filled = hslToColor(filledHsl.first, filledHsl.second, filledHsl.third)
    }
    // Standing out from the page is not enough: a mid-lightness fill can clear
    // that check while leaving both inks at ~4.3:1, which is under AA on every
    // filled button in the theme. Push the fill outward until a label reads.
    var ink = bestInk(filled, INK_LIGHT, INK_DARK)
    var inkSteps = 0
    while (contrastRatio(ink, filled) < 4.5f && inkSteps < 12) {
        inkSteps += 1
        val outward = if (wcagLuminance(filled) > 0.18f) 1f else -1f
        filledHsl = Triple(
            filledHsl.first,
            filledHsl.second,
            (filledHsl.third + outward * 0.05f).coerceIn(0.04f, 0.96f),
        )
        filled = hslToColor(filledHsl.first, filledHsl.second, filledHsl.third)
        ink = bestInk(filled, INK_LIGHT, INK_DARK)
    }

    val onFilled = ink
    val feature = mix(filled, bg, 0.85f)
    val onFeature = bestInk(feature, INK_LIGHT, INK_DARK)
    val featureDark = wcagLuminance(feature) <= 0.55f
    val featureUp = if (featureDark) Color(0xFF7BE0AAL) else Color(0xFF146B41L)
    val featureDown = if (featureDark) Color(0xFFFFA891L) else Color(0xFFA52C23L)

    val red = if (dark) Color(0xFFD13B2FL) else Color(0xFFC0392BL)
    val up = if (dark) Color(0xFF3BC47AL) else Color(0xFF1A9E5EL)

    return DossierColors(
        bg = bg,
        panel = panel,
        panel2 = panel2,
        bone = bone,
        muted = muted,
        dim = dim,
        red = red,
        up = up,
        line = bone.copy(alpha = 0.14f),
        lineStrong = bone.copy(alpha = 0.30f),
        lineMid = bone.copy(alpha = 0.18f),
        lineFaint = bone.copy(alpha = 0.08f),
        grainAlpha = if (dark) 0.05f else 0.035f,
        dark = dark,
        accent = red,
        // A custom theme can pick any fill, but the accent is derived from the page's
        // lightness, not the trader's pick — so its label is chosen by measurement,
        // not assumed. White on the Day red is 5.44:1 and on the Night red 4.80:1;
        // both pass, but a custom derivation must not be able to land under 4.5:1.
        onAccent = bestInk(red, Color.White, Color(0xFF141413L)),
        filled = filled,
        onFilled = onFilled,
        feature = feature,
        onFeature = onFeature,
        featureUp = featureUp,
        featureDown = featureDown,
        onDanger = bestInk(red, Color.White, Color(0xFF141413L)),
    )
}

private val INK_LIGHT = Color(0xFFEDE9DDL)
private val INK_DARK = Color(0xFF131311L)

/** `#RRGGBB` (alpha ignored when present) -> opaque [Color]; null when it does not parse. */
fun parseHexColor(value: String): Color? {
    val raw = value.trim().removePrefix("#")
    val hex = when (raw.length) {
        6 -> "FF$raw"
        8 -> raw
        else -> return null
    }
    if (!Regex("[0-9a-fA-F]{8}").matches(hex)) return null
    return Color(hex.toLong(16))
}

private fun Color.toHsl(): Triple<Float, Float, Float> {
    val r = red; val g = green; val b = blue
    val max = maxOf(r, g, b); val min = minOf(r, g, b)
    val l = (max + min) / 2f
    val d = max - min
    val sSafe = if (d == 0f) 0f else d / (1f - kotlin.math.abs(2f * l - 1f)).coerceAtLeast(1e-6f)
    var h = 0f
    if (d != 0f) {
        h = when (max) {
            r -> ((g - b) / d) % 6f
            g -> (b - r) / d + 2f
            else -> (r - g) / d + 4f
        }
        h *= 60f
        if (h < 0f) h += 360f
    }
    return Triple(h, sSafe.coerceIn(0f, 1f), l)
}

private fun hslToColor(h: Float, s: Float, l: Float): Color {
    val hue = ((h % 360f) + 360f) % 360f
    val sat = s.coerceIn(0f, 1f)
    val light = l.coerceIn(0f, 1f)
    val c = (1f - kotlin.math.abs(2f * light - 1f)) * sat
    val x = c * (1f - kotlin.math.abs(((hue / 60f) % 2f) - 1f))
    val m = light - c / 2f
    val (r, g, b) = when {
        hue < 60f -> Triple(c, x, 0f)
        hue < 120f -> Triple(x, c, 0f)
        hue < 180f -> Triple(0f, c, x)
        hue < 240f -> Triple(0f, x, c)
        hue < 300f -> Triple(x, 0f, c)
        else -> Triple(c, 0f, x)
    }
    return Color(unit((r + m) * 255f), unit((g + m) * 255f), unit((b + m) * 255f), 1f)
}

private fun unit(v: Float): Float = v.coerceIn(0f, 255f) / 255f

fun wcagLuminance(color: Color): Float {
    fun chan(c: Float): Float = if (c <= 0.03928f) c / 12.92f else ((c + 0.055f) / 1.055f).toDouble().pow(2.4).toFloat()
    return 0.2126f * chan(color.red) + 0.7152f * chan(color.green) + 0.0722f * chan(color.blue)
}

fun contrastRatio(a: Color, b: Color): Float {
    val hi = maxOf(wcagLuminance(a), wcagLuminance(b))
    val lo = minOf(wcagLuminance(a), wcagLuminance(b))
    return (hi + 0.05f) / (lo + 0.05f)
}

/** Blend `toward` into `color` by `t` (0 = color, 1 = toward). */
fun mix(color: Color, toward: Color, t: Float): Color = Color(
    red = color.red * (1f - t) + toward.red * t,
    green = color.green * (1f - t) + toward.green * t,
    blue = color.blue * (1f - t) + toward.blue * t,
    alpha = 1f,
)

private fun bestInk(surface: Color, a: Color, b: Color): Color =
    if (contrastRatio(a, surface) >= contrastRatio(b, surface)) a else b
