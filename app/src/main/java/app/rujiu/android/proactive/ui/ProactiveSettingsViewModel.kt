package app.rujiu.android.proactive.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.rujiu.android.AppContainer
import app.rujiu.android.core.model.Chat
import app.rujiu.android.core.model.ChatKind
import app.rujiu.android.proactive.ProactiveChatSettings
import app.rujiu.android.proactive.ProactiveFrequency
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

data class ProactiveChatItem(
    val chat: Chat,
    val settings: ProactiveChatSettings,
    val paused: Boolean = false,
) {
    val isGroup: Boolean get() = chat.kind == ChatKind.GROUP
}

data class ProactiveSettingsUiState(
    val loading: Boolean = true,
    val globalEnabled: Boolean = false,
    val items: List<ProactiveChatItem> = emptyList(),
    val busyChatId: String? = null,
    val error: String? = null,
    val notice: String? = null,
    val hasApiKey: Boolean = true,
)

class ProactiveSettingsViewModel(
    private val container: AppContainer,
) : ViewModel() {
    private val repository = container.proactiveRepository
    private val dao = container.database.rujiuDao()
    private val _state = MutableStateFlow(ProactiveSettingsUiState())
    val state: StateFlow<ProactiveSettingsUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            combine(
                repository.globalEnabled,
                repository.stateRevision,
                container.settingsRepository.config,
                dao.observeChats(),
            ) { enabled, _, config, chats ->
                ProactiveSlice(enabled, config.hasKey, chats)
            }.collect { slice ->
                _state.value =
                    _state.value.copy(
                        loading = false,
                        globalEnabled = slice.globalEnabled,
                        hasApiKey = slice.hasApiKey,
                        items =
                            slice.chats.map { chat ->
                                ProactiveChatItem(
                                    chat = chat,
                                    settings = repository.settingsFor(chat),
                                    paused = repository.stateFor(chat.id).paused,
                                )
                            },
                    )
            }
        }
    }

    private data class ProactiveSlice(
        val globalEnabled: Boolean,
        val hasApiKey: Boolean,
        val chats: List<Chat>,
    )

    fun clearNotice() {
        _state.value = _state.value.copy(notice = null)
    }

    fun setGlobalEnabled(enabled: Boolean) {
        repository.setGlobalEnabled(enabled)
        viewModelScope.launch {
            runCatching { container.proactiveScheduler.refreshAll() }
                .onSuccess { _state.value = _state.value.copy(notice = "已保存", error = null) }
                .onFailure { _state.value = _state.value.copy(error = "暂时没能更新提醒安排，请稍后再试一次。") }
        }
    }

    fun setChatEnabled(
        chatId: String,
        enabled: Boolean,
    ) {
        update(chatId, savedMessage = "已保存") { it.copy(enabled = enabled) }
    }

    fun setFrequency(
        chatId: String,
        frequency: ProactiveFrequency,
    ) {
        update(chatId, savedMessage = "已保存") { it.copy(frequency = frequency) }
    }

    fun saveWindow(
        chatId: String,
        start: String,
        end: String,
    ) {
        update(chatId, savedMessage = "已保存") { it.copy(windowStart = start.trim(), windowEnd = end.trim()) }
    }

    fun resumeChat(chatId: String) {
        viewModelScope.launch {
            runCatching {
                repository.resumeChat(chatId)
                container.proactiveScheduler.schedule(chatId)
            }.onSuccess { _state.value = _state.value.copy(notice = "已恢复，TA 会继续在合适的时候来找你", error = null) }
                .onFailure { _state.value = _state.value.copy(error = "恢复时出了点问题，请再试一次。") }
        }
    }

    private fun update(
        chatId: String,
        savedMessage: String,
        change: (ProactiveChatSettings) -> ProactiveChatSettings,
    ) {
        viewModelScope.launch {
            _state.value = _state.value.copy(busyChatId = chatId, error = null)
            try {
                val chat = dao.getChat(chatId) ?: return@launch
                repository.saveSettings(chatId, change(repository.settingsFor(chat)))
                container.proactiveScheduler.schedule(chatId)
                _state.value = _state.value.copy(notice = savedMessage)
            } catch (e: IllegalArgumentException) {
                _state.value = _state.value.copy(error = "保存没有成功，请重新选择时间和频率。")
            } catch (e: Exception) {
                _state.value = _state.value.copy(error = "保存时出了点问题，请再试一次。")
            } finally {
                _state.value = _state.value.copy(busyChatId = null)
            }
        }
    }
}
