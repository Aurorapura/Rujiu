package app.rujiu.android.ingest.adapter

import app.rujiu.android.ingest.model.ImportFormatException
import kotlinx.serialization.SerializationException
import java.util.Locale

/**
 * User-facing failure summary. Raw parser / schema / JSON-offset messages never appear in
 * [reason] or [suggestion]; they are kept (truncated, path-stripped) in [technicalDetail] for the
 * collapsed "查看技术细节" section.
 */
data class ImportErrorInfo(
    val reason: String,
    val suggestion: String,
    val technicalDetail: String? = null,
)

object ImportErrorFormatter {
    const val MAX_TECHNICAL_CHARS: Int = 400

    fun fromThrowable(
        error: Throwable,
        fileName: String? = null,
    ): ImportErrorInfo {
        val raw =
            buildString {
                error.message?.takeIf { it.isNotBlank() }?.let { append(it) } ?: append(error.javaClass.simpleName)
            }
        val technical = buildTechnicalDetail(error, fileName)
        if (error is ImportFormatException) {
            val clean = cleanHumanMessage(error.message.orEmpty())
            if (clean != null) {
                return ImportErrorInfo(
                    reason = clean,
                    suggestion = suggestionFor(clean),
                    technicalDetail = technical,
                )
            }
        }
        val text = raw.lowercase(Locale.ROOT)
        val (reason, suggestion) =
            when {
                text.contains("zip") || text.contains("压缩包") -> {
                    "压缩包打不开，可能已损坏、加密或结构不对。" to "请用不带密码的 ZIP 重新打包导出文件后再试。"
                }

                text.contains("空的") || text.contains("0 条") || text.contains("没有可导入") || text.contains("没有任何") -> {
                    "这份文件里没有可读取的聊天记录。" to "请确认导出时包含了消息内容，或换一份完整的导出文件重试。"
                }

                text.contains("截断") || text.contains("损坏") || text.contains("没导出完") || error is SerializationException -> {
                    "文件内容不完整，可能没导出完。" to "请用导出工具重新完整导出为 JSON 或 CSV 后再试。"
                }

                text.contains("超过") || text.contains("过大") || text.contains("太大") -> {
                    "文件太大了，超出单次导入的限制。" to "请在导出工具里按联系人或时间段分批导出后再试。"
                }

                text.contains("权限") || text.contains("permission") -> {
                    "没有权限读取这个文件。" to "请重新选择文件，并确认文件还在手机里。"
                }

                else -> {
                    "这份文件的格式和常见导出格式对不上。" to "请确认文件来自聊天记录导出工具（支持 JSON / CSV / HTML 表格及其 ZIP 包）。"
                }
            }
        return ImportErrorInfo(reason, suggestion, technical)
    }

    /** Compact warning-safe summary for files skipped inside a partially valid batch / ZIP. */
    fun skippedFileMessage(
        fileName: String,
        error: Throwable,
    ): String {
        val info = fromThrowable(error, fileName)
        return "「$fileName」未能导入：${info.reason}"
    }

    private fun cleanHumanMessage(message: String): String? {
        if (message.isBlank()) return null
        val looksTechnical =
            message.contains("personachat") ||
                message.contains('{') ||
                message.contains("msgType") ||
                message.contains("SerializationException") ||
                Regex("""[A-Za-z]:[\\/]""").containsMatchIn(message) ||
                Regex("""\b(offset|line|column)\s+\d+""", RegexOption.IGNORE_CASE).containsMatchIn(message) ||
                message.length > 120
        if (!looksTechnical) return message.trim()
        val lower = message.lowercase(Locale.ROOT)
        return when {
            "压缩包" in message || "zip" in lower -> "压缩包打不开，可能已损坏、加密或结构不对。"
            "截断" in message || "没导出完" in message || "损坏" in message -> "文件内容不完整，可能没导出完。"
            "0 条" in message || "没有任何" in message || "没有可导入" in message -> "这份文件里没有可读取的聊天记录。"
            else -> "这份文件的格式和常见导出格式对不上。"
        }
    }

    private fun suggestionFor(reason: String): String =
        when {
            "不完整" in reason -> "请用导出工具重新完整导出为 JSON 或 CSV 后再试。"
            "没有可读取" in reason || "里没有" in reason -> "请确认导出时包含了消息内容，或换一份导出文件重试。"
            "压缩包" in reason -> "请用不带密码的 ZIP 重新打包导出文件后再试。"
            "权限" in reason -> "请重新选择文件，并确认文件还在手机里。"
            "太大" in reason || "限制" in reason -> "请在导出工具里按联系人或时间段分批导出后再试。"
            else -> "请确认文件来自聊天记录导出工具（支持 JSON / CSV / HTML 表格及其 ZIP 包）。"
        }

    private fun buildTechnicalDetail(
        error: Throwable,
        fileName: String?,
    ): String {
        val combined =
            listOfNotNull(error.message, (error as? ImportFormatException)?.technicalDetail)
                .distinct()
                .joinToString(" | ")
        val raw =
            combined
                .replace(Regex("""[A-Za-z]:[\\/](?:[^\s\\/:*?"<>|]+[\\/]?)+"""), "<本地路径>")
                .replace(Regex("""(/storage/[^\s,]+|/data/[^\s,]+)"""), "<本地路径>")
                .trim()
        val prefix =
            buildList {
                fileName?.takeIf { it.isNotBlank() }?.let { add("文件：$it") }
                add(error.javaClass.simpleName.ifBlank { "Exception" })
            }.joinToString(" · ")
        return "$prefix${if (raw.isNotBlank()) " — $raw" else ""}".take(MAX_TECHNICAL_CHARS)
    }
}
