@file:OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@file:Suppress("ktlint:standard:function-naming", "ktlint:standard:max-line-length")

package app.rujiu.android.group.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AlternateEmail
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.rujiu.android.AppContainer
import app.rujiu.android.chat.ui.BreathingTypingBubble
import app.rujiu.android.chat.ui.ChatComposerBar
import app.rujiu.android.chat.ui.ChatTimeDivider
import app.rujiu.android.chat.ui.MessageBubbleRow
import app.rujiu.android.chat.ui.NewMessagesPill
import app.rujiu.android.chat.ui.messageDisplayText
import app.rujiu.android.core.model.Message
import app.rujiu.android.core.model.MessageKind
import app.rujiu.android.core.model.SenderType
import app.rujiu.android.design.components.NoticeTone
import app.rujiu.android.design.components.RujiuActionItem
import app.rujiu.android.design.components.RujiuActionSheet
import app.rujiu.android.design.components.RujiuAvatar
import app.rujiu.android.design.components.RujiuBottomSheet
import app.rujiu.android.design.components.RujiuButton
import app.rujiu.android.design.components.RujiuButtonStyle
import app.rujiu.android.design.components.RujiuConfirmDialog
import app.rujiu.android.design.components.RujiuDivider
import app.rujiu.android.design.components.RujiuEmptyState
import app.rujiu.android.design.components.RujiuErrorState
import app.rujiu.android.design.components.RujiuIconButton
import app.rujiu.android.design.components.RujiuListRow
import app.rujiu.android.design.components.RujiuLoadingState
import app.rujiu.android.design.components.RujiuNotice
import app.rujiu.android.design.theme.LocalRujiuColors
import app.rujiu.android.design.theme.RujiuType
import app.rujiu.android.design.tokens.RujiuRadii
import app.rujiu.android.design.tokens.RujiuSpacing
import kotlinx.coroutines.launch

@Composable
fun GroupChatRoute(
    container: AppContainer,
    chatId: String,
    onBack: () -> Unit,
    onOpenConnect: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val vm: GroupChatViewModel =
        viewModel(
            key = "group_chat_$chatId",
            factory =
                viewModelFactory {
                    initializer { GroupChatViewModel(chatId, container) }
                },
        )
    val state by vm.state.collectAsStateWithLifecycle()
    GroupChatScreen(
        state = state,
        onBack = onBack,
        onOpenConnect = onOpenConnect,
        onOpenSettings = onOpenSettings,
        onInputChange = vm::onInputChange,
        onSend = vm::send,
        onStop = vm::stop,
        onRetry = vm::retryLastRound,
        onRetryFailed = vm::retryFailedMessages,
        onDeleteMessage = vm::deleteMessage,
        onReload = vm::load,
        onMentionMember = vm::insertMention,
    )
}

@Composable
fun GroupChatScreen(
    state: GroupChatUiState,
    onBack: () -> Unit,
    onOpenConnect: () -> Unit,
    onOpenSettings: () -> Unit,
    onInputChange: (String) -> Unit,
    onSend: () -> Unit,
    onStop: () -> Unit,
    onRetry: () -> Unit,
    onRetryFailed: () -> Unit = {},
    onDeleteMessage: (String) -> Unit = {},
    onReload: (() -> Unit)? = null,
    onMentionMember: (String) -> Unit = {},
) {
    val colors = LocalRujiuColors.current
    val clipboard = LocalClipboardManager.current
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var menuOpen by remember { mutableStateOf(false) }
    var showMention by remember { mutableStateOf(false) }
    var showMembers by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<Message?>(null) }
    var confirmDelete by remember { mutableStateOf<Message?>(null) }
    var hasNewMessages by remember { mutableStateOf(false) }
    var prevMessageCount by remember { mutableIntStateOf(0) }

    BackHandler(onBack = onBack)

    val isAtBottom by remember {
        derivedStateOf {
            val total = listState.layoutInfo.totalItemsCount
            val last =
                listState.layoutInfo.visibleItemsInfo
                    .lastOrNull()
                    ?.index ?: 0
            total == 0 || last >= total - 2
        }
    }
    LaunchedEffect(state.messages.size, state.generating) {
        if (state.messages.isNotEmpty() && isAtBottom) {
            listState.animateScrollToItem((listState.layoutInfo.totalItemsCount - 1).coerceAtLeast(0))
            hasNewMessages = false
        } else if (state.messages.size > prevMessageCount) {
            hasNewMessages = true
        }
        prevMessageCount = state.messages.size
    }
    LaunchedEffect(isAtBottom) {
        if (isAtBottom) hasNewMessages = false
    }

    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .background(colors.surface)
                .statusBarsPadding()
                .imePadding()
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
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    val chat = state.chat
                    if (chat != null) {
                        RujiuAvatar(name = chat.title, size = 36.dp)
                        Spacer(Modifier.width(RujiuSpacing.sm))
                        Column {
                            Text(
                                text = chat.title,
                                style = RujiuType.headline,
                                color = colors.label,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "共 ${state.aliveMembers().size} 人 · AI 模拟",
                                style = RujiuType.caption,
                                color = colors.labelSecondary,
                                maxLines = 1,
                            )
                        }
                    } else {
                        Text(text = "群聊", style = RujiuType.headline, color = colors.label)
                    }
                }
                Box {
                    RujiuIconButton(
                        icon = Icons.Filled.MoreVert,
                        contentDescription = "群聊菜单",
                        onClick = { menuOpen = true },
                        tint = colors.label,
                    )
                    DropdownMenu(
                        expanded = menuOpen,
                        onDismissRequest = { menuOpen = false },
                        containerColor = colors.surfaceElevated,
                    ) {
                        DropdownMenuItem(
                            text = { Text(text = "群成员", color = colors.label, style = RujiuType.body) },
                            onClick = {
                                menuOpen = false
                                showMembers = true
                            },
                        )
                        DropdownMenuItem(
                            text = { Text(text = "群设置", color = colors.label, style = RujiuType.body) },
                            onClick = {
                                menuOpen = false
                                onOpenSettings()
                            },
                        )
                    }
                }
            }
            RujiuDivider()
        }

        if (state.loading) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                RujiuLoadingState(message = "正在打开群聊…")
            }
            return@Column
        }
        val chat = state.chat
        if (chat == null) {
            Box(Modifier.fillMaxSize().padding(RujiuSpacing.lg), contentAlignment = Alignment.Center) {
                RujiuErrorState(
                    message = state.error ?: "找不到这个群聊，它可能已经被删除。",
                    onRetry = onReload ?: onBack,
                    retryLabel = if (onReload != null) "重试" else "返回",
                )
            }
            return@Column
        }

        val messages = state.messages
        val byId = remember(messages) { messages.associateBy { it.id } }
        val alive = state.aliveMembers()
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (messages.isEmpty() && !state.generating) {
                Box(Modifier.fillMaxSize().padding(RujiuSpacing.lg), contentAlignment = Alignment.Center) {
                    RujiuEmptyState(
                        title = "群里还很安静",
                        message = "发个话题让 TA 们聊起来，或点左下角的 @ 喊一位成员开口。",
                        actionLabel = if (alive.isNotEmpty()) "@ 一位成员" else null,
                        onAction = if (alive.isNotEmpty()) ({ showMention = true }) else null,
                    )
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = RujiuSpacing.md, vertical = RujiuSpacing.sm),
                    verticalArrangement = Arrangement.spacedBy(RujiuSpacing.xs),
                ) {
                    itemsIndexed(messages, key = { _, message -> message.id }) { index, message ->
                        val previous = messages.getOrNull(index - 1)
                        val showTime = previous == null || message.createdAt - previous.createdAt > GROUP_TIME_GAP_MS
                        val showAvatar = showTime || previous?.personaId != message.personaId || previous?.senderType != message.senderType
                        Column(Modifier.fillMaxWidth().animateItem()) {
                            if (showTime) ChatTimeDivider(message.createdAt)
                            if (message.kind == MessageKind.SYSTEM || message.senderType == SenderType.SYSTEM) {
                                Box(Modifier.fillMaxWidth().padding(vertical = RujiuSpacing.xs), contentAlignment = Alignment.Center) {
                                    Text(text = message.text, style = RujiuType.caption, color = colors.labelSecondary)
                                }
                            } else {
                                val displayName =
                                    message.senderName
                                        .ifBlank {
                                            message.personaId?.let { id -> alive.firstOrNull { it.personaId == id }?.displayName }.orEmpty()
                                        }.ifBlank { "群成员" }
                                MessageBubbleRow(
                                    message = message,
                                    isSelf = message.senderType == SenderType.SELF,
                                    personaName = displayName,
                                    avatarLabel = displayName,
                                    showAvatar = showAvatar,
                                    replyText = message.replyToId?.let { byId[it]?.let(::messageDisplayText) },
                                    onLongPress = { selected = it },
                                    onRetryFailed = { onRetryFailed() },
                                )
                            }
                        }
                    }
                    if (state.generating) {
                        item(key = "group_typing_indicator") {
                            BreathingTypingBubble(name = state.activeSpeakerName ?: chat.title)
                        }
                    }
                }
            }
            if (hasNewMessages) {
                NewMessagesPill(
                    onClick = {
                        scope.launch {
                            listState.animateScrollToItem((listState.layoutInfo.totalItemsCount - 1).coerceAtLeast(0))
                            hasNewMessages = false
                        }
                    },
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = RujiuSpacing.sm),
                )
            }
        }

        Column(Modifier.fillMaxWidth().padding(horizontal = RujiuSpacing.md)) {
            if (state.error != null) {
                Row(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(vertical = RujiuSpacing.xxs)
                            .clip(RoundedCornerShape(RujiuRadii.small))
                            .background(if (state.needsConnect) colors.warningSoft else colors.destructiveSoft)
                            .padding(horizontal = RujiuSpacing.md, vertical = RujiuSpacing.xs),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = state.error,
                        style = RujiuType.footnote,
                        color = colors.label,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (state.needsConnect) {
                        RujiuButton(text = "模型连接", onClick = onOpenConnect, style = RujiuButtonStyle.Text)
                    }
                    RujiuButton(text = "重试", onClick = onRetry, style = RujiuButtonStyle.Text)
                }
            } else if (state.notice != null) {
                val warning = state.noticeWarning
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = RujiuSpacing.xxs),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.weight(1f)) {
                        RujiuNotice(text = state.notice, tone = if (warning) NoticeTone.Warning else NoticeTone.Neutral)
                    }
                    if (warning && (state.partialFailure || state.failedMessages.isNotEmpty())) {
                        RujiuButton(text = "重试", onClick = onRetryFailed, style = RujiuButtonStyle.Text)
                    }
                }
            }
        }

        ChatComposerBar(
            input = state.input,
            generating = state.generating,
            maxLength = GroupChatViewModel.MAX_INPUT_CHARS,
            onInputChange = onInputChange,
            onSend = onSend,
            onStop = onStop,
            leading = {
                RujiuIconButton(
                    icon = Icons.Filled.AlternateEmail,
                    contentDescription = "提到群成员",
                    onClick = { showMention = true },
                    tint = colors.labelSecondary,
                    modifier = Modifier.padding(end = RujiuSpacing.xxs),
                )
            },
        )
    }

    if (showMention) {
        MemberPickerSheet(
            title = "提到谁",
            subtitle = "点选后会在输入框里插入 @名字，下一轮优先让 TA 接话。",
            members = state.aliveMembers(),
            emptyHint = "暂时没有可以点名的成员，可以先去群设置里调整发言成员。",
            onPick = { member ->
                onMentionMember(member.personaId)
                showMention = false
            },
            onDismiss = { showMention = false },
        )
    }

    if (showMembers) {
        RujiuBottomSheet(onDismissRequest = { showMembers = false }, title = "群成员") {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                state.members.forEach { member ->
                    RujiuListRow(
                        title = member.displayName.ifBlank { member.personaId },
                        subtitle = if (member.isAlive) "可以在群里发言" else "暂不发言",
                        leading = { RujiuAvatar(name = member.displayName, size = 36.dp) },
                        showChevron = false,
                    )
                }
            }
        }
    }

    val actionTarget = selected
    if (actionTarget != null) {
        RujiuActionSheet(
            title = null,
            actions =
                listOf(
                    RujiuActionItem(
                        label = "复制",
                        onClick = {
                            clipboard.setText(AnnotatedString(messageDisplayText(actionTarget)))
                            selected = null
                        },
                    ),
                    RujiuActionItem(
                        label = "删除",
                        destructive = true,
                        onClick = {
                            selected = null
                            confirmDelete = actionTarget
                        },
                    ),
                ),
            onDismissRequest = { selected = null },
        )
    }

    val pendingDelete = confirmDelete
    if (pendingDelete != null) {
        RujiuConfirmDialog(
            title = "删除这条消息？",
            message = "删除后，这条消息不会再出现在群聊记录里。",
            confirmLabel = "删除",
            destructive = true,
            onConfirm = {
                onDeleteMessage(pendingDelete.id)
                confirmDelete = null
            },
            onDismiss = { confirmDelete = null },
        )
    }
}

@Composable
private fun MemberPickerSheet(
    title: String,
    subtitle: String,
    members: List<app.rujiu.android.core.model.ChatMember>,
    emptyHint: String,
    onPick: (app.rujiu.android.core.model.ChatMember) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = LocalRujiuColors.current
    RujiuBottomSheet(onDismissRequest = onDismiss, title = title) {
        Column(Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState())) {
            Text(
                text = subtitle,
                style = RujiuType.footnote,
                color = colors.labelSecondary,
                modifier = Modifier.padding(bottom = RujiuSpacing.sm),
            )
            if (members.isEmpty()) {
                Text(text = emptyHint, style = RujiuType.footnote, color = colors.labelTertiary)
            } else {
                members.forEach { member ->
                    RujiuListRow(
                        title = member.displayName.ifBlank { member.personaId },
                        leading = { RujiuAvatar(name = member.displayName, size = 36.dp) },
                        showChevron = true,
                        onClick = { onPick(member) },
                    )
                }
            }
        }
    }
}

private const val GROUP_TIME_GAP_MS = 5 * 60 * 1000L
