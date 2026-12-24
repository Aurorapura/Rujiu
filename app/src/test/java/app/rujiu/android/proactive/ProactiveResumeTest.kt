package app.rujiu.android.proactive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProactiveResumeTest {
    @Test
    fun `resumedState clears pause and unanswered streak but keeps counters`() {
        val paused =
            ProactiveChatState(
                lastProactiveAt = 12345L,
                dayKey = "2026-12-23",
                todayCount = 2,
                unansweredStreak = 2,
                paused = true,
            )
        val resumed = ProactiveRepository.resumedState(paused)
        assertFalse(resumed.paused)
        assertEquals(0, resumed.unansweredStreak)
        assertEquals(2, resumed.todayCount)
        assertEquals(12345L, resumed.lastProactiveAt)
    }

    @Test
    fun `strict HHmm parser rejects loose or invalid inputs`() {
        assertEquals(0, ProactiveGate.parseMinuteOfDay("00:00"))
        assertEquals(9 * 60 + 5, ProactiveGate.parseMinuteOfDay("09:05"))
        assertEquals(23 * 60 + 59, ProactiveGate.parseMinuteOfDay("23:59"))
        assertNull(ProactiveGate.parseMinuteOfDay("9:05"))
        assertNull(ProactiveGate.parseMinuteOfDay("24:00"))
        assertNull(ProactiveGate.parseMinuteOfDay("12:60"))
        assertTrue(ProactiveGate.parseMinuteOfDay("09:05") != null)
    }
}
