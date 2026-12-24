@file:Suppress("ktlint:standard:function-naming", "ktlint:standard:max-line-length")

package app.rujiu.android.group.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.rujiu.android.AppContainer
import app.rujiu.android.chat.ui.ChatListEntry
import app.rujiu.android.chat.ui.ChatListUiState
import app.rujiu.android.chat.ui.ChatListViewModel
import app.rujiu.android.chat.ui.formatChatListTime
import app.rujiu.android.core.model.ChatKind
import app.rujiu.android.design.components.RujiuAvatar
import app.rujiu.android.design.components.RujiuButton
import app.rujiu.android.design.components.RujiuButtonStyle
import app.rujiu.android.design.components.RujiuDivider
import app.rujiu.android.design.components.RujiuEmptyState
import app.rujiu.android.design.components.RujiuErrorState
import app.rujiu.android.design.components.RujiuHeader
import app.rujiu.android.design.components.RujiuListRow
import app.rujiu.android.design.components.RujiuLoadingState
import app.rujiu.android.design.theme.LocalRujiuColors
import app.rujiu.android.design.theme.RujiuType
import app.rujiu.android.design.tokens.RujiuSpacing

@Composable
fun GroupListRoute(
    container: AppContainer,
    onOpenGroup: (String) -> Unit,
    onCreate: () -> Unit,
    onBack: () -> Unit,
) {
    val vm: ChatListViewModel =
        viewModel(
            key = "chat_list",
            factory =
                viewModelFactory {
                    initializer { ChatListViewModel(container.chatRepository) }
                },
        )
    val all by vm.state.collectAsStateWithLifecycle()
    val groups: ChatListUiState =
        when (val current = all) {
            ChatListUiState.Loading -> {
                ChatListUiState.Loading
            }

            is ChatListUiState.Error -> {
                current
            }

            is ChatListUiState.Ready -> {
                ChatListUiState.Ready(current.entries.filter { it.chat.kind == ChatKind.GROUP })
            }
        }
    GroupListScreen(state = groups, onOpenGroup = onOpenGroup, onCreate = onCreate, onBack = onBack)
}

@Composable
fun GroupListScreen(
    state: ChatListUiState,
    onOpenGroup: (String) -> Unit,
    onCreate: () -> Unit,
    onBack: () -> Unit,
) {
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        RujiuHeader(
            title = "群聊",
            subtitle = "已经建好的群都在这里。",
            onBack = onBack,
            trailing = {
                RujiuButton(text = "新建群聊", onClick = onCreate, style = RujiuButtonStyle.Text)
            },
            modifier = Modifier.padding(horizontal = RujiuSpacing.screenGutter),
        )
        when (state) {
            ChatListUiState.Loading -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    RujiuLoadingState(message = "正在读取群聊…")
                }
            }

            is ChatListUiState.Error -> {
                Box(Modifier.fillMaxSize().padding(RujiuSpacing.lg)) {
                    RujiuErrorState(message = state.message, onRetry = onBack, retryLabel = "返回")
                }
            }

            is ChatListUiState.Ready -> {
                if (state.entries.isEmpty()) {
                    Box(Modifier.fillMaxSize().padding(RujiuSpacing.lg), contentAlignment = Alignment.Center) {
                        RujiuEmptyState(
                            title = "还没有群聊",
                            message = "挑几位熟悉的人建一个群，随时可以开聊。",
                            actionLabel = "新建群聊",
                            onAction = onCreate,
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding =
                            PaddingValues(
                                horizontal = RujiuSpacing.screenGutter,
                                vertical = RujiuSpacing.md,
                            ),
                    ) {
                        items(state.entries, key = { it.chat.id }) { entry ->
                            GroupListRow(entry = entry, onOpenGroup = onOpenGroup)
                            RujiuDivider()
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GroupListRow(
    entry: ChatListEntry,
    onOpenGroup: (String) -> Unit,
) {
    val colors = LocalRujiuColors.current
    RujiuListRow(
        title = entry.name,
        subtitle = entry.preview,
        onClick = { onOpenGroup(entry.chat.id) },
        showChevron = true,
        modifier = Modifier.fillMaxWidth(),
        leading = { RujiuAvatar(name = entry.name, size = 44.dp) },
        trailing = {
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = formatChatListTime(entry.chat.lastActivityAt),
                    style = RujiuType.caption,
                    color = colors.labelTertiary,
                )
                if (entry.chat.unreadCount > 0) {
                    Text(text = "${entry.chat.unreadCount} 条新消息", style = RujiuType.caption, color = colors.accent)
                }
            }
        },
    )
}
