package app.rujiu.android.group.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.rujiu.android.AppContainer
import app.rujiu.android.core.model.Persona
import app.rujiu.android.group.data.GroupRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class GroupCreateUiState(
    val loading: Boolean = true,
    val personas: List<Persona> = emptyList(),
    val selectedIds: Set<String> = emptySet(),
    val title: String = "",
    val scene: String = "",
    val busy: Boolean = false,
    val error: String? = null,
    val createdChatId: String? = null,
) {
    val titleLengthError: String?
        get() = GroupUiLogic.lengthError(title, GroupCreateViewModel.MAX_TITLE_LENGTH)

    val sceneLengthError: String?
        get() = GroupUiLogic.lengthError(scene, GroupCreateViewModel.MAX_SCENE_LENGTH)

    val canSubmit: Boolean
        get() =
            GroupUiLogic.canSubmitCreate(
                title = title,
                scene = scene,
                selectedCount = selectedIds.size,
                busy = busy,
            )
}

class GroupCreateViewModel(
    private val container: AppContainer,
) : ViewModel() {
    private val repository = GroupRepository(container.database.rujiuDao())
    private val _state = MutableStateFlow(GroupCreateUiState())
    val state: StateFlow<GroupCreateUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            container.personaRepository
                .observePersonas()
                .catch { throwable ->
                    _state.update { it.copy(loading = false, error = throwable.message ?: "读取人物失败。") }
                }.collect { list ->
                    _state.update { current ->
                        current.copy(
                            loading = false,
                            personas = list.sortedBy { it.name },
                            selectedIds = current.selectedIds.intersect(list.map { it.id }.toSet()),
                        )
                    }
                }
        }
    }

    /** Called when entering the create page so a reused ViewModel never carries stale completion. */
    fun initForNew() {
        if (!_state.value.busy) resetForm()
    }

    fun resetForm() {
        _state.update {
            it.copy(
                selectedIds = emptySet(),
                title = "",
                scene = "",
                busy = false,
                error = null,
                createdChatId = null,
            )
        }
    }

    /** Must be called once navigation consumes [GroupCreateUiState.createdChatId]. */
    fun consumeCreatedChat() {
        resetForm()
    }

    fun onTitleChange(value: String) {
        // Always forward raw text so CJK IME composing candidates are never swallowed.
        _state.update { it.copy(title = value, error = null) }
    }

    fun onSceneChange(value: String) {
        _state.update { it.copy(scene = value, error = null) }
    }

    fun togglePersona(id: String) {
        if (_state.value.busy) return
        _state.update { current ->
            val selected = if (id in current.selectedIds) current.selectedIds - id else current.selectedIds + id
            current.copy(selectedIds = selected, error = null)
        }
    }

    fun submit() {
        val current = _state.value
        if (current.busy || current.createdChatId != null) return
        GroupUiLogic.titleError(current.title, MAX_TITLE_LENGTH)?.let { message ->
            _state.update { it.copy(error = message) }
            return
        }
        current.sceneLengthError?.let { message ->
            _state.update { it.copy(error = message) }
            return
        }
        if (current.selectedIds.size < 2) {
            _state.update { it.copy(error = "至少选择两位人物，才能组成一个群。") }
            return
        }
        _state.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            try {
                val chat =
                    repository.createGroup(
                        title = current.title.trim(),
                        scene = current.scene.trim().takeIf { it.isNotBlank() },
                        memberIds = current.selectedIds.toList(),
                    )
                _state.update { it.copy(busy = false, createdChatId = chat.id) }
            } catch (e: IllegalArgumentException) {
                _state.update { it.copy(busy = false, error = e.message ?: "没能创建这个群。") }
            } catch (e: Exception) {
                _state.update { it.copy(busy = false, error = "没能创建这个群。请稍后再试。") }
            }
        }
    }

    companion object {
        const val MAX_TITLE_LENGTH = 40
        const val MAX_SCENE_LENGTH = 600
    }
}
