@file:Suppress("ktlint:standard:function-naming")

package app.rujiu.android.proactive.ui

import android.Manifest
import android.app.Activity
import android.app.TimePickerDialog
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.rujiu.android.AppContainer
import app.rujiu.android.design.components.NoticeTone
import app.rujiu.android.design.components.RujiuButton
import app.rujiu.android.design.components.RujiuButtonStyle
import app.rujiu.android.design.components.RujiuCard
import app.rujiu.android.design.components.RujiuEmptyState
import app.rujiu.android.design.components.RujiuHeader
import app.rujiu.android.design.components.RujiuLoadingState
import app.rujiu.android.design.components.RujiuNotice
import app.rujiu.android.design.components.RujiuSectionHeader
import app.rujiu.android.design.components.RujiuSegmentedControl
import app.rujiu.android.design.components.RujiuSwitch
import app.rujiu.android.design.theme.LocalRujiuColors
import app.rujiu.android.design.theme.RujiuType
import app.rujiu.android.design.tokens.RujiuRadii
import app.rujiu.android.design.tokens.RujiuSpacing
import app.rujiu.android.proactive.ProactiveFrequency
import kotlinx.coroutines.delay
import java.util.Locale

@Composable
fun ProactiveSettingsRoute(
    container: AppContainer,
    onBack: () -> Unit,
    onOpenConnect: (() -> Unit)? = null,
    onImport: (() -> Unit)? = null,
) {
    val viewModel: ProactiveSettingsViewModel =
        viewModel(
            key = "proactive_settings",
            factory =
                viewModelFactory {
                    initializer { ProactiveSettingsViewModel(container) }
                },
        )
    val state by viewModel.state.collectAsStateWithLifecycle()
    ProactiveSettingsScreen(
        state = state,
        onBack = onBack,
        onGlobalChange = viewModel::setGlobalEnabled,
        onChatToggle = viewModel::setChatEnabled,
        onFrequency = viewModel::setFrequency,
        onWindowSave = viewModel::saveWindow,
        onResumeChat = viewModel::resumeChat,
        onClearNotice = viewModel::clearNotice,
        onOpenConnect = onOpenConnect,
        onImport = onImport,
    )
}

@Composable
fun ProactiveSettingsScreen(
    state: ProactiveSettingsUiState,
    onBack: () -> Unit,
    onGlobalChange: (Boolean) -> Unit,
    onChatToggle: (String, Boolean) -> Unit,
    onFrequency: (String, ProactiveFrequency) -> Unit,
    onWindowSave: (String, String, String) -> Unit,
    onResumeChat: (String) -> Unit = {},
    onClearNotice: () -> Unit = {},
    onOpenConnect: (() -> Unit)? = null,
    onImport: (() -> Unit)? = null,
) {
    val colors = LocalRujiuColors.current
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var notificationsEnabled by remember { mutableStateOf(NotificationManagerCompat.from(context).areNotificationsEnabled()) }
    var permissionRequested by remember { mutableStateOf(false) }
    var localNotice by remember { mutableStateOf<String?>(null) }

    DisposableEffect(lifecycleOwner) {
        val observer =
            LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_RESUME) {
                    notificationsEnabled = NotificationManagerCompat.from(context).areNotificationsEnabled()
                }
            }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val permissionLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
            permissionRequested = true
            notificationsEnabled = NotificationManagerCompat.from(context).areNotificationsEnabled()
        }

    LaunchedEffect(state.notice) {
        if (state.notice != null) {
            delay(2000)
            onClearNotice()
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(colors.surface)
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = RujiuSpacing.screenGutter)
            .padding(bottom = RujiuSpacing.xl),
    ) {
        RujiuHeader(
            title = "主动消息",
            subtitle = "像想起一个人那样，偶尔先说一句",
            onBack = onBack,
        )
        Spacer(Modifier.height(RujiuSpacing.md))
        RujiuCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("允许如旧主动来找你", style = RujiuType.headline, color = colors.label)
                    Spacer(Modifier.height(RujiuSpacing.xs))
                    Text(
                        "默认关闭。开启后，在你设置的活跃时段内偶尔发来消息，不保证一定发。",
                        style = RujiuType.subhead,
                        color = colors.labelSecondary,
                    )
                }
                Spacer(Modifier.width(RujiuSpacing.md))
                RujiuSwitch(
                    checked = state.globalEnabled,
                    onCheckedChange = { enabled ->
                        localNotice = null
                        onGlobalChange(enabled)
                    },
                    contentDescription = "主动消息主开关",
                )
            }
        }
        Spacer(Modifier.height(RujiuSpacing.md))
        Text(
            text = "TA 不会频繁打扰你：两次主动找你之间至少隔一小时，半夜和静音时不发。如果你连续两次都没回 TA，TA 会先停下来等你。",
            style = RujiuType.footnote,
            color = colors.labelSecondary,
        )

        if (!notificationsEnabled) {
            Spacer(Modifier.height(RujiuSpacing.md))
            RujiuNotice(
                "系统通知还没允许。主动消息仍会出现在聊天里，但通知栏不会提醒你。",
                tone = NoticeTone.Warning,
            )
            Spacer(Modifier.height(RujiuSpacing.sm))
            val canShowSystemPrompt =
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    run {
                        val activity = context.findActivity()
                        activity != null &&
                            ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.POST_NOTIFICATIONS)
                    }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && (canShowSystemPrompt || !permissionRequested)) {
                RujiuButton(
                    text = "允许通知",
                    onClick = {
                        permissionRequested = true
                        permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    },
                    style = RujiuButtonStyle.Tinted,
                )
            } else {
                RujiuButton(
                    text = "去系统设置开启",
                    onClick = { context.startActivity(notificationSettingsIntent(context.packageName)) },
                    style = RujiuButtonStyle.Tinted,
                )
            }
        }

        if (!state.hasApiKey) {
            Spacer(Modifier.height(RujiuSpacing.md))
            RujiuNotice("还没有连接模型，主动消息暂时发不出来。先去填入密钥吧。", tone = NoticeTone.Warning)
            if (onOpenConnect != null) {
                Spacer(Modifier.height(RujiuSpacing.sm))
                RujiuButton(
                    text = "去连接模型",
                    onClick = onOpenConnect,
                    style = RujiuButtonStyle.Tinted,
                )
            }
        }

        state.error?.let { message ->
            Spacer(Modifier.height(RujiuSpacing.md))
            RujiuNotice(message, tone = NoticeTone.Warning)
        }
        val feedback = localNotice ?: state.notice
        if (feedback != null) {
            Spacer(Modifier.height(RujiuSpacing.md))
            RujiuNotice(feedback, tone = NoticeTone.Success)
        }

        RujiuSectionHeader("会话")
        when {
            state.loading -> {
                RujiuLoadingState(message = "正在读取主动消息设置…")
            }

            state.items.isEmpty() -> {
                RujiuEmptyState(
                    title = "还没有可以主动找你的聊天",
                    message = "先导入一段聊天记录，或回到消息页新建一段对话，再回来设置。",
                    actionLabel = if (onImport != null) "去导入聊天记录" else null,
                    onAction = onImport,
                )
            }

            else -> {
                state.items.forEach { item ->
                    ProactiveChatCard(
                        item = item,
                        globalEnabled = state.globalEnabled,
                        busy = state.busyChatId == item.chat.id,
                        onToggle = { enabled ->
                            if (enabled && !state.globalEnabled) {
                                localNotice = "请先打开最上面的「允许如旧主动来找你」总开关，再开启这个会话。"
                            } else {
                                localNotice = null
                                onChatToggle(item.chat.id, enabled)
                            }
                        },
                        onFrequency = { frequency -> onFrequency(item.chat.id, frequency) },
                        onSaveWindow = { start, end -> onWindowSave(item.chat.id, start, end) },
                        onResume = { onResumeChat(item.chat.id) },
                    )
                    Spacer(Modifier.height(RujiuSpacing.md))
                }
            }
        }
    }
}

private fun showTimePicker(
    context: Context,
    initial: String,
    onPicked: (String) -> Unit,
) {
    val parts = initial.split(":")
    val hour = parts.getOrNull(0)?.toIntOrNull() ?: 9
    val minute = parts.getOrNull(1)?.toIntOrNull() ?: 0
    TimePickerDialog(
        context,
        { _, selectedHour, selectedMinute ->
            onPicked(String.format(Locale.getDefault(), "%02d:%02d", selectedHour, selectedMinute))
        },
        hour,
        minute,
        true,
    ).show()
}

@Composable
private fun ProactiveChatCard(
    item: ProactiveChatItem,
    globalEnabled: Boolean,
    busy: Boolean,
    onToggle: (Boolean) -> Unit,
    onFrequency: (ProactiveFrequency) -> Unit,
    onSaveWindow: (String, String) -> Unit,
    onResume: () -> Unit,
) {
    val colors = LocalRujiuColors.current
    val settings = item.settings
    val context = LocalContext.current

    RujiuCard(modifier = Modifier.alpha(if (globalEnabled) 1f else 0.5f)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(item.chat.title.ifBlank { "未命名聊天" }, style = RujiuType.headline, color = colors.label)
                Text(if (item.isGroup) "群聊" else "私聊", style = RujiuType.footnote, color = colors.labelSecondary)
            }
            RujiuSwitch(
                checked = settings.enabled,
                onCheckedChange = onToggle,
                enabled = !busy,
                contentDescription = "${item.chat.title}的主动消息",
            )
        }
        if (item.paused) {
            Spacer(Modifier.height(RujiuSpacing.md))
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .background(colors.warningSoft, RoundedCornerShape(RujiuRadii.small))
                        .padding(RujiuSpacing.md),
            ) {
                Text(
                    text = "休息中：TA 连续两次没收到你的回复，先不打扰你",
                    style = RujiuType.footnote,
                    color = colors.warning,
                )
                Spacer(Modifier.height(RujiuSpacing.sm))
                RujiuButton(
                    text = "现在恢复",
                    onClick = onResume,
                    style = RujiuButtonStyle.Tinted,
                )
            }
        }
        if (settings.enabled) {
            Spacer(Modifier.height(RujiuSpacing.md))
            Text("最多主动找你的次数（每天）", style = RujiuType.footnote, color = colors.labelSecondary)
            Spacer(Modifier.height(RujiuSpacing.sm))
            RujiuSegmentedControl(
                options = listOf("少（1条）", "适中（3条）", "多（6条）"),
                selectedIndex = settings.frequency.ordinal.coerceIn(0, 2),
                onSelect = { index -> onFrequency(ProactiveFrequency.entries[index]) },
            )
            Spacer(Modifier.height(RujiuSpacing.md))
            Row(horizontalArrangement = Arrangement.spacedBy(RujiuSpacing.sm)) {
                RujiuButton(
                    text = "从几点开始  ${settings.windowStart}",
                    onClick = {
                        showTimePicker(context, settings.windowStart) { picked ->
                            onSaveWindow(picked, settings.windowEnd)
                        }
                    },
                    style = RujiuButtonStyle.Tinted,
                    modifier = Modifier.weight(1f),
                    enabled = !busy,
                )
                RujiuButton(
                    text = "到几点结束  ${settings.windowEnd}",
                    onClick = {
                        showTimePicker(context, settings.windowEnd) { picked ->
                            onSaveWindow(settings.windowStart, picked)
                        }
                    },
                    style = RujiuButtonStyle.Tinted,
                    modifier = Modifier.weight(1f),
                    enabled = !busy,
                )
            }
        }
    }
}

private fun notificationSettingsIntent(packageName: String): Intent =
    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName)

private fun Context.findActivity(): Activity? =
    when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }
