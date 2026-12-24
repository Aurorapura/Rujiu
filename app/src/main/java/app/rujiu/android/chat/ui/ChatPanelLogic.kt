package app.rujiu.android.chat.ui

import app.rujiu.android.core.error.AppErrorKind
import app.rujiu.android.core.model.MemoryItem
import app.rujiu.android.core.model.MemoryScope
import app.rujiu.android.core.model.Message
import app.rujiu.android.core.model.SenderType

/** Pure functions shared by ViewModels and unit tests (no Android framework needed). */

fun filterChatRelatedMemories(
    all: List<MemoryItem>,
    personaId: String?,
    chatId: String,
): List<MemoryItem> =
    all
        .filter { item ->
            when (item.scope) {
                MemoryScope.GLOBAL -> true
                MemoryScope.PERSONA -> item.personaId == null || (personaId != null && item.personaId == personaId)
                MemoryScope.CHAT -> item.chatId == null || item.chatId == chatId
            }
        }.sortedByDescending { it.updatedAt }

fun memoryScopeLabel(item: MemoryItem): String =
    when (item.scope) {
        MemoryScope.GLOBAL -> "你们共享的记忆"
        MemoryScope.PERSONA -> "TA 的个人记忆"
        MemoryScope.CHAT -> "这段对话的记忆"
    }

/** Human labels for L1–L5 layer breakdown inside the collapsed "高级信息" section. */
fun contextLayerHumanLabel(index: Int): String =
    when (index) {
        1 -> "TA 的说话规则"
        2 -> "TA 记住的事"
        3 -> "你们的背景摘要"
        4 -> "最近聊的内容"
        5 -> "相关记忆片段"
        else -> "背景内容"
    }

fun isNeedsConnectError(kind: AppErrorKind): Boolean = kind == AppErrorKind.UNAUTHORIZED || kind == AppErrorKind.FORBIDDEN

/**
 * Whether the direct-chat list should follow the newest item instead of raising the
 * "new messages" pill.
 *
 * [wasAtBottom] is derived from the last laid-out item, and it can flip to false without the
 * user scrolling away: opening the IME shrinks the list viewport before the next message
 * arrives. A message the user just sent (the only message whose sender is SELF that the list
 * receives live) must therefore always be followed into view, even when that check says false.
 * Messages from the other side keep the pill when the user is reading older history.
 */
fun shouldFollowNewest(
    previousCount: Int,
    previousLastId: String?,
    messages: List<Message>,
    generating: Boolean,
    wasAtBottom: Boolean,
): Boolean {
    if (messages.isEmpty() && !generating) return false
    val last = messages.lastOrNull()
    val ownJustSent =
        messages.size > previousCount &&
            last != null &&
            last.senderType == SenderType.SELF &&
            last.id != previousLastId
    return wasAtBottom || ownJustSent
}

fun inputLengthError(
    value: String,
    max: Int,
): String? = if (value.length > max) "超出最多 $max 字（当前 ${value.length} 字）" else null
