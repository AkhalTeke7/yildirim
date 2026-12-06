package com.pricealert.dossier.data.ai

import com.pricealert.dossier.PriceAlertApp
import com.pricealert.dossier.data.ProviderConfig
import com.pricealert.dossier.data.toConfig
import com.pricealert.dossier.data.TRACKED_PAIRS
import com.pricealert.dossier.data.db.AiMessageEntity
import com.pricealert.dossier.alert.AlertFactory
import com.pricealert.dossier.data.normalizeNumber
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/** An AI-drafted alert waiting for the user's explicit Save. */
data class AlertProposal(
    val id: String,
    val pair: String,
    val level: String,
    val direction: String,
    val note: String,
    val channel: String,
)

/** Progress of one chat turn, reported while it runs. */
sealed class AiTurnEvent {
    /** A new model round starts; streamed text from the previous round is replaced. */
    object Round : AiTurnEvent()

    /** One streamed chunk of the model's answer. */
    data class Delta(val text: String) : AiTurnEvent()

    /** A local tool is being executed (its result goes back to the model). */
    data class Tool(val name: String) : AiTurnEvent()

    /** `draft_alert` produced a proposal the user has to confirm. */
    data class Proposal(val proposal: AlertProposal) : AiTurnEvent()
}

/** What one chat turn produced. */
data class AiTurnResult(
    val skillId: String,
    val text: String,
    val proposals: List<AlertProposal>,
    val error: String? = null,
)

/**
 * The chat turn: user message in, streamed answer out, with the on-device tool
 * loop in between.
 *
 * It used to live inside `AiViewModel.send()`. It moved here unchanged so the AI
 * screen and the Remote Access web console run the *same* turn: same provider
 * selection, same three-round tool budget, same alert permission rules (drafts need Save;
 * direct creation needs an explicit user request), and the same `ai_messages` rows — which is why a
 * conversation started in a browser shows up in the app's AI thread.
 */
class AiChatRunner(private val app: PriceAlertApp) {

    /** Mirrors the website: at most three model rounds per user message. */
    private val maxRounds = 3

    /**
     * @param onEvent progress sink. It suspends, so a caller can push each chunk
     *   somewhere — the AI screen updates a StateFlow, the web console broadcasts
     *   the delta over its WebSocket.
     */
    suspend fun run(
        skill: Skill,
        prompt: String,
        attachments: List<AiAttachment> = emptyList(),
        onEvent: suspend (AiTurnEvent) -> Unit = {},
    ): AiTurnResult {
        val text = prompt.trim()
        val skillId = skill.id
        if (text.isBlank() && attachments.isEmpty()) {
            return AiTurnResult(skillId, "", emptyList(), "Nothing to send")
        }
        if (!com.pricealert.dossier.data.admin.FeatureGate.isEnabled("ai")) {
            return AiTurnResult(skillId, "", emptyList(), com.pricealert.dossier.data.admin.FeatureGate.message("ai"))
        }
        val dao = app.db.aiMessageDao()
        val proposals = mutableListOf<AlertProposal>()
        // Text-like attachments are part of the prompt any model can read.
        val textFiles = attachments.filter { it.kind == AiAttachment.KIND_TEXT }
        val separator = "\n\n"
        val inlined = if (textFiles.isEmpty()) "" else textFiles.joinToString(separator, prefix = separator) { file ->
            "--- ${file.name} (${file.mime}) ---\n${file.payload}"
        }
        val effectivePrompt = (text + inlined).trim()
        // Images only reach vision-capable models; otherwise we say so plainly.
        val settingsSnapshot = app.settings.settings.first()
        // Chat follows the active credential, not merely its provider: two OpenAI
        // keys can carry different models and endpoints.
        val earlyKey = settingsSnapshot.activeKeyOrNull
        val earlyCatalog = earlyKey?.let { providerById(it.providerId) }
            ?: providerById(settingsSnapshot.activeProvider) ?: providerById("demo")!!
        val earlyModel = (earlyKey?.model ?: "")
            .trim().ifBlank { earlyCatalog.defaultModel }
        val images = attachments.filter { it.kind == AiAttachment.KIND_IMAGE }
        if (images.isNotEmpty() && !modelSupportsVision(earlyCatalog, earlyModel)) {
            return AiTurnResult(
                skillId, "", emptyList(),
                "مدل «${earlyCatalog.name} · $earlyModel» تصویر نمی‌بیند. یک مدل دارای بینایی (vision) را در تنظیمات → AI فعال کنید؛ فایل‌های متنی و PDF بدون تصویر فرستاده می‌شوند.",
            )
        }
        val pdfs = attachments.filter { it.kind == AiAttachment.KIND_PDF }
        if (pdfs.isNotEmpty() && !modelSupportsPdf(earlyCatalog)) {
            return AiTurnResult(
                skillId, "", emptyList(),
                "ارائه‌دهنده «${earlyCatalog.name}» فایل PDF نمی‌پذیرد — متن/فایل متنی بفرستید یا Claude یا Gemini را فعال کنید.",
            )
        }

        val marker = AiAttachments.historyMarker(attachments)
        val stored = if (marker.isBlank()) effectivePrompt else (effectivePrompt + "\n\n" + marker).trim()
        dao.insert(AiMessageEntity(skillId = skillId, role = "user", content = stored, time = clock()))
        val allowAlertWrite = AiAlertIntent.requestsCreation(text)
        val systemPrompt = skill.systemPrompt + AppGuide.systemContext() + LocalTools.systemPromptAddon() +
            if (allowAlertWrite) "\nThe user explicitly requested actual alert creation. Use create_alert when the exact tracked pair and target are known; otherwise ask for the missing details. Do not merely explain Save or claim that you lack this tool. Only created=true confirms a saved alert."
            else ""
        var rounds = 0
        var lastAnswer = ""
        var indicatorInstalled = false
        var toolSummary = ""
        var createdAlertId: String? = null
        val allowIndicatorWrite = AiIndicatorValidation.userRequestedIndicator(text)

        while (rounds < maxRounds) {
            onEvent(AiTurnEvent.Round)
            val settings = app.settings.settings.first()
            val activeKey = settings.activeKeyOrNull
            val catalog = activeKey?.let { providerById(it.providerId) }
                ?: providerById(settings.activeProvider) ?: providerById("demo")!!
            val config: ProviderConfig? = activeKey?.toConfig() ?: settings.providers[catalog.id]
            val history = dao.threadOnce(skillId).map {
                // Internal tool traffic is replayed to the provider as user context.
                val role = if (it.role == "tool") "user" else it.role
                role to it.content
            }
            // Attachments ride only on the freshest user message — the turn being
            // answered — so earlier screenshots are not re-sent on every round.
            val edgeAttachments = if (rounds == 0) attachments.filter { it.kind == AiAttachment.KIND_IMAGE || it.kind == AiAttachment.KIND_PDF } else emptyList()

            val builder = StringBuilder()
            var failure: String? = null
            // `AiEngine.streamChat` blocks its own thread and reports through a plain
            // (non-suspend) callback, so the engine runs on Dispatchers.IO and hands
            // every chunk over a channel. Draining that channel happens here, in a
            // coroutine body, which is where a suspending `onEvent` is allowed: the
            // web console broadcasts each delta as it arrives instead of in one block.
            val chunks = Channel<ChatStreamEvent>(Channel.UNLIMITED)
            coroutineScope {
                launch(Dispatchers.IO) {
                    try {
                        app.aiEngine.streamChat(catalog, config, systemPrompt, history, edgeAttachments) { event ->
                            chunks.trySend(event)
                        }
                    } catch (cancel: CancellationException) {
                        throw cancel
                    } catch (error: Throwable) {
                        chunks.trySend(ChatStreamEvent.Failed(error.message ?: "The model request failed"))
                    } finally {
                        chunks.close()
                    }
                }
                for (event in chunks) {
                    when (event) {
                        is ChatStreamEvent.Delta -> {
                            builder.append(event.text)
                            onEvent(AiTurnEvent.Delta(event.text))
                        }
                        is ChatStreamEvent.Done -> Unit
                        is ChatStreamEvent.Failed -> failure = event.message
                    }
                }
            }
            if (failure != null) {
                return AiTurnResult(skillId, builder.toString(), proposals, failure)
            }

            val full = builder.toString()
            val call = LocalTools.parse(full)
            if (call == null && ToolProtocol.attempted(full)) {
                val error = "The model returned an invalid tool command; it was not executed. Please retry."
                dao.insert(AiMessageEntity(skillId = skillId, role = "assistant", content = error, time = clock()))
                return AiTurnResult(skillId, error, proposals, error)
            }
            val cleanText = LocalTools.stripToolFence(full)
            if (cleanText.isNotBlank()) {
                lastAnswer = cleanText
                dao.insert(
                    AiMessageEntity(
                        skillId = skillId,
                        role = "assistant",
                        content = cleanText,
                        time = clock(),
                    )
                )
            }
            if (call == null || rounds == maxRounds - 1) {
                val fallback = when {
                    call != null -> "The tool-call limit was reached. This last command was not executed."
                    cleanText.isBlank() && toolSummary.isNotBlank() -> toolSummary
                    else -> ""
                }
                if (fallback.isNotBlank()) {
                    lastAnswer = fallback
                    dao.insert(AiMessageEntity(skillId = skillId, role = "assistant", content = fallback, time = clock()))
                }
                return AiTurnResult(skillId, lastAnswer, proposals)
            }
            rounds++

            onEvent(AiTurnEvent.Tool(call.name))
            if (call.name == "draft_alert" || call.name == "create_alert") {
                val proposal = buildProposal(call)
                if (proposal == null) {
                    dao.insert(
                        AiMessageEntity(
                            skillId = skillId,
                            role = "tool",
                            content = "Tool error: alert needs a valid tracked pair, positive numeric level and supported direction. " +
                                "Fix the call (pair must match the tracked list exactly) or answer normally.",
                            time = clock(),
                        )
                    )
                    continue
                }
                if (call.name == "create_alert") {
                    val result = when {
                        !allowAlertWrite -> org.json.JSONObject().put("error", "No explicit alert-creation permission in the user's current message. Ask for confirmation or use draft_alert.")
                        createdAlertId != null -> org.json.JSONObject().put("error", "An alert was already created in this turn. Do not create duplicates.").put("id", createdAlertId)
                        else -> {
                            val saved = AlertFactory.create(app, proposal.pair, proposal.level, proposal.note, proposal.channel,
                                triggerDirection = proposal.direction)
                            saved.fold(onSuccess = { alert ->
                                createdAlertId = alert.id
                                org.json.JSONObject().put("created", true).put("id", alert.id).put("pair", alert.pair)
                                    .put("target", alert.target).put("direction", alert.state).put("channel", alert.channel)
                            }, onFailure = { error -> org.json.JSONObject().put("error", error.message ?: "Alert could not be created") })
                        }
                    }
                    toolSummary = if (result.optBoolean("created")) "Alert created and armed: ${proposal.pair} @ ${proposal.level} · ${proposal.direction} · ${proposal.channel}. No Save action is required."
                        else "Alert was not created: ${result.optString("error")}"
                    dao.insert(AiMessageEntity(skillId = skillId, role = "tool", content = "create_alert: $result", time = clock()))
                    continue
                }
                proposals += proposal
                onEvent(AiTurnEvent.Proposal(proposal))
                dao.insert(
                    AiMessageEntity(
                        skillId = skillId,
                        role = "tool",
                        content = "draft_alert received — proposal shown to the user with Save / Discard.",
                        time = clock(),
                    )
                )
                continue
            }

            val result = if (call.name == LocalTools.INDICATOR_TOOL && indicatorInstalled) {
                org.json.JSONObject().put("error", "An indicator was already installed in this turn; do not create duplicates.")
            } else withContext(Dispatchers.IO) { app.aiTools.execute(call, allowIndicatorWrite) }
            if (call.name == LocalTools.INDICATOR_TOOL && result.optBoolean("installed")) indicatorInstalled = true
            if (call.name == LocalTools.INDICATOR_TOOL) {
                toolSummary = if (result.optBoolean("installed")) {
                    "Indicator created, tested and attached to ${result.optString("symbol")} · ${result.optString("interval")} " +
                        "on ${result.optInt("barsEvaluated")} candles. This execution test is not a strategy backtest. " +
                        "Warnings: ${result.optJSONArray("warnings") ?: "[]"}"
                } else "Indicator was not installed. ${result.optString("error").ifBlank { "The test did not succeed." }}"
            }

            dao.insert(
                AiMessageEntity(
                    skillId = skillId,
                    role = "tool",
                    content = "${call.name}: ${result.toString().take(6_000)}",
                    time = clock(),
                )
            )
        }
        return AiTurnResult(skillId, lastAnswer, proposals)
    }

    /**
     * A proposal is only accepted when it names a tracked pair and a positive
     * number, so the Save button can never create a broken alert.
     */
    private fun buildProposal(call: ToolCall): AlertProposal? {
        val args = call.args
        val pair = args.optString("pair").trim()
        if (pair !in TRACKED_PAIRS.map { it.pair }) return null
        val levelRaw = args.optString("level").ifBlank { args.optString("target") }.trim()
        val level = normalizeNumber(levelRaw)
        if (level.toDoubleOrNull() == null || level.toDouble() <= 0) return null
        val channel = args.optString("channel").ifBlank { "Phone" }
            .let { if (it in AlertFactory.CHANNELS) it else "Phone" }
        val note = args.optString("note").trim().take(500)
        val direction = args.optString("direction").trim().lowercase(Locale.ROOT).ifBlank { "target" }
        if (direction !in setOf("target", "above", "below", "up", "down")) return null
        return AlertProposal(
            id = UUID.randomUUID().toString(),
            pair = pair,
            level = level,
            direction = direction,
            note = note,
            channel = channel,
        )
    }

    private fun clock(): String = SimpleDateFormat("HH:mm", Locale.US).format(Date())
}
