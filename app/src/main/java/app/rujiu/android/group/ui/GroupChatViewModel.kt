package app.rujiu.android.group.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.rujiu.android.AppContainer
import app.rujiu.android.chat.reply.OutOfCharacterGuard
import app.rujiu.android.chat.reply.ReplyDraft
import app.rujiu.android.chat.reply.ReplyRhythm
import app.rujiu.android.chat.reply.StreamingReplyAccumulator
import app.rujiu.android.core.error.AppError
import app.rujiu.android.core.error.AppErrorKind
import app.rujiu.android.core.model.Chat
import app.rujiu.android.core.model.ChatKind
import app.rujiu.android.core.model.ChatMember
import app.rujiu.android.core.model.MemoryScope
import app.rujiu.android.core.model.Message
import app.rujiu.android.core.model.MessageKind
import app.rujiu.android.core.model.MessageSource
import app.rujiu.android.core.model.MessageState
import app.rujiu.android.core.model.SenderType
import app.rujiu.android.core.util.Ids
import app.rujiu.android.gateway.GatewayConfig
import app.rujiu.android.gateway.GatewayException
import app.rujiu.android.gateway.GatewayMessage
import app.rujiu.android.gateway.GatewayPurpose
import app.rujiu.android.gateway.ModelCatalog
import app.rujiu.android.gateway.StreamEvent
import app.rujiu.android.group.context.GroupContextAssembler
import app.rujiu.android.group.data.GroupRepository
import app.rujiu.android.group.schedule.GroupScheduler
import app.rujiu.android.group.schedule.GroupSpeaker
import app.rujiu.android.memory.context.ContextBudgetException
import app.rujiu.android.persona.PersonaProfile
import app.rujiu.android.persona.PersonaProfileCodec
import app.rujiu.android.persona.SystemPromptBuilder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class GroupChatUiState(
    val loading: Boolean = true,
    val chat: Chat? = null,
    val members: List<ChatMember> = emptyList(),
    val messages: List<Message> = emptyList(),
    val input: String = "",
    val generating: Boolean = false,
    val activeSpeakerId: String? = null,
    val activeSpeakerName: String? = null,
    /** Kept for source compatibility. Raw stream JSON is NEVER placed here. */
    val streamingText: String = "",
    val error: String? = null,
    val notice: String? = null,
    val noticeWarning: Boolean = false,
    val needsConnect: Boolean = false,
    val partialFailure: Boolean = false,
) {
    val inputOverLimit: Boolean
        get() = input.length > GroupChatViewModel.MAX_INPUT_CHARS

    val failedMessages: List<Message>
        get() = messages.filter { it.state == MessageState.FAILED && it.senderType != SenderType.SYSTEM }
}

/**
 * Serial round state machine for a group chat. Raw model deltas never reach the UI: bubbles appear
 * only after complete protocol drafts are parsed, pass OutOfCharacterGuard, and are persisted to Room.
 * Per-speaker failures are isolated so partial success is reported honestly and retryable in place.
 */
class GroupChatViewModel(
    val chatId: String,
    private val container: AppContainer,
) : ViewModel() {
    private val dao = container.database.rujiuDao()
    private val repository = GroupRepository(dao)
    private val chatRepository = container.chatRepository
    private val contextAssembler = GroupContextAssembler()
    private val _state = MutableStateFlow(GroupChatUiState())
    val state: StateFlow<GroupChatUiState> = _state.asStateFlow()
    private var generationJob: Job? = null
    private var loadJob: Job? = null
    private var noticeJob: Job? = null
    private var activeSeq = 0L
    private var lastTriggerText: String = ""

    init {
        load()
    }

    fun load() {
        loadJob?.cancel()
        loadJob =
            viewModelScope.launch {
                _state.update { it.copy(loading = true, error = null) }
                try {
                    val chat = dao.getChat(chatId)
                    if (chat == null || chat.kind != ChatKind.GROUP) {
                        _state.update { it.copy(loading = false, chat = null, error = "找不到这个群聊，它可能已经被删除。") }
                        return@launch
                    }
                    _state.update { it.copy(loading = false, chat = chat) }
                    launch {
                        repository.observeMessages(chatId).collect { list -> _state.update { it.copy(messages = list) } }
                    }
                    launch {
                        repository.observeMembers(chatId).collect { list -> _state.update { it.copy(members = list) } }
                    }
                } catch (e: Exception) {
                    _state.update { it.copy(loading = false, chat = null, error = "读取群聊失败，请点重试。") }
                }
            }
    }

    fun onInputChange(value: String) {
        // Never block raw IME input; length is validated only for sending.
        _state.update { it.copy(input = value) }
    }

    fun insertMention(personaId: String) {
        val member = _state.value.members.firstOrNull { it.personaId == personaId } ?: return
        val next = GroupUiLogic.insertMention(_state.value.input, member.displayName)
        _state.update { it.copy(input = next) }
    }

    /** User messages are persisted first; if the group is speaking, the old round is cancelled first. */
    fun send() {
        val text = _state.value.input.trim()
        if (text.isEmpty() || _state.value.inputOverLimit) return
        lastTriggerText = text
        val previous = generationJob
        val seq = ++activeSeq
        previous?.cancel()
        generationJob =
            viewModelScope.launch {
                previous?.join()
                _state.update {
                    it.copy(
                        input = "",
                        error = null,
                        notice = null,
                        noticeWarning = false,
                        partialFailure = false,
                        needsConnect = false,
                        generating = true,
                        activeSpeakerId = null,
                        activeSpeakerName = null,
                        streamingText = "",
                    )
                }
                try {
                    chatRepository.saveUserMessage(chatId, text)
                    container.proactiveRepository.onUserMessage(chatId)
                    runCatching { container.proactiveScheduler.schedule(chatId) }
                    runRound(text, seq)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: GatewayException) {
                    finishRoundWithError(seq, e.appError.userMessage, needsConnect = isAuthError(e.appError.kind))
                } catch (e: ContextBudgetException) {
                    finishRoundWithError(seq, e.message ?: "上下文超出预算，请精简后再试。", needsConnect = false)
                } catch (e: Exception) {
                    finishRoundWithError(seq, "这次群聊没有送达。请检查模型连接后再试。", needsConnect = false, restoreInput = text)
                }
            }
    }

    fun retryLastRound() {
        if (_state.value.generating) return
        // Fall back to the latest user message so the retry still works after the screen is recreated.
        val trigger =
            lastTriggerText.takeIf { it.isNotBlank() }
                ?: _state.value.messages
                    .lastOrNull { it.senderType == SenderType.SELF }
                    ?.text
                    ?.trim()
                    .orEmpty()
        if (trigger.isBlank()) return
        val previous = generationJob
        val seq = ++activeSeq
        previous?.cancel()
        _state.update {
            it.copy(
                error = null,
                notice = null,
                noticeWarning = false,
                partialFailure = false,
                needsConnect = false,
                generating = true,
                streamingText = "",
            )
        }
        generationJob =
            viewModelScope.launch {
                previous?.join()
                try {
                    runRound(trigger, seq)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    finishRoundWithError(seq, "重试没有成功，请稍后再试。", needsConnect = false)
                }
            }
    }

    /** Retries failed bubbles in place. A failed persona placeholder row is updated on success. */
    fun retryFailedMessages() {
        if (_state.value.generating) return
        val failed = _state.value.failedMessages
        if (failed.isEmpty()) {
            retryLastRound()
            return
        }
        val config = container.settingsRepository.config.value
        val apiKey = container.settingsRepository.apiKey()
        if (!config.hasKey || apiKey.isNullOrBlank()) {
            _state.update { it.copy(error = "还没有配置模型连接，请先填写 API Key。", needsConnect = true) }
            return
        }
        val previous = generationJob
        val seq = ++activeSeq
        previous?.cancel()
        _state.update { it.copy(generating = true, error = null, notice = null, noticeWarning = false) }
        generationJob =
            viewModelScope.launch {
                previous?.join()
                var sent = 0
                val failedNames = mutableListOf<String>()
                try {
                    for (target in failed) {
                        currentCoroutineContext().ensureActive()
                        if (target.senderType == SenderType.SELF) {
                            chatRepository.updateMessage(target.copy(state = MessageState.SENT))
                            sent++
                            continue
                        }
                        val speakerName = target.senderName.ifBlank { "这位成员" }
                        val speakerId = target.personaId
                        if (speakerId == null) {
                            // A persona placeholder without an owner cannot be regenerated; leave it retryable.
                            failedNames += speakerName
                            continue
                        }
                        _state.update {
                            it.copy(activeSpeakerId = speakerId, activeSpeakerName = speakerName)
                        }
                        try {
                            val drafts = generateDraftsForSpeaker(config, apiKey, speakerId, speakerName, "")
                            val first = drafts.firstOrNull { !OutOfCharacterGuard.isViolation(it.text) }
                            if (first == null) {
                                failedNames += speakerName
                                continue
                            }
                            delay(ReplyRhythm.delayFor(first.text))
                            currentCoroutineContext().ensureActive()
                            chatRepository.updateMessage(
                                target.copy(
                                    text = first.text,
                                    kind = MessageKind.TEXT,
                                    state = MessageState.SENT,
                                    senderType = SenderType.PERSONA,
                                    senderName = speakerName,
                                ),
                            )
                            sent++
                            for (rest in drafts.drop(1)) {
                                if (OutOfCharacterGuard.isViolation(rest.text)) continue
                                currentCoroutineContext().ensureActive()
                                delay(ReplyRhythm.delayFor(rest.text))
                                currentCoroutineContext().ensureActive()
                                chatRepository.savePersonaMessage(chatId, speakerId, rest.text, speakerName)
                                sent++
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            failedNames += speakerName
                        }
                    }
                } finally {
                    if (seq == activeSeq) {
                        val summary = summarizeGroupRoundOutcome(sent, failedNames)
                        _state.update {
                            it.copy(
                                generating = false,
                                activeSpeakerId = null,
                                activeSpeakerName = null,
                                streamingText = "",
                                error = null,
                                notice = summary.notice,
                                noticeWarning = summary.isWarning,
                                partialFailure = summary.partialFailure,
                            )
                        }
                    }
                }
                if (seq == activeSeq && failedNames.isEmpty()) afterRound(config, apiKey)
            }
    }

    fun stop() {
        activeSeq++
        generationJob?.cancel()
        generationJob = null
        val hasFailed =
            _state.value.messages.any {
                it.state == MessageState.FAILED && it.senderType != SenderType.SYSTEM
            }
        _state.update {
            it.copy(
                generating = false,
                activeSpeakerId = null,
                activeSpeakerName = null,
                streamingText = "",
                notice =
                    if (hasFailed) {
                        "已停止，部分消息未发出，请点重试"
                    } else {
                        "已停止，已经说出口的话都保留在群里。"
                    },
                noticeWarning = hasFailed,
                partialFailure = hasFailed,
            )
        }
        scheduleNoticeClear()
    }

    fun deleteMessage(messageId: String) {
        viewModelScope.launch {
            chatRepository.deleteMessage(chatId, messageId)
        }
    }

    private suspend fun runRound(
        triggerText: String,
        seq: Long,
    ) {
        val config = container.settingsRepository.config.value
        val apiKey = container.settingsRepository.apiKey()
        if (!config.hasKey || apiKey.isNullOrBlank()) {
            if (seq == activeSeq) {
                _state.update {
                    it.copy(
                        generating = false,
                        error = "还没有配置模型连接。请先到「我的 → 模型连接」填写 API Key。",
                        needsConnect = true,
                        activeSpeakerName = null,
                        streamingText = "",
                    )
                }
            }
            return
        }
        val recent = dao.messages(chatId)
        val aliveMembers = dao.members(chatId).filter { it.isAlive }
        val speakers =
            GroupScheduler.selectSpeakers(
                userText = triggerText,
                alive = aliveMembers.map { GroupSpeaker(it.personaId, it.displayName) },
                recent = recent,
            )
        if (speakers.isEmpty()) {
            if (seq == activeSeq) {
                _state.update { it.copy(generating = false, activeSpeakerName = null, notice = "这一句没人接，@ 一位成员试试。", noticeWarning = false) }
                scheduleNoticeClear()
            }
            return
        }
        var sentBubbles = 0
        val failedNames = mutableListOf<String>()
        for (speakerId in speakers) {
            currentCoroutineContext().ensureActive()
            if (seq != activeSeq) throw CancellationException()
            val member = dao.members(chatId).firstOrNull { it.personaId == speakerId && it.isAlive } ?: continue
            val name = member.displayName
            _state.update { it.copy(activeSpeakerId = speakerId, activeSpeakerName = name, streamingText = "") }
            try {
                val drafts = generateDraftsForSpeaker(config, apiKey, speakerId, name, triggerText)
                val clean = drafts.filter { !OutOfCharacterGuard.isViolation(it.text) }
                if (clean.isEmpty()) {
                    persistFailedTurn(speakerId, name)
                    failedNames += name
                    continue
                }
                for (draft in clean) {
                    currentCoroutineContext().ensureActive()
                    if (seq != activeSeq) throw CancellationException()
                    // Only the 3-dot breathing indicator shows during thinking; persist first, then show.
                    delay(ReplyRhythm.delayFor(draft.text))
                    currentCoroutineContext().ensureActive()
                    chatRepository.savePersonaMessage(chatId, speakerId, draft.text, name)
                    sentBubbles++
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                persistFailedTurn(speakerId, name)
                failedNames += name
            }
        }
        if (seq == activeSeq) {
            val summary = summarizeGroupRoundOutcome(sentBubbles, failedNames)
            _state.update {
                it.copy(
                    generating = false,
                    activeSpeakerId = null,
                    activeSpeakerName = null,
                    streamingText = "",
                    notice = summary.notice,
                    noticeWarning = summary.isWarning,
                    partialFailure = summary.partialFailure,
                    needsConnect = false,
                    error = null,
                )
            }
            afterRound(config, apiKey)
        }
    }

    private suspend fun generateDraftsForSpeaker(
        config: GatewayConfig,
        apiKey: String,
        speakerId: String,
        speakerName: String,
        triggerText: String,
    ): List<ReplyDraft> {
        val persona = dao.getPersona(speakerId) ?: return emptyList()
        val profile = PersonaProfileCodec.decode(persona.profileJson) ?: PersonaProfile(name = persona.name)
        val prompt = persona.systemPrompt.ifBlank { SystemPromptBuilder.build(profile, persona.name) }
        val all = dao.messages(chatId)
        val memories = container.memoryRepository.forContext(setOf(speakerId), chatId)
        val retrieved = runCatching { container.memorySearch.search(chatId, triggerText, 4) }.getOrDefault(emptyList())
        val baseMessages =
            contextAssembler.assemble(
                personaPrompt = prompt,
                speakerId = speakerId,
                speakerName = speakerName,
                chat = dao.getChat(chatId) ?: return emptyList(),
                members = dao.members(chatId),
                memories = memories,
                summary = dao.getSummary(chatId),
                retrieved = retrieved,
                recent = all,
                windowTokens = ModelCatalog.contextWindow(config.model),
            )
        var drafts = requestDrafts(config, apiKey, baseMessages)
        // OutOfCharacterGuard runs BEFORE anything is saved or shown.
        if (drafts.isEmpty() || drafts.any { OutOfCharacterGuard.isViolation(it.text) }) {
            drafts =
                requestDrafts(
                    config,
                    apiKey,
                    baseMessages + GatewayMessage("system", OutOfCharacterGuard.REWRITE_NOTE),
                )
        }
        return drafts.filter { it.text.isNotBlank() && !OutOfCharacterGuard.isViolation(it.text) }
    }

    private suspend fun persistFailedTurn(
        speakerId: String,
        speakerName: String,
    ) {
        // Persist the failed placeholder in Room so DB and UI never disagree; retry updates this row in place.
        val now = System.currentTimeMillis()
        dao.upsertMessage(
            Message(
                id = Ids.newId("msg"),
                chatId = chatId,
                senderType = SenderType.PERSONA,
                personaId = speakerId,
                text = "（这句话没能说出来）",
                source = MessageSource.GENERATED,
                state = MessageState.FAILED,
                createdAt = now,
                senderName = speakerName,
            ),
        )
        dao.touchChat(chatId, now)
    }

    private fun finishRoundWithError(
        seq: Long,
        message: String,
        needsConnect: Boolean,
        restoreInput: String? = null,
    ) {
        if (seq != activeSeq) return
        _state.update {
            it.copy(
                generating = false,
                activeSpeakerId = null,
                activeSpeakerName = null,
                streamingText = "",
                error = message,
                needsConnect = needsConnect,
                input = restoreInput ?: it.input,
            )
        }
    }

    private fun isAuthError(kind: AppErrorKind): Boolean = kind == AppErrorKind.UNAUTHORIZED || kind == AppErrorKind.FORBIDDEN

    private fun scheduleNoticeClear() {
        noticeJob?.cancel()
        noticeJob =
            viewModelScope.launch {
                delay(NOTICE_DURATION_MS)
                if (!_state.value.noticeWarning && !_state.value.partialFailure) {
                    _state.update { it.copy(notice = null) }
                }
            }
    }

    private suspend fun requestDrafts(
        config: GatewayConfig,
        apiKey: String,
        messages: List<GatewayMessage>,
    ): List<ReplyDraft> {
        val accumulator = StreamingReplyAccumulator()
        var failure: AppError? = null
        container.gatewayPolicy
            .streamChat(
                config = config,
                apiKey = apiKey,
                messages = messages,
                purpose = GatewayPurpose.CHAT,
                chatId = chatId,
            ).collect { event ->
                when (event) {
                    is StreamEvent.Started -> Unit

                    is StreamEvent.TextDelta -> accumulator.append(event.text)

                    // accumulate privately only
                    is StreamEvent.Usage -> Unit

                    is StreamEvent.Completed -> Unit

                    is StreamEvent.Failed -> failure = event.error
                }
            }
        failure?.let { throw GatewayException(it) }
        return accumulator.finish()
    }

    private suspend fun afterRound(
        config: GatewayConfig,
        apiKey: String,
    ) {
        runCatching {
            val all = dao.messages(chatId)
            if (all.size >= 10) {
                val previous = dao.getSummary(chatId)
                val boundary = all[maxOf(0, all.size - 6)]
                if (previous?.throughMessageId != boundary.id) {
                    val summary = container.summarizer.summarize(config, apiKey, chatId, previous, all, boundary.id)
                    if (summary != null) dao.upsertSummary(summary)
                }
            }
            if (container.memorySettings.autoMemoryEnabled()) {
                val extracted =
                    container.memoryExtractor.extract(
                        config,
                        apiKey,
                        chatId,
                        all.takeLast(80),
                        container.memoryRepository.listAll().map { it.text },
                    )
                container.memoryRepository.applyExtracted(
                    chatId = chatId,
                    personaId = null,
                    scope = MemoryScope.CHAT,
                    extracted = extracted,
                )
            }
        }
    }

    override fun onCleared() {
        generationJob?.cancel()
        super.onCleared()
    }

    companion object {
        const val MAX_INPUT_CHARS = 8000
        const val NOTICE_DURATION_MS = 4000L
    }
}

/** Used by the screen for member counts and mention picker. */
fun GroupChatUiState.aliveMembers(): List<ChatMember> = members.filter { it.isAlive }
