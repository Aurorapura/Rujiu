package app.rujiu.android.proactive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class ProactiveGateTest {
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

    private fun evaluate(
        nowMs: Long = at(23, 10, 0),
        settings: ProactiveChatSettings = this.settings,
        state: ProactiveChatState = ProactiveChatState(),
        globalEnabled: Boolean = true,
        hasApiKey: Boolean = true,
        networkAvailable: Boolean = true,
        silent: Boolean = false,
    ) = ProactiveGate.evaluate(
        nowMs = nowMs,
        settings = settings,
        state = state,
        globalEnabled = globalEnabled,
        hasApiKey = hasApiKey,
        networkAvailable = networkAvailable,
        silent = silent,
        zone = zone,
    )

    @Test
    fun defaultSwitchesAndEnvironmentBlocksAllow() {
        assertTrue(evaluate(globalEnabled = false) is ProactiveGateResult.Skip)
        assertTrue(evaluate(settings = settings.copy(enabled = false)) is ProactiveGateResult.Skip)
        assertTrue(evaluate(hasApiKey = false) is ProactiveGateResult.Skip)
        assertTrue(evaluate(networkAvailable = false) is ProactiveGateResult.Skip)
        assertTrue(evaluate(silent = true) is ProactiveGateResult.Skip)
        assertTrue(evaluate() is ProactiveGateResult.Allow)
    }

    @Test
    fun pausedOrTwoUnansweredWithoutPausedFlagPauses() {
        assertTrue(evaluate(state = ProactiveChatState(unansweredStreak = 2)) is ProactiveGateResult.Pause)
        assertTrue(evaluate(state = ProactiveChatState(paused = true)) is ProactiveGateResult.Pause)
    }

    @Test
    fun outsideWindowAndMalformedWindowSkip() {
        assertTrue(evaluate(nowMs = at(23, 22, 0)) is ProactiveGateResult.Skip)
        assertTrue(evaluate(nowMs = at(23, 8, 59)) is ProactiveGateResult.Skip)
        assertTrue(evaluate(settings = settings.copy(windowStart = "25:00")) is ProactiveGateResult.Skip)
        assertTrue(evaluate() is ProactiveGateResult.Allow)
    }

    @Test
    fun dailyQuotaIsPerLocalDay() {
        val full = ProactiveChatState(dayKey = "2026-12-23", todayCount = 3)
        assertTrue(evaluate(state = full) is ProactiveGateResult.Skip)
        assertEquals(3, ProactiveGate.todayCount(full, at(23, 10, 0), zone))
        assertEquals(0, ProactiveGate.todayCount(full, at(23, 10, 0) - 24L * 60 * 60 * 1000, zone))
        assertTrue(evaluate(state = full.copy(dayKey = "2026-12-22")) is ProactiveGateResult.Allow)
    }

    @Test
    fun frequencyLimitsMatchTheProductContract() {
        assertEquals(1, ProactiveFrequency.LOW.dailyLimit)
        assertEquals(3, ProactiveFrequency.MEDIUM.dailyLimit)
        assertEquals(6, ProactiveFrequency.HIGH.dailyLimit)
        assertEquals(ProactiveFrequency.MEDIUM, ProactiveFrequency.fromKey(null))
        assertEquals(ProactiveFrequency.HIGH, ProactiveFrequency.fromKey("HIGH"))
    }

    @Test
    fun minimumIntervalIsEnforced() {
        val ten = at(23, 10, 0)
        assertTrue(evaluate(nowMs = ten, state = ProactiveChatState(lastProactiveAt = ten - 59 * 60_000)) is ProactiveGateResult.Skip)
        assertTrue(evaluate(nowMs = ten, state = ProactiveChatState(lastProactiveAt = ten - 60 * 60_000)) is ProactiveGateResult.Allow)
    }

    @Test
    fun windowCanCrossMidnight() {
        val cross = settings.copy(windowStart = "22:00", windowEnd = "06:00")
        assertTrue(evaluate(nowMs = at(23, 23, 30), settings = cross) is ProactiveGateResult.Allow)
        assertTrue(evaluate(nowMs = at(24, 5, 30), settings = cross) is ProactiveGateResult.Allow)
        assertTrue(evaluate(nowMs = at(24, 12, 0), settings = cross) is ProactiveGateResult.Skip)
        assertTrue(ProactiveGate.withinWindow(60, 22 * 60, 6 * 60))
        assertFalse(ProactiveGate.withinWindow(12 * 60, 22 * 60, 6 * 60))
    }

    @Test
    fun parsingOnlyAcceptsValidClockTimes() {
        assertEquals(0, ProactiveGate.parseMinuteOfDay("00:00"))
        assertEquals(23 * 60 + 59, ProactiveGate.parseMinuteOfDay("23:59"))
        assertNull(ProactiveGate.parseMinuteOfDay("24:00"))
        assertNull(ProactiveGate.parseMinuteOfDay("9:99"))
        assertNull(ProactiveGate.parseMinuteOfDay("nine"))
    }
}
