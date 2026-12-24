package app.rujiu.android.core.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class IdsTest {
    @Test
    fun `source id gives a deterministic per-chat message id`() {
        val first = Ids.importedMessageId("chat-a", "m-42", 1000L, "alice", "TEXT", "hi")
        val again = Ids.importedMessageId("chat-a", "m-42", 2000L, "bob", "IMAGE", "bye")
        assertEquals(first, again)
        assertTrue(first.startsWith("imp-"))
        assertEquals(36, first.length)
    }

    @Test
    fun `same source id in another chat does not collide`() {
        val one = Ids.importedMessageId("chat-a", "m-42", 0L, "", "TEXT", "")
        val two = Ids.importedMessageId("chat-b", "m-42", 0L, "", "TEXT", "")
        assertNotEquals(one, two)
    }

    @Test
    fun `missing source id falls back to canonical content identity`() {
        val one = Ids.importedMessageId("chat-a", null, 1000L, "alice", "TEXT", "hi", "")
        val same = Ids.importedMessageId("chat-a", "  ", 1000L, "alice", "TEXT", "hi", "")
        val changed = Ids.importedMessageId("chat-a", null, 1001L, "alice", "TEXT", "hi", "")
        assertEquals(one, same)
        assertNotEquals(one, changed)
    }

    @Test
    fun `sha256 is lowercase hex of the known empty vector`() {
        assertEquals(
            "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
            Ids.sha256(""),
        )
    }

    @Test
    fun `generated ids are prefixed and unique`() {
        val ids = List(100) { Ids.newMessageId() }.toSet()
        assertEquals(100, ids.size)
        assertTrue(ids.all { it.startsWith("msg-") })
    }
}
