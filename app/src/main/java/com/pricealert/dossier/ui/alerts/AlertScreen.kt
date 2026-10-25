package com.pricealert.dossier.ui.alerts

import android.app.Application
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.TrendingDown
import androidx.compose.material.icons.filled.TrendingUp
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.pricealert.dossier.PriceAlertApp
import com.pricealert.dossier.data.TRACKED_PAIRS
import com.pricealert.dossier.data.db.AlertEntity
import com.pricealert.dossier.data.db.TriggeredEntity
import com.pricealert.dossier.data.normalizeNumber
import com.pricealert.dossier.ui.components.ButtonVariant
import com.pricealert.dossier.ui.components.DossierButton
import com.pricealert.dossier.ui.components.DossierCard
import com.pricealert.dossier.ui.components.DossierTextField
import com.pricealert.dossier.ui.components.FadeUp
import com.pricealert.dossier.ui.components.MonoLabel
import com.pricealert.dossier.ui.components.SectionLabel
import com.pricealert.dossier.ui.theme.Dossier
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID

private val CHANNELS = listOf("Phone", "Telegram", "Bale")

class AlertViewModel(app: Application) : AndroidViewModel(app) {
    private val container = app as PriceAlertApp

    val alerts: StateFlow<List<AlertEntity>> =
        container.db.alertDao().observeAll()
            .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val triggered: StateFlow<List<TriggeredEntity>> =
        container.db.triggeredDao().observeAll()
            .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val _busy = MutableStateFlow(false)
    val busy = _busy.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message = _message.asStateFlow()

    fun save(
        editingId: String?,
        pair: String,
        targetRaw: String,
        note: String,
        channel: String,
        onDone: () -> Unit,
    ) = viewModelScope.launch {
        val normalized = normalizeNumber(targetRaw)
        val target = normalized.toDoubleOrNull()
        if (pair.isBlank() || target == null || target <= 0) {
            _message.value = "Enter a valid target price (e.g. 4168 or 1.2334)"
            return@launch
        }
        if (note.length > 500) {
            _message.value = "Note is limited to 500 characters"
            return@launch
        }
        _busy.value = true
        try {
            val meta = TRACKED_PAIRS.first { it.pair == pair }
            val precision = (normalized.split('.').getOrNull(1) ?: "").length
            val livePrice = runCatching {
                container.priceApi.fetchPrices()[meta.symbol]?.price
            }.getOrNull()
            val state = if (livePrice == null || livePrice < target) "up" else "down"
            val entity = AlertEntity(
                id = editingId ?: UUID.randomUUID().toString(),
                pair = pair,
                target = target,
                targetInputValue = normalized,
                targetPrecision = precision,
                note = note.trim(),
                channel = channel,
                symbol = meta.symbol,
                state = state,
                currentPrice = livePrice,
                enabled = 1,
                createdAt = isoNow(),
            )
            container.db.alertDao().upsert(entity)
            _message.value = if (editingId == null) "Alert saved — engine armed" else "Alert updated"
            onDone()
        } catch (e: Exception) {
            _message.value = e.message ?: "Could not save alert"
        } finally {
            _busy.value = false
        }
    }

    fun delete(id: String) = viewModelScope.launch {
        container.db.alertDao().delete(id)
        _message.value = "Alert deleted"
    }

    fun testSound() = viewModelScope.launch {
        _busy.value = true
        try {
            container.alertEngine.testSound()
            _message.value = "Test alarm ringing — press STOP to silence it"
        } catch (e: Exception) {
            _message.value = e.message ?: "Test failed"
        } finally {
            _busy.value = false
        }
    }

    fun clearMessage() { _message.value = null }

    private fun isoNow(): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
        fmt.timeZone = TimeZone.getTimeZone("UTC")
        return fmt.format(Date())
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlertScreen(viewModel: AlertViewModel = androidx.lifecycle.viewmodel.compose.viewModel()) {
    val palette = Dossier.colors
    val context = LocalContext.current
    val alerts by viewModel.alerts.collectAsStateLifecycle()
    val triggered by viewModel.triggered.collectAsStateLifecycle()
    val busy by viewModel.busy.collectAsStateLifecycle()
    val message by viewModel.message.collectAsStateLifecycle()

    var hasNotifPermission by remember {
        mutableStateOf(
            if (Build.VERSION.SDK_INT >= 33) {
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                    PackageManager.PERMISSION_GRANTED
            } else true
        )
    }
    val notifLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> hasNotifPermission = granted }

    var pair by remember { mutableStateOf(TRACKED_PAIRS.first().pair) }
    var target by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var channel by remember { mutableStateOf(CHANNELS.first()) }
    var editingId by remember { mutableStateOf<String?>(null) }
    var pairExpanded by remember { mutableStateOf(false) }
    var channelExpanded by remember { mutableStateOf(false) }

    LaunchedEffect(message) {
        if (message != null) {
            kotlinx.coroutines.delay(3_200)
            viewModel.clearMessage()
        }
    }

    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            SectionLabel(rune = "𐰚", text = "Alert")
            if (!hasNotifPermission && Build.VERSION.SDK_INT >= 33) {
                DossierCard(Modifier.fillMaxWidth()) {
                    MonoLabel("Notifications", palette.red)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Allow notifications so crossed targets can ring the full-screen alarm.",
                        fontFamily = Dossier.fonts.inter,
                        fontSize = 12.5.sp,
                        color = palette.muted,
                    )
                    Spacer(Modifier.height(10.dp))
                    DossierButton(
                        text = "Enable notifications",
                        onClick = {
                            notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        },
                    )
                }
                Spacer(Modifier.height(12.dp))
            }
            DossierCard {
                MonoLabel("New Alert", palette.red)
                Spacer(Modifier.height(8.dp))
                Text(
                    if (editingId == null) "Create Alert" else "Edit Alert",
                    fontFamily = Dossier.fonts.fraunces,
                    fontSize = 24.sp,
                    color = palette.bone,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "The on-device engine watches live prices and rings when the target is reached.",
                    fontFamily = Dossier.fonts.inter,
                    fontSize = 12.5.sp,
                    color = palette.muted,
                )
                Spacer(Modifier.height(18.dp))

                ExposedDropdownMenuBox(
                    expanded = pairExpanded,
                    onExpandedChange = { pairExpanded = it },
                ) {
                    DropdownField(
                        value = pair,
                        label = "Select Target",
                        modifier = Modifier.menuAnchor().fillMaxWidth(),
                        onIcon = { pairExpanded = !pairExpanded },
                    )
                    ExposedDropdownMenu(expanded = pairExpanded, onDismissRequest = { pairExpanded = false }) {
                        TRACKED_PAIRS.forEach { meta ->
                            DropdownMenuItem(
                                text = { DropdownText(meta.pair) },
                                onClick = { pair = meta.pair; pairExpanded = false },
                            )
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))
                DossierTextField(
                    value = target,
                    onValueChange = { target = it },
                    label = "Target Price",
                    placeholder = "1.2334",
                )

                Spacer(Modifier.height(12.dp))
                DossierTextField(
                    value = note,
                    onValueChange = { if (it.length <= 500) note = it },
                    label = "Custom Note",
                    singleLine = false,
                    minLines = 3,
                    placeholder = "good for sell",
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    MonoLabel("${note.length} / 500", palette.dim)
                }

                Spacer(Modifier.height(12.dp))
                ExposedDropdownMenuBox(
                    expanded = channelExpanded,
                    onExpandedChange = { channelExpanded = it },
                ) {
                    DropdownField(
                        value = channel,
                        label = "Select Channel",
                        modifier = Modifier.menuAnchor().fillMaxWidth(),
                        onIcon = { channelExpanded = !channelExpanded },
                    )
                    ExposedDropdownMenu(expanded = channelExpanded, onDismissRequest = { channelExpanded = false }) {
                        CHANNELS.forEach { c ->
                            DropdownMenuItem(
                                text = { DropdownText(c) },
                                onClick = { channel = c; channelExpanded = false },
                            )
                        }
                    }
                }

                Spacer(Modifier.height(18.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    DossierButton(
                        text = if (editingId == null) "Save" else "Update",
                        onClick = {
                            viewModel.save(editingId, pair, target, note, channel) {
                                editingId = null
                                target = ""
                                note = ""
                            }
                        },
                        enabled = !busy,
                        modifier = Modifier.weight(1f),
                    )
                    if (editingId != null) {
                        DossierButton(
                            text = "Cancel",
                            onClick = {
                                editingId = null; target = ""; note = ""
                            },
                            variant = ButtonVariant.GHOST,
                        )
                    }
                }
            }
        }

        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "History",
                    fontFamily = Dossier.fonts.spaceGrotesk,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 17.sp,
                    color = palette.bone,
                    modifier = Modifier.weight(1f),
                )
                MonoLabel("${alerts.size} alerts")
            }
        }

        if (alerts.isEmpty()) {
            item { EmptyHint("No alerts yet — create one above.") }
        } else {
            items(alerts, key = { it.id }) { alert ->
                FadeUp {
                    AlertRow(
                        alert = alert,
                        onEdit = {
                            editingId = alert.id
                            pair = alert.pair
                            target = alert.targetInputValue.ifBlank { alert.target.toString() }
                            note = alert.note
                            channel = alert.channel
                        },
                        onDelete = { viewModel.delete(alert.id) },
                    )
                }
            }
        }

        item {
            Spacer(Modifier.height(4.dp))
            DossierButton(
                text = "Test phone sound",
                onClick = {
                    if (Build.VERSION.SDK_INT >= 33 && !hasNotifPermission) {
                        notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        viewModel.testSound()
                    }
                },
                variant = ButtonVariant.GHOST,
                leadingIcon = Icons.Filled.NotificationsActive,
                enabled = !busy,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(10.dp))
            if (triggered.isNotEmpty()) {
                SectionLabel(rune = "𐰉", text = "Triggered")
                triggered.take(8).forEach { e ->
                    TriggeredRow(e)
                    Spacer(Modifier.height(8.dp))
                }
            }
            Spacer(Modifier.height(12.dp))
        }

        if (message != null) {
            item {
                AnimatedVisibility(visible = true) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(6.dp))
                            .background(palette.panel2)
                            .border(1.dp, palette.lineStrong, RoundedCornerShape(6.dp))
                            .padding(12.dp),
                    ) {
                        Text(
                            message!!,
                            fontFamily = Dossier.fonts.jetbrainsMono,
                            fontSize = 11.sp,
                            color = palette.bone,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DropdownField(value: String, label: String, modifier: Modifier, onIcon: () -> Unit) {
    val palette = Dossier.colors
    OutlinedTextField(
        value = value,
        onValueChange = {},
        readOnly = true,
        label = {
            Text(
                label,
                fontFamily = Dossier.fonts.jetbrainsMono,
                fontSize = 10.5.sp,
                letterSpacing = 1.2.sp,
            )
        },
        trailingIcon = {
            IconButton(onClick = onIcon) {
                Icon(Icons.Filled.ArrowDropDown, null, tint = palette.muted)
            }
        },
        modifier = modifier,
        shape = RoundedCornerShape(4.dp),
        colors = OutlinedTextFieldDefaults.colors(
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
private fun DropdownText(text: String) {
    Text(
        text,
        fontFamily = Dossier.fonts.inter,
        fontSize = 13.5.sp,
        color = Dossier.colors.bone,
    )
}

@Composable
private fun AlertRow(alert: AlertEntity, onEdit: () -> Unit, onDelete: () -> Unit) {
    val palette = Dossier.colors
    DossierCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(30.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(palette.panel2)
                    .border(1.dp, palette.line, RoundedCornerShape(6.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (alert.state == "down") Icons.Filled.TrendingDown else Icons.Filled.TrendingUp,
                    null,
                    tint = if (alert.state == "down") palette.red else palette.up,
                    modifier = Modifier.size(17.dp),
                )
            }
            Spacer(Modifier.size(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    alert.pair,
                    fontFamily = Dossier.fonts.spaceGrotesk,
                    fontWeight = FontWeight.Medium,
                    fontSize = 14.5.sp,
                    color = palette.bone,
                )
                Text(
                    alert.note.ifBlank { alert.channel },
                    fontFamily = Dossier.fonts.inter,
                    fontSize = 12.sp,
                    color = palette.muted,
                    maxLines = 1,
                )
            }
            Text(
                alert.targetInputValue.ifBlank { alert.target.toString() },
                fontFamily = Dossier.fonts.jetbrainsMono,
                fontWeight = FontWeight.Medium,
                fontSize = 15.sp,
                color = palette.bone,
            )
            IconButton(onClick = onEdit) {
                Icon(Icons.Filled.Edit, "Edit", tint = palette.muted, modifier = Modifier.size(17.dp))
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Filled.Delete, "Delete", tint = palette.red, modifier = Modifier.size(17.dp))
            }
        }
        Spacer(Modifier.height(8.dp))
        Row {
            MonoLabel(alert.channel, palette.dim)
            Spacer(Modifier.weight(1f))
            MonoLabel(alert.createdAt.replace("T", " ").take(16), palette.dim)
        }
    }
}

@Composable
private fun TriggeredRow(e: TriggeredEntity) {
    val palette = Dossier.colors
    Box(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(6.dp))
            .background(palette.panel)
            .border(1.dp, palette.line, RoundedCornerShape(6.dp))
            .padding(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    e.pair.ifBlank { "Price Alert" },
                    fontFamily = Dossier.fonts.spaceGrotesk,
                    fontSize = 13.5.sp,
                    color = palette.bone,
                )
                Text(
                    listOf(e.target, e.note.ifBlank { "triggered" }).filter { it.isNotBlank() }.joinToString(" — "),
                    fontFamily = Dossier.fonts.inter,
                    fontSize = 11.5.sp,
                    color = palette.muted,
                )
            }
            MonoLabel(e.triggeredAt.replace("T", " ").take(16), palette.dim)
        }
    }
}

@Composable
private fun EmptyHint(text: String) {
    val palette = Dossier.colors
    Box(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(6.dp))
            .border(1.dp, palette.line, RoundedCornerShape(6.dp))
            .padding(18.dp),
        contentAlignment = Alignment.Center,
    ) {
        MonoLabel(text, palette.dim)
    }
}

@Composable
private fun <T> kotlinx.coroutines.flow.StateFlow<T>.collectAsStateLifecycle() =
    androidx.compose.runtime.collectAsState(initial = value)
