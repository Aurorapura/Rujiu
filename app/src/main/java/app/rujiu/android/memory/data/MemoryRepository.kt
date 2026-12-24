package app.rujiu.android.memory.data

import app.rujiu.android.core.db.RujiuDao
import app.rujiu.android.core.model.MemoryItem
import app.rujiu.android.core.model.MemoryScope
import app.rujiu.android.core.time.Clock
import app.rujiu.android.core.time.SystemClock
import app.rujiu.android.core.util.Ids
import app.rujiu.android.memory.work.ExtractedMemory
import kotlinx.coroutines.flow.Flow

class MemoryRepository(
    private val dao: RujiuDao,
    private val clock: Clock = SystemClock,
    private val idFactory: () -> String = { Ids.newId("mem") },
) {
    fun observeAll(): Flow<List<MemoryItem>> = dao.observeMemories()

    suspend fun listAll(): List<MemoryItem> = dao.listMemories()

    /** Only memories that belong to this chat or its participants; never other personas. */
    suspend fun forContext(
        personaIds: Set<String>,
        chatId: String,
    ): List<MemoryItem> =
        dao.listMemories().filter {
            it.enabled &&
                (
                    it.scope == MemoryScope.GLOBAL ||
                        (it.scope == MemoryScope.PERSONA && it.personaId in personaIds) ||
                        (it.scope == MemoryScope.CHAT && it.chatId == chatId)
                )
        }

    suspend fun add(
        text: String,
        category: String = "general",
        scope: MemoryScope = MemoryScope.PERSONA,
        personaId: String? = null,
        chatId: String? = null,
    ): MemoryItem {
        val now = clock.nowMs()
        val item =
            MemoryItem(
                id = idFactory(),
                personaId = personaId,
                chatId = chatId,
                scope = scope,
                category = category.trim().ifBlank { "general" },
                text = text.trim(),
                createdAt = now,
                updatedAt = now,
            )
        dao.upsertMemory(item)
        return item
    }

    suspend fun update(
        item: MemoryItem,
        text: String,
        category: String,
    ): MemoryItem {
        val next = item.copy(text = text.trim(), category = category.trim().ifBlank { "general" }, updatedAt = clock.nowMs())
        dao.upsertMemory(next)
        return next
    }

    suspend fun setEnabled(
        item: MemoryItem,
        enabled: Boolean,
    ) {
        dao.upsertMemory(item.copy(enabled = enabled, updatedAt = clock.nowMs()))
    }

    suspend fun delete(id: String) = dao.deleteMemory(id)

    /**
     * Merge extracted facts into the same scope: same category + same normalised text refresh
     * the existing row instead of creating a duplicate. New information is never written over
     * the original messages or raw import.
     */
    suspend fun applyExtracted(
        chatId: String?,
        personaId: String?,
        scope: MemoryScope,
        extracted: List<ExtractedMemory>,
    ): Int {
        if (extracted.isEmpty()) return 0
        val all = dao.listMemories().toMutableList()
        var changed = 0
        for (raw in extracted) {
            val text = raw.text.trim().take(240)
            if (text.isBlank()) continue
            val category = raw.category.trim().ifBlank { "general" }
            val sameScope =
                all.filter {
                    it.scope == scope &&
                        it.personaId == personaId &&
                        it.chatId == chatId &&
                        normalise(it.text) == normalise(text)
                }
            if (sameScope.isNotEmpty()) {
                val current = sameScope.first()
                if (current.text != text || current.category != category || !current.enabled) {
                    val next = current.copy(text = text, category = category, enabled = true, updatedAt = clock.nowMs())
                    dao.upsertMemory(next)
                    changed += 1
                }
            } else {
                val now = clock.nowMs()
                val item =
                    MemoryItem(
                        id = idFactory(),
                        personaId = personaId,
                        chatId = chatId,
                        scope = scope,
                        category = category,
                        text = text,
                        createdAt = now,
                        updatedAt = now,
                    )
                dao.upsertMemory(item)
                all += item
                changed += 1
            }
        }
        return changed
    }

    private fun normalise(value: String): String =
        value
            .trim()
            .trimEnd('。', '.', '！', '!', '？', '?')
            .replace(Regex("\\s+"), " ")
            .lowercase()
}
