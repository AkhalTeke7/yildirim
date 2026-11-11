package com.pricealert.dossier.ui.admin
import com.pricealert.dossier.ui.theme.corner

import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import com.pricealert.dossier.data.admin.FeedbackRelay
import com.pricealert.dossier.ui.components.clipboardImageUri
import com.pricealert.dossier.ui.components.DossierTextField
import com.pricealert.dossier.ui.components.LineIcon
import com.pricealert.dossier.ui.components.MonoLabel
import com.pricealert.dossier.ui.theme.Dossier
import kotlinx.coroutines.launch

private const val MAX_MESSAGE = 4000

/**
 * The user's line to the Yildirim team — a bug report or a feature request, an optional
 * screenshot of what they were looking at, and nothing else. Everything lands in the
 * admin panel's «بازخورد» tab through [FeedbackRelay]; this screen never talks to the
 * Worker directly.
 */
@Composable
fun FeedbackScreen() {
    val p = Dossier.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var kind by remember { mutableStateOf("bug") }
    var message by remember { mutableStateOf("") }
    var imageUri by remember { mutableStateOf<Uri?>(null) }
    var sending by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var sent by remember { mutableStateOf(false) }

    val preview by produceState<ImageBitmap?>(null, imageUri) {
        value = imageUri?.let { decodePreview(context.contentResolver, it) }
    }

    val pickMedia = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) { imageUri = uri; error = "" }
    }

    // Screenshots on the clipboard paste in through the same imageUri slot — the
    // helper copies the bytes to our cache first, so nothing depends on the clip.
    fun pasteScreenshot() {
        val pasted = clipboardImageUri(context)
        if (pasted == null) {
            error = "No readable image on the clipboard — save the screenshot first."
            return
        }
        imageUri = pasted
        error = ""
    }

    Column(
        Modifier.fillMaxSize().background(p.bg).verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp).padding(bottom = 28.dp),
    ) {
        Spacer(Modifier.height(4.dp))
        MonoLabel("STRAIGHT TO THE TEAM", p.dim)
        BasicText(
            "Feedback",
            Modifier.padding(top = 4.dp),
            style = TextStyle(color = p.bone, fontSize = 22.sp, fontWeight = FontWeight.SemiBold),
        )
        BasicText(
            "Report a bug or ask for a new feature. The report, the screenshot, your device model and app version go to the team — nobody else sees them.",
            Modifier.padding(top = 6.dp, bottom = 16.dp),
            style = TextStyle(color = p.muted, fontSize = 13.sp, lineHeight = 19.sp),
        )

        // What this is about — the web dashboard shows the same two choices.
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            KindChip("bug", "Bug report", kind == "bug", { kind = "bug"; error = "" }, Modifier.weight(1f))
            KindChip("sparkles", "Feature request", kind == "feature", { kind = "feature"; error = "" }, Modifier.weight(1f))
        }
        Spacer(Modifier.height(12.dp))

        DossierTextField(
            message,
            { input -> message = input.take(MAX_MESSAGE); error = "" },
            "MESSAGE",
            singleLine = false,
            minLines = 5,
            placeholder = if (kind == "bug") {
                "What happened? What did you expect? Steps to reproduce help a lot."
            } else {
                "What should the app be able to do? Who is it for?"
            },
        )
        BasicText(
            "${message.length} / $MAX_MESSAGE",
            Modifier.align(Alignment.End).padding(top = 4.dp, bottom = 12.dp),
            style = TextStyle(color = p.dim, fontSize = 11.sp),
        )

        // The screenshot — the whole point of a bug report with a picture attached.
        if (imageUri == null) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    Modifier.weight(1f).clip(Dossier.corner(8.dp))
                        .border(1.dp, p.lineStrong, Dossier.corner(8.dp))
                        .clickable { pickMedia.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                        .padding(horizontal = 14.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    LineIcon("image", size = 17.dp, tint = p.muted)
                    Spacer(Modifier.width(10.dp))
                    BasicText(
                        "Attach a screenshot",
                        style = TextStyle(color = p.muted, fontSize = 13.sp),
                    )
                }
                Row(
                    Modifier.weight(1f).clip(Dossier.corner(8.dp))
                        .border(1.dp, p.lineStrong, Dossier.corner(8.dp))
                        .clickable { pasteScreenshot() }
                        .padding(horizontal = 14.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    LineIcon("plus", size = 17.dp, tint = p.muted)
                    Spacer(Modifier.width(10.dp))
                    BasicText(
                        "Paste screenshot",
                        style = TextStyle(color = p.muted, fontSize = 13.sp),
                    )
                }
            }
        } else {
            Column(
                Modifier.fillMaxWidth().clip(Dossier.corner(12.dp)).background(p.panel)
                    .border(1.dp, p.line, Dossier.corner(12.dp)),
            ) {
                preview?.let {
                    Image(
                        it, contentDescription = "Screenshot to attach",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxWidth().heightIn(max = 240.dp),
                    )
                }
                Row(
                    Modifier.fillMaxWidth().clickable { imageUri = null }.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    LineIcon("trash", size = 15.dp, tint = p.red)
                    Spacer(Modifier.width(8.dp))
                    BasicText("Remove screenshot", style = TextStyle(color = p.red, fontSize = 12.sp))
                }
            }
        }

        if (error.isNotEmpty()) {
            BasicText(
                error,
                Modifier.padding(top = 12.dp),
                style = TextStyle(color = p.red, fontSize = 12.sp, lineHeight = 17.sp),
            )
        }
        if (sent) {
            Column(
                Modifier.fillMaxWidth().padding(top = 12.dp).clip(Dossier.corner(8.dp))
                    .background(p.panel2).border(1.dp, p.up, Dossier.corner(8.dp)).padding(14.dp),
            ) {
                BasicText(
                    "Received — thank you!",
                    style = TextStyle(color = p.up, fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
                )
                BasicText(
                    "The team reads every report in the admin panel. You'll see fixes land in updates.",
                    Modifier.padding(top = 4.dp),
                    style = TextStyle(color = p.muted, fontSize = 12.sp, lineHeight = 17.sp),
                )
            }
        }

        Spacer(Modifier.height(16.dp))
        val ready = message.trim().length >= 3 && !sending
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            Row(
                Modifier.clip(Dossier.corner(6.dp))
                    .background(if (ready) p.filled else p.panel2)
                    .clickable(enabled = ready) {
                        sending = true; error = ""
                        scope.launch {
                            val image = imageUri?.let { FeedbackRelay.encodeFeedbackImage(context, it) }
                            if (imageUri != null && image == null) {
                                error = "The attached image could not be decoded — remove it or pick another."
                                sending = false
                                return@launch
                            }
                            val failure = runCatching {
                                FeedbackRelay.send(context, kind, message.trim(), image, platform = "android")
                            }.exceptionOrNull()
                            if (failure != null) {
                                error = failure.message ?: "The report could not reach the team. Try again in a moment."
                            } else {
                                message = ""; imageUri = null; sent = true
                            }
                            sending = false
                        }
                    }
                    .padding(horizontal = 18.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LineIcon("send", size = 15.dp, tint = if (ready) p.onFilled else p.dim)
                Spacer(Modifier.width(8.dp))
                BasicText(
                    if (sending) "SENDING…" else "SEND TO THE TEAM",
                    style = TextStyle(
                        color = if (ready) p.onFilled else p.dim,
                        fontSize = 12.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp,
                    ),
                )
            }
        }
    }
}

@Composable
private fun KindChip(
    icon: String,
    label: String,
    on: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val p = Dossier.colors
    Row(
        modifier
            .clip(Dossier.corner(999.dp))
            .background(if (on) p.panel2 else androidx.compose.ui.graphics.Color.Transparent)
            .border(1.dp, if (on) p.lineStrong else p.line, Dossier.corner(999.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 11.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LineIcon(icon, size = 15.dp, tint = if (on) p.bone else p.muted)
        Spacer(Modifier.width(8.dp))
        BasicText(
            label,
            style = TextStyle(
                color = if (on) p.bone else p.muted,
                fontSize = 13.sp,
                fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
            ),
        )
    }
}

/** Decode for display only: enough pixels to fill the preview, never full resolution. */
private fun decodePreview(resolver: android.content.ContentResolver, uri: Uri): ImageBitmap? =
    runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        val sample = generateSequence(1) { it * 2 }.first { bounds.outWidth / it <= 800 || bounds.outHeight / it <= 800 }
            .coerceAtMost(16)
        resolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        }?.asImageBitmap()
    }.getOrNull()
