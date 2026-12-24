package app.rujiu.android.ingest.detect

import app.rujiu.android.ingest.model.DetectionResult
import app.rujiu.android.ingest.model.ImportFormat
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/**
 * Chooses a parser from the content itself. Extensions are advisory only: a `.json` file with
 * an unknown shape is rejected with a reason rather than silently imported as zero messages.
 */
object FormatDetector {
    private val json =
        Json {
            ignoreUnknownKeys = true
            isLenient = false
        }

    fun detect(
        fileName: String,
        content: String,
    ): DetectionResult {
        if (content.isBlank()) return DetectionResult(ImportFormat.UNKNOWN, "文件是空的。", null)
        val cleaned = content.trimStart('\uFEFF', ' ', '\t', '\r', '\n')
        if (cleaned.startsWith("{") || cleaned.startsWith("[")) {
            val parsed =
                runCatching { json.parseToJsonElement(cleaned) }.getOrElse {
                    return DetectionResult(ImportFormat.UNKNOWN, "看起来是 JSON，但语法无法解析（可能被截断或损坏）。", null)
                }
            return when (val shape = describeJson(parsed)) {
                null -> DetectionResult(ImportFormat.UNKNOWN, "JSON 结构不在支持范围内。", "root=${describeTop(parsed)}")
                else -> shape
            }
        }
        if (cleaned.contains("<html", ignoreCase = true) || cleaned.contains("<table", ignoreCase = true)) {
            if (cleaned.contains("<tr", ignoreCase = true)) return DetectionResult(ImportFormat.TABLE_TEXT, detail = "html")
            return DetectionResult(ImportFormat.UNKNOWN, "HTML 中没有可读取的表格行。")
        }
        val firstLine = cleaned.lineSequence().firstOrNull().orEmpty()
        val header = firstLine.lowercase()
        val tableMarkers = listOf("content", "sender", "time", "text", "消息", "时间", "发送")
        if ((firstLine.contains(",") || firstLine.contains("\t")) && tableMarkers.count { header.contains(it) } >= 2) {
            return DetectionResult(ImportFormat.TABLE_TEXT, detail = "csv")
        }
        val ext = fileName.substringAfterLast('.', "").lowercase()
        return DetectionResult(ImportFormat.UNKNOWN, "文件类型「${ext.ifEmpty { "未知" }}」无法识别，或缺少可读取的消息字段。")
    }

    private fun describeTop(element: JsonElement): String =
        when (element) {
            is JsonObject -> element.keys.take(12).joinToString(",")
            is JsonArray -> if (element.isEmpty()) "[]" else "array(size=${element.size})"
            else -> element::class.simpleName ?: "?"
        }

    private fun describeJson(element: JsonElement): DetectionResult? =
        when (element) {
            is JsonObject -> {
                val schema = (element["schema"] as? JsonPrimitive)?.contentOrNull.orEmpty()
                when {
                    schema == "personachat.import.v1" -> {
                        DetectionResult(ImportFormat.CANONICAL_JSON_V1)
                    }

                    schema.startsWith("weflow-message/") -> {
                        DetectionResult(ImportFormat.WEFLOW_JSON)
                    }

                    element["messages"] is JsonArray -> {
                        detectMessages("object.messages", element["messages"] as JsonArray)
                    }

                    element["data"] is JsonArray && (element["data"] as JsonArray).isNotEmpty() -> {
                        when (firstObject(element["data"] as JsonArray)) {
                            null -> null
                            else -> detectArrayProperty("data", element["data"] as JsonArray)
                        }
                    }

                    else -> {
                        null
                    }
                }
            }

            is JsonArray -> {
                detectArrayProperty("array", element)
            }

            else -> {
                null
            }
        }

    private fun firstObject(array: JsonArray): JsonObject? = array.firstOrNull { it is JsonObject } as? JsonObject

    private fun detectArrayProperty(
        label: String,
        array: JsonArray,
    ): DetectionResult? {
        if (array.isEmpty()) return null
        val first = array.firstOrNull { it is JsonObject } as? JsonObject ?: return null
        val keys = first.keys.map { it.lowercase() }.toSet()
        return when {
            keys.any { it.contains("localtime") || it == "localtype" || it == "senderusername" } ||
                (keys.contains("localsend") && keys.contains("content")) -> {
                DetectionResult(ImportFormat.WEFLOW_JSON)
            }

            keys.any { it == "msgtype" || it == "isSender".lowercase() || it == "talker" || it == "talkerid" } -> {
                DetectionResult(ImportFormat.CHATLOG_JSON)
            }

            keys.any { it == "content" || it == "text" || it == "message" } &&
                keys.any { it == "sender" || it == "sendername" || it == "time" || it == "timestamp" } -> {
                DetectionResult(ImportFormat.WECHATMSG_JSON)
            }

            else -> {
                null
            }
        }
    }

    private fun detectMessages(
        label: String,
        messages: JsonArray,
    ): DetectionResult? {
        if (messages.isEmpty()) return null
        return detectArrayProperty(label, messages)
    }
}
