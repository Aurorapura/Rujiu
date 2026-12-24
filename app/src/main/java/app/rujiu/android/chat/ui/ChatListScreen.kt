@file:OptIn(ExperimentalFoundationApi::class)
@file:Suppress("ktlint:standard:function-naming", "ktlint:standard:max-line-length")

package app.rujiu.android.chat.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.rujiu.android.AppContainer
import app.rujiu.android.design.components.RujiuBadge
import app.rujiu.android.design.components.RujiuButton
import app.rujiu.android.design.components.RujiuButtonStyle
import app.rujiu.android.design.components.RujiuDivider
import app.rujiu.android.design.components.RujiuEmptyState
import app.rujiu.android.design.components.RujiuErrorState
import app.rujiu.android.design.components.RujiuIconButton
import app.rujiu.android.design.components.RujiuLoadingState
import app.rujiu.android.design.theme.LocalRujiuColors
import app.rujiu.android.design.theme.RujiuType
import app.rujiu.android.design.tokens.RujiuSpacing

@Composable
fun ChatListRoute(
    container: AppContainer,
    onOpenChat: (String) -> Unit,
    onImport: () -> Unit,
    onCreateGroup: () -> Unit,
) {
    val vm: ChatListViewModel =
        viewModel(
            key = "chat_list",
            factory =
                viewModelFactory {
                    initializer { ChatListViewModel(container.chatRepository) }
                },
        )
    val state by vm.state.collectAsStateWithLifecycle()
    ChatListScreen(
        state = state,
        onOpenChat = onOpenChat,
        onImport = onImport,
        onCreateGroup = onCreateGroup,
        onRetry = vm::retry,
    )
}

@Composable
fun ChatListScreen(
    state: ChatListUiState,
    onOpenChat: (String) -> Unit,
    onImport: () -> Unit,
    onCreateGroup: () -> Unit,
    onRetry: () -> Unit = {},
) {
    val colors = LocalRujiuColors.current
    var addMenuOpen by remember { mutableStateOf(false) }

    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .background(colors.surface)
                .statusBarsPadding(),
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .padding(start = RujiuSpacing.screenGutter, end = RujiuSpacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "消息",
                style = RujiuType.title.copy(fontSize = 22.sp),
                color = colors.label,
                modifier = Modifier.weight(1f),
            )
            Box {
                RujiuIconButton(
                    icon = Icons.Filled.Add,
                    contentDescription = "新建或导入",
                    onClick = { addMenuOpen = true },
                    tint = colors.label,
                )
                DropdownMenu(
                    expanded = addMenuOpen,
                    onDismissRequest = { addMenuOpen = false },
                    containerColor = colors.surfaceElevated,
                ) {
                    DropdownMenuItem(
                        text = { Text(text = "新建群聊", color = colors.label, style = RujiuType.body) },
                        onClick = {
                            addMenuOpen = false
                            onCreateGroup()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(text = "导入聊天记录", color = colors.label, style = RujiuType.body) },
                        onClick = {
                            addMenuOpen = false
                            onImport()
                        },
                    )
                }
            }
        }
        Text(
            text = "你记忆中的那个ta",
            style = RujiuType.subhead,
            color = colors.labelSecondary,
            modifier =
                Modifier
                    .padding(start = RujiuSpacing.screenGutter, end = RujiuSpacing.screenGutter)
                    .padding(bottom = RujiuSpacing.sm),
        )
        RujiuDivider()

        when (state) {
            ChatListUiState.Loading -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    RujiuLoadingState(message = "正在读取对话…")
                }
            }

            is ChatListUiState.Error -> {
                Box(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(RujiuSpacing.lg),
                    contentAlignment = Alignment.Center,
                ) {
                    RujiuErrorState(message = state.message, onRetry = onRetry)
                }
            }

            is ChatListUiState.Ready -> {
                if (state.entries.isEmpty()) {
                    // Scrollable so the empty-state copy and both actions still fit at large font scales.
                    Box(
                        Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            RujiuEmptyState(
                                title = "还没有对话",
                                message = "导入一段聊天记录生成人物，或直接新建群聊让 TA 们聊起来。",
                                actionLabel = "导入聊天记录",
                                onAction = onImport,
                            )
                            RujiuButton(text = "新建群聊", onClick = onCreateGroup, style = RujiuButtonStyle.Text)
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding =
                            androidx.compose.foundation.layout.PaddingValues(
                                horizontal = RujiuSpacing.screenGutter,
                                vertical = RujiuSpacing.xs,
                            ),
                    ) {
                        items(state.entries, key = { it.chat.id }) { entry ->
                            Column(Modifier.fillMaxWidth().animateItem()) {
                                Row(
                                    modifier =
                                        Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 68.dp)
                                            .clickable { onOpenChat(entry.chat.id) }
                                            .padding(vertical = RujiuSpacing.sm),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    ChatAvatar(name = entry.name, avatarUri = entry.avatarUri, size = 48.dp)
                                    Spacer(Modifier.width(RujiuSpacing.md))
                                    Column(Modifier.weight(1f)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                text = entry.name,
                                                style = RujiuType.body,
                                                color = colors.label,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f, fill = false),
                                            )
                                            Spacer(Modifier.weight(1f))
                                            Text(
                                                text = formatChatListTime(entry.previewTime),
                                                style = RujiuType.caption,
                                                color = colors.labelTertiary,
                                                maxLines = 1,
                                            )
                                        }
                                        Spacer(Modifier.heightIn(min = 2.dp))
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                text = entry.preview,
                                                style = RujiuType.footnote,
                                                color = if (entry.previewIsError) colors.destructive else colors.labelSecondary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f),
                                            )
                                            if (entry.chat.unreadCount > 0) {
                                                Spacer(Modifier.width(RujiuSpacing.sm))
                                                RujiuBadge(count = entry.chat.unreadCount)
                                            }
                                        }
                                    }
                                }
                                RujiuDivider(modifier = Modifier.padding(start = 64.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}
