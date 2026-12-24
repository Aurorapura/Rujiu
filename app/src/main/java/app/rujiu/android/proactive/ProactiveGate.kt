package app.rujiu.android.proactive

import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

enum class ProactiveFrequency(
    val dailyLimit: Int,
    val label: String,
) {
    LOW(1, "低"),
    MEDIUM(3, "中"),
    HIGH(6, "高"),
    ;

    companion object {
        fun fromKey(key: String?): ProactiveFrequency = entries.firstOrNull { it.name == key } ?: MEDIUM
    }
}

data class ProactiveChatSettings(
    val enabled: Boolean = false,
    val windowStart: String = "09:00",
    val windowEnd: String = "22:00",
    val frequency: ProactiveFrequency = ProactiveFrequency.MEDIUM,
)

@Serializable
data class ProactiveChatState(
    val lastProactiveAt: Long? = null,
    val dayKey: String = "",
    val todayCount: Int = 0,
    val unansweredStreak: Int = 0,
    val paused: Boolean = false,
)

sealed interface ProactiveGateResult {
    data object Allow : ProactiveGateResult

    data class Skip(
        val reason: String,
    ) : ProactiveGateResult

    data class Pause(
        val reason: String,
    ) : ProactiveGateResult
}

/** Pure decision logic; all clock, network and ringer inputs are supplied by the caller. */
object ProactiveGate {
    const val MIN_INTERVAL_MS: Long = 60L * 60L * 1000L

    fun todayCount(
        state: ProactiveChatState,
        nowMs: Long,
        zone: ZoneId = ZoneId.systemDefault(),
    ): Int = if (state.dayKey == localDay(nowMs, zone).toString()) state.todayCount else 0

    fun localDay(
        nowMs: Long,
        zone: ZoneId = ZoneId.systemDefault(),
    ): LocalDate = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()

    fun evaluate(
        nowMs: Long,
        settings: ProactiveChatSettings,
        state: ProactiveChatState,
        globalEnabled: Boolean,
        hasApiKey: Boolean,
        networkAvailable: Boolean,
        silent: Boolean,
        zone: ZoneId = ZoneId.systemDefault(),
    ): ProactiveGateResult {
        if (!globalEnabled) return ProactiveGateResult.Skip("主动消息的主开关已关闭")
        if (!settings.enabled) return ProactiveGateResult.Skip("这个会话没有开启主动消息")
        if (state.paused || state.unansweredStreak >= 2) return ProactiveGateResult.Pause("连续两条主动消息没有得到回应，先停一停")
        if (!hasApiKey) return ProactiveGateResult.Skip("还没有配置模型的 API Key")
        if (!networkAvailable) return ProactiveGateResult.Skip("当前没有网络")
        if (silent) return ProactiveGateResult.Skip("手机处于静音状态，先不打扰")
        val start = parseMinuteOfDay(settings.windowStart)
        val end = parseMinuteOfDay(settings.windowEnd)
        if (start == null || end == null) return ProactiveGateResult.Skip("活跃时段格式不对，需要 HH:mm")
        val localTime = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalTime()
        val minute = localTime.hour * 60 + localTime.minute
        if (!withinWindow(minute, start, end)) return ProactiveGateResult.Skip("现在不在活跃时段")
        if (todayCount(state, nowMs, zone) >= settings.frequency.dailyLimit) {
            return ProactiveGateResult.Skip("今天的主动消息额度已经用完")
        }
        val last = state.lastProactiveAt
        if (last != null && nowMs >= last && nowMs - last < MIN_INTERVAL_MS) {
            return ProactiveGateResult.Skip("距离上一条主动消息不足 60 分钟")
        }
        return ProactiveGateResult.Allow
    }

    fun parseMinuteOfDay(value: String): Int? {
        val parts = value.trim().split(':')
        if (parts.size != 2) return null
        if (parts[0].length != 2 || parts[1].length != 2) return null
        if (!parts[0].all { it in '0'..'9' } || !parts[1].all { it in '0'..'9' }) return null
        val hour = parts[0].toIntOrNull() ?: return null
        val minute = parts[1].toIntOrNull() ?: return null
        if (hour !in 0..23 || minute !in 0..59) return null
        return hour * 60 + minute
    }

    fun withinWindow(
        minute: Int,
        start: Int,
        end: Int,
    ): Boolean {
        if (start == end) return true
        return if (start < end) minute in start until end else minute >= start || minute < end
    }
}
