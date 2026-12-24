package app.rujiu.android.privacy

import app.rujiu.android.chat.ui.DraftStore
import app.rujiu.android.chat.ui.InMemoryDraftStore
import app.rujiu.android.core.db.RujiuDao
import app.rujiu.android.core.model.Chat
import app.rujiu.android.core.model.ChatKind
import app.rujiu.android.core.model.Message
import app.rujiu.android.core.model.Persona
import app.rujiu.android.gateway.UsageRepository
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.lang.reflect.Proxy

/**
 * CascadeDeleter must drop plaintext chat drafts in lockstep with the rows it deletes, but only
 * for chats the cascade actually removed.
 */
class CascadeDeleterPrivacyTest {
    @get:Rule
    val temp = TemporaryFolder()

    /** Records draft clears in the same call log as DB work so ordering can be asserted. */
    private class RecordingDraftStore(
        private val delegate: DraftStore,
        private val calls: MutableList<String>,
    ) : DraftStore {
        override fun read(chatId: String): String = delegate.read(chatId)

        override fun write(
            chatId: String,
            draft: String,
        ) = delegate.write(chatId, draft)

        override fun clear(chatId: String) {
            calls += "draft.clear:$chatId"
            delegate.clear(chatId)
        }

        override fun clearAll() {
            calls += "draft.clearAll"
            delegate.clearAll()
        }
    }

    private inner class Harness(
        private val chats: Map<String, Chat> = emptyMap(),
        private val personas: Map<String, Persona> = emptyMap(),
        private val messages: Map<String, List<Message>> = emptyMap(),
        private val personaMediaUris: List<String> = emptyList(),
        /** Simulates the ids deletePersonaCascade reports it removed inside its transaction. */
        private val chatsRemovedByPersonaCascade: List<String> = emptyList(),
        private val failChatCascade: Boolean = false,
        private val failPersonaCascade: Boolean = false,
    ) {
        val calls = mutableListOf<String>()
        val drafts = InMemoryDraftStore()

        private val dao: RujiuDao =
            Proxy.newProxyInstance(
                RujiuDao::class.java.classLoader,
                arrayOf(RujiuDao::class.java),
            ) { _, method, args ->
                when (method.name) {
                    "getChat" -> {
                        chats[args?.get(0)]
                    }

                    "messages" -> {
                        messages[args?.get(0)] ?: emptyList<Message>()
                    }

                    "deleteChatCascade" -> {
                        if (failChatCascade) throw IllegalStateException("db cascade failed")
                        calls += "db.deleteChatCascade:${args?.get(0)}"
                        Unit
                    }

                    "listPersonas" -> {
                        personas.values.toList()
                    }

                    "getPersona" -> {
                        personas[args?.get(0)]
                    }

                    "mediaUrisForPersona" -> {
                        personaMediaUris
                    }

                    "deletePersonaCascade" -> {
                        if (failPersonaCascade) throw IllegalStateException("db cascade failed")
                        calls += "db.deletePersonaCascade:${args?.get(0)}"
                        chatsRemovedByPersonaCascade
                    }

                    "hashCode" -> {
                        System.identityHashCode(this)
                    }

                    "equals" -> {
                        false
                    }

                    "toString" -> {
                        "FakeRujiuDao"
                    }

                    else -> {
                        error("Unexpected DAO call in test: ${method.name}")
                    }
                }
            } as RujiuDao

        val deleter =
            CascadeDeleter(
                dao = dao,
                storage = PrivateStorage(temp.newFolder(), temp.newFolder()),
                usageRepository = UsageRepository(),
                draftStore = RecordingDraftStore(drafts, calls),
            )
    }

    @Test
    fun `deleteChat clears its draft only after the cascade succeeds`() =
        runBlocking {
            val h = Harness(chats = mapOf("c1" to Chat(id = "c1", kind = ChatKind.DIRECT, title = "私聊")))
            h.drafts.write("c1", "要删的草稿")
            h.drafts.write("c2", "别的聊天草稿")

            h.deleter.deleteChat("c1")

            assertEquals("", h.drafts.read("c1"))
            assertEquals("别的聊天草稿", h.drafts.read("c2"))
            assertTrue(h.calls.contains("db.deleteChatCascade:c1"))
            assertTrue(h.calls.indexOf("db.deleteChatCascade:c1") < h.calls.indexOf("draft.clear:c1"))
            assertFalse(h.calls.contains("draft.clear:c2"))
        }

    @Test
    fun `deleteChat leaves the draft alone when the chat is missing`() =
        runBlocking {
            val h = Harness()
            h.drafts.write("c1", "保留")

            h.deleter.deleteChat("c1")

            assertEquals("保留", h.drafts.read("c1"))
            assertTrue(h.calls.isEmpty())
        }

    @Test
    fun `deleteChat leaves the draft alone when the database cascade fails`() =
        runBlocking {
            val h =
                Harness(
                    chats = mapOf("c1" to Chat(id = "c1", kind = ChatKind.DIRECT, title = "私聊")),
                    failChatCascade = true,
                )
            h.drafts.write("c1", "保留")

            val result = runCatching { h.deleter.deleteChat("c1") }

            assertTrue(result.isFailure)
            assertEquals("保留", h.drafts.read("c1"))
            assertFalse(h.calls.any { it.startsWith("draft.clear") })
        }

    @Test
    fun `deletePersona clears drafts of deleted chats and keeps surviving group drafts`() =
        runBlocking {
            val h =
                Harness(
                    personas = mapOf("p1" to Persona(id = "p1", name = "阿梨")),
                    chatsRemovedByPersonaCascade = listOf("direct-1", "solo-group"),
                )
            h.drafts.write("direct-1", "私聊草稿")
            h.drafts.write("solo-group", "只剩一人群的草稿")
            h.drafts.write("shared-group", "还有别人的群草稿")
            h.drafts.write("unrelated", "无关草稿")

            h.deleter.deletePersona("p1")

            assertEquals("", h.drafts.read("direct-1"))
            assertEquals("", h.drafts.read("solo-group"))
            assertEquals("还有别人的群草稿", h.drafts.read("shared-group"))
            assertEquals("无关草稿", h.drafts.read("unrelated"))
            assertTrue(h.calls.indexOf("db.deletePersonaCascade:p1") < h.calls.indexOf("draft.clear:direct-1"))
            assertTrue(h.calls.indexOf("db.deletePersonaCascade:p1") < h.calls.indexOf("draft.clear:solo-group"))
            assertFalse(h.calls.contains("draft.clear:shared-group"))
            assertFalse(h.calls.contains("draft.clear:unrelated"))
        }

    @Test
    fun `deletePersona leaves every draft alone when the persona is missing`() =
        runBlocking {
            val h = Harness(chatsRemovedByPersonaCascade = listOf("direct-1"))
            h.drafts.write("direct-1", "保留")

            h.deleter.deletePersona("p1")

            assertEquals("保留", h.drafts.read("direct-1"))
            assertTrue(h.calls.isEmpty())
        }

    @Test
    fun `deletePersona keeps drafts when the database cascade fails`() =
        runBlocking {
            val h =
                Harness(
                    personas = mapOf("p1" to Persona(id = "p1", name = "阿梨")),
                    chatsRemovedByPersonaCascade = listOf("direct-1"),
                    failPersonaCascade = true,
                )
            h.drafts.write("direct-1", "草稿")

            val result = runCatching { h.deleter.deletePersona("p1") }

            assertTrue(result.isFailure)
            assertEquals("草稿", h.drafts.read("direct-1"))
            assertFalse(h.calls.any { it.startsWith("draft.clear") })
        }
}
