package app.rujiu.android.ingest.model

import app.rujiu.android.core.model.ChatKind
import app.rujiu.android.core.model.MessageKind
import kotlinx.serialization.Serializable

/** A participant as found in the export, before the user has confirmed which one is "me". */
@Serializable
data class NormalizedParticipant(
    val id: String,
    val name: String,
    val remark: String? = null,
    val avatarPath: String? = null,
    val signature: String? = null,
)

/**
 * One source message after normalization. Types that are not one of the fourteen known kinds are
 * represented as UNKNOWN with [rawType] and the untouched source object in [payloadJson].
 */
data class NormalizedMessage(
    val sourceId: String? = null,
    val senderId: String,
    val senderName: String = "",
    val timeMs: Long,
    val kind: MessageKind = MessageKind.TEXT,
    val text: String = "",
    val mediaPath: String? = null,
    val quoteText: String? = null,
    val replyToSourceId: String? = null,
    val rawType: String? = null,
    val payloadJson: String? = null,
)

/**
 * [selfId] is only populated when the source itself proves the account identity. Otherwise it is
 * null and the preview must ask the user to choose "我".
 */
data class NormalizedConversation(
    val sourceTool: String,
    val stableKey: String,
    val title: String,
    val kind: ChatKind,
    val participants: List<NormalizedParticipant>,
    val messages: List<NormalizedMessage>,
    val selfId: String? = null,
    /** Bounded sample of parser warnings; the full count lives in [warningTotal]. */
    val warnings: List<String> = emptyList(),
    val mediaPaths: List<String> = emptyList(),
    /** Total number of parser warnings before sampling; defaults to [warnings].size for hand-built data. */
    val warningTotal: Int = warnings.size,
    /** Pre-aggregated warning categories (Top N) collected while parsing; empty means derive from [warnings]. */
    val warningGroups: List<app.rujiu.android.ingest.stats.WarningCategoryCount> = emptyList(),
) {
    val dateFrom: Long? = messages.minOfOrNull { it.timeMs }
    val dateTo: Long? = messages.maxOfOrNull { it.timeMs }

    fun withSelf(participantId: String): NormalizedConversation = copy(selfId = participantId)

    /** Derive the candidate row shown before the full parse is committed. */
    fun toCandidate(index: Int): ConversationCandidate =
        ConversationCandidate(
            index = index,
            sourceTool = sourceTool,
            stableKey = stableKey,
            title = title,
            kind = kind,
            messageCount = messages.size,
            dateFrom = dateFrom,
            dateTo = dateTo,
            selfId = selfId,
        )
}

data class ConversationCandidate(
    val index: Int,
    val sourceTool: String,
    val stableKey: String,
    val title: String,
    val kind: ChatKind,
    val messageCount: Int,
    val dateFrom: Long?,
    val dateTo: Long?,
    val selfId: String?,
)

enum class ImportFormat(
    val label: String,
    val supported: Boolean = true,
) {
    CANONICAL_JSON_V1("标准 JSON v1"),
    WEFLOW_JSON("WeFlow JSON"),
    CHATLOG_JSON("chatlog JSON"),
    WECHATMSG_JSON("WeChatMsg JSON"),
    TABLE_TEXT("CSV / HTML 表格"),
    UNKNOWN("未识别", supported = false),
}

data class DetectionResult(
    val format: ImportFormat,
    val reason: String? = null,
    val detail: String? = null,
)

class ImportFormatException(
    message: String,
    val technicalDetail: String? = null,
) : IllegalArgumentException(message)

object SupportedFormats {
    /** Human-readable one-line summary shown next to the primary file button. */
    const val USER_SUMMARY: String = "支持常见的聊天记录导出文件（JSON / CSV / HTML / ZIP 等，兼容 WeFlow、chatlog、WeChatMsg 导出）"

    val descriptions: List<String> =
        listOf(
            "标准 JSON v1（推荐、字段最完整）",
            "WeFlow JSON 导出",
            "chatlog JSON 导出",
            "WeChatMsg / 通用 JSON 导出",
            "CSV / HTML 表格（含时间、发送人、内容列）",
            "ZIP：压缩包内的上述导出文件与媒体（不支持加密压缩包）",
        )

    /** Clean, jargon-free rejection used for the error detail fallback. */
    fun rejection(
        fileName: String,
        reason: String,
    ): String = "无法导入「$fileName」：$reason\n\n${descriptions.joinToString("；")}。请重新导出后再试。"
}
