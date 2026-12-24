package app.rujiu.android.group.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.rujiu.android.AppContainer
import app.rujiu.android.core.model.ChatKind
import app.rujiu.android.group.data.GroupRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class GroupMemberOption(
    val id: String,
    val name: String,
    val relation: String,
    val isAlive: Boolean,
)

data class GroupSettingsUiState(
    val loading: Boolean = true,
    val title: String = "",
    val scene: String = "",
    val isImported: Boolean = false,
    val options: List<GroupMemberOption> = emptyList(),
    val busy: Boolean = false,
    val error: String? = null,
    val saved: Boolean = false,
    val deleting: Boolean = false,
    val deleted: Boolean = false,
    val loadError: Boolean = false,
    val savedTitle: String = "",
    val savedScene: String = "",
    val savedAliveIds: Set<String> = emptySet(),
) {
    val titleLengthError: String?
        get() = GroupUiLogic.lengthError(title, GroupCreateViewModel.MAX_TITLE_LENGTH)

    val sceneLengthError: String?
        get() = GroupUiLogic.lengthError(scene, GroupCreateViewModel.MAX_SCENE_LENGTH)

    val hasChanges: Boolean
        get() =
            GroupUiLogic.isSettingsDirty(
                currentTitle = title,
                currentScene = scene,
                currentAliveIds = options.filter { it.isAlive }.map { it.id }.toSet(),
                savedTitle = savedTitle,
                savedScene = savedScene,
                savedAliveIds = savedAliveIds,
            )

    val canSave: Boolean
        get() = !busy && hasChanges && title.isNotBlank() && titleLengthError == null && sceneLengthError == null
}

class GroupSettingsViewModel(
    private val chatId: String,
    private val container: AppContainer,
) : ViewModel() {
    private val dao = container.database.rujiuDao()
    private val repository = GroupRepository(dao)
    private val _state = MutableStateFlow(GroupSettingsUiState())
    val state: StateFlow<GroupSettingsUiState> = _state.asStateFlow()
    private var loadJob: Job? = null

    init {
        load()
    }

    fun load() {
        loadJob?.cancel()
        loadJob =
            viewModelScope.launch {
                _state.update { it.copy(loading = true, loadError = false, error = null) }
                try {
                    val chat = dao.getChat(chatId)
                    if (chat == null || chat.kind != ChatKind.GROUP) {
                        _state.update { it.copy(loading = false, error = "找不到这个群聊。", loadError = true) }
                        return@launch
                    }
                    val all = dao.listPersonas().associateBy { it.id }
                    val existing = dao.members(chatId)
                    val imported = !chat.sourceTool.isNullOrBlank()
                    val alive = existing.filter { it.isAlive }.map { it.personaId }.toSet()
                    val options =
                        if (imported) {
                            existing.map { member ->
                                val persona = all[member.personaId]
                                GroupMemberOption(
                                    id = member.personaId,
                                    name = member.displayName.ifBlank { persona?.name ?: member.personaId },
                                    relation = persona?.relation.orEmpty(),
                                    isAlive = member.isAlive,
                                )
                            }
                        } else {
                            all.values.map { persona ->
                                GroupMemberOption(
                                    id = persona.id,
                                    name = persona.name,
                                    relation = persona.relation,
                                    isAlive = persona.id in alive,
                                )
                            }
                        }
                    val initialScene = chat.sceneText.orEmpty()
                    _state.update {
                        it.copy(
                            loading = false,
                            title = chat.title,
                            scene = initialScene,
                            isImported = imported,
                            options = options,
                            savedTitle = chat.title,
                            savedScene = initialScene,
                            savedAliveIds = alive,
                            saved = false,
                            error = null,
                            loadError = false,
                        )
                    }
                } catch (e: Exception) {
                    _state.update { it.copy(loading = false, error = "读取群设置失败，请点重试。", loadError = true) }
                }
            }
    }

    fun onTitleChange(value: String) {
        _state.update { it.copy(title = value, error = null, saved = false) }
    }

    fun onSceneChange(value: String) {
        _state.update { it.copy(scene = value, error = null, saved = false) }
    }

    fun toggleMember(id: String) {
        if (_state.value.busy) return
        _state.update { current ->
            current.copy(
                options =
                    current.options.map { option ->
                        if (option.id == id) option.copy(isAlive = !option.isAlive) else option
                    },
                error = null,
                saved = false,
            )
        }
    }

    fun consumeSaved() {
        if (_state.value.saved) _state.update { it.copy(saved = false) }
    }

    fun save() {
        val current = _state.value
        if (!current.canSave) return
        val alive =
            current.options
                .filter { it.isAlive }
                .map { it.id }
                .toSet()
        if (current.isImported && alive.isEmpty()) {
            _state.update { it.copy(error = "至少保留一位可以发言的成员。") }
            return
        }
        if (!current.isImported && alive.size < 2) {
            _state.update { it.copy(error = "自建群至少保留两位人物。") }
            return
        }
        _state.update { it.copy(busy = true, error = null, saved = false) }
        viewModelScope.launch {
            try {
                val cleanTitle = current.title.trim()
                val cleanScene = current.scene.trim()
                repository.updateGroup(chatId, cleanTitle, cleanScene.takeIf { it.isNotBlank() }, alive)
                // Stay on this page, reset baseline so 「保存」 dims again, and show a light confirmation.
                _state.update {
                    it.copy(
                        busy = false,
                        saved = true,
                        title = cleanTitle,
                        scene = cleanScene,
                        savedTitle = cleanTitle,
                        savedScene = cleanScene,
                        savedAliveIds = alive,
                    )
                }
            } catch (e: IllegalArgumentException) {
                _state.update { it.copy(busy = false, saved = false, error = e.message ?: "没能保存群设置。") }
            } catch (e: Exception) {
                _state.update { it.copy(busy = false, saved = false, error = "没能保存群设置。请稍后再试。") }
            }
        }
    }

    fun deleteGroup() {
        val current = _state.value
        if (current.busy || current.deleting || current.deleted) return
        _state.update { it.copy(deleting = true, error = null) }
        viewModelScope.launch {
            try {
                container.cascadeDeleter.deleteChat(chatId)
                _state.update { it.copy(deleting = false, deleted = true) }
            } catch (e: Exception) {
                _state.update { it.copy(deleting = false, error = "没能删除这个群聊。请稍后再试。") }
            }
        }
    }
}
