@file:Suppress("ktlint:standard:function-naming", "ktlint:standard:max-line-length")

package app.rujiu.android.group.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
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
import app.rujiu.android.design.components.RujiuDivider
import app.rujiu.android.design.components.RujiuEmptyState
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
fun GroupCreateRoute(
    container: AppContainer,
    onCreated: (String) -> Unit,
    onBack: () -> Unit,
    onImport: () -> Unit,
) {
    val vm: GroupCreateViewModel =
        viewModel(
            key = "group_create_${container.hashCode()}",
            factory =
                viewModelFactory {
                    initializer { GroupCreateViewModel(container) }
                },
        )
    val state by vm.state.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.initForNew() }
    LaunchedEffect(state.createdChatId) {
        state.createdChatId?.let { id ->
            // Consume before navigating so creating a second group works and the form is clean.
            vm.consumeCreatedChat()
            onCreated(id)
        }
    }
    GroupCreateScreen(
        state = state,
        onBack = onBack,
        onTitleChange = vm::onTitleChange,
        onSceneChange = vm::onSceneChange,
        onTogglePersona = vm::togglePersona,
        onSubmit = vm::submit,
        onImport = onImport,
    )
}

@Composable
fun GroupCreateScreen(
    state: GroupCreateUiState,
    onBack: () -> Unit,
    onTitleChange: (String) -> Unit,
    onSceneChange: (String) -> Unit,
    onTogglePersona: (String) -> Unit,
    onSubmit: () -> Unit,
    onImport: () -> Unit,
) {
    val colors = LocalRujiuColors.current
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
                Column(Modifier.weight(1f)) {
                    Text(text = "新建群聊", style = RujiuType.title, color = colors.label)
                    Text(text = "选至少两位人物，坐到一张桌边聊", style = RujiuType.caption, color = colors.labelSecondary)
                }
                RujiuButton(
                    text = "创建",
                    onClick = onSubmit,
                    style = if (state.canSubmit) RujiuButtonStyle.Tinted else RujiuButtonStyle.Text,
                    enabled = state.canSubmit,
                    loading = state.busy,
                    loadingLabel = "创建中",
                )
                Spacer(Modifier.width(RujiuSpacing.xs))
            }
            RujiuDivider()
        }

        Column(
            modifier =
                Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .imePadding()
                    .padding(horizontal = RujiuSpacing.screenGutter, vertical = RujiuSpacing.md),
        ) {
            RujiuTextField(
                value = state.title,
                onValueChange = onTitleChange,
                label = "群名",
                placeholder = "例如：周五小馆",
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
                placeholder = "只写这个群里大家共享的背景，不写某个人的私事。",
                singleLine = false,
                isError = state.sceneLengthError != null,
                supportingText =
                    state.sceneLengthError ?: "${state.scene.length} / ${GroupCreateViewModel.MAX_SCENE_LENGTH}",
            )
            Spacer(Modifier.height(RujiuSpacing.md))
            state.error?.let { error ->
                RujiuNotice(text = error, tone = NoticeTone.Warning)
                Spacer(Modifier.height(RujiuSpacing.sm))
            }
            Text(
                text = "选择成员 · 已选 ${state.selectedIds.size} 位",
                style = RujiuType.headline,
                color = colors.label,
            )
            Spacer(Modifier.height(RujiuSpacing.xs))

            when {
                state.loading -> {
                    Box(Modifier.fillMaxWidth().padding(RujiuSpacing.lg), contentAlignment = Alignment.Center) {
                        RujiuLoadingState(message = "正在读取人物…")
                    }
                }

                state.personas.isEmpty() -> {
                    RujiuEmptyState(
                        title = "还没有可以入群的人物",
                        message = "先去导入一段聊天记录，人物会在导入完成后出现在这里。",
                        actionLabel = "导入聊天记录",
                        onAction = onImport,
                    )
                }

                else -> {
                    Text(
                        text = "至少选择两位；再次点击可以取消选择。",
                        style = RujiuType.footnote,
                        color = colors.labelSecondary,
                    )
                    Spacer(Modifier.height(RujiuSpacing.xs))
                    state.personas.forEach { persona ->
                        val selected = persona.id in state.selectedIds
                        RujiuListRow(
                            title = persona.name,
                            subtitle = persona.relation.ifBlank { "人物" },
                            leading = { RujiuAvatar(name = persona.name, size = 40.dp) },
                            onClick = { onTogglePersona(persona.id) },
                            showChevron = false,
                            trailing = {
                                RujiuSwitch(
                                    checked = selected,
                                    onCheckedChange = { onTogglePersona(persona.id) },
                                    contentDescription = "选择 ${persona.name}",
                                )
                            },
                        )
                    }
                    Spacer(Modifier.height(RujiuSpacing.lg))
                    RujiuButton(
                        text = "创建群聊",
                        onClick = onSubmit,
                        enabled = state.canSubmit,
                        loading = state.busy,
                        loadingLabel = "正在创建…",
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(RujiuSpacing.md))
                }
            }
        }
    }
}
