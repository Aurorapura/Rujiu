package app.rujiu.android.proactive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

class ProactiveScheduleTest {
    private val zone = ZoneId.of("Asia/Shanghai")
    private val settings = ProactiveChatSettings(enabled = true)

    private fun at(
        day: Int,
        hour: Int,
        minute: Int,
    ): Long =
        LocalDateTime
            .of(2026, 12, day, hour, minute)
            .atZone(zone)
            .toInstant()
            .toEpochMilli()

    @Test
    fun firstSlotOfADayFallsInsideTheWindow() {
        val now = at(23, 8, 0)
        val delay = ProactiveSchedule.nextDelayMillis(now, settings, ProactiveChatState(), zone, 0.0)
        assertNotNull(delay)
        // earliest = 09:00, then 8% into the 13-hour window → 10:02:24.
        assertEquals(2L * 60 * 60_000 + 2 * 60_000 + 24_000, delay)
    }

    @Test
    fun chosenMomentAlwaysWithinWindowAndNeverInThePast() {
        val now = at(23, 12, 0)
        repeat(100) { index ->
            val random = index / 99.0
            val delay = ProactiveSchedule.nextDelayMillis(now, settings, ProactiveChatState(), zone, random)!!
            val chosenMinute =
                Instant
                    .ofEpochMilli(now + delay)
                    .atZone(zone)
                    .toLocalTime()
                    .let { it.hour * 60 + it.minute }
            assertTrue(chosenMinute in 9 * 60 until 22 * 60)
            assertTrue(delay >= 60_000L)
        }
    }

    @Test
    fun pausedAndInvalidSettingsNeverSchedule() {
        assertNull(ProactiveSchedule.nextDelayMillis(at(23, 10, 0), settings, ProactiveChatState(paused = true), zone, 0.5))
        assertNull(
            ProactiveSchedule.nextDelayMillis(
                at(23, 10, 0),
                settings.copy(windowStart = "22:00", windowEnd = "22:00"),
                ProactiveChatState(),
                zone,
                0.5,
            ),
        )
        assertNull(ProactiveSchedule.nextDelayMillis(at(23, 10, 0), settings.copy(windowEnd = "nope"), ProactiveChatState(), zone, 0.5))
    }

    @Test
    fun outsideWindowRollsToNextDay() {
        val now = at(23, 23, 0)
        val delay = ProactiveSchedule.nextDelayMillis(now, settings, ProactiveChatState(), zone, 0.0)!!
        val chosen = Instant.ofEpochMilli(now + delay).atZone(zone).toLocalDate()
        assertEquals(24, chosen.dayOfMonth)
        assertTrue(delay > 9L * 60 * 60_000)
    }

    @Test
    fun crossMidnightWindowSchedulesBeforeMidnightOrAfterMidnight() {
        val cross = settings.copy(windowStart = "22:00", windowEnd = "06:00")
        val delay = ProactiveSchedule.nextDelayMillis(at(23, 23, 0), cross, ProactiveChatState(), zone, 0.0)!!
        val chosen = Instant.ofEpochMilli(at(23, 23, 0) + delay).atZone(zone)
        assertTrue(chosen.toLocalTime().let { it.hour >= 22 || it.hour < 6 })
    }

    @Test
    fun dailyQuotaExhaustionWaitsUntilTomorrow() {
        val now = at(23, 10, 0)
        val state = ProactiveChatState(dayKey = "2026-12-23", todayCount = 3)
        val delay = ProactiveSchedule.nextDelayMillis(now, settings, state, zone, 0.0)!!
        val chosen = Instant.ofEpochMilli(now + delay).atZone(zone)
        assertEquals(24, chosen.dayOfMonth)
        assertTrue(chosen.hour in 9..21)
    }

    @Test
    fun shortIntervalAlsoPostponesTheEarliestCandidate() {
        val now = at(23, 10, 0)
        val state = ProactiveChatState(lastProactiveAt = now - 30 * 60_000)
        val delay = ProactiveSchedule.nextDelayMillis(now, settings, state, zone, 0.0)!!
        assertTrue(Instant.ofEpochMilli(now + delay).toEpochMilli() >= now + 30 * 60_000)
    }

    @Test
    fun windowLabelNormalisesClockValues() {
        assertEquals("09:05–22:00", ProactiveSchedule.windowLabel(settings.copy(windowStart = "9:05", windowEnd = "22:00")))
    }
}
