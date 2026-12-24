package app.rujiu.android.chat.reply

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamingReplyAccumulatorTest {
    @Test
    fun collectsDeltasAcrossSplitJsonAndParsesAtEnd() {
        val acc = StreamingReplyAccumulator()
        acc.append("{\"messages\":[{\"text\":\"你")
        acc.append("怎么还没睡？\"},{\"text\":\"早点休息。\"}]}")
        assertEquals(2, acc.snapshot().size)
        assertEquals(listOf("你怎么还没睡？", "早点休息。"), acc.finish().map { it.text })
    }

    @Test
    fun resetClearsBuffer() {
        val acc = StreamingReplyAccumulator()
        acc.append("hello")
        acc.reset()
        assertEquals("", acc.rawText)
        assertTrue(acc.finish().isEmpty())
    }
}
