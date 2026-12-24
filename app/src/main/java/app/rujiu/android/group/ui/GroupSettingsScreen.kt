@file:Suppress("ktlint:standard:function-naming", "ktlint:standard:max-line-length")

package app.rujiu.android.group.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.rujiu.android.AppContainer
import app.rujiu.android.design.components.NoticeTone
import app.rujiu.android.design.components.RujiuAvatar
import app.rujiu.android.design.components.RujiuButton
import app.rujiu.android.design.components.RujiuButtonStyle
import app.rujiu.android.design.components.RujiuConfirmDialog
import app.rujiu.android.design.components.RujiuDivider
import app.rujiu.android.design.components.RujiuErrorState
import app.rujiu.android.design.components.RujiuIconButton
import app.rujiu.android.design.components.RujiuListRow
import app.rujiu.android.design.components.RujiuLoadingState
import app.rujiu.android.design.components.RujiuNotice
import app.rujiu.android.design.components.RujiuSwitch
import app.rujiu.android.design.components.RujiuTextField
import app.rujiu.android.design.theme.LocalRujiuColors
import app.rujiu.android.design.theme.RujiuType
import app.rujiu.android.design.tokens.RujiuSpacing

@Composable
fun GroupSettingsRoute(
    container: AppContainer,
    chatId: String,
    onBack: () -> Unit,
    onSaved: () -> Unit,
    onDeleted: () -> Unit,
) {
    val vm: GroupSettingsViewModel =
        viewModel(
            key = "group_settings_$chatId",
            factory =
                viewModelFactory {
                    initializer { GroupSettingsViewModel(chatId, container) }
                },
        )
    val state by vm.state.collectAsStateWithLifecycle()
    // Saving stays on this page with a lightweight "已保存" cue; onSaved is kept only for signature compatibility.
    LaunchedEffect(state.deleted) {
        if (state.deleted) onDeleted()
    }
    GroupSettingsScreen(
        state = state,
        onBack = onBack,
        onTitleChange = vm::onTitleChange,
        onSceneChange = vm::onSceneChange,
        onToggleMember = vm::toggleMember,
        onSave = vm::save,
        onDelete = vm::deleteGroup,
        onReload = vm::load,
    )
}

@Composable
fun GroupSettingsScreen(
    state: GroupSettingsUiState,
    onBack: () -> Unit,
    onTitleChange: (String) -> Unit,
    onSceneChange: (String) -> Unit,
    onToggleMember: (String) -> Unit,
    onSave: () -> Unit,
    onDelete: () -> Unit,
    onReload: (() -> Unit)? = null,
) {
    val colors = LocalRujiuColors.current
    var confirmDelete by remember { mutableStateOf(false) }
    BackHandler(onBack = onBack)

    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .background(colors.surface)
                .statusBarsPadding()
                .navigationBarsPadding(),
    ) {
        Column(Modifier.fillMaxWidth()) {
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .padding(horizontal = RujiuSpacing.xs),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RujiuIconButton(
                    icon = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "返回",
                    onClick = onBack,
                    tint = colors.label,
                )
                Spacer(Modifier.width(RujiuSpacing.xs))
                Text(
                    text = "群设置",
                    style = RujiuType.title,
                    color = colors.label,
                    modifier = Modifier.weight(1f),
                )
                RujiuButton(
                    text = "保存",
                    onClick = onSave,
                    style = if (state.hasChanges) RujiuButtonStyle.Tinted else RujiuButtonStyle.Text,
                    enabled = state.canSave,
                    loading = state.busy,
                    loadingLabel = "保存中",
                )
                Spacer(Modifier.width(RujiuSpacing.xs))
            }
            RujiuDivider()
        }

        if (state.loading) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                RujiuLoadingState(message = "正在读取群设置…")
            }
            return@Column
        }
        if (state.loadError || (state.options.isEmpty() && state.title.isEmpty())) {
            Box(Modifier.fillMaxSize().padding(RujiuSpacing.lg), contentAlignment = Alignment.Center) {
                RujiuErrorState(
                    message = state.error ?: "没能打开群设置。",
                    onRetry = onReload ?: onBack,
                    retryLabel = if (onReload != null) "重试" else "返回",
                )
            }
            return@Column
        }

        Column(
            modifier =
                Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .imePadding()
                    .padding(horizontal = RujiuSpacing.screenGutter, vertical = RujiuSpacing.md),
        ) {
            Text(
                text = if (state.isImported) "来自导入记录的群，可以选择哪些成员继续发言。" else "修改群名、背景或成员后点「保存」，下一轮发言起生效。",
                style = RujiuType.footnote,
                color = colors.labelSecondary,
            )
            Spacer(Modifier.height(RujiuSpacing.md))
            RujiuTextField(
                value = state.title,
                onValueChange = onTitleChange,
                label = "群名",
                singleLine = true,
                isError = state.titleLengthError != null,
                supportingText =
                    state.titleLengthError ?: "${state.title.length} / ${GroupCreateViewModel.MAX_TITLE_LENGTH}",
            )
            Spacer(Modifier.height(RujiuSpacing.md))
            RujiuTextField(
                value = state.scene,
                onValueChange = onSceneChange,
                label = "场景说明（可选）",
                placeholder = "大家共同知道的故事背景，比如「毕业后的合租小屋」。",
                singleLine = false,
                isError = state.sceneLengthError != null,
                supportingText =
                    state.sceneLengthError ?: "${state.scene.length} / ${GroupCreateViewModel.MAX_SCENE_LENGTH}",
            )
            Spacer(Modifier.height(RujiuSpacing.md))
            if (state.saved && !state.hasChanges) {
                RujiuNotice(text = "已保存", tone = NoticeTone.Success)
                Spacer(Modifier.height(RujiuSpacing.sm))
            }
            state.error?.let { error ->
                RujiuNotice(text = error, tone = NoticeTone.Warning)
                Spacer(Modifier.height(RujiuSpacing.sm))
            }
            val aliveCount = state.options.count { it.isAlive }
            Text(
                text = if (state.isImported) "能发言的成员 · $aliveCount 位" else "群成员 · $aliveCount 位",
                style = RujiuType.headline,
                color = colors.label,
            )
            Spacer(Modifier.height(RujiuSpacing.xxs))
            Text(
                text = if (state.isImported) "从群里的人选中至少 1 位继续说话。" else "至少保留 2 位；取消勾选不会删除这个人的档案。",
                style = RujiuType.footnote,
                color = colors.labelSecondary,
            )
            Spacer(Modifier.height(RujiuSpacing.sm))
            state.options.forEach { option ->
                RujiuListRow(
                    title = option.name,
                    subtitle = option.relation.ifBlank { "群成员" },
                    leading = { RujiuAvatar(name = option.name, size = 40.dp) },
                    onClick = { onToggleMember(option.id) },
                    showChevron = false,
                    trailing = {
                        RujiuSwitch(
                            checked = option.isAlive,
                            onCheckedChange = { onToggleMember(option.id) },
                            contentDescription = "${option.name} 可以发言",
                        )
                    },
                )
            }
            Spacer(Modifier.height(RujiuSpacing.lg))
            RujiuButton(
                text = "删除群聊",
                onClick = { confirmDelete = true },
                style = RujiuButtonStyle.Destructive,
                enabled = !state.busy && !state.deleting,
                loading = state.deleting,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(RujiuSpacing.md))
        }
    }

    if (confirmDelete) {
        RujiuConfirmDialog(
            title = "删除这个群聊？",
            message = "群聊里的消息、摘要、记忆和用量会被清除，无法恢复。人物档案会保留。",
            confirmLabel = "删除群聊",
            destructive = true,
            onConfirm = {
                confirmDelete = false
                onDelete()
            },
            onDismiss = { confirmDelete = false },
        )
    }
}
