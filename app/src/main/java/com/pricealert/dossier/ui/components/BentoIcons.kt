package com.pricealert.dossier.ui.components

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.pricealert.dossier.ui.bento.BentoBadgeFrame
import com.pricealert.dossier.ui.bento.BentoGlyph
import com.pricealert.dossier.ui.bento.bentoBadgeStyle
import com.pricealert.dossier.ui.theme.LocalBentoMode
import java.util.Locale

/**
 * Shared controls keep their familiar action glyph in the dossier badge style.
 * Material names include their style prefix (for example `Filled.ContentCopy`),
 * so strip that before looking up the corresponding line glyph. Unknown vectors
 * retain their original drawing inside the same badge rather than becoming a sparkle.
 */
private val MATERIAL_TO_LINE: Map<String, String> = mapOf(
    "add" to "plus",
    "arrowdropdown" to "chevronDown",
    "autoawesome" to "sparkles",
    "check" to "check",
    "checkcircle" to "checkCircle",
    "chevronright" to "chevronRight",
    "circle" to "circle",
    "close" to "close",
    "contentcopy" to "copy",
    "cropsquare" to "rect",
    "delete" to "trash",
    "dragindicator" to "menu",
    "edit" to "pencil",
    "expandless" to "chevronUp",
    "expandmore" to "chevronDown",
    "filedownload" to "download",
    "fileupload" to "upload",
    "fullscreen" to "fullscreen",
    "gridview" to "grid",
    "helpoutline" to "help",
    "iosshare" to "share",
    "key" to "key",
    "keyboardarrowleft" to "chevronLeft",
    "keyboardarrowright" to "chevronRight",
    "lightmode" to "sun",
    "linestyle" to "hline",
    "lineweight" to "levels",
    "link" to "link",
    "linkoff" to "linkOff",
    "lock" to "lock",
    "lockopen" to "lockOpen",
    "memory" to "memory",
    "morevert" to "moreVertical",
    "notificationsactive" to "bell",
    "opacity" to "droplet",
    "palette" to "palette",
    "playarrow" to "play",
    "refresh" to "refresh",
    "search" to "search",
    "send" to "send",
    "settings" to "sliders",
    "share" to "share",
    "showchart" to "trend",
    "stop" to "rect",
    "swaphoriz" to "swapHorizontal",
    "timeline" to "activity",
    "trendingdown" to "trendDown",
    "trendingup" to "trend",
    "tune" to "sliders",
    "visibility" to "eye",
    "visibilityoff" to "eyeOff",
    "warningamber" to "alert",
    "wifi" to "wifi",
)

internal fun bentoGlyphForMaterialName(name: String): String? =
    MATERIAL_TO_LINE[name.substringAfterLast('.').lowercase(Locale.ROOT)]

/**
 * One icon, two styles, and only one of them draws the flower.
 *
 * In Bento this is the kit's line glyph inside the palette's flower badge. In
 * Classic it is the Material vector the caller passed, bare — the Bento icon
 * sheet (flower, states, per-theme inks) is not a Classic decoration, so the
 * classic screens keep their own glyph language.
 */
@Composable
fun BentoIcon(
    imageVector: ImageVector,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current,
) {
    if (!LocalBentoMode.current) {
        Icon(imageVector, contentDescription = contentDescription, modifier = modifier, tint = tint)
        return
    }
    val glyph = bentoGlyphForMaterialName(imageVector.name)
    // Respect a caller's explicit size and retain the semantics Material Icon supplied.
    val description = contentDescription
    val glyphModifier = if (description == null) modifier else modifier.semantics {
        this.contentDescription = description
        role = Role.Image
    }
    if (glyph != null) {
        BentoGlyph(glyph, modifier = glyphModifier, size = 20.dp, tint = tint)
    } else {
        val badge = bentoBadgeStyle(imageVector.name.substringAfterLast('.').lowercase(Locale.ROOT))
        BentoBadgeFrame(badge, glyphModifier.size(27.dp)) {
            Icon(imageVector, contentDescription = null, modifier = Modifier.fillMaxSize(0.5f), tint = badge.ink)
        }
    }
}
