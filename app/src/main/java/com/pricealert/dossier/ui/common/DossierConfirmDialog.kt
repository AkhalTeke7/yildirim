package com.pricealert.dossier.ui.common
import com.pricealert.dossier.ui.theme.corner

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.pricealert.dossier.ui.theme.Dossier

/**
 * The app's own confirmation card.
 *
 * Material's [androidx.compose.material3.AlertDialog] ignores the Dossier palette,
 * so a delete prompt looked like a system sheet dropped on top of a hand-built
 * page. This draws on the same surface, border and radius as the rest of the UI,
 * with the destructive action in the palette's red.
 *
 * It is a plain [Dialog] rather than an AlertDialog because the caller owns the
 * decision: nothing is deleted until [onConfirm] runs.
 */
@Composable
fun DossierConfirmDialog(
    title: String,
    message: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    dismissLabel: String = "Cancel",
    destructive: Boolean = true,
) {
    val palette = Dossier.colors
    val shape = Dossier.corner(14.dp)
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .widthIn(max = 420.dp)
                .fillMaxWidth()
                .background(palette.panel, shape)
                .border(1.dp, palette.lineStrong, shape)
                .padding(20.dp),
        ) {
            Text(
                title,
                color = palette.bone,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                message,
                color = palette.muted,
                fontSize = 12.5.sp,
                lineHeight = 19.sp,
            )
            Spacer(Modifier.height(14.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = onDismiss) {
                    Text(dismissLabel, color = palette.muted, fontSize = 12.sp)
                }
                TextButton(onClick = onConfirm) {
                    Text(
                        confirmLabel,
                        color = if (destructive) palette.red else palette.bone,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}
