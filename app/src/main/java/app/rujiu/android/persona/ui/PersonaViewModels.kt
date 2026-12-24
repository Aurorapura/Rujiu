package app.rujiu.android.persona.ui

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.rujiu.android.core.error.AppErrorKind
import app.rujiu.android.core.model.MemoryItem
import app.rujiu.android.core.model.MemoryScope
import app.rujiu.android.core.model.Persona
import app.rujiu.android.gateway.GatewayException
import app.rujiu.android.gateway.GatewaySettingsRepository
import app.rujiu.android.memory.data.MemoryRepository
import app.rujiu.android.persona.PersonaAnalyst
import app.rujiu.android.persona.PersonaListDraftField
import app.rujiu.android.persona.PersonaListDrafts
import app.rujiu.android.persona.PersonaProfile
import app.rujiu.android.persona.PersonaRepository
import app.rujiu.android.persona.SystemPromptBuilder
import app.rujiu.android.persona.applyListDrafts
import app.rujiu.android.persona.filterMemoriesForPersona
import app.rujiu.android.persona.friendlyGenerationError
import app.rujiu.android.persona.listDraftsFromProfile
import app.rujiu.android.privacy.CascadeDeleter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class PersonaListEntry(
    val persona: Persona,
    val messageCount: Int = 0,
    val lastActivityAt: Long = persona.updatedAt,
    val profile: PersonaProfile = PersonaProfile(name = persona.name),
)

sealed interface PersonaListUiState {
    data object Loading : PersonaListUiState

    data class Ready(
        val entries: List<PersonaListEntry>,
    ) : PersonaListUiState

    data class Error(
        val message: String,
    ) : PersonaListUiState
}

@OptIn(ExperimentalCoroutinesApi::class)
class PersonaListViewModel(
    private val repo: PersonaRepository,
) : ViewModel() {
    private val retryTrigger = MutableStateFlow(0)

    val state: StateFlow<PersonaListUiState> =
        retryTrigger
            .flatMapLatest {
                repo
                    .observePersonas()
                    .map { personas ->
                        personas.map { persona ->
                            PersonaListEntry(
                                persona = persona,
                                messageCount = repo.messageCount(persona),
                                lastActivityAt = repo.latestMessageAt(persona) ?: persona.updatedAt,
                                profile = repo.profileOf(persona),
                            )
                        }
                    }.map<List<PersonaListEntry>, PersonaListUiState> { PersonaListUiState.Ready(it) }
                    .catch { emit(PersonaListUiState.Error("读取人物列表失败，请稍后重试。")) }
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PersonaListUiState.Loading)

    fun retry() {
        retryTrigger.value += 1
    }
}

/** Page-level failures, kept separate from per-field validation so they never trigger the wrong retry. */
sealed interface PersonaActionError {
    val message: String

    data class DossierSaveFailed(
        override val message: String,
    ) : PersonaActionError

    data class PromptSaveFailed(
        override val message: String,
    ) : PersonaActionError

    data class General(
        override val message: String,
    ) : PersonaActionError
}

data class PersonaDetailUiState(
    val loading: Boolean = true,
    val missing: Boolean = false,
    val busy: Boolean = false,
    val savingDossier: Boolean = false,
    val savingPrompt: Boolean = false,
    val stage: String = "",
    /** Generation / analysis failures only. Never set for form validation or save failures. */
    val generationError: String? = null,
    val actionError: PersonaActionError? = null,
    val nameError: String? = null,
    val promptError: String? = null,
    val notice: String? = null,
    val name: String = "",
    val relation: String = "",
    val avatarUri: String? = null,
    val sourceChatId: String? = null,
    val profile: PersonaProfile = PersonaProfile(),
    /** Raw multi-line text for list fields; parsed only on save. */
    val listDrafts: PersonaListDrafts = PersonaListDrafts(),
    val prompt: String = "",
    val dossierDirty: Boolean = false,
    val promptDirty: Boolean = false,
    val promptCustomized: Boolean = false,
    val savedPrompt: String = "",
    internal val savedName: String = "",
    internal val savedRelation: String = "",
    internal val savedProfile: PersonaProfile = PersonaProfile(),
    val hasSavedDossier: Boolean = false,
    val showRegenerateConfirm: Boolean = false,
    val showDeleteConfirm: Boolean = false,
    val deleting: Boolean = false,
    val deleted: Boolean = false,
    val memories: List<MemoryItem> = emptyList(),
    val memoriesLoading: Boolean = false,
    val memoryAvailable: Boolean = false,
    val memoryError: String? = null,
    val showAddMemory: Boolean = false,
    val newMemoryText: String = "",
    val addingMemory: Boolean = false,
    val memoryPendingDelete: MemoryItem? = null,
) {
    val dirty: Boolean
        get() = dossierDirty || promptDirty

    internal fun withDossierDirtyComputed(): PersonaDetailUiState {
        val merged = applyListDrafts(profile, listDrafts)
        return copy(dossierDirty = name != savedName || relation != savedRelation || merged != savedProfile)
    }
}

/**
 * One person's dossier. Form validation, save failures, and generation failures travel on
 * separate channels. Dossier dirty and prompt dirty are independent so saving one never
 * discards or disables the other. A hand-written prompt is preserved across dossier saves.
 */
class PersonaDetailViewModel(
    private val personaId: String,
    private val repo: PersonaRepository,
    private val analyst: PersonaAnalyst,
    private val settings: GatewaySettingsRepository,
    private val cascadeDeleter: CascadeDeleter,
    private val memoryRepo: MemoryRepository? = null,
) : ViewModel() {
    private val _state = MutableStateFlow(PersonaDetailUiState(memoryAvailable = memoryRepo != null))
    val state: StateFlow<PersonaDetailUiState> = _state.asStateFlow()
    private var analysisJob: Job? = null
    private val sourceChatIdFlow = MutableStateFlow<String?>(null)

    init {
        load()
        observeMemories()
    }

    private fun observeMemories() {
        val memories = memoryRepo ?: return
        viewModelScope.launch {
            _state.update { it.copy(memoriesLoading = true) }
            combine(
                memories.observeAll().catch { emit(emptyList()) },
                sourceChatIdFlow,
            ) { all, chatId ->
                filterMemoriesForPersona(all, personaId, chatId)
            }.collect { filtered ->
                _state.update { it.copy(memories = filtered, memoriesLoading = false) }
            }
        }
    }

    fun load() {
        viewModelScope.launch {
            val persona = repo.getPersona(personaId)
            if (persona == null) {
                _state.update {
                    it.copy(
                        loading = false,
                        missing = true,
                        actionError = PersonaActionError.General("找不到这个人物，可能已经被删除了。"),
                    )
                }
                return@launch
            }
            sourceChatIdFlow.value = persona.sourceChatId
            val profile = repo.profileOf(persona)
            val prompt = persona.systemPrompt.ifBlank { SystemPromptBuilder.build(profile, persona.name) }
            val customized = repo.isPromptCustomized(personaId)
            _state.value =
                PersonaDetailUiState(
                    loading = false,
                    name = persona.name,
                    relation = persona.relation,
                    avatarUri = persona.avatarUri,
                    sourceChatId = persona.sourceChatId,
                    profile = profile,
                    listDrafts = listDraftsFromProfile(profile),
                    prompt = prompt,
                    savedPrompt = prompt,
                    savedName = persona.name,
                    savedRelation = persona.relation,
                    savedProfile = profile,
                    promptCustomized = customized,
                    hasSavedDossier = !profile.isBlank(),
                    memoryAvailable = memoryRepo != null,
                )
        }
    }

    fun onNameChange(value: String) {
        _state.update { it.copy(name = value, nameError = null).withDossierDirtyComputed() }
    }

    fun onRelationChange(value: String) {
        _state.update { it.copy(relation = value).withDossierDirtyComputed() }
    }

    fun updateProfile(transform: (PersonaProfile) -> PersonaProfile) {
        _state.update { it.copy(profile = transform(it.profile)).withDossierDirtyComputed() }
    }

    fun onListDraftChange(
        field: PersonaListDraftField,
        value: String,
    ) {
        _state.update { it.copy(listDrafts = it.listDrafts.withField(field, value)).withDossierDirtyComputed() }
    }

    fun onPromptChange(value: String) {
        _state.update {
            it.copy(
                prompt = value,
                promptDirty = value != it.savedPrompt,
                promptError = null,
                actionError = if (it.actionError is PersonaActionError.PromptSaveFailed) null else it.actionError,
            )
        }
    }

    fun discardDossierDrafts() {
        _state.update {
            it.copy(
                name = it.savedName,
                relation = it.savedRelation,
                profile = it.savedProfile,
                listDrafts = listDraftsFromProfile(it.savedProfile),
                nameError = null,
                dossierDirty = false,
                actionError = if (it.actionError is PersonaActionError.DossierSaveFailed) null else it.actionError,
            )
        }
    }

    fun discardPromptDraft() {
        _state.update {
            it.copy(
                prompt = it.savedPrompt,
                promptDirty = false,
                promptError = null,
                actionError = if (it.actionError is PersonaActionError.PromptSaveFailed) null else it.actionError,
            )
        }
    }

    fun clearNotice() {
        _state.update { it.copy(notice = null) }
    }

    fun clearActionError() {
        _state.update { it.copy(actionError = null) }
    }

    fun requestRegenerate() {
        if (_state.value.busy) return
        if (_state.value.hasSavedDossier || !_state.value.profile.isBlank()) {
            _state.update { it.copy(showRegenerateConfirm = true) }
        } else {
            startAnalysis()
        }
    }

    fun dismissRegenerateConfirm() {
        _state.update { it.copy(showRegenerateConfirm = false) }
    }

    fun confirmRegenerate() {
        _state.update { it.copy(showRegenerateConfirm = false) }
        startAnalysis()
    }

    private fun startAnalysis() {
        if (_state.value.busy) return
        val config = settings.config.value
        if (!config.hasKey) {
            _state.update {
                it.copy(
                    generationError = "还没有连接好模型。请先到「我的 → 模型连接」完成设置，再回来整理 TA 的档案。",
                )
            }
            return
        }
        val apiKey = settings.apiKey()
        if (apiKey.isNullOrBlank()) {
            _state.update {
                it.copy(
                    generationError = "模型连接还没填完整，请到「我的 → 模型连接」检查后再试。",
                )
            }
            return
        }
        _state.update {
            it.copy(busy = true, generationError = null, notice = null, stage = "正在准备聊天记录…")
        }
        analysisJob =
            viewModelScope.launch {
                try {
                    val generated =
                        analyst.analyze(personaId, config, apiKey) { stage ->
                            _state.update { it.copy(stage = humanizeStage(stage)) }
                        }
                    _state.update { it.copy(stage = "正在保存整理好的档案…") }
                    val updated = repo.saveGenerated(personaId, generated)
                    if (updated == null) {
                        _state.update {
                            it.copy(
                                busy = false,
                                stage = "",
                                generationError = "找不到这个人物了，刚整理好的内容没能保存。",
                            )
                        }
                        return@launch
                    }
                    val profile = repo.profileOf(updated)
                    _state.update { current ->
                        val promptEditedHere = current.promptDirty
                        current.copy(
                            busy = false,
                            stage = "",
                            name = updated.name,
                            relation = updated.relation,
                            profile = profile,
                            listDrafts = listDraftsFromProfile(profile),
                            savedName = updated.name,
                            savedRelation = updated.relation,
                            savedProfile = profile,
                            dossierDirty = false,
                            nameError = null,
                            prompt = if (promptEditedHere) current.prompt else updated.systemPrompt,
                            savedPrompt = updated.systemPrompt,
                            promptDirty = promptEditedHere && current.prompt != updated.systemPrompt,
                            promptCustomized = false,
                            hasSavedDossier = true,
                            generationError = null,
                            actionError = null,
                            notice = "已按聊天记录整理好 TA 的档案和默认说话规则。不合适的地方可以进分区修改。",
                        )
                    }
                } catch (e: CancellationException) {
                    _state.update { it.copy(busy = false, stage = "", notice = "已取消整理，原有内容没有改动。") }
                    throw e
                } catch (e: GatewayException) {
                    Log.w(TAG, "persona analysis gateway failure: kind=${e.appError.kind}")
                    _state.update {
                        it.copy(busy = false, stage = "", generationError = friendlyGenerationError(e.appError.kind))
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "persona analysis unexpected failure", e)
                    _state.update {
                        it.copy(
                            busy = false,
                            stage = "",
                            generationError = friendlyGenerationError(AppErrorKind.UNKNOWN),
                        )
                    }
                }
            }
    }

    fun cancelAnalysis() {
        analysisJob?.cancel()
        analysisJob = null
        _state.update { it.copy(busy = false, stage = "", notice = "已取消整理，原有内容没有改动。") }
    }

    fun saveDossier() {
        val current = _state.value
        if (current.busy || current.savingDossier) return
        if (current.name.isBlank()) {
            _state.update { it.copy(nameError = "名字不能为空，先给 TA 填个称呼吧。", notice = null) }
            return
        }
        _state.update { it.copy(savingDossier = true, nameError = null, actionError = null, notice = null) }
        val mergedProfile = applyListDrafts(current.profile, current.listDrafts)
        viewModelScope.launch {
            try {
                val updated = repo.saveEdits(personaId, current.name, current.relation, mergedProfile)
                if (updated == null) {
                    _state.update {
                        it.copy(
                            savingDossier = false,
                            actionError = PersonaActionError.DossierSaveFailed("找不到这个人物了，修改没有保存。"),
                        )
                    }
                    return@launch
                }
                val savedProfile = repo.profileOf(updated)
                val customizedNow = repo.isPromptCustomized(personaId)
                _state.update { now ->
                    val promptEditedHere = now.promptDirty
                    now.copy(
                        savingDossier = false,
                        name = updated.name,
                        relation = updated.relation,
                        profile = savedProfile,
                        listDrafts = listDraftsFromProfile(savedProfile),
                        savedName = updated.name,
                        savedRelation = updated.relation,
                        savedProfile = savedProfile,
                        dossierDirty = false,
                        prompt = if (promptEditedHere) now.prompt else updated.systemPrompt,
                        savedPrompt = updated.systemPrompt,
                        promptDirty = promptEditedHere && now.prompt != updated.systemPrompt,
                        promptCustomized = customizedNow,
                        hasSavedDossier = true,
                        actionError = null,
                        notice =
                            if (customizedNow) {
                                "基本资料已保存。你手写的说话规则保持原样，没有被覆盖。"
                            } else {
                                "基本资料已保存，说话规则已随资料更新，下一轮聊天生效。"
                            },
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "saveDossier failed", e)
                _state.update {
                    it.copy(
                        savingDossier = false,
                        actionError = PersonaActionError.DossierSaveFailed("保存失败了，你刚填的内容还在，可以点重试保存。"),
                    )
                }
            }
        }
    }

    fun savePrompt() {
        val current = _state.value
        if (current.busy || current.savingPrompt) return
        if (current.prompt.isBlank()) {
            _state.update { it.copy(promptError = "说话规则不能为空。想换回默认版本，可以点上方「恢复默认」。") }
            return
        }
        _state.update { it.copy(savingPrompt = true, promptError = null, actionError = null, notice = null) }
        viewModelScope.launch {
            try {
                val updated = repo.savePrompt(personaId, current.prompt)
                if (updated == null) {
                    _state.update {
                        it.copy(
                            savingPrompt = false,
                            actionError = PersonaActionError.PromptSaveFailed("找不到这个人物了，提示词没有保存。"),
                        )
                    }
                    return@launch
                }
                val matchesDefault = updated.systemPrompt == SystemPromptBuilder.build(repo.profileOf(updated), updated.name)
                if (matchesDefault) {
                    repo.markPromptCustomized(personaId, false)
                }
                val stillCustomized = repo.isPromptCustomized(personaId)
                _state.update {
                    it.copy(
                        savingPrompt = false,
                        prompt = updated.systemPrompt,
                        savedPrompt = updated.systemPrompt,
                        promptDirty = false,
                        promptCustomized = stillCustomized,
                        actionError = null,
                        notice =
                            if (stillCustomized) {
                                "说话规则已保存，下一轮聊天生效。之后修改基本资料不会覆盖它。"
                            } else {
                                "已保存默认说话规则，下一轮聊天生效。之后修改基本资料会同步更新它。"
                            },
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "savePrompt failed", e)
                _state.update {
                    it.copy(
                        savingPrompt = false,
                        actionError = PersonaActionError.PromptSaveFailed("保存失败了，你写的内容还在，可以点重试保存。"),
                    )
                }
            }
        }
    }

    /**
     * Rebuilds the default prompt text from the current in-memory dossier draft and places it in
     * the prompt editor WITHOUT saving yet. The user confirms in the dialog and taps "保存提示词".
     */
    fun applyRebuiltPromptDraft() {
        _state.update { current ->
            val effectiveProfile =
                applyListDrafts(current.profile, current.listDrafts)
                    .copy(name = current.name.trim().ifBlank { current.profile.name })
            val fallbackName = current.name.trim().ifBlank { "这位朋友" }
            val rebuilt = SystemPromptBuilder.build(effectiveProfile, fallbackName)
            current.copy(
                prompt = rebuilt,
                promptDirty = rebuilt != current.savedPrompt,
                promptError = null,
                actionError = if (current.actionError is PersonaActionError.PromptSaveFailed) null else current.actionError,
                notice =
                    if (rebuilt == current.savedPrompt) {
                        "按当前档案整理出的内容和现在已保存的一样，没有变化。"
                    } else {
                        "已按最新档案整理到下方输入框，点底部「保存提示词」后生效。"
                    },
            )
        }
    }

    /** Kept for callers used to the old name; edits the draft rather than overwriting blindly. */
    fun restoreBuiltPrompt() {
        applyRebuiltPromptDraft()
    }

    fun revertPromptToSaved() {
        _state.update {
            it.copy(
                prompt = it.savedPrompt,
                promptDirty = false,
                promptError = null,
                actionError = if (it.actionError is PersonaActionError.PromptSaveFailed) null else it.actionError,
                notice = null,
            )
        }
    }

    // ---------------- Memories ----------------

    fun onNewMemoryTextChange(value: String) {
        _state.update { it.copy(newMemoryText = value, memoryError = null) }
    }

    fun requestAddMemory() {
        if (!state.value.memoryAvailable) return
        _state.update { it.copy(showAddMemory = true, newMemoryText = "", memoryError = null) }
    }

    fun dismissAddMemory() {
        _state.update { it.copy(showAddMemory = false, newMemoryText = "", memoryError = null) }
    }

    fun confirmAddMemory() {
        val memories = memoryRepo ?: return
        val text = _state.value.newMemoryText.trim()
        if (text.isEmpty()) {
            _state.update { it.copy(memoryError = "先写一句想记住的内容吧。") }
            return
        }
        if (_state.value.addingMemory) return
        _state.update { it.copy(addingMemory = true, memoryError = null) }
        viewModelScope.launch {
            try {
                memories.add(
                    text = text,
                    category = "general",
                    scope = MemoryScope.PERSONA,
                    personaId = personaId,
                )
                _state.update {
                    it.copy(showAddMemory = false, newMemoryText = "", addingMemory = false, memoryError = null)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "addMemory failed", e)
                _state.update { it.copy(addingMemory = false, memoryError = "这条记忆没存上，点确定再试一次。") }
            }
        }
    }

    fun toggleMemory(
        item: MemoryItem,
        enabled: Boolean,
    ) {
        val memories = memoryRepo ?: return
        viewModelScope.launch {
            try {
                memories.setEnabled(item, enabled)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "toggleMemory failed", e)
                _state.update { it.copy(memoryError = "没能更新开关状态，请稍后再试。") }
            }
        }
    }

    fun requestDeleteMemory(item: MemoryItem) {
        _state.update { it.copy(memoryPendingDelete = item) }
    }

    fun dismissDeleteMemory() {
        _state.update { it.copy(memoryPendingDelete = null) }
    }

    fun confirmDeleteMemory() {
        val memories = memoryRepo ?: return
        val target = _state.value.memoryPendingDelete ?: return
        _state.update { it.copy(memoryPendingDelete = null) }
        viewModelScope.launch {
            try {
                memories.delete(target.id)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "deleteMemory failed", e)
                _state.update { it.copy(memoryError = "删除这条记忆没成功，请稍后再试。") }
            }
        }
    }

    // ---------------- Delete persona ----------------

    fun requestDelete() {
        _state.update { it.copy(showDeleteConfirm = true) }
    }

    fun dismissDelete() {
        if (_state.value.deleting) return
        _state.update { it.copy(showDeleteConfirm = false) }
    }

    fun confirmDelete() {
        if (_state.value.deleting) return
        _state.update { it.copy(deleting = true) }
        viewModelScope.launch {
            try {
                cascadeDeleter.deletePersona(personaId)
                repo.clearPromptCustomization(personaId)
                _state.update { it.copy(showDeleteConfirm = false, deleting = false, deleted = true) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "deletePersona failed", e)
                _state.update {
                    it.copy(
                        showDeleteConfirm = false,
                        deleting = false,
                        actionError = PersonaActionError.General("没能删除这个人物。请稍后再试一次。"),
                    )
                }
            }
        }
    }

    private fun humanizeStage(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return "正在整理…"
        return if (trimmed.all { it.code < 128 }) "正在整理聊天记录…" else trimmed
    }

    private companion object {
        const val TAG = "PersonaDetailVM"
    }
}
