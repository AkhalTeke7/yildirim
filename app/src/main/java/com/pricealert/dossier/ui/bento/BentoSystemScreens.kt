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
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pricealert.dossier.data.AppSettings
import com.pricealert.dossier.data.ThemePreview
import com.pricealert.dossier.data.admin.AdminImages
import com.pricealert.dossier.data.admin.ArticleParser
import com.pricealert.dossier.data.admin.FeedbackRelay
import com.pricealert.dossier.data.admin.InboxStore
import com.pricealert.dossier.data.ai.BUILTIN_SKILLS
import com.pricealert.dossier.data.ai.PROVIDER_CATALOG
import com.pricealert.dossier.data.ai.ProviderCatalog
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
    val voice: BentoSettingsVoice,
    val badgeFill: Color,
    val badgeInk: Color,
    val watermark: String,
)

private val BENTO_SETTINGS_PANES = listOf(
    BentoSettingsPane("appearance", "Appearance", "Appearance", BentoTone.VIOLET, "sliders", BentoSettingsVoice.SLATE, Color(0xFFB9A8FF), Color(0xFF221A4D), "dots"),
    BentoSettingsPane("engine", "Live alert engine", "Alert engine", BentoTone.TEAL, "pulse", BentoSettingsVoice.FOREST, Color(0xFF6FE0B4), Color(0xFF0F3326), "clock"),
    BentoSettingsPane("bots", "Telegram & Bale bots", "Bots", BentoTone.NAVY, "send", BentoSettingsVoice.OCEAN, Color(0xFFFFC65C), Color(0xFF3D2A06), "plane"),
    BentoSettingsPane("ai", "AI providers", "AI providers", BentoTone.LIME, "key", BentoSettingsVoice.ACCENT, Color(0xFF14131A), Color(0xFFFFFFFF), "levels"),
    BentoSettingsPane("skills", "Custom skills", "Custom skills", BentoTone.PLUM, "sparkles", BentoSettingsVoice.EMBER, Color(0xFFFFB08A), Color(0xFF3D1C14), "target"),
    BentoSettingsPane("remote", "Desktop mode", "Connection", BentoTone.INK, "desktop", BentoSettingsVoice.INDIGO, Color(0xFFDBE7FF), Color(0xFF14204A), "globe"),
)

private val PROVIDER_CARD_VOICES = listOf(
    BentoSettingsVoice.SLATE,
    BentoSettingsVoice.FOREST,
    BentoSettingsVoice.EMBER,
    BentoSettingsVoice.DEEP_TEAL,
    BentoSettingsVoice.OCEAN,
    BentoSettingsVoice.INDIGO,
)

private val SKILL_CARD_VOICES = listOf(
    BentoSettingsVoice.SLATE,
    BentoSettingsVoice.FOREST,
    BentoSettingsVoice.DEEP_TEAL,
    BentoSettingsVoice.EMBER,
    BentoSettingsVoice.INDIGO,
    BentoSettingsVoice.OCEAN,
)

private val SKILL_BADGE_FILLS = listOf(
    Color(0xFFC9FF36),
    Color(0xFF6FE0B4),
    Color(0xFFDBE7FF),
    Color(0xFFFFB08A),
    Color(0xFFB9A8FF),
    Color(0xFFFFB0C8),
    Color(0xFFFFC65C),
)

private val SKILL_WATERMARKS = listOf("clock", "globe", "target", "levels", "journal", "news", "candles")

@Composable
private fun bentoSettingsEyebrowColor(): Color {
    val b = Dossier.bento
    return if (b.page.luminance() > 0.38f) b.plum else Color(0xFFFFB48A)
}

@Composable
private fun BentoSettingsSectionHeader(
    eyebrow: String,
    title: String,
    subtitle: String = "",
    onBack: () -> Unit,
) {
    val b = Dossier.bento
    Column(Modifier.fillMaxWidth().padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(
                Modifier
                    .size(52.dp)
                    .clip(CircleShape)
                    .background(b.surface2)
                    .border(1.dp, b.hairline, CircleShape)
                    .clickable(role = Role.Button, onClick = onBack)
                    .semantics { contentDescription = "Back to settings" },
                contentAlignment = Alignment.Center,
            ) {
                BentoGlyph("chevronLeft", size = 20.dp, tint = b.ink, decorated = false)
            }
            Text(
                eyebrow.uppercase(),
                fontFamily = Dossier.fonts.jetbrainsMono,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp,
                letterSpacing = 3.sp,
                color = bentoSettingsEyebrowColor(),
            )
        }
        Text(
            title,
            fontFamily = Dossier.fonts.spaceGrotesk,
            fontWeight = FontWeight.Bold,
            fontSize = 32.sp,
            letterSpacing = (-0.8).sp,
            color = b.ink,
        )
        if (subtitle.isNotBlank()) {
            Text(
                subtitle,
                fontFamily = Dossier.fonts.spaceGrotesk,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                color = b.inkSoft,
            )
        }
    }
}

@Composable
private fun BentoSettingsStatusPill(
    text: String,
    accent: Boolean,
) {
    val b = Dossier.bento
    Box(
        Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(if (accent) b.accent else Color(0xA30B0A10))
            .padding(horizontal = 14.dp, vertical = 6.dp),
    ) {
        Text(
            text,
            fontFamily = Dossier.fonts.spaceGrotesk,
            fontWeight = FontWeight.Bold,
            fontSize = 13.sp,
            color = if (accent) b.onAccent else Color.White,
        )
    }
}

@Composable
private fun BentoSettingsDarkPillInput(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    password: Boolean = false,
    mono: Boolean = false,
    leading: (@Composable () -> Unit)? = null,
    stackedLabel: String = "",
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = if (leading != null || stackedLabel.isNotBlank()) 68.dp else 54.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(Color(0xA60B0A10))
            .padding(
                horizontal = if (leading != null) 16.dp else 20.dp,
                vertical = if (leading != null || stackedLabel.isNotBlank()) 12.dp else 14.dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (leading != null) leading()
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            if (stackedLabel.isNotBlank()) {
                Text(
                    stackedLabel.uppercase(),
                    fontFamily = Dossier.fonts.jetbrainsMono,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp,
                    letterSpacing = 2.sp,
                    color = Color(0xFFD5D3DD),
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = TextStyle(
                    fontFamily = if (mono) Dossier.fonts.jetbrainsMono else Dossier.fonts.spaceGrotesk,
                    fontWeight = if (stackedLabel.isNotBlank() && mono) FontWeight.Bold else FontWeight.Medium,
                    fontSize = if (stackedLabel.isNotBlank() && mono) 20.sp else 16.sp,
                    color = Color.White,
                ),
                cursorBrush = SolidColor(Dossier.bento.accent),
                visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
                keyboardOptions = KeyboardOptions(
                    keyboardType = if (password) KeyboardType.Password else KeyboardType.Text,
                ),
                modifier = Modifier.fillMaxWidth(),
                decorationBox = { inner ->
                    Box(contentAlignment = Alignment.CenterStart) {
                        if (value.isEmpty() && placeholder.isNotEmpty()) {
                            Text(
                                placeholder,
                                fontFamily = if (mono) Dossier.fonts.jetbrainsMono else Dossier.fonts.spaceGrotesk,
                                fontSize = 15.sp,
                                color = Color.White.copy(alpha = 0.62f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        inner()
                    }
                },
            )
        }
        if (trailing != null) trailing()
    }
}

/** One numbered sculpted Bento card per settings destination. */
@Composable
private fun BentoSettingsIndexTile(
    entry: BentoSettingsPane,
    number: Int,
    summary: String,
    modifier: Modifier = Modifier,
    onOpen: (String) -> Unit,
) {
    val ink = bentoSettingsInk(entry.voice)
    val shape = RoundedCornerShape(34.dp)
    Box(
        modifier
            .defaultMinSize(minHeight = 224.dp)
            .clip(shape)
            .background(bentoSettingsBrush(entry.voice))
            .clickable { onOpen(entry.id) }
            .padding(22.dp),
    ) {
        BentoSettingsWatermark(
            kind = entry.watermark,
            tint = ink,
            alpha = if (entry.voice == BentoSettingsVoice.ACCENT) 0.16f else 0.22f,
            modifier = Modifier.size(144.dp).align(Alignment.CenterEnd),
        )
        Column(Modifier.fillMaxWidth().defaultMinSize(minHeight = 180.dp), verticalArrangement = Arrangement.SpaceBetween) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top,
            ) {
                BentoSettingsFlowerBadge(
                    kind = entry.icon,
                    fill = entry.badgeFill,
                    ink = entry.badgeInk,
                    size = 50.dp,
                )
                Text(
                    number.toString().padStart(2, '0'),
                    fontFamily = Dossier.fonts.jetbrainsMono,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp,
                    letterSpacing = 3.sp,
                    color = ink.copy(alpha = 0.88f),
                )
            }
            Spacer(Modifier.height(22.dp))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    entry.group.uppercase(),
                    fontFamily = Dossier.fonts.jetbrainsMono,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp,
                    letterSpacing = 3.sp,
                    color = ink.copy(alpha = 0.92f),
                )
                Text(
                    summary,
                    fontFamily = Dossier.fonts.spaceGrotesk,
                    fontWeight = FontWeight.Bold,
                    fontSize = 32.sp,
                    letterSpacing = (-0.8).sp,
                    color = ink,
                )
                Spacer(Modifier.height(2.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        "VIEW DETAILS",
                        fontFamily = Dossier.fonts.jetbrainsMono,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        letterSpacing = 2.5.sp,
                        color = ink.copy(alpha = 0.90f),
                    )
                    BentoGlyph("chevronRight", size = 14.dp, tint = ink.copy(alpha = 0.90f), decorated = false)
                }
            }
        }
    }
}

private fun themeMode(index: Int): ThemeMode = when (index) {
    1 -> ThemeMode.DAY
    2 -> ThemeMode.DAWN
    3 -> ThemeMode.NAVY
    4 -> ThemeMode.CUSTOM
    else -> ThemeMode.NIGHT
}

private data class ActiveKeyEditorState(
    val catalog: ProviderCatalog,
    val keyId: String?,
)

private data class ActiveSkillEditorState(
    val id: String?,
    val name: String,
    val tagline: String,
    val rune: String,
    val prompt: String,
)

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

    var telegramToken by remember { mutableStateOf("") }
    var telegramChat by remember(settings.telegramChatId) { mutableStateOf(settings.telegramChatId) }
    var baleToken by remember { mutableStateOf("") }
    var baleChat by remember(settings.baleChatId) { mutableStateOf(settings.baleChatId) }

    var keyEditor by remember { mutableStateOf<ActiveKeyEditorState?>(null) }
    var draftKeyName by remember { mutableStateOf("") }
    var draftApiKey by remember { mutableStateOf("") }
    var draftModel by remember { mutableStateOf("") }
    var draftBaseUrl by remember { mutableStateOf("") }
    var draftMakeActive by remember { mutableStateOf(true) }

    var skillEditor by remember { mutableStateOf<ActiveSkillEditorState?>(null) }
    var workspaceSheet by remember { mutableStateOf(false) }

    fun openProviderKeySheet(catalog: ProviderCatalog, existingKeyId: String? = null) {
        val keys = settings.keysFor(catalog.id)
        val editingKey = existingKeyId?.let { id -> keys.firstOrNull { it.id == id } }
        draftKeyName = editingKey?.name.orEmpty()
        draftApiKey = ""
        draftModel = editingKey?.model?.ifBlank { catalog.defaultModel } ?: catalog.defaultModel
        draftBaseUrl = editingKey?.baseUrl?.ifBlank { catalog.baseUrl } ?: catalog.baseUrl
        draftMakeActive = if (editingKey != null) editingKey.id == settings.activeKey else keys.isEmpty()
        keyEditor = ActiveKeyEditorState(catalog = catalog, keyId = editingKey?.id)
    }

    LaunchedEffect(part) {
        pane = if (part == "remote" || part == "connection") {
            onNavigate("server")
            "index"
        } else {
            part.ifBlank { "index" }
        }
    }
    LaunchedEffect(flash) {
        if (flash != null) {
            delay(3_500L)
            settingsViewModel.clearFlash()
        }
    }

    BentoPage {
        if (flash != null) {
            BentoTileCard(wide = true, tone = BentoTone.LIME) { BentoHint(flash.orEmpty()) }
        }

        when (pane) {
            "index" -> {
                Column(Modifier.fillMaxWidth().padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        "Settings",
                        fontFamily = Dossier.fonts.spaceGrotesk,
                        fontWeight = FontWeight.Bold,
                        fontSize = 34.sp,
                        letterSpacing = (-0.8).sp,
                        color = b.ink,
                    )
                    Text(
                        "Manage your workspace and phone-backed services.",
                        fontFamily = Dossier.fonts.spaceGrotesk,
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                        color = b.inkSoft,
                    )
                }

                val botCount = listOf(
                    settings.telegramBotToken.isNotBlank() && settings.telegramChatId.isNotBlank(),
                    settings.baleBotToken.isNotBlank() && settings.baleChatId.isNotBlank(),
                ).count { it }
                val keyCount = PROVIDER_CATALOG.count { catalog ->
                    settings.keysFor(catalog.id).any { it.apiKey.isNotBlank() } ||
                        settings.providers[catalog.id]?.apiKey?.isNotBlank() == true
                }
                fun summary(entry: BentoSettingsPane): String = when (entry.id) {
                    "appearance" -> settings.themeMode.name.lowercase().replaceFirstChar { it.uppercase() }
                    "engine" -> "Every tick"
                    "bots" -> "$botCount linked"
                    "ai" -> "$keyCount with keys"
                    "skills" -> "${customSkills.size} saved"
                    else -> if (remoteStatus.running) "Serving" else "Stopped"
                }

                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    BENTO_SETTINGS_PANES.forEachIndexed { index, entry ->
                        BentoSettingsIndexTile(
                            entry = entry,
                            number = index + 1,
                            summary = summary(entry),
                            modifier = Modifier.fillMaxWidth(),
                            onOpen = { target ->
                                if (target == "remote") onNavigate("server") else pane = target
                            },
                        )
                    }
                }
            }

            "appearance" -> {
                Column(
                    Modifier.fillMaxWidth().padding(top = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            Modifier
                                .size(52.dp)
                                .clip(CircleShape)
                                .background(b.surface2)
                                .border(1.dp, b.hairline, CircleShape)
                                .clickable(role = Role.Button) { pane = "index" }
                                .semantics { contentDescription = "Back to settings" },
                            contentAlignment = Alignment.Center,
                        ) {
                            BentoGlyph("chevronLeft", size = 20.dp, tint = b.ink, decorated = false)
                        }
                        Text(
                            "SETTINGS · BENTO",
                            modifier = Modifier.weight(1f),
                            textAlign = TextAlign.Center,
                            fontFamily = Dossier.fonts.jetbrainsMono,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            letterSpacing = 3.sp,
                            color = bentoSettingsEyebrowColor(),
                        )
                        Spacer(Modifier.size(52.dp))
                    }
                    Text(
                        "Appearance",
                        fontFamily = Dossier.fonts.spaceGrotesk,
                        fontWeight = FontWeight.Bold,
                        fontSize = 32.sp,
                        letterSpacing = (-0.8).sp,
                        color = b.ink,
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        "Bento keeps five palettes of its own on this phone; switching one never recolours Classic.",
                        fontFamily = Dossier.fonts.spaceGrotesk,
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                        color = b.inkSoft,
                        textAlign = TextAlign.Center,
                    )
                }

                BentoLabel("Bento theme")
                BentoGrid {
                    (0..3).forEach { index ->
                        cell {
                            BentoThemeCard(
                                specIndex = index,
                                active = settings.themeMode == themeMode(index),
                                onClick = { appViewModel.setTheme(themeMode(index)) },
                            )
                        }
                    }
                    cell(wide = true) {
                        BentoThemeCard(
                            specIndex = 4,
                            active = settings.themeMode == ThemeMode.CUSTOM,
                            onClick = { appViewModel.setTheme(ThemeMode.CUSTOM) },
                        )
                    }
                }

                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(34.dp))
                        .background(bentoSettingsBrush(BentoSettingsVoice.FOREST))
                        .padding(22.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    CompositionLocalProvider(LocalBentoTileInk provides Color(0xFFE3F3E6)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            BentoSettingsFlowerBadge(
                                kind = "tune",
                                fill = Color(0xFF6FE0B4),
                                ink = Color(0xFF0F3326),
                                size = 50.dp,
                            )
                            BentoLabel("Custom theme")
                        }
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        listOf("Page" to backgroundHex, "Button" to filledHex).forEach { (name, hex) ->
                            val color = hex.removePrefix("#").toLongOrNull(16)?.or(0xFF000000L) ?: 0xFF000000L
                            BentoSettingsDarkPillInput(
                                value = hex,
                                onValueChange = { if (name == "Page") backgroundHex = it else filledHex = it },
                                placeholder = "#0B0A10",
                                mono = true,
                                stackedLabel = "$name hex",
                                trailing = {
                                    Box(
                                        Modifier
                                            .size(34.dp)
                                            .clip(CircleShape)
                                            .background(Color(color))
                                            .border(2.5.dp, Color.White.copy(alpha = 0.36f), CircleShape)
                                            .clickable(role = Role.Button) { pickedArgb = color; pickColor = name }
                                            .semantics { contentDescription = "Choose $name colour" },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        BentoGlyph("palette", size = 15.dp, tint = Color.Transparent, decorated = false)
                                    }
                                },
                            )
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 62.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(b.accent)
                            .clickable(role = Role.Button) { appViewModel.setCustomTheme(backgroundHex, filledHex) }
                            .padding(horizontal = 24.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            "Apply custom Bento theme",
                            fontFamily = Dossier.fonts.spaceGrotesk,
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp,
                            color = b.onAccent,
                        )
                    }
                }

                BentoLabel("Interface style")
                BentoGrid {
                    cell { BentoUiStyleCard("Classic", "The original dashboard", settings.uiStyle == UiStyle.CLASSIC, { appViewModel.setUiStyle(UiStyle.CLASSIC) }, bento = false) }
                    cell { BentoUiStyleCard("Bento", "This mobile UI", settings.uiStyle == UiStyle.BENTO, { appViewModel.setUiStyle(UiStyle.BENTO) }, bento = true) }
                }
            }

            "engine" -> {
                BentoSettingsSectionHeader(
                    eyebrow = "SETTINGS / ALERTS",
                    title = "Live alert engine",
                    onBack = { pane = "index" },
                )

                Box(
                    Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 264.dp)
                        .clip(RoundedCornerShape(34.dp))
                        .background(b.accent)
                        .padding(24.dp),
                ) {
                    BentoSettingsWatermark(
                        kind = "heroClock",
                        tint = b.onAccent,
                        alpha = 0.14f,
                        modifier = Modifier.size(190.dp).align(Alignment.TopEnd),
                    )
                    Column(
                        Modifier.fillMaxWidth().defaultMinSize(minHeight = 216.dp),
                        verticalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Top,
                        ) {
                            BentoSettingsFlowerBadge(
                                kind = "pulse",
                                fill = Color(0xFF14131A),
                                ink = Color.White,
                                size = 50.dp,
                            )
                            Text(
                                "01",
                                fontFamily = Dossier.fonts.jetbrainsMono,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                letterSpacing = 3.sp,
                                color = b.onAccent.copy(alpha = 0.86f),
                            )
                        }
                        Spacer(Modifier.height(24.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                "EVALUATION",
                                fontFamily = Dossier.fonts.jetbrainsMono,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                letterSpacing = 3.sp,
                                color = b.onAccent.copy(alpha = 0.90f),
                            )
                            Text(
                                "Every tick",
                                fontFamily = Dossier.fonts.spaceGrotesk,
                                fontWeight = FontWeight.Bold,
                                fontSize = 46.sp,
                                letterSpacing = (-1.2).sp,
                                color = b.onAccent,
                            )
                            Text(
                                "Alerts are evaluated on incoming prices. There is no polling interval to tune.",
                                fontFamily = Dossier.fonts.spaceGrotesk,
                                fontSize = 15.sp,
                                lineHeight = 21.sp,
                                color = b.onAccent.copy(alpha = 0.90f),
                            )
                        }
                    }
                }

                BentoLabel("Delivery channels")
                BentoHint("A test is a real delivery attempt through the configured bot; the phone alarm really rings.")

                data class EngineChannelSpec(
                    val idx: String,
                    val voice: BentoSettingsVoice,
                    val badgeFill: Color,
                    val badgeInk: Color,
                    val watermark: String,
                    val label: String,
                    val configured: Boolean,
                    val onTest: () -> Unit,
                )

                val channels = listOf(
                    EngineChannelSpec(
                        idx = "02",
                        voice = BentoSettingsVoice.FOREST,
                        badgeFill = Color(0xFF6FE0B4),
                        badgeInk = Color(0xFF0F3326),
                        watermark = "phone",
                        label = "Phone",
                        configured = true,
                        onTest = { settingsViewModel.testAlarm() },
                    ),
                    EngineChannelSpec(
                        idx = "03",
                        voice = BentoSettingsVoice.OCEAN,
                        badgeFill = Color(0xFFDBE7FF),
                        badgeInk = Color(0xFF14204A),
                        watermark = "plane",
                        label = "Telegram",
                        configured = settings.telegramBotToken.isNotBlank() && settings.telegramChatId.isNotBlank(),
                        onTest = { settingsViewModel.testBot("Telegram") },
                    ),
                    EngineChannelSpec(
                        idx = "04",
                        voice = BentoSettingsVoice.INDIGO,
                        badgeFill = Color(0xFFB9A8FF),
                        badgeInk = Color(0xFF221A4D),
                        watermark = "bubble",
                        label = "Bale",
                        configured = settings.baleBotToken.isNotBlank() && settings.baleChatId.isNotBlank(),
                        onTest = { settingsViewModel.testBot("Bale") },
                    ),
                )

                channels.forEach { ch ->
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 256.dp)
                            .clip(RoundedCornerShape(34.dp))
                            .background(bentoSettingsBrush(ch.voice))
                            .padding(22.dp),
                    ) {
                        BentoSettingsWatermark(
                            kind = ch.watermark,
                            tint = Color.White,
                            alpha = 0.17f,
                            modifier = Modifier.size(164.dp).align(Alignment.TopEnd),
                        )
                        Column(
                            Modifier.fillMaxWidth().defaultMinSize(minHeight = 212.dp),
                            verticalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.Top,
                            ) {
                                BentoSettingsFlowerBadge(
                                    kind = "send",
                                    fill = ch.badgeFill,
                                    ink = ch.badgeInk,
                                    size = 50.dp,
                                )
                                Text(
                                    ch.idx,
                                    fontFamily = Dossier.fonts.jetbrainsMono,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                    letterSpacing = 3.sp,
                                    color = Color.White.copy(alpha = 0.88f),
                                )
                            }
                            Spacer(Modifier.height(22.dp))
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text(
                                    ch.label,
                                    fontFamily = Dossier.fonts.spaceGrotesk,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 30.sp,
                                    letterSpacing = (-0.6).sp,
                                    color = Color.White,
                                )
                                BentoSettingsStatusPill(
                                    text = if (ch.configured) "configured" else "not configured",
                                    accent = ch.configured,
                                )
                                Box(
                                    Modifier
                                        .padding(top = 4.dp)
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = 50.dp)
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(Color(0xFFF4F3F8))
                                        .clickable(role = Role.Button, onClick = ch.onTest),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        "Test",
                                        fontFamily = Dossier.fonts.spaceGrotesk,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 15.sp,
                                        color = Color(0xFF14131A),
                                    )
                                }
                            }
                        }
                    }
                }
                BentoHint("Delivery tests use your saved credentials.")
            }

            "bots" -> {
                BentoSettingsSectionHeader(
                    eyebrow = "SETTINGS / MESSAGING",
                    title = "Telegram & Bale bots",
                    onBack = { pane = "index" },
                )

                @Composable
                fun BotSculptedCard(
                    idx: String,
                    voice: BentoSettingsVoice,
                    watermark: String,
                    name: String,
                    configured: Boolean,
                    tokenValue: String,
                    onTokenChange: (String) -> Unit,
                    chatValue: String,
                    onChatChange: (String) -> Unit,
                    onSave: () -> Unit,
                    onTest: () -> Unit,
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(34.dp))
                            .background(bentoSettingsBrush(voice))
                            .padding(22.dp),
                    ) {
                        BentoSettingsWatermark(
                            kind = watermark,
                            tint = Color.White,
                            alpha = 0.16f,
                            modifier = Modifier.size(168.dp).align(Alignment.TopEnd),
                        )
                        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.Top,
                            ) {
                                BentoSettingsFlowerBadge(
                                    kind = "send",
                                    fill = Color(0xFF14131A),
                                    ink = Color.White,
                                    size = 50.dp,
                                )
                                Text(
                                    idx,
                                    fontFamily = Dossier.fonts.jetbrainsMono,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                    letterSpacing = 3.sp,
                                    color = Color.White.copy(alpha = 0.88f),
                                )
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Text(
                                    name,
                                    fontFamily = Dossier.fonts.spaceGrotesk,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 32.sp,
                                    letterSpacing = (-0.6).sp,
                                    color = Color.White,
                                )
                                BentoSettingsStatusPill(
                                    text = if (configured) "Configured" else "no key · not configured",
                                    accent = configured,
                                )
                            }
                            Text(
                                "Blank keeps the stored token. Type clear to remove it.",
                                fontFamily = Dossier.fonts.spaceGrotesk,
                                fontSize = 14.sp,
                                lineHeight = 20.sp,
                                color = Color.White.copy(alpha = 0.92f),
                            )
                            BentoSettingsDarkPillInput(
                                value = tokenValue,
                                onValueChange = onTokenChange,
                                placeholder = if (configured) "stored on phone · blank keeps it" else "paste the bot token",
                                password = true,
                                stackedLabel = "$name bot token",
                                leading = {
                                    BentoSettingsFlowerBadge(
                                        kind = "tokenPhone",
                                        fill = Color(0xFFFFB08A),
                                        ink = Color(0xFF14131A),
                                        size = 50.dp,
                                    )
                                },
                            )
                            BentoSettingsDarkPillInput(
                                value = chatValue,
                                onValueChange = onChatChange,
                                placeholder = "123456789 or @channel",
                                stackedLabel = "$name chat ID",
                                leading = {
                                    BentoSettingsFlowerBadge(
                                        kind = "chatCard",
                                        fill = Color(0xFF6FE0B4),
                                        ink = Color(0xFF14131A),
                                        size = 50.dp,
                                    )
                                },
                            )
                            Row(
                                Modifier.fillMaxWidth().padding(top = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Box(
                                    Modifier
                                        .weight(1f)
                                        .defaultMinSize(minHeight = 54.dp)
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(b.accent)
                                        .clickable(role = Role.Button, onClick = onSave),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        "Save $name",
                                        fontFamily = Dossier.fonts.spaceGrotesk,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 15.sp,
                                        color = b.onAccent,
                                    )
                                }
                                Box(
                                    Modifier
                                        .weight(1f)
                                        .defaultMinSize(minHeight = 54.dp)
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(Color(0xFF14131A))
                                        .clickable(role = Role.Button, onClick = onTest),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        "Test $name",
                                        fontFamily = Dossier.fonts.spaceGrotesk,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 15.sp,
                                        color = Color.White,
                                    )
                                }
                            }
                        }
                    }
                }

                BotSculptedCard(
                    idx = "01",
                    voice = BentoSettingsVoice.OCEAN,
                    watermark = "plane",
                    name = "Telegram",
                    configured = settings.telegramBotToken.isNotBlank() && settings.telegramChatId.isNotBlank(),
                    tokenValue = telegramToken,
                    onTokenChange = { telegramToken = it },
                    chatValue = telegramChat,
                    onChatChange = { telegramChat = it },
                    onSave = {
                        settingsViewModel.saveTelegram(telegramToken, telegramChat)
                        telegramToken = ""
                    },
                    onTest = { settingsViewModel.testBot("Telegram") },
                )

                BotSculptedCard(
                    idx = "02",
                    voice = BentoSettingsVoice.INDIGO,
                    watermark = "bubble",
                    name = "Bale",
                    configured = settings.baleBotToken.isNotBlank() && settings.baleChatId.isNotBlank(),
                    tokenValue = baleToken,
                    onTokenChange = { baleToken = it },
                    chatValue = baleChat,
                    onChatChange = { baleChat = it },
                    onSave = {
                        settingsViewModel.saveBale(baleToken, baleChat)
                        baleToken = ""
                    },
                    onTest = { settingsViewModel.testBot("Bale") },
                )
            }

            "ai" -> {
                val readyCount = PROVIDER_CATALOG.count { catalog ->
                    catalog.keyless || settings.keysFor(catalog.id).any { it.apiKey.isNotBlank() }
                }
                val subtitle = if (focusedCustomProvider) "" else {
                    "$readyCount of ${PROVIDER_CATALOG.size} providers are ready · " +
                        (if (settings.keys.size == 1) "1 key stored." else "${settings.keys.size} keys stored.") +
                        " Each key keeps its own name, model and endpoint; one of them is live in chat."
                }
                BentoSettingsSectionHeader(
                    eyebrow = "SETTINGS / AI",
                    title = if (focusedCustomProvider) "Custom API endpoint" else "AI providers",
                    subtitle = subtitle,
                    onBack = { if (focusedCustomProvider) onNavigate("settings/ai") else pane = "index" },
                )
                if (focusedCustomProvider) {
                    BentoPillButton("All AI providers", { onNavigate("settings/ai") }, Modifier.fillMaxWidth(), BentoButtonVariant.QUIET, "chevronLeft")
                }

                val providerCatalog = if (focusedCustomProvider) PROVIDER_CATALOG.filter { it.id == "custom" }
                    else PROVIDER_CATALOG
                providerCatalog.forEachIndexed { index, catalog ->
                    val keys = settings.keysFor(catalog.id)
                    val isActive = catalog.id == settings.activeProvider
                    val saved = keys.any { it.apiKey.isNotBlank() }
                    val voice = PROVIDER_CARD_VOICES[index % PROVIDER_CARD_VOICES.size]
                    val activeModel = keys.firstOrNull { it.id == settings.activeKey }?.model?.takeIf { it.isNotBlank() }
                        ?: keys.firstOrNull()?.model?.takeIf { it.isNotBlank() }
                        ?: catalog.defaultModel
                    val statusText = when {
                        catalog.keyless -> "No key needed"
                        keys.isEmpty() -> "no key · not configured"
                        keys.size == 1 -> "1 key saved on phone"
                        else -> "${keys.size} keys saved on phone"
                    }

                    val outerShape = RoundedCornerShape(37.dp)
                    val cardShape = RoundedCornerShape(34.dp)
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .then(
                                if (isActive) Modifier.border(3.dp, b.accent, outerShape).padding(3.dp)
                                else Modifier,
                            )
                            .defaultMinSize(minHeight = 252.dp)
                            .clip(cardShape)
                            .background(bentoSettingsBrush(voice))
                            .padding(22.dp),
                    ) {
                        BentoSettingsWatermark(
                            kind = "providerOrb",
                            tint = Color.White,
                            alpha = 0.18f,
                            modifier = Modifier.size(160.dp).align(Alignment.TopEnd),
                        )
                        Column(
                            Modifier.fillMaxWidth().defaultMinSize(minHeight = 208.dp),
                            verticalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.Top,
                            ) {
                                Box(
                                    Modifier
                                        .size(52.dp)
                                        .rotate(8f)
                                        .clip(RoundedCornerShape(20.dp))
                                        .background(Color(0xFFF4F3F8)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        catalog.name.take(1).uppercase(),
                                        fontFamily = Dossier.fonts.spaceGrotesk,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 24.sp,
                                        color = Color(0xFF14131A),
                                    )
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    if (isActive) {
                                        BentoSettingsStatusPill(text = "active", accent = true)
                                    }
                                    Text(
                                        (index + 1).toString().padStart(2, '0'),
                                        fontFamily = Dossier.fonts.jetbrainsMono,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp,
                                        letterSpacing = 3.sp,
                                        color = Color.White.copy(alpha = 0.88f),
                                    )
                                }
                            }

                            Spacer(Modifier.height(18.dp))

                            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                Text(
                                    catalog.name,
                                    fontFamily = Dossier.fonts.spaceGrotesk,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 28.sp,
                                    letterSpacing = (-0.6).sp,
                                    color = Color.White,
                                )
                                Text(
                                    statusText,
                                    fontFamily = Dossier.fonts.spaceGrotesk,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp,
                                    color = Color.White,
                                )
                                Text(
                                    catalog.hint,
                                    fontFamily = Dossier.fonts.spaceGrotesk,
                                    fontSize = 14.sp,
                                    lineHeight = 19.sp,
                                    color = Color.White.copy(alpha = 0.86f),
                                )
                            }

                            if (!catalog.keyless && keys.isNotEmpty()) {
                                Spacer(Modifier.height(12.dp))
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    keys.forEach { key ->
                                        val live = key.id == settings.activeKey
                                        Row(
                                            Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(18.dp))
                                                .background(Color(0x880B0A10))
                                                .clickable { openProviderKeySheet(catalog, key.id) }
                                                .padding(horizontal = 14.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                Text(
                                                    (if (live) "● " else "") + key.name,
                                                    fontFamily = Dossier.fonts.spaceGrotesk,
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 14.sp,
                                                    color = if (live) b.accent else Color.White,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                                Text(
                                                    listOfNotNull(
                                                        key.apiKey.takeIf { it.isNotBlank() }?.let { maskKey(it) },
                                                        key.model.ifBlank { catalog.defaultModel }.ifBlank { null },
                                                    ).joinToString(" · "),
                                                    fontFamily = Dossier.fonts.jetbrainsMono,
                                                    fontSize = 11.sp,
                                                    color = Color.White.copy(alpha = 0.78f),
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                            if (!live) {
                                                Box(
                                                    Modifier
                                                        .clip(RoundedCornerShape(999.dp))
                                                        .background(b.accent)
                                                        .clickable(enabled = key.apiKey.isNotBlank()) { settingsViewModel.activateKey(key) }
                                                        .padding(horizontal = 12.dp, vertical = 6.dp),
                                                ) {
                                                    Text(
                                                        "Use",
                                                        fontFamily = Dossier.fonts.spaceGrotesk,
                                                        fontWeight = FontWeight.Bold,
                                                        fontSize = 12.sp,
                                                        color = b.onAccent,
                                                    )
                                                }
                                            }
                                            Box(
                                                Modifier
                                                    .clip(RoundedCornerShape(999.dp))
                                                    .background(Color.White.copy(alpha = 0.14f))
                                                    .clickable { settingsViewModel.removeKey(key) }
                                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                            ) {
                                                Text(
                                                    "Remove",
                                                    fontFamily = Dossier.fonts.spaceGrotesk,
                                                    fontWeight = FontWeight.SemiBold,
                                                    fontSize = 12.sp,
                                                    color = Color.White,
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            Spacer(Modifier.height(16.dp))

                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    activeModel.ifBlank { "model" },
                                    modifier = Modifier.weight(1f, fill = false).padding(end = 8.dp),
                                    fontFamily = Dossier.fonts.jetbrainsMono,
                                    fontSize = 12.sp,
                                    color = Color.White.copy(alpha = 0.90f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    if (!isActive && (saved || catalog.keyless)) {
                                        BentoPillButton(
                                            "Activate",
                                            {
                                                val target = keys.firstOrNull { it.apiKey.isNotBlank() }
                                                if (target != null) settingsViewModel.activateKey(target)
                                                else settingsViewModel.activateProvider(catalog)
                                            },
                                            Modifier,
                                            BentoButtonVariant.ACTION,
                                            enabled = !isActive && (saved || catalog.keyless),
                                        )
                                    }
                                    if (!catalog.keyless) {
                                        Box(
                                            Modifier
                                                .defaultMinSize(minHeight = 46.dp)
                                                .clip(RoundedCornerShape(999.dp))
                                                .background(Color(0xBF0B0A10))
                                                .clickable(role = Role.Button) { openProviderKeySheet(catalog, null) }
                                                .padding(horizontal = 18.dp, vertical = 12.dp),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Text(
                                                if (keys.isEmpty()) "Add a key" else "+ Add key",
                                                fontFamily = Dossier.fonts.spaceGrotesk,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 14.sp,
                                                color = Color.White,
                                            )
                                        }
                                    }
                                    if (saved || catalog.keyless) {
                                        Box(
                                            Modifier
                                                .defaultMinSize(minHeight = 46.dp)
                                                .clip(RoundedCornerShape(999.dp))
                                                .background(Color(0xBF0B0A10))
                                                .clickable(role = Role.Button) {
                                                    val target = keys.firstOrNull { it.id == settings.activeKey } ?: keys.firstOrNull()
                                                    settingsViewModel.testProvider(
                                                        catalog,
                                                        "",
                                                        target?.model?.ifBlank { catalog.defaultModel } ?: catalog.defaultModel,
                                                        target?.baseUrl?.ifBlank { catalog.baseUrl } ?: catalog.baseUrl,
                                                        keyId = target?.id,
                                                    )
                                                }
                                                .padding(horizontal = 18.dp, vertical = 12.dp),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Text(
                                                "Test",
                                                fontFamily = Dossier.fonts.spaceGrotesk,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 14.sp,
                                                color = Color.White,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            "skills" -> {
                BentoSettingsSectionHeader(
                    eyebrow = "SETTINGS / AI",
                    title = "Custom skills",
                    subtitle = "Built-in skills and the ones you add. The same list powers the AI console.",
                    onBack = { pane = "index" },
                )

                data class SkillCardEntry(
                    val id: String,
                    val name: String,
                    val tagline: String,
                    val rune: String,
                    val prompt: String,
                    val builtin: Boolean,
                )

                val allSkills = buildList {
                    BUILTIN_SKILLS.forEach { s ->
                        add(SkillCardEntry(s.id, s.name, s.tagline, s.rune, s.systemPrompt, builtin = true))
                    }
                    customSkills.forEach { s ->
                        add(SkillCardEntry(s.id, s.name, s.tagline, s.rune, s.systemPrompt, builtin = false))
                    }
                }

                allSkills.forEachIndexed { index, skill ->
                    val voice = SKILL_CARD_VOICES[index % SKILL_CARD_VOICES.size]
                    val badgeFill = SKILL_BADGE_FILLS[index % SKILL_BADGE_FILLS.size]
                    val watermark = SKILL_WATERMARKS[index % SKILL_WATERMARKS.size]
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 200.dp)
                            .clip(RoundedCornerShape(34.dp))
                            .background(bentoSettingsBrush(voice))
                            .padding(22.dp),
                    ) {
                        BentoSettingsWatermark(
                            kind = watermark,
                            tint = Color.White,
                            alpha = 0.20f,
                            modifier = Modifier.size(144.dp).align(Alignment.BottomEnd),
                        )
                        Column(
                            Modifier.fillMaxWidth().defaultMinSize(minHeight = 156.dp),
                            verticalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.Top,
                            ) {
                                BentoSettingsFlowerBadge(
                                    kind = "star",
                                    fill = badgeFill,
                                    ink = Color(0xFF14131A),
                                    size = 50.dp,
                                )
                                Text(
                                    (index + 1).toString().padStart(2, '0'),
                                    fontFamily = Dossier.fonts.jetbrainsMono,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                    letterSpacing = 3.sp,
                                    color = Color.White.copy(alpha = 0.88f),
                                )
                            }
                            Spacer(Modifier.height(18.dp))
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                BentoSettingsStatusPill(
                                    text = if (skill.builtin) "Built-in" else "Custom",
                                    accent = !skill.builtin,
                                )
                                Text(
                                    skill.name,
                                    fontFamily = Dossier.fonts.spaceGrotesk,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 28.sp,
                                    letterSpacing = (-0.6).sp,
                                    color = Color.White,
                                )
                                Text(
                                    skill.tagline.ifBlank { "Custom AI prompt" },
                                    fontFamily = Dossier.fonts.spaceGrotesk,
                                    fontSize = 14.sp,
                                    lineHeight = 20.sp,
                                    color = Color.White.copy(alpha = 0.90f),
                                )
                                if (!skill.builtin) {
                                    Row(
                                        Modifier.padding(top = 6.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Box(
                                            Modifier
                                                .clip(RoundedCornerShape(999.dp))
                                                .background(Color(0xB80B0A10))
                                                .clickable(role = Role.Button) {
                                                    skillEditor = ActiveSkillEditorState(
                                                        id = skill.id,
                                                        name = skill.name,
                                                        tagline = skill.tagline,
                                                        rune = skill.rune,
                                                        prompt = skill.prompt,
                                                    )
                                                }
                                                .padding(horizontal = 18.dp, vertical = 10.dp),
                                        ) {
                                            Text(
                                                "Edit",
                                                fontFamily = Dossier.fonts.spaceGrotesk,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 13.sp,
                                                color = Color.White,
                                            )
                                        }
                                        Box(
                                            Modifier
                                                .clip(RoundedCornerShape(999.dp))
                                                .background(b.rose)
                                                .clickable(role = Role.Button) { settingsViewModel.deleteSkill(skill.id) }
                                                .padding(horizontal = 18.dp, vertical = 10.dp),
                                        ) {
                                            Text(
                                                "Delete",
                                                fontFamily = Dossier.fonts.spaceGrotesk,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 13.sp,
                                                color = b.onRose,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                Box(
                    Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 62.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(b.accent)
                        .clickable(role = Role.Button) {
                            skillEditor = ActiveSkillEditorState(
                                id = null,
                                name = "",
                                tagline = "",
                                rune = "𐰀",
                                prompt = "",
                            )
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        "+ New skill",
                        fontFamily = Dossier.fonts.spaceGrotesk,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        color = b.onAccent,
                    )
                }
            }

            else -> {
                BentoSettingsSectionHeader(
                    eyebrow = "SETTINGS / CONNECTION",
                    title = "Desktop mode",
                    onBack = { pane = "index" },
                )
                BentoPillButton("Open Desktop mode", { onNavigate("server") }, Modifier.fillMaxWidth(), BentoButtonVariant.ACTION, "desktop")
            }
        }
        if (busy) BentoHint("Working on the phone…")
    }

    keyEditor?.let { editorState ->
        val catalog = editorState.catalog
        val keys = settings.keysFor(catalog.id)
        val existing = editorState.keyId?.let { id -> keys.firstOrNull { it.id == id } }
        val asNew = existing == null
        val suggestedName = if (keys.isEmpty()) catalog.name else "${catalog.name} ${keys.size + 1}"

        @Composable
        fun KeySectionCard(
            voice: BentoSettingsVoice,
            labelText: String,
            hintText: String,
            inputContent: @Composable () -> Unit,
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(30.dp))
                    .background(bentoSettingsBrush(voice))
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    labelText.uppercase(),
                    fontFamily = Dossier.fonts.jetbrainsMono,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp,
                    letterSpacing = 3.sp,
                    color = Color.White,
                )
                inputContent()
                Text(
                    hintText,
                    fontFamily = Dossier.fonts.spaceGrotesk,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    color = Color.White.copy(alpha = 0.90f),
                )
            }
        }

        BentoSheet(
            title = existing?.name ?: "${catalog.name} — new key",
            eyebrow = if (existing != null) "AI PROVIDER · EDIT KEY" else "AI PROVIDER · NEW KEY",
            onDismiss = { keyEditor = null },
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(30.dp))
                    .background(bentoSettingsBrush(BentoSettingsVoice.FOREST))
                    .padding(20.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                BentoSettingsFlowerBadge(
                    kind = "key",
                    fill = Color(0xFF6FE0B4),
                    ink = Color(0xFF0F3326),
                    size = 50.dp,
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        if (existing != null) "Key saved on your phone" else "Connect your account",
                        fontFamily = Dossier.fonts.spaceGrotesk,
                        fontWeight = FontWeight.Bold,
                        fontSize = 19.sp,
                        color = Color.White,
                    )
                    Text(
                        if (existing != null) "Leave the key blank to keep it, or type clear to remove it."
                        else "Your credential stays on your phone and is sent to the selected endpoint.",
                        fontFamily = Dossier.fonts.spaceGrotesk,
                        fontSize = 14.sp,
                        lineHeight = 19.sp,
                        color = Color.White.copy(alpha = 0.92f),
                    )
                }
            }

            KeySectionCard(
                voice = BentoSettingsVoice.SLATE,
                labelText = "Name",
                hintText = "This is how the key is listed. Two OpenAI keys need two names.",
            ) {
                BentoSettingsDarkPillInput(
                    value = draftKeyName,
                    onValueChange = { draftKeyName = it },
                    placeholder = "e.g. $suggestedName",
                )
            }

            KeySectionCard(
                voice = BentoSettingsVoice.INDIGO,
                labelText = "API key",
                hintText = if (existing != null) "Stored key ${maskKey(existing.apiKey)} — leave blank to keep."
                else "Your key is never shown again.",
            ) {
                BentoSettingsDarkPillInput(
                    value = draftApiKey,
                    onValueChange = { draftApiKey = it },
                    placeholder = "Paste API key or type clear to remove",
                    password = true,
                    mono = true,
                )
            }

            KeySectionCard(
                voice = BentoSettingsVoice.OCEAN,
                labelText = "Model",
                hintText = "Enter the exact model ID supported by this provider.",
            ) {
                BentoSettingsDarkPillInput(
                    value = draftModel,
                    onValueChange = { draftModel = it },
                    placeholder = catalog.defaultModel.ifBlank { "model-id" },
                    mono = true,
                )
            }

            if (catalog.freeModel.isNotBlank()) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 58.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(b.surface2)
                        .border(1.dp, b.hairline, RoundedCornerShape(999.dp))
                        .clickable(role = Role.Button) {
                            draftModel = catalog.freeModel
                            draftBaseUrl = catalog.baseUrl
                        }
                        .padding(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BentoGlyph("sparkles", size = 16.dp, tint = b.ink, decorated = false)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        catalog.freeLabel.ifBlank { "Choose free-tier model" },
                        fontFamily = Dossier.fonts.spaceGrotesk,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        color = b.ink,
                    )
                }
            }

            if (catalog.freeNote.isNotBlank()) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(24.dp))
                        .background(b.surface2)
                        .padding(horizontal = 20.dp, vertical = 16.dp),
                ) {
                    Text(
                        catalog.freeNote,
                        fontFamily = Dossier.fonts.spaceGrotesk,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                        color = b.inkSoft,
                    )
                }
            }

            val baseUrlValue = draftBaseUrl
            KeySectionCard(
                voice = BentoSettingsVoice.EMBER,
                labelText = "Endpoint",
                hintText = if (catalog.requiresBaseUrl) "Required for custom endpoints." else "Use an HTTPS endpoint you trust.",
            ) {
                BentoInput(baseUrlValue, { draftBaseUrl = it }, "", placeholder = "https://…/v1", darkPill = true)
            }

            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Checkbox) { draftMakeActive = !draftMakeActive }
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    Modifier
                        .size(28.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (draftMakeActive) b.accent else b.surface2)
                        .border(2.dp, if (draftMakeActive) b.accent else b.hairline, RoundedCornerShape(8.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    if (draftMakeActive) {
                        BentoGlyph("check", size = 16.dp, tint = b.onAccent, decorated = false)
                    }
                }
                Text(
                    "Use this key in chat",
                    fontFamily = Dossier.fonts.spaceGrotesk,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp,
                    color = b.ink,
                )
            }

            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 58.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(b.surface2)
                        .border(1.dp, b.hairline, RoundedCornerShape(999.dp))
                        .clickable(role = Role.Button) {
                            settingsViewModel.testProvider(
                                catalog,
                                draftApiKey,
                                draftModel.ifBlank { catalog.defaultModel },
                                draftBaseUrl.ifBlank { catalog.baseUrl },
                                keyId = existing?.id,
                            )
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        "Test",
                        fontFamily = Dossier.fonts.spaceGrotesk,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        color = b.ink,
                    )
                }
                Box(
                    Modifier
                        .weight(2f)
                        .defaultMinSize(minHeight = 58.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(b.accent)
                        .clickable(role = Role.Button) {
                            settingsViewModel.saveProvider(
                                catalog = catalog,
                                apiKey = draftApiKey,
                                model = draftModel.ifBlank { existing?.model ?: catalog.defaultModel },
                                baseUrl = draftBaseUrl.ifBlank { existing?.baseUrl ?: catalog.baseUrl },
                                makeActive = draftMakeActive,
                                keyId = existing?.id,
                                newKey = asNew,
                                name = draftKeyName.trim().ifBlank { existing?.name ?: suggestedName },
                            )
                            keyEditor = null
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        "Save key",
                        fontFamily = Dossier.fonts.spaceGrotesk,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        color = b.onAccent,
                    )
                }
            }
        }
    }

    skillEditor?.let { editor ->
        BentoSheet(
            title = if (editor.id != null) editor.name.ifBlank { "Edit skill" } else "Custom skill",
            eyebrow = if (editor.id != null) "EDIT SKILL" else "NEW SKILL",
            onDismiss = { skillEditor = null },
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(28.dp))
                    .background(bentoSettingsBrush(BentoSettingsVoice.FOREST))
                    .padding(18.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                BentoSettingsFlowerBadge(
                    kind = "sparkles",
                    fill = Color(0xFF6FE0B4),
                    ink = Color(0xFF0F3326),
                    size = 50.dp,
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        "Skill studio",
                        fontFamily = Dossier.fonts.spaceGrotesk,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        color = Color.White,
                    )
                    Text(
                        "Define its identity, then its instructions. Saved on this phone.",
                        fontFamily = Dossier.fonts.spaceGrotesk,
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        color = Color.White.copy(alpha = 0.90f),
                    )
                }
            }
            BentoInput(editor.name, { skillEditor = editor.copy(name = it) }, "Skill name")
            BentoInput(editor.tagline, { skillEditor = editor.copy(tagline = it) }, "Tagline")
            BentoInput(editor.rune, { skillEditor = editor.copy(rune = it) }, "Rune")
            BentoTextArea(editor.prompt, { skillEditor = editor.copy(prompt = it) }, "System prompt", placeholder = "What should this skill do?")
            BentoPillButton(
                if (editor.id != null) "Save skill" else "Create skill",
                {
                    settingsViewModel.createSkill(editor.name, editor.tagline, editor.rune, editor.prompt, id = editor.id)
                    skillEditor = null
                },
                Modifier.fillMaxWidth(),
                BentoButtonVariant.ACTION,
                "check",
            )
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
        BentoTitleRow("Desktop mode", fontSize = 34.sp)
        BentoHint("On the same Wi-Fi, open the IP address or your chosen .local name.")
        status.error?.let { BentoTileCard(wide = true, tone = BentoTone.ROSE) { BentoHint(it) } }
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
            val addressRows = buildList {
                status.ipUrl?.let { add("Same Wi-Fi · Direct IP" to it) }
                status.hostnameUrl?.let { add("Same Wi-Fi · Local name" to it) }
                status.loopbackUrl?.let { add("This phone only · Browser" to it) }
            }
            if (addressRows.isEmpty()) {
                BentoLabel("Local address")
                BentoValue(if (status.running) "No local IPv4 address" else "Not serving", fontSize = 20.sp)
            } else {
                val cardInk = bentoToneInk(BentoTone.VIOLET)
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    addressRows.forEachIndexed { index, (purpose, url) ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(18.dp))
                                .background(cardInk.copy(alpha = if (index == 0) 0.14f else 0.09f))
                                .clickable(role = Role.Button) {
                                    clipboard?.setPrimaryClip(ClipData.newPlainText("Yildirim Desktop Mode", url))
                                    Toast.makeText(context, "Address copied", Toast.LENGTH_SHORT).show()
                                }
                                .padding(horizontal = 14.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                BentoLabel(purpose)
                                Text(
                                    url,
                                    fontFamily = Dossier.fonts.jetbrainsMono,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = if (index == 0) 15.sp else 13.sp,
                                    color = cardInk,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            BentoGlyph("copy", size = 16.dp, tint = cardInk, plain = true)
                        }
                    }
                }
            }
            status.ipUrl?.let { address ->
                BentoPillButton("Copy address", {
                    clipboard?.setPrimaryClip(ClipData.newPlainText("Yildirim Desktop Mode", address))
                    Toast.makeText(context, "Address copied", Toast.LENGTH_SHORT).show()
                }, Modifier.fillMaxWidth(), BentoButtonVariant.GHOST, "copy")
            }
        }
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            BentoTileCard(Modifier.weight(1f).fillMaxHeight(), tone = BentoTone.LIME, art = "c") {
                BentoLabel("Paired devices")
                BentoValue(devices.size.toString(), fontSize = 36.sp)
                BentoHint("max 24")
            }
            BentoTileCard(Modifier.weight(1f).fillMaxHeight(), tone = BentoTone.NAVY, art = "b") {
                BentoLabel("State")
                BentoValue(status.state.name, fontSize = 20.sp)
            }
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

private val CAPABILITY_TONES = listOf(
    BentoTone.VIOLET,
    BentoTone.TEAL,
    BentoTone.NAVY,
    BentoTone.PLUM,
    BentoTone.RUST,
    BentoTone.SLATE,
    BentoTone.OLIVE,
    BentoTone.ROSE,
)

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
        BentoTileCard(wide = true, tone = BentoTone.LIME, art = "abc", pad = BentoPad.LARGE) {
            BentoLabel("Live endpoint registry")
            BentoValue(operations.toString(), fontSize = 42.sp)
            BentoHint("${features.size} feature groups · served by GET /api/features")
        }
        features.forEachIndexed { index, feature ->
            val ops = feature.capabilities.flatMap { it.operations }
            val cardTone = CAPABILITY_TONES[index % CAPABILITY_TONES.size]
            val cardInk = bentoToneInk(cardTone)
            BentoTileCard(wide = true, tone = cardTone, art = "cap-${feature.id}", pad = BentoPad.LARGE) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    // The group's letter mark is the largest mark on the page,
                    // the same 54 dp the browser draws in `.b-capability__head`.
                    BentoFlowerMark(
                        size = 54.dp,
                        color = b.accent,
                        glyph = feature.rune.ifBlank { feature.id.take(1).uppercase() },
                        glyphColor = b.onAccent,
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        BentoValue(feature.title, fontSize = 20.sp)
                        Text(
                            feature.summary,
                            fontFamily = Dossier.fonts.inter,
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                            color = cardInk.copy(alpha = 0.90f),
                        )
                    }
                    BentoTag("${ops.size}", tone = BentoTone.LIME)
                }
                Column(Modifier.fillMaxWidth()) {
                    ops.forEach { op ->
                        Box(Modifier.fillMaxWidth().height(1.dp).background(cardInk.copy(alpha = 0.16f)))
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Box(
                                Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .border(1.dp, cardInk.copy(alpha = 0.34f), RoundedCornerShape(999.dp))
                                    .padding(horizontal = 9.dp, vertical = 3.dp),
                            ) {
                                Text(
                                    op.method.uppercase(),
                                    fontFamily = Dossier.fonts.jetbrainsMono,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 10.sp,
                                    letterSpacing = 0.8.sp,
                                    color = cardInk,
                                )
                            }
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    op.path,
                                    fontFamily = Dossier.fonts.jetbrainsMono,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 11.sp,
                                    color = cardInk,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    op.title,
                                    fontFamily = Dossier.fonts.inter,
                                    fontSize = 12.sp,
                                    color = cardInk.copy(alpha = 0.88f),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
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
