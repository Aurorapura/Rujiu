package app.rujiu.android.privacy.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.rujiu.android.AppContainer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class PrivacyUiState(
    val hasApiKey: Boolean = false,
    val working: Boolean = false,
    val notice: String? = null,
    val error: String? = null,
    val cleared: Boolean = false,
    val wipeFailed: Boolean = false,
    val busyConflict: Boolean = false,
)

class PrivacyViewModel(
    private val container: AppContainer,
) : ViewModel() {
    private val _state = MutableStateFlow(PrivacyUiState(hasApiKey = container.settingsRepository.config.value.hasKey))
    val state: StateFlow<PrivacyUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            container.settingsRepository.config.collect { config ->
                _state.update { it.copy(hasApiKey = config.hasKey) }
            }
        }
    }

    fun clearApiKey() {
        if (_state.value.working) return
        if (!_state.value.hasApiKey) {
            _state.update { it.copy(notice = "当前还没有保存密钥。", error = null) }
            return
        }
        try {
            container.settingsRepository.clearApiKey()
            _state.update {
                it.copy(
                    notice = "已移除这台设备上的密钥。聊天记录、人物和记忆都还在，下次填入密钥就能继续使用。",
                    error = null,
                )
            }
        } catch (e: Exception) {
            _state.update { it.copy(error = "没能移除密钥，请稍后再试一次。", notice = null) }
        }
    }

    fun dismissError() {
        if (_state.value.working) return
        _state.update { it.copy(error = null, wipeFailed = false, busyConflict = false) }
    }

    fun clearAll() {
        if (_state.value.working || _state.value.cleared) return
        _state.update {
            it.copy(working = true, notice = null, error = null, wipeFailed = false, busyConflict = false)
        }
        viewModelScope.launch {
            try {
                val outcome = container.dataWiper.clearAllDetailed()
                when {
                    !outcome.started -> {
                        _state.update {
                            it.copy(
                                working = false,
                                busyConflict = true,
                                error = "清理已经在进行了，请稍候。",
                            )
                        }
                    }

                    outcome.succeeded -> {
                        _state.update { it.copy(working = false, cleared = true) }
                    }

                    else -> {
                        _state.update {
                            it.copy(
                                working = false,
                                wipeFailed = true,
                                error = "大部分内容已经清掉了，但有一小部分没能删干净。已删除的数据不会恢复，请点「重试清理」把剩下的部分清完。",
                            )
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        working = false,
                        wipeFailed = true,
                        error = "清理过程中断了一下。已经删掉的部分不会恢复，请点「重试清理」继续把剩下的清干净。",
                    )
                }
            }
        }
    }
}
