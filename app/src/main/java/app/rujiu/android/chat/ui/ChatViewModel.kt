package app.rujiu.android.chat.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.rujiu.android.AppContainer
import app.rujiu.android.chat.data.ChatRepository
import app.rujiu.android.chat.reply.OutOfCharacterGuard
import app.rujiu.android.chat.reply.ReplyDraft
import app.rujiu.android.chat.reply.ReplyRhythm
import app.rujiu.android.chat.reply.StreamingReplyAccumulator
import app.rujiu.android.core.error.AppError
import app.rujiu.android.core.model.Chat
import app.rujiu.android.core.model.MemoryItem
import app.rujiu.android.core.model.MemoryScope
import app.rujiu.android.core.model.Message
import app.rujiu.android.core.model.MessageKind
import app.rujiu.android.core.model.MessageSource
import app.rujiu.android.core.model.MessageState
import app.rujiu.android.core.model.Persona
import app.rujiu.android.core.model.SenderType
import app.rujiu.android.core.model.Summary
import app.rujiu.android.core.util.Ids
import app.rujiu.android.gateway.GatewayConfig
import app.rujiu.android.gateway.GatewayException
import app.rujiu.android.gateway.GatewayMessage
import app.rujiu.android.gateway.GatewayPolicy
import app.rujiu.android.gateway.GatewayPurpose
import app.rujiu.android.gateway.ModelCatalog
import app.rujiu.android.gateway.StreamEvent
import app.rujiu.android.memory.context.AssembledContext
import app.rujiu.android.memory.context.ContextAssembler
import app.rujiu.android.memory.context.ContextBudgetException
import app.rujiu.android.memory.context.ContextInput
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

data class ChatUiState(
    val loading: Boolean = true,
    val chat: Chat? = null,
    val persona: Persona? = null,
    val messages: List<Message> = emptyList(),
    val input: String = "",
    val generating: Boolean = false,
    /** Kept for source compatibility; raw stream text is NEVER exposed to the UI. */
    val streamingText: String = "",
    val error: String? = null,
    val notice: String? = null,
    val context: AssembledContext? = null,
    val memories: List<MemoryItem> = emptyList(),
    val summary: Summary? = null,
    val noticeWarning: Boolean = false,
    val needsConnect: Boolean = false,
    val deletedMessage: Message? = null,
)

/**
 * One direct-chat state machine. OutOfCharacterGuard runs BEFORE any reply text is persisted or
 * shown; bubbles appear in the UI only after being persisted to Room and emitted by the DB flow.
 */
class ChatViewModel(
    val chatId: String,
    private val container: AppContainer,
    private val draftStore: DraftStore = InMemoryDraftStore(),
) : ViewModel() {
    private val dao = container.database.rujiuDao()
    private val repo = ChatRepository(dao)
    private val _state = MutableStateFlow(ChatUiState(input = draftStore.read(chatId)))
    val state: StateFlow<ChatUiState> = _state.asStateFlow()
    private var generationJob: Job? = null
    private var noticeJob: Job? = null
    private var undoJob: Job? = null
    private var activeSeq: Long = 0L

    init {
        viewModelScope.launch {
            val loaded = loadInitial()
            if (!loaded) return@launch
            launch {
                repo.observeMessages(chatId).collect { messages ->
                    _state.update { it.copy(messages = messages) }
                }
            }
        }
        viewModelScope.launch {
            container.memoryRepository.observeAll().collect { all ->
                val personaId = _state.value.persona?.id
                _state.update { it.copy(memories = filterChatRelatedMemories(all, personaId, chatId)) }
            }
        }
        viewModelScope.launch {
            runCatching { _state.update { it.copy(summary = dao.getSummary(chatId)) } }
        }
    }

    private suspend fun loadInitial(): Boolean =
        try {
            val chat = repo.getChat(chatId)
            if (chat == null) {
                _state.update { it.copy(loading = false, error = "找不到这个会话，可能已被删除。", needsConnect = false) }
                false
            } else {
                val members = repo.members(chatId)
                val persona = members.firstOrNull { it.isAlive }?.let { dao.getPersona(it.personaId) }
                val memories = runCatching { container.memoryRepository.listAll() }.getOrDefault(emptyList())
                val summary = runCatching { dao.getSummary(chatId) }.getOrNull()
                _state.update {
                    it.copy(
                        loading = false,
                        chat = chat,
                        persona = persona,
                        memories = filterChatRelatedMemories(memories, persona?.id, chatId),
                        summary = summary,
                        error = null,
                        needsConnect = false,
                    )
                }
                true
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            _state.update { it.copy(loading = false, error = "没能读取这段对话，请重试。") }
            false
        }

    fun reload() {
        viewModelScope.launch {
            if (loadInitial()) {
                if (_state.value.messages.isEmpty()) {
                    _state.value = _state.value.copy(messages = repo.messages(chatId))
                }
                refreshContext()
            }
        }
    }

    fun onInputChange(value: String) {
        draftStore.write(chatId, value)
        _state.update { it.copy(input = value, error = null) }
    }

    /** A new message while the persona is still typing stops the old request first. */
    fun send() {
        val raw = _state.value.input
        val text = raw.trim()
        if (text.isEmpty()) return
        if (raw.length > MAX_INPUT_CHARS) {
            showNotice("超出最多 $MAX_INPUT_CHARS 字，请删减后再发送。", warning = true)
            return
        }
        generationJob?.cancel()
        val seq = ++activeSeq
        draftStore.clear(chatId)
        _state.update {
            it.copy(input = "", error = null, notice = null, generating = true, streamingText = "", noticeWarning = false)
        }
        generationJob =
            viewModelScope.launch {
                try {
                    repo.saveUserMessage(chatId, text)
                    container.proactiveRepository.onUserMessage(chatId)
                    runCatching { container.proactiveScheduler.schedule(chatId) }
                    runReply(seq)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    if (seq == activeSeq) {
                        draftStore.write(chatId, text)
                        _state.update {
                            it.copy(
                                generating = false,
                                input = if (it.input.isBlank()) text else it.input,
                                error = "消息没能写入本地，已放回输入框，请再试一次。",
                            )
                        }
                    }
                }
            }
    }

    fun retry() {
        if (_state.value.generating) return
        if (_state.value.chat == null) {
            reload()
            return
        }
        val seq = ++activeSeq
        _state.update { it.copy(generating = true, error = null, notice = null, noticeWarning = false, needsConnect = false) }
        generationJob = viewModelScope.launch { runReply(seq) }
    }

    fun stop() {
        activeSeq++
        generationJob?.cancel()
        generationJob = null
        _state.update {
            it.copy(
                generating = false,
                streamingText = "",
                notice = "已停止生成，已经发出的内容保留在对话里。",
                noticeWarning = false,
            )
        }
        scheduleNoticeClear()
    }

    fun clearNotice() {
        noticeJob?.cancel()
        _state.update { it.copy(notice = null, error = null, noticeWarning = false) }
    }

    fun deleteMessage(messageId: String) {
        val target = _state.value.messages.firstOrNull { it.id == messageId } ?: return
        viewModelScope.launch {
            container.cascadeDeleter.deleteMessage(chatId, messageId)
            undoJob?.cancel()
            _state.update { it.copy(deletedMessage = target, notice = null) }
            undoJob =
                viewModelScope.launch {
                    delay(UNDO_WINDOW_MS)
                    if (_state.value.deletedMessage?.id == messageId) {
                        _state.update { it.copy(deletedMessage = null) }
                    }
                }
        }
    }

    fun undoDeleteMessage() {
        val target = _state.value.deletedMessage ?: return
        undoJob?.cancel()
        viewModelScope.launch {
            repo.updateMessage(target)
            _state.update { it.copy(deletedMessage = null, notice = "已恢复这条消息", noticeWarning = false) }
            scheduleNoticeClear()
        }
    }

    /** Retries a failed bubble in place: regenerates and updates the existing row on success. */
    fun retryFailedMessage(messageId: String) {
        if (_state.value.generating) return
        val target = _state.value.messages.firstOrNull { it.id == messageId } ?: return
        if (target.senderType == SenderType.SELF) {
            viewModelScope.launch { repo.updateMessage(target.copy(state = MessageState.SENT)) }
            return
        }
        val config = container.settingsRepository.config.value
        val apiKey = container.settingsRepository.apiKey()
        if (!config.hasKey || apiKey.isNullOrBlank()) {
            showNeedsConnect("还没有配置模型连接。请到「模型连接」填写 API Key 后再试。")
            return
        }
        val seq = ++activeSeq
        _state.update { it.copy(generating = true, error = null, notice = null, noticeWarning = false, needsConnect = false) }
        generationJob =
            viewModelScope.launch {
                try {
                    val persona =
                        dao.getPersona(
                            target.personaId ?: _state.value.persona
                                ?.id
                                .orEmpty(),
                        ) ?: _state.value.persona
                    val name = persona?.name ?: target.senderName.ifBlank { "对方" }
                    val current = repo.messages(chatId).filter { it.id != messageId }
                    val ctx = assemble(config, persona, current)
                    val messages =
                        ctx.messages +
                            GatewayMessage("system", "上一条回复没有成功送达。请直接以角色身份重新说出回复，只输出协议内容。")
                    var drafts = requestDrafts(config, apiKey, messages)
                    if (drafts.isEmpty() || drafts.any { OutOfCharacterGuard.isViolation(it.text) }) {
                        drafts =
                            requestDrafts(
                                config,
                                apiKey,
                                ctx.messages + GatewayMessage("system", OutOfCharacterGuard.REWRITE_NOTE),
                            )
                    }
                    val draft = drafts.firstOrNull { !OutOfCharacterGuard.isViolation(it.text) }
                    if (draft == null) {
                        if (seq == activeSeq) {
                            _state.update { it.copy(generating = false, error = "这次重试没能生成合适的内容，请再试一次。") }
                        }
                        return@launch
                    }
                    delay(ReplyRhythm.delayFor(draft.text))
                    currentCoroutineContext().ensureActive()
                    if (seq != activeSeq) return@launch
                    repo.updateMessage(
                        target.copy(
                            text = draft.text,
                            kind = MessageKind.TEXT,
                            state = MessageState.SENT,
                            senderName = name,
                            personaId = target.personaId ?: persona?.id,
                            senderType = SenderType.PERSONA,
                        ),
                    )
                    _state.update { it.copy(generating = false, error = null) }
                    afterReply(config, apiKey, persona, current)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    if (seq == activeSeq) {
                        _state.update {
                            it.copy(generating = false, error = "重试没有成功，这条消息保持未发送状态。")
                        }
                    }
                }
            }
    }

    /** Deletes this chat and every derived summary/memory/usage row; onDeleted navigates away. */
    fun deleteChat(onDeleted: () -> Unit) {
        viewModelScope.launch {
            try {
                activeSeq++
                generationJob?.cancel()
                generationJob = null
                draftStore.clear(chatId)
                container.cascadeDeleter.deleteChat(chatId)
                onDeleted()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _state.update { it.copy(error = "没能删除这段对话，请再试一次。") }
            }
        }
    }

    /** Deletes just the latest generated reply after confirmation and asks the model again. */
    fun regenerateLast() {
        if (_state.value.generating) return
        val messages = _state.value.messages
        val last = messages.lastOrNull { it.senderType == SenderType.PERSONA && it.source == MessageSource.GENERATED } ?: return
        viewModelScope.launch {
            container.cascadeDeleter.deleteMessage(chatId, last.id)
            retry()
        }
    }

    private suspend fun runReply(seq: Long) {
        try {
            val config = container.settingsRepository.config.value
            val apiKey = container.settingsRepository.apiKey()
            if (!config.hasKey || apiKey.isNullOrBlank()) {
                if (seq == activeSeq) {
                    showNeedsConnect("还没有配置模型连接。请到「模型连接」填写 API Key 后再试。")
                    _state.update { it.copy(generating = false) }
                }
                return
            }
            val current = repo.messages(chatId)
            val persona = _state.value.persona
            val ctx = assemble(config, persona, current)
            _state.update { it.copy(context = ctx) }
            // Never write accumulator.rawText or unapproved drafts into UI state.
            var drafts = requestDrafts(config, apiKey, ctx.messages)
            if (drafts.isEmpty() || drafts.any { OutOfCharacterGuard.isViolation(it.text) }) {
                drafts =
                    requestDrafts(
                        config,
                        apiKey,
                        ctx.messages + GatewayMessage("system", OutOfCharacterGuard.REWRITE_NOTE),
                    )
            }
            val approved = drafts.filter { !OutOfCharacterGuard.isViolation(it.text) }
            if (approved.isEmpty()) {
                if (seq == activeSeq) {
                    saveFailedPlaceholder(persona?.id, persona?.name ?: "对方")
                    _state.update {
                        it.copy(
                            generating = false,
                            error = "这次回复没有通过角色校验，没有写入对话。可以重试一次。",
                            needsConnect = false,
                        )
                    }
                }
                return
            }
            val name = persona?.name ?: "对方"
            for (draft in approved) {
                currentCoroutineContext().ensureActive()
                delay(ReplyRhythm.delayFor(draft.text))
                currentCoroutineContext().ensureActive()
                if (seq != activeSeq) return
                repo.savePersonaMessage(chatId, persona?.id, draft.text, name)
            }
            if (seq == activeSeq) {
                _state.update { it.copy(generating = false, error = null, notice = null, noticeWarning = false) }
            }
            afterReply(config, apiKey, persona, current)
        } catch (e: CancellationException) {
            throw e
        } catch (e: GatewayException) {
            if (seq == activeSeq) {
                saveFailedPlaceholder(_state.value.persona?.id, _state.value.persona?.name ?: "对方")
                val kind = e.appError.kind
                _state.update {
                    it.copy(
                        generating = false,
                        error = e.appError.userMessage,
                        noticeWarning = true,
                        needsConnect = isNeedsConnectError(kind),
                    )
                }
            }
        } catch (e: ContextBudgetException) {
            if (seq == activeSeq) {
                _state.update {
                    it.copy(generating = false, error = e.message ?: "上下文超出预算，请删减后再试。", needsConnect = false)
                }
            }
        } catch (e: Exception) {
            if (seq == activeSeq) {
                saveFailedPlaceholder(_state.value.persona?.id, _state.value.persona?.name ?: "对方")
                _state.update {
                    it.copy(
                        generating = false,
                        error = "这次回复没有生成成功，可以点重试再发一次。",
                        noticeWarning = true,
                        needsConnect = false,
                    )
                }
            }
        }
    }

    private suspend fun saveFailedPlaceholder(
        personaId: String?,
        name: String,
    ) {
        runCatching {
            val now = System.currentTimeMillis()
            dao.upsertMessage(
                Message(
                    id = Ids.newMessageId(),
                    chatId = chatId,
                    senderType = if (personaId != null) SenderType.PERSONA else SenderType.SYSTEM,
                    personaId = personaId,
                    kind = MessageKind.TEXT,
                    text = "（这次回复没能完成）",
                    source = MessageSource.GENERATED,
                    state = MessageState.FAILED,
                    createdAt = now,
                    senderName = name,
                ),
            )
        }
    }

    private suspend fun requestDrafts(
        config: GatewayConfig,
        apiKey: String,
        messages: List<GatewayMessage>,
    ): List<ReplyDraft> {
        val accumulator = StreamingReplyAccumulator()
        var failure: AppError? = null
        gateway()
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
                    is StreamEvent.Usage -> Unit
                    is StreamEvent.Completed -> Unit
                    is StreamEvent.Failed -> failure = event.error
                }
            }
        failure?.let { throw GatewayException(it) }
        return accumulator.finish()
    }

    private fun gateway(): GatewayPolicy = container.gatewayPolicy

    private suspend fun assemble(
        config: GatewayConfig,
        persona: Persona?,
        messages: List<Message>,
    ): AssembledContext {
        val prompt =
            persona
                ?.systemPrompt
                ?.takeIf { it.isNotBlank() }
                ?: SystemPromptBuilder.build(
                    PersonaProfileCodec.decode(persona?.profileJson ?: "{}")
                        ?: PersonaProfile(name = persona?.name ?: "对方"),
                    persona?.name ?: "对方",
                )
        val memories = container.memoryRepository.forContext(setOfNotNull(persona?.id), chatId)
        val summary = dao.getSummary(chatId)
        val query = messages.lastOrNull { it.senderType == SenderType.SELF && it.kind == MessageKind.TEXT }?.text.orEmpty()
        val retrieved = runCatching { container.memorySearch.search(chatId, query) }.getOrDefault(emptyList())
        return ContextAssembler().assemble(
            ContextInput(
                systemPrompt = prompt,
                memories = memories,
                summary = summary,
                recent = messages,
                retrieved = retrieved,
                windowTokens = ModelCatalog.contextWindow(config.model),
            ),
        )
    }

    fun refreshContext() {
        viewModelScope.launch {
            val config = container.settingsRepository.config.value
            runCatching {
                val memories = container.memoryRepository.listAll()
                val summary = dao.getSummary(chatId)
                val ctx = assemble(config, _state.value.persona, repo.messages(chatId))
                _state.update {
                    it.copy(
                        context = ctx,
                        memories = filterChatRelatedMemories(memories, it.persona?.id, chatId),
                        summary = summary,
                    )
                }
            }
        }
    }

    fun setMemoryEnabled(
        item: MemoryItem,
        enabled: Boolean,
    ) {
        viewModelScope.launch {
            runCatching { container.memoryRepository.setEnabled(item, enabled) }
            refreshContext()
        }
    }

    fun deleteMemory(id: String) {
        viewModelScope.launch {
            runCatching { container.memoryRepository.delete(id) }
            refreshContext()
        }
    }

    private fun showNeedsConnect(message: String) {
        _state.update { it.copy(error = message, needsConnect = true, noticeWarning = true) }
    }

    private fun showNotice(
        message: String,
        warning: Boolean,
    ) {
        _state.update { it.copy(notice = message, noticeWarning = warning) }
        scheduleNoticeClear()
    }

    private fun scheduleNoticeClear() {
        noticeJob?.cancel()
        noticeJob =
            viewModelScope.launch {
                delay(NOTICE_DURATION_MS)
                _state.update { it.copy(notice = null, noticeWarning = false) }
            }
    }

    private suspend fun afterReply(
        config: GatewayConfig,
        apiKey: String,
        persona: Persona?,
        before: List<Message>,
    ) {
        val memoryOn = container.memorySettings.autoMemoryEnabled()
        runCatching {
            if (memoryOn) {
                val all = repo.messages(chatId)
                val existing = container.memoryRepository.listAll().map { it.text }
                val extracted = container.memoryExtractor.extract(config, apiKey, chatId, all.takeLast(80), existing)
                container.memoryRepository.applyExtracted(
                    chatId = chatId,
                    personaId = persona?.id,
                    scope = MemoryScope.PERSONA,
                    extracted = extracted,
                )
            }
            val all = repo.messages(chatId)
            val ctx = runCatching { assemble(config, persona, all) }.getOrNull()
            if (ctx != null) {
                val earliestRecent = ctx.recentMessageIds.firstOrNull()
                val index = all.indexOfFirst { it.id == earliestRecent }
                if (index > 0) {
                    val previous = dao.getSummary(chatId)
                    val boundary = all[index - 1]
                    val summary = container.summarizer.summarize(config, apiKey, chatId, previous, all, boundary.id)
                    if (summary != null) dao.upsertSummary(summary)
                }
            }
            refreshContext()
        }
    }

    override fun onCleared() {
        activeSeq++
        generationJob?.cancel()
        noticeJob?.cancel()
        undoJob?.cancel()
        super.onCleared()
    }

    companion object {
        const val MAX_INPUT_CHARS = 8000
        const val NOTICE_DURATION_MS = 4000L
        const val UNDO_WINDOW_MS = 5000L
    }
}
