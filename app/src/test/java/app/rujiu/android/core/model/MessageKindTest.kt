package app.rujiu.android.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MessageKindTest {
    @Test
    fun `normalized message taxonomy has exactly the fourteen specified kinds`() {
        assertEquals(
            listOf(
                "TEXT",
                "IMAGE",
                "STICKER",
                "VOICE",
                "VIDEO",
                "FILE",
                "LINK",
                "LOCATION",
                "TRANSFER",
                "RED_PACKET",
                "CALL",
                "SYSTEM",
                "MERGED_FORWARD",
                "UNKNOWN",
            ),
            MessageKind.entries.map { it.name },
        )
    }

    @Test
    fun `all normalized kinds round trip through valueOf`() {
        MessageKind.entries.forEach { assertEquals(it, MessageKind.valueOf(it.name)) }
    }

    @Test
    fun `message defaults to a singleton sent text bubble`() {
        val message =
            Message(
                id = "m1",
                chatId = "c1",
                senderType = SenderType.PERSONA,
            )
        assertEquals(MessageKind.TEXT, message.kind)
        assertEquals(MessageState.SENT, message.state)
        assertEquals(MessageSource.GENERATED, message.source)
        assertTrue(message.replyToId == null)
    }
}
