package com.pricealert.dossier.ui.bento

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pricealert.dossier.data.AppSettings
import com.pricealert.dossier.data.ThemePreview
import com.pricealert.dossier.data.admin.AdminImages
import com.pricealert.dossier.data.admin.ArticleParser
import com.pricealert.dossier.data.admin.FeedbackRelay
import com.pricealert.dossier.data.admin.InboxStore
import com.pricealert.dossier.data.ai.PROVIDER_CATALOG
import com.pricealert.dossier.data.ai.maskKey
import com.pricealert.dossier.ui.admin.InboxArticleSheet
import com.pricealert.dossier.ui.admin.InboxFormat
import com.pricealert.dossier.ui.admin.inboxTextAlignFor
import com.pricealert.dossier.ui.admin.inboxTextDirection
import com.pricealert.dossier.remote.RemoteFeatures
import com.pricealert.dossier.ui.components.clipboardImageUri
import com.pricealert.dossier.ui.components.ColorPickerDialog
import com.pricealert.dossier.ui.i18n.Text
import com.pricealert.dossier.ui.nav.AppViewModel
import com.pricealert.dossier.ui.remote.RemoteAccessViewModel
import com.pricealert.dossier.ui.settings.SettingsViewModel
import com.pricealert.dossier.ui.theme.Dossier
import com.pricealert.dossier.ui.theme.ThemeMode
import com.pricealert.dossier.ui.theme.UiStyle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * The System group's Bento document: Settings, Inbox, Feedback, Desktop mode and
 * the live endpoint registry — styled to match the 25-screen Bento UI kit while
 * keeping every phone-wide setting, bot key, provider key and UI-style switch intact.
 */

private data class BentoSettingsPane(
    val id: String,
    val title: String,
    val group: String,
    val tone: BentoTone,
    val icon: String,
    val wide: Boolean,
)

private val BENTO_SETTINGS_PANES = listOf(
    BentoSettingsPane("appearance", "Appearance", "Appearance", BentoTone.VIOLET, "sliders", false),
    BentoSettingsPane("engine", "Live alert engine", "Alert engine", BentoTone.TEAL, "activity", false),
    BentoSettingsPane("bots", "Telegram & Bale bots", "Bots", BentoTone.NAVY, "send", false),
    BentoSettingsPane("ai", "AI provider keys", "AI providers", BentoTone.LIME, "key", false),
    BentoSettingsPane("skills", "Custom skills", "Custom skills", BentoTone.PLUM, "sparkles", true),
    BentoSettingsPane("remote", "Desktop mode", "Connection", BentoTone.INK, "desktop", true),
)

/** One numbered Bento card per settings destination. */
@Composable
private fun BentoSettingsIndexTile(
    entry: BentoSettingsPane,
    number: Int,
    summary: String,
    modifier: Modifier = Modifier,
    onOpen: (String) -> Unit,
) {
    val ink = bentoToneInk(entry.tone)
    BentoTileCard(
        modifier = modifier,
        tone = entry.tone,
        art = if (entry.wide) "ab" else "bc",
        tall = true,
        pad = BentoPad.NORMAL,
        onClick = { onOpen(entry.id) },
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Top) {
            BentoFlowerMark(size = 40.dp, color = ink, glyphIcon = entry.icon, glyphColor = bentoToneSurface(entry.tone))
            BentoMono(number.toString().padStart(2, '0'), color = ink.copy(alpha = 0.5f))
        }
        Spacer(Modifier.height(20.dp))
        BentoLabel(entry.group)
        BentoValue(summary, fontSize = 24.sp)
        BentoMono("View details  →", color = ink.copy(alpha = 0.75f))
    }
}

private fun themeMode(index: Int): ThemeMode = when (index) {
    1 -> ThemeMode.DAY
    2 -> ThemeMode.DAWN
    3 -> ThemeMode.NAVY
    4 -> ThemeMode.CUSTOM
    else -> ThemeMode.NIGHT
}

/* ----------------------------------------------------------------- Settings */

@Composable
fun BentoSettingsScreen(
    route: String,
    settings: AppSettings,
    appViewModel: AppViewModel,
    settingsViewModel: SettingsViewModel,
    remoteViewModel: RemoteAccessViewModel,
    onNavigate: (String) -> Unit,
) {
    val routeParts = bentoRouteParts(route)
    val part = routeParts.firstOrNull().orEmpty()
    val focusedCustomProvider = part == "ai" && routeParts.getOrNull(1) == "custom"
    var pane by remember { mutableStateOf(part.ifBlank { "index" }) }
    val flash by settingsViewModel.flash.collectAsState()
    val busy by settingsViewModel.busy.collectAsState()
    val customSkills by settingsViewModel.customSkills.collectAsState()
    val remoteStatus by remoteViewModel.status.collectAsState()
    val b = Dossier.bento
    var backgroundHex by remember { mutableStateOf(settings.themeBackground.ifBlank { "#0B0A10" }) }
    var filledHex by remember { mutableStateOf(settings.themeFilled.ifBlank { "#C9FF36" }) }
    var pickColor by remember { mutableStateOf<String?>(null) }
    var pickedArgb by remember { mutableStateOf(0xFF0B0A10L) }
    var telegramToken by remember { mutableStateOf(settings.telegramBotToken) }
    var telegramChat by remember { mutableStateOf(settings.telegramChatId) }
    var baleToken by remember { mutableStateOf(settings.baleBotToken) }
    var baleChat by remember { mutableStateOf(settings.baleChatId) }
    var providerKeys by remember { mutableStateOf(emptyMap<String, String>()) }
    var providerModels by remember { mutableStateOf(emptyMap<String, String>()) }
    var providerUrls by remember { mutableStateOf(emptyMap<String, String>()) }
    var providerNames by remember { mutableStateOf(emptyMap<String, String>()) }
    // Which credential a provider card is editing: a key id, "" for a new key,
    // absent when the card is just showing its list.
    var providerEditing by remember { mutableStateOf(emptyMap<String, String>()) }
    var skillsSheet by remember { mutableStateOf(false) }
    var workspaceSheet by remember { mutableStateOf(false) }
    var skillName by remember { mutableStateOf("") }
    var skillTagline by remember { mutableStateOf("") }
    var skillRune by remember { mutableStateOf("𐰀") }
    var skillPrompt by remember { mutableStateOf("") }

    LaunchedEffect(part) { pane = part.ifBlank { "index" } }
    LaunchedEffect(flash) {
        if (flash != null) {
            delay(3_500L)
            settingsViewModel.clearFlash()
        }
    }

    BentoPage {
        if (pane == "index") {
            BentoTitleRow("Settings", fontSize = 34.sp, right = {
                BentoCircleButton("more", { workspaceSheet = true }, size = 40.dp, variant = BentoCircleVariant.DEFAULT)
            })
            BentoHint("Tap a tile to open it. One stays open at a time.")
        } else if (pane == "ai" && focusedCustomProvider) {
            BentoCrumb("Settings / AI", onBack = { onNavigate("settings/ai") })
            BentoTitleRow("Custom API endpoint", fontSize = 32.sp, right = {
                BentoCircleButton("more", { workspaceSheet = true }, size = 38.dp, variant = BentoCircleVariant.DEFAULT)
            })
        } else {
            BentoCrumb("Settings / ${pane.replaceFirstChar { it.uppercase() }}", onBack = { pane = "index" })
            BentoTitleRow(BENTO_SETTINGS_PANES.firstOrNull { it.id == pane }?.title ?: "Settings", fontSize = 32.sp, right = {
                BentoCircleButton("more", { workspaceSheet = true }, size = 38.dp, variant = BentoCircleVariant.DEFAULT)
            })
        }
        if (flash != null) BentoTileCard(wide = true, tone = BentoTone.LIME) { BentoHint(flash.orEmpty()) }

        when (pane) {
            // The index is a directory of panes, nothing more. Interface style and
            // the theme swatches live once, in Appearance; repeating them here made
            // the same two controls appear in four places.
            "index" -> {
                // Wide panes occupy a whole row; the compact pairs grow to the
                // taller title rather than reserving a fixed empty tile height.
                val botCount = listOf(
                    settings.telegramBotToken.isNotBlank() && settings.telegramChatId.isNotBlank(),
                    settings.baleBotToken.isNotBlank() && settings.baleChatId.isNotBlank(),
                ).count { it }
                val keyCount = PROVIDER_CATALOG.count { settings.providers[it.id]?.apiKey?.isNotBlank() == true }
                fun summary(entry: BentoSettingsPane): String = when {
                    entry.id == "appearance" -> settings.themeMode.name.lowercase().replaceFirstChar { it.uppercase() }
                    entry.id == "engine" -> "Every tick"
                    entry.id == "bots" -> "$botCount linked"
                    entry.id == "ai" -> "$keyCount with keys"
                    entry.id == "skills" -> "${customSkills.size} saved"
                    else -> if (remoteStatus.running) "Serving" else "Stopped"
                }
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    var index = 0
                    while (index < BENTO_SETTINGS_PANES.size) {
                        val entry = BENTO_SETTINGS_PANES[index]
                        if (entry.wide) {
                            BentoSettingsIndexTile(entry, index + 1, summary(entry), Modifier.fillMaxWidth()) { pane = it }
                            index += 1
                        } else {
                            val next = BENTO_SETTINGS_PANES.getOrNull(index + 1)?.takeUnless { it.wide }
                            Row(
                                Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                BentoSettingsIndexTile(entry, index + 1, summary(entry), Modifier.weight(1f).fillMaxHeight()) { pane = it }
                                if (next != null) {
                                    BentoSettingsIndexTile(next, index + 2, summary(next), Modifier.weight(1f).fillMaxHeight()) { pane = it }
                                } else Spacer(Modifier.weight(1f))
                            }
                            index += if (next == null) 1 else 2
                        }
                    }
                }
            }

            "appearance" -> {
                // 22_S2 Appearance
                BentoLabel("Theme")
                BentoGrid {
                    (0..4).forEach { index ->
                        cell { BentoThemeCard(index, settings.themeMode == themeMode(index), { appViewModel.setTheme(themeMode(index)) }) }
                    }
                }
                BentoLabel("Custom theme")
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    listOf("Page" to backgroundHex, "Button" to filledHex).forEach { (name, hex) ->
                        val color = hex.removePrefix("#").toLongOrNull(16)?.or(0xFF000000L) ?: 0xFF000000L
                        BentoInput(hex, { if (name == "Page") backgroundHex = it else filledHex = it },
                            "$name hex", compact = true, trailing = {
                                Box(
                                    Modifier.size(34.dp)
                                        .clip(CircleShape)
                                        .background(Color(color))
                                        .border(1.dp, b.hairline, CircleShape)
                                        .clickable(role = Role.Button) { pickedArgb = color; pickColor = name }
                                        .semantics { contentDescription = "Choose $name colour" },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    BentoGlyph("palette", size = 15.dp, tint = b.ink, decorated = false)
                                }
                            })
                    }
                }
                Spacer(Modifier.height(4.dp))
                BentoPillButton("Apply custom theme", { appViewModel.setCustomTheme(backgroundHex, filledHex) }, Modifier.fillMaxWidth(), BentoButtonVariant.ACTION, "check")
                BentoLabel("Interface style")
                BentoGrid {
                    cell { BentoUiStyleCard("Classic", "The original dashboard", settings.uiStyle == UiStyle.CLASSIC, { appViewModel.setUiStyle(UiStyle.CLASSIC) }, bento = false) }
                    cell { BentoUiStyleCard("Bento", "This mobile UI", settings.uiStyle == UiStyle.BENTO, { appViewModel.setUiStyle(UiStyle.BENTO) }, bento = true) }
                }
                BentoTileCard(wide = true, pad = BentoPad.LARGE) {
                    BentoLabel("Two UIs · two themes")
                    BentoHint("Classic reads the phone's night/day/dawn/navy/custom setting. Bento keeps the web kit's five palettes. Switching one never recolours the other.")
                }
            }

            "engine" -> {
                BentoTileCard(wide = true, tone = BentoTone.LIME, art = "abc", pad = BentoPad.LARGE) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        BentoFlowerMark(size = 54.dp, color = b.onAccent, glyphIcon = "bolt", glyphColor = b.accent)
                        BentoChip("Running", sm = true, outline = true)
                    }
                    BentoValue("Every tick", fontSize = 34.sp)
                    BentoHint("Alerts are evaluated on incoming prices. There is no polling interval to tune.")
                }
                BentoGrid {
                    cell { BentoTileCard(tone = BentoTone.VIOLET, art = "b") { BentoLabel("Channels"); BentoValue("3", fontSize = 34.sp) } }
                    cell { BentoTileCard(tone = BentoTone.NAVY, art = "c") { BentoLabel("Feed"); BentoValue("TradingView", fontSize = 20.sp) } }
                }
                BentoPillButton("Test phone sound", { settingsViewModel.testAlarm() }, Modifier.fillMaxWidth(), BentoButtonVariant.ACTION, "bell")
                BentoHint("Hidden instruments: ${settings.hiddenPairs.size} · drawing sets: ${settings.chartDrawings.length}")
            }

            "bots" -> {
                BentoTileCard(wide = true, tone = BentoTone.NAVY, art = "ab", pad = BentoPad.LARGE) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        BentoFlowerMark(size = 50.dp, color = b.accent, glyphIcon = "telegram", glyphColor = b.onAccent)
                        BentoChip(if (settings.telegramBotToken.isNotBlank()) "Configured" else "Not configured", active = settings.telegramBotToken.isNotBlank(), sm = true)
                    }
                    BentoValue("Telegram", fontSize = 26.sp)
                    BentoInput(telegramToken, { telegramToken = it }, "Bot token", password = true)
                    BentoInput(telegramChat, { telegramChat = it }, "Chat id")
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BentoPillButton("Save", { settingsViewModel.saveTelegram(telegramToken, telegramChat) }, Modifier.weight(1f), BentoButtonVariant.ACTION, "check")
                    BentoPillButton("Test", { settingsViewModel.testBot("Telegram") }, Modifier.weight(1f), BentoButtonVariant.GHOST, "send")
                }
                BentoTileCard(wide = true, tone = BentoTone.TEAL, art = "bc", pad = BentoPad.LARGE) {
                    BentoValue("Bale", fontSize = 26.sp)
                    BentoInput(baleToken, { baleToken = it }, "Bot token", password = true)
                    BentoInput(baleChat, { baleChat = it }, "Chat id")
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BentoPillButton("Save", { settingsViewModel.saveBale(baleToken, baleChat) }, Modifier.weight(1f), BentoButtonVariant.ACTION, "check")
                    BentoPillButton("Test", { settingsViewModel.testBot("Bale") }, Modifier.weight(1f), BentoButtonVariant.GHOST, "send")
                }
            }

            "ai" -> {
                // 23_S3 AI provider keys
                if (focusedCustomProvider) {
                    BentoPillButton("All AI providers", { onNavigate("settings/ai") }, Modifier.fillMaxWidth(), BentoButtonVariant.QUIET, "chevronLeft")
                } else {
                    BentoHint(
                    "All providers · " + PROVIDER_CATALOG.count { catalog -> catalog.keyless || settings.keysFor(catalog.id).any { it.apiKey.isNotBlank() } } +
                        " of " + PROVIDER_CATALOG.size + " ready · " +
                        (if (settings.keys.size == 1) "1 key stored." else "${settings.keys.size} keys stored.") +
                        " Add a key here to configure another provider.",
                )
                }
                val providerCatalog = if (focusedCustomProvider) PROVIDER_CATALOG.filter { it.id == "custom" }
                    else PROVIDER_CATALOG
                providerCatalog.forEach { catalog ->
                    val keys = settings.keysFor(catalog.id)
                    val editingId = providerEditing[catalog.id]
                    val editingKey = editingId?.let { id -> keys.firstOrNull { it.id == id } }
                    val isActive = catalog.id == settings.activeProvider
                    val saved = keys.any { it.apiKey.isNotBlank() }
                    // A blank field keeps what the credential already holds, so an
                    // edited endpoint is never wiped by an untouched input.
                    val modelValue = providerModels[catalog.id]
                        ?: editingKey?.model?.takeIf { it.isNotBlank() }
                        ?: catalog.defaultModel
                    val baseUrlValue = providerUrls[catalog.id]
                        ?: editingKey?.baseUrl?.takeIf { it.isNotBlank() }
                        ?: catalog.baseUrl
                    val nameValue = providerNames[catalog.id] ?: editingKey?.name.orEmpty()
                    BentoTileCard(
                        wide = true,
                        tone = if (isActive) BentoTone.LIME else BentoTone.SURFACE,
                        art = if (isActive) "bc" else "ab",
                        pad = BentoPad.LARGE,
                    ) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            BentoFlowerMark(
                                size = 44.dp,
                                color = if (isActive) b.onAccent else b.accent,
                                glyph = catalog.name.take(2).uppercase(),
                                glyphColor = if (isActive) b.accent else b.onAccent,
                            )
                            Column(Modifier.weight(1f)) {
                                BentoValue(catalog.name, fontSize = 19.sp)
                                BentoHint(catalog.hint)
                            }
                            BentoChip(
                                when {
                                    isActive -> "Active"
                                    catalog.keyless -> "No key needed"
                                    keys.size > 1 -> "${keys.size} keys"
                                    saved -> "Saved"
                                    else -> "No key"
                                },
                                active = isActive || saved,
                                outline = saved,
                                sm = true,
                            )
                        }
                        if (!catalog.keyless) {
                            // The credentials first, each under its own name — the
                            // list is the part that says how many there are.
                            if (keys.isEmpty()) {
                                BentoHint("No keys yet — add the first one.")
                            }
                            keys.forEach { key ->
                                val live = key.id == settings.activeKey
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable {
                                            providerEditing = providerEditing + (catalog.id to key.id)
                                            providerNames = providerNames + (catalog.id to key.name)
                                            providerKeys = providerKeys + (catalog.id to "")
                                            providerModels = providerModels + (catalog.id to key.model.ifBlank { catalog.defaultModel })
                                            providerUrls = providerUrls + (catalog.id to key.baseUrl.ifBlank { catalog.baseUrl })
                                        }
                                        .padding(vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        BentoHint(
                                            (if (live) "● " else "○ ") + key.name,
                                        )
                                        BentoHint(
                                            listOfNotNull(
                                                key.apiKey.takeIf { it.isNotBlank() }?.let { maskKey(it) },
                                                key.model.ifBlank { catalog.defaultModel }.ifBlank { null },
                                            ).joinToString(" · "),
                                        )
                                    }
                                    if (!live) {
                                        BentoPillButton(
                                            "Use",
                                            { settingsViewModel.activateKey(key) },
                                            Modifier,
                                            BentoButtonVariant.QUIET,
                                            "check",
                                            enabled = key.apiKey.isNotBlank(),
                                        )
                                    }
                                }
                            }
                            if (keys.isNotEmpty()) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    BentoPillButton("Add another key", {
                                        providerEditing = providerEditing + (catalog.id to "")
                                        providerNames = providerNames + (catalog.id to "")
                                        providerKeys = providerKeys + (catalog.id to "")
                                        providerModels = providerModels + (catalog.id to catalog.defaultModel)
                                        providerUrls = providerUrls + (catalog.id to catalog.baseUrl)
                                    }, Modifier.weight(1f), BentoButtonVariant.QUIET, "plus")
                                    BentoPillButton("Clear provider", {
                                        settingsViewModel.removeProvider(catalog)
                                    }, Modifier.weight(1f), BentoButtonVariant.QUIET, "trash")
                                }
                            }
                            if (editingId != null || keys.isEmpty()) {
                                BentoInput(nameValue, { providerNames = providerNames + (catalog.id to it) }, "Key name")
                                BentoInput(providerKeys[catalog.id].orEmpty(), { providerKeys = providerKeys + (catalog.id to it) }, "API key", password = true)
                                BentoInput(modelValue, { providerModels = providerModels + (catalog.id to it) }, "Model")
                                if (catalog.freeModel.isNotBlank()) {
                                    BentoPillButton(catalog.freeLabel, { providerModels = providerModels + (catalog.id to catalog.freeModel); providerUrls = providerUrls + (catalog.id to catalog.baseUrl) }, Modifier.fillMaxWidth(), BentoButtonVariant.GHOST, "sparkles")
                                }
                                BentoHint(catalog.freeNote)
                                if (catalog.requiresBaseUrl) {
                                    BentoInput(baseUrlValue, { providerUrls = providerUrls + (catalog.id to it) }, "Base URL")
                                }
                                val keyModel = modelValue.ifBlank { editingKey?.model ?: catalog.defaultModel }
                                BentoPillButton(
                                    if (editingKey == null) "Add key" else "Save key",
                                    {
                                        val target = editingKey
                                        val asNew = target == null
                                        val typedKey = providerKeys[catalog.id].orEmpty()
                                        val typedModel = keyModel
                                        val typedUrl = baseUrlValue
                                        val typedName = providerNames[catalog.id].orEmpty()
                                        // Saving closes the editor: the card goes back to
                                        // its list, with the new name on it.
                                        providerEditing = providerEditing - catalog.id
                                        providerKeys = providerKeys - catalog.id
                                        providerModels = providerModels - catalog.id
                                        providerUrls = providerUrls - catalog.id
                                        providerNames = providerNames - catalog.id
                                        settingsViewModel.saveProvider(
                                            catalog,
                                            typedKey,
                                            typedModel,
                                            typedUrl,
                                            makeActive = asNew && keys.isEmpty() || target?.id == settings.activeKey,
                                            keyId = target?.id,
                                            newKey = asNew,
                                            name = typedName,
                                        )
                                    },
                                    Modifier.fillMaxWidth(),
                                    if (editingKey == null) BentoButtonVariant.ACTION else BentoButtonVariant.QUIET,
                                    "key",
                                )
                                if (editingKey != null) {
                                    BentoPillButton("Cancel", {
                                        providerEditing = providerEditing - catalog.id
                                        providerKeys = providerKeys - catalog.id
                                        providerModels = providerModels - catalog.id
                                        providerUrls = providerUrls - catalog.id
                                        providerNames = providerNames - catalog.id
                                    }, Modifier.fillMaxWidth(), BentoButtonVariant.QUIET, "chevronLeft")
                                }
                            }
                        } else {
                            BentoHint("This provider works without an API key.")
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            BentoPillButton("Test", {
                                settingsViewModel.testProvider(
                                    catalog,
                                    providerKeys[catalog.id].orEmpty(),
                                    modelValue.ifBlank { catalog.defaultModel },
                                    baseUrlValue,
                                    keyId = editingKey?.id ?: keys.firstOrNull()?.id,
                                )
                            }, Modifier.weight(1f), BentoButtonVariant.GHOST, "send")
                            BentoPillButton("Activate", {
                                val target = keys.firstOrNull { it.apiKey.isNotBlank() }
                                if (target != null) settingsViewModel.activateKey(target)
                                else settingsViewModel.activateProvider(catalog)
                            }, Modifier.weight(1f), BentoButtonVariant.QUIET, "check", enabled = !isActive && (saved || catalog.keyless))
                            if (keys.isNotEmpty()) {
                                BentoPillButton("Remove", {
                                    keys.firstOrNull { it.id == settings.activeKey }?.let { settingsViewModel.removeKey(it) }
                                        ?: keys.firstOrNull()?.let { settingsViewModel.removeKey(it) }
                                }, Modifier.weight(1f), BentoButtonVariant.QUIET, "trash")
                            }
                        }
                    }
                }
                BentoHint("Keys never leave the phone. The API only returns a masked value.")
            }

            "skills" -> {
                BentoTileCard(wide = true, tone = BentoTone.PLUM, art = "ab", pad = BentoPad.LARGE) {
                    BentoLabel("Custom skills")
                    BentoValue(customSkills.size.toString(), fontSize = 40.sp)
                    BentoHint("Built-in skills live in the AI console. Your own prompts are stored on this phone.")
                }
                if (customSkills.isEmpty()) {
                    BentoEmptyState("No custom skills", "Add one with + New skill.")
                } else {
                    customSkills.forEach { skill ->
                        BentoListRow {
                            BentoFlowerMark(size = 38.dp, color = b.accent, glyph = skill.rune.ifBlank { "Ai" }, glyphColor = b.onAccent)
                            Column(Modifier.weight(1f)) {
                                Text(skill.name, fontFamily = Dossier.fonts.spaceGrotesk, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = b.ink)
                                BentoHint(skill.tagline.ifBlank { "Custom AI prompt" })
                            }
                            BentoCircleButton("trash", { settingsViewModel.deleteSkill(skill.id) }, size = 36.dp, variant = BentoCircleVariant.PLAIN)
                        }
                    }
                }
                BentoPillButton("+ New skill", { skillsSheet = true }, Modifier.fillMaxWidth(), BentoButtonVariant.ACTION, "sparkles")
            }

            else -> {
                BentoTileCard(wide = true, tone = BentoTone.VIOLET, art = "ab", pad = BentoPad.LARGE) {
                    BentoFlowerMark(size = 56.dp, color = b.accent, glyphIcon = "wifi", glyphColor = b.onAccent)
                    BentoLabel("Local address")
                    BentoValue(remoteStatus.url ?: "Not serving", fontSize = 18.sp)
                    BentoHint("${remoteStatus.hostname} · everything stays on the LAN")
                }
                BentoGrid {
                    cell { BentoTileCard(tone = BentoTone.LIME) { BentoLabel("State"); BentoValue(remoteStatus.state.name, fontSize = 20.sp) } }
                    cell { BentoTileCard(tone = BentoTone.NAVY) { BentoLabel("Requests"); BentoValue(remoteStatus.requestsServed.toString(), fontSize = 26.sp) } }
                }
                BentoPillButton("Desktop mode", { onNavigate("server") }, Modifier.fillMaxWidth(), BentoButtonVariant.ACTION, "desktop")
            }
        }
        BentoHint(if (busy) "Working on the phone…" else "Every setting is stored on this device.")
    }

    if (skillsSheet) {
        BentoSheet("Custom skills", "AI settings", { skillsSheet = false }) {
            BentoInput(skillName, { skillName = it }, "Skill name")
            BentoInput(skillTagline, { skillTagline = it }, "Tagline")
            BentoInput(skillRune, { skillRune = it }, "Rune")
            BentoTextArea(skillPrompt, { skillPrompt = it }, "System prompt", placeholder = "What should this skill do?")
            BentoPillButton("Create skill", {
                settingsViewModel.createSkill(skillName, skillTagline, skillRune, skillPrompt)
                skillName = ""
                skillTagline = ""
                skillPrompt = ""
                skillsSheet = false
            }, Modifier.fillMaxWidth(), BentoButtonVariant.ACTION, "plus")
            customSkills.forEach { skill ->
                BentoListRow {
                    Text(skill.name, Modifier.weight(1f), fontFamily = Dossier.fonts.spaceGrotesk, fontSize = 14.sp, color = b.ink)
                    BentoCircleButton("trash", { settingsViewModel.deleteSkill(skill.id) }, size = 38.dp, variant = BentoCircleVariant.PLAIN)
                }
            }
        }
    }

    pickColor?.let { name ->
        val isBackground = name == "Page"
        ColorPickerDialog(value = pickedArgb, title = "$name colour", onDismiss = {
            ThemePreview.clear()
            pickColor = null
        },
        // Live preview repaints the Bento page immediately, exactly as Classic
        // does while the picker is open. Only the Apply / pick persists it.
        onLivePreview = { argb ->
            val hex = String.format(Locale.US, "#%06X", argb and 0xFFFFFF)
            val nextBg = if (isBackground) hex else backgroundHex
            val nextFilled = if (isBackground) filledHex else hex
            ThemePreview.set(nextBg, nextFilled)
        },
        onPick = { color ->
            val hex = String.format(Locale.US, "#%06X", color and 0xFFFFFF)
            if (isBackground) backgroundHex = hex else filledHex = hex
            appViewModel.setCustomTheme(backgroundHex, filledHex)
            ThemePreview.clear()
            pickColor = null
        })
    }

    if (workspaceSheet) {
        BentoSheet("System controls", "Settings", { workspaceSheet = false }) {
            BentoCapabilityWorkspace("settings")
        }
    }
}

/* -------------------------------------------------------------------- Inbox */

@Composable
fun BentoInboxScreen() {
    val context = LocalContext.current
    val items by InboxStore.items.collectAsState()
    val b = Dossier.bento
    var selectedId by remember { mutableStateOf<Long?>(null) }
    val selected = items.firstOrNull { it.id == selectedId }
    var workspaceSheet by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { InboxStore.load(context) }
    // Like the Classic inbox, dismiss a message revoked during sync and keep
    // the open sheet bound to the current read state rather than a stale copy.
    LaunchedEffect(selectedId, selected) { if (selectedId != null && selected == null) selectedId = null }
    val unread = items.count { !it.read }
    // One clock for the whole list: every card's "ago" comes from the same instant.
    val now = remember(items) { System.currentTimeMillis() }

    BentoPage {
        // 24_P2 Inbox Header
        BentoTitleRow("Inbox", fontSize = 34.sp, right = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                BentoChip("Clear all", sm = true, onClick = { InboxStore.clear(context) })
                BentoCircleButton("more", { workspaceSheet = true }, size = 36.dp, variant = BentoCircleVariant.DEFAULT)
            }
        })
        // 24_P2 Lime UNREAD + Navy TOTAL
        BentoGrid {
            cell {
                BentoTileCard(tone = BentoTone.LIME, art = "abc", pad = BentoPad.LARGE) {
                    BentoLabel("Unread")
                    BentoValue(unread.toString(), fontSize = 42.sp)
                }
            }
            cell {
                BentoTileCard(tone = BentoTone.NAVY, art = "b", pad = BentoPad.LARGE) {
                    BentoLabel("Total")
                    BentoValue(items.size.toString(), fontSize = 42.sp)
                }
            }
        }
        if (items.isEmpty()) {
            BentoTileCard(wide = true, pad = BentoPad.LARGE) {
                BentoLabel("Announcements")
                BentoHint("Messages from the Yildirim team show up here.")
            }
        } else {
            items.forEachIndexed { idx, item ->
                val isUnread = !item.read
                val cardTone = if (isUnread) BentoTone.VIOLET else if (idx % 2 == 1) BentoTone.TEAL else BentoTone.SURFACE
                val previewUrl = remember(item.imageUrl, item.article) {
                    AdminImages.absolute(item.imageUrl).ifBlank { ArticleParser.parseArticle(item.article)?.hero?.imageUrl.orEmpty() }
                }
                val preview by produceState<ImageBitmap?>(null, previewUrl) {
                    value = null // do not retain a previous card's bitmap when rows reorder
                    value = AdminImages.load(previewUrl, maxDim = 512)?.asImageBitmap()
                }
                BentoTileCard(
                    wide = true,
                    tone = cardTone,
                    art = if (isUnread) "ab" else "c",
                    pad = BentoPad.LARGE,
                    onClick = { selectedId = item.id },
                ) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        BentoFlowerMark(
                            size = 44.dp,
                            color = if (isUnread) b.accent else b.surface2,
                            glyphIcon = "bell",
                            glyphColor = if (isUnread) b.onAccent else b.inkSoft,
                        )
                        // Severity in words, so "Critical" is readable without opening it.
                        if (InboxFormat.hasLevel(item.level)) {
                            BentoTag(
                                InboxFormat.levelLabel(item.level).uppercase(Locale.US),
                                tone = if (item.level == "critical") BentoTone.ROSE else BentoTone.SURFACE,
                            )
                        }
                        Spacer(Modifier.weight(1f))
                        if (isUnread) BentoTag("NEW", tone = BentoTone.LIME)
                    }
                    preview?.let { bitmap ->
                        Image(
                            bitmap = bitmap,
                            contentDescription = "${item.title} illustration",
                            modifier = Modifier.fillMaxWidth().height(160.dp).clip(RoundedCornerShape(16.dp)),
                            contentScale = ContentScale.Crop,
                        )
                    }
                    Text(
                        item.title,
                        fontFamily = Dossier.fonts.spaceGrotesk,
                        fontWeight = FontWeight.Bold,
                        fontSize = 19.sp,
                        color = bentoSystemInk(),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        style = TextStyle(
                            textDirection = inboxTextDirection,
                            textAlign = inboxTextAlignFor(item.title),
                        ),
                    )
                    // The card shows an excerpt, not the article: markdown marks
                    // are stripped and the cut lands on a word boundary.
                    val excerpt = remember(item.body) { InboxFormat.excerpt(item.body, 180) }
                    if (excerpt.isNotBlank()) {
                        Text(
                            excerpt,
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                            color = bentoSystemInk().copy(alpha = 0.78f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            style = TextStyle(
                                textDirection = inboxTextDirection,
                                textAlign = inboxTextAlignFor(excerpt),
                            ),
                        )
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        BentoMono(InboxFormat.metaLine(now, item.publishedAt), color = bentoSystemInk().copy(alpha = 0.65f))
                        BentoCircleButton("chevronRight", { selectedId = item.id }, size = 34.dp, variant = BentoCircleVariant.PLAIN)
                    }
                }
            }
        }
    }

    // Use the same server-driven, safe article grammar, Worker images, action
    // handling and opened/clicked receipt queue as the Classic inbox. Plain
    // announcements still get that renderer's legacy body/link fallback.
    selected?.let { item ->
        InboxArticleSheet(item = item, onDismiss = { selectedId = null })
    }

    if (workspaceSheet) {
        BentoSheet("Inbox tools", "Announcements", { workspaceSheet = false }) {
            BentoCapabilityWorkspace("inbox")
        }
    }
}

@Composable
private fun bentoSystemInk(): Color = LocalBentoTileInk.current ?: Dossier.bento.ink

/* ----------------------------------------------------------------- Feedback */

@Composable
fun BentoFeedbackScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val b = Dossier.bento
    var kind by remember { mutableStateOf("bug") }
    var message by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    var imageUri by remember { mutableStateOf<Uri?>(null) }
    var workspaceSheet by remember { mutableStateOf(false) }
    val pickMedia = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            imageUri = uri
            status = "Screenshot attached"
        }
    }

    BentoPage {
        // 25_P1 Eyebrow + Title
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            BentoEyebrow("Straight to the team")
            BentoCircleButton("more", { workspaceSheet = true }, size = 36.dp, variant = BentoCircleVariant.DEFAULT)
        }
        BentoTitleRow("Feedback", fontSize = 34.sp)
        BentoHint("Report a bug or ask for a new feature. The report, the screenshot, your device model and app version go to the team.")
        // Intrinsic height follows the taller, potentially wrapped label at the
        // user's font scale; neither card truncates or leaves its neighbour short.
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            listOf(
                Triple("bug", "Bug report", "Something broke"),
                Triple("feature", "Feature request", "Idea or tweak"),
            ).forEach { (id, title, description) ->
                val active = kind == id
                val isBug = id == "bug"
                BentoTileCard(
                    modifier = Modifier.weight(1f).fillMaxHeight().semantics { role = Role.RadioButton; selected = active },
                    tone = if (isBug) BentoTone.PLUM else BentoTone.TEAL,
                    selected = active, tall = true, art = "ab", pad = BentoPad.LARGE,
                    onClick = { kind = id },
                ) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Top) {
                        BentoGlyph(if (isBug) "bug" else "sparkles", size = 44.dp)
                        Box(
                            Modifier.size(18.dp).clip(CircleShape)
                                .background(if (active) b.accent else Color.Black.copy(alpha = 0.25f))
                                .border(1.5.dp, if (active) b.accent else Color.White.copy(alpha = 0.35f), CircleShape),
                        )
                    }
                    BentoValue(title, fontSize = 19.sp)
                    BentoHint(description)
                }
            }
        }
        // 25_P1 Message card
        BentoTileCard(wide = true, pad = BentoPad.LARGE) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                BentoLabel("Message")
                BentoMono("${message.length} / 4000", color = b.inkDim)
            }
            BentoTextArea(message, { message = it.take(4000) }, "Message", placeholder = "What happened?")
        }
        // Screenshot tiles share their natural height even when one label wraps.
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            BentoTileCard(
                modifier = Modifier.weight(1f).fillMaxHeight(),
                tone = BentoTone.NAVY, art = "bc", pad = BentoPad.LARGE,
                onClick = { pickMedia.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
            ) {
                BentoGlyph("image", size = 36.dp)
                BentoValue("Attach a screenshot", fontSize = 17.sp)
                BentoHint(if (imageUri != null) "Screenshot attached" else "PNG or JPEG")
            }
            BentoTileCard(
                modifier = Modifier.weight(1f).fillMaxHeight(),
                tone = BentoTone.VIOLET, art = "ab", pad = BentoPad.LARGE,
                onClick = {
                    val pasted = clipboardImageUri(context)
                    if (pasted != null) {
                        imageUri = pasted
                        status = "Screenshot pasted"
                    } else status = "No image on the clipboard"
                },
            ) {
                BentoGlyph("copy", size = 36.dp)
                BentoValue("Paste screenshot", fontSize = 17.sp)
                BentoHint("From the clipboard")
            }
        }
        if (imageUri != null) {
            BentoChip("Remove screenshot", sm = true, onClick = { imageUri = null; status = "" })
        }
        BentoHint("Only the team sees this — nobody else.")
        if (status.isNotBlank()) BentoTileCard(wide = true, tone = BentoTone.LIME) { BentoHint(status) }
        BentoPillButton(
            "Send to the team",
            {
                if (!sending) {
                    // Capture the draft and prevent duplicate submissions while the
                    // relay is in flight. A new edit must not be cleared on success.
                    sending = true
                    val submittedKind = kind
                    val submittedMessage = message
                    val submittedImage = imageUri
                    scope.launch {
                        try {
                            val image = submittedImage?.let { FeedbackRelay.encodeFeedbackImage(context, it) }
                            if (submittedImage != null && image == null) {
                                status = "The attached image could not be decoded — pick another screenshot."
                                return@launch
                            }
                            val failure = runCatching {
                                FeedbackRelay.send(context, submittedKind, submittedMessage.trim(), image, platform = "android")
                            }.exceptionOrNull()
                            status = failure?.message ?: "Sent to the team"
                            if (failure == null) {
                                if (message == submittedMessage) message = ""
                                if (imageUri == submittedImage) imageUri = null
                            }
                        } finally {
                            sending = false
                        }
                    }
                }
            },
            Modifier.fillMaxWidth(),
            BentoButtonVariant.ACTION,
            "send",
            enabled = !sending && message.trim().length >= 3,
            leadingIconBare = true,
        )
    }

    if (workspaceSheet) {
        BentoSheet("Feedback tools", "Relay", { workspaceSheet = false }) {
            BentoCapabilityWorkspace("feedback")
        }
    }
}

/* ------------------------------------------------------------- Desktop mode */

@Composable
fun BentoServerScreen(
    settings: AppSettings,
    appViewModel: AppViewModel,
    viewModel: RemoteAccessViewModel,
    onNavigate: (String) -> Unit,
) {
    val context = LocalContext.current
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    val status by viewModel.status.collectAsState()
    val devices by viewModel.devices.collectAsState()
    val busy by viewModel.busy.collectAsState()
    val qr by viewModel.qr.collectAsState()
    val pairing by viewModel.pairing.collectAsState()
    val serverFlash by viewModel.flash.collectAsState()
    val remainingSeconds by produceState(
        initialValue = pairing?.remainingSeconds ?: 0L,
        key1 = pairing?.expiresAt,
    ) {
        val expiresAt = pairing?.expiresAt ?: return@produceState
        while (true) {
            val remaining = ((expiresAt - System.currentTimeMillis()) / 1_000L).coerceAtLeast(0L)
            value = remaining
            if (remaining == 0L) break
            delay(1_000L)
        }
    }
    val expiresLabel = remember(pairing?.expiresAt) {
        pairing?.let { SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(it.expiresAt)) }
    }
    val b = Dossier.bento
    var hostname by remember { mutableStateOf(status.hostname) }
    var workspaceSheet by remember { mutableStateOf(false) }
    LaunchedEffect(status.hostname) { hostname = status.hostname }

    BentoPage {
        BentoTitleRow("Desktop mode", fontSize = 34.sp, right = {
            BentoCircleButton("more", { workspaceSheet = true }, size = 38.dp, variant = BentoCircleVariant.DEFAULT)
        })
        BentoHint("On the same Wi-Fi, open the IP address or your chosen .local name.")
        status.error?.let { BentoTileCard(wide = true, tone = BentoTone.ROSE) { BentoHint(it) } }
        serverFlash?.let { BentoHint(it) }
        if (status.vpnActive) {
            BentoTileCard(wide = true, pad = BentoPad.LARGE) {
                BentoLabel("VPN and local network")
                BentoHint("A VPN can block local connections or mDNS. Enable Allow LAN / local network access in the VPN on both devices, or pause it and retry. Some VPNs cannot allow LAN access.")
            }
        }
        BentoTileCard(wide = true, tone = BentoTone.VIOLET, art = "ab", pad = BentoPad.LARGE) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                BentoFlowerMark(size = 54.dp, color = b.accent, glyphIcon = "wifi", glyphColor = b.onAccent)
                BentoChip(if (status.running) "Serving" else "Stopped", active = status.running, sm = true)
            }
            BentoLabel("Local address")
            BentoValue(status.ipUrl ?: if (status.running) "No local IPv4 address" else "Not serving", fontSize = 20.sp)
            BentoHint("Use the IP or local name on your computer. Guest Wi-Fi may isolate devices.")
            status.ipUrl?.let { address ->
                BentoPillButton("Copy address", {
                    clipboard?.setPrimaryClip(ClipData.newPlainText("Yildirim Desktop Mode", address))
                    Toast.makeText(context, "Address copied", Toast.LENGTH_SHORT).show()
                }, Modifier.fillMaxWidth(), BentoButtonVariant.GHOST, "copy")
            }
            status.hostnameUrl?.let { BentoHint("Local name: $it") }
            status.loopbackUrl?.let { BentoHint("On this phone only: $it") }
        }
        BentoGrid {
            cell { BentoTileCard(tone = BentoTone.LIME, art = "c") { BentoLabel("Paired devices"); BentoValue(devices.size.toString(), fontSize = 36.sp); BentoHint("max 24") } }
            cell { BentoTileCard(tone = BentoTone.NAVY, art = "b") { BentoLabel("State"); BentoValue(status.state.name, fontSize = 20.sp); BentoHint("Ktor + CIO on the phone") } }
        }
        BentoTileCard(wide = true, pad = BentoPad.LARGE, art = "a") {
            BentoLabel("Pair a browser")
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (qr != null) {
                    Image(qr!!, "Pairing QR", Modifier.size(112.dp).background(Color.White).padding(6.dp))
                } else {
                    BentoFlowerMark(size = 96.dp, color = b.accent, glyphIcon = "wifi", glyphColor = b.onAccent)
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    androidx.compose.material3.Text(
                        pairing?.code ?: "------",
                        fontFamily = Dossier.fonts.spaceGrotesk,
                        fontWeight = FontWeight.Bold,
                        fontSize = 32.sp,
                        letterSpacing = 3.sp,
                        color = if (pairing != null && remainingSeconds > 0L) b.ink else b.inkDim,
                        maxLines = 1,
                    )
                    BentoHint("Scan the QR or enter these six digits in the browser.")
                    if (pairing != null) {
                        BentoMono(
                            if (remainingSeconds > 0L) "Expires $expiresLabel · ${remainingSeconds / 60}:${(remainingSeconds % 60).toString().padStart(2, '0')} left"
                            else "Code expired · generate another",
                            color = if (remainingSeconds > 0L) b.inkDim else b.rose,
                        )
                    }
                }
            }
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                BentoPillButton(
                    "Copy code",
                    onClick = {
                        pairing?.code?.takeIf { remainingSeconds > 0L }?.let { code ->
                            clipboard?.setPrimaryClip(ClipData.newPlainText("Yildirim pairing code", code))
                            Toast.makeText(context, "Pairing code copied", Toast.LENGTH_SHORT).show()
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    variant = BentoButtonVariant.GHOST,
                    leadingIcon = "copy",
                    enabled = pairing != null && remainingSeconds > 0L,
                )
                BentoPillButton(
                    if (busy) "Working…" else if (pairing == null || remainingSeconds == 0L) "Generate code" else "New code",
                    onClick = { viewModel.newPairingCode() },
                    modifier = Modifier.fillMaxWidth(),
                    variant = BentoButtonVariant.ACTION,
                    leadingIcon = "refresh",
                    enabled = !busy && status.running && status.ipUrl != null,
                )
            }
        }
        BentoTileCard(wide = true, tone = BentoTone.NAVY, art = "bc", pad = BentoPad.LARGE) {
            BentoLabel("Auto-start")
            BentoCheckRow(status.autoStart, "Start with the phone", onToggle = { viewModel.setAutoStart(!status.autoStart) }, strike = false)
            BentoHint("Keeps the local server available when the network returns. Android may restrict background starts; open the app if it does not start.")
        }
        BentoTileCard(wide = true, pad = BentoPad.LARGE) {
            BentoLabel("Local name")
            BentoInput(hostname, { hostname = it }, "Local name", icon = "globe")
            BentoPillButton("Save name", { viewModel.applyHostname(hostname) }, Modifier.fillMaxWidth(), BentoButtonVariant.ACTION, "check")
        }
        if (devices.isNotEmpty()) {
            BentoTileCard(wide = true, pad = BentoPad.LARGE) {
                BentoLabel("Paired browsers")
                devices.take(4).forEach { device ->
                    BentoListRow {
                        BentoGlyph("device", size = 18.dp, tint = b.accent)
                        Text(device.name.ifBlank { "Browser" }, Modifier.weight(1f), fontFamily = Dossier.fonts.inter, fontSize = 14.sp, color = b.ink)
                        BentoMono(device.lastAddress.ifBlank { "paired" }, color = b.inkDim)
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BentoPillButton(if (status.running) "Stop" else "Start", { if (status.running) viewModel.stop() else viewModel.start() }, Modifier.weight(1f), BentoButtonVariant.GHOST, "wifi", enabled = !busy && status.state != com.pricealert.dossier.remote.ServerState.STARTING)
            BentoPillButton("Settings", { onNavigate("settings") }, Modifier.weight(1f), BentoButtonVariant.QUIET, "sliders")
        }
    }

    if (workspaceSheet) {
        BentoSheet("Desktop server tools", "LAN bridge", { workspaceSheet = false }) {
            BentoCapabilityWorkspace("server")
        }
    }
}

/* --------------------------------------------------------- Every endpoint */

@Composable
fun BentoCapabilitiesScreen(onNavigate: (String) -> Unit) {
    val features = remember { RemoteFeatures.all() }
    val operations = features.sumOf { feature -> feature.capabilities.sumOf { it.operations.size } }
    val b = Dossier.bento
    var workspaceSheet by remember { mutableStateOf(false) }

    BentoPage {
        BentoTitleRow("Every endpoint", fontSize = 34.sp, right = {
            BentoCircleButton("more", { workspaceSheet = true }, size = 38.dp, variant = BentoCircleVariant.DEFAULT)
        })
        BentoHint("Generated on the phone from RemoteFeatures.kt. Every row is a live endpoint, not documentation.")
        BentoTileCard(wide = true, tone = BentoTone.VIOLET, art = "ab", pad = BentoPad.LARGE) {
            BentoLabel("Live endpoint registry")
            BentoValue(operations.toString(), fontSize = 42.sp)
            BentoHint("${features.size} feature groups · served by GET /api/features")
        }
        features.forEachIndexed { index, feature ->
            val ops = feature.capabilities.flatMap { it.operations }
            BentoTileCard(wide = true, tone = if (index == 0) BentoTone.VIOLET else BentoTone.SURFACE, art = if (index % 2 == 0) "ab" else "bc", pad = BentoPad.LARGE) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    // The group's letter mark is the largest mark on the page,
                    // the same 54 dp the browser draws in `.b-capability__head`.
                    BentoFlowerMark(size = 54.dp, color = b.accent, glyph = feature.rune, glyphColor = b.onAccent)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        BentoValue(feature.title, fontSize = 19.sp)
                        BentoHint(feature.summary)
                    }
                    BentoTag("${ops.size}", tone = BentoTone.LIME)
                }
                ops.forEach { op ->
                    BentoListRow {
                        BentoChip(op.method, sm = true, outline = op.method == "POST" || op.method == "PUT")
                        Text(op.title, Modifier.weight(1f), fontFamily = Dossier.fonts.inter, fontSize = 12.sp, color = b.ink, maxLines = 1)
                        Text(op.path, fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 11.sp, color = b.inkDim)
                    }
                }
            }
        }
        BentoPillButton("Settings", { onNavigate("settings") }, Modifier.fillMaxWidth(), BentoButtonVariant.GHOST, "sliders")
    }

    if (workspaceSheet) {
        BentoSheet("Endpoint tools", "RemoteFeatures", { workspaceSheet = false }) {
            BentoCapabilityWorkspace("capabilities")
        }
    }
}
