package app.rujiu.android.onboarding

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first

/** The only persisted facts used to decide where the startup state machine goes. */
data class OnboardingSnapshot(
    val noticeAcknowledged: Boolean = false,
    val connectStepSeen: Boolean = false,
)

interface OnboardingStore {
    suspend fun snapshot(): OnboardingSnapshot

    suspend fun acknowledgeNotice()

    suspend fun markConnectStepSeen()

    /** Used by the "clear all data" flow; the first-run notice must show again afterwards. */
    suspend fun reset()
}

private val Context.onboardingDataStore: DataStore<Preferences> by preferencesDataStore(name = "rujiu_onboarding")

/**
 * One DataStore file, two tiny booleans. It throws IO failures to the caller so the startup
 * screen can offer a real retry instead of silently treating a read error as "first launch".
 */
class DataStoreOnboardingStore(
    private val dataStore: DataStore<Preferences>,
) : OnboardingStore {
    override suspend fun snapshot(): OnboardingSnapshot {
        val preferences = dataStore.data.first()
        return OnboardingSnapshot(
            noticeAcknowledged = preferences[NOTICE_ACKNOWLEDGED] ?: false,
            connectStepSeen = preferences[CONNECT_STEP_SEEN] ?: false,
        )
    }

    override suspend fun acknowledgeNotice() {
        dataStore.edit { it[NOTICE_ACKNOWLEDGED] = true }
    }

    override suspend fun markConnectStepSeen() {
        dataStore.edit { it[CONNECT_STEP_SEEN] = true }
    }

    override suspend fun reset() {
        dataStore.edit { it.clear() }
    }

    companion object {
        private val NOTICE_ACKNOWLEDGED = booleanPreferencesKey("notice_acknowledged_v1")
        private val CONNECT_STEP_SEEN = booleanPreferencesKey("connect_step_seen_v1")

        fun forContext(context: Context): OnboardingStore = DataStoreOnboardingStore(context.applicationContext.onboardingDataStore)
    }
}
