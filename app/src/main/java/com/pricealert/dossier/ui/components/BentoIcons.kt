package com.pricealert.dossier.ui.components

import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.pricealert.dossier.ui.theme.Dossier

/**
 * One icon call site, two graphic languages.
 *
 * Classic keeps Material's filled glyph exactly as it was. Bento draws the
 * same action with the phone's own 1.6-stroke line set, using the `ImageVector`'s
 * name so even a conditional icon (`if (visible) Visibility else VisibilityOff`)
 * resolves correctly. The caller's modifier keeps its size: [LineIconAt] does not
 * force the 20dp default.
 */

private val MATERIAL_TO_LINE: Map<String, String> = mapOf(
    "add" to "plus",
    "arrowdropdown" to "chevron",
    "autoawesome" to "sparkles",
    "check" to "check",
    "checkcircle" to "check",
    "chevronright" to "chevron",
    "circle" to "ellipse",
    "close" to "close",
    "contentcopy" to "columns",
    "cropsquare" to "rect",
    "delete" to "trash",
    "dragindicator" to "menu",
    "edit" to "pencil",
    "expandless" to "chevron",
    "expandmore" to "chevron",
    "filedownload" to "attach",
    "fileupload" to "attach",
    "fullscreen" to "expand",
    "gridview" to "columns",
    "helpoutline" to "bug",
    "iosshare" to "send",
    "key" to "link",
    "keyboardarrowleft" to "chevron",
    "keyboardarrowright" to "chevron",
    "lightmode" to "sparkles",
    "linestyle" to "hline",
    "lineweight" to "text",
    "link" to "link",
    "linkoff" to "link",
    "lock" to "link",
    "lockopen" to "link",
    "memory" to "rect",
    "morevert" to "menu",
    "notificationsactive" to "bell",
    "opacity" to "ellipse",
    "palette" to "sparkles",
    "playarrow" to "playTrail",
    "refresh" to "refresh",
    "search" to "cursor",
    "send" to "send",
    "settings" to "sliders",
    "share" to "send",
    "showchart" to "indicators",
    "stop" to "rect",
    "swaphoriz" to "columns",
    "timeline" to "activity",
    "trendingdown" to "trend",
    "trendingup" to "trend",
    "tune" to "sliders",
    "visibility" to "image",
    "visibilityoff" to "image",
    "warningamber" to "bug",
    "wifi" to "link",
)

private fun lineNameFor(imageVector: ImageVector): String =
    MATERIAL_TO_LINE[imageVector.name.lowercase()] ?: "sparkles"

@Composable
fun BentoIcon(
    imageVector: ImageVector,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current,
) {
    if (Dossier.bentoMode) {
        // A bare Icon() has a 24dp default; a sized caller must win over it.
        LineIconAt(lineNameFor(imageVector), modifier = Modifier.size(20.dp).then(modifier), tint = tint)
    } else {
        Icon(imageVector, contentDescription, modifier = modifier, tint = tint)
    }
}
