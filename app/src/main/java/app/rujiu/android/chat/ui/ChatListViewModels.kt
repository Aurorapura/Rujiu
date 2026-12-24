package app.rujiu.android.chat.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.rujiu.android.chat.data.ChatRepository
import app.rujiu.android.core.model.Chat
import app.rujiu.android.core.model.ChatKind
import app.rujiu.android.core.model.Message
import app.rujiu.android.core.model.MessageKind
import app.rujiu.android.core.model.MessageState
import app.rujiu.android.core.model.SenderType
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

data class ChatListEntry(
    val chat: Chat,
    val name: String,
    val relation: String,
    val preview: String,
    val previewTime: Long,
    val previewIsError: Boolean = false,
    /** Persona avatar URI for 1:1 chats; null for groups and personas without a photo. */
    val avatarUri: String? = null,
)

sealed interface ChatListUiState {
    data object Loading : ChatListUiState

    data class Ready(
        val entries: List<ChatListEntry>,
    ) : ChatListUiState

    data class Error(
        val message: String,
    ) : ChatListUiState
}

class ChatListViewModel(
    private val repo: ChatRepository,
) : ViewModel() {
    private val retryTick = MutableStateFlow(0)

    @OptIn(ExperimentalCoroutinesApi::class)
    val state: StateFlow<ChatListUiState> =
        retryTick
            .flatMapLatest { repo.observeChats() }
            .map<List<Chat>, ChatListUiState> { chats ->
                val entries =
                    chats.sortedByDescending { it.lastActivityAt }.map { chat ->
                        val members = repo.members(chat.id)
                        val member = members.firstOrNull { it.isAlive }
                        val persona = member?.personaId?.let { repo.getPersona(it) }
                        val last =
                            repo.messages(chat.id).lastOrNull { it.kind != MessageKind.SYSTEM } ?: repo.messages(chat.id).lastOrNull()
                        val isGroup = chat.kind == ChatKind.GROUP
                        ChatListEntry(
                            chat = chat,
                            name = if (!isGroup) persona?.name ?: member?.displayName ?: chat.title else chat.title,
                            relation =
                                if (isGroup) {
                                    "群聊 · ${members.count { it.isAlive }} 位人物"
                                } else {
                                    persona?.relation.orEmpty()
                                },
                            preview =
                                last?.let { msg ->
                                    previewText(msg, groupPrefix = isGroup && msg.senderType != SenderType.SELF)
                                } ?: "还没有消息，先说一句吧。",
                            previewTime = last?.createdAt ?: chat.lastActivityAt,
                            previewIsError =
                                last?.state == MessageState.FAILED || last?.kind == MessageKind.SYSTEM,
                            avatarUri = if (isGroup) null else persona?.avatarUri,
                        )
                    }
                ChatListUiState.Ready(entries)
            }.catch { throwable ->
                emit(ChatListUiState.Error(throwable.message ?: "读取对话失败。"))
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ChatListUiState.Loading)

    /** Re-subscribes to the repository flow for the error page's real retry action. */
    fun retry() {
        retryTick.value = retryTick.value + 1
    }
}

private fun previewText(
    message: Message,
    groupPrefix: Boolean,
): String {
    val text =
        message.text
            .trim()
            .lineSequence()
            .firstOrNull()
            .orEmpty()
            .ifBlank {
                when (message.kind) {
                    MessageKind.IMAGE -> "[图片]"
                    MessageKind.STICKER -> "[表情]"
                    MessageKind.VOICE -> "[语音]"
                    MessageKind.VIDEO -> "[视频]"
                    MessageKind.FILE -> "[文件]"
                    MessageKind.LINK -> "[链接]"
                    MessageKind.LOCATION -> "[位置]"
                    MessageKind.TRANSFER -> "[转账]"
                    MessageKind.RED_PACKET -> "[红包]"
                    MessageKind.CALL -> "[通话]"
                    MessageKind.SYSTEM -> "群公告已更新"
                    MessageKind.MERGED_FORWARD -> "[合并转发]"
                    MessageKind.UNKNOWN -> "[消息]"
                    MessageKind.TEXT -> "消息"
                }
            }
    val prefix =
        when {
            message.senderType == SenderType.SELF -> "我: "
            groupPrefix && message.senderName.isNotBlank() -> "${message.senderName}: "
            else -> ""
        }
    return prefix + text.take(80)
}
