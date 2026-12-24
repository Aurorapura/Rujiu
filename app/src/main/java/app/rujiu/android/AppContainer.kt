package app.rujiu.android

import android.content.Context
import android.content.pm.ApplicationInfo
import app.rujiu.android.chat.data.ChatRepository
import app.rujiu.android.chat.ui.DraftStore
import app.rujiu.android.chat.ui.SharedPreferencesDraftStore
import app.rujiu.android.core.crash.CrashRecordStore
import app.rujiu.android.core.db.RujiuDatabase
import app.rujiu.android.gateway.GatewayClient
import app.rujiu.android.gateway.GatewayPolicy
import app.rujiu.android.gateway.GatewaySettingsRepository
import app.rujiu.android.gateway.UsageRepository
import app.rujiu.android.ingest.work.IngestRepository
import app.rujiu.android.memory.data.MemoryRepository
import app.rujiu.android.memory.data.MemorySettings
import app.rujiu.android.memory.search.MemorySearch
import app.rujiu.android.memory.work.MemoryExtractor
import app.rujiu.android.memory.work.Summarizer
import app.rujiu.android.onboarding.DataStoreOnboardingStore
import app.rujiu.android.onboarding.OnboardingStore
import app.rujiu.android.persona.PersonaAnalyst
import app.rujiu.android.persona.PersonaRepository
import app.rujiu.android.privacy.CascadeDeleter
import app.rujiu.android.privacy.DataWiper
import app.rujiu.android.privacy.DatabaseKeyManager
import app.rujiu.android.privacy.KeystoreSecretStore
import app.rujiu.android.privacy.PrivateStorage
import app.rujiu.android.privacy.SecretStore
import app.rujiu.android.privacy.UrlPolicy
import app.rujiu.android.proactive.ProactiveNotifier
import app.rujiu.android.proactive.ProactiveRepository
import app.rujiu.android.proactive.ProactiveScheduler
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Hand-wired object graph. One instance per process, created by RujiuApplication before any
 * activity touches the graph. No third-party service and no hidden defaults.
 */
class AppContainer(
    context: Context,
) {
    val applicationContext: Context = context.applicationContext

    val onboardingStore: OnboardingStore = DataStoreOnboardingStore.forContext(applicationContext)

    /** Local, app-private record of the last uncaught exception; see CrashHandler for the writer. */
    val crashStore: CrashRecordStore = CrashRecordStore.under(applicationContext.filesDir)

    val allowInsecureLocalhost: Boolean =
        (applicationContext.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0

    val urlPolicy: UrlPolicy = UrlPolicy(allowInsecureLocalhost = allowInsecureLocalhost)

    val secretStore: SecretStore = KeystoreSecretStore(applicationContext)

    val settingsRepository: GatewaySettingsRepository =
        GatewaySettingsRepository(applicationContext, secretStore, urlPolicy)

    val usageRepository: UsageRepository =
        UsageRepository(storageFile = File(applicationContext.filesDir, "usage_ledger.json"))

    val gatewayClient: GatewayClient =
        GatewayClient(
            urlPolicy = urlPolicy,
            usageSink = usageRepository,
        )

    val privateStorage: PrivateStorage = PrivateStorage.from(applicationContext)

    val databaseKeyManager: DatabaseKeyManager = DatabaseKeyManager(secretStore)

    val database: RujiuDatabase by lazy {
        RujiuDatabase.open(applicationContext, databaseKeyManager.getOrCreatePassphrase())
    }

    val ingestRepository: IngestRepository by lazy { IngestRepository(database) }

    val gatewayPolicy: GatewayPolicy = GatewayPolicy(gatewayClient)

    val personaRepository: PersonaRepository by lazy { PersonaRepository(database.rujiuDao(), context = applicationContext) }

    val personaAnalyst: PersonaAnalyst by lazy { PersonaAnalyst(database.rujiuDao(), gatewayPolicy) }

    val memorySettings: MemorySettings by lazy { MemorySettings(applicationContext) }

    val memoryRepository: MemoryRepository by lazy { MemoryRepository(database.rujiuDao()) }

    val memorySearch: MemorySearch by lazy { MemorySearch(database.rujiuDao()) }

    val memoryExtractor: MemoryExtractor by lazy { MemoryExtractor(gatewayPolicy) }

    val summarizer: Summarizer by lazy { Summarizer(gatewayPolicy) }

    val chatRepository: ChatRepository by lazy { ChatRepository(database.rujiuDao()) }

    /** The one per-chat draft store; the chat screen, cascades and clear-all all share it. */
    val draftStore: DraftStore by lazy { SharedPreferencesDraftStore(applicationContext) }

    val proactiveRepository: ProactiveRepository by lazy {
        ProactiveRepository(applicationContext, database.rujiuDao())
    }

    val proactiveScheduler: ProactiveScheduler by lazy {
        ProactiveScheduler(applicationContext, proactiveRepository, database.rujiuDao())
    }

    val proactiveNotifier: ProactiveNotifier by lazy { ProactiveNotifier(applicationContext) }

    /** A tapped proactive notification drops its chat id here for the shell to consume. */
    val pendingChatId: MutableStateFlow<String?> = MutableStateFlow(null)

    val cascadeDeleter: CascadeDeleter by lazy {
        CascadeDeleter(database.rujiuDao(), privateStorage, usageRepository, draftStore = draftStore)
    }

    val dataWiper: DataWiper by lazy { DataWiper(applicationContext, this) }

    /** True while a clear-all is running; async workers must not write while this is set. */
    val wiping: AtomicBoolean = AtomicBoolean(false)

    /** Bumped only after a successful clear-all; RujiuRoot rebuilds the ViewModel graph. */
    val resetEpoch: MutableStateFlow<Int> = MutableStateFlow(0)
}
