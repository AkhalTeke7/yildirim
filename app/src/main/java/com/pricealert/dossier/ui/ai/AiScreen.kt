package com.pricealert.dossier.ui.ai

import android.app.Application
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Circle
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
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
)

/** An AI-drafted alert waiting for the user's explicit Save. */
data class AlertProposal(
    val id: String,
    val pair: String,
    val level: String,
    val direction: String,
    val note: String,
    val channel: String,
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
        _stream.value = StreamUi()
    }

    fun newChat() = viewModelScope.launch {
        val id = _skillId.value
        if (id.isNotBlank()) container.db.aiMessageDao().clearThread(id)
        _stream.value = StreamUi()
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

    fun send(prompt: String) = viewModelScope.launch {
        val text = prompt.trim()
        val skillId = _skillId.value
        if (text.isBlank() || skillId.isBlank() || _stream.value.sending) return@launch
        val skill = skills.value.firstOrNull { it.id == skillId } ?: return@launch
        val dao = container.db.aiMessageDao()
        val now = SimpleDateFormat("HH:mm", Locale.US).format(Date())

        dao.insert(AiMessageEntity(skillId = skillId, role = "user", content = text, time = now))

        val systemPrompt = skill.systemPrompt + LocalTools.systemPromptAddon()
        var rounds = 0

        while (rounds < 3) {
            val settings = settings.value
            val activeId = settings.activeProvider.ifBlank { "demo" }
            val catalog = providerById(activeId) ?: providerById("demo")!!
            val config: ProviderConfig? = settings.providers[catalog.id]
            val history = dao.threadOnce(skillId).map {
                // Internal tool traffic is replayed to the provider as user context.
                val role = if (it.role == "tool") "user" else it.role
                role to it.content
            }

            _stream.value = StreamUi(sending = true)
            val builder = StringBuilder()
            var failure: String? = null

            withContext(Dispatchers.IO) {
                container.aiEngine.streamChat(catalog, config, systemPrompt, history) { event ->
                    when (event) {
                        is ChatStreamEvent.Delta -> {
                            builder.append(event.text)
                            _stream.value = _stream.value.copy(text = builder.toString())
                        }
                        is ChatStreamEvent.Done -> Unit
                        is ChatStreamEvent.Failed -> { failure = event.message }
                    }
                }
            }
            if (failure != null) {
                _stream.value = StreamUi(error = failure)
                return@launch
            }

            val full = builder.toString()
            val call = LocalTools.parse(full)
            val cleanText = LocalTools.stripToolFence(full)
            if (cleanText.isNotBlank()) {
                dao.insert(
                    AiMessageEntity(
                        skillId = skillId,
                        role = "assistant",
                        content = cleanText,
                        time = SimpleDateFormat("HH:mm", Locale.US).format(Date()),
                    )
                )
            }
            if (call == null || rounds == 2) {
                _stream.value = StreamUi()
                return@launch
            }
            rounds++

            if (call.name == "draft_alert") {
                val proposal = buildProposal(call)
                if (proposal == null) {
                    dao.insert(
                        AiMessageEntity(
                            skillId = skillId,
                            role = "tool",
                            content = "Tool error: draft_alert needs a valid tracked pair and a numeric level. " +
                                "Fix the call (pair must match the tracked list exactly) or answer normally.",
                            time = SimpleDateFormat("HH:mm", Locale.US).format(Date()),
                        )
                    )
                    continue
                }
                _proposals.value = _proposals.value + proposal
                dao.insert(
                    AiMessageEntity(
                        skillId = skillId,
                        role = "tool",
                        content = "draft_alert received — proposal shown to the user with Save / Discard.",
                        time = SimpleDateFormat("HH:mm", Locale.US).format(Date()),
                    )
                )
                continue
            }

            _stream.value = StreamUi(sending = true, tool = call.name)
            val result = withContext(Dispatchers.IO) { container.aiTools.execute(call) }
            dao.insert(
                AiMessageEntity(
                    skillId = skillId,
                    role = "tool",
                    content = "${call.name}: ${result.toString().take(6_000)}",
                    time = SimpleDateFormat("HH:mm", Locale.US).format(Date()),
                )
            )
        }
        _stream.value = StreamUi()
    }

    private fun buildProposal(call: com.pricealert.dossier.data.ai.ToolCall): AlertProposal? {
        val args = call.args
        val pair = args.optString("pair").trim()
        if (pair !in TRACKED_PAIRS.map { it.pair }) return null
        val levelRaw = args.optString("level").ifBlank { args.optString("target") }.trim()
        val level = normalizeNumber(levelRaw)
        if (level.toDoubleOrNull() == null || level.toDouble() <= 0) return null
        val channel = args.optString("channel").ifBlank { "Phone" }
            .let { if (it in AlertFactory.CHANNELS) it else "Phone" }
        val note = args.optString("note").trim().take(500)
        val direction = args.optString("direction").trim().ifBlank { "target" }
        return AlertProposal(
            id = UUID.randomUUID().toString(),
            pair = pair,
            level = level,
            direction = direction,
            note = note,
            channel = channel,
        )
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
    val modelLabel = activeCatalog?.name ?: "Demo channel"

    AmbientBackground {
        Row(Modifier.fillMaxSize()) {
            if (wide) SkillRail(skills, skillId, viewModel::selectSkill, viewModel::newChat)

            Column(Modifier.weight(1f).fillMaxHeight()) {
                if (!wide) {
                    SkillChips(skills, skillId, viewModel::selectSkill, viewModel::newChat)
                }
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
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(palette.up.copy(alpha = 0.12f))
                                        .border(1.dp, palette.up.copy(alpha = 0.5f), RoundedCornerShape(6.dp))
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
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(palette.red.copy(alpha = 0.12f))
                                        .border(1.dp, palette.red.copy(alpha = 0.5f), RoundedCornerShape(6.dp))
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
                        .clip(RoundedCornerShape(999.dp))
                        .background(if (active) palette.bone else palette.panel)
                        .border(
                            1.dp,
                            if (active) palette.bone else palette.lineStrong,
                            RoundedCornerShape(999.dp),
                        )
                        .clickable { onSelect(skill.id) }
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(skill.rune, fontFamily = Dossier.fonts.orkhon, fontSize = 11.sp,
                            color = if (active) palette.bg else palette.red)
                        Spacer(Modifier.size(6.dp))
                        Text(
                            skill.name,
                            fontFamily = Dossier.fonts.jetbrainsMono,
                            fontSize = 10.sp,
                            color = if (active) palette.bg else palette.muted,
                        )
                    }
                }
            }
        }
        Box(
            Modifier
                .clip(RoundedCornerShape(999.dp))
                .border(1.dp, palette.lineStrong, RoundedCornerShape(999.dp))
                .clickable(onClick = onNewChat)
                .padding(9.dp),
        ) { Icon(Icons.Filled.Edit, "New chat", tint = palette.muted, modifier = Modifier.size(15.dp)) }
    }
}

@Composable
private fun SkillItem(skill: Skill, active: Boolean, onClick: () -> Unit) {
    val palette = Dossier.colors
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(if (active) palette.panel2 else Color.Transparent)
            .border(
                1.dp,
                if (active) palette.lineStrong else Color.Transparent,
                RoundedCornerShape(8.dp),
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
            .clip(RoundedCornerShape(8.dp))
            .border(1.dp, palette.lineStrong, RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Icon(icon, null, tint = palette.muted, modifier = Modifier.size(14.dp))
        Spacer(Modifier.size(7.dp))
        Text(label, fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 10.sp, color = palette.muted)
    }
}

@Composable
private fun Hero(skill: Skill?, onSuggest: (String) -> Unit) {
    val palette = Dossier.colors
    val headline = when (skill?.id) {
        "market-analyst" -> listOf("Where is the" to false, "market" to true, "leaning?" to false)
        "alert-architect" -> listOf("What should we" to false, "alert" to true, "on?" to false)
        "journal-coach" -> listOf("How did the" to false, "process" to true, "go?" to false)
        "order-blocks" -> listOf("Which" to false, "order blocks" to true, "matter?" to false)
        null -> listOf("Ask" to false, "anything." to false)
        else -> listOf("Ask" to false, skill.name to true, "anything." to false)
    }

    Column(
        Modifier.fillMaxSize().padding(28.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val breathe = rememberInfiniteTransition(label = "rune")
        val runeAlpha by breathe.animateFloat(
            0.5f, 1f,
            infiniteRepeatable(tween(9_000, easing = FastOutSlowInEasing), RepeatMode.Reverse),
            label = "runeA",
        )
        Text(
            skill?.rune ?: "𐰀",
            fontFamily = Dossier.fonts.orkhon,
            fontSize = 44.sp,
            color = palette.red.copy(alpha = runeAlpha),
        )
        Spacer(Modifier.height(18.dp))
        MonoLabel("${skill?.name ?: "Dossier"} · ${skill?.tagline ?: "dossier console"}", palette.muted)
        Spacer(Modifier.height(14.dp))
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
        ) {
            headline.forEachIndexed { i, (word, emphasized) ->
                HeroWord(word, emphasized, delayMs = 250 + i * 90)
                if (i != headline.lastIndex) Spacer(Modifier.width(10.dp))
            }
        }
        Spacer(Modifier.height(14.dp))
        Text(
            "Full-screen AI console — pick a skill, ask, watch the answer stream in. Keys stay on this device, sent only to the provider you choose.",
            fontFamily = Dossier.fonts.inter,
            fontSize = 12.5.sp,
            color = palette.muted,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(0.85f),
        )
        Spacer(Modifier.height(26.dp))
        suggestionsFor(skill?.id).forEachIndexed { i, s ->
            FadeUp(delayMs = 850 + i * 120) {
                SuggestionCard(s, onSuggest)
                Spacer(Modifier.height(10.dp))
            }
        }
    }
}

private data class Suggestion(val num: String, val title: String, val hint: String)

private fun suggestionsFor(skillId: String?): List<Suggestion> = when (skillId) {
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
            .fillMaxWidth(0.9f)
            .clip(RoundedCornerShape(8.dp))
            .background(palette.panel)
            .border(1.dp, palette.line, RoundedCornerShape(8.dp))
            .clickable { onClick(s.title) }
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MonoLabel(s.num, palette.red)
        Spacer(Modifier.size(12.dp))
        Column(Modifier.weight(1f)) {
            Text(s.title, fontFamily = Dossier.fonts.spaceGrotesk, fontSize = 14.sp, color = palette.bone)
            Text(s.hint, fontFamily = Dossier.fonts.inter, fontSize = 11.sp, color = palette.dim)
        }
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
                .clip(RoundedCornerShape(999.dp))
                .background(palette.panel2)
                .border(1.dp, palette.line, RoundedCornerShape(999.dp))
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
                .clip(RoundedCornerShape(8.dp))
                .background(if (isUser) palette.bone else palette.panel)
                .border(
                    1.dp,
                    if (isUser) palette.bone else palette.line,
                    RoundedCornerShape(8.dp),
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
                .clip(RoundedCornerShape(8.dp))
                .background(palette.panel)
                .border(1.dp, palette.lineStrong, RoundedCornerShape(8.dp))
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
                    Icon(Icons.Filled.Circle, null, tint = palette.red, modifier = Modifier.size(8.dp))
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
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(palette.panel2)
                    .border(1.dp, palette.line, RoundedCornerShape(999.dp))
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
                    .clip(RoundedCornerShape(999.dp))
                    .background(palette.panel2)
                    .border(1.dp, palette.lineStrong, RoundedCornerShape(999.dp))
                    .clickable(onClick = onOpenSettings)
                    .padding(horizontal = 10.dp, vertical = 5.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Memory, null, tint = palette.muted, modifier = Modifier.size(12.dp))
                    Spacer(Modifier.size(5.dp))
                    Text(
                        modelLabel,
                        fontFamily = Dossier.fonts.jetbrainsMono,
                        fontSize = 9.5.sp,
                        color = palette.bone,
                    )
                    Spacer(Modifier.size(5.dp))
                    Icon(Icons.Filled.Settings, null, tint = palette.dim, modifier = Modifier.size(12.dp))
                }
            }
        }
        Spacer(Modifier.height(8.dp))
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
                shape = RoundedCornerShape(8.dp),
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
                keyboardActions = KeyboardActions(onSend = { onSend() }),
            )
            Spacer(Modifier.size(8.dp))
            Box(
                Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (sending) palette.panel2 else palette.red)
                    .clickable(enabled = !sending, onClick = onSend),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.AutoMirrored.Filled.Send,
                    "Send",
                    tint = if (sending) palette.dim else Color.White,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        Spacer(Modifier.height(5.dp))
        MonoLabel("Enter send · keys stay on this device", palette.dim)
    }
}
