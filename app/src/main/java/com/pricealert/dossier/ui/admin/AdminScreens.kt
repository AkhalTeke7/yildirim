package com.pricealert.dossier.ui.admin
import com.pricealert.dossier.ui.theme.corner

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pricealert.dossier.data.admin.FeatureGate
import com.pricealert.dossier.ui.theme.Dossier

/** Full-page notice in the app's own palette. */
@Composable
private fun Notice(title: String, message: String, action: String? = null, onAction: () -> Unit = {}) {
    val p = Dossier.colors
    Box(
        Modifier.fillMaxSize().background(p.bg)
            // Swallow touches so nothing underneath can be tapped while this is up.
            .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } }
            .padding(32.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            BasicText(title, style = TextStyle(color = p.bone, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center))
            BasicText(message, style = TextStyle(color = p.muted, fontSize = 14.sp, textAlign = TextAlign.Center))
            if (action != null) {
                Box(
                    Modifier.clip(Dossier.corner(10.dp)).background(p.filled)
                        .border(1.dp, p.lineStrong, Dossier.corner(10.dp))
                        .clickable(onClick = onAction).padding(horizontal = 20.dp, vertical = 10.dp),
                ) { BasicText(action, style = TextStyle(color = p.onFilled, fontSize = 14.sp, fontWeight = FontWeight.Medium)) }
            }
        }
    }
}

/**
 * Wrap a screen with this to let the admin switch it off:
 * `composable("ai") { Gated("ai") { AiScreen() } }`.
 */
@Composable
fun Gated(feature: String, content: @Composable () -> Unit) {
    val gate by FeatureGate.state.collectAsState()
    if (gate.enabled(feature)) content()
    else Notice("Unavailable", FeatureGate.message(feature))
}

/**
 * Drawn over the whole app: maintenance mode and the forced-update wall. Both come from
 * the admin panel. Returns without drawing anything in the normal case.
 */
@Composable
fun AdminOverlay() {
    val gate by FeatureGate.state.collectAsState()
    val context = LocalContext.current
    when {
        gate.maintenance -> Notice(
            "Down for maintenance",
            gate.maintenanceMessage.ifBlank { "We'll be back shortly." },
        )
        gate.updateRequired -> Notice(
            "Update required",
            "This version is no longer supported. Please install the latest one.",
            action = if (gate.updateUrl.startsWith("https://")) "Get the update" else null,
            onAction = {
                runCatching {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(gate.updateUrl)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            },
        )
    }
}
