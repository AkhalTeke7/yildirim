package com.pricealert.dossier.ui.components
import com.pricealert.dossier.ui.theme.corner

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.window.Dialog
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.pricealert.dossier.ui.theme.Dossier
import java.util.Locale

/**
 * ARGB swatch row item: 38dp clipped square, strong outline, content-description = its hex.
 */
@Composable
fun ColorSwatch(value: Long, description: String, onClick: () -> Unit) {
    val palette = Dossier.colors
    Box(
        Modifier.size(38.dp).clip(Dossier.corner(7.dp)).border(1.dp, palette.lineStrong, Dossier.corner(7.dp))
            .semantics { contentDescription = description }.clickable(onClick = onClick).padding(4.dp)
            .background(Color(value), Dossier.corner(4.dp)),
    )
}

/**
 * The shared ARGB pick-a-color dialog: ten preset swatches, a raw hex field, Apply/Cancel.
 * `value` and `onPick` use the project's `0xFFRRGGBB` Long convention.
 *
 * [onLivePreview] fires on swatch taps and on every valid hex keystroke so callers can
 * repaint behind the dialog (the web liquid-style behavior); it defaults to [onPick].
 * The Apply button fires only [onPick]; Cancel/outside-tap fire only [onDismiss].
 */
@Composable
fun ColorPickerDialog(
    value: Long,
    onDismiss: () -> Unit,
    title: String = "Candle color",
    onPick: (Long) -> Unit,
    onLivePreview: (Long) -> Unit = onPick,
) {
    val palette = Dossier.colors
    var hex by remember(value) { mutableStateOf(String.format(Locale.US, "%06X", value and 0xFFFFFF)) }
    val parsed = hex.removePrefix("#").takeIf { it.matches(Regex("[0-9a-fA-F]{6}")) }?.toLongOrNull(16)?.or(0xFF000000L)
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier.fillMaxWidth().clip(Dossier.corner(10.dp)).background(palette.panel).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(title, fontFamily = Dossier.fonts.inter, color = palette.bone)
            listOf(
                listOf(0xFF00C853L, 0xFF0ECB81L, 0xFFF6465DL, 0xFFFF9800L, 0xFFFFEB3BL),
                listOf(0xFF2196F3L, 0xFF9C27B0L, 0xFFFFFFFFL, 0xFF808080L, 0xFF111111L),
            ).forEach { colors ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    colors.forEach { color -> ColorSwatch(color, String.format(Locale.US, "#%06X", color and 0xFFFFFF)) { onLivePreview(color) } }
                }
            }
            DossierTextField(value = hex, onValueChange = { text ->
                val next = text.take(7)
                hex = next
                next.removePrefix("#").takeIf { it.matches(Regex("[0-9a-fA-F]{6}")) }?.toLongOrNull(16)
                    ?.or(0xFF000000L)?.let(onLivePreview)
            }, label = "Hex color", placeholder = "RRGGBB")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DossierButton("Cancel", onDismiss, variant = ButtonVariant.GHOST, modifier = Modifier.weight(1f))
                DossierButton("Apply", { parsed?.let(onPick) }, enabled = parsed != null, modifier = Modifier.weight(1f))
            }
        }
    }
}
