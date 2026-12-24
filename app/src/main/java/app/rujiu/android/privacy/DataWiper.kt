package app.rujiu.android.privacy

import android.content.Context
import androidx.work.WorkManager
import app.rujiu.android.AppContainer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.TimeUnit

/** Outcome of a clear-all attempt, distinguishing concurrent runs from partial cleanup failures. */
data class DataWipeOutcome(
    val started: Boolean,
    val succeeded: Boolean,
    val failedCount: Int = 0,
)

/**
 * "Clear all data". First stops background work and the in-process gate, then removes rows,
 * private media, preferences, credentials, notifications and the onboarding state. Callers must
 * await it; the root uses AppContainer.resetEpoch to rebuild the ViewModel graph afterwards.
 * Every step is idempotent, so calling [clearAll] again safely retries remaining steps.
 */
class DataWiper(
    private val context: Context,
    private val container: AppContainer,
) {
    private val appContext = context.applicationContext

    private val coordinator =
        WipeCoordinator().apply {
            register { container.proactiveNotifier.cancelAll() }
            register { container.proactiveRepository.resetAll() }
            register { container.database.rujiuDao().clearAllData() }
            // Plaintext side-stores that outlive Room rows: per-chat drafts and hand-written prompt flags.
            register { container.draftStore.clearAll() }
            register { container.personaRepository.clearAllPromptCustomizations() }
            register { container.usageRepository.clear() }
            register {
                clearDirectory(container.privateStorage.mediaDirectory)
                clearDirectory(container.privateStorage.importCacheDirectory)
            }
            register { container.memorySettings.reset() }
            register { container.settingsRepository.resetToDefaults() }
            register { container.onboardingStore.reset() }
        }

    suspend fun clearAll(): Boolean = clearAllDetailed().succeeded

    suspend fun clearAllDetailed(): DataWipeOutcome {
        if (!container.wiping.compareAndSet(false, true)) {
            return DataWipeOutcome(started = false, succeeded = false)
        }
        return try {
            withContext(Dispatchers.IO) {
                runCatching {
                    WorkManager
                        .getInstance(appContext)
                        .cancelAllWork()
                        .result
                        .get(5, TimeUnit.SECONDS)
                }
            }
            container.proactiveScheduler.cancelAll()
            var failures = 0
            val ok = coordinator.clearAll(onFailure = { failures += 1 })
            if (ok) {
                container.pendingChatId.value = null
                container.resetEpoch.value += 1
            }
            DataWipeOutcome(started = true, succeeded = ok, failedCount = failures)
        } finally {
            container.wiping.set(false)
        }
    }

    private fun clearDirectory(directory: File) {
        directory.listFiles()?.forEach { it.deleteRecursively() }
    }
}
