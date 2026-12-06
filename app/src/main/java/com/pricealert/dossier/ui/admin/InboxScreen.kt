package com.pricealert.dossier.ui.admin
import com.pricealert.dossier.ui.theme.corner

import android.Manifest
import android.content.pm.PackageManager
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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.pricealert.dossier.data.admin.AdminImages
import com.pricealert.dossier.data.admin.InboxItem
import com.pricealert.dossier.data.admin.InboxStore
import com.pricealert.dossier.ui.theme.Dossier
import java.util.Locale

/** Everything the admin has announced to this device, newest first. */
@Composable
fun InboxScreen() {
    val p = Dossier.colors
    val context = LocalContext.current
    val list by InboxStore.items.collectAsState()
    var confirmDelete by remember { mutableStateOf(false) }
    if (confirmDelete) InboxDeleteDialog(
        onDismiss = { confirmDelete = false },
        onConfirm = { confirmDelete = false; InboxStore.clear(context) },
    )
    // One clock for the whole list, so every card's "ago" is measured from the
    // same instant; a card is not re-timed by an unrelated recomposition.
    val now = remember(list) { System.currentTimeMillis() }

    // Opening a message is what marks it read (the sheet queues the `opened`
    // receipt), so the dots clear one card at a time instead of all at once when
    // the user backs out. Messages left untouched stay visibly new. The open
    // message is held by id, not by value, so the sheet always draws the current
    // copy — including its `read` flag the moment the sheet marks it read.
    var openId by remember { mutableStateOf<Long?>(null) }
    val open = list.firstOrNull { it.id == openId }
    // A sync can revoke a message while its sheet is open. The sheet closes rather
    // than keep showing a copy of something the admin took back.
    LaunchedEffect(openId, open) { if (openId != null && open == null) openId = null }
    if (open != null) {
        InboxArticleSheet(item = open, onDismiss = { openId = null })
    }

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
                    "Delete all",
                    Modifier.clip(Dossier.corner(8.dp)).clickable { confirmDelete = true }.padding(8.dp),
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
                items(list, key = { it.id }) { item ->
                    InboxCard(item, now, onOpen = { openId = item.id })
                }
            }
        }
    }
}

@Composable
private fun InboxCard(item: InboxItem, now: Long, onOpen: () -> Unit) {
    val p = Dossier.colors
    val picture by produceState<ImageBitmap?>(null, item.imageUrl) {
        value = AdminImages.load(item.imageUrl, maxDim = 256)?.asImageBitmap()
    }
    val accent = when (item.level) {
        "critical" -> p.red
        "warning" -> p.accent
        else -> p.muted
    }
    // The list shows an excerpt, not the article: the body's markdown marks are
    // stripped and the cut lands on a word boundary.
    val excerpt = remember(item.body) { InboxFormat.excerpt(item.body, 200) }
    // The whole card is the tap target now that the article lives behind it; the
    // separate "Open link" button that used to sit here moved into the sheet,
    // where it is one of the article's own buttons and can be styled or omitted
    // by the server.
    Row(
        Modifier.fillMaxWidth().clip(Dossier.corner(14.dp)).background(p.panel)
            .border(1.dp, if (item.read) p.line else accent, Dossier.corner(14.dp))
            .clickable(onClick = onOpen)
            .padding(11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val thumb = picture
        if (thumb != null) {
            Box(Modifier.size(56.dp).clip(Dossier.corner(11.dp)).background(p.panel2)) {
                Image(
                    thumb,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            Spacer(Modifier.width(12.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            // Eyebrow: severity in words (skipped for a plain update) and, for a
            // message nobody has opened yet, the dot that makes it findable.
            if (InboxFormat.hasLevel(item.level) || !item.read) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    if (!item.read) {
                        Box(Modifier.size(7.dp).clip(CircleShape).background(accent))
                    }
                    if (InboxFormat.hasLevel(item.level)) {
                        BasicText(
                            InboxFormat.levelLabel(item.level).uppercase(Locale.US),
                            Modifier
                                .clip(Dossier.corner(999.dp))
                                .border(1.dp, if (item.level == "critical") p.red else p.line, Dossier.corner(999.dp))
                                .padding(horizontal = 7.dp, vertical = 2.dp),
                            style = TextStyle(
                                color = if (item.level == "critical") p.red else p.muted,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 0.8.sp,
                            ),
                        )
                    }
                }
            }
            BasicText(
                item.title,
                Modifier.fillMaxWidth(),
                style = TextStyle(
                    color = p.bone,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    lineHeight = 20.sp,
                    textDirection = inboxTextDirection,
                    textAlign = inboxTextAlignFor(item.title),
                ),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (excerpt.isNotBlank()) {
                BasicText(
                    excerpt,
                    Modifier.fillMaxWidth(),
                    style = TextStyle(
                        color = p.muted,
                        fontSize = 12.5.sp,
                        lineHeight = 17.sp,
                        textDirection = inboxTextDirection,
                        textAlign = inboxTextAlignFor(excerpt),
                    ),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            BasicText(
                InboxFormat.metaLine(now, item.publishedAt),
                Modifier.fillMaxWidth(),
                style = TextStyle(color = p.muted, fontSize = 10.5.sp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(6.dp))
        BasicText("›", style = TextStyle(color = p.muted, fontSize = 20.sp))
    }
}

/** Shared phone confirmation; deletion always goes through InboxStore receipts. */
@Composable
internal fun InboxDeleteDialog(onDismiss: () -> Unit, onConfirm: () -> Unit) {
    val p = Dossier.colors
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = p.panel,
        titleContentColor = p.bone,
        textContentColor = p.muted,
        title = { BasicText("Delete all announcements?", style = TextStyle(color = p.bone, fontSize = 20.sp)) },
        text = { BasicText("All messages will be removed from your inbox. This cannot be undone.", style = TextStyle(color = p.muted, fontSize = 14.sp)) },
        confirmButton = {
            androidx.compose.material3.TextButton(onClick = onConfirm) {
                BasicText("Delete all", style = TextStyle(color = p.red, fontSize = 14.sp))
            }
        },
        dismissButton = {
            androidx.compose.material3.TextButton(onClick = onDismiss) {
                BasicText("Cancel", style = TextStyle(color = p.bone, fontSize = 14.sp))
            }
        },
    )
}
