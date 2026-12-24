package app.rujiu.android.ingest.stats

import app.rujiu.android.core.model.ImportStats
import app.rujiu.android.ingest.model.NormalizedConversation
import app.rujiu.android.ingest.model.NormalizedMessage
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.ZoneId

@Serializable
data class TermCount(
    val term: String,
    val count: Int,
)

@Serializable
data class ParticipantCount(
    val name: String,
    val count: Int,
    val isSelf: Boolean = false,
)

@Serializable
data class ImportReport(
    val totalMessages: Int,
    val dateFrom: Long? = null,
    val dateTo: Long? = null,
    val kindCounts: Map<String, Int> = emptyMap(),
    val topParticipants: List<ParticipantCount> = emptyList(),
    val missingMedia: Int = 0,
    val missingMediaSamples: List<String> = emptyList(),
    val skippedRows: Int = 0,
    val skippedReasons: List<String> = emptyList(),
    val warningCount: Int = 0,
    val totalParticipants: Int = 0,
    val warningGroups: List<WarningCategoryCount> = emptyList(),
    val topEmojis: List<TermCount> = emptyList(),
    val topWords: List<TermCount> = emptyList(),
)

/** Pure, deterministic local statistics: no network, no LLM and no clock dependence. */
object IngestStatsCalculator {
    private val wordRegex = Regex("[\\p{IsHan}]{2,}|[A-Za-z][A-Za-z0-9]{2,}")
    private val stopWords =
        setOf(
            "我们",
            "你们",
            "他们",
            "什么",
            "怎么",
            "这个",
            "那个",
            "就是",
            "没有",
            "可以",
            "一个",
            "不是",
            "还是",
            "知道",
            "觉得",
            "真的",
            "然后",
            "但是",
            "因为",
            "所以",
            "如果",
            "已经",
            "现在",
            "今天",
            "明天",
            "哈哈",
            "哈哈哈",
            "哈哈哈哈",
            "the",
            "and",
            "that",
            "this",
            "you",
            "for",
            "with",
            "have",
            "not",
            "are",
        )

    fun compute(
        chatId: String,
        messages: List<NormalizedMessage>,
        zone: ZoneId = ZoneId.systemDefault(),
    ): ImportStats {
        if (messages.isEmpty()) return ImportStats(chatId)
        val hours = mutableMapOf<Int, Int>()
        val weekdays = mutableMapOf<Int, Int>()
        val emojiCounts = mutableMapOf<String, Int>()
        val wordCounts = mutableMapOf<String, Int>()
        var totalLength = 0L
        var textCount = 0
        val latencies = mutableListOf<Long>()
        var maxBurst = 0
        var currentBurst = 0
        var previousSender: String? = null
        var previousTime: Long? = null

        messages.sortedBy { it.timeMs }.forEach { message ->
            val instant = Instant.ofEpochMilli(message.timeMs).atZone(zone)
            hours[instant.hour] = (hours[instant.hour] ?: 0) + 1
            weekdays[instant.dayOfWeek.value] = (weekdays[instant.dayOfWeek.value] ?: 0) + 1

            if (previousSender == message.senderId) currentBurst++ else currentBurst = 1
            if (currentBurst > maxBurst) maxBurst = currentBurst
            if (previousSender != null && previousSender != message.senderId) {
                val delta = message.timeMs - (previousTime ?: message.timeMs)
                if (delta in 0..24 * 60 * 60 * 1000L) latencies.add(delta)
            }
            previousSender = message.senderId
            previousTime = message.timeMs

            if (message.kind == app.rujiu.android.core.model.MessageKind.TEXT) {
                val text = message.text.trim()
                if (text.isNotEmpty()) {
                    totalLength += text.codePointCount(0, text.length)
                    textCount++
                    extractEmojis(text).forEach { emoji ->
                        emojiCounts[emoji] = (emojiCounts[emoji] ?: 0) + 1
                    }
                    wordRegex.findAll(text).forEach { match ->
                        val w = match.value.lowercase()
                        if (w.length >= 2 && w !in stopWords) wordCounts[w] = (wordCounts[w] ?: 0) + 1
                    }
                }
            }
        }

        return ImportStats(
            chatId = chatId,
            hourHistogramJson = Json.encodeToString<Map<Int, Int>>(hours.toSortedMap()),
            weekdayHistogramJson = Json.encodeToString<Map<Int, Int>>(weekdays.toSortedMap()),
            replyLatencyMedianMs = median(latencies),
            avgMessageLength = if (textCount == 0) 0.0 else totalLength.toDouble() / textCount,
            burstLength = maxBurst.toDouble(),
            topEmojisJson = encodeTop(emojiCounts, 12),
            topWordsJson = encodeTop(wordCounts, 30),
        )
    }

    fun report(
        conversation: NormalizedConversation,
        missingMedia: List<String> = emptyList(),
        skipped: List<String> = emptyList(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): ImportReport {
        val stats = compute("report", conversation.messages, zone)
        val allParticipantCounts =
            conversation.messages
                .groupBy { it.senderId }
                .map { (id, msgs) ->
                    ParticipantCount(
                        name = msgs.firstOrNull { it.senderName.isNotBlank() }?.senderName?.ifBlank { id } ?: id.ifBlank { "未知" },
                        count = msgs.size,
                        isSelf = id == conversation.selfId,
                    )
                }.sortedWith(compareByDescending<ParticipantCount> { it.count }.thenBy { it.name })
        val distinctParticipants = LinkedHashSet<String>()
        conversation.participants.forEach { distinctParticipants.add(it.id) }
        conversation.messages.forEach { distinctParticipants.add(it.senderId) }
        val totalParticipants = if (distinctParticipants.isEmpty()) allParticipantCounts.size else distinctParticipants.size
        return ImportReport(
            totalMessages = conversation.messages.size,
            dateFrom = conversation.dateFrom,
            dateTo = conversation.dateTo,
            kindCounts =
                conversation.messages
                    .groupingBy { it.kind.name }
                    .eachCount()
                    .toSortedMap()
                    .toMap(),
            topParticipants = allParticipantCounts.take(10),
            missingMedia = missingMedia.size,
            missingMediaSamples = missingMedia.take(8),
            skippedRows = skipped.size,
            skippedReasons = skipped.take(20),
            warningCount = maxOf(conversation.warningTotal, conversation.warnings.size),
            totalParticipants = totalParticipants,
            warningGroups =
                conversation.warningGroups.ifEmpty {
                    ImportWarningAggregator.aggregate(conversation.warnings).groups
                },
            topEmojis = topEmojisFrom(stats),
            topWords = topWordsFrom(stats),
        )
    }

    fun topEmojisFrom(stats: ImportStats): List<TermCount> =
        runCatching { Json.decodeFromString<List<TermCount>>(stats.topEmojisJson) }.getOrDefault(emptyList())

    fun topWordsFrom(stats: ImportStats): List<TermCount> =
        runCatching { Json.decodeFromString<List<TermCount>>(stats.topWordsJson) }.getOrDefault(emptyList())

    private fun encodeTop(
        counts: Map<String, Int>,
        limit: Int,
    ): String =
        Json.encodeToString(
            counts.entries
                .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
                .take(limit)
                .map { TermCount(it.key, it.value) },
        )

    private fun extractEmojis(text: String): List<String> {
        val result = mutableListOf<String>()
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            val isEmoji =
                cp in 0x1F000..0x1FAFF ||
                    cp in 0x2600..0x27BF ||
                    cp in 0x1F1E6..0x1F1FF ||
                    cp == 0xFE0F
            if (isEmoji && cp != 0xFE0F) result.add(String(Character.toChars(cp)))
            i += Character.charCount(cp)
        }
        return result
    }

    private fun median(values: List<Long>): Long? {
        if (values.isEmpty()) return null
        val sorted = values.sorted()
        return if (sorted.size % 2 == 1) sorted[sorted.size / 2] else (sorted[sorted.size / 2 - 1] + sorted[sorted.size / 2]) / 2
    }
}
