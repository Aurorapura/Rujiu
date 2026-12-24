package app.rujiu.android.memory.search

import app.rujiu.android.core.db.RujiuDao
import app.rujiu.android.core.model.Message
import app.rujiu.android.memory.context.RetrievedSnippet
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Local, deterministic retrieval from the encrypted message store. No embedding service and no
 * network: Chinese substring keys plus recent context are enough for this app's small histories.
 */
class MemorySearch(
    private val dao: RujiuDao,
) {
    suspend fun search(
        chatId: String,
        query: String,
        maxHits: Int = 5,
    ): List<RetrievedSnippet> {
        val terms = terms(query)
        if (terms.isEmpty()) return emptyList()
        val candidates = mutableListOf<Message>()
        for (term in terms.take(4)) {
            candidates += dao.searchTextMessages(chatId, term, 20)
        }
        if (candidates.isEmpty()) return emptyList()
        val joined = query.lowercase()
        return candidates
            .distinctBy { it.id }
            .sortedWith(compareByDescending<Message> { message -> score(message, joined) }.thenByDescending { it.createdAt })
            .take(maxHits.coerceIn(1, 5))
            .map { message ->
                RetrievedSnippet(
                    id = message.id,
                    title = "${formatDate(message.createdAt)} · ${message.senderName.ifBlank { "聊天记录" }}",
                    text = message.text.take(280),
                    sourceLabel = if (message.source.name == "IMPORTED") "原始聊天记录" else "历史对话",
                    createdAt = message.createdAt,
                )
            }
    }

    internal fun terms(query: String): List<String> {
        val raw = query.trim().lowercase()
        if (raw.isBlank()) return emptyList()
        val chunks = Regex("[\\p{Han}A-Za-z0-9]{2,}").findAll(raw).map { it.value }.toMutableList()
        if (raw.length >= 2 && raw.length <= 24) chunks += raw
        // For long Chinese queries, bigrams catch substring matches that the whole query would miss.
        Regex("[\\p{Han}]{2,}").findAll(raw).forEach { match ->
            val word = match.value
            if (word.length in 3..16) {
                for (i in 0 until word.length - 1) chunks += word.substring(i, i + 2)
            }
        }
        return chunks
            .filter { it.length >= 2 }
            .distinct()
            .sortedByDescending { it.length }
            .take(8)
    }

    private fun score(
        message: Message,
        query: String,
    ): Int {
        val text = message.text.lowercase()
        var score = if (text.contains(query)) 30 else 0
        score += query.split(' ', '，', ',', '。', '？', '！').filter { it.length >= 2 }.count { text.contains(it) } * 8
        score += minOf(10, text.length / 40)
        return score
    }

    private fun formatDate(epochMs: Long): String =
        if (epochMs <= 0L) "—" else SimpleDateFormat("yyyy-MM-dd", Locale.CHINA).format(Date(epochMs))
}
