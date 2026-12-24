@file:Suppress("ktlint:standard:function-naming")

package app.rujiu.android.onboarding

import androidx.compose.runtime.Composable
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.rujiu.android.AppContainer

/** Creates the connection ViewModel for one route without leaking it into the app graph. */
@Composable
fun ConnectModelRoute(
    container: AppContainer,
    key: String,
    onContinue: () -> Unit,
    onSkip: (() -> Unit)? = null,
    onBack: (() -> Unit)? = null,
    heading: String = "连接你的模型",
) {
    val viewModel: ConnectModelViewModel =
        viewModel(
            key = key,
            factory =
                viewModelFactory {
                    initializer {
                        ConnectModelViewModel(
                            settings = container.settingsRepository,
                            gateway = container.gatewayClient,
                            urlPolicy = container.urlPolicy,
                        )
                    }
                },
        )
    ConnectModelScreen(
        viewModel = viewModel,
        onContinue = onContinue,
        onSkip = onSkip,
        onBack = onBack,
        heading = heading,
    )
}
