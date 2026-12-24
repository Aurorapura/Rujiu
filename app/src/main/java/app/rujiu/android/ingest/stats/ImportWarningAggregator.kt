package app.rujiu.android.ingest.stats

import kotlinx.serialization.Serializable

@Serializable
data class WarningCategoryCount(
    val category: String,
    val label: String,
    val count: Int,
)

data class WarningAggregation(
    val totalCount: Int = 0,
    val groups: List<WarningCategoryCount> = emptyList(),
)

/**
 * Aggregates tens of thousands of per-message parser warnings into a handful of category counts.
 * Runs in one pass and keeps its internal map bounded (never allocates one label per message).
 */
object ImportWarningAggregator {
    const val DEFAULT_MAX_GROUPS: Int = 5
    private const val MAX_TRACKED_CATEGORIES: Int = 48
    private const val OTHER_KEY = "other"

    fun aggregate(
        warnings: List<String>,
        maxGroups: Int = DEFAULT_MAX_GROUPS,
    ): WarningAggregation {
        val accumulator = Accumulator()
        warnings.forEach(accumulator::add)
        return accumulator.snapshot(maxGroups)
    }

    internal class Accumulator {
        private val counts = LinkedHashMap<String, Int>()
        private val labels = mutableMapOf<String, String>()
        var total: Int = 0
            private set

        private fun record(
            key: String,
            label: String,
        ) {
            if (!counts.containsKey(key) && counts.size >= MAX_TRACKED_CATEGORIES) {
                counts[OTHER_KEY] = (counts[OTHER_KEY] ?: 0) + 1
                labels[OTHER_KEY] = "其它解析提示"
            } else {
                counts[key] = (counts[key] ?: 0) + 1
                labels.putIfAbsent(key, label)
            }
        }

        fun add(raw: String) {
            total++
            val known = classify(raw)
            if (known != null) {
                record(known.first, known.second)
            } else {
                val template = normalizeTemplate(raw)
                record("template:$template", template.ifBlank { "其它解析提示" })
            }
        }

        fun snapshot(maxGroups: Int): WarningAggregation {
            if (total == 0 || maxGroups <= 0) return WarningAggregation(total, emptyList())
            val sorted =
                counts.entries
                    .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { labels[it.key] })
            val groups =
                if (sorted.size <= maxGroups) {
                    sorted.map { (key, count) -> WarningCategoryCount(key, labels[key] ?: "其它解析提示", count) }
                } else {
                    // Keep the shown buckets summing to the real total: fold everything past the
                    // top slots into one tail bucket instead of silently dropping its count.
                    val top = sorted.take(maxGroups - 1)
                    val remainder = total - top.sumOf { it.value }
                    top.map { (key, count) -> WarningCategoryCount(key, labels[key] ?: "其它解析提示", count) } +
                        WarningCategoryCount("other_remainder", "其它解析提示", remainder)
                }
            return WarningAggregation(totalCount = total, groups = groups)
        }
    }

    private fun classify(raw: String): Pair<String, String>? =
        when {
            raw.contains("时间") || raw.contains("time") || raw.contains("timestamp") || raw.contains("createTime") -> {
                "time" to "消息时间缺失或格式异常（已跳过或修正）"
            }

            raw.contains("类型") || raw.contains("msgType") || raw.contains("localType") || raw.contains("type") -> {
                "kind" to "不常见的消息类型（已保留原始内容）"
            }

            raw.contains("重复") || raw.contains("duplicate", ignoreCase = true) -> {
                "duplicate" to "重复消息（已自动去重）"
            }

            raw.contains("昵称") || raw.contains("姓名") || raw.contains("名字") || raw.contains("senderName") ||
                raw.contains("account") || raw.contains("哪一位是你") || raw.contains("「我」") || raw.contains("isSelf") -> {
                "identity" to "身份信息不完整（昵称缺失或需手动确认「我」）"
            }

            raw.contains("图片") || raw.contains("视频") || raw.contains("媒体") || raw.contains("文件缺失") ||
                raw.contains("media") || raw.contains("语音") -> {
                "media" to "图片、语音等媒体文件缺失（已保留文字）"
            }

            raw.contains("不是对象") || raw.contains("格式") || raw.contains("解析失败") || raw.contains("跳过") -> {
                "skipped" to "格式异常的内容行（已跳过）"
            }

            else -> {
                null
            }
        }

    private val hexLikeRegex = Regex("(?i)\\b[0-9a-f]{6,}\\b")

    /** Strips per-row indices and ids so `"第 1 条..."` and `"第 2 条..."` collapse into one bucket. */
    internal fun normalizeTemplate(raw: String): String =
        raw
            .replace(hexLikeRegex, "#")
            .replace(Regex("\\d+"), "#")
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(32)
}

/**
 * Bounded accumulator used by parsers while reading messages: keeps category counts plus at most
 * [maxSamples] raw samples, so a file with tens of thousands of bad rows never materialises tens
 * of thousands of warning Strings. Full counts stay exact in [total] / [groups].
 */
class WarningCollector(
    private val maxSamples: Int = 200,
) {
    private val rawSamples = ArrayList<String>()
    private val accumulator = ImportWarningAggregator.Accumulator()

    val total: Int
        get() = accumulator.total

    val samples: List<String>
        get() = rawSamples

    fun add(message: String) {
        accumulator.add(message)
        if (rawSamples.size < maxSamples) rawSamples += message
    }

    fun groups(maxGroups: Int = ImportWarningAggregator.DEFAULT_MAX_GROUPS): List<WarningCategoryCount> =
        accumulator.snapshot(maxGroups).groups
}
