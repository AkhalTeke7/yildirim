package com.pricealert.dossier.ui.journal

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.pricealert.dossier.PriceAlertApp
import com.pricealert.dossier.data.TRACKED_PAIRS
import com.pricealert.dossier.data.db.TradeEntity
import com.pricealert.dossier.ui.components.ButtonVariant
import com.pricealert.dossier.ui.components.DossierButton
import com.pricealert.dossier.ui.components.DossierCard
import com.pricealert.dossier.ui.components.DossierTextField
import com.pricealert.dossier.ui.components.FadeUp
import com.pricealert.dossier.ui.components.MonoLabel
import com.pricealert.dossier.ui.components.SectionLabel
import com.pricealert.dossier.ui.theme.Dossier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class JournalViewModel(app: Application) : AndroidViewModel(app) {
    private val container = app as PriceAlertApp
    private val dao = container.db.tradeDao()

    val trades = dao.observeAll().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    fun upsert(trade: TradeEntity) = viewModelScope.launch { dao.upsert(trade) }
    fun delete(trade: TradeEntity) = viewModelScope.launch {
        trade.imagePath?.let { runCatching { File(it).delete() } }
        dao.delete(trade)
    }

    /** Compresses a picked image on-device into internal storage, same spirit as the web's canvas compression. */
    suspend fun storeImage(uri: Uri): String? = withContext(Dispatchers.IO) {
        val context = getApplication<Application>()
        runCatching {
            val dir = File(context.filesDir, "journal").apply { mkdirs() }
            val target = File(dir, "j_${System.currentTimeMillis()}.jpg")
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            var sample = 1
            var maxDim = maxOf(bounds.outWidth, bounds.outHeight)
            while (maxDim / sample > 720) sample *= 2
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            val bmp = context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, opts)
            } ?: return@runCatching null
            target.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 72, it) }
            target.absolutePath
        }.getOrNull()
    }

    fun exportJson(): String {
        val list = trades.value
        val arr = JSONArray()
        list.forEach { t ->
            arr.put(
                JSONObject()
                    .put("pair", t.pair)
                    .put("direction", t.direction)
                    .put("strategy", t.strategy)
                    .put("entry", t.entry)
                    .put("exit", t.exit)
                    .put("pnl", t.pnl)
                    .put("result", t.result)
                    .put("note", t.note)
                    .put("createdAt", t.createdAt)
            )
        }
        return JSONObject().put("version", 1).put("trades", arr).toString(2)
    }

    fun importJson(text: String) = viewModelScope.launch {
        val arr = runCatching {
            JSONObject(text).optJSONArray("trades") ?: JSONArray(text)
        }.getOrNull() ?: return@launch
        for (i in 0 until arr.length()) {
            // Skip malformed entries instead of aborting the whole import.
            val o = runCatching { arr.getJSONObject(i) }.getOrNull() ?: continue
            runCatching {
                dao.upsert(
                    TradeEntity(
                        pair = o.optString("pair", TRACKED_PAIRS.first().pair),
                        direction = o.optString("direction", "Long"),
                        strategy = o.optString("strategy"),
                        entry = o.optString("entry"),
                        exit = o.optString("exit"),
                        pnl = o.optString("pnl"),
                        result = o.optString("result", "breakeven"),
                        note = o.optString("note"),
                        imagePath = null,
                        createdAt = o.optLong("createdAt", System.currentTimeMillis()),
                    )
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun JournalScreen(viewModel: JournalViewModel = androidx.lifecycle.viewmodel.compose.viewModel()) {
    val palette = Dossier.colors
    val trades by viewModel.trades.collectAsState()
    var sheetOpen by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<TradeEntity?>(null) }
    val context = LocalContext.current

    val createDoc = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            context.contentResolver.openOutputStream(uri)?.use { it.write(viewModel.exportJson().toByteArray()) }
        }
    }
    val openDoc = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val text = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            if (!text.isNullOrBlank()) viewModel.importJson(text)
        }
    }

    val wins = trades.count { it.result.equals("win", true) }
    val winRate = if (trades.isEmpty()) 0 else (wins * 100) / trades.size
    val net = trades.mapNotNull { it.pnl.toDoubleOrNull() }.sum()

    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            SectionLabel(rune = "𐰴", text = "Journal")
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Trade ledger",
                    fontFamily = Dossier.fonts.fraunces,
                    fontSize = 24.sp,
                    color = palette.bone,
                    modifier = Modifier.weight(1f),
                )
                DossierButton("New trade", { editing = null; sheetOpen = true }, leadingIcon = Icons.Filled.Add)
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatCard("Trades", trades.size.toString(), Modifier.weight(1f))
                StatCard("Win rate", "$winRate%", Modifier.weight(1f))
                StatCard(
                    "Net P/L",
                    String.format(Locale.US, "%.2f", net),
                    Modifier.weight(1f),
                    accent = if (net >= 0) palette.up else palette.red,
                )
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                DossierButton("Export", {
                    createDoc.launch("price_alert_journal_${SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())}.json")
                }, variant = ButtonVariant.GHOST, modifier = Modifier.weight(1f))
                DossierButton("Import", {
                    openDoc.launch(arrayOf("application/json", "text/*", "*/*"))
                }, variant = ButtonVariant.GHOST, modifier = Modifier.weight(1f))
            }
        }

        if (trades.isEmpty()) {
            item { EmptyHint("No trades yet — your ledger stays on this device.") }
        } else {
            items(trades, key = { it.id }) { trade ->
                FadeUp {
                    TradeRow(
                        trade,
                        onEdit = { editing = trade; sheetOpen = true },
                        onDelete = { viewModel.delete(trade) },
                    )
                }
            }
        }
        item { Spacer(Modifier.height(12.dp)) }
    }

    if (sheetOpen) {
        ModalBottomSheet(
            onDismissRequest = { sheetOpen = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = palette.panel,
            contentColor = palette.bone,
        ) {
            TradeForm(
                initial = editing,
                onStoreImage = { viewModel.storeImage(it) },
                onSave = { entity ->
                    viewModel.upsert(entity)
                    sheetOpen = false
                },
            )
        }
    }
}

@Composable
private fun StatCard(label: String, value: String, modifier: Modifier = Modifier, accent: androidx.compose.ui.graphics.Color = Dossier.colors.bone) {
    val palette = Dossier.colors
    Column(
        modifier
            .clip(RoundedCornerShape(6.dp))
            .background(palette.panel)
            .border(1.dp, palette.line, RoundedCornerShape(6.dp))
            .padding(14.dp)
    ) {
        MonoLabel(label)
        Spacer(Modifier.height(6.dp))
        Text(
            value,
            fontFamily = Dossier.fonts.jetbrainsMono,
            fontWeight = FontWeight.Medium,
            fontSize = 19.sp,
            color = accent,
        )
    }
}

@Composable
private fun TradeRow(trade: TradeEntity, onEdit: () -> Unit, onDelete: () -> Unit) {
    val palette = Dossier.colors
    val pnl = trade.pnl.toDoubleOrNull()
    val pnlColor = when {
        pnl == null || pnl == 0.0 -> palette.muted
        pnl > 0 -> palette.up
        else -> palette.red
    }
    DossierCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(palette.panel2)
                    .border(1.dp, palette.line, RoundedCornerShape(6.dp))
                    .padding(horizontal = 9.dp, vertical = 5.dp),
            ) {
                Text(
                    trade.direction.uppercase().take(1),
                    fontFamily = Dossier.fonts.jetbrainsMono,
                    fontSize = 11.sp,
                    color = if (trade.direction.equals("short", true)) palette.red else palette.up,
                )
            }
            Spacer(Modifier.size(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    trade.pair,
                    fontFamily = Dossier.fonts.spaceGrotesk,
                    fontWeight = FontWeight.Medium,
                    fontSize = 14.5.sp,
                    color = palette.bone,
                )
                Text(
                    listOf(trade.strategy, trade.note).filter { it.isNotBlank() }.joinToString(" · "),
                    fontFamily = Dossier.fonts.inter,
                    fontSize = 11.5.sp,
                    color = palette.muted,
                    maxLines = 1,
                )
            }
            Text(
                trade.pnl.ifBlank { "—" },
                fontFamily = Dossier.fonts.jetbrainsMono,
                fontWeight = FontWeight.Medium,
                fontSize = 15.sp,
                color = pnlColor,
            )
            IconButton(onClick = onEdit) {
                Icon(Icons.Filled.Edit, "Edit", tint = palette.muted, modifier = Modifier.size(17.dp))
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Filled.Delete, "Delete", tint = palette.red, modifier = Modifier.size(17.dp))
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            MonoLabel("Entry ${trade.entry.ifBlank { "—" }}", palette.dim)
            MonoLabel("Exit ${trade.exit.ifBlank { "—" }}", palette.dim)
            Spacer(Modifier.weight(1f))
            MonoLabel(
                SimpleDateFormat("MMM d · HH:mm", Locale.US).format(Date(trade.createdAt)),
                palette.dim,
            )
        }
        trade.imagePath?.let { path ->
            Spacer(Modifier.height(10.dp))
            FileImage(path)
        }
    }
}

@Composable
private fun FileImage(path: String) {
    val palette = Dossier.colors
    var bmp by remember { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(path) {
        bmp = withContext(Dispatchers.IO) {
            runCatching {
                BitmapFactory.Options().let { opts ->
                    opts.inSampleSize = 2
                    BitmapFactory.decodeFile(path, opts)
                }
            }.getOrNull()
        }
    }
    bmp?.let {
        Image(
            it.asImageBitmap(),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxWidth()
                .height(150.dp)
                .clip(RoundedCornerShape(6.dp))
                .border(1.dp, palette.line, RoundedCornerShape(6.dp)),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TradeForm(
    initial: TradeEntity?,
    onStoreImage: suspend (Uri) -> String?,
    onSave: (TradeEntity) -> Unit,
) {
    val palette = Dossier.colors
    var pair by remember { mutableStateOf(initial?.pair ?: TRACKED_PAIRS.first().pair) }
    var direction by remember { mutableStateOf(initial?.direction ?: "Long") }
    var strategy by remember { mutableStateOf(initial?.strategy ?: "") }
    var entry by remember { mutableStateOf(initial?.entry ?: "") }
    var exit by remember { mutableStateOf(initial?.exit ?: "") }
    var pnl by remember { mutableStateOf(initial?.pnl ?: "") }
    var note by remember { mutableStateOf(initial?.note ?: "") }
    var imagePath by remember { mutableStateOf(initial?.imagePath) }
    var pairExpanded by remember { mutableStateOf(false) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()

    val pickMedia = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) scope.launch { imagePath = onStoreImage(uri) }
    }

    Column(Modifier.padding(horizontal = 18.dp).padding(bottom = 26.dp)) {
        MonoLabel(if (initial == null) "New trade" else "Edit trade", palette.red)
        Spacer(Modifier.height(12.dp))

        androidx.compose.material3.ExposedDropdownMenuBox(
            expanded = pairExpanded,
            onExpandedChange = { pairExpanded = it },
        ) {
            OutlinedLike(
                value = pair,
                label = "Pair",
                modifier = Modifier.menuAnchor().fillMaxWidth(),
            )
            androidx.compose.material3.ExposedDropdownMenu(
                expanded = pairExpanded,
                onDismissRequest = { pairExpanded = false },
            ) {
                TRACKED_PAIRS.forEach { m ->
                    androidx.compose.material3.DropdownMenuItem(
                        text = { Text(m.pair, fontFamily = Dossier.fonts.inter, fontSize = 13.5.sp) },
                        onClick = { pair = m.pair; pairExpanded = false },
                    )
                }
            }
        }

        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            listOf("Long", "Short").forEach { d ->
                Box(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(999.dp))
                        .background(if (direction == d) palette.bone else palette.panel)
                        .border(1.dp, if (direction == d) palette.bone else palette.lineStrong, RoundedCornerShape(999.dp))
                        .clickable { direction = d }
                        .padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        d,
                        fontFamily = Dossier.fonts.jetbrainsMono,
                        fontSize = 11.sp,
                        color = if (direction == d) palette.bg else palette.muted,
                    )
                }
            }
        }

        Spacer(Modifier.height(10.dp))
        DossierTextField(strategy, { strategy = it }, "Strategy", placeholder = "e.g. order block retest")
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            DossierTextField(entry, { entry = it }, "Entry", modifier = Modifier.weight(1f))
            DossierTextField(exit, { exit = it }, "Exit", modifier = Modifier.weight(1f))
        }
        Spacer(Modifier.height(10.dp))
        DossierTextField(pnl, { pnl = it }, "P/L", placeholder = "signed number, e.g. 120.5 or -40")
        Spacer(Modifier.height(10.dp))
        DossierTextField(note, { note = it }, "Note", singleLine = false, minLines = 2)

        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            DossierButton(
                text = if (imagePath == null) "Attach image" else "Image attached",
                onClick = {
                    pickMedia.launch(
                        androidx.activity.result.PickVisualMediaRequest(
                            androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly
                        )
                    )
                },
                variant = ButtonVariant.GHOST,
                leadingIcon = Icons.Filled.Image,
                modifier = Modifier.weight(1f),
            )
            imagePath?.let {
                IconButton(onClick = {
                    runCatching { File(it).delete() }
                    imagePath = null
                }) { Icon(Icons.Filled.Delete, "Remove image", tint = palette.red) }
            }
        }
        imagePath?.let {
            Spacer(Modifier.height(10.dp))
            FileImage(it)
        }

        Spacer(Modifier.height(18.dp))
        DossierButton("Save trade", onClick = {
            val pnlDouble = pnl.toDoubleOrNull()
            val result = when {
                pnlDouble == null || pnlDouble == 0.0 -> "breakeven"
                pnlDouble > 0 -> "win"
                else -> "loss"
            }
            onSave(
                (initial ?: TradeEntity(
                    pair = pair, direction = direction, strategy = strategy,
                    entry = entry, exit = exit, pnl = pnl, result = result,
                    note = note, imagePath = imagePath, createdAt = System.currentTimeMillis(),
                )).copy(
                    pair = pair, direction = direction, strategy = strategy,
                    entry = entry, exit = exit, pnl = pnl, result = result,
                    note = note, imagePath = imagePath,
                )
            )
        }, modifier = Modifier.fillMaxWidth())
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OutlinedLike(value: String, label: String, modifier: Modifier) {
    val palette = Dossier.colors
    androidx.compose.material3.OutlinedTextField(
        value = value,
        onValueChange = {},
        readOnly = true,
        label = { Text(label, fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 10.5.sp) },
        trailingIcon = { Icon(Icons.Filled.SwapHoriz, null, tint = palette.muted) },
        modifier = modifier,
        shape = RoundedCornerShape(4.dp),
        colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
            focusedBorderColor = palette.lineStrong,
            unfocusedBorderColor = palette.line,
            focusedTextColor = palette.bone,
            unfocusedTextColor = palette.bone,
            focusedContainerColor = palette.panel2,
            unfocusedContainerColor = palette.panel,
        ),
    )
}

@Composable
private fun EmptyHint(text: String) {
    val palette = Dossier.colors
    Box(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(6.dp))
            .border(1.dp, palette.line, RoundedCornerShape(6.dp))
            .padding(22.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            fontFamily = Dossier.fonts.jetbrainsMono,
            fontSize = 11.sp,
            color = palette.dim,
        )
    }
}
