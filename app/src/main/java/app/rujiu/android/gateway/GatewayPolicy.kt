package app.rujiu.android.gateway

import app.rujiu.android.core.error.AppError
import app.rujiu.android.core.error.AppErrorKind
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/**
 * Applies the one self-heal rule that belongs above the raw HTTP client: after a provider says
 * the context is too long, drop older conversation layers and try exactly once more. If the
 * second attempt still overflows, the user sees an actionable "lower the context window" error.
 */
class GatewayPolicy(
    private val client: GatewayClient,
    private val shrinkContext: (List<GatewayMessage>) -> List<GatewayMessage> = ::shrinkContextForRetry,
) {
    suspend fun complete(
        config: GatewayConfig,
        apiKey: String,
        messages: List<GatewayMessage>,
        purpose: GatewayPurpose = GatewayPurpose.CHAT,
        maxTokensOverride: Int? = null,
        chatId: String? = null,
    ): GatewayResponse =
        try {
            client.complete(config, apiKey, messages, purpose, maxTokensOverride, chatId)
        } catch (e: GatewayException) {
            if (e.appError.kind != AppErrorKind.CONTEXT_OVERFLOW) throw e
            val smaller = shrinkContext(messages)
            if (smaller == messages) throw e
            client.complete(config, apiKey, smaller, purpose, maxTokensOverride, chatId)
        }

    fun streamChat(
        config: GatewayConfig,
        apiKey: String,
        messages: List<GatewayMessage>,
        purpose: GatewayPurpose = GatewayPurpose.CHAT,
        maxTokensOverride: Int? = null,
        chatId: String? = null,
    ): Flow<StreamEvent> =
        flow {
            var current = messages
            var retried = false
            while (true) {
                var overflow: AppError? = null
                client
                    .streamChat(config, apiKey, current, purpose, maxTokensOverride, chatId)
                    .collect { event ->
                        if (event is StreamEvent.Failed && event.error.kind == AppErrorKind.CONTEXT_OVERFLOW && !retried) {
                            overflow = event.error
                        } else {
                            emit(event)
                        }
                    }
                val failed = overflow ?: break
                if (retried) {
                    emit(StreamEvent.Failed(failed))
                    break
                }
                retried = true
                val smaller = shrinkContext(current)
                if (smaller == current) {
                    emit(StreamEvent.Failed(failed))
                    break
                }
                current = smaller
            }
        }
}

/**
 * Cheap, deterministic first fallback: keep the leading system prompt and the newer half of the
 * conversation. Callers that have a layer-aware assembler can pass a smarter shrinker instead.
 */
fun shrinkContextForRetry(messages: List<GatewayMessage>): List<GatewayMessage> {
    if (messages.size <= 2) return messages
    val firstSystem = messages.firstOrNull { it.role == "system" }
    val conversation = messages.filterNot { it.role == "system" }
    val keep = (conversation.size / 2).coerceAtLeast(1)
    val tail = conversation.takeLast(keep)
    return buildList {
        firstSystem?.let(::add)
        addAll(tail)
    }
}
