package app.rujiu.android.chat.reply

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

data class ReplyDraft(
    val text: String,
    val replyTo: String? = null,
)

/**
 * The model is asked for {"messages":[{"text":"..."}]} with 1–4 bubbles. This parser is deliberately
 * forgiving about fences and extra keys, but never lets raw JSON reach the chat list.
 */
object ReplyProtocolParser {
    private val json =
        Json {
            ignoreUnknownKeys = true
            isLenient = true
        }

    fun parse(
        raw: String,
        allowedReplyToIds: Set<String> = emptySet(),
    ): List<ReplyDraft> {
        val stripped = stripFence(raw.trim())
        val fromJson = parseJson(stripped, allowedReplyToIds)
        if (fromJson.isNotEmpty()) return fromJson
        val plain = stripped.trim()
        // If it looked like JSON (including tool-call objects), never display the markup verbatim.
        if (plain.startsWith("{") || plain.startsWith("[")) {
            val fallback = findTextFields(plain).firstOrNull().orEmpty().trim()
            return if (fallback.isBlank()) emptyList() else listOf(ReplyDraft(fallback.take(2000)))
        }
        return if (plain.isBlank()) emptyList() else listOf(ReplyDraft(plain.take(3000)))
    }

    private fun parseJson(
        text: String,
        allowed: Set<String>,
    ): List<ReplyDraft> {
        val start = text.indexOf('{')
        val end = text.lastIndexOf('}')
        if (start < 0 || end <= start) return emptyList()
        val root = runCatching { json.parseToJsonElement(text.substring(start, end + 1)).jsonObject }.getOrNull() ?: return emptyList()
        val array =
            (root["messages"] as? JsonArray)
                ?: (root["bubbles"] as? JsonArray)
                ?: return emptyList()
        return array
            .mapNotNull { element ->
                when (element) {
                    is JsonObject -> {
                        val value =
                            element["text"]
                                ?.jsonPrimitive
                                ?.contentOrNull
                                ?.trim()
                                .orEmpty()
                        val reply = element["replyTo"]?.jsonPrimitive?.contentOrNull?.takeIf { it in allowed }
                        if (value.isBlank()) null else ReplyDraft(value.take(2000), reply)
                    }

                    is JsonPrimitive -> {
                        element.contentOrNull
                            ?.trim()
                            ?.takeIf { it.isNotBlank() }
                            ?.let { ReplyDraft(it.take(2000)) }
                    }

                    else -> {
                        null
                    }
                }
            }.take(4)
    }

    private fun findTextFields(text: String): List<String> =
        Regex("\"text\"\\s*:\\s*\"((?:\\\\.|[^\"\\\\])*)\"").findAll(text).map { it.groupValues[1] }.toList()

    private fun stripFence(text: String): String {
        if (!text.startsWith("```")) return text
        val firstLine = text.substringBefore('\n')
        val rest = text.substringAfter('\n', "")
        val body = rest.substringBeforeLast("```", rest)
        return if (firstLine.contains("json", ignoreCase = true) || firstLine.trim() == "```") body.trim() else text
    }
}
