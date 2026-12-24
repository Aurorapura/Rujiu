package app.rujiu.android.chat.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class DraftStoreTest {
    @Test
    fun `in-memory store clears one draft without touching the others`() {
        val store = InMemoryDraftStore()
        store.write("chat-1", "第一条草稿")
        store.write("chat-2", "第二条草稿")

        store.clear("chat-1")

        assertEquals("", store.read("chat-1"))
        assertEquals("第二条草稿", store.read("chat-2"))
    }

    @Test
    fun `in-memory store clearAll drops every draft`() {
        val store = InMemoryDraftStore()
        store.write("chat-1", "第一条草稿")
        store.write("chat-2", "第二条草稿")
        store.write("chat-3", "第三条草稿")

        store.clearAll()

        assertFalse(store.read("chat-1").isNotEmpty())
        assertFalse(store.read("chat-2").isNotEmpty())
        assertFalse(store.read("chat-3").isNotEmpty())
        // Writes still work after a wipe.
        store.write("chat-1", "新的草稿")
        assertEquals("新的草稿", store.read("chat-1"))
        assertEquals("", store.read("chat-2"))
    }
}
