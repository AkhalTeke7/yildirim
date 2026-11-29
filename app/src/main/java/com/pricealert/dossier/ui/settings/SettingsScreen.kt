package com.pricealert.dossier.ui.settings
import com.pricealert.dossier.ui.theme.corner
import com.pricealert.dossier.ui.theme.corners

import com.pricealert.dossier.ui.components.BentoIcon

import android.app.Application
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.ShowChart
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import com.pricealert.dossier.ui.i18n.Text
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.pricealert.dossier.PriceAlertApp
import com.pricealert.dossier.data.AppSettings
import com.pricealert.dossier.data.ProviderConfig
import com.pricealert.dossier.data.ProviderKey
import com.pricealert.dossier.data.ai.PROVIDER_CATALOG
import com.pricealert.dossier.data.ai.ProviderCatalog
import com.pricealert.dossier.data.ai.maskKey
import com.pricealert.dossier.data.ai.validateKey
import com.pricealert.dossier.data.db.SkillEntity
import com.pricealert.dossier.remote.ServerStatus
import com.pricealert.dossier.ui.components.BentoUiStyleCard
import com.pricealert.dossier.ui.components.ButtonVariant
import com.pricealert.dossier.ui.components.ColorPickerDialog
import com.pricealert.dossier.ui.components.ColorSwatch
import com.pricealert.dossier.ui.components.DossierButton
import com.pricealert.dossier.ui.components.DossierCard
import com.pricealert.dossier.ui.components.DossierTextField
import com.pricealert.dossier.ui.components.FadeUp
import com.pricealert.dossier.ui.components.MonoLabel
import com.pricealert.dossier.ui.components.PulseDot
import com.pricealert.dossier.ui.components.SectionLabel
import com.pricealert.dossier.ui.remote.RemoteAccessPane
import com.pricealert.dossier.ui.i18n.tr
import com.pricealert.dossier.data.ThemePreview
import com.pricealert.dossier.ui.theme.Dossier
import com.pricealert.dossier.ui.theme.ThemeMode
import com.pricealert.dossier.ui.theme.UiStyle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.UUID

class SettingsViewModel(app: Application) : AndroidViewModel(app) {
    private val container = app as PriceAlertApp

    val settings: StateFlow<AppSettings> =
        container.settings.settings.stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())

    val customSkills = container.db.skillDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val _busy = MutableStateFlow(false)
    val busy = _busy.asStateFlow()

    private val _flash = MutableStateFlow<String?>(null)
    val flash = _flash.asStateFlow()

    fun clearFlash() { _flash.value = null }


    fun setTheme(mode: ThemeMode) = viewModelScope.launch {
        container.settings.setTheme(mode)
    }

    fun setUiStyle(style: UiStyle) = viewModelScope.launch {
        container.settings.setUiStyle(style)
    }

    fun saveTelegram(token: String, chat: String) = viewModelScope.launch {
        _busy.value = true
        try {
            container.settings.saveTelegram(token, chat)
            _flash.value = "Telegram settings saved on this device"
        } finally { _busy.value = false }
    }

    fun saveBale(token: String, chat: String) = viewModelScope.launch {
        _busy.value = true
        try {
            container.settings.saveBale(token, chat)
            _flash.value = "Bale settings saved on this device"
        } finally { _busy.value = false }
    }

    fun testBot(channel: String) = viewModelScope.launch {
        _busy.value = true
        try {
            _flash.value = container.botDelivery.sendTest(channel)
                .fold({ "$channel test message sent" }, { it.message ?: "$channel test failed" })
        } finally {
            _busy.value = false
        }
    }

    fun testAlarm() = viewModelScope.launch {
        _busy.value = true
        try {
            container.alertEngine.testSound()
            _flash.value = "Test alarm ringing — press STOP to silence it"
        } catch (e: Exception) {
            _flash.value = e.message ?: "Could not play alarm"
        } finally {
            _busy.value = false
        }
    }

    /**
     * Saves one named credential. [keyId] edits that key, a blank [keyId] with
     * [newKey] adds another to the same provider, and no [keyId] at all writes the
     * provider's first key. Blank fields keep what is already stored, exactly as
     * before, so a masked value can never overwrite a real key.
     */
    fun saveProvider(
        catalog: ProviderCatalog,
        apiKey: String,
        model: String,
        baseUrl: String,
        makeActive: Boolean,
        keyId: String? = null,
        newKey: Boolean = false,
        name: String = "",
    ) = viewModelScope.launch {
        val existing = keyId?.let { id -> settings.value.keyById(id) }
        val keyError = if (apiKey.isNotBlank()) validateKey(apiKey) else null
        if (keyError != null) {
            _flash.value = keyError
            return@launch
        }
        if (catalog.requiresBaseUrl && baseUrl.isBlank() && existing == null) {
            _flash.value = "Base URL is required for the custom endpoint"
            return@launch
        }
        val finalKey = apiKey.trim().ifBlank { existing?.apiKey.orEmpty() }
        if (finalKey.isBlank()) {
            _flash.value = "Paste an API key before saving"
            return@launch
        }
        val saved = container.settings.saveKey(
            providerId = catalog.id,
            apiKey = finalKey,
            model = model.trim(),
            baseUrl = baseUrl.trim().ifBlank { existing?.baseUrl ?: catalog.baseUrl },
            keyId = keyId,
            name = name,
            makeActive = makeActive,
            newKey = newKey && keyId == null,
        )
        // `saveKey` activates as it writes, so there is nothing more to do here.
        if (saved == null) {
            _flash.value = "Nothing to save — paste an API key"
            return@launch
        }
        _flash.value = "${saved.name} saved on this device"
    }

    fun testProvider(
        catalog: ProviderCatalog,
        apiKey: String,
        model: String,
        baseUrl: String,
        keyId: String? = null,
    ) = viewModelScope.launch {
        _busy.value = true
        try {
            val existing = keyId?.let { id -> settings.value.keyById(id) }
            val config = ProviderConfig(
                id = catalog.id,
                apiKey = apiKey.trim().ifBlank { existing?.apiKey.orEmpty() },
                model = model.trim(),
                baseUrl = baseUrl.trim().ifBlank { existing?.baseUrl ?: catalog.baseUrl },
            )
            val result = container.aiEngine.testKey(catalog, config)
            _flash.value = result.getOrElse { it.message ?: "Test failed" }
        } finally {
            _busy.value = false
        }
    }

    fun renameKey(keyId: String, name: String) = viewModelScope.launch {
        val clean = name.trim()
        if (clean.isBlank()) {
            _flash.value = "A key needs a name"
            return@launch
        }
        container.settings.renameKey(keyId, clean)
        _flash.value = "Renamed to \"$clean\""
    }

    fun removeKey(key: ProviderKey) = viewModelScope.launch {
        container.settings.removeKey(key.id)
        _flash.value = "${key.name} removed"
    }

    fun activateKey(key: ProviderKey) = viewModelScope.launch {
        container.settings.setActiveKey(key.id)
        _flash.value = "${key.name} is now used in chat"
    }

    /** Drops every credential of one provider. */
    fun removeProvider(catalog: ProviderCatalog) = viewModelScope.launch {
        container.settings.removeProvider(catalog.id)
        _flash.value = "${catalog.name} removed"
    }

    fun activateProvider(catalog: ProviderCatalog) = viewModelScope.launch {
        val key = container.settings.settings.first().primaryKey(catalog.id)
        if (key != null) container.settings.setActiveKey(key.id)
        else container.settings.setActiveProvider(catalog.id)
        _flash.value = "${catalog.name} is now used in chat"
    }

    fun createSkill(name: String, tagline: String, rune: String, prompt: String, id: String? = null) = viewModelScope.launch {
        if (name.isBlank()) {
            _flash.value = "Skill name is required"
            return@launch
        }
        container.db.skillDao().upsert(
            SkillEntity(
                id = id ?: "custom-${UUID.randomUUID().toString().take(8)}",
                name = name.trim(),
                tagline = tagline.trim(),
                rune = rune.trim().ifBlank { "𐰀" },
                systemPrompt = prompt.trim(),
            )
        )
        _flash.value = if (id != null) "Skill saved" else "Skill created"
    }

    fun deleteSkill(id: String) = viewModelScope.launch {
        container.db.skillDao().delete(id)
        container.db.aiMessageDao().clearThread(id)
    }
}

private fun systemProxyDescription(): String = runCatching {
    val proxies = java.net.ProxySelector.getDefault()?.select(java.net.URI("https://api.openai.com"))
    val proxy = proxies?.firstOrNull { it.type() != java.net.Proxy.Type.DIRECT }
    val address = proxy?.address() as? java.net.InetSocketAddress
    if (address == null) {
        "Network route: no Android system proxy detected."
    } else {
        "System proxy: ${address.hostString}:${address.port} — managed by Android/network settings."
    }
}.getOrElse { "Network route: Android proxy status could not be read." }

@Composable
fun SettingsScreen(
    onTheme: (ThemeMode) -> Unit,
    themeMode: ThemeMode,
    onCustomTheme: (String, String) -> Unit = { _, _ -> },
    viewModel: SettingsViewModel = androidx.lifecycle.viewmodel.compose.viewModel(),
) {
    val palette = Dossier.colors
    val settings by viewModel.settings.collectAsState()
    val skills by viewModel.customSkills.collectAsState()
    val busy by viewModel.busy.collectAsState()
    val flash by viewModel.flash.collectAsState()
    var telegramToken by remember(settings.telegramBotToken) { mutableStateOf(settings.telegramBotToken) }
    var telegramChat by remember(settings.telegramChatId) { mutableStateOf(settings.telegramChatId) }
    var baleToken by remember(settings.baleBotToken) { mutableStateOf(settings.baleBotToken) }
    var baleChat by remember(settings.baleChatId) { mutableStateOf(settings.baleChatId) }
    val proxyDescription = remember { systemProxyDescription() }
    // Custom theme: drafts seeded from the stored pair (Night defaults until picked).
    var draftBg by remember(settings.themeBackground) { mutableStateOf(settings.themeBackground.ifBlank { "#0A0A0A" }) }
    var draftFilled by remember(settings.themeFilled) { mutableStateOf(settings.themeFilled.ifBlank { "#FFFFFF" }) }
    var pickColor by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(flash) {
        if (flash != null) {
            kotlinx.coroutines.delay(3_800)
            viewModel.clearFlash()
        }
    }

    // Only one pane is open at a time, so the page never becomes a wall of
    // fields: the list is a short index you tap into.
    var openPane by remember { mutableStateOf<SettingsPane?>(SettingsPane.APPEARANCE) }

    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(0.dp),
    ) {
        item(key = "header") {
            SectionLabel(rune = "—", text = "Preferences & keys")
            Spacer(Modifier.height(10.dp))
            Text("Settings", fontFamily = Dossier.fonts.fraunces, fontWeight = FontWeight.Bold,
                fontSize = 36.sp, color = palette.bone)
            Spacer(Modifier.height(4.dp))
            Text(
                "Tap a section to open it. Only one stays open at a time.",
                fontFamily = Dossier.fonts.jetbrainsMono,
                fontSize = 11.sp,
                color = palette.dim,
            )
        }

        item(key = "group-appearance") {
            Spacer(Modifier.height(22.dp))
            MonoLabel("PREFERENCES", palette.muted)
            Spacer(Modifier.height(10.dp))
        }

        item(key = "appearance") {
            SettingsPaneCard(
                pane = SettingsPane.APPEARANCE,
                open = openPane == SettingsPane.APPEARANCE,
                summary = if (themeMode == ThemeMode.CUSTOM) {
                    "Custom · ${settings.themeBackground} / ${settings.themeFilled}"
                } else {
                    tr(themeMode.name.lowercase().replaceFirstChar { it.uppercase() })
                },
                onToggle = { openPane = if (openPane == SettingsPane.APPEARANCE) null else SettingsPane.APPEARANCE },
            ) {
                MonoLabel("INTERFACE STYLE", palette.muted)
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    BentoUiStyleCard(
                        label = "Classic",
                        hint = "The original dossier layout",
                        selected = settings.uiStyle == UiStyle.CLASSIC,
                        onClick = { viewModel.setUiStyle(UiStyle.CLASSIC) },
                        bento = false,
                    )
                    BentoUiStyleCard(
                        label = "Bento",
                        hint = "Rounded tiles, lime ink, flower marks",
                        selected = settings.uiStyle == UiStyle.BENTO,
                        onClick = { viewModel.setUiStyle(UiStyle.BENTO) },
                        bento = true,
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    "Two UIs, side by side. Each keeps its own five themes. Bento is the mobile-first shell.",
                    fontFamily = Dossier.fonts.inter,
                    fontSize = 11.sp,
                    color = palette.dim,
                )
                Spacer(Modifier.height(18.dp))
                MonoLabel("THEME", palette.muted)
                Spacer(Modifier.height(10.dp))
                Row(Modifier.clip(Dossier.corner(14.dp)).background(palette.panel2).padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    ThemeMode.entries.forEach { m ->
                        val active = m == themeMode
                        Box(
                            Modifier
                                .weight(1f)
                                .clip(Dossier.corner(999.dp))
                                .background(if (active) palette.filled else palette.panel2)
                                .border(
                                    1.dp,
                                    if (active) palette.lineStrong else palette.panel2,
                                    Dossier.corner(999.dp),
                                )
                                .clickable { onTheme(m) }
                                .padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                m.name.lowercase().replaceFirstChar { it.uppercase() },
                                fontFamily = Dossier.fonts.jetbrainsMono,
                                fontSize = 10.5.sp,
                                color = if (active) palette.onFilled else palette.muted,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(18.dp))
                MonoLabel("CUSTOM THEME", palette.muted)
                Spacer(Modifier.height(12.dp))
                CustomThemeColorRow(label = "Page", hex = draftBg) { pickColor = "background" }
                Spacer(Modifier.height(10.dp))
                CustomThemeColorRow(label = "Button", hex = draftFilled) { pickColor = "filled" }
                Spacer(Modifier.height(14.dp))
                DossierButton(
                    "Apply custom theme",
                    { ThemePreview.clear(); onCustomTheme(draftBg, draftFilled) },
                    modifier = Modifier.fillMaxWidth(),
                )
                if (themeMode == ThemeMode.CUSTOM) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Custom is active. Tap any preset above to switch back.",
                        fontFamily = Dossier.fonts.jetbrainsMono,
                        fontSize = 10.5.sp,
                        color = palette.dim,
                    )
                }
                pickColor?.let { which ->
                    val isBackground = which == "background"
                    val target = if (isBackground) draftBg else draftFilled
                    val fallback = if (isBackground) 0xFF0A0A0AL else 0xFFFFFFFFL
                    val current = target.removePrefix("#").toLongOrNull(16)?.or(0xFF000000L) ?: fallback
                    // Web-liquid semantics: every swatch tap and every valid hex
                    // keystroke repaints the page immediately via ThemePreview;
                    // only the dialog's Apply persists. Cancel throws the preview away.
                    ColorPickerDialog(
                        value = current,
                        title = if (isBackground) "Page colour" else "Button colour",
                        onDismiss = {
                            ThemePreview.clear()
                            draftBg = settings.themeBackground.ifBlank { "#0A0A0A" }
                            draftFilled = settings.themeFilled.ifBlank { "#FFFFFF" }
                            pickColor = null
                        },
                        onPick = { argb ->
                            val hex = String.format(Locale.US, "#%06X", argb and 0xFFFFFF)
                            val nextBg = if (isBackground) hex else draftBg
                            val nextFilled = if (isBackground) draftFilled else hex
                            draftBg = nextBg
                            draftFilled = nextFilled
                            onCustomTheme(nextBg, nextFilled)
                            ThemePreview.clear()
                            pickColor = null
                        },
                        onLivePreview = { argb ->
                            val hex = String.format(Locale.US, "#%06X", argb and 0xFFFFFF)
                            val nextBg = if (isBackground) hex else draftBg
                            val nextFilled = if (isBackground) draftFilled else hex
                            draftBg = nextBg
                            draftFilled = nextFilled
                            ThemePreview.set(nextBg, nextFilled)
                        },
                    )
                }
            }
        }

        item(key = "group-engine") {
            Spacer(Modifier.height(22.dp))
            MonoLabel("ALERTS & MESSAGING", palette.muted)
            Spacer(Modifier.height(10.dp))
        }

        item(key = "engine") {
            SettingsPaneCard(
                pane = SettingsPane.ENGINE,
                open = openPane == SettingsPane.ENGINE,
                summary = "no polling interval",
                onToggle = { openPane = if (openPane == SettingsPane.ENGINE) null else SettingsPane.ENGINE },
            ) {
                Text(
                    "Alerts are evaluated on each TradingView price update — socket ticks and the REST fallback. There is no polling interval to tune.",
                    fontFamily = Dossier.fonts.inter,
                    fontSize = 12.sp,
                    color = palette.muted,
                )
                Spacer(Modifier.height(14.dp))
                DossierButton(
                    text = "Test phone sound",
                    onClick = viewModel::testAlarm,
                    variant = ButtonVariant.GHOST,
                    leadingIcon = Icons.Filled.NotificationsActive,
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        item(key = "bots") {
            val configured = listOf(
                "Telegram" to settings.telegramBotToken.isNotBlank(),
                "Bale" to settings.baleBotToken.isNotBlank(),
            ).filter { it.second }.map { it.first }
            SettingsPaneCard(
                pane = SettingsPane.BOTS,
                open = openPane == SettingsPane.BOTS,
                summary = if (configured.isEmpty()) "not connected" else configured.joinToString(" · "),
                onToggle = { openPane = if (openPane == SettingsPane.BOTS) null else SettingsPane.BOTS },
            ) {
                Text(
                    "Telegram",
                    fontFamily = Dossier.fonts.fraunces,
                    fontWeight = FontWeight.Bold,
                    fontSize = 20.sp,
                    color = palette.bone,
                )
                Spacer(Modifier.height(10.dp))
                DossierTextField(
                    value = telegramToken,
                    onValueChange = { telegramToken = it },
                    label = "Telegram bot token",
                    password = true,
                    placeholder = "123456:ABC…",
                )
                Spacer(Modifier.height(8.dp))
                DossierTextField(
                    value = telegramChat,
                    onValueChange = { telegramChat = it },
                    label = "Telegram channel / chat ID",
                    placeholder = "@channelname or numeric ID",
                )
                Spacer(Modifier.height(8.dp))
                MonoLabel("Add the bot as an administrator. Save the bot details before testing.", palette.dim)
                Spacer(Modifier.height(12.dp))
                DossierButton("Test Telegram", { viewModel.testBot("Telegram") }, enabled = !busy, variant = ButtonVariant.GHOST, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(7.dp))
                DossierButton("Save Telegram", { viewModel.saveTelegram(telegramToken, telegramChat) }, enabled = !busy, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(18.dp))
                Text(
                    "Bale",
                    fontFamily = Dossier.fonts.fraunces,
                    fontWeight = FontWeight.Bold,
                    fontSize = 20.sp,
                    color = palette.bone,
                )
                Spacer(Modifier.height(10.dp))
                DossierTextField(
                    value = baleToken,
                    onValueChange = { baleToken = it },
                    label = "Bale bot token",
                    password = true,
                    placeholder = "Bot token from Bale",
                )
                Spacer(Modifier.height(8.dp))
                DossierTextField(
                    value = baleChat,
                    onValueChange = { baleChat = it },
                    label = "Bale channel / chat ID",
                    placeholder = "Channel username or numeric ID",
                )
                Spacer(Modifier.height(12.dp))
                DossierButton("Test Bale", { viewModel.testBot("Bale") }, enabled = !busy, variant = ButtonVariant.GHOST, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(7.dp))
                DossierButton("Save Bale", { viewModel.saveBale(baleToken, baleChat) }, enabled = !busy, modifier = Modifier.fillMaxWidth())
            }
        }

        item(key = "group-providers") {
            Spacer(Modifier.height(22.dp))
            MonoLabel("AI", palette.muted)
            Spacer(Modifier.height(10.dp))
        }

        item(key = "providers") {
            val savedCount = settings.keys.count { it.apiKey.isNotBlank() }
            SettingsPaneCard(
                pane = SettingsPane.PROVIDERS,
                open = openPane == SettingsPane.PROVIDERS,
                summary = if (savedCount == 1) "1 key stored" else "$savedCount keys stored",
                onToggle = { openPane = if (openPane == SettingsPane.PROVIDERS) null else SettingsPane.PROVIDERS },
            ) {
                Text(
                    "Keys are stored on this phone and sent directly to the selected provider. The app has no fixed internal proxy; if a connection error names a private address, check Android Wi-Fi/VPN proxy settings and any custom Base URL.",
                    fontFamily = Dossier.fonts.inter,
                    fontSize = 12.sp,
                    color = palette.muted,
                )
                Spacer(Modifier.height(5.dp))
                Text(
                    proxyDescription,
                    fontFamily = Dossier.fonts.jetbrainsMono,
                    fontSize = 10.sp,
                    color = if (proxyDescription.startsWith("System proxy:")) palette.red else palette.dim,
                )
                Spacer(Modifier.height(12.dp))
                PROVIDER_CATALOG.forEach { catalog ->
                    ProviderCard(
                        catalog = catalog,
                        keys = settings.keysFor(catalog.id),
                        activeKeyId = settings.activeKey,
                        busy = busy,
                        onSave = { keyId, newKey, name, key, model, baseUrl, activate ->
                            viewModel.saveProvider(catalog, key, model, baseUrl, activate, keyId, newKey, name)
                        },
                        onTest = { keyId, key, model, baseUrl ->
                            viewModel.testProvider(catalog, key, model, baseUrl, keyId)
                        },
                        onRemoveKey = { viewModel.removeKey(it) },
                        onActivateKey = { viewModel.activateKey(it) },
                        onRemove = { viewModel.removeProvider(catalog) },
                        onActivate = { viewModel.activateProvider(catalog) },
                    )
                    Spacer(Modifier.height(10.dp))
                }
            }
        }

        item(key = "skills") {
            SettingsPaneCard(
                pane = SettingsPane.SKILLS,
                open = openPane == SettingsPane.SKILLS,
                summary = if (skills.isEmpty()) "none yet" else "${skills.size} custom",
                onToggle = { openPane = if (openPane == SettingsPane.SKILLS) null else SettingsPane.SKILLS },
            ) {
                skills.forEach { skill ->
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(skill.rune, fontFamily = Dossier.fonts.orkhon, color = palette.red)
                        Spacer(Modifier.size(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(skill.name, fontFamily = Dossier.fonts.inter, fontSize = 13.sp, color = palette.bone)
                            Text(skill.tagline, fontFamily = Dossier.fonts.inter, fontSize = 11.sp, color = palette.dim)
                        }
                        IconButton(onClick = { viewModel.deleteSkill(skill.id) }) {
                            BentoIcon(Icons.Filled.Delete, "Delete skill", tint = palette.red, modifier = Modifier.size(17.dp))
                        }
                    }
                }
                if (skills.isNotEmpty()) Spacer(Modifier.height(10.dp))
                SkillCreator(onCreate = viewModel::createSkill, busy = busy)
            }
        }

        item(key = "group-remote") {
            Spacer(Modifier.height(22.dp))
            MonoLabel("CONNECTION", palette.muted)
            Spacer(Modifier.height(10.dp))
        }

        item(key = "remote") {
            // The summary line follows the server itself, so the row says "serving
            // on http://…" the moment the foreground service binds the port.
            val appContext = LocalContext.current.applicationContext
            val remoteStatusFlow = remember(appContext) {
                (appContext as? PriceAlertApp)?.server?.status ?: MutableStateFlow(ServerStatus())
            }
            val remoteStatus by remoteStatusFlow.collectAsState()
            SettingsPaneCard(
                pane = SettingsPane.REMOTE,
                open = openPane == SettingsPane.REMOTE,
                summary = when {
                    remoteStatus.running -> remoteStatus.url ?: "port ${remoteStatus.boundPort}"
                    remoteStatus.error != null -> "failed to bind"
                    else -> "stopped"
                },
                onToggle = {
                    openPane = if (openPane == SettingsPane.REMOTE) null else SettingsPane.REMOTE
                },
            ) {
                RemoteAccessPane()
            }
        }

        if (flash != null) {
            item(key = "flash") {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .clip(Dossier.corner(6.dp))
                        .background(palette.panel2)
                        .border(1.dp, palette.lineStrong, Dossier.corner(6.dp))
                        .padding(12.dp),
                ) {
                    Text(
                        flash!!,
                        fontFamily = Dossier.fonts.jetbrainsMono,
                        fontSize = 11.sp,
                        color = palette.bone,
                    )
                }
            }
        }
        item(key = "tail") { Spacer(Modifier.height(10.dp)) }
    }
}

/** The six settings groups, in the order they are listed. */
private enum class SettingsPane(val tag: String, val title: String, val rune: String) {
    APPEARANCE("01", "Appearance", "𐰀"),
    ENGINE("02", "Live alert engine", "𐰚"),
    BOTS("03", "Telegram & Bale bots", "𐰉"),
    PROVIDERS("04", "AI provider keys", "𐰇"),
    SKILLS("05", "Custom skills", "𐰉"),
    REMOTE("06", "Desktop mode", "𐱅"),
}

/**
 * One collapsed row that expands into its settings. Collapsed rows keep the page
 * short and act as a table of contents for the group you actually need.
 */
@Composable
private fun SettingsPaneCard(
    pane: SettingsPane,
    open: Boolean,
    summary: String,
    onToggle: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val palette = Dossier.colors
    val shape = when (pane) {
        SettingsPane.ENGINE, SettingsPane.PROVIDERS -> Dossier.corners(topStart = 20.dp, topEnd = 20.dp)
        SettingsPane.BOTS, SettingsPane.SKILLS -> Dossier.corners(bottomStart = 20.dp, bottomEnd = 20.dp)
        else -> Dossier.corner(20.dp)
    }
    val symbol = when (pane) {
        SettingsPane.APPEARANCE -> Icons.Filled.LightMode
        SettingsPane.ENGINE -> Icons.Filled.ShowChart
        SettingsPane.BOTS -> Icons.Filled.Send
        SettingsPane.PROVIDERS -> Icons.Filled.Key
        SettingsPane.SKILLS -> Icons.Filled.AutoAwesome
        SettingsPane.REMOTE -> Icons.Filled.Wifi
    }
    Column(Modifier.fillMaxWidth().clip(shape).background(palette.panel).border(1.dp, palette.line, shape)) {
        Row(Modifier.fillMaxWidth().clickable(onClick = onToggle).padding(16.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(42.dp).clip(Dossier.corner(13.dp))
                .background(if (open) palette.filled else palette.panel2), contentAlignment = Alignment.Center) {
                BentoIcon(symbol, null, tint = if (open) palette.onFilled else palette.bone, modifier = Modifier.size(22.dp))
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(pane.title, fontFamily = Dossier.fonts.fraunces, fontWeight = FontWeight.SemiBold,
                    fontSize = 19.sp, color = palette.bone)
                if (summary.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(summary, fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 10.sp,
                        color = palette.muted, maxLines = 2)
                }
            }
            BentoIcon(if (open) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                if (open) "Collapse" else "Expand", tint = palette.muted, modifier = Modifier.size(18.dp))
        }
        AnimatedVisibility(visible = open) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                content = content,
            )
        }
    }
}

@Composable
private fun ProviderCard(
    catalog: ProviderCatalog,
    keys: List<ProviderKey>,
    activeKeyId: String,
    busy: Boolean,
    onSave: (keyId: String?, newKey: Boolean, name: String, apiKey: String, model: String, baseUrl: String, activate: Boolean) -> Unit,
    onTest: (keyId: String?, apiKey: String, model: String, baseUrl: String) -> Unit,
    onRemoveKey: (ProviderKey) -> Unit,
    onActivateKey: (ProviderKey) -> Unit,
    onRemove: () -> Unit,
    onActivate: () -> Unit,
) {
    val palette = Dossier.colors
    var open by remember(catalog.id) { mutableStateOf(false) }
    // null = no editor, "" = a new key, otherwise the id being edited.
    var editorId by remember(catalog.id) { mutableStateOf<String?>(null) }
    var name by remember(catalog.id) { mutableStateOf("") }
    var apiKey by remember(catalog.id) { mutableStateOf("") }
    var model by remember(catalog.id) { mutableStateOf("") }
    var baseUrl by remember(catalog.id) { mutableStateOf("") }
    var reveal by remember { mutableStateOf(false) }
    val editing = keys.firstOrNull { it.id == editorId }
    val configured = catalog.keyless || keys.any { it.apiKey.isNotBlank() }
    val activeHere = keys.any { it.id == activeKeyId }

    fun edit(key: ProviderKey?) {
        editorId = key?.id ?: ""
        name = key?.name ?: ""
        apiKey = ""
        model = key?.model?.ifBlank { catalog.defaultModel } ?: catalog.defaultModel
        baseUrl = key?.baseUrl?.ifBlank { catalog.baseUrl } ?: catalog.baseUrl
        reveal = false
    }

    // A saved new key changes the count; the editor closes and the list — with
    // the fresh name on it — is what the card shows.
    LaunchedEffect(keys.size, keys.map { it.name }) {
        if (keys.isNotEmpty() && editorId == "") editorId = null
    }

    DossierCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable {
            open = !open
        }.fillMaxWidth()) {
            Box(
                Modifier.size(34.dp).clip(Dossier.corner(8.dp))
                    .background(palette.panel2)
                    .border(1.dp, palette.line, Dossier.corner(8.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    catalog.name.take(1),
                    fontFamily = Dossier.fonts.spaceGrotesk,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.red,
                )
            }
            Spacer(Modifier.size(11.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        catalog.name,
                        fontFamily = Dossier.fonts.spaceGrotesk,
                        fontWeight = FontWeight.Medium,
                        fontSize = 14.5.sp,
                        color = palette.bone,
                    )
                    if (activeHere) {
                        Spacer(Modifier.size(7.dp))
                        BentoIcon(Icons.Filled.CheckCircle, "Active", tint = palette.up, modifier = Modifier.size(14.dp))
                    }
                }
                Text(catalog.hint, fontFamily = Dossier.fonts.inter, fontSize = 11.sp, color = palette.dim)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                PulseDot(if (configured) palette.up else palette.dim, 7.dp)
                Spacer(Modifier.size(6.dp))
                // Two keys are a fact worth naming on the collapsed row: the
                // count is what tells the user a second one is stored.
                MonoLabel(
                    when {
                        catalog.keyless -> "Ready"
                        keys.isEmpty() -> "No key"
                        keys.size == 1 -> maskKey(keys.first().apiKey) ?: "Ready"
                        else -> "${keys.size} keys"
                    },
                    palette.dim,
                )
                Spacer(Modifier.size(8.dp))
                BentoIcon(
                    Icons.Filled.ExpandMore, null,
                    tint = palette.muted,
                    modifier = Modifier.rotate(if (open) 180f else 0f),
                )
            }
        }

        AnimatedVisibility(visible = open) {
            Column {
                Spacer(Modifier.height(14.dp))
                if (catalog.keyless) {
                    MonoLabel("Built-in offline channel — no key required.", palette.muted)
                    Spacer(Modifier.height(10.dp))
                    DossierButton(
                        "Use in chat",
                        onClick = onActivate,
                        variant = ButtonVariant.GHOST,
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    // The keys themselves, each under its own name.
                    if (keys.isEmpty()) {
                        MonoLabel("No keys yet — add the first one below.", palette.dim)
                    } else {
                        keys.forEach { key ->
                            val live = key.id == activeKeyId
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(Dossier.corner(8.dp))
                                    .clickable { edit(key) }
                                    .padding(vertical = 7.dp, horizontal = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                PulseDot(if (live) palette.up else palette.dim, 6.dp)
                                Spacer(Modifier.size(9.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        key.name,
                                        fontFamily = Dossier.fonts.inter,
                                        fontWeight = if (live) FontWeight.SemiBold else FontWeight.Normal,
                                        fontSize = 12.5.sp,
                                        color = palette.bone,
                                    )
                                    Text(
                                        listOfNotNull(
                                            maskKey(key.apiKey)?.takeIf { it.isNotBlank() },
                                            key.model.ifBlank { catalog.defaultModel }.ifBlank { null },
                                        ).joinToString(" · "),
                                        fontFamily = Dossier.fonts.jetbrainsMono,
                                        fontSize = 9.sp,
                                        color = palette.dim,
                                    )
                                }
                                if (live) {
                                    BentoIcon(Icons.Filled.CheckCircle, "In use", tint = palette.up, modifier = Modifier.size(13.dp))
                                } else {
                                    DossierButton(
                                        "Use",
                                        onClick = { onActivateKey(key) },
                                        variant = ButtonVariant.GHOST,
                                        enabled = !busy && key.apiKey.isNotBlank(),
                                    )
                                }
                                Spacer(Modifier.size(6.dp))
                                IconButton(onClick = { onRemoveKey(key) }, enabled = !busy) {
                                    BentoIcon(Icons.Filled.Delete, "Remove ${key.name}", tint = palette.muted, modifier = Modifier.size(15.dp))
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        DossierButton(
                            if (keys.isEmpty()) "Add a key" else "Add another key",
                            onClick = { edit(null) },
                            variant = ButtonVariant.GHOST,
                            enabled = !busy,
                            modifier = Modifier.weight(1f),
                        )
                        if (keys.isNotEmpty()) {
                            DossierButton(
                                "Remove all",
                                onClick = onRemove,
                                variant = ButtonVariant.RED,
                                enabled = !busy,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }

                    AnimatedVisibility(visible = editorId != null) {
                        Column {
                            Spacer(Modifier.height(14.dp))
                            MonoLabel(
                                if (editing != null) "Editing ${editing.name}" else "New ${catalog.name} key",
                                palette.muted,
                            )
                            Spacer(Modifier.height(8.dp))
                            DossierTextField(
                                value = name,
                                onValueChange = { name = it },
                                label = "Key name",
                                placeholder = catalog.name,
                            )
                            Spacer(Modifier.height(10.dp))
                            DossierTextField(
                                value = apiKey,
                                onValueChange = { apiKey = it },
                                label = "API key",
                                password = !reveal,
                                placeholder = editing?.apiKey?.let { maskKey(it) }
                                    ?.takeIf { it.isNotBlank() }
                                    ?: "Paste your ${catalog.name} API key",
                                trailing = {
                                    IconButton(onClick = { reveal = !reveal }) {
                                        BentoIcon(
                                            if (reveal) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                            null, tint = palette.muted,
                                        )
                                    }
                                },
                            )
                            if (catalog.requiresBaseUrl) {
                                Spacer(Modifier.height(10.dp))
                                DossierTextField(
                                    value = baseUrl,
                                    onValueChange = { baseUrl = it },
                                    label = "Base URL (OpenAI-compatible)",
                                    placeholder = "https://api.example.com/v1",
                                )
                            }
                            Spacer(Modifier.height(10.dp))
                            DossierTextField(
                                value = model,
                                onValueChange = { model = it },
                                label = "Model",
                                placeholder = catalog.defaultModel.ifBlank { "model name" },
                            )
                            if (catalog.freeModel.isNotBlank()) {
                                Spacer(Modifier.height(8.dp))
                                DossierButton(catalog.freeLabel, { model = catalog.freeModel; baseUrl = catalog.baseUrl }, variant = ButtonVariant.GHOST, modifier = Modifier.fillMaxWidth())
                            }
                            Text(catalog.freeNote, fontFamily = Dossier.fonts.inter, fontSize = 11.sp, color = palette.dim, modifier = Modifier.padding(top = 8.dp))
                            catalog.models.take(4).forEach { m ->
                                Text(
                                    "· $m",
                                    fontFamily = Dossier.fonts.jetbrainsMono,
                                    fontSize = 9.5.sp,
                                    color = palette.dim,
                                    modifier = Modifier.padding(start = 4.dp, top = 2.dp),
                                )
                            }
                            Spacer(Modifier.height(14.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                DossierButton(
                                    if (editing != null) "Save key" else "Add key",
                                    onClick = {
                                        val target = editing
                                        val asNew = target == null
                                        val keyName = name
                                        val keyValue = apiKey
                                        val keyModel = model
                                        val keyUrl = baseUrl
                                        editorId = null
                                        onSave(target?.id, asNew, keyName, keyValue, keyModel, keyUrl, true)
                                    },
                                    enabled = !busy,
                                    modifier = Modifier.weight(1f),
                                )
                                DossierButton(
                                    "Test",
                                    onClick = { onTest(editing?.id, apiKey, model, baseUrl) },
                                    variant = ButtonVariant.GHOST,
                                    enabled = !busy,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                DossierButton(
                                    "Use in chat",
                                    onClick = {
                                        val target = editing
                                        if (target != null && apiKey.isBlank()) onActivateKey(target)
                                        else {
                                            val keyValue = apiKey
                                            val keyModel = model
                                            val keyUrl = baseUrl
                                            val keyName = name
                                            editorId = null
                                            onSave(target?.id, target == null, keyName, keyValue, keyModel, keyUrl, true)
                                        }
                                    },
                                    variant = ButtonVariant.GHOST,
                                    enabled = !busy,
                                    modifier = Modifier.weight(1f),
                                )
                                DossierButton(
                                    "Cancel",
                                    onClick = { editorId = null },
                                    variant = ButtonVariant.GHOST,
                                    enabled = !busy,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SkillCreator(onCreate: (String, String, String, String) -> Unit, busy: Boolean) {
    val palette = Dossier.colors
    var name by remember { mutableStateOf("") }
    var tagline by remember { mutableStateOf("") }
    var rune by remember { mutableStateOf("𐰀") }
    var prompt by remember { mutableStateOf("") }
    var open by remember { mutableStateOf(false) }

    Spacer(Modifier.height(12.dp))
    Row(
        Modifier
            .clip(Dossier.corner(999.dp))
            .border(1.dp, palette.lineStrong, Dossier.corner(999.dp))
            .clickable { open = !open }
            .padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BentoIcon(Icons.Filled.Add, null, tint = palette.muted, modifier = Modifier.size(14.dp))
        Spacer(Modifier.size(7.dp))
        Text("New skill", fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 10.5.sp, color = palette.muted)
        Spacer(Modifier.weight(1f))
        BentoIcon(Icons.Filled.ChevronRight, null, tint = palette.dim, modifier = Modifier.rotate(if (open) 90f else 0f))
    }
    AnimatedVisibility(visible = open) {
        Column {
            Spacer(Modifier.height(10.dp))
            DossierTextField(name, { name = it }, "Skill name", placeholder = "e.g. Gold scalper")
            Spacer(Modifier.height(8.dp))
            DossierTextField(tagline, { tagline = it }, "Tagline", placeholder = "one-line description")
            Spacer(Modifier.height(8.dp))
            DossierTextField(rune, { rune = it.take(2) }, "Rune", placeholder = "𐰀")
            Spacer(Modifier.height(8.dp))
            DossierTextField(prompt, { prompt = it }, "System prompt", singleLine = false, minLines = 3)
            Spacer(Modifier.height(12.dp))
            DossierButton("Create skill", onClick = {
                if (name.isNotBlank()) {
                    onCreate(name, tagline, rune, prompt)
                    name = ""; tagline = ""; prompt = ""
                }
            }, enabled = !busy, modifier = Modifier.fillMaxWidth())
        }
    }
}

/** One row of the custom-theme picker: swatch + mono hex + tap-to-pick. */
@Composable
private fun CustomThemeColorRow(label: String, hex: String, onPick: () -> Unit) {
    val palette = Dossier.colors
    val rgb = hex.removePrefix("#").takeIf { it.matches(Regex("[0-9a-fA-F]{6}")) }?.toLongOrNull(16)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(Dossier.corner(12.dp))
            .background(palette.panel2)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        ColorSwatch(rgb?.or(0xFF000000L) ?: 0xFF000000L, label, onPick, size = 32.dp)
        Column(Modifier.weight(1f)) {
            MonoLabel(label.uppercase(), palette.dim)
            Spacer(Modifier.height(2.dp))
            Text(
                hex.uppercase(),
                fontFamily = Dossier.fonts.jetbrainsMono,
                fontSize = 13.sp,
                color = palette.bone,
            )
        }
        Text(
            "PICK",
            fontFamily = Dossier.fonts.jetbrainsMono,
            fontSize = 10.5.sp,
            color = palette.muted,
            modifier = Modifier.clickable(onClick = onPick).padding(8.dp),
        )
    }
}
