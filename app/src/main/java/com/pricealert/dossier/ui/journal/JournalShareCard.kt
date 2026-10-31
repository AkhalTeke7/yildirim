package com.pricealert.dossier.ui.journal

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import com.pricealert.dossier.data.db.TradeEntity
import com.pricealert.dossier.ui.components.ButtonVariant
import com.pricealert.dossier.ui.components.DossierButton
import com.pricealert.dossier.ui.components.DossierTextField
import com.pricealert.dossier.ui.components.MonoLabel
import com.pricealert.dossier.ui.theme.Dossier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.NumberFormat
import java.util.Locale

@Composable
fun JournalShareDialog(
    trade: TradeEntity,
    onDismiss: () -> Unit,
    onStoreImage: suspend (Uri) -> String?,
) {
    val palette = Dossier.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sources = remember(trade.id, trade.imagesJson, trade.imagePath) {
        journalImages(trade).filterNotNull().distinctBy { it.src }
    }
    val presets = remember(context) { org.json.JSONObject(context.assets.open("remote/share-presets.json").bufferedReader().use { it.readText() }) }
    val themes = presets.getJSONArray("themes")
    val photos = presets.getJSONArray("images")
    var themeIndex by remember(trade.id) { mutableStateOf(0) }
    var selectedImage by remember(trade.id) { mutableStateOf("asset://remote" + photos.getJSONObject(0).getString("src")) }
    var displayName by remember(trade.id) { mutableStateOf("") }
    var rendered by remember(trade.id) { mutableStateOf<Bitmap?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) scope.launch {
            busy = true
            val stored = runCatching { onStoreImage(uri) }.getOrNull()
            if (stored != null) selectedImage = stored else error = "Could not read that image. Please choose another photo."
            busy = false
        }
    }

    LaunchedEffect(trade, selectedImage, displayName, themeIndex) {
        rendered = null
        error = null
        kotlinx.coroutines.delay(100) // Coalesce typing before decoding/drawing a new preview.
        try {
            rendered = withContext(Dispatchers.IO) { renderJournalShareImage(context, trade, displayName, selectedImage, themes.getJSONObject(themeIndex)) }
        } catch (cancel: kotlinx.coroutines.CancellationException) { throw cancel }
        catch (failure: Exception) { error = failure.message ?: "Could not prepare card" }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = true),
    ) {
        Column(
            Modifier.fillMaxSize().background(palette.bg).verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    MonoLabel("JOURNAL / SHARE RESULT", palette.red)
                    Text("Trade card", fontFamily = Dossier.fonts.fraunces, fontSize = 23.sp, color = palette.bone)
                }
                IconButton(onClick = onDismiss) { Icon(Icons.Filled.Close, "Close", tint = palette.muted) }
            }
            rendered?.let { bitmap ->
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = "Preview of the trade result image",
                    contentScale = ContentScale.FillWidth,
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                        .border(1.dp, palette.line, RoundedCornerShape(10.dp)),
                )
            } ?: Box(Modifier.fillMaxWidth().height(260.dp), contentAlignment = Alignment.Center) {
                Text("Preparing preview…", color = palette.muted)
            }
            MonoLabel("CARD COLORS", palette.dim)
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                repeat(themes.length()) { index ->
                    val theme = themes.getJSONObject(index)
                    DossierButton(theme.getString("label"), { themeIndex = index }, variant = if (index == themeIndex) ButtonVariant.BONE else ButtonVariant.GHOST)
                }
            }
            MonoLabel("NATURE BACKGROUNDS", palette.dim)
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                (0 until photos.length()).toList().chunked(2).forEach { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        row.forEach { index ->
                            val photo = photos.getJSONObject(index)
                            val source = "asset://remote" + photo.getString("src")
                            val thumb = remember(source) {
                                context.assets.open(source.removePrefix("asset://")).use {
                                    android.graphics.BitmapFactory.decodeStream(it, null, android.graphics.BitmapFactory.Options().apply { inSampleSize = 4 })
                                }
                            }
                            Column(Modifier.weight(1f).clip(RoundedCornerShape(10.dp))
                                .border(1.dp, if (source == selectedImage) palette.red else palette.line, RoundedCornerShape(10.dp))
                                .clickable { selectedImage = source }.padding(6.dp)) {
                                thumb?.let { Image(it.asImageBitmap(), photo.getString("label"), Modifier.fillMaxWidth().height(100.dp), contentScale = ContentScale.Crop) }
                                Text(photo.getString("label"), fontSize = 10.sp, color = palette.bone)
                            }
                        }
                        if (row.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
            DossierButton("Color only", { selectedImage = "" }, variant = ButtonVariant.GHOST)
            DossierTextField(
                value = displayName,
                onValueChange = { displayName = it },
                label = "Name on card",
                placeholder = "Your name or handle",
            )
            Column {
                MonoLabel("IMAGE FOR THIS CARD", palette.dim)
                Spacer(Modifier.height(7.dp))
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    sources.forEachIndexed { index, image ->
                        val selected = image.src == selectedImage
                        Box(
                            Modifier.clip(RoundedCornerShape(7.dp))
                                .background(palette.panel)
                                .border(1.dp, if (selected) palette.red else palette.line, RoundedCornerShape(7.dp))
                                .clickable { selectedImage = image.src }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                        ) {
                            val slotLabel = when (image.slot ?: index) {
                                0 -> "01 — 1MIN CHART"
                                1 -> "02 — 15MIN CHART"
                                2 -> "03 — 1H CHART"
                                else -> "JOURNAL IMAGE ${index + 1}"
                            }
                            Text(slotLabel, color = if (selected) palette.bone else palette.muted,
                                fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 10.sp, maxLines = 1)
                        }
                    }
                    if (selectedImage.isNotBlank() && !selectedImage.startsWith("asset://") && sources.none { it.src == selectedImage }) {
                        Box(
                            Modifier.clip(RoundedCornerShape(7.dp)).background(palette.panel)
                                .border(1.dp, palette.red, RoundedCornerShape(7.dp)).padding(horizontal = 10.dp, vertical = 8.dp),
                        ) {
                            Text("Selected photo", color = palette.bone, fontFamily = Dossier.fonts.jetbrainsMono,
                                fontSize = 10.sp, maxLines = 1)
                        }
                    }
                    DossierButton(
                        "Choose photo",
                        onClick = { pickImage.launch("image/*") },
                        variant = ButtonVariant.GHOST,
                        leadingIcon = Icons.Filled.Image,
                    )
                }
            }
            Text(
                "Nature artwork is bundled offline. Trade data is filled automatically; sharing does not change the trade.",
                fontFamily = Dossier.fonts.inter, fontSize = 11.sp, color = palette.dim,
            )
            error?.let { Text(it, color = palette.red, fontSize = 12.sp) }
            DossierButton(
                text = if (busy) "Preparing…" else "Share PNG",
                onClick = {
                    val image = rendered ?: return@DossierButton
                    scope.launch {
                        busy = true
                        error = null
                        runCatching {
                            val uri = withContext(Dispatchers.IO) { writeShareImage(context, image) }
                            val send = Intent(Intent.ACTION_SEND).apply {
                                type = "image/png"
                                putExtra(Intent.EXTRA_STREAM, uri)
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            context.startActivity(Intent.createChooser(send, "Share trade result"))
                        }.onFailure { error = it.message ?: "Could not share the image" }
                        busy = false
                    }
                },
                enabled = !busy && displayName.isNotBlank() && rendered != null,
                leadingIcon = Icons.Filled.Share,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(12.dp))
        }
    }
}

private fun writeShareImage(context: Context, bitmap: Bitmap): Uri {
    val folder = File(context.cacheDir, "share_cards").apply { mkdirs() }
    val file = File(folder, "trade-result-${System.currentTimeMillis()}.png")
    file.outputStream().use { stream ->
        check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)) { "Could not encode PNG" }
    }
    return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
}

private fun renderJournalShareImage(context: Context, trade: TradeEntity, name: String, imageSrc: String, theme: org.json.JSONObject): Bitmap {
    val width = 1080
    val height = 1440
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    fun color(key: String) = Color.parseColor(theme.getString(key))
    val bg = color("bg"); val ink = color("ink"); val muted = color("muted"); val border = color("border")
    val result = journalOutcome(trade)
    val accent = color(when (result) { "WIN" -> "win"; "LOSS" -> "loss"; else -> "be" })
    val serif = context.resources.getFont(com.pricealert.dossier.R.font.fraunces_variable)
    val mono = context.resources.getFont(com.pricealert.dossier.R.font.jetbrains_mono_variable)
    fun text(value: String, x: Float, y: Float, size: Float, tint: Int, maxWidth: Float = 936f, display: Boolean = false, align: Paint.Align = Paint.Align.LEFT) {
        val paint = android.text.TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = tint; textSize = size; typeface = if (display) Typeface.create(serif, Typeface.BOLD) else mono; textAlign = align
        }
        val clean = value.replace('\n', ' ')
        val fitted = android.text.TextUtils.ellipsize(clean, paint, maxWidth, android.text.TextUtils.TruncateAt.END)
        canvas.drawText(fitted.toString(), x, y, paint)
    }
    fun line(y: Float) { canvas.drawLine(72f, y, 1008f, y, Paint().apply { color = border; strokeWidth = 2f }) }
    canvas.drawColor(bg)
    canvas.drawRoundRect(RectF(6f, 6f, 1074f, 1434f), 36f, 36f,
        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = border; style = Paint.Style.STROKE; strokeWidth = 3f })
    text("YILDIRIM / JOURNAL", 72f, 110f, 24f, muted, 620f)
    text(journalTradeDate(trade), 1008f, 110f, 24f, muted, 300f, align = Paint.Align.RIGHT)
    val photo = when {
        imageSrc.startsWith("asset://") -> context.assets.open(imageSrc.removePrefix("asset://")).use { android.graphics.BitmapFactory.decodeStream(it) }
        imageSrc.isNotBlank() -> decodeJournalImage(imageSrc)
        else -> null
    }
    if (imageSrc.isNotBlank() && photo == null) { bitmap.recycle(); error("Could not load the selected image") }
    val frame = RectF(72f, 152f, 1008f, 652f)
    canvas.save()
    canvas.clipPath(android.graphics.Path().apply { addRoundRect(frame, 22f, 22f, android.graphics.Path.Direction.CW) })
    if (photo != null) {
        canvas.drawBitmap(photo, cropRect(photo.width, photo.height, 936, 500), frame, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        photo.recycle()
    } else {
        canvas.drawRect(frame, Paint().apply { shader = android.graphics.LinearGradient(72f, 152f, 1008f, 652f, border, bg, android.graphics.Shader.TileMode.CLAMP) })
    }
    canvas.restore()
    text(trade.pair.uppercase(Locale.ROOT), 72f, 748f, 68f, ink, 690f, display = true)
    canvas.drawRoundRect(RectF(824f, 699f, 1008f, 758f), 28f, 28f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent; alpha = 25 })
    text(result, 916f, 739f, 27f, accent, 160f, align = Paint.Align.CENTER)
    text("${trade.direction.uppercase(Locale.ROOT)} · ${journalStrategies(trade).joinToString(" / ")}", 72f, 812f, 26f, muted)
    line(850f)
    text("REALIZED PNL", 72f, 912f, 24f, muted)
    val pnl = journalPnl(trade.pnl)
    val number = pnl?.let { NumberFormat.getNumberInstance(Locale.US).apply { maximumFractionDigits = 2; minimumFractionDigits = 2 }.format(it) } ?: trade.pnl.ifBlank { "—" }
    text("${if ((pnl ?: 0.0) > 0) "+" else ""}$number USD", 72f, 1022f, 102f, accent, display = true)
    line(1092f)
    listOf("ENTRY" to trade.entry, "EXIT" to trade.exit, "STRATEGY" to journalStrategies(trade).firstOrNull().orEmpty()).forEachIndexed { index, (label, value) ->
        val x = 72f + 312f * index
        text(label, x, 1154f, 23f, muted, 290f)
        text(value.ifBlank { "—" }, x, 1228f, 46f, ink, 290f, display = true)
    }
    text(trade.note.trim(), 72f, 1283f, 22f, muted)
    line(1320f)
    text(name.trim().ifBlank { "Your name" }, 72f, 1390f, 42f, ink, 540f, display = true)
    text("TRADE DOSSIER", 1008f, 1390f, 22f, muted, 360f, align = Paint.Align.RIGHT)
    return bitmap
}

private fun cropRect(sourceWidth: Int, sourceHeight: Int, targetWidth: Int, targetHeight: Int): Rect {
    val targetRatio = targetWidth.toFloat() / targetHeight
    val sourceRatio = sourceWidth.toFloat() / sourceHeight
    return if (sourceRatio > targetRatio) {
        val width = (sourceHeight * targetRatio).toInt().coerceAtMost(sourceWidth)
        val left = (sourceWidth - width) / 2
        Rect(left, 0, left + width, sourceHeight)
    } else {
        val height = (sourceWidth / targetRatio).toInt().coerceAtMost(sourceHeight)
        val top = (sourceHeight - height) / 2
        Rect(0, top, sourceWidth, top + height)
    }
}
