package app.rujiu.android.gateway

import app.rujiu.android.core.model.UsageKind
import app.rujiu.android.core.model.UsageRecord
import app.rujiu.android.core.time.Clock
import app.rujiu.android.core.time.SystemClock
import app.rujiu.android.core.util.Ids
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

fun GatewayPurpose.toUsageKind(): UsageKind =
    when (this) {
        GatewayPurpose.CHAT -> UsageKind.CHAT
        GatewayPurpose.PROFILE -> UsageKind.PERSONA_ANALYSIS
        GatewayPurpose.MEMORY -> UsageKind.MEMORY
        GatewayPurpose.SUMMARY -> UsageKind.SUMMARY
        GatewayPurpose.SCHEDULE -> UsageKind.SCHEDULING
        GatewayPurpose.PROACTIVE -> UsageKind.PROACTIVE
        GatewayPurpose.TEST -> UsageKind.TEST
        GatewayPurpose.TRANSCRIBE -> UsageKind.TRANSCRIBE
    }

/** Total token counts only; this app never converts tokens to money. */
data class UsageSummary(
    val callCount: Int = 0,
    val promptTokens: Int = 0,
    val completionTokens: Int = 0,
    val totalTokens: Int = 0,
) {
    operator fun plus(other: UsageSummary): UsageSummary =
        UsageSummary(
            callCount = callCount + other.callCount,
            promptTokens = promptTokens + other.promptTokens,
            completionTokens = completionTokens + other.completionTokens,
            totalTokens = totalTokens + other.totalTokens,
        )

    companion object {
        val ZERO = UsageSummary()
    }
}

@Serializable
private data class UsageLedgerSnapshot(
    val records: List<UsageRecord> = emptyList(),
    val estimatedIds: List<String> = emptyList(),
)

/**
 * Ledger for every provider call. When [storageFile] is provided, records and the set of
 * estimated-token entries are persisted atomically to that JSON file so totals survive restarts
 * without touching the Room database. Pass `storageFile = null` for pure in-memory use (tests).
 */
class UsageRepository(
    private val clock: Clock = SystemClock,
    private val idFactory: () -> String = { Ids.newId("usage") },
    private val storageFile: File? = null,
) : GatewayUsageSink {
    private val lock = Any()
    private val json = Json { ignoreUnknownKeys = true }
    private val initial = loadSnapshot()
    private val _records = MutableStateFlow(initial.records)
    val records: StateFlow<List<UsageRecord>> = _records.asStateFlow()
    private val _estimatedIds = MutableStateFlow(initial.estimatedIds.toSet())
    val estimatedIds: StateFlow<Set<String>> = _estimatedIds.asStateFlow()

    override fun record(event: GatewayUsageEvent) {
        val id = idFactory()
        add(
            UsageRecord(
                id = id,
                chatId = event.chatId,
                kind = event.purpose.toUsageKind(),
                model = event.model,
                promptTokens = event.usage.promptTokens,
                completionTokens = event.usage.completionTokens,
                totalTokens = event.usage.totalTokens,
                createdAt = clock.nowMs(),
            ),
            estimated = event.usage.estimated,
        )
    }

    fun isEstimated(recordId: String): Boolean = recordId in _estimatedIds.value

    fun add(record: UsageRecord) = add(record, estimated = false)

    fun add(
        record: UsageRecord,
        estimated: Boolean,
    ) {
        synchronized(lock) {
            _records.value = (_records.value + record).takeLast(MAX_RECORDS)
            _estimatedIds.value =
                if (estimated) {
                    _estimatedIds.value + record.id
                } else {
                    _estimatedIds.value
                }
            persistLocked()
        }
    }

    fun summary(
        sinceMs: Long? = null,
        chatId: String? = null,
    ): UsageSummary =
        records.value
            .asSequence()
            .filter { sinceMs == null || it.createdAt >= sinceMs }
            .filter { chatId == null || it.chatId == chatId }
            .fold(UsageSummary.ZERO) { total, it -> total + it.fold() }

    fun summaryByChat(sinceMs: Long? = null): Map<String?, UsageSummary> =
        records.value
            .asSequence()
            .filter { sinceMs == null || it.createdAt >= sinceMs }
            .groupBy { it.chatId }
            .mapValues { (_, items) -> items.fold(UsageSummary.ZERO) { total, it -> total + it.fold() } }

    fun summaryByKind(sinceMs: Long? = null): Map<UsageKind, UsageSummary> =
        records.value
            .asSequence()
            .filter { sinceMs == null || it.createdAt >= sinceMs }
            .groupBy { it.kind }
            .mapValues { (_, items) -> items.fold(UsageSummary.ZERO) { total, it -> total + it.fold() } }

    fun forChat(chatId: String): List<UsageRecord> = records.value.filter { it.chatId == chatId }

    fun clear() {
        synchronized(lock) {
            _records.value = emptyList()
            _estimatedIds.value = emptySet()
            persistLocked()
        }
    }

    fun clearChat(chatId: String) {
        synchronized(lock) {
            val removedIds = _records.value.filter { it.chatId == chatId }.mapTo(mutableSetOf()) { it.id }
            _records.value = _records.value.filterNot { it.chatId == chatId }
            _estimatedIds.value = _estimatedIds.value - removedIds
            persistLocked()
        }
    }

    private fun loadSnapshot(): UsageLedgerSnapshot {
        val file = storageFile ?: return UsageLedgerSnapshot()
        if (!file.exists()) return UsageLedgerSnapshot()
        return runCatching {
            val parsed = json.decodeFromString(UsageLedgerSnapshot.serializer(), file.readText(Charsets.UTF_8))
            UsageLedgerSnapshot(
                records = parsed.records.takeLast(MAX_RECORDS),
                estimatedIds = parsed.estimatedIds,
            )
        }.getOrDefault(UsageLedgerSnapshot())
    }

    private fun persistLocked() {
        val file = storageFile ?: return
        val parent = file.parentFile
        runCatching {
            if (parent != null && !parent.exists()) parent.mkdirs()
            val tmp = File(file.absolutePath + ".tmp")
            val content =
                json.encodeToString(
                    UsageLedgerSnapshot.serializer(),
                    UsageLedgerSnapshot(_records.value, _estimatedIds.value.toList()),
                )
            tmp.writeText(content, Charsets.UTF_8)
            try {
                tmp.copyTo(file, overwrite = true)
            } finally {
                if (tmp.exists()) tmp.delete()
            }
        }
    }

    private fun UsageRecord.fold(): UsageSummary =
        UsageSummary(
            callCount = 1,
            promptTokens = promptTokens,
            completionTokens = completionTokens,
            totalTokens = totalTokens,
        )

    companion object {
        private const val MAX_RECORDS = 5_000

        /** Pure helper so callers/tests can fold any list into a summary. */
        fun summarize(records: List<UsageRecord>): UsageSummary =
            records.fold(UsageSummary.ZERO) { total, r ->
                total + UsageSummary(1, r.promptTokens, r.completionTokens, r.totalTokens)
            }
    }
}
