package com.pricealert.dossier.ui.bento

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pricealert.dossier.data.db.TradeEntity
import com.pricealert.dossier.ui.i18n.Text
import com.pricealert.dossier.ui.journal.journalImages
import com.pricealert.dossier.ui.journal.journalPartial
import com.pricealert.dossier.ui.journal.journalPartialText
import com.pricealert.dossier.ui.theme.Dossier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.File
import java.io.InputStream

/** Native counterpart to remote/js/bento/dossier.js. Evidence is always saved
 * evidence: missing photos never turn into fabricated sample-market candles. */
@Composable
internal fun BentoDossierDetail(
    trade: TradeEntity,
    onDismiss: () -> Unit,
    onEdit: () -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit,
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val b = Dossier.bento
    val images = remember(trade.imagesJson, trade.imagePath) { journalImages(trade).filterNotNull() }
    var imageIndex by remember(trade.id) { mutableStateOf(0) }
    var expanded by remember(trade.id) { mutableStateOf(false) }
    var confirmDelete by remember(trade.id) { mutableStateOf(false) }
    var notice by remember(trade.id) { mutableStateOf("") }
    var bitmap by remember(trade.id) { mutableStateOf<Bitmap?>(null) }
    var loadingImage by remember(trade.id) { mutableStateOf(false) }
    val image = images.getOrNull(imageIndex)
    LaunchedEffect(image?.src) {
        bitmap = null
        loadingImage = image != null
        bitmap = withContext(Dispatchers.IO) {
            runCatching {
                val src = image?.src ?: return@runCatching null
                fun stream(): InputStream? = when {
                    src.startsWith("content:") -> context.contentResolver.openInputStream(Uri.parse(src))
                    src.startsWith("data:image/") -> ByteArrayInputStream(Base64.decode(src.substringAfter(','), Base64.DEFAULT))
                    src.startsWith("file:") -> File(Uri.parse(src).path.orEmpty()).takeIf { it.isFile }?.inputStream()
                    else -> File(src).takeIf { it.isFile }?.inputStream()
                }
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                stream()?.use { BitmapFactory.decodeStream(it, null, bounds) }
                var sample = 1
                while (bounds.outWidth / sample > 1600 || bounds.outHeight / sample > 1600) sample *= 2
                stream()?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) }
            }.getOrNull()
        }
        loadingImage = false
    }
    val summary = remember(trade) {
        "${trade.pair} · ${trade.direction} · ${trade.result} ${trade.pnl}\n" +
            "${trade.journalDate} · ${trade.timeframe} · ${trade.journal}\n" +
            "Entry ${trade.entry} / Stop ${trade.stop} / Target ${trade.target} / Exit ${trade.exit}\n" +
            "${trade.strategy}\n${trade.note}"
    }
    val positive = trade.result.equals("WIN", true) || (!trade.result.equals("LOSS", true) && !trade.pnl.startsWith("-"))
    // An open entry made of several boxes can already carry a realised figure:
    // what the boxes that closed earned. The row's own P&L stays blank until the
    // whole group is decided.
    val partialText = journalPartial(trade)?.let { journalPartialText(it) }
    BentoSheet(trade.pair, "Trade dossier · ${trade.journal}", onDismiss) {
        BentoTileCard(wide = true, tone = BentoTone.VIOLET, art = "ab", pad = BentoPad.LARGE) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                BentoFlowerMark(size = 40.dp, color = b.accent, glyph = trade.pair.take(2), glyphColor = b.onAccent)
                BentoTag(trade.result.ifBlank { "OPEN" }, tone = if (positive) BentoTone.LIME else BentoTone.PLUM)
            }
            BentoValue(trade.pair, fontSize = 26.sp)
            Text(trade.pnl.ifBlank { partialText ?: "Not recorded" },
                fontSize = if (trade.pnl.isBlank() && partialText != null) 24.sp else 42.sp,
                fontWeight = FontWeight.Bold, fontFamily = Dossier.fonts.spaceGrotesk,
                color = if (positive) b.accent else b.rose)
            BentoScrollRow {
                BentoChip(trade.direction.ifBlank { "Direction —" }, sm = true)
                BentoChip(trade.timeframe.ifBlank { "TF —" }, sm = true)
                BentoChip(trade.journalDate.ifBlank { "Date —" }, sm = true)
            }
        }
        BentoTileCard(wide = true, pad = BentoPad.NORMAL) {
            BentoLabel("Chart evidence · ${if (image != null) imageIndex + 1 else 0} / ${images.size}")
            val loadedBitmap = bitmap
            when {
                loadedBitmap != null -> Image(
                    bitmap = loadedBitmap.asImageBitmap(), contentDescription = image?.caption?.ifBlank { "Saved trade chart" },
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxWidth().height(if (expanded) 420.dp else 210.dp).clickable { expanded = !expanded },
                )
                loadingImage -> BentoHint("Loading saved snapshot…")
                image != null -> BentoHint("This saved image could not be read. Other dossier data is still available.")
                else -> {
                    BentoGlyph(
                        "image",
                        size = 44.dp,
                        shape = BentoBadgeShape.FLOWER,
                        flower = Color(0xFFA9C8FF),
                        flowerInk = Color(0xFF1B1426),
                    )
                    BentoValue("No chart snapshot", fontSize = 20.sp)
                    BentoHint("Only your saved evidence appears here. No example chart is substituted.")
                }
            }
            if (image != null) BentoHint(image.caption.ifBlank { "Tap the snapshot to expand or reduce it." })
            if (images.size > 1) BentoScrollRow {
                images.forEachIndexed { index, ref ->
                    BentoChip(ref.caption.ifBlank { "Chart ${index + 1}" }, active = imageIndex == index, sm = true,
                        onClick = { imageIndex = index; expanded = false })
                }
            }
        }
        BentoLabel("Execution · planned vs filled")
        BentoGrid {
            cell { DossierLevel("Entry", trade.entry, BentoTone.SURFACE) }
            cell { DossierLevel("Stop", trade.stop, BentoTone.PLUM) }
            cell { DossierLevel("Target", trade.target, BentoTone.TEAL) }
            cell { DossierLevel("Exit · actual", trade.exit, BentoTone.SURFACE) }
            cell { DossierLevel("Risk / reward", trade.risk, BentoTone.NAVY) }
            cell { DossierLevel("Timeframe", trade.timeframe, BentoTone.VIOLET) }
        }
        BentoTileCard(wide = true, pad = BentoPad.NORMAL) {
            BentoLabel("Strategy & context")
            BentoValue(trade.strategy.ifBlank { "No strategy recorded" }, fontSize = 20.sp)
            if (trade.tags.isNotBlank()) BentoScrollRow {
                trade.tags.split(',').map(String::trim).filter(String::isNotBlank).forEach { BentoChip(it, sm = true) }
            }
        }
        DossierNarrative("Trade thesis · notes", trade.note.ifBlank { "No notes recorded." }, BentoTone.TEAL)
        DossierNarrative("Entry reason", trade.entryReason)
        DossierNarrative("Exit reason", trade.exitReason)
        DossierNarrative("Psychology · emotion", trade.emotion, BentoTone.NAVY)
        DossierNarrative("Review · lesson / mistake", trade.mistake, BentoTone.PLUM)
        BentoPillButton("Edit dossier", onEdit, Modifier.fillMaxWidth(), BentoButtonVariant.ACTION, "pencil")
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BentoPillButton("Share", {
                runCatching { context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"; putExtra(Intent.EXTRA_TEXT, summary)
                }, "Share dossier")) }.onFailure { notice = "No sharing app is available." }
            }, Modifier.weight(1f), BentoButtonVariant.GHOST, "share")
            BentoPillButton("Copy summary", { clipboard.setText(AnnotatedString(summary)); notice = "Summary copied" },
                Modifier.weight(1f), BentoButtonVariant.GHOST, "copy")
        }
        BentoPillButton("Delete dossier", { confirmDelete = true }, Modifier.fillMaxWidth(), BentoButtonVariant.QUIET, "trash")
        if (confirmDelete) BentoTileCard(wide = true, tone = BentoTone.PLUM, pad = BentoPad.NORMAL) {
            BentoValue("Delete this dossier?", fontSize = 20.sp)
            BentoHint("This removes the saved trade. It cannot be undone.")
            BentoPillButton("Confirm delete", onDelete, Modifier.fillMaxWidth(), BentoButtonVariant.ACTION, "trash")
            BentoPillButton("Keep dossier", { confirmDelete = false }, Modifier.fillMaxWidth(), BentoButtonVariant.GHOST)
        }
        if (notice.isNotBlank()) BentoHint(notice)
    }
}

@Composable
private fun DossierLevel(name: String, value: String, tone: BentoTone) {
    BentoTileCard(tone = tone, pad = BentoPad.NORMAL) {
        BentoLabel(name)
        BentoValue(value.ifBlank { "—" }, fontSize = 21.sp)
    }
}

@Composable
private fun DossierNarrative(name: String, value: String, tone: BentoTone = BentoTone.SURFACE) {
    if (value.isBlank()) return
    BentoTileCard(wide = true, tone = tone, pad = BentoPad.NORMAL) {
        BentoLabel(name)
        BentoHint(value)
    }
}
