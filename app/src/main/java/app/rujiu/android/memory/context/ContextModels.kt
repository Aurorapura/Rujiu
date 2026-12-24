package app.rujiu.android.memory.context

import app.rujiu.android.core.model.MemoryItem
import app.rujiu.android.core.model.Message
import app.rujiu.android.core.model.Summary
import app.rujiu.android.gateway.GatewayMessage
import app.rujiu.android.gateway.ModelCatalog
import kotlin.math.ceil

/** A local retrieval hit, already trimmed to a human-readable snippet. */
data class RetrievedSnippet(
    val id: String,
    val title: String,
    val text: String,
    val sourceLabel: String = "",
    val createdAt: Long? = null,
)

data class ContextInput(
    val systemPrompt: String,
    val memories: List<MemoryItem> = emptyList(),
    val summary: Summary? = null,
    val recent: List<Message> = emptyList(),
    val retrieved: List<RetrievedSnippet> = emptyList(),
    val windowTokens: Int = ModelCatalog.DEFAULT_CONTEXT_WINDOW,
    val outputReserve: Int = ContextBudget.outputReserve(windowTokens),
    val safetyMargin: Int = 0,
)

data class ContextLayerUsage(
    val l1: Int = 0,
    val l2: Int = 0,
    val l3: Int = 0,
    val l4: Int = 0,
    val l5: Int = 0,
) {
    val total: Int get() = l1 + l2 + l3 + l4 + l5
}

/**
 * Everything the UI context panel needs to show "约" estimates and what was actually used.
 * [trimmed] lists layers in the order they were reduced: L5 → L2 → L3 → L4.
 */
data class AssembledContext(
    val messages: List<GatewayMessage>,
    val layers: ContextLayerUsage,
    val windowTokens: Int,
    val outputReserve: Int,
    val availableTokens: Int,
    val usedTokens: Int,
    val retrieved: List<RetrievedSnippet>,
    val memoryIds: List<String>,
    val recentMessageIds: List<String>,
    val summaryUsed: Boolean,
    val trimmed: List<String>,
)

class ContextBudgetException(
    message: String,
) : IllegalArgumentException(message)

object ContextBudget {
    const val OUTPUT_RESERVE_FRACTION = 0.15
    const val MIN_OUTPUT_RESERVE = 512
    const val MEMORY_FRACTION = 0.15
    const val RETRIEVAL_FRACTION = 0.15
    const val SUMMARY_FRACTION = 0.35

    fun outputReserve(windowTokens: Int): Int = maxOf(MIN_OUTPUT_RESERVE, ceil(windowTokens * OUTPUT_RESERVE_FRACTION).toInt())

    fun available(
        windowTokens: Int,
        outputReserve: Int = outputReserve(windowTokens),
        safetyMargin: Int = 0,
    ): Int = windowTokens - outputReserve - safetyMargin

    fun memoryCap(windowTokens: Int): Int = (windowTokens * MEMORY_FRACTION).toInt()

    fun retrievalCap(windowTokens: Int): Int = (windowTokens * RETRIEVAL_FRACTION).toInt()
}
