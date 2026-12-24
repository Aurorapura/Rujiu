package app.rujiu.android.startup

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.rujiu.android.onboarding.OnboardingSnapshot
import app.rujiu.android.onboarding.OnboardingStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface AppStartupState {
    data object Loading : AppStartupState

    data object Onboarding : AppStartupState

    data object ConnectModel : AppStartupState

    data object Main : AppStartupState

    data class Error(
        val message: String,
    ) : AppStartupState
}

/**
 * The root state machine: Loading -> Onboarding -> ConnectModel -> Main.
 * A read failure is an explicit Error with a retry; it is never mistaken for a brand-new install.
 */
class StartupViewModel(
    private val onboardingStore: OnboardingStore,
) : ViewModel() {
    private val _state = MutableStateFlow<AppStartupState>(AppStartupState.Loading)
    val state: StateFlow<AppStartupState> = _state.asStateFlow()

    private var stateJob: Job? = null

    init {
        reload()
    }

    fun retry() = reload()

    fun acknowledgeNotice() {
        if (_state.value != AppStartupState.Onboarding) return
        stateJob?.cancel()
        stateJob =
            viewModelScope.launch {
                _state.value = AppStartupState.Loading
                try {
                    onboardingStore.acknowledgeNotice()
                    _state.value = AppStartupState.ConnectModel
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    _state.value = AppStartupState.Error("没能记下你的确认，请再试一次。")
                }
            }
    }

    fun finishConnectStep() {
        if (_state.value != AppStartupState.ConnectModel) return
        stateJob?.cancel()
        stateJob =
            viewModelScope.launch {
                _state.value = AppStartupState.Loading
                try {
                    onboardingStore.markConnectStepSeen()
                    _state.value = AppStartupState.Main
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    _state.value = AppStartupState.Error("没能保存这一步，请再试一次。")
                }
            }
    }

    private fun reload() {
        stateJob?.cancel()
        stateJob =
            viewModelScope.launch {
                _state.value = AppStartupState.Loading
                try {
                    _state.value = resolve(onboardingStore.snapshot())
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    _state.value = AppStartupState.Error("读取首次启动状态失败。请检查存储空间后重试。")
                }
            }
    }

    private fun resolve(snapshot: OnboardingSnapshot): AppStartupState =
        when {
            !snapshot.noticeAcknowledged -> AppStartupState.Onboarding
            !snapshot.connectStepSeen -> AppStartupState.ConnectModel
            else -> AppStartupState.Main
        }
}
