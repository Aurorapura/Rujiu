package app.rujiu.android.proactive

import android.content.Context
import androidx.core.content.edit
import app.rujiu.android.core.db.RujiuDao
import app.rujiu.android.core.model.Chat
import app.rujiu.android.core.time.Clock
import app.rujiu.android.core.time.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** Per-device proactive switches and the small counters that survive process death. */
class ProactiveRepository(
    context: Context,
    private val dao: RujiuDao,
    private val clock: Clock = SystemClock,
) {
    private val prefs = context.applicationContext.getSharedPreferences("rujiu_proactive", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }
    private val _globalEnabled = MutableStateFlow(prefs.getBoolean(KEY_GLOBAL, false))
    val globalEnabled: StateFlow<Boolean> = _globalEnabled.asStateFlow()

    // Bumped whenever per-chat state (streak / paused) changes so UI can observe paused cards.
    private val _stateRevision = MutableStateFlow(0)
    val stateRevision: StateFlow<Int> = _stateRevision.asStateFlow()

    fun isGlobalEnabled(): Boolean = _globalEnabled.value

    fun setGlobalEnabled(enabled: Boolean) {
        prefs.edit { putBoolean(KEY_GLOBAL, enabled) }
        _globalEnabled.value = enabled
    }

    fun settingsFor(chat: Chat): ProactiveChatSettings =
        ProactiveChatSettings(
            enabled = chat.proactiveEnabled == true,
            windowStart = chat.proactiveWindowStart ?: "09:00",
            windowEnd = chat.proactiveWindowEnd ?: "22:00",
            frequency = ProactiveFrequency.fromKey(chat.proactiveFrequency),
        )

    suspend fun saveSettings(
        chatId: String,
        settings: ProactiveChatSettings,
    ): Chat {
        require(ProactiveGate.parseMinuteOfDay(settings.windowStart) != null) { "开始时间格式不对，请重新选择。" }
        require(ProactiveGate.parseMinuteOfDay(settings.windowEnd) != null) { "结束时间格式不对，请重新选择。" }
        val chat = dao.getChat(chatId) ?: throw IllegalArgumentException("找不到这个会话。")
        val updated =
            chat.copy(
                proactiveEnabled = settings.enabled,
                proactiveWindowStart = settings.windowStart.trim(),
                proactiveWindowEnd = settings.windowEnd.trim(),
                proactiveFrequency = settings.frequency.name,
            )
        dao.upsertChat(updated)
        return updated
    }

    fun stateFor(chatId: String): ProactiveChatState =
        prefs.getString(stateKey(chatId), null)?.let { raw ->
            runCatching { json.decodeFromString<ProactiveChatState>(raw) }.getOrNull()
        } ?: ProactiveChatState()

    fun onUserMessage(chatId: String) {
        val state = stateFor(chatId)
        if (state.unansweredStreak == 0 && !state.paused) return
        putState(chatId, state.copy(unansweredStreak = 0, paused = false))
    }

    fun recordProactive(
        chatId: String,
        nowMs: Long = clock.nowMs(),
    ): ProactiveChatState {
        val old = stateFor(chatId)
        val day = ProactiveGate.localDay(nowMs).toString()
        val today = if (old.dayKey == day) old.todayCount + 1 else 1
        val streak = old.unansweredStreak + 1
        val newState =
            old.copy(
                lastProactiveAt = nowMs,
                dayKey = day,
                todayCount = today,
                unansweredStreak = streak,
                paused = streak >= 2,
            )
        putState(chatId, newState)
        return newState
    }

    /** User explicitly chose "现在恢复": clear the unanswered streak and unpause this chat. */
    fun resumeChat(chatId: String) {
        putState(chatId, resumedState(stateFor(chatId)))
    }

    /** Called by the clear-all coordinator and by tests; also stops the global switch. */
    fun resetAll() {
        prefs.edit { clear() }
        _globalEnabled.value = false
        _stateRevision.value = _stateRevision.value + 1
    }

    private fun putState(
        chatId: String,
        state: ProactiveChatState,
    ) {
        prefs.edit { putString(stateKey(chatId), json.encodeToString(state)) }
        _stateRevision.value = _stateRevision.value + 1
    }

    private fun stateKey(chatId: String): String = "state_$chatId"

    companion object {
        private const val KEY_GLOBAL = "global_enabled"

        fun resumedState(state: ProactiveChatState): ProactiveChatState = state.copy(unansweredStreak = 0, paused = false)
    }
}
