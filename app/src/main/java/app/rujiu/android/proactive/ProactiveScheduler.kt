package app.rujiu.android.proactive

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import app.rujiu.android.core.db.RujiuDao
import app.rujiu.android.core.time.Clock
import app.rujiu.android.core.time.SystemClock
import java.security.SecureRandom
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit

/** Pure slot calculation. Kept separate from WorkManager so it is cheap to test with a fake clock. */
object ProactiveSchedule {
    private val hhmm: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

    fun nextDelayMillis(
        nowMs: Long,
        settings: ProactiveChatSettings,
        state: ProactiveChatState,
        zone: ZoneId = ZoneId.systemDefault(),
        random: Double = SecureRandom().nextDouble(),
    ): Long? {
        if (state.paused || state.unansweredStreak >= 2) return null
        val start = ProactiveGate.parseMinuteOfDay(settings.windowStart) ?: return null
        val end = ProactiveGate.parseMinuteOfDay(settings.windowEnd) ?: return null
        if (start == end) return null
        val today = ProactiveGate.localDay(nowMs, zone)
        var earliest = nowMs + 60_000L
        state.lastProactiveAt?.let { last -> earliest = maxOf(earliest, last + ProactiveGate.MIN_INTERVAL_MS) }
        if (ProactiveGate.todayCount(state, nowMs, zone) >= settings.frequency.dailyLimit) {
            val tomorrowStart =
                today
                    .plusDays(1)
                    .atStartOfDay(zone)
                    .toInstant()
                    .toEpochMilli()
            earliest = maxOf(earliest, tomorrowStart)
        }
        for (offset in 0L..8L) {
            val day = today.plusDays(offset)
            val (windowStart, windowEnd) = windowBounds(day, start, end, zone)
            if (windowEnd <= earliest) continue
            val candidateStart = maxOf(earliest, windowStart)
            if (candidateStart >= windowEnd) continue
            val span = windowEnd - candidateStart
            val fraction = random.coerceIn(0.0, 1.0)
            val chosen = candidateStart + (span * (0.08 + fraction * 0.84)).toLong()
            return (chosen - nowMs).coerceAtLeast(60_000L)
        }
        return null
    }

    fun windowLabel(settings: ProactiveChatSettings): String = "${normalized(settings.windowStart)}–${normalized(settings.windowEnd)}"

    private fun normalized(value: String): String {
        val strict = ProactiveGate.parseMinuteOfDay(value)
        if (strict != null) {
            return java.time.LocalTime
                .of(strict / 60, strict % 60)
                .format(hhmm)
        }
        // Saved settings from older builds may contain a loose "H:mm" clock; the gate itself
        // still requires strict HH:mm, but the displayed label should stay readable.
        val loose = Regex("^(\\d{1,2}):(\\d{2})$").find(value.trim()) ?: return value
        val hour = loose.groupValues[1].toIntOrNull() ?: return value
        val minute = loose.groupValues[2].toIntOrNull() ?: return value
        if (hour !in 0..23 || minute !in 0..59) return value
        return java.time.LocalTime
            .of(hour, minute)
            .format(hhmm)
    }

    private fun windowBounds(
        day: LocalDate,
        startMinute: Int,
        endMinute: Int,
        zone: ZoneId,
    ): Pair<Long, Long> {
        val start = day.atStartOfDay(zone).toInstant().toEpochMilli() + startMinute * 60_000L
        val endDay = if (startMinute < endMinute) day else day.plusDays(1)
        val end = endDay.atStartOfDay(zone).toInstant().toEpochMilli() + endMinute * 60_000L
        return start to end
    }
}

class ProactiveScheduler(
    context: Context,
    private val repository: ProactiveRepository,
    private val dao: RujiuDao,
    private val clock: Clock = SystemClock,
) {
    private val appContext = context.applicationContext

    /** Updates the single unique work item for this chat. Never queues a second copy. */
    suspend fun schedule(chatId: String) {
        val chat = dao.getChat(chatId) ?: return cancel(chatId)
        val settings = repository.settingsFor(chat)
        if (!repository.isGlobalEnabled() || !settings.enabled) return cancel(chatId)
        val delay =
            ProactiveSchedule.nextDelayMillis(
                nowMs = clock.nowMs(),
                settings = settings,
                state = repository.stateFor(chatId),
            ) ?: return cancel(chatId)
        val request =
            OneTimeWorkRequestBuilder<ProactiveWorker>()
                .setInitialDelay(delay, TimeUnit.MILLISECONDS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setInputData(workDataOf(ProactiveWorker.KEY_CHAT_ID to chatId))
                .addTag(TAG)
                .build()
        WorkManager.getInstance(appContext).enqueueUniqueWork(workName(chatId), ExistingWorkPolicy.REPLACE, request)
    }

    fun cancel(chatId: String) {
        WorkManager.getInstance(appContext).cancelUniqueWork(workName(chatId))
    }

    fun cancelAll() {
        WorkManager.getInstance(appContext).cancelAllWorkByTag(TAG)
    }

    /** Re-applies per-chat work after the global switch or a per-chat toggle changed. */
    suspend fun refreshAll() {
        val chats = dao.listChats()
        if (!repository.isGlobalEnabled()) {
            cancelAll()
            return
        }
        chats.filter { repository.settingsFor(it).enabled }.forEach { schedule(it.id) }
        chats.filterNot { repository.settingsFor(it).enabled }.forEach { cancel(it.id) }
    }

    fun workName(chatId: String): String = "proactive_chat_$chatId"

    companion object {
        const val TAG = "proactive"
    }
}
