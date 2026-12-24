@file:Suppress("ktlint:standard:property-naming")

package app.rujiu.android.gateway

import app.rujiu.android.core.error.AppError

data class GatewayConfig(
    val baseUrl: String,
    val model: String,
    val hasKey: Boolean,
)

/** Content sent to the model after all context assembly is done. */
data class GatewayMessage(
    val role: String,
    val content: String,
    val imageDataUrls: List<String> = emptyList(),
)

data class GatewayUsage(
    val promptTokens: Int,
    val completionTokens: Int,
    val totalTokens: Int,
    val estimated: Boolean = false,
)

data class GatewayResponse(
    val content: String,
    val reasoningContent: String?,
    val usage: GatewayUsage?,
    val model: String?,
)

/** One completed provider call, ready to be persisted as a UsageRecord. */
data class GatewayUsageEvent(
    val purpose: GatewayPurpose,
    val usage: GatewayUsage,
    val model: String = "",
    val chatId: String? = null,
)

enum class GatewayPurpose {
    CHAT,
    PROFILE,
    MEMORY,
    SUMMARY,
    SCHEDULE,
    PROACTIVE,
    TEST,
    TRANSCRIBE,
}

sealed interface StreamEvent {
    data class Started(
        val model: String?,
    ) : StreamEvent

    data class TextDelta(
        val text: String,
    ) : StreamEvent

    data class Usage(
        val usage: GatewayUsage,
    ) : StreamEvent

    data class Completed(
        val finishReason: String?,
    ) : StreamEvent

    data class Failed(
        val error: AppError,
    ) : StreamEvent
}

class GatewayException(
    val appError: AppError,
) : Exception(appError.userMessage)

data class ConnectionTestResult(
    val ok: Boolean,
    val message: String,
    val suggestion: String? = null,
)

/** Outcome of the optional OpenAI-compatible audio transcription endpoint. */
sealed interface TranscriptionOutcome {
    data class Success(
        val text: String,
    ) : TranscriptionOutcome

    data object Unsupported : TranscriptionOutcome

    data class Failure(
        val error: AppError,
    ) : TranscriptionOutcome
}

/**
 * The single, read-only "most like" preset used by every conversational request.
 * Initial values are candidates from public model guidance and synthetic reasoning;
 * they are deliberately not UI-editable. Recalibrate only by shipping a new build.
 */
object LikeMostPreset {
    const val temperature: Double = 0.93
    const val topP: Double = 0.95
    const val presencePenalty: Double = 0.20
    const val frequencyPenalty: Double = 0.30
    const val maxTokens: Int = 2048
}

/** Internal low-temperature preset for extraction, summarisation and scheduling. */
object StructuredPreset {
    const val temperature: Double = 0.20
    const val topP: Double = 0.80
    const val maxTokens: Int = 1200
}

/** Built-in context windows; unknown models fall back to 32K. A user budget caps how much history is loaded. */
object ModelCatalog {
    const val DEFAULT_CONTEXT_WINDOW = 32_768

    @Volatile
    private var contextWindowOverride: Int? = null

    fun applyContextWindowOverride(tokens: Int?) {
        contextWindowOverride = tokens?.takeIf { it > 0 }
    }

    fun contextWindow(model: String): Int {
        val builtin = builtinContextWindow(model)
        val cap = contextWindowOverride ?: return builtin
        return minOf(cap, builtin)
    }

    private fun builtinContextWindow(model: String): Int {
        val m = model.trim().lowercase()
        return when {
            m.contains("deepseek-v4") -> 1_000_000
            m.contains("deepseek") -> 65_536
            m.contains("gpt-5") -> 400_000
            m.contains("gpt-4.1") || m.contains("gpt-4o") -> 128_000
            m.contains("gpt-4") -> 128_000
            m.contains("gpt-3.5") -> 16_385
            m.contains("claude") -> 200_000
            m.contains("gemini") -> 1_000_000
            m.contains("qwen") -> 131_072
            m.contains("kimi") -> 262_144
            m.contains("glm") -> 131_072
            m.contains("grok") -> 256_000
            m.contains("minimax") -> 262_144
            m.contains("mimo") -> 262_144
            else -> DEFAULT_CONTEXT_WINDOW
        }
    }
}
