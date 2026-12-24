package app.rujiu.android.chat.ui

import app.rujiu.android.core.model.MemoryItem
import app.rujiu.android.core.model.MemoryScope
import app.rujiu.android.core.model.Message
import app.rujiu.android.core.model.SenderType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class ChatPanelLogicTest {
    private fun dayStart(ms: Long): Long =
        Calendar
            .getInstance()
            .apply {
                timeInMillis = ms
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }.timeInMillis

    @Test
    fun `chat list time uses today yesterday and month-day`() {
        val now = dayStart(System.currentTimeMillis()) + 12L * 3600 * 1000 // local noon today
        val sameDay = now - 2L * 3600 * 1000
        assertEquals("今天 10:00", formatChatListTime(sameDay, now))
        assertEquals("昨天", formatChatListTime(now - 24L * 3600 * 1000, now))
        val date = SimpleDateFormat("M月d日", Locale.getDefault()).format(Date(now - 5L * 24 * 3600 * 1000))
        assertEquals(date, formatChatListTime(now - 5L * 24 * 3600 * 1000, now))
    }

    @Test
    fun `context layer labels are plain Chinese`() {
        // L1 system prompt, L2 memories, L3 rolling summary, L4 recent messages, L5 retrieved snippets.
        assertEquals("TA 的说话规则", contextLayerHumanLabel(1))
        assertEquals("TA 记住的事", contextLayerHumanLabel(2))
        assertEquals("你们的背景摘要", contextLayerHumanLabel(3))
        assertEquals("最近聊的内容", contextLayerHumanLabel(4))
        assertEquals("相关记忆片段", contextLayerHumanLabel(5))
    }

    @Test
    fun `memory scope label falls back to readable label`() {
        assertEquals("这段对话的记忆", memoryScopeLabel(MemoryItem(id = "m1", scope = MemoryScope.CHAT, text = "x")))
        assertEquals("TA 的个人记忆", memoryScopeLabel(MemoryItem(id = "m2", scope = MemoryScope.PERSONA, text = "x")))
        assertEquals("你们共享的记忆", memoryScopeLabel(MemoryItem(id = "m3", scope = MemoryScope.GLOBAL, text = "x")))
    }

    @Test
    fun `memory filter keeps relevant persona chat and global items newest first`() {
        val all =
            listOf(
                MemoryItem(id = "other", scope = MemoryScope.PERSONA, personaId = "p2", text = "别人", updatedAt = 100),
                MemoryItem(id = "mine", scope = MemoryScope.PERSONA, personaId = "p1", text = "我的", updatedAt = 200),
                MemoryItem(id = "chat", scope = MemoryScope.CHAT, chatId = "c1", text = "这段", updatedAt = 300),
                MemoryItem(id = "otherChat", scope = MemoryScope.CHAT, chatId = "c2", text = "别的", updatedAt = 400),
                MemoryItem(id = "global", scope = MemoryScope.GLOBAL, text = "共享", updatedAt = 50),
            )
        val filtered = filterChatRelatedMemories(all, personaId = "p1", chatId = "c1")
        assertEquals(listOf("chat", "mine", "global"), filtered.map { it.id })
    }

    @Test
    fun `input length error reports the limit only when exceeded`() {
        assertEquals(null, inputLengthError("四".repeat(10), 10))
        assertTrue(inputLengthError("四".repeat(11), 10)!!.contains("10"))
    }

    @Test
    fun `draft store keeps drafts per chat and clears on send`() {
        val store = InMemoryDraftStore()
        store.write("chat-1", "第一条草稿")
        store.write("chat-2", "第二条草稿")
        assertEquals("第一条草稿", store.read("chat-1"))
        assertEquals("第二条草稿", store.read("chat-2"))
        store.clear("chat-1")
        assertEquals("", store.read("chat-1"))
        assertEquals("第二条草稿", store.read("chat-2"))
        store.write("chat-2", "")
        assertEquals("", store.read("chat-2"))
        assertFalse(store.read("missing").isNotEmpty())
    }

    private fun msg(
        id: String,
        sender: SenderType,
        text: String = id,
    ) = Message(id = id, chatId = "c1", senderType = sender, text = text)

    @Test
    fun `own message just sent is followed even when the ime made isAtBottom false`() {
        val before = listOf(msg("m1", SenderType.PERSONA), msg("m2", SenderType.SELF))
        // IME opened, the viewport shrank, so the layout-derived flag is false although the user
        // sent this message from the composer.
        val after = before + msg("m3", SenderType.SELF, "刚发的")
        assertTrue(
            shouldFollowNewest(
                previousCount = before.size,
                previousLastId = before.last().id,
                messages = after,
                generating = true,
                wasAtBottom = false,
            ),
        )
        // The reply's typing indicator must keep following too: size is unchanged, the flag now true.
        assertTrue(
            shouldFollowNewest(
                previousCount = after.size,
                previousLastId = after.last().id,
                messages = after,
                generating = true,
                wasAtBottom = true,
            ),
        )
    }

    @Test
    fun `incoming message keeps the new messages pill while reading history`() {
        val before = listOf(msg("m1", SenderType.PERSONA), msg("m2", SenderType.SELF))
        val after = before + msg("m3", SenderType.PERSONA, "对方的新消息")
        assertFalse(
            shouldFollowNewest(
                previousCount = before.size,
                previousLastId = before.last().id,
                messages = after,
                generating = false,
                wasAtBottom = false,
            ),
        )
        assertFalse(
            shouldFollowNewest(
                previousCount = before.size,
                previousLastId = before.last().id,
                messages = after,
                generating = true,
                wasAtBottom = false,
            ),
        )
    }

    @Test
    fun `at bottom always follows and empty idle list never scrolls`() {
        val after = listOf(msg("m1", SenderType.PERSONA), msg("m2", SenderType.SELF))
        assertTrue(
            shouldFollowNewest(
                previousCount = 1,
                previousLastId = "m1",
                messages = after,
                generating = false,
                wasAtBottom = true,
            ),
        )
        assertFalse(
            shouldFollowNewest(
                previousCount = 0,
                previousLastId = null,
                messages = emptyList(),
                generating = false,
                wasAtBottom = true,
            ),
        )
        assertTrue(
            shouldFollowNewest(
                previousCount = 0,
                previousLastId = null,
                messages = emptyList(),
                generating = true,
                wasAtBottom = true,
            ),
        )
    }

    @Test
    fun `an unchanged or re-emitted own message does not force a jump`() {
        val messages = listOf(msg("m1", SenderType.PERSONA), msg("m2", SenderType.SELF))
        assertFalse(
            shouldFollowNewest(
                previousCount = messages.size,
                previousLastId = "m2",
                messages = messages,
                generating = false,
                wasAtBottom = false,
            ),
        )
        // Same last message re-emitted (same id) with a smaller previous count is not a new send.
        assertFalse(
            shouldFollowNewest(
                previousCount = 1,
                previousLastId = "m2",
                messages = messages,
                generating = false,
                wasAtBottom = false,
            ),
        )
    }
}
