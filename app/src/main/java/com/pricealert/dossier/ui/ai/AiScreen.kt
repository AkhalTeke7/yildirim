package com.pricealert.dossier.ui.ai
import com.pricealert.dossier.ui.theme.corner

import com.pricealert.dossier.ui.components.BentoIcon

import android.app.Application
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import com.pricealert.dossier.ui.i18n.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.pricealert.dossier.PriceAlertApp
import com.pricealert.dossier.alert.AlertFactory
import com.pricealert.dossier.data.AppSettings
import com.pricealert.dossier.data.ProviderConfig
import com.pricealert.dossier.data.TRACKED_PAIRS
import com.pricealert.dossier.data.ai.AiTurnEvent
import com.pricealert.dossier.data.ai.AlertProposal
import com.pricealert.dossier.data.ai.ChatStreamEvent
import com.pricealert.dossier.data.ai.LocalTools
import com.pricealert.dossier.data.ai.Skill
import com.pricealert.dossier.data.ai.mergeSkills
import com.pricealert.dossier.data.ai.providerById
import com.pricealert.dossier.data.db.AiMessageEntity
import com.pricealert.dossier.data.db.SkillEntity
import com.pricealert.dossier.data.normalizeNumber
import com.pricealert.dossier.ui.components.ButtonVariant
import com.pricealert.dossier.ui.components.DossierButton
import com.pricealert.dossier.ui.components.DossierCard
import com.pricealert.dossier.ui.components.AmbientBackground
import com.pricealert.dossier.ui.components.FadeUp
import com.pricealert.dossier.ui.components.MonoLabel
import com.pricealert.dossier.ui.theme.Dossier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

data class StreamUi(
    val text: String = "",
    val sending: Boolean = false,
    val error: String? = null,
    val tool: String? = null,
    /** Names of the local tools this turn already executed, in order. Empty for
     *  turns that answer without tools (a plain "hello"). */
    val tools: List<String> = emptyList(),
    /** Monotonic turn id; lets a fresh user turn reset the AI-motion deck. */
    val turnId: Long = 0L,
)

class AiViewModel(app: Application) : AndroidViewModel(app) {
    private val container = app as PriceAlertApp

    val settings: StateFlow<AppSettings> =
        container.settings.settings.stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())

    val skills: StateFlow<List<Skill>> =
        container.db.skillDao().observeAll()
            .map { customs -> mergeSkills(customs) }
            .stateIn(viewModelScope, SharingStarted.Eagerly, mergeSkills(emptyList()))

    private val _skillId = MutableStateFlow("")
    val skillId: StateFlow<String> = _skillId.asStateFlow()

    private val _stream = MutableStateFlow(StreamUi())
    val stream: StateFlow<StreamUi> = _stream.asStateFlow()
    /** Session-monotonic turn counter (never resets, even for a fresh chat). */
    private var turnCounter = 0L

    private val _proposals = MutableStateFlow<List<AlertProposal>>(emptyList())
    val proposals: StateFlow<List<AlertProposal>> = _proposals.asStateFlow()

    private val _notice = MutableStateFlow<String?>(null)
    val notice: StateFlow<String?> = _notice.asStateFlow()

    fun clearNotice() { _notice.value = null }

    fun discardProposal(id: String) {
        _proposals.value = _proposals.value.filterNot { it.id == id }
    }

    fun saveProposal(id: String) = viewModelScope.launch {
        val proposal = _proposals.value.firstOrNull { it.id == id } ?: return@launch
        val result = AlertFactory.create(
            app = container,
            pair = proposal.pair,
            targetRaw = proposal.level,
            note = proposal.note,
            channel = proposal.channel,
        )
        result.onSuccess {
            _proposals.value = _proposals.value.filterNot { it.id == id }
            _notice.value = "Alert saved for ${proposal.pair} @ ${proposal.level} — engine armed"
        }.onFailure {
            _notice.value = it.message ?: "Could not save the proposed alert"
        }
    }

    init {
        viewModelScope.launch {
            skills.collect { list ->
                if (_skillId.value.isBlank() || list.none { it.id == _skillId.value }) {
                    list.firstOrNull()?.let { _skillId.value = it.id }
                }
            }
        }
    }

    private val perSkillMessages = MutableStateFlow<List<AiMessageEntity>>(emptyList())
    val thread: StateFlow<List<AiMessageEntity>> = perSkillMessages.asStateFlow()

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    fun bindThread() {
        viewModelScope.launch {
            _skillId.flatMapLatest { id ->
                if (id.isBlank()) {
                    flowOf(emptyList())
                } else {
                    container.db.aiMessageDao().observeThread(id)
                }
            }.collect { perSkillMessages.value = it }
        }
    }

    fun selectSkill(id: String) {
        _skillId.value = id
        _stream.value = StreamUi(turnId = turnCounter)
    }

    fun newChat() = viewModelScope.launch {
        val id = _skillId.value
        if (id.isNotBlank()) container.db.aiMessageDao().clearThread(id)
        _stream.value = StreamUi(turnId = turnCounter)
    }

    fun createSkill(name: String, tagline: String, rune: String, prompt: String) = viewModelScope.launch {
        container.db.skillDao().upsert(
            SkillEntity(
                id = "custom-${UUID.randomUUID().toString().take(8)}",
                name = name, tagline = tagline,
                rune = rune.ifBlank { "𐰀" }, systemPrompt = prompt,
            )
        )
    }

    fun deleteSkill(id: String) = viewModelScope.launch {
        container.db.skillDao().delete(id)
        container.db.aiMessageDao().clearThread(id)
    }

    /**
     * One chat turn. The turn itself — provider selection, the three-round tool
     * loop and the `draft_alert` rule that a model may only *propose* an alert —
     * lives in [com.pricealert.dossier.data.ai.AiChatRunner], which the Remote
     * Access web console calls as well. Both interfaces therefore share one
     * conversation implementation and one `ai_messages` table: a chat started in
     * a browser is visible in this thread, and the other way round.
     */
    fun send(prompt: String) = sendWith(prompt, emptyList())

    /** Compose Bento stages attachments for the same turn pipeline as the classic screen. */
    fun sendWith(prompt: String, attachments: List<com.pricealert.dossier.data.ai.AiAttachment>) = viewModelScope.launch {
        val text = prompt.trim()
        val skillId = _skillId.value
        if ((text.isBlank() && attachments.isEmpty()) || skillId.isBlank() || _stream.value.sending) return@launch
        val skill = skills.value.firstOrNull { it.id == skillId } ?: return@launch

        turnCounter += 1
        val turnId = turnCounter
        _stream.value = StreamUi(sending = true, turnId = turnId)
        val builder = StringBuilder()
        val result = container.aiChat.run(skill, text, attachments) { event ->
            when (event) {
                // The next model round starts: clear the streamed text but keep the
                // turn's tool history so the UI can distinguish "still thinking the
                // first token" from "processing tool results".
                AiTurnEvent.Round -> {
                    builder.setLength(0)
                    _stream.value = _stream.value.copy(sending = true, text = "", tool = null)
                }
                is AiTurnEvent.Delta -> {
                    builder.append(event.text)
                    _stream.value = _stream.value.copy(sending = true, text = builder.toString(), tool = null)
                }
                is AiTurnEvent.Tool ->
                    _stream.value = _stream.value.copy(
                        sending = true,
                        tool = event.name,
                        tools = _stream.value.tools + event.name,
                    )
                is AiTurnEvent.Proposal -> _proposals.value = _proposals.value + event.proposal
            }
        }
        _stream.value = if (result.error != null) StreamUi(error = result.error, turnId = turnId) else StreamUi(turnId = turnId)
    }
}

/** Small helper kept outside the class to avoid experimental opt-in noise at call sites. */
@Composable
fun AiScreen(
    onOpenSettings: () -> Unit,
    viewModel: AiViewModel = androidx.lifecycle.viewmodel.compose.viewModel(),
) {
    val palette = Dossier.colors
    val settings by viewModel.settings.collectAsState()
    val skills by viewModel.skills.collectAsState()
    val skillId by viewModel.skillId.collectAsState()
    val messages by viewModel.thread.collectAsState()
    val stream by viewModel.stream.collectAsState()
    val proposals by viewModel.proposals.collectAsState()
    val notice by viewModel.notice.collectAsState()
    val wide = LocalConfiguration.current.screenWidthDp >= 720
    val listState = rememberLazyListState()
    var draft by remember { mutableStateOf("") }

    LaunchedEffect(Unit) { viewModel.bindThread() }

    LaunchedEffect(notice) {
        if (notice != null) {
            kotlinx.coroutines.delay(4_000)
            viewModel.clearNotice()
        }
    }

    LaunchedEffect(messages.size, stream.text, stream.sending, proposals.size) {
        val total = messages.size + proposals.size + if (stream.sending) 1 else 0
        if (total > 0) listState.animateScrollToItem((total - 1).coerceAtLeast(0))
    }

    val activeCatalog = providerById(settings.activeProvider.ifBlank { "demo" })
    // A provider may hold several named keys; the header names the live one, so
    // the reply's credit is never ambiguous.
    val activeKeyName = settings.activeKeyOrNull?.name
        ?.takeIf { settings.keysFor(settings.activeProviderId).size > 1 }
    val modelLabel = listOfNotNull(activeKeyName, activeCatalog?.name ?: "Offline app guide")
        .joinToString(" · ")

    Box(Modifier.fillMaxSize().background(palette.bg).drawBehind {
        val step = 34.dp.toPx()
        var x = 0f
        while (x < size.width) { drawLine(palette.line.copy(alpha = 0.35f), Offset(x, 0f), Offset(x, size.height)); x += step }
        var y = 0f
        while (y < size.height) { drawLine(palette.line.copy(alpha = 0.35f), Offset(0f, y), Offset(size.width, y)); y += step }
        drawRect(Brush.radialGradient(listOf(palette.accent.copy(alpha = 0.08f), Color.Transparent), center = Offset(size.width, 0f), radius = size.width))
    }) {
        Row(Modifier.fillMaxSize()) {

            Column(Modifier.weight(1f).fillMaxHeight()) {
                SkillChips(skills, skillId, viewModel::selectSkill, viewModel::newChat)
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    val activeSkill = skills.firstOrNull { it.id == skillId }
                    if (messages.isEmpty() && !stream.sending) {
                        Hero(skill = activeSkill, onSuggest = { draft = it })
                    }
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        items(messages, key = { it.id }) { msg ->
                            FadeUp { MessageBubble(msg) }
                        }
                        items(proposals, key = { it.id }) { proposal ->
                            FadeUp {
                                ProposalCard(
                                    proposal = proposal,
                                    onSave = { viewModel.saveProposal(proposal.id) },
                                    onDiscard = { viewModel.discardProposal(proposal.id) },
                                )
                            }
                        }
                        if (stream.sending) {
                            item { StreamingBubble(stream) }
                        }
                        notice?.let { msg ->
                            item {
                                Box(
                                    Modifier
                                        .clip(Dossier.corner(6.dp))
                                        .background(palette.up.copy(alpha = 0.12f))
                                        .border(1.dp, palette.up.copy(alpha = 0.5f), Dossier.corner(6.dp))
                                        .padding(12.dp)
                                        .fillMaxWidth(),
                                ) {
                                    Text(
                                        msg,
                                        fontFamily = Dossier.fonts.jetbrainsMono,
                                        fontSize = 11.sp,
                                        color = palette.bone,
                                    )
                                }
                            }
                        }
                        stream.error?.let { err ->
                            item {
                                Box(
                                    Modifier
                                        .clip(Dossier.corner(6.dp))
                                        .background(palette.red.copy(alpha = 0.12f))
                                        .border(1.dp, palette.red.copy(alpha = 0.5f), Dossier.corner(6.dp))
                                        .padding(12.dp)
                                        .fillMaxWidth(),
                                ) {
                                    Text(
                                        err,
                                        fontFamily = Dossier.fonts.jetbrainsMono,
                                        fontSize = 11.sp,
                                        color = palette.bone,
                                    )
                                }
                            }
                        }
                        item { Spacer(Modifier.height(4.dp)) }
                    }
                }

                QuickPrompts(
                    enabled = !stream.sending,
                    onPick = { prompt -> viewModel.send(prompt) },
                )
                Spacer(Modifier.height(6.dp))
                Composer(
                    value = draft,
                    onValueChange = { draft = it },
                    onSend = {
                        viewModel.send(draft)
                        draft = ""
                    },
                    modelLabel = modelLabel,
                    onOpenSettings = onOpenSettings,
                    sending = stream.sending,
                )
            }
        }
    }
}

@Composable
private fun SkillRail(
    skills: List<Skill>,
    selected: String,
    onSelect: (String) -> Unit,
    onNewChat: () -> Unit,
) {
    val palette = Dossier.colors
    Column(
        Modifier
            .width(118.dp)
            .fillMaxHeight()
            .background(palette.panel.copy(alpha = 0.85f))
            .padding(12.dp),
    ) {
        MonoLabel("𐰇 · Skills", palette.muted)
        Spacer(Modifier.height(4.dp))
        MonoLabel(String.format(Locale.US, "%02d", skills.size), palette.dim)
        Spacer(Modifier.height(10.dp))
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.weight(1f)) {
            items(skills, key = { it.id }) { skill ->
                SkillItem(skill, skill.id == selected) { onSelect(skill.id) }
            }
        }
        Spacer(Modifier.height(8.dp))
        RailAction(Icons.Filled.Add, "New chat", onNewChat)
    }
}

@Composable
private fun SkillChips(
    skills: List<Skill>,
    selected: String,
    onSelect: (String) -> Unit,
    onNewChat: () -> Unit,
) {
    val palette = Dossier.colors
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.weight(1f)) {
            items(skills, key = { it.id }) { skill ->
                val active = skill.id == selected
                Box(
                    Modifier
                        .clip(Dossier.corner(999.dp))
                        .background(if (active) palette.filled else palette.panel)
                        .border(
                            1.dp,
                            if (active) palette.filled else palette.lineStrong,
                            Dossier.corner(999.dp),
                        )
                        .clickable { onSelect(skill.id) }
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(skill.rune, fontFamily = Dossier.fonts.orkhon, fontSize = 11.sp,
                            color = if (active) palette.onFilled else palette.red)
                        Spacer(Modifier.size(6.dp))
                        Text(
                            skill.name,
                            fontFamily = Dossier.fonts.jetbrainsMono,
                            fontSize = 10.sp,
                            color = if (active) palette.onFilled else palette.muted,
                        )
                    }
                }
            }
        }
        Box(
            Modifier
                .clip(Dossier.corner(999.dp))
                .border(1.dp, palette.lineStrong, Dossier.corner(999.dp))
                .clickable(onClick = onNewChat)
                .padding(9.dp),
        ) { BentoIcon(Icons.Filled.Edit, "New chat", tint = palette.muted, modifier = Modifier.size(15.dp)) }
    }
}

@Composable
private fun SkillItem(skill: Skill, active: Boolean, onClick: () -> Unit) {
    val palette = Dossier.colors
    Column(
        Modifier
            .fillMaxWidth()
            .clip(Dossier.corner(8.dp))
            .background(if (active) palette.panel2 else Color.Transparent)
            .border(
                1.dp,
                if (active) palette.lineStrong else Color.Transparent,
                Dossier.corner(8.dp),
            )
            .clickable(onClick = onClick)
            .padding(10.dp),
    ) {
        Text(skill.rune, fontFamily = Dossier.fonts.orkhon, color = palette.red, fontSize = 15.sp)
        Spacer(Modifier.height(5.dp))
        Text(
            skill.name,
            fontFamily = Dossier.fonts.inter,
            fontWeight = FontWeight.Medium,
            fontSize = 12.sp,
            color = palette.bone,
        )
        Text(
            skill.tagline,
            fontFamily = Dossier.fonts.inter,
            fontSize = 10.sp,
            color = palette.dim,
            maxLines = 2,
        )
    }
}

@Composable
private fun RailAction(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    val palette = Dossier.colors
    Row(
        Modifier
            .fillMaxWidth()
            .clip(Dossier.corner(8.dp))
            .border(1.dp, palette.lineStrong, Dossier.corner(8.dp))
            .clickable(onClick = onClick)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        BentoIcon(icon, null, tint = palette.muted, modifier = Modifier.size(14.dp))
        Spacer(Modifier.size(7.dp))
        Text(label, fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 10.sp, color = palette.muted)
    }
}

@Composable
private fun Hero(skill: Skill?, onSuggest: (String) -> Unit) {
    val palette = Dossier.colors
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 22.dp, vertical = 32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.Start,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(20.dp).height(2.dp).background(palette.accent))
            Spacer(Modifier.width(10.dp))
            Text("${skill?.name ?: "Dossier"} · ${skill?.tagline ?: "AI console"}".uppercase(),
                fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 9.sp, letterSpacing = 1.sp,
                color = palette.muted)
        }
        Spacer(Modifier.height(20.dp))
        Text("Ask", fontFamily = Dossier.fonts.fraunces, fontWeight = FontWeight.Bold, fontSize = 46.sp, color = palette.bone)
        Text(skill?.name ?: "the console", fontFamily = Dossier.fonts.fraunces, fontWeight = FontWeight.Bold,
            fontStyle = FontStyle.Italic, fontSize = 44.sp, lineHeight = 48.sp, color = palette.accent)
        Text("anything.", fontFamily = Dossier.fonts.fraunces, fontWeight = FontWeight.Bold, fontSize = 46.sp, color = palette.bone)
        Spacer(Modifier.height(16.dp))
        Text(skill?.tagline ?: "Pick a skill and ask the console. Your keys stay on this device.",
            fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 12.sp, lineHeight = 21.sp, color = palette.muted)
        Spacer(Modifier.height(26.dp))
        MonoLabel("TRY ASKING", palette.muted)
        Spacer(Modifier.height(10.dp))
        suggestionsFor(skill?.id).take(2).forEach { suggestion ->
            SuggestionCard(suggestion, onSuggest)
            Spacer(Modifier.height(8.dp))
        }
    }
}

private data class Suggestion(val num: String, val title: String, val hint: String)

private fun suggestionsFor(skillId: String?): List<Suggestion> = when (skillId) {
    "app-guide" -> listOf(
        Suggestion("01", "How do I set the FVG timeframe?", "Offline app help"),
        Suggestion("02", "How do I enable candle confirmations?", "No API key needed for the offline guide"),
    )
    "global-macro" -> listOf(
        Suggestion("01", "How could today's news move Gold / USD?", ""),
        Suggestion("02", "Summarize this week's biggest macro risks", ""),
    )
    "daily-brief" -> listOf(
        Suggestion("01", "Summarize today's economic calendar", ""),
        Suggestion("02", "Which events matter most for my pairs?", ""),
    )
    "alert-architect" -> listOf(
        Suggestion("01 //", "Set a gold target alert", "pick a target and channel"),
        Suggestion("02 //", "Where should BTC stops sit?", "risk framing"),
    )
    "journal-coach" -> listOf(
        Suggestion("01 //", "Review my last 10 trades", "process over P/L"),
        Suggestion("02 //", "Find my repeating mistake", "pattern coaching"),
    )
    else -> listOf(
        Suggestion("01 //", "Where is gold leaning now?", "live price read"),
        Suggestion("02 //", "This week's high-impact events", "calendar scan"),
        Suggestion("03 //", "Check my pending alerts", "alert inventory"),
    )
}

@Composable
private fun HeroWord(word: String, emphasized: Boolean, delayMs: Int) {
    val palette = Dossier.colors
    var visible by remember { androidx.compose.runtime.mutableStateOf(false) }
    LaunchedEffect(Unit) { visible = true }
    val progress by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = tween(850, delayMillis = delayMs, easing = FastOutSlowInEasing),
        label = "word",
    )
    Text(
        word,
        fontFamily = Dossier.fonts.fraunces,
        fontStyle = if (emphasized) FontStyle.Italic else FontStyle.Normal,
        fontWeight = if (emphasized) FontWeight.Medium else FontWeight.Normal,
        fontSize = 30.sp,
        color = if (emphasized) palette.red else palette.bone,
        modifier = Modifier.graphicsLayer {
            alpha = progress
            translationY = (1f - progress) * 22f
        },
    )
}

@Composable
private fun SuggestionCard(s: Suggestion, onClick: (String) -> Unit) {
    val palette = Dossier.colors
    Row(
        Modifier
            .fillMaxWidth()
            .clip(Dossier.corner(16.dp))
            .background(palette.panel)
            .border(1.dp, palette.line, Dossier.corner(16.dp))
            .clickable { onClick(s.title) }
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(s.title, fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 12.sp, color = palette.bone)
        }
        Spacer(Modifier.width(12.dp))
        Text("↗", color = palette.muted, fontSize = 18.sp)
    }
}

@Composable
private fun MessageBubble(msg: AiMessageEntity) {
    val palette = Dossier.colors
    if (msg.role == "tool") {
        // Internal tool traffic — a compact mono chip, not a chat bubble.
        val label = msg.content.substringBefore(":").take(28)
        Box(
            Modifier
                .clip(Dossier.corner(999.dp))
                .background(palette.panel2)
                .border(1.dp, palette.line, Dossier.corner(999.dp))
                .padding(horizontal = 10.dp, vertical = 5.dp),
        ) {
            Text(
                "▸ tool · $label",
                fontFamily = Dossier.fonts.jetbrainsMono,
                fontSize = 9.5.sp,
                color = palette.dim,
            )
        }
        return
    }
    val isUser = msg.role == "user"
    Column(
        Modifier.fillMaxWidth(),
        horizontalAlignment = if (isUser) Alignment.End else Alignment.Start,
    ) {
        Row {
            MonoLabel(if (isUser) "You" else "Console", if (isUser) palette.muted else palette.red)
            Spacer(Modifier.weight(1f))
            MonoLabel(msg.time, palette.dim)
        }
        Spacer(Modifier.height(5.dp))
        Box(
            Modifier
                .fillMaxWidth(if (isUser) 0.88f else 1f)
                .clip(Dossier.corner(8.dp))
                .background(if (isUser) palette.bone else palette.panel)
                .border(
                    1.dp,
                    if (isUser) palette.bone else palette.line,
                    Dossier.corner(8.dp),
                )
                .padding(14.dp),
        ) {
            if (isUser) {
                Text(
                    msg.content,
                    fontFamily = Dossier.fonts.inter,
                    fontSize = 13.5.sp,
                    lineHeight = 20.sp,
                    color = palette.bg,
                )
            } else {
                MarkdownContent(msg.content)
            }
        }
    }
}

@Composable
private fun ProposalCard(
    proposal: AlertProposal,
    onSave: () -> Unit,
    onDiscard: () -> Unit,
) {
    val palette = Dossier.colors
    DossierCard(Modifier.fillMaxWidth()) {
        MonoLabel("AI draft · confirm to arm", palette.red)
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                proposal.pair,
                fontFamily = Dossier.fonts.spaceGrotesk,
                fontWeight = FontWeight.SemiBold,
                fontSize = 16.sp,
                color = palette.bone,
                modifier = Modifier.weight(1f),
            )
            Text(
                proposal.level,
                fontFamily = Dossier.fonts.jetbrainsMono,
                fontWeight = FontWeight.Medium,
                fontSize = 17.sp,
                color = palette.bone,
            )
        }
        Spacer(Modifier.height(6.dp))
        Row {
            MonoLabel(proposal.direction, palette.dim)
            Spacer(Modifier.weight(1f))
            MonoLabel(proposal.channel, palette.dim)
        }
        if (proposal.note.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(
                proposal.note,
                fontFamily = Dossier.fonts.inter,
                fontSize = 12.5.sp,
                color = palette.muted,
            )
        }
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DossierButton(
                text = "Save alert",
                onClick = onSave,
                modifier = Modifier.weight(1f),
            )
            DossierButton(
                text = "Discard",
                onClick = onDiscard,
                variant = ButtonVariant.GHOST,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun StreamingBubble(stream: StreamUi) {
    val palette = Dossier.colors
    val transition = rememberInfiniteTransition(label = "caret")
    val caretAlpha by transition.animateFloat(
        1f, 0.15f,
        infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "blink",
    )
    val scan by transition.animateFloat(
        -40f, 320f,
        infiniteRepeatable(tween(1_600), RepeatMode.Restart),
        label = "scan",
    )
    Column(Modifier.fillMaxWidth()) {
        MonoLabel("Console", palette.red)
        Spacer(Modifier.height(5.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .clip(Dossier.corner(8.dp))
                .background(palette.panel)
                .border(1.dp, palette.lineStrong, Dossier.corner(8.dp))
                .drawWithContent {
                    drawContent()
                    drawRect(
                        color = palette.red.copy(alpha = 0.10f),
                        topLeft = androidx.compose.ui.geometry.Offset(0f, scan),
                        size = androidx.compose.ui.geometry.Size(size.width, 34f),
                        blendMode = BlendMode.Plus,
                    )
                }
                .padding(14.dp),
        ) {
            if (stream.text.isBlank()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    // A live-state dot, not an action icon: retain its semantic colour.
                    Box(Modifier.size(8.dp).background(palette.red, CircleShape))
                    Spacer(Modifier.size(8.dp))
                    Text(
                        stream.tool?.let { "running $it…" } ?: "thinking…",
                        fontFamily = Dossier.fonts.jetbrainsMono,
                        fontSize = 11.sp,
                        color = palette.muted,
                    )
                }
            } else {
                Text(
                    buildAnnotatedString {
                        pushStyle(SpanStyle(color = palette.bone))
                        append(stream.text)
                        pushStyle(SpanStyle(color = palette.red.copy(alpha = caretAlpha)))
                        append(" ▍")
                        pop()
                    },
                    fontFamily = Dossier.fonts.inter,
                    fontSize = 13.5.sp,
                    lineHeight = 20.sp,
                )
            }
        }
    }
}

@Composable
private fun Composer(
    value: String,
    onValueChange: (String) -> Unit,
    onSend: () -> Unit,
    modelLabel: String,
    onOpenSettings: () -> Unit,
    sending: Boolean,
) {
    val palette = Dossier.colors
    Column(
        Modifier
            .fillMaxWidth()
            .background(palette.panel.copy(alpha = 0.92f))
            .padding(horizontal = 14.dp, vertical = 6.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .clip(Dossier.corner(999.dp))
                    .background(palette.panel2)
                    .border(1.dp, palette.line, Dossier.corner(999.dp))
                    .padding(horizontal = 10.dp, vertical = 5.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("𐰴", fontFamily = Dossier.fonts.orkhon, fontSize = 11.sp, color = palette.red)
                    Spacer(Modifier.size(6.dp))
                    Text(
                        "Dossier skill",
                        fontFamily = Dossier.fonts.jetbrainsMono,
                        fontSize = 9.5.sp,
                        color = palette.muted,
                    )
                }
            }
            Box(
                Modifier
                    .clip(Dossier.corner(999.dp))
                    .background(palette.panel2)
                    .border(1.dp, palette.lineStrong, Dossier.corner(999.dp))
                    .clickable(onClick = onOpenSettings)
                    .padding(horizontal = 10.dp, vertical = 5.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BentoIcon(Icons.Filled.Memory, null, tint = palette.muted, modifier = Modifier.size(12.dp))
                    Spacer(Modifier.size(5.dp))
                    Text(
                        modelLabel,
                        fontFamily = Dossier.fonts.jetbrainsMono,
                        fontSize = 9.5.sp,
                        color = palette.bone,
                    )
                    Spacer(Modifier.size(5.dp))
                    BentoIcon(Icons.Filled.Settings, null, tint = palette.dim, modifier = Modifier.size(12.dp))
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            TextField(
                value = value,
                onValueChange = onValueChange,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp, max = 140.dp),
                placeholder = {
                    Text(
                        "Ask the console…",
                        fontFamily = Dossier.fonts.inter,
                        fontSize = 13.sp,
                        color = palette.dim,
                    )
                },
                shape = Dossier.corner(18.dp),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = palette.panel2,
                    unfocusedContainerColor = palette.panel2,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                    focusedTextColor = palette.bone,
                    unfocusedTextColor = palette.bone,
                    cursorColor = palette.bone,
                ),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { if (!sending && value.isNotBlank()) onSend() }),
            )
            Spacer(Modifier.size(8.dp))
            Box(
                Modifier
                    .size(54.dp)
                    .clip(Dossier.corner(18.dp))
                    .background(if (sending) palette.panel2 else palette.accent)
                    .clickable(enabled = !sending && value.isNotBlank(), onClick = onSend),
                contentAlignment = Alignment.Center,
            ) {
                BentoIcon(
                    Icons.AutoMirrored.Filled.Send,
                    "Send",
                    tint = if (sending) palette.dim else palette.onAccent,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

/** One-tap starter prompts. They send a full, explicit request — no placeholders. */
private val QUICK_PROMPTS = listOf(
    "Daily brief" to "Give me today's daily brief: the 3 drivers that matter and an impact table for Gold / USD, NASDAQ / USD, S&P 500 / USD, EUR / USD, GBP / USD and BTC / USD. Use get_events.",
    "Order blocks · BTC 15m" to "Use get_candles with pair \"BTC / USD\", interval \"15\", limit 150. Then run your order blocks masterclass on those candles and give me Tier A and Tier B blocks only.",
    "Macro news scan" to "Call get_events for this week, then web_search the dominant Yahoo Finance / Reuters narrative around the top high-impact release. Use the PRE-RELEASE or POST-RELEASE template depending on whether it already happened.",
    "Gold outlook" to "Use get_candles with pair \"Gold / USD\", interval \"1H\", limit 100, and get_events. One tight paragraph on the gold outlook for the session ahead.",
)

@Composable
private fun QuickPrompts(enabled: Boolean, onPick: (String) -> Unit) {
    val palette = Dossier.colors
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        QUICK_PROMPTS.forEach { (label, prompt) ->
            Text(
                label,
                fontFamily = Dossier.fonts.jetbrainsMono,
                fontSize = 10.sp,
                letterSpacing = 0.4.sp,
                color = palette.muted,
                modifier = Modifier
                    .clip(Dossier.corner(999.dp))
                    .background(palette.panel2)
                    .border(1.dp, palette.lineStrong, Dossier.corner(999.dp))
                    .clickable(enabled = enabled) { onPick(prompt) }
                    .padding(horizontal = 12.dp, vertical = 7.dp),
            )
        }
    }
}
