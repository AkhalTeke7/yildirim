package com.pricealert.dossier.ui.bento

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pricealert.dossier.data.AppSettings
import com.pricealert.dossier.data.admin.FeedbackRelay
import com.pricealert.dossier.data.admin.InboxItem
import com.pricealert.dossier.data.admin.InboxStore
import com.pricealert.dossier.data.ai.PROVIDER_CATALOG
import com.pricealert.dossier.data.ai.ProviderCatalog
import com.pricealert.dossier.remote.RemoteFeatures
import com.pricealert.dossier.remote.RemoteOperation
import com.pricealert.dossier.ui.components.clipboardImageUri
import com.pricealert.dossier.ui.i18n.Text
import com.pricealert.dossier.ui.nav.AppViewModel
import com.pricealert.dossier.ui.remote.RemoteAccessPane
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
 * the live endpoint registry. Settings keeps the phone-wide UI-style switch in
 * plain sight on its index and Appearance page — the control the first native
 * pass buried behind a Classic pane.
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
    BentoSettingsPane("appearance", "Appearance", "Preferences", BentoTone.VIOLET, "moon", true),
    BentoSettingsPane("engine", "Live alert engine", "Alerts", BentoTone.TEAL, "trend", false),
    BentoSettingsPane("bots", "Telegram & Bale bots", "Messaging", BentoTone.NAVY, "send", false),
    BentoSettingsPane("ai", "AI provider keys", "AI", BentoTone.LIME, "key", false),
    BentoSettingsPane("skills", "Custom skills", "AI", BentoTone.PLUM, "sparkles", false),
    BentoSettingsPane("remote", "Desktop mode", "Connection", BentoTone.INK, "wifi", true),
)

private fun themeIndex(mode: ThemeMode): Int = when (mode) {
    ThemeMode.NIGHT -> 0
    ThemeMode.DAY -> 1
    ThemeMode.DAWN -> 2
    ThemeMode.NAVY -> 3
    ThemeMode.CUSTOM -> 4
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
    val part = bentoRouteParts(route).firstOrNull().orEmpty()
    var pane by remember { mutableStateOf(part.ifBlank { "index" }) }
    val flash by settingsViewModel.flash.collectAsState()
    val busy by settingsViewModel.busy.collectAsState()
    val customSkills by settingsViewModel.customSkills.collectAsState()
    val remoteStatus by remoteViewModel.status.collectAsState()
    val b = Dossier.bento
    var backgroundHex by remember { mutableStateOf(settings.themeBackground.ifBlank { "#0B0A10" }) }
    var filledHex by remember { mutableStateOf(settings.themeFilled.ifBlank { "#C9FF36" }) }
    var telegramToken by remember { mutableStateOf(settings.telegramBotToken) }
    var telegramChat by remember { mutableStateOf(settings.telegramChatId) }
    var baleToken by remember { mutableStateOf(settings.baleBotToken) }
    var baleChat by remember { mutableStateOf(settings.baleChatId) }
    var providerKeys by remember { mutableStateOf(emptyMap<String, String>()) }
    var providerModels by remember { mutableStateOf(emptyMap<String, String>()) }
    var providerUrls by remember { mutableStateOf(emptyMap<String, String>()) }
    var skillsSheet by remember { mutableStateOf(false) }
    var skillName by remember { mutableStateOf("") }
    var skillTagline by remember { mutableStateOf("") }
    var skillRune by remember { mutableStateOf("𐰀") }
    var skillPrompt by remember { mutableStateOf("") }

    LaunchedEffect(part) { if (part.isNotBlank()) pane = part }
    LaunchedEffect(flash) {
        if (flash != null) {
            delay(3_500L)
            settingsViewModel.clearFlash()
        }
    }

    BentoPage {
        if (pane == "index") {
            BentoTitleRow("Settings")
            BentoHint("Tap a tile to open it. One stays open at a time.")
        } else {
            BentoCrumb("Settings / ${pane.replaceFirstChar { it.uppercase() }}", onBack = { pane = "index" })
            BentoTitleRow(BENTO_SETTINGS_PANES.firstOrNull { it.id == pane }?.title ?: "Settings")
        }
        if (flash != null) BentoTileCard(wide = true, tone = BentoTone.LIME) { BentoHint(flash.orEmpty()) }

        when (pane) {
            "index" -> {
                BentoGrid {
                    BENTO_SETTINGS_PANES.forEach { entry ->
                        cell {
                            BentoTileCard(tone = entry.tone, wide = entry.wide, art = if (entry.wide) "ab" else "bc", pad = BentoPad.LARGE, onClick = { pane = entry.id }) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    BentoLabel(entry.group)
                                    BentoCircleButton("chevronRight", { pane = entry.id }, size = 38.dp, variant = BentoCircleVariant.PLAIN)
                                }
                                if (entry.wide) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        BentoFlowerMark(size = 52.dp, color = b.accent, glyphIcon = entry.icon, glyphColor = b.onAccent)
                                        Spacer(Modifier.width(12.dp))
                                        Column { BentoValue(entry.title, fontSize = 20.sp); BentoHint("Tap to open") }
                                    }
                                } else {
                                    BentoFlowerMark(size = 42.dp, color = b.accent, glyphIcon = entry.icon, glyphColor = b.onAccent)
                                    BentoValue(entry.title, fontSize = 18.sp)
                                }
                            }
                        }
                    }
                }
                BentoTileCard(wide = true, pad = BentoPad.LARGE) {
                    BentoLabel("Interface style")
                    BentoScrollRow {
                        BentoChip("Classic", active = settings.uiStyle == UiStyle.CLASSIC, onClick = { appViewModel.setUiStyle(UiStyle.CLASSIC) })
                        BentoChip("Bento", active = settings.uiStyle == UiStyle.BENTO, onClick = { appViewModel.setUiStyle(UiStyle.BENTO) })
                    }
                    BentoHint("Classic is the original dashboard. Bento is this mobile document — each keeps its own theme.")
                }
                BentoThemeSwatches(settings.themeMode, appViewModel::setTheme)
                BentoHint("Theme on the phone: ${settings.themeMode.name.lowercase()} · Bento palette: exact web kit")
            }
            "appearance" -> {
                BentoLabel("Theme")
                BentoGrid {
                    (0..4).forEach { index ->
                        cell { BentoThemeCard(index, settings.themeMode == themeMode(index), { appViewModel.setTheme(themeMode(index)) }) }
                    }
                }
                BentoLabel("Custom theme")
                BentoHint("Two colours run the whole Bento page. Text, tiles, hairlines and states derive themselves.")
                BentoGrid {
                    cell { BentoTileCard(art = "c", pad = BentoPad.LARGE) { BentoLabel("Page"); BentoValue(backgroundHex, fontSize = 16.sp); BentoInput(backgroundHex, { backgroundHex = it }, "Page hex") } }
                    cell { BentoTileCard(art = "c", pad = BentoPad.LARGE) { BentoLabel("Button"); BentoValue(filledHex, fontSize = 16.sp); BentoInput(filledHex, { filledHex = it }, "Button hex") } }
                }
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
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        BentoFlowerMark(size = 56.dp, color = b.ink, glyphIcon = "bolt", glyphColor = b.accent)
                        BentoChip("Running", sm = true, outline = true)
                    }
                    BentoValue("Every tick", fontSize = 34.sp)
                    BentoHint("Alerts are evaluated on incoming prices. There is no polling interval to tune.")
                }
                BentoGrid {
                    cell { BentoTileCard(tone = BentoTone.VIOLET, art = "b") { BentoLabel("Channels"); BentoValue("3", fontSize = 34.sp) } }
                    cell { BentoTileCard(tone = BentoTone.NAVY, art = "c") { BentoLabel("Feed"); BentoValue("TradingView", fontSize = 20.sp) } }
                }
                BentoPillButton("Test phone sound", { settingsViewModel.testAlarm() }, Modifier.fillMaxWidth(), BentoButtonVariant.GHOST, "bell")
                BentoHint("Hidden instruments: ${settings.hiddenPairs.size} · drawing sets: ${settings.chartDrawings.length}")
            }
            "bots" -> {
                BentoTileCard(wide = true, tone = BentoTone.NAVY, art = "ab", pad = BentoPad.LARGE) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        BentoFlowerMark(size = 52.dp, color = b.accent, glyphIcon = "telegram", glyphColor = b.onAccent)
                        BentoChip(if (settings.telegramBotToken.isNotBlank()) "Configured" else "Not configured", active = settings.telegramBotToken.isNotBlank(), sm = true)
                    }
                    BentoValue("Telegram", fontSize = 28.sp)
                    BentoInput(telegramToken, { telegramToken = it }, "Bot token", password = true)
                    BentoInput(telegramChat, { telegramChat = it }, "Chat id")
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BentoPillButton("Save", { settingsViewModel.saveTelegram(telegramToken, telegramChat) }, Modifier.weight(1f), BentoButtonVariant.ACTION, "check")
                    BentoPillButton("Test", { settingsViewModel.testBot("Telegram") }, Modifier.weight(1f), BentoButtonVariant.GHOST, "send")
                }
                BentoTileCard(wide = true, tone = BentoTone.TEAL, art = "bc", pad = BentoPad.LARGE) {
                    BentoValue("Bale", fontSize = 28.sp)
                    BentoInput(baleToken, { baleToken = it }, "Bot token", password = true)
                    BentoInput(baleChat, { baleChat = it }, "Chat id")
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BentoPillButton("Save", { settingsViewModel.saveBale(baleToken, baleChat) }, Modifier.weight(1f), BentoButtonVariant.ACTION, "check")
                    BentoPillButton("Test", { settingsViewModel.testBot("Bale") }, Modifier.weight(1f), BentoButtonVariant.GHOST, "send")
                }
            }
            "ai" -> {
                BentoHint("${PROVIDER_CATALOG.count { settings.providers[it.id]?.apiKey?.isNotBlank() == true }} of ${PROVIDER_CATALOG.size} providers have a key.")
                PROVIDER_CATALOG.forEach { catalog ->
                    val saved = settings.providers[catalog.id]?.apiKey?.isNotBlank() == true
                    BentoTileCard(wide = true, tone = if (catalog.id == settings.activeProvider) BentoTone.LIME else BentoTone.SURFACE, art = "ab", pad = BentoPad.LARGE) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            BentoFlowerMark(size = 46.dp, color = b.accent, glyph = catalog.name.take(2).uppercase(), glyphColor = b.onAccent)
                            Column(Modifier.weight(1f)) {
                                BentoValue(catalog.name, fontSize = 19.sp)
                                BentoHint(catalog.hint)
                            }
                            BentoChip(if (saved) "Saved" else "No key", active = saved, outline = saved, sm = true)
                        }
                        BentoInput(providerKeys[catalog.id].orEmpty(), { providerKeys = providerKeys + (catalog.id to it) }, "API key", password = true)
                        BentoInput(providerModels[catalog.id].orEmpty().ifBlank { catalog.defaultModel }, { providerModels = providerModels + (catalog.id to it) }, "Model")
                        if (catalog.requiresBaseUrl) {
                            BentoInput(providerUrls[catalog.id].orEmpty().ifBlank { catalog.baseUrl }, { providerUrls = providerUrls + (catalog.id to it) }, "Base URL")
                        }
                        BentoPillButton("Save provider", {
                            settingsViewModel.saveProvider(
                                catalog,
                                providerKeys[catalog.id].orEmpty(),
                                providerModels[catalog.id].orEmpty().ifBlank { catalog.defaultModel },
                                providerUrls[catalog.id].orEmpty().ifBlank { catalog.baseUrl },
                                true,
                            )
                        }, Modifier.fillMaxWidth(), BentoButtonVariant.ACTION, "key")
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            BentoPillButton("Test", {
                                settingsViewModel.testProvider(
                                    catalog,
                                    providerKeys[catalog.id].orEmpty(),
                                    providerModels[catalog.id].orEmpty().ifBlank { catalog.defaultModel },
                                    providerUrls[catalog.id].orEmpty().ifBlank { catalog.baseUrl },
                                )
                            }, Modifier.weight(1f), BentoButtonVariant.GHOST, "send")
                            BentoPillButton("Activate", { settingsViewModel.activateProvider(catalog) }, Modifier.weight(1f), BentoButtonVariant.QUIET, "check")
                            BentoPillButton("Remove", { settingsViewModel.removeProvider(catalog) }, Modifier.weight(1f), BentoButtonVariant.QUIET, "trash")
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
                if (customSkills.isEmpty()) BentoEmptyState("No custom skills", "Add one with + New skill.")
                BentoPillButton("+ New skill", { skillsSheet = true }, Modifier.fillMaxWidth(), BentoButtonVariant.ACTION, "sparkles")
            }
            else -> {
                BentoTileCard(wide = true, tone = BentoTone.VIOLET, art = "ab", pad = BentoPad.LARGE) {
                    BentoFlowerMark(size = 58.dp, color = b.accent, glyphIcon = "wifi", glyphColor = b.onAccent)
                    BentoLabel("Local address")
                    BentoValue(remoteStatus.url ?: "Not serving", fontSize = 18.sp)
                    BentoHint("${remoteStatus.hostname} · everything stays on the LAN")
                }
                BentoGrid {
                    cell { BentoTileCard(tone = BentoTone.LIME) { BentoLabel("State"); BentoValue(remoteStatus.state.name, fontSize = 20.sp) } }
                    cell { BentoTileCard(tone = BentoTone.NAVY) { BentoLabel("Requests"); BentoValue(remoteStatus.requestsServed.toString(), fontSize = 26.sp) } }
                }
                BentoPillButton("Desktop mode", { onNavigate("server") }, Modifier.fillMaxWidth(), BentoButtonVariant.ACTION, "device")
            }
        }
        BentoCapabilityWorkspace("settings")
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
}

/* -------------------------------------------------------------------- Inbox */

@Composable
fun BentoInboxScreen() {
    val context = LocalContext.current
    val items by InboxStore.items.collectAsState()
    val b = Dossier.bento
    var selected by remember { mutableStateOf<InboxItem?>(null) }
    LaunchedEffect(Unit) { InboxStore.load(context) }
    val unread = items.count { !it.read }
    val date = SimpleDateFormat("d MMM yyyy", Locale.US)

    BentoPage {
        BentoTitleRow("Inbox", right = { BentoChip("Clear all", sm = true, onClick = { InboxStore.clear(context) }) })
        BentoGrid {
            cell { BentoTileCard(tone = BentoTone.LIME, art = "abc") { BentoLabel("Unread"); BentoValue(unread.toString(), fontSize = 40.sp) } }
            cell { BentoTileCard(tone = BentoTone.NAVY, art = "b") { BentoLabel("Total"); BentoValue(items.size.toString(), fontSize = 40.sp) } }
        }
        if (items.isEmpty()) {
            BentoTileCard(wide = true, pad = BentoPad.LARGE) {
                BentoLabel("Announcements")
                BentoHint("Messages from the Yildirim team show up here.")
            }
        } else {
            items.forEach { item ->
                BentoTileCard(wide = true, tone = if (!item.read) BentoTone.VIOLET else BentoTone.SURFACE, art = if (!item.read) "ab" else "c", pad = BentoPad.LARGE, onClick = { selected = item }) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        BentoFlowerMark(size = 46.dp, color = if (!item.read) b.accent else b.surface2, glyphIcon = "bell", glyphColor = b.onAccent)
                        if (!item.read) BentoTag("NEW", tone = BentoTone.LIME)
                    }
                    Text(item.title, fontFamily = Dossier.fonts.spaceGrotesk, fontWeight = FontWeight.Bold, fontSize = 19.sp, color = bentoSystemInk())
                    BentoHint(item.body.take(180))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        BentoHint(date.format(Date(item.publishedAt * 1000L)))
                        BentoCircleButton("chevronRight", { selected = item }, size = 38.dp, variant = BentoCircleVariant.PLAIN)
                    }
                }
            }
        }
        BentoCapabilityWorkspace("inbox")
    }

    selected?.let { item ->
        BentoSheet(item.title, "Announcement", { selected = null }) {
            BentoTileCard(wide = true, tone = BentoTone.VIOLET, art = "ab", pad = BentoPad.LARGE) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BentoFlowerMark(size = 48.dp, color = b.accent, glyphIcon = "bell", glyphColor = b.onAccent)
                    Spacer(Modifier.width(12.dp))
                    BentoValue(item.title, fontSize = 20.sp)
                }
                BentoHint(date.format(Date(item.publishedAt * 1000L)))
            }
            BentoTileCard(wide = true, pad = BentoPad.LARGE) { BentoHint(item.body) }
            BentoPillButton("Mark as read", {
                InboxStore.markRead(context, listOf(item.id))
                selected = null
            }, Modifier.fillMaxWidth(), BentoButtonVariant.ACTION, "check")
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
    var imageUri by remember { mutableStateOf<Uri?>(null) }
    val pickMedia = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            imageUri = uri
            status = "Screenshot attached"
        }
    }

    BentoPage {
        BentoEyebrow("Straight to the team")
        BentoTitleRow("Feedback")
        BentoHint("Report a bug or ask for a new feature. The report, the screenshot, your device model and app version go to the team.")
        BentoGrid {
            cell {
                BentoTileCard(tone = BentoTone.PLUM, selected = kind == "bug", art = "ab", pad = BentoPad.LARGE, onClick = { kind = "bug" }) {
                    BentoFlowerMark(size = 48.dp, color = b.rose, glyphIcon = "bug", glyphColor = b.onRose)
                    BentoValue("Bug report", fontSize = 20.sp)
                }
            }
            cell {
                BentoTileCard(tone = BentoTone.TEAL, selected = kind == "feature", art = "ab", pad = BentoPad.LARGE, onClick = { kind = "feature" }) {
                    BentoFlowerMark(size = 48.dp, color = b.mint, glyphIcon = "sparkles", glyphColor = b.onAccent)
                    BentoValue("Feature request", fontSize = 20.sp)
                }
            }
        }
        BentoTileCard(wide = true, pad = BentoPad.LARGE) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                BentoLabel("Message")
                BentoMono("${message.length} / 4000", color = b.inkDim)
            }
            BentoTextArea(message, { message = it.take(4000) }, "Message", placeholder = "What happened?")
        }
        BentoGrid {
            cell {
                BentoTileCard(tone = BentoTone.NAVY, art = "bc", pad = BentoPad.LARGE, onClick = {
                    pickMedia.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }) {
                    BentoGlyph("image", size = 22.dp, tint = b.onNavy)
                    BentoValue("Attach a screenshot", fontSize = 18.sp)
                    BentoHint(if (imageUri != null) "Screenshot attached" else "PNG or JPEG")
                }
            }
            cell {
                BentoTileCard(tone = BentoTone.VIOLET, art = "ab", pad = BentoPad.LARGE, onClick = {
                    val pasted = clipboardImageUri(context)
                    if (pasted != null) {
                        imageUri = pasted
                        status = "Screenshot pasted"
                    } else {
                        status = "No image on the clipboard"
                    }
                }) {
                    BentoGlyph("copy", size = 22.dp, tint = b.onViolet)
                    BentoValue("Paste screenshot", fontSize = 18.sp)
                    BentoHint("From the clipboard")
                }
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
                scope.launch {
                    val image = imageUri?.let { FeedbackRelay.encodeFeedbackImage(context, it) }
                    if (imageUri != null && image == null) {
                        status = "The attached image could not be decoded — pick another screenshot."
                        return@launch
                    }
                    val failure = runCatching {
                        FeedbackRelay.send(context, kind, message.trim(), image, platform = "android")
                    }.exceptionOrNull()
                    status = failure?.message ?: "Sent to the team"
                    if (failure == null) {
                        message = ""
                        imageUri = null
                    }
                }
            },
            Modifier.fillMaxWidth(),
            BentoButtonVariant.ACTION,
            "send",
            enabled = message.trim().length >= 3,
        )
        BentoCapabilityWorkspace("feedback")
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
    val status by viewModel.status.collectAsState()
    val devices by viewModel.devices.collectAsState()
    val qr by viewModel.qr.collectAsState()
    val pairing by viewModel.pairing.collectAsState()
    val b = Dossier.bento
    var hostname by remember { mutableStateOf(status.hostname) }
    LaunchedEffect(status.hostname) { hostname = status.hostname }

    BentoPage {
        BentoTitleRow("Desktop mode")
        BentoHint("The phone is the server. Both UIs are served from this address over your own Wi-Fi.")
        BentoTileCard(wide = true, tone = BentoTone.VIOLET, art = "ab", pad = BentoPad.LARGE) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                BentoFlowerMark(size = 58.dp, color = b.accent, glyphIcon = "wifi", glyphColor = b.onAccent)
                BentoChip(if (status.running) "Serving" else "Stopped", active = status.running, sm = true)
            }
            BentoLabel("Local address")
            BentoValue(status.url ?: "Not serving", fontSize = 20.sp)
            BentoHint("${status.hostname} · everything stays on the LAN")
        }
        BentoGrid {
            cell { BentoTileCard(tone = BentoTone.LIME, art = "c") { BentoLabel("Paired devices"); BentoValue(devices.size.toString(), fontSize = 36.sp); BentoHint("max 24") } }
            cell { BentoTileCard(tone = BentoTone.NAVY, art = "b") { BentoLabel("State"); BentoValue(status.state.name, fontSize = 20.sp); BentoHint("Ktor + CIO on the phone") } }
        }
        BentoTileCard(wide = true, pad = BentoPad.LARGE, art = "a") {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                BentoLabel("Pair a browser")
                BentoCircleButton("refresh", { viewModel.newPairingCode() }, size = 38.dp, variant = BentoCircleVariant.PLAIN)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (qr != null) {
                    Image(qr!!, "Pairing QR", Modifier.size(112.dp).background(Color.White).padding(6.dp))
                } else {
                    BentoFlowerMark(size = 96.dp, color = b.accent, glyphIcon = "wifi", glyphColor = b.onAccent)
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    BentoHint("Scan the code, or type the six digits into the pairing screen.")
                    BentoChip(if (pairing != null) "Code on the phone" else "Pairing ready", active = true, sm = true)
                }
            }
        }
        BentoTileCard(wide = true, pad = BentoPad.LARGE) {
            BentoLabel("Local name")
            BentoInput(hostname, { hostname = it }, "Local name")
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
        BentoLabel("Interface style")
        BentoGrid {
            cell { BentoUiStyleCard("Classic", "The original dashboard", settings.uiStyle == UiStyle.CLASSIC, { appViewModel.setUiStyle(UiStyle.CLASSIC) }, bento = false) }
            cell { BentoUiStyleCard("Bento", "This mobile UI", settings.uiStyle == UiStyle.BENTO, { appViewModel.setUiStyle(UiStyle.BENTO) }, bento = true) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BentoPillButton(if (status.running) "Stop" else "Start", { if (status.running) viewModel.stop() else viewModel.start() }, Modifier.weight(1f), BentoButtonVariant.GHOST, "wifi")
            BentoPillButton("Settings", { onNavigate("settings") }, Modifier.weight(1f), BentoButtonVariant.QUIET, "sliders")
        }
        BentoCapabilityWorkspace("server")
    }
}

/* --------------------------------------------------------- Every endpoint */

@Composable
fun BentoCapabilitiesScreen(onNavigate: (String) -> Unit) {
    val features = remember { RemoteFeatures.all() }
    val operations = features.sumOf { feature -> feature.capabilities.sumOf { it.operations.size } }
    val b = Dossier.bento
    BentoPage {
        BentoTitleRow("Every endpoint")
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
                    BentoFlowerMark(size = 46.dp, color = b.accent, glyph = feature.rune, glyphColor = b.onAccent)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        BentoValue(feature.title, fontSize = 19.sp)
                        BentoHint(feature.summary)
                    }
                    BentoTag("${ops.size}", tone = BentoTone.LIME)
                }
                ops.take(6).forEach { op ->
                    BentoListRow {
                        BentoChip(op.method, sm = true, outline = op.method == "POST" || op.method == "PUT")
                        Text(op.title, Modifier.weight(1f), fontFamily = Dossier.fonts.inter, fontSize = 12.sp, color = b.ink, maxLines = 1)
                        BentoMono(op.path, color = b.inkDim)
                    }
                }
            }
        }
        BentoHint("The classic dashboard builds its navigation from the same registry. Bento draws it as tiles.")
        BentoPillButton("Settings", { onNavigate("settings") }, Modifier.fillMaxWidth(), BentoButtonVariant.GHOST, "sliders")
        BentoCapabilityWorkspace("capabilities")
    }
}
