package app.rujiu.android.core.time

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ClockTest {
    @Test
    fun `a fixed clock returns what the caller supplies`() {
        val clock = Clock { 1_234_567_890_000L }
        assertEquals(1_234_567_890_000L, clock.nowMs())
    }

    @Test
    fun `system clock is in a plausible present-day range`() {
        assertTrue(SystemClock.nowMs() > 1_700_000_000_000L)
    }
}
