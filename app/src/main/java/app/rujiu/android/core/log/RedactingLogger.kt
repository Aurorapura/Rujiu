package app.rujiu.android.core.log

/**
 * A tiny logging facade whose only output is a flat, allow-list-shaped line.
 * Message bodies, prompts, export payloads and credentials must never reach a sink.
 */
class RedactingLogger(
    private val sink: (String) -> Unit,
) {
    fun info(
        event: String,
        fields: Map<String, Any?> = emptyMap(),
    ) {
        sink(format(event, fields))
    }

    fun warn(
        event: String,
        fields: Map<String, Any?> = emptyMap(),
    ) {
        sink(format(event, fields))
    }

    fun error(
        event: String,
        fields: Map<String, Any?> = emptyMap(),
    ) {
        sink(format(event, fields))
    }

    companion object {
        private val sensitiveKeys =
            setOf(
                "text",
                "content",
                "body",
                "prompt",
                "systemprompt",
                "apikey",
                "api_key",
                "authorization",
                "key",
                "messages",
                "payload",
                "draft",
                "token",
            )

        private val credentialPatterns =
            listOf(
                Regex("(?i)bearer\\s+[A-Za-z0-9._\\-]+"),
                Regex("(?i)(?:api[_-]?key|authorization|token)\\s*[=:]\\s*[^\\s,;]+"),
                Regex("sk-[A-Za-z0-9_-]{8,}"),
            )

        fun sanitize(value: String): String {
            var safe = value.replace(Regex("[\\r\\n\\t]+"), " ")
            credentialPatterns.forEach { safe = it.replace(safe, "[REDACTED]") }
            return safe.take(240)
        }

        fun format(
            event: String,
            fields: Map<String, Any?>,
        ): String {
            val prefix = "event=${sanitize(event).take(80)}"
            val rendered =
                fields.entries.joinToString(" ") { (key, value) ->
                    val valueText =
                        if (key.lowercase() in sensitiveKeys) {
                            "[REDACTED]"
                        } else {
                            sanitize(value?.toString().orEmpty())
                        }
                    "${sanitize(key).take(40)}=$valueText"
                }
            return if (rendered.isEmpty()) prefix else "$prefix $rendered"
        }
    }
}
