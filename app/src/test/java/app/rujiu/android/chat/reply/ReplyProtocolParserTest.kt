package app.rujiu.android.chat.reply

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReplyProtocolParserTest {
    @Test
    fun parsesNormalJsonAndKeepsValidReplyTo() {
        val drafts =
            ReplyProtocolParser.parse(
                """{"messages":[{"text":"刚下班。","replyTo":"m1"},{"text":"你呢？","replyTo":"bad"}]}""",
                allowedReplyToIds = setOf("m1"),
            )
        assertEquals(listOf(ReplyDraft("刚下班。", "m1"), ReplyDraft("你呢？", null)), drafts)
    }

    @Test
    fun parsesFencedJsonWithExtraFields() {
        val raw = "```json\n{\"messages\":[{\"text\":\"嗯。\",\"mood\":\"tired\"}],\"usage\":{}}\n```"
        assertEquals(listOf(ReplyDraft("嗯。")), ReplyProtocolParser.parse(raw))
    }

    @Test
    fun capsFourBubblesAndDropsBlankText() {
        val items = (1..9).joinToString(",") { "{\"text\":\"气泡$it\"}" }
        val drafts = ReplyProtocolParser.parse("{\"messages\":[{\"text\":\"  \"},$items]}")
        assertEquals(4, drafts.size)
        assertEquals("气泡1", drafts.first().text)
        assertEquals("气泡4", drafts.last().text)
    }

    @Test
    fun plainTextBecomesOneBubble() {
        assertEquals(listOf(ReplyDraft("在忙，晚点说。")), ReplyProtocolParser.parse("  在忙，晚点说。 "))
    }

    @Test
    fun malformedMessagesJsonDoesNotShowMarkup() {
        val drafts = ReplyProtocolParser.parse("{\"messages\":[{\"text\":\"只捡到一句\"},]}")
        assertEquals(listOf("只捡到一句"), drafts.map { it.text })
    }

    @Test
    fun toolCallJsonIsNeverShownAsText() {
        val raw = """{"tool_calls":[{"name":"search","arguments":"{\"q\":\"x\"}"}],"id":"call_1"}"""
        assertTrue(ReplyProtocolParser.parse(raw).isEmpty())
    }

    @Test
    fun unknownReplyToIsDropped() {
        val drafts = ReplyProtocolParser.parse("""{"messages":[{"text":"嗯","replyTo":"old"}]}""", setOf("new"))
        assertNull(drafts.single().replyTo)
    }

    @Test
    fun emptyAndBlankReturnNoBubbles() {
        assertTrue(ReplyProtocolParser.parse("   ").isEmpty())
        assertTrue(ReplyProtocolParser.parse("{}").isEmpty())
    }

    @Test
    fun markdownFenceIsStrippedWhenItWrapsJson() {
        val drafts = ReplyProtocolParser.parse("```\n{\"messages\":[{\"text\":\"好。\"}]}\n```")
        assertEquals(listOf("好。"), drafts.map { it.text })
    }
}
