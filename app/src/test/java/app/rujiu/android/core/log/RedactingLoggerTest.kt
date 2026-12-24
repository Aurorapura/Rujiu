package app.rujiu.android.core.log

import app.rujiu.android.core.model.Chat
import app.rujiu.android.core.model.ChatKind
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RedactingLoggerTest {
    @Test
    fun `sensitive keys are redacted and credential-shaped values are scrubbed`() {
        val lines = mutableListOf<String>()
        val logger = RedactingLogger { lines += it }
        logger.info(
            "chat_send",
            mapOf(
                "model" to "deepseek-chat",
                "apiKey" to "sk-abcdefghi123456789",
                "text" to "my private draft",
                "note" to "Bearer abc123.def456",
            ),
        )
        val line = lines.single()
        assertTrue(line.contains("event=chat_send"))
        assertTrue(line.contains("model=deepseek-chat"))
        assertFalse(line.contains("sk-abcdefghi123456789"))
        assertFalse(line.contains("my private draft"))
        assertFalse(line.contains("abc123.def456"))
        assertTrue(line.contains("[REDACTED]"))
    }

    @Test
    fun `formatting collapses control characters into one log line`() {
        val formatted = RedactingLogger.format("event\nnext", mapOf("note" to "one\ntwo\tthree"))
        assertFalse(formatted.contains("\n"))
        assertFalse(formatted.contains("\t"))
    }

    @Test
    fun `empty fields produce only the event name`() {
        val line = RedactingLogger.format("startup", emptyMap())
        assertTrue(line == "event=startup")
    }

    @Test
    fun `a normal chat title can be logged without redaction`() {
        val chat = Chat(id = "c1", kind = ChatKind.DIRECT, title = "阿哲")
        val line = RedactingLogger.format("chat_open", mapOf("chat" to chat.id, "title" to chat.title))
        assertTrue(line.contains("chat=c1"))
        assertTrue(line.contains("title=阿哲"))
    }
}
