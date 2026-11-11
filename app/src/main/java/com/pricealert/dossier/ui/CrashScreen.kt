package com.pricealert.dossier.ui
import com.pricealert.dossier.ui.theme.corner

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.selection.SelectionContainer
import com.pricealert.dossier.ui.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.pricealert.dossier.ui.components.ButtonVariant
import com.pricealert.dossier.ui.components.DossierButton
import com.pricealert.dossier.ui.components.MonoLabel
import com.pricealert.dossier.ui.theme.Dossier

/**
 * Shown instead of a black screen when the previous launch crashed, or when the
 * current composition threw. The trace is selectable and can be copied or shared
 * in one tap, which is the only way a crash on a phone can be reported without a
 * USB cable and logcat.
 */
@Composable
fun CrashScreen(
    report: String,
    onDismiss: () -> Unit,
    dismissLabel: String = "CONTINUE",
) {
    val palette = Dossier.colors
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current

    Column(
        Modifier
            .fillMaxSize()
            .background(palette.bg)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        MonoLabel("STARTUP DID NOT FINISH")
        Text(
            "Yildirim closed while starting up.",
            color = palette.bone,
            fontSize = 19.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(top = 6.dp),
        )
        Text(
            "The details below are the exact error that stopped it. Copy or share this text — " +
                "it is everything needed to fix the cause.",
            color = palette.muted,
            fontSize = 12.5.sp,
            modifier = Modifier.padding(top = 4.dp, bottom = 12.dp),
        )
        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .clip(Dossier.corner(10.dp))
                .background(palette.panel)
                .padding(12.dp),
        ) {
            SelectionContainer {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                    Text(
                        report,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.5.sp,
                        lineHeight = 15.sp,
                        color = palette.bone,
                    )
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(top = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            DossierButton(
                text = "COPY",
                onClick = { clipboard.setText(AnnotatedString(report)) },
                modifier = Modifier.weight(1f),
            )
            DossierButton(
                text = "SHARE",
                variant = ButtonVariant.GHOST,
                onClick = {
                    val send = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_SUBJECT, "Yildirim crash report")
                        putExtra(Intent.EXTRA_TEXT, report)
                    }
                    ContextCompat.startActivity(
                        context,
                        Intent.createChooser(send, "Share crash report"),
                        null,
                    )
                },
                modifier = Modifier.weight(1f),
            )
        }
        DossierButton(
            text = dismissLabel,
            variant = ButtonVariant.GHOST,
            onClick = onDismiss,
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        )
    }
}
