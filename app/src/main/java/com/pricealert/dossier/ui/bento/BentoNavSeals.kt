package com.pricealert.dossier.ui.bento

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import com.pricealert.dossier.R

/**
 * The destinations' own seals, on the handset.
 *
 * The browser's navigation wears the supplied `sidebar-icons.zip` set: a
 * gradient badge — a circle, a squircle, the sixteen-lobed seal — with the mark
 * printed on it in the sheet's deep ink. The phone used to draw the same
 * destinations as kit glyphs on kit flowers, which made one menu look like two.
 * These are the supplied drawings, converted by `tools/build-bento-nav-art.py`
 * (gradient included) and shipped as Android vectors, so the drawer, the bottom
 * bar and the browser are the same thirteen marks.
 *
 * The seal *is* the badge: nothing here is tinted, wrapped or re-coloured, and
 * the selected state stays where it already was — on the row's background —
 * exactly as the web's drawer does it.
 *
 * Keyed by route id, because that is what the phone's navigation iterates; the
 * web keys the same drawings by art name off its own route registry.
 */
private val NAV_SEALS: Map<String, Int> = mapOf(
    "markets" to R.drawable.ic_nav_markets,
    "alerts" to R.drawable.ic_nav_alerts,
    "analysis" to R.drawable.ic_nav_analyze,
    "checklist" to R.drawable.ic_nav_checklist,
    "sessions" to R.drawable.ic_nav_sessions,
    "news" to R.drawable.ic_nav_news,
    "ai" to R.drawable.ic_nav_ai_console,
    "settings" to R.drawable.ic_nav_settings,
    "inbox" to R.drawable.ic_nav_inbox,
    "feedback" to R.drawable.ic_nav_feedback,
    "server" to R.drawable.ic_nav_desktop,
    "capabilities" to R.drawable.ic_nav_endpoints,
    "journal" to R.drawable.ic_nav_journal,
)

/** True when this destination has a supplied seal of its own. */
internal fun hasNavSeal(route: String): Boolean = NAV_SEALS.containsKey(route)

/**
 * One destination seal at [size].
 *
 * A route without a seal (the two chart pages the drawer deliberately keeps out
 * of the menu) is not an error: the caller keeps drawing it with the kit.
 */
@Composable
internal fun BentoNavSeal(route: String, size: Dp) {
    val drawable = NAV_SEALS[route] ?: return
    Image(
        painter = painterResource(drawable),
        contentDescription = null,
        modifier = Modifier.size(size),
    )
}
