package app.rujiu.android.chat.reply

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReplyRhythmTest {
    @Test
    fun shortMessagesUseMinimumRhythm() {
        assertEquals(500L, ReplyRhythm.delayFor("嗯"))
    }

    @Test
    fun delaysStayInsideBoundsAndScaleWithLength() {
        val short = ReplyRhythm.delayFor("刚到家")
        val long = ReplyRhythm.delayFor("今天下班路上下了好大的雨，我一路跑回家，鞋都湿透了。")
        assertTrue(short in 500..2500)
        assertTrue(long in short..2500)
        assertEquals(2500L, ReplyRhythm.delayFor("长".repeat(500)))
    }
}
