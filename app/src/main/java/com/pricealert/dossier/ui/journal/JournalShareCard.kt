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
    var selectedImage by remember(trade.id) { mutableStateOf(sources.firstOrNull()?.src.orEmpty()) }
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

    LaunchedEffect(trade, selectedImage, displayName) {
        rendered = null
        rendered = withContext(Dispatchers.IO) { renderJournalShareImage(trade, displayName, selectedImage) }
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
                    if (selectedImage.isNotBlank() && sources.none { it.src == selectedImage }) {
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
                if (selectedImage.isBlank()) "Choose a journal image or a photo to enable sharing. Trade details are filled automatically." else "Pair, direction, result, PnL, entry, exit, date and journal notes are filled from this trade.",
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
                enabled = !busy && displayName.isNotBlank() && selectedImage.isNotBlank() && rendered != null,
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

private fun renderJournalShareImage(trade: TradeEntity, name: String, imageSrc: String): Bitmap {
    val width = 1080
    val height = 1350
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val ink = Color.rgb(14, 15, 17)
    val panel = Color.rgb(20, 22, 25)
    val white = Color.rgb(244, 240, 229)
    val muted = Color.rgb(160, 161, 158)
    val green = Color.rgb(103, 221, 158)
    val red = Color.rgb(240, 91, 86)
    val accent = if ((journalPnl(trade.pnl) ?: 0.0) >= 0) green else red
    val imageHeight = 740f

    canvas.drawColor(ink)
    val photo = imageSrc.takeIf(String::isNotBlank)?.let(::decodeJournalImage)
    if (photo != null) {
        val src = cropRect(photo.width, photo.height, width, imageHeight.toInt())
        canvas.drawBitmap(photo, src, RectF(0f, 0f, width.toFloat(), imageHeight), Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        photo.recycle()
    } else {
        val back = Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = android.graphics.LinearGradient(0f, 0f, width.toFloat(), imageHeight, Color.rgb(26, 31, 44), Color.rgb(33, 19, 29), android.graphics.Shader.TileMode.CLAMP) }
        canvas.drawRect(0f, 0f, width.toFloat(), imageHeight, back)
        val grid = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(35, 225, 226, 225); strokeWidth = 1f }
        for (x in 0..width step 90) canvas.drawLine(x.toFloat(), 0f, x.toFloat(), imageHeight, grid)
        for (y in 20..imageHeight.toInt() step 90) canvas.drawLine(0f, y.toFloat(), width.toFloat(), y.toFloat(), grid)
        val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent; strokeWidth = 7f; style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
        val path = android.graphics.Path().apply {
            moveTo(0f, imageHeight * .72f); cubicTo(width * .18f, imageHeight * .56f, width * .24f, imageHeight * .79f, width * .37f, imageHeight * .62f)
            cubicTo(width * .48f, imageHeight * .49f, width * .54f, imageHeight * .63f, width * .66f, imageHeight * .4f)
            cubicTo(width * .79f, imageHeight * .18f, width * .87f, imageHeight * .43f, width.toFloat(), imageHeight * .23f)
        }
        canvas.drawPath(path, line)
    }
    val shade = Paint().apply { shader = android.graphics.LinearGradient(0f, 0f, 0f, imageHeight, Color.argb(150, 0, 0, 0), Color.argb(0, 0, 0, 0), android.graphics.Shader.TileMode.CLAMP) }
    canvas.drawRect(0f, 0f, width.toFloat(), imageHeight, shade)

    fun text(value: String, x: Float, y: Float, size: Float, color: Int, bold: Boolean = false, align: Paint.Align = Paint.Align.LEFT) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color; textSize = size; typeface = Typeface.create("sans-serif", if (bold) Typeface.BOLD else Typeface.NORMAL); textAlign = align
        }
        canvas.drawText(value, x, y, paint)
    }
    fun fit(value: String, maxWidth: Float, size: Float, bold: Boolean = false): String {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = size; typeface = Typeface.create("sans-serif", if (bold) Typeface.BOLD else Typeface.NORMAL) }
        return android.text.TextUtils.ellipsize(value, android.text.TextPaint(paint), maxWidth, android.text.TextUtils.TruncateAt.END).toString()
    }

    text("ORKHON  /  JOURNAL", 58f, 75f, 25f, white, bold = true)
    text(journalTradeDate(trade), width - 58f, 75f, 23f, white, align = Paint.Align.RIGHT)
    val result = journalOutcome(trade)
    val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(215, 14, 15, 17) }
    canvas.drawRoundRect(RectF(58f, 105f, 230f, 158f), 22f, 22f, badgePaint)
    text(result, 144f, 141f, 24f, accent, bold = true, align = Paint.Align.CENTER)

    canvas.drawRect(0f, imageHeight, width.toFloat(), height.toFloat(), Paint().apply { color = panel })
    text(fit(trade.pair.uppercase(Locale.ROOT), 630f, 48f, true), 58f, 802f, 48f, white, bold = true)
    text("${trade.direction.uppercase(Locale.ROOT)}  ·  ${result}", width - 58f, 800f, 23f, accent, bold = true, align = Paint.Align.RIGHT)
    text("REALIZED PNL", 58f, 866f, 22f, muted, bold = true)
    val pnl = journalPnl(trade.pnl)
    val pnlText = pnl?.let { NumberFormat.getNumberInstance(Locale.US).apply { maximumFractionDigits = 2; minimumFractionDigits = 2 }.format(it) }
        ?: trade.pnl.ifBlank { "—" }
    text(fit("${if ((pnl ?: 0.0) > 0) "+" else ""}$pnlText USD", width - 116f, 82f, true), 58f, 966f, 82f, accent, bold = true)

    val divider = Paint().apply { color = Color.rgb(55, 57, 60); strokeWidth = 2f }
    canvas.drawLine(58f, 1000f, width - 58f, 1000f, divider)
    val columns = listOf("ENTRY" to trade.entry, "EXIT" to trade.exit, "STRATEGY" to journalStrategies(trade).firstOrNull().orEmpty().ifBlank { "—" })
    val colWidth = (width - 116f) / 3f
    columns.forEachIndexed { index, (label, value) ->
        val x = 58f + colWidth * index
        text(label, x, 1047f, 18f, muted, bold = true)
        text(fit(value.ifBlank { "—" }, colWidth - 18f, 26f, true), x, 1089f, 26f, white, bold = true)
    }
    canvas.drawLine(58f, 1120f, width - 58f, 1120f, divider)
    val note = trade.note.trim().replace('\n', ' ').take(96)
    if (note.isNotBlank()) text(fit(note, width - 116f, 22f), 58f, 1163f, 22f, muted)
    val handle = name.trim()
    text(fit(handle, 600f, 27f, true), 58f, 1286f, 27f, white, bold = true)
<<<<<<< HEAD
    text("TRADE DOSSIER  ·  PRICE-ALERT", width - 58f, 1286f, 17f, muted, align = Paint.Align.RIGHT)
=======
    text("TRADE DOSSIER  ·  YILDIRIM", width - 58f, 1286f, 17f, muted, align = Paint.Align.RIGHT)
>>>>>>> f78e222c67aeb09e84429e3f5b0ab5e2be289ddb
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
