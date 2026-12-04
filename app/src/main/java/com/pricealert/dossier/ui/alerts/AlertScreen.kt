package com.pricealert.dossier.ui.alerts
import com.pricealert.dossier.ui.theme.corner

import com.pricealert.dossier.ui.components.BentoIcon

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.TextButton
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import com.pricealert.dossier.ui.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.pricealert.dossier.PriceAlertApp
import com.pricealert.dossier.alert.AlertFactory
import com.pricealert.dossier.alert.StructureCodec
import com.pricealert.dossier.alert.StructureConfirmationConfig
import com.pricealert.dossier.data.TRACKED_PAIRS
import com.pricealert.dossier.data.db.AlertEntity
import com.pricealert.dossier.data.db.TriggeredEntity
import com.pricealert.dossier.ui.components.ButtonVariant
import com.pricealert.dossier.ui.components.DossierButton
import com.pricealert.dossier.ui.components.DossierCard
import com.pricealert.dossier.ui.components.DossierTextField
import com.pricealert.dossier.ui.components.FadeUp
import com.pricealert.dossier.ui.components.MonoLabel
import com.pricealert.dossier.ui.components.SectionLabel
import com.pricealert.dossier.ui.components.SpotlightDropdownMenuItem
import com.pricealert.dossier.ui.theme.Dossier
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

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
        confirmationConfig: StructureConfirmationConfig,
        confirmationMode: String,
        onDone: () -> Unit,
    ) = viewModelScope.launch {
        _busy.value = true
        val config = confirmationConfig.normalized()
        val result = AlertFactory.create(container, pair, targetRaw, note, channel, editingId, config, confirmationMode)
        result.onSuccess {
            _message.value = if (editingId == null) "Alert saved — engine armed" else "Alert updated"
            onDone()
        }.onFailure {
            _message.value = it.message ?: "Could not save alert"
        }
        _busy.value = false
    }

    fun delete(id: String) = viewModelScope.launch {
        container.db.alertDao().delete(id)
        com.pricealert.dossier.alert.TradingViewStreamService.sync(container)
        _message.value = "Alert deleted"
    }

    /** Wipes every armed and paused level at once; the Bento sheet confirms first. */
    fun deleteAll() = viewModelScope.launch {
        container.db.alertDao().clear()
        com.pricealert.dossier.alert.TradingViewStreamService.sync(container)
        _message.value = "All alerts deleted"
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

    /**
     * Opening the alert screen keeps the live feed warm and re-checks every armed
     * target once, so a target that was crossed while the app was asleep fires as
     * soon as the list is opened.
     */
    fun startMonitoring() = viewModelScope.launch {
        container.tradingViewFeed.acquire(this@AlertViewModel)
        runCatching { container.alertEngine.evaluateSnapshot() }
    }

    fun checkNow() = viewModelScope.launch {
        runCatching { container.alertEngine.evaluateSnapshot() }
    }

    override fun onCleared() {
        container.tradingViewFeed.release(this)
        super.onCleared()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlertScreen(viewModel: AlertViewModel = androidx.lifecycle.viewmodel.compose.viewModel()) {
    val palette = Dossier.colors
    val context = LocalContext.current
    val alerts by viewModel.alerts.collectAsStateLifecycle()
    val busy by viewModel.busy.collectAsStateLifecycle()
    val message by viewModel.message.collectAsStateLifecycle()
    val currentMessage = message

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
    var confirmationConfig by remember { mutableStateOf(StructureConfirmationConfig.MSS_1M) }
    var confirmationMode by remember { mutableStateOf(StructureConfirmationConfig.MODE_NONE) }
    var channel by remember { mutableStateOf(CHANNELS.first()) }
    var editingId by remember { mutableStateOf<String?>(null) }
    var detailsAlert by remember { mutableStateOf<AlertEntity?>(null) }
    var pairExpanded by remember { mutableStateOf(false) }
    var channelExpanded by remember { mutableStateOf(false) }

    LaunchedEffect(message) {
        if (message != null) {
            kotlinx.coroutines.delay(3_200)
            viewModel.clearMessage()
        }
    }

    LaunchedEffect(Unit) {
        viewModel.startMonitoring()
        while (true) {
            kotlinx.coroutines.delay(60_000)
            viewModel.checkNow()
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
            if (currentMessage != null) {
                Spacer(Modifier.height(10.dp))
                AnimatedVisibility(visible = true) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .clip(Dossier.corner(6.dp))
                            .background(palette.panel2)
                            .border(1.dp, palette.lineStrong, Dossier.corner(6.dp))
                            .padding(12.dp),
                    ) {
                        Text(
                            currentMessage,
                            fontFamily = Dossier.fonts.jetbrainsMono,
                            fontSize = 11.sp,
                            color = palette.bone,
                        )
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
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
                    "Choose an optional condition, or alert as soon as price reaches the target.",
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
                        val spotlight = remember { mutableStateOf(-1) }
                        TRACKED_PAIRS.forEachIndexed { index, meta ->
                            SpotlightDropdownMenuItem(
                                index = index,
                                spotlight = spotlight,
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
                AlertConditionPicker(
                    mode = confirmationMode,
                    config = confirmationConfig,
                    onConfig = { confirmationConfig = it },
                    onMode = { confirmationMode = it },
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
                        val spotlight = remember { mutableStateOf(-1) }
                        CHANNELS.forEachIndexed { index, c ->
                            SpotlightDropdownMenuItem(
                                index = index,
                                spotlight = spotlight,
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
                            viewModel.save(editingId, pair, target, note, channel, confirmationConfig, confirmationMode) {
                                editingId = null
                                target = ""
                                note = ""
                                confirmationConfig = StructureConfirmationConfig.MSS_1M
                                confirmationMode = StructureConfirmationConfig.MODE_NONE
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
                                confirmationConfig = StructureConfirmationConfig.MSS_1M
                                confirmationMode = StructureConfirmationConfig.MODE_NONE
                            },
                            variant = ButtonVariant.GHOST,
                        )
                    }
                }
            }
        }

        item {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "History",
                        fontFamily = Dossier.fonts.fraunces,
                        fontWeight = FontWeight.Normal,
                        fontSize = 22.sp,
                        color = palette.bone,
                        modifier = Modifier.weight(1f),
                    )
                    MonoLabel("${alerts.size} alerts")
                }
                Spacer(Modifier.height(12.dp))
                Box(Modifier.fillMaxWidth().height(1.dp).background(palette.line))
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
                            confirmationConfig = StructureCodec.config(alert.confirmationConfig)
                            confirmationMode = alert.confirmationMode
                        },
                        onDelete = { viewModel.delete(alert.id) },
                        onDetails = { detailsAlert = alert },
                    )
                }
            }
        }

        item { Spacer(Modifier.height(16.dp)) }
    }

    detailsAlert?.let { alert ->
        AlertDetailsDialog(alert = alert, onDismiss = { detailsAlert = null })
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
                BentoIcon(Icons.Filled.ArrowDropDown, null, tint = palette.muted)
            }
        },
        modifier = modifier,
        shape = Dossier.corner(4.dp),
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
private fun AlertRow(
    alert: AlertEntity,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onDetails: () -> Unit,
) {
    val palette = Dossier.colors
    val isDown = alert.state.equals("down", ignoreCase = true)
    val timeAlert = alert.isTimeAlert
    val stateColor = if (timeAlert) palette.muted else if (isDown) palette.red else palette.up
    Column(
        Modifier.fillMaxWidth()
            .background(palette.bg)
            .drawBehind {
                drawLine(
                    color = palette.bone.copy(alpha = 0.55f),
                    start = Offset(1.dp.toPx(), 0f),
                    end = Offset(1.dp.toPx(), size.height),
                    strokeWidth = 2.dp.toPx(),
                )
            }
            .border(1.dp, palette.line)
            .padding(horizontal = 16.dp, vertical = 15.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    alert.pair,
                    fontFamily = Dossier.fonts.spaceGrotesk,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 16.sp,
                    color = palette.bone,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Spacer(Modifier.size(10.dp))
                Row(
                    Modifier.border(1.dp, stateColor.copy(alpha = 0.48f))
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        if (timeAlert) "⏱" else if (isDown) "↓" else "↑",
                        fontFamily = Dossier.fonts.jetbrainsMono,
                        fontSize = 10.sp,
                        color = stateColor,
                    )
                    Spacer(Modifier.size(5.dp))
                    Text(
                        if (timeAlert) "TIME" else alert.state.uppercase(),
                        fontFamily = Dossier.fonts.jetbrainsMono,
                        fontSize = 9.sp,
                        letterSpacing = 1.1.sp,
                        color = stateColor,
                    )
                }
            }
            Spacer(Modifier.size(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                AlertAction("Modify", danger = false, onClick = onEdit)
                AlertAction("Delete", danger = true, onClick = onDelete)
            }
        }

        Box(Modifier.fillMaxWidth().height(1.dp).background(palette.line))
        Row(Modifier.fillMaxWidth().padding(vertical = 1.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            AlertMeta(
                if (timeAlert) "Fires" else "Target",
                alert.targetInputValue.ifBlank { alert.target.toString() },
                Modifier.weight(1f),
            )
            AlertMeta("Channel", alert.channel, Modifier.weight(1f))
        }
        val condSummary = remember(alert.confirmationConfig) { StructureCodec.config(alert.confirmationConfig).summary() }
        Text(
            if (alert.enabled != 1) "Paused" else if (timeAlert) {
                "Rings when the clock reaches ${alert.targetInputValue.ifBlank { "the chosen moment" }}"
            } else if (alert.confirmationMode == StructureConfirmationConfig.MODE_MSS_1M) {
                if (alert.armedAt > 0) alert.lastStructureEvent.ifBlank { "Zone reached · waiting for $condSummary" }
                else "Waiting for zone · $condSummary"
            } else "Waiting for target",
            fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 10.sp, color = palette.muted,
        )
        Box(Modifier.fillMaxWidth().height(1.dp).background(palette.line))

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                "NOTE",
                fontFamily = Dossier.fonts.jetbrainsMono,
                fontSize = 10.sp,
                letterSpacing = 1.3.sp,
                color = palette.muted,
            )
            Column(
                Modifier.fillMaxWidth()
                    .background(palette.panel)
                    .border(1.dp, palette.line)
                    .clickable(onClick = onDetails)
                    .padding(horizontal = 11.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    alert.note.ifBlank { "—" },
                    fontFamily = Dossier.fonts.jetbrainsMono,
                    fontSize = 11.sp,
                    lineHeight = 17.sp,
                    color = palette.bone,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    "DETAILS ↗",
                    fontFamily = Dossier.fonts.jetbrainsMono,
                    fontSize = 9.sp,
                    letterSpacing = 1.2.sp,
                    color = palette.muted,
                )
            }
        }
    }
}

@Composable
private fun AlertAction(text: String, danger: Boolean, onClick: () -> Unit) {
    val palette = Dossier.colors
    val tint = if (danger) palette.red else palette.bone
    Box(
        Modifier.background(palette.panel)
            .border(1.dp, if (danger) palette.red.copy(alpha = 0.45f) else palette.lineStrong)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 7.dp),
    ) {
        Text(text.uppercase(), fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 8.5.sp,
            letterSpacing = 0.8.sp, color = tint, maxLines = 1)
    }
}

@Composable
private fun AlertMeta(label: String, value: String, modifier: Modifier = Modifier) {
    val palette = Dossier.colors
    Column(modifier) {
        Text(label.uppercase(), fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 9.sp,
            letterSpacing = 1.2.sp, color = palette.muted)
        Spacer(Modifier.height(4.dp))
        Text(value, fontFamily = Dossier.fonts.jetbrainsMono, fontWeight = FontWeight.Medium,
            fontSize = 13.sp, color = palette.bone, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun AlertDetailsDialog(alert: AlertEntity, onDismiss: () -> Unit) {
    val palette = Dossier.colors
    val isDown = alert.state.equals("down", ignoreCase = true)
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier.widthIn(max = 540.dp).fillMaxWidth().heightIn(max = 700.dp)
                .padding(horizontal = 22.dp, vertical = 34.dp)
                .clip(Dossier.corner(2.dp)).background(palette.panel)
                .border(1.dp, palette.lineStrong, Dossier.corner(2.dp))
                .verticalScroll(rememberScrollState())
                .padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    MonoLabel("ALERT DETAILS", palette.red)
                    Text(alert.pair, fontFamily = Dossier.fonts.fraunces, fontSize = 25.sp, color = palette.bone)
                }
                Text("×", Modifier.clickable(onClick = onDismiss).padding(8.dp),
                    fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 20.sp, color = palette.muted)
            }
            Column(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                val detailSummary = remember(alert.confirmationConfig) { StructureCodec.config(alert.confirmationConfig).summary() }
                AlertDetailLine(if (alert.isTimeAlert) "FIRES AT" else "TARGET", alert.targetInputValue.ifBlank { alert.target.toString() })
                AlertDetailLine("CHANNEL", alert.channel)
                AlertDetailLine("CONDITION", if (alert.confirmationMode == StructureConfirmationConfig.MODE_MSS_1M) detailSummary else "None")
                if (alert.confirmationMode == StructureConfirmationConfig.MODE_MSS_1M) {
                    AlertDetailLine("CONFIRMATION", if (alert.armedAt > 0) alert.lastStructureEvent.ifBlank { "Waiting for $detailSummary" } else "Waiting for zone · $detailSummary")
                }
                if (alert.isTimeAlert) {
                    AlertDetailLine("KIND", "⏱ Time alert — the clock fires it, no price is watched")
                } else {
                    AlertDetailLine("STATE", if (isDown) "↓ ${alert.state.uppercase()}" else "↑ ${alert.state.uppercase()}", isDown)
                }
            }
            Text("NOTE", fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 10.sp,
                letterSpacing = 1.3.sp, color = palette.muted)
            Box(
                Modifier.fillMaxWidth().background(palette.bg).border(1.dp, palette.line).padding(14.dp),
            ) {
                Text(alert.note.ifBlank { "—" }, fontFamily = Dossier.fonts.jetbrainsMono,
                    fontSize = 12.sp, lineHeight = 20.sp, color = palette.bone)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onDismiss) {
                    Text("CLOSE", fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 10.sp, color = palette.muted)
                }
            }
        }
    }
}

@Composable
private fun AlertDetailLine(label: String, value: String, danger: Boolean = false) {
    val palette = Dossier.colors
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 9.sp,
            letterSpacing = 1.3.sp, color = palette.muted)
        Text(value, fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 13.sp,
            color = if (danger) palette.red else palette.bone)
    }
}

@Composable
private fun EmptyHint(text: String) {
    val palette = Dossier.colors
    Box(
        Modifier
            .fillMaxWidth()
            .clip(Dossier.corner(6.dp))
            .border(1.dp, palette.line, Dossier.corner(6.dp))
            .padding(18.dp),
        contentAlignment = Alignment.Center,
    ) {
        MonoLabel(text, palette.dim)
    }
}

@Composable
private fun <T> kotlinx.coroutines.flow.StateFlow<T>.collectAsStateLifecycle() =
    this.collectAsState()
