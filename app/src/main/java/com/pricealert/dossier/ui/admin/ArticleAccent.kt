package com.pricealert.dossier.ui.admin

import androidx.compose.ui.graphics.Color
import com.pricealert.dossier.data.admin.ServerColor
import kotlin.math.pow

/**
 * Decides whether a colour the server asked for is actually readable.
 *
 * The admin panel can pick an accent per article. Left unchecked that is a way to
 * make a message unreadable — a mid-grey on a black panel, or a pale yellow on the
 * day theme — and the person who suffers it is the trader, not whoever set it. So
 * the colour is only used when its contrast against the panel it will sit on clears
 * WCAG AA for large text (3:1); otherwise the theme's own accent is used and the
 * article looks exactly like every other one.
 */
object ArticleAccent {
    /** WCAG AA for large text / UI components. Body text uses the theme colour. */
    private const val MIN_RATIO = 3.0

    /** The accent to use on [background], or null to stay with the theme. */
    fun usable(hex: String?, background: Color): Color? {
        if (hex.isNullOrBlank() || !ServerColor.isUsable(hex)) return null
        val colour = parse(ServerColor.canonical(hex)) ?: return null
        return colour.takeIf { contrast(it, background) >= MIN_RATIO }
    }

    /** `#rrggbb` -> Color, or null when it is not that shape. */
    fun parse(hex: String): Color? {
        val text = hex.removePrefix("#")
        if (text.length != 6) return null
        val value = text.toLongOrNull(16) ?: return null
        return Color(0xFF000000 or value)
    }

    /**
     * WCAG 2.x contrast ratio between two opaque colours, 1.0 … 21.0.
     *
     * Exposed so a test can assert the threshold rather than trusting the branch.
     */
    fun contrast(a: Color, b: Color): Double {
        val la = luminance(a)
        val lb = luminance(b)
        val hi = maxOf(la, lb)
        val lo = minOf(la, lb)
        return (hi + 0.05) / (lo + 0.05)
    }

    /** Relative luminance, per WCAG. */
    fun luminance(colour: Color): Double {
        fun channel(v: Float): Double {
            val c = v.toDouble()
            return if (c <= 0.03928) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * channel(colour.red) + 0.7152 * channel(colour.green) + 0.0722 * channel(colour.blue)
    }
}
