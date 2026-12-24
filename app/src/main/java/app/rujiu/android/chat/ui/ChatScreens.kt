@file:OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@file:Suppress("ktlint:standard:function-naming", "ktlint:standard:max-line-length")

package app.rujiu.android.chat.ui

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.rujiu.android.AppContainer
import app.rujiu.android.core.model.MemoryItem
import app.rujiu.android.core.model.Message
import app.rujiu.android.core.model.MessageKind
import app.rujiu.android.core.model.MessageSource
import app.rujiu.android.core.model.MessageState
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
import app.rujiu.android.design.components.RujiuLoadingState
import app.rujiu.android.design.components.RujiuNotice
import app.rujiu.android.design.components.RujiuSwitch
import app.rujiu.android.design.theme.LocalRujiuColors
import app.rujiu.android.design.theme.RujiuType
import app.rujiu.android.design.tokens.RujiuRadii
import app.rujiu.android.design.tokens.RujiuSpacing
import app.rujiu.android.memory.context.AssembledContext
import kotlinx.coroutines.launch

@Composable
fun ChatRoute(
    container: AppContainer,
    chatId: String,
    onBack: () -> Unit,
    onOpenConnect: () -> Unit,
    onOpenPersona: (() -> Unit)? = null,
) {
    val vm: ChatViewModel =
        viewModel(
            key = "chat_$chatId",
            factory =
                viewModelFactory {
                    initializer { ChatViewModel(chatId, container, container.draftStore) }
                },
        )
    val state by vm.state.collectAsStateWithLifecycle()
    ChatScreen(
        state = state,
        onBack = onBack,
        onOpenConnect = onOpenConnect,
        onInputChange = vm::onInputChange,
        onSend = vm::send,
        onStop = vm::stop,
        onRetry = vm::retry,
        onRegenerate = vm::regenerateLast,
        onDeleteMessage = vm::deleteMessage,
        onRefreshContext = vm::refreshContext,
        onDeleteChat = { vm.deleteChat(onBack) },
        onRetryMessage = vm::retryFailedMessage,
        onUndoDelete = vm::undoDeleteMessage,
        onToggleMemory = vm::setMemoryEnabled,
        onDeleteMemory = vm::deleteMemory,
        onOpenPersona = onOpenPersona,
        onReload = vm::reload,
    )
}

@Composable
fun ChatScreen(
    state: ChatUiState,
    onBack: () -> Unit,
    onOpenConnect: () -> Unit,
    onInputChange: (String) -> Unit,
    onSend: () -> Unit,
    onStop: () -> Unit,
    onRetry: () -> Unit,
    onRegenerate: () -> Unit,
    onDeleteMessage: (String) -> Unit,
    onRefreshContext: () -> Unit,
    onDeleteChat: () -> Unit,
    onRetryMessage: (String) -> Unit = {},
    onUndoDelete: () -> Unit = {},
    onToggleMemory: (MemoryItem, Boolean) -> Unit = { _, _ -> },
    onDeleteMemory: (String) -> Unit = {},
    onOpenPersona: (() -> Unit)? = null,
    onReload: (() -> Unit)? = null,
) {
    val colors = LocalRujiuColors.current
    val clipboard = LocalClipboardManager.current
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var selected by remember { mutableStateOf<Message?>(null) }
    var confirmDelete by remember { mutableStateOf<Message?>(null) }
    var showContext by remember { mutableStateOf(false) }
    var confirmDeleteChat by remember { mutableStateOf(false) }
    var hasNewMessages by remember { mutableStateOf(false) }
    var prevMessageCount by remember { mutableIntStateOf(0) }
    var prevLastMessageId by remember { mutableStateOf<String?>(null) }

    androidx.activity.compose.BackHandler(onBack = onBack)
    LaunchedEffect(Unit) { onRefreshContext() }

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
        // Own sent messages always come into view: the IME can shrink the viewport right before a
        // send, which made the old isAtBottom check false and left the new bubble half-hidden
        // behind the composer with a misleading "new messages" pill. Incoming messages still show
        // the pill when the user is reading back through history.
        if (
            shouldFollowNewest(
                previousCount = prevMessageCount,
                previousLastId = prevLastMessageId,
                messages = state.messages,
                generating = state.generating,
                wasAtBottom = isAtBottom,
            )
        ) {
            // Index is derived from data, not layoutInfo: the new item may not be laid out yet.
            val lastIndex = (state.messages.size - 1 + if (state.generating) 1 else 0).coerceAtLeast(0)
            listState.animateScrollToItem(lastIndex)
            hasNewMessages = false
        } else if (state.messages.size > prevMessageCount) {
            hasNewMessages = true
        }
        prevMessageCount = state.messages.size
        prevLastMessageId = state.messages.lastOrNull()?.id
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
        ChatHeader(
            name = state.persona?.name ?: state.chat?.title ?: "对话",
            subtitle = "AI 模拟 · 不是本人",
            avatarUri = state.persona?.avatarUri,
            onBack = onBack,
            onOpenPersona = onOpenPersona,
            onOpenMemory = {
                onRefreshContext()
                showContext = true
            },
            onDeleteChat = { confirmDeleteChat = true },
        )
        if (state.loading) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                RujiuLoadingState(message = "正在打开对话…")
            }
            return@Column
        }
        val chat = state.chat
        if (chat == null) {
            Box(Modifier.fillMaxSize().padding(RujiuSpacing.lg), contentAlignment = Alignment.Center) {
                if (onReload != null) {
                    RujiuErrorState(message = state.error ?: "没能打开这段对话。", onRetry = onReload)
                } else {
                    RujiuErrorState(message = state.error ?: "这段对话已经不在了。", onRetry = onBack, retryLabel = "返回")
                }
            }
            return@Column
        }
        val messages = state.messages
        val byId = remember(messages) { messages.associateBy { it.id } }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (messages.isEmpty() && !state.generating) {
                Box(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = RujiuSpacing.lg),
                    contentAlignment = Alignment.Center,
                ) {
                    RujiuEmptyState(
                        title = "从一句话开始",
                        message = "像平时一样开口，TA 会接着你们的故事往下说。",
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
                        val showTime = previous == null || message.createdAt - previous.createdAt > CHAT_TIME_GAP_MS
                        val showAvatar = showTime || previous?.senderType != message.senderType
                        Column(Modifier.fillMaxWidth().animateItem()) {
                            if (showTime) ChatTimeDivider(message.createdAt)
                            if (message.kind == MessageKind.SYSTEM || message.senderType == SenderType.SYSTEM) {
                                ChatSystemLine(message.text)
                            } else {
                                MessageBubbleRow(
                                    message = message,
                                    isSelf = message.senderType == SenderType.SELF,
                                    personaName = state.persona?.name ?: chat.title,
                                    showAvatar = showAvatar,
                                    replyText = message.replyToId?.let { byId[it]?.let(::messageDisplayText) },
                                    onLongPress = { selected = it },
                                    onRetryFailed = onRetryMessage,
                                )
                            }
                        }
                    }
                    if (state.generating) {
                        item(key = "typing_indicator") {
                            BreathingTypingBubble(name = state.persona?.name ?: chat.title)
                        }
                    }
                }
            }
            if (hasNewMessages) {
                NewMessagesPill(
                    onClick = {
                        scope.launch {
                            val last = (listState.layoutInfo.totalItemsCount - 1).coerceAtLeast(0)
                            listState.animateScrollToItem(last)
                            hasNewMessages = false
                        }
                    },
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = RujiuSpacing.sm),
                )
            }
        }

        InlineStatusArea(
            error = state.error,
            needsConnect = state.needsConnect,
            notice = state.notice,
            noticeWarning = state.noticeWarning,
            deletedMessage = state.deletedMessage,
            onRetry = onRetry,
            onOpenConnect = onOpenConnect,
            onUndoDelete = onUndoDelete,
        )

        ChatComposerBar(
            input = state.input,
            generating = state.generating,
            maxLength = ChatViewModel.MAX_INPUT_CHARS,
            onInputChange = onInputChange,
            onSend = onSend,
            onStop = onStop,
        )
    }

    if (showContext) {
        MemoryAndContextSheet(
            context = state.context,
            memories = state.memories,
            summaryText = state.summary?.text,
            onToggleMemory = onToggleMemory,
            onDeleteMemory = onDeleteMemory,
            onRefresh = onRefreshContext,
            onDismiss = { showContext = false },
        )
    }

    val actionTarget = selected
    if (actionTarget != null) {
        val canRegenerate =
            actionTarget.senderType == SenderType.PERSONA &&
                actionTarget.source == MessageSource.GENERATED &&
                messagesLastGenerated(state.messages)?.id == actionTarget.id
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
                        label = "重新生成",
                        enabled = canRegenerate && !state.generating,
                        onClick = {
                            selected = null
                            onRegenerate()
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
            message = "删除后，这条消息不会再出现在对话和之后的上下文里。",
            confirmLabel = "删除",
            destructive = true,
            onConfirm = {
                onDeleteMessage(pendingDelete.id)
                confirmDelete = null
            },
            onDismiss = { confirmDelete = null },
        )
    }

    if (confirmDeleteChat) {
        RujiuConfirmDialog(
            title = "删除这段对话？",
            message = "对话里的消息、摘要、记忆和用量都会被清除，无法恢复。人物档案会保留。",
            confirmLabel = "删除对话",
            destructive = true,
            onConfirm = {
                confirmDeleteChat = false
                onDeleteChat()
            },
            onDismiss = { confirmDeleteChat = false },
        )
    }
}

internal fun messagesLastGenerated(messages: List<Message>): Message? =
    messages.lastOrNull {
        it.senderType == SenderType.PERSONA && it.source == MessageSource.GENERATED && it.state == MessageState.SENT
    }

@Composable
private fun ChatHeader(
    name: String,
    subtitle: String,
    avatarUri: String? = null,
    onBack: () -> Unit,
    onOpenPersona: (() -> Unit)?,
    onOpenMemory: () -> Unit,
    onDeleteChat: () -> Unit,
) {
    val colors = LocalRujiuColors.current
    var menuOpen by remember { mutableStateOf(false) }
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
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier =
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(RujiuRadii.small))
                        .let { if (onOpenPersona != null) it.clickable(onClick = onOpenPersona) else it },
            ) {
                ChatAvatar(name = name, avatarUri = avatarUri, size = 36.dp)
                Spacer(Modifier.width(RujiuSpacing.sm))
                Column {
                    Text(
                        text = name,
                        style = RujiuType.headline,
                        color = colors.label,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = subtitle,
                        style = RujiuType.caption,
                        color = colors.labelSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Box {
                RujiuIconButton(
                    icon = Icons.Filled.MoreVert,
                    contentDescription = "对话操作",
                    onClick = { menuOpen = true },
                    tint = colors.label,
                )
                DropdownMenu(
                    expanded = menuOpen,
                    onDismissRequest = { menuOpen = false },
                    containerColor = colors.surfaceElevated,
                ) {
                    DropdownMenuItem(
                        text = { Text(text = "记忆与背景", color = colors.label, style = RujiuType.body) },
                        onClick = {
                            menuOpen = false
                            onOpenMemory()
                        },
                    )
                    if (onOpenPersona != null) {
                        DropdownMenuItem(
                            text = { Text(text = "TA 的档案", color = colors.label, style = RujiuType.body) },
                            onClick = {
                                menuOpen = false
                                onOpenPersona()
                            },
                        )
                    }
                    DropdownMenuItem(
                        text = { Text(text = "删除这段对话", color = colors.destructive, style = RujiuType.body) },
                        onClick = {
                            menuOpen = false
                            onDeleteChat()
                        },
                    )
                }
            }
        }
        RujiuDivider()
    }
}

@Composable
internal fun ChatTimeDivider(createdAt: Long) {
    val colors = LocalRujiuColors.current
    Box(Modifier.fillMaxWidth().padding(vertical = RujiuSpacing.sm), contentAlignment = Alignment.Center) {
        Text(text = formatChatMessageTime(createdAt), style = RujiuType.caption, color = colors.labelTertiary)
    }
}

@Composable
internal fun ChatSystemLine(text: String) {
    val colors = LocalRujiuColors.current
    Box(Modifier.fillMaxWidth().padding(vertical = RujiuSpacing.xs), contentAlignment = Alignment.Center) {
        Text(
            text = text.ifBlank { "系统消息" },
            style = RujiuType.caption,
            color = colors.labelSecondary,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = RujiuSpacing.xl),
        )
    }
}

@Composable
internal fun MessageBubbleRow(
    message: Message,
    isSelf: Boolean,
    personaName: String,
    showAvatar: Boolean,
    replyText: String?,
    onLongPress: (Message) -> Unit,
    onRetryFailed: ((String) -> Unit)?,
    avatarLabel: String? = null,
) {
    val colors = LocalRujiuColors.current
    val bubbleColor = if (isSelf) colors.bubbleSelf else colors.bubbleOther
    val textColor = if (isSelf) colors.bubbleSelfText else colors.bubbleOtherText
    val shape =
        if (isSelf) {
            RoundedCornerShape(RujiuRadii.bubble, RujiuRadii.bubble, 6.dp, RujiuRadii.bubble)
        } else {
            RoundedCornerShape(RujiuRadii.bubble, RujiuRadii.bubble, RujiuRadii.bubble, 6.dp)
        }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val maxBubbleWidth: Dp = (maxWidth * 0.76f).coerceAtLeast(140.dp)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = if (isSelf) Arrangement.End else Arrangement.Start,
            verticalAlignment = Alignment.Top,
        ) {
            if (!isSelf) {
                if (showAvatar) {
                    RujiuAvatar(name = avatarLabel ?: message.senderName.ifBlank { personaName }, size = 32.dp)
                } else {
                    Spacer(Modifier.size(32.dp))
                }
                Spacer(Modifier.width(RujiuSpacing.sm))
            }
            Column(horizontalAlignment = if (isSelf) Alignment.End else Alignment.Start) {
                if (!isSelf && showAvatar && message.senderName.isNotBlank()) {
                    Text(
                        text = message.senderName,
                        style = RujiuType.caption,
                        color = colors.labelSecondary,
                        modifier = Modifier.padding(start = RujiuSpacing.xs, bottom = RujiuSpacing.xxs),
                    )
                }
                Column(
                    modifier =
                        Modifier
                            .widthIn(max = maxBubbleWidth)
                            .clip(shape)
                            .background(bubbleColor)
                            .combinedClickable(onClick = {}, onLongClick = { onLongPress(message) })
                            .padding(horizontal = RujiuSpacing.md, vertical = RujiuSpacing.sm),
                ) {
                    if (replyText != null) {
                        Text(
                            text = "回复：$replyText",
                            style = RujiuType.caption,
                            color = textColor.copy(alpha = 0.75f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier =
                                Modifier
                                    .padding(bottom = RujiuSpacing.xs)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(textColor.copy(alpha = 0.12f))
                                    .padding(horizontal = RujiuSpacing.sm, vertical = RujiuSpacing.xs),
                        )
                    }
                    Text(text = messageDisplayText(message), style = RujiuType.body, color = textColor)
                }
                if (message.state == MessageState.FAILED && onRetryFailed != null) {
                    Row(
                        modifier =
                            Modifier
                                .heightIn(min = 40.dp)
                                .clip(RoundedCornerShape(RujiuRadii.small))
                                .clickable(enabled = true) { onRetryFailed(message.id) }
                                .padding(horizontal = RujiuSpacing.xs, vertical = RujiuSpacing.xxs),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(text = "!", style = RujiuType.caption, color = colors.destructive)
                        Spacer(Modifier.width(RujiuSpacing.xs))
                        Text(
                            text = "未发送 · 点击重试",
                            style = RujiuType.caption,
                            color = colors.destructive,
                        )
                    }
                }
            }
            if (isSelf) Spacer(Modifier.width(RujiuSpacing.xs))
        }
    }
}

@Composable
internal fun BreathingTypingBubble(name: String) {
    val colors = LocalRujiuColors.current
    val transition = rememberInfiniteTransition(label = "typingDots")
    val dotAlphas =
        (0 until 3).map { index ->
            transition.animateFloat(
                initialValue = 0.25f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(tween(durationMillis = 650, delayMillis = index * 180), RepeatMode.Reverse),
                label = "typingDot$index",
            )
        }
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = RujiuSpacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RujiuAvatar(name = name, size = 32.dp)
        Spacer(Modifier.width(RujiuSpacing.sm))
        Row(
            modifier =
                Modifier
                    .clip(RoundedCornerShape(RujiuRadii.bubble, RujiuRadii.bubble, RujiuRadii.bubble, 6.dp))
                    .background(colors.bubbleOther)
                    .padding(horizontal = RujiuSpacing.md, vertical = RujiuSpacing.md),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            dotAlphas.forEach { alphaState ->
                Box(
                    Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(colors.bubbleOtherText.copy(alpha = alphaState.value)),
                )
            }
        }
        Spacer(Modifier.width(RujiuSpacing.sm))
        Text(text = "正在输入…", style = RujiuType.caption, color = colors.labelTertiary)
    }
}

@Composable
internal fun NewMessagesPill(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalRujiuColors.current
    Box(
        modifier =
            modifier
                .clip(CircleShape)
                .background(colors.surfaceElevated)
                .border(1.dp, colors.outline, CircleShape)
                .clickable(onClick = onClick)
                .padding(horizontal = RujiuSpacing.md, vertical = RujiuSpacing.xs),
    ) {
        Text(text = "↓ 有新消息", style = RujiuType.caption, color = colors.label)
    }
}

@Composable
private fun InlineStatusArea(
    error: String?,
    needsConnect: Boolean,
    notice: String?,
    noticeWarning: Boolean,
    deletedMessage: Message?,
    onRetry: () -> Unit,
    onOpenConnect: () -> Unit,
    onUndoDelete: () -> Unit,
) {
    val colors = LocalRujiuColors.current
    Column(Modifier.fillMaxWidth().padding(horizontal = RujiuSpacing.md)) {
        if (deletedMessage != null) {
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = RujiuSpacing.xxs)
                        .clip(RoundedCornerShape(RujiuRadii.small))
                        .background(colors.fill)
                        .padding(horizontal = RujiuSpacing.md, vertical = RujiuSpacing.xs),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(text = "已删除一条消息", style = RujiuType.footnote, color = colors.label, modifier = Modifier.weight(1f))
                RujiuButton(text = "撤销", onClick = onUndoDelete, style = RujiuButtonStyle.Text)
            }
        }
        if (error != null) {
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = RujiuSpacing.xxs)
                        .clip(RoundedCornerShape(RujiuRadii.small))
                        .background(if (needsConnect) colors.warningSoft else colors.destructiveSoft)
                        .padding(horizontal = RujiuSpacing.md, vertical = RujiuSpacing.xs),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = error,
                    style = RujiuType.footnote,
                    color = colors.label,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (needsConnect) {
                    RujiuButton(text = "模型连接", onClick = onOpenConnect, style = RujiuButtonStyle.Text)
                }
                RujiuButton(text = "重试", onClick = onRetry, style = RujiuButtonStyle.Text)
            }
        } else if (notice != null) {
            RujiuNotice(
                text = notice,
                tone = if (noticeWarning) NoticeTone.Warning else NoticeTone.Neutral,
                modifier = Modifier.padding(vertical = RujiuSpacing.xxs),
            )
        }
    }
}

@Composable
internal fun ChatComposerBar(
    input: String,
    generating: Boolean,
    maxLength: Int,
    onInputChange: (String) -> Unit,
    onSend: () -> Unit,
    onStop: () -> Unit,
    leading: (@Composable () -> Unit)? = null,
) {
    val colors = LocalRujiuColors.current
    val overLimit = input.length > maxLength
    RujiuDivider()
    Column(Modifier.fillMaxWidth().padding(horizontal = RujiuSpacing.md, vertical = RujiuSpacing.xs)) {
        Row(verticalAlignment = Alignment.Bottom) {
            leading?.invoke()
            BasicTextField(
                value = input,
                onValueChange = onInputChange,
                textStyle = RujiuType.body.copy(color = colors.label),
                cursorBrush = SolidColor(colors.accent),
                maxLines = 4,
                modifier =
                    Modifier
                        .weight(1f)
                        .heightIn(min = 46.dp, max = 120.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(colors.surfaceElevated)
                        .border(1.dp, if (overLimit) colors.destructive else colors.outline, RoundedCornerShape(22.dp))
                        .padding(horizontal = RujiuSpacing.md, vertical = RujiuSpacing.sm),
            )
            Spacer(Modifier.width(RujiuSpacing.sm))
            if (generating) {
                RujiuIconButton(
                    icon = Icons.Filled.Stop,
                    contentDescription = "停止生成",
                    onClick = onStop,
                    tint = colors.label,
                )
            }
            if (input.isNotBlank()) {
                RujiuIconButton(
                    icon = Icons.AutoMirrored.Filled.Send,
                    contentDescription = "发送",
                    onClick = onSend,
                    enabled = !overLimit,
                    tint = if (overLimit) colors.labelTertiary else colors.accent,
                )
            }
        }
        Text(
            text =
                if (overLimit) {
                    "超出最多 $maxLength 字，请删减后再发送"
                } else {
                    "长按消息可复制或删除"
                },
            style = RujiuType.caption,
            color = if (overLimit) colors.destructive else colors.labelTertiary,
            modifier = Modifier.padding(start = RujiuSpacing.xs, top = 2.dp),
        )
    }
}

@Composable
internal fun MemoryAndContextSheet(
    context: AssembledContext?,
    memories: List<MemoryItem>,
    summaryText: String?,
    onToggleMemory: (MemoryItem, Boolean) -> Unit,
    onDeleteMemory: (String) -> Unit,
    onRefresh: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = LocalRujiuColors.current
    var showAdvanced by remember { mutableStateOf(false) }
    var confirmDeleteId by remember { mutableStateOf<String?>(null) }

    RujiuBottomSheet(onDismissRequest = onDismiss, title = "记忆与背景") {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
        ) {
            Text(text = "TA 记住的事", style = RujiuType.headline, color = colors.label)
            Spacer(Modifier.height(RujiuSpacing.sm))
            if (memories.isEmpty()) {
                Text(
                    text = "TA 还没记住特别的事。聊到重要的事后，会出现在这里。",
                    style = RujiuType.footnote,
                    color = colors.labelSecondary,
                )
            } else {
                memories.take(50).forEach { item ->
                    Row(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .padding(vertical = RujiuSpacing.xs)
                                .clip(RoundedCornerShape(RujiuRadii.small))
                                .background(colors.fill)
                                .padding(RujiuSpacing.md),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(text = item.text, style = RujiuType.body, color = colors.label)
                            Spacer(Modifier.height(RujiuSpacing.xxs))
                            Text(
                                text = "${memoryScopeLabel(item)} · ${formatChatListTime(item.updatedAt)}",
                                style = RujiuType.caption,
                                color = colors.labelSecondary,
                            )
                        }
                        Spacer(Modifier.width(RujiuSpacing.sm))
                        RujiuSwitch(
                            checked = item.enabled,
                            onCheckedChange = { onToggleMemory(item, it) },
                            contentDescription = "启用这条记忆",
                        )
                        RujiuIconButton(
                            icon = Icons.Filled.Delete,
                            contentDescription = "删除这条记忆",
                            onClick = { confirmDeleteId = item.id },
                            tint = colors.destructive,
                        )
                    }
                }
            }

            Spacer(Modifier.height(RujiuSpacing.lg))
            Text(text = "你们的背景摘要", style = RujiuType.headline, color = colors.label)
            Spacer(Modifier.height(RujiuSpacing.sm))
            if (summaryText.isNullOrBlank()) {
                Text(
                    text = "聊得多了之后，这里会整理出你们最近的背景摘要。",
                    style = RujiuType.footnote,
                    color = colors.labelSecondary,
                )
            } else {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(RujiuRadii.small))
                        .background(colors.fill)
                        .padding(RujiuSpacing.md),
                ) {
                    Text(text = summaryText, style = RujiuType.body, color = colors.label)
                }
            }

            Spacer(Modifier.height(RujiuSpacing.lg))
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(RujiuRadii.small))
                        .clickable { showAdvanced = !showAdvanced }
                        .padding(vertical = RujiuSpacing.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(text = "高级信息", style = RujiuType.body, color = colors.label, modifier = Modifier.weight(1f))
                Icon(
                    imageVector = if (showAdvanced) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                    contentDescription = if (showAdvanced) "收起高级信息" else "展开高级信息",
                    tint = colors.labelSecondary,
                )
            }
            if (showAdvanced) {
                if (context == null) {
                    Text(
                        text = "还没有可显示的估算。",
                        style = RujiuType.footnote,
                        color = colors.labelSecondary,
                    )
                    Spacer(Modifier.height(RujiuSpacing.sm))
                    RujiuButton(text = "刷新估算", onClick = onRefresh, style = RujiuButtonStyle.Tinted)
                } else {
                    ContextLine("模型总容量（估算）", "约 ${context.windowTokens} 词量")
                    ContextLine("本轮可用（估算）", "约 ${context.availableTokens} 词量")
                    ContextLine("已用估算", "约 ${context.usedTokens} 词量")
                    val layers = listOf(context.layers.l1, context.layers.l2, context.layers.l3, context.layers.l4, context.layers.l5)
                    layers.forEachIndexed { index, value ->
                        ContextLine("${contextLayerHumanLabel(index + 1)}（估算）", "$value")
                    }
                    if (context.retrieved.isNotEmpty()) {
                        Spacer(Modifier.height(RujiuSpacing.sm))
                        Text(text = "本轮用到的相关片段", style = RujiuType.footnote, color = colors.labelSecondary)
                        context.retrieved.take(6).forEach { hit ->
                            Text(
                                text = hit.title,
                                style = RujiuType.caption,
                                color = colors.accent,
                                modifier = Modifier.padding(top = RujiuSpacing.xs),
                            )
                            Text(
                                text = hit.text,
                                style = RujiuType.caption,
                                color = colors.labelSecondary,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Spacer(Modifier.height(RujiuSpacing.sm))
                    Text(
                        text = "注：词量为本地粗估（token 口径：窗口 ${context.windowTokens} / 已用 ${context.usedTokens}），精确消耗见「我的 → 用量」。",
                        style = RujiuType.caption,
                        color = colors.labelTertiary,
                    )
                }
            }
            Spacer(Modifier.height(RujiuSpacing.md))
        }
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(RujiuSpacing.sm),
        ) {
            RujiuButton(text = "关闭", onClick = onDismiss, style = RujiuButtonStyle.Text)
            RujiuButton(text = "刷新估算", onClick = onRefresh, style = RujiuButtonStyle.Tinted)
        }
    }

    confirmDeleteId?.let { id ->
        RujiuConfirmDialog(
            title = "删除这条记忆？",
            message = "删除后，TA 之后聊天时不会再记得这件事。",
            confirmLabel = "删除",
            destructive = true,
            onConfirm = {
                confirmDeleteId = null
                onDeleteMemory(id)
            },
            onDismiss = { confirmDeleteId = null },
        )
    }
}

@Composable
private fun ContextLine(
    label: String,
    value: String,
) {
    val colors = LocalRujiuColors.current
    Row(Modifier.fillMaxWidth().padding(vertical = RujiuSpacing.xxs)) {
        Text(text = label, style = RujiuType.footnote, color = colors.labelSecondary, modifier = Modifier.weight(1f))
        Text(text = value, style = RujiuType.footnote, color = colors.label)
    }
}

internal fun messageDisplayText(message: Message): String {
    val text = message.text.trim()
    if (message.kind == MessageKind.TEXT) return text.ifBlank { "（空消息）" }
    val label =
        when (message.kind) {
            MessageKind.IMAGE -> "图片"
            MessageKind.STICKER -> "表情"
            MessageKind.VOICE -> "语音"
            MessageKind.VIDEO -> "视频"
            MessageKind.FILE -> "文件"
            MessageKind.LINK -> "链接"
            MessageKind.LOCATION -> "位置"
            MessageKind.TRANSFER -> "转账"
            MessageKind.RED_PACKET -> "红包"
            MessageKind.CALL -> "通话"
            MessageKind.SYSTEM -> "系统消息"
            MessageKind.MERGED_FORWARD -> "合并转发"
            MessageKind.UNKNOWN -> "未知消息"
            MessageKind.TEXT -> "消息"
        }
    return if (text.isBlank()) label else "$label · $text"
}

private const val CHAT_TIME_GAP_MS = 5 * 60 * 1000L
