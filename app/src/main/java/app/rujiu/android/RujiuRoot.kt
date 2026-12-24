@file:Suppress("ktlint:standard:function-naming")

package app.rujiu.android

import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.rujiu.android.core.crash.CrashRecoveryDecision
import app.rujiu.android.core.crash.CrashRecoveryPolicy
import app.rujiu.android.design.components.RujiuErrorState
import app.rujiu.android.design.components.RujiuLoadingState
import app.rujiu.android.design.theme.LocalRujiuColors
import app.rujiu.android.design.theme.RujiuTheme
import app.rujiu.android.design.tokens.RujiuSpacing
import app.rujiu.android.onboarding.ConnectModelRoute
import app.rujiu.android.onboarding.OnboardingScreen
import app.rujiu.android.recovery.ui.CrashRecoveryScreen
import app.rujiu.android.shell.MainShell
import app.rujiu.android.startup.AppStartupState
import app.rujiu.android.startup.StartupViewModel

/** The app's single root: theme -> crash recovery gate -> startup state machine -> shell. */
@Composable
fun RujiuRoot(container: AppContainer) {
    val startup: StartupViewModel =
        viewModel(
            key = "startup",
            factory =
                viewModelFactory {
                    initializer { StartupViewModel(container.onboardingStore) }
                },
        )
    val state by startup.state.collectAsStateWithLifecycle()
    val resetEpoch by container.resetEpoch.collectAsStateWithLifecycle()
    val activity = LocalActivity.current as? ComponentActivity
    var clearedEpoch by remember { mutableIntStateOf(resetEpoch) }
    LaunchedEffect(resetEpoch) {
        if (resetEpoch != clearedEpoch) {
            clearedEpoch = resetEpoch
            // A clear-all must also stop every ViewModel job (generation, import, worker UI) and
            // drop all stale route/view state. The root recreates StartupViewModel on the next
            // composition, which reads the freshly reset OnboardingStore and shows Onboarding.
            activity?.viewModelStore?.clear()
        }
    }
    // The crash record is a tiny local file. Read it once before first paint so the recovery page
    // always comes ahead of onboarding and the main shell. CrashRecordStore.read() never throws:
    // a missing, corrupt or unreadable record simply yields "continue normally".
    var recovery by remember { mutableStateOf(CrashRecoveryPolicy.decide(container.crashStore)) }
    RujiuTheme {
        // One opaque, theme-aware backdrop for the whole edge-to-edge window. Every route
        // (recovery, onboarding, connect-model, shell and its sub-pages) is painted on top of
        // this, so a screen that does not draw its own background can never expose the light
        // window backdrop while dark-theme text is on screen. It covers the status-bar inset
        // too, which is what makes the system bar icons legible in both modes.
        val rootColors = LocalRujiuColors.current
        Box(modifier = Modifier.fillMaxSize().background(rootColors.surface)) {
            when (val gate = recovery) {
                is CrashRecoveryDecision.Show -> {
                    // Back must never silently bypass recovery. Only "重新进入如旧" consumes the record.
                    BackHandler(enabled = true) { /* stay on the recovery page */ }
                    CrashRecoveryScreen(
                        record = gate.record,
                        onContinue = {
                            // Best effort: even if deletion fails we do not trap the user on this page;
                            // the same record would simply be offered again on the next launch.
                            container.crashStore.consume()
                            recovery = CrashRecoveryDecision.Continue
                        },
                    )
                }

                CrashRecoveryDecision.Continue -> {
                    when (val current = state) {
                        AppStartupState.Loading -> {
                            Box(
                                Modifier.fillMaxSize().statusBarsPadding().padding(RujiuSpacing.xl),
                                contentAlignment = Alignment.Center,
                            ) {
                                RujiuLoadingState(message = "正在打开如旧…")
                            }
                        }

                        is AppStartupState.Error -> {
                            Box(
                                Modifier
                                    .fillMaxSize()
                                    .statusBarsPadding()
                                    .padding(RujiuSpacing.screenGutter),
                                contentAlignment = Alignment.Center,
                            ) {
                                RujiuErrorState(
                                    title = "没能打开如旧",
                                    message = "读取手机里的设置时遇到了一点问题。请点「重试」；如果还是打不开，请重启手机后再试。",
                                    onRetry = startup::retry,
                                )
                            }
                        }

                        AppStartupState.Onboarding -> {
                            OnboardingScreen(onAcknowledge = startup::acknowledgeNotice)
                        }

                        AppStartupState.ConnectModel -> {
                            var showDisclaimerAgain by remember { mutableStateOf(false) }
                            val backToDisclaimer = { showDisclaimerAgain = true }
                            if (showDisclaimerAgain) {
                                BackHandler(onBack = { showDisclaimerAgain = false })
                                OnboardingScreen(
                                    onAcknowledge = {
                                        showDisclaimerAgain = false
                                        startup.acknowledgeNotice()
                                    },
                                )
                            } else {
                                BackHandler(onBack = backToDisclaimer)
                                ConnectModelRoute(
                                    container = container,
                                    key = "connect_model_onboarding",
                                    onContinue = startup::finishConnectStep,
                                    onSkip = startup::finishConnectStep,
                                    onBack = backToDisclaimer,
                                )
                            }
                        }

                        AppStartupState.Main -> {
                            LaunchedEffect(Unit) { container.proactiveScheduler.refreshAll() }
                            MainShell(container)
                        }
                    }
                }
            }
        }
    }
}
