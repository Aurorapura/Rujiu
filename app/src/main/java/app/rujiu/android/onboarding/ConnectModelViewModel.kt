package app.rujiu.android.onboarding

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.rujiu.android.gateway.ConnectionTestResult
import app.rujiu.android.gateway.ContextWindowBudget
import app.rujiu.android.gateway.GatewayClient
import app.rujiu.android.gateway.GatewayConfig
import app.rujiu.android.gateway.GatewaySettingsRepository
import app.rujiu.android.privacy.SecretStoreException
import app.rujiu.android.privacy.UrlPolicy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

enum class ConnectBusyAction {
    TEST,
    SAVE,
}

data class ConnectModelUiState(
    val baseUrl: String = GatewaySettingsRepository.DEFAULT_BASE_URL,
    val model: String = GatewaySettingsRepository.DEFAULT_MODEL,
    val apiKeyInput: String = "",
    val hasSavedKey: Boolean = false,
    val busyAction: ConnectBusyAction? = null,
    val contextBudget: ContextWindowBudget = ContextWindowBudget.DEFAULT,
    val testResult: ConnectionTestResult? = null,
    val actionError: String? = null,
) {
    val busy: Boolean get() = busyAction != null
}

/**
 * Owns the model connection form for both the first-run tour and later settings.
 * Only one action runs at a time, and error text never leaks developer jargon.
 */
class ConnectModelViewModel(
    private val settings: GatewaySettingsRepository,
    private val gateway: GatewayClient,
    private val urlPolicy: UrlPolicy,
) : ViewModel() {
    private val initial = settings.config.value
    private val _state =
        MutableStateFlow(
            ConnectModelUiState(
                baseUrl = initial.baseUrl,
                model = initial.model,
                hasSavedKey = initial.hasKey,
                contextBudget = settings.contextWindowBudget.value,
            ),
        )
    val state: StateFlow<ConnectModelUiState> = _state.asStateFlow()

    fun onBaseUrlChange(value: String) {
        _state.value = _state.value.copy(baseUrl = value, actionError = null, testResult = null)
    }

    fun onModelChange(value: String) {
        _state.value = _state.value.copy(model = value, actionError = null, testResult = null)
    }

    fun onApiKeyChange(value: String) {
        // API keys are usually pasted; strip accidental line breaks but preserve the rest.
        _state.value =
            _state.value.copy(
                apiKeyInput = value.replace("\n", "").replace("\r", ""),
                actionError = null,
                testResult = null,
            )
    }

    fun selectBudget(budget: ContextWindowBudget) {
        settings.setContextWindowBudget(budget)
        _state.value = _state.value.copy(contextBudget = budget)
    }

    fun testConnection() {
        val current = _state.value
        if (current.busy) return
        val normalized =
            urlPolicy.normalizeBaseUrl(current.baseUrl)
                ?: run {
                    _state.value = current.copy(actionError = URL_FORMAT_ERROR, testResult = null)
                    return
                }
        val model = current.model.trim()
        if (model.isEmpty()) {
            _state.value = current.copy(actionError = "请填写模型名称。", testResult = null)
            return
        }
        val key = current.apiKeyInput.trim().ifEmpty { settings.apiKey().orEmpty() }
        if (key.isBlank()) {
            _state.value = current.copy(actionError = "还没填密钥。填入 API 密钥就能测试连接。", testResult = null)
            return
        }
        _state.value = current.copy(busyAction = ConnectBusyAction.TEST, actionError = null, testResult = null)
        viewModelScope.launch {
            try {
                val config = GatewayConfig(normalized, model, true)
                val result = gateway.testConnection(config, key)
                _state.value =
                    _state.value.copy(
                        busyAction = null,
                        testResult = if (result.ok) result else result.copy(suggestion = humanize(result.suggestion, result.message)),
                    )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.value =
                    _state.value.copy(
                        busyAction = null,
                        actionError = "测试连接没能完成，请检查网络后稍后再试。",
                    )
            }
        }
    }

    /** Validates and saves the connection. First-run callers pass [allowSkipHint] = true. */
    fun saveAndContinue(
        onSaved: () -> Unit,
        allowSkipHint: Boolean = false,
    ) {
        val current = _state.value
        if (current.busy) return
        val normalized =
            urlPolicy.normalizeBaseUrl(current.baseUrl)
                ?: run {
                    _state.value = current.copy(actionError = URL_FORMAT_ERROR)
                    return
                }
        val model = current.model.trim()
        if (model.isEmpty()) {
            _state.value = current.copy(actionError = "请填写模型名称。")
            return
        }
        val key = current.apiKeyInput.trim()
        if (key.isEmpty() && !current.hasSavedKey) {
            _state.value =
                current.copy(
                    actionError =
                        if (allowSkipHint) {
                            "还没填密钥。填入 API 密钥就能开启对话；也可以先跳过，稍后再设置。"
                        } else {
                            "请先粘贴你的 API Key（密钥）。"
                        },
                )
            return
        }
        settings.setContextWindowBudget(current.contextBudget)
        _state.value = current.copy(busyAction = ConnectBusyAction.SAVE, actionError = null)
        viewModelScope.launch {
            try {
                settings.save(normalized, model, newApiKey = key.ifEmpty { null })
                _state.value =
                    _state.value.copy(
                        busyAction = null,
                        hasSavedKey = true,
                        apiKeyInput = "",
                    )
                onSaved()
            } catch (e: CancellationException) {
                throw e
            } catch (e: SecretStoreException) {
                _state.value =
                    _state.value.copy(
                        busyAction = null,
                        actionError = "密钥没能存进手机的安全空间，请稍后再试一次。",
                    )
            } catch (e: IllegalArgumentException) {
                _state.value =
                    _state.value.copy(
                        busyAction = null,
                        actionError = humanize(e.message, "请检查服务地址或模型名称有没有填错。"),
                    )
            } catch (e: Exception) {
                _state.value = _state.value.copy(busyAction = null, actionError = "没有保存成功，请稍后再试。")
            }
        }
    }

    private fun humanize(
        message: String?,
        fallback: String,
    ): String {
        if (message.isNullOrBlank()) return fallback
        val banned = listOf("base url", "openai", "keystore", "localhost", "debug", "schema", "http://", "illegal")
        if (banned.any { it in message.lowercase() }) return URL_FORMAT_ERROR.takeIf { "http" in message.lowercase() } ?: fallback
        return message
    }

    companion object {
        const val URL_FORMAT_ERROR = "服务地址需要以 https:// 开头（加密连接保护聊天隐私）"
    }
}
