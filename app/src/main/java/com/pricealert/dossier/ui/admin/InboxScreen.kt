package com.pricealert.dossier.ui.admin

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.pricealert.dossier.data.admin.AdminImages
import com.pricealert.dossier.data.admin.InboxItem
import com.pricealert.dossier.data.admin.InboxStore
import com.pricealert.dossier.ui.theme.Dossier
import java.text.DateFormat
import java.util.Date

/** Everything the admin has announced to this device, newest first. */
@Composable
fun InboxScreen() {
    val p = Dossier.colors
    val context = LocalContext.current
    val list by InboxStore.items.collectAsState()

    // Leaving the screen is what counts as having read it; the "new" dots stay while it is open.
    DisposableEffect(Unit) { onDispose { InboxStore.markAllRead(context) } }

    // Ask for the notification permission *here* as well as on the alerts screen.
    // Admin announcements are delivered as notifications from the sync loop, but
    // the only place that ever requested POST_NOTIFICATIONS was AlertScreen — so a
    // trader who never armed an alert heard nothing, and AdminNotifier.show()
    // returned false without saying why. Opening the inbox is the moment the
    // permission is obviously about announcements, so it is the right place to ask.
    var canNotify by remember {
        mutableStateOf(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                    PackageManager.PERMISSION_GRANTED
            } else true,
        )
    }
    val notifLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted -> canNotify = granted }
    LaunchedEffect(Unit) {
        if (!canNotify && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    Column(Modifier.fillMaxSize().background(p.bg)) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            BasicText("Inbox", Modifier.weight(1f), style = TextStyle(color = p.bone, fontSize = 22.sp, fontWeight = FontWeight.SemiBold))
            if (list.isNotEmpty()) {
                BasicText(
                    "Clear all",
                    Modifier.clip(RoundedCornerShape(8.dp)).clickable { InboxStore.clear(context) }.padding(8.dp),
                    style = TextStyle(color = p.muted, fontSize = 13.sp),
                )
            }
        }
        if (list.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                BasicText("No announcements yet.", style = TextStyle(color = p.muted, fontSize = 14.sp))
            }
        } else {
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(list, key = { it.id }) { InboxCard(it) }
            }
        }
    }
}

@Composable
private fun InboxCard(item: InboxItem) {
    val p = Dossier.colors
    val context = LocalContext.current
    val picture by produceState<ImageBitmap?>(null, item.imageUrl) {
        value = AdminImages.load(item.imageUrl)?.asImageBitmap()
    }
    val accent = when (item.level) {
        "critical" -> p.red
        "warning" -> p.accent
        else -> p.muted
    }
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(p.panel)
            .border(1.dp, if (item.read) p.line else accent, RoundedCornerShape(14.dp)),
    ) {
        picture?.let {
            Image(it, contentDescription = item.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxWidth().heightIn(max = 220.dp))
        }
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (!item.read) Box(Modifier.padding(end = 8.dp).size(8.dp).clip(CircleShape).background(accent))
                BasicText(item.title, Modifier.weight(1f), style = TextStyle(color = p.bone, fontSize = 16.sp, fontWeight = FontWeight.SemiBold))
            }
            BasicText(item.body, style = TextStyle(color = p.bone, fontSize = 14.sp, lineHeight = 20.sp))
            BasicText(
                DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(item.publishedAt * 1000)),
                style = TextStyle(color = p.muted, fontSize = 12.sp),
            )
            if (item.url.startsWith("https://")) {
                BasicText(
                    "Open link",
                    Modifier.clip(RoundedCornerShape(8.dp)).background(p.filled)
                        .clickable {
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(item.url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                            }
                        }
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    style = TextStyle(color = p.onFilled, fontSize = 13.sp, fontWeight = FontWeight.Medium),
                )
            }
        }
    }
}
