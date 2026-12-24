package app.rujiu.android.ingest.work

import app.rujiu.android.core.model.Chat
import app.rujiu.android.core.model.ChatMember
import app.rujiu.android.core.model.ImportJob
import app.rujiu.android.core.model.ImportStats
import app.rujiu.android.core.model.Message
import app.rujiu.android.core.model.MessageSource
import app.rujiu.android.core.model.MessageState
import app.rujiu.android.core.model.Persona
import app.rujiu.android.core.model.SenderType
import app.rujiu.android.core.util.Ids
import app.rujiu.android.ingest.model.NormalizedConversation
import app.rujiu.android.ingest.model.NormalizedParticipant
import app.rujiu.android.ingest.stats.ImportReport
import app.rujiu.android.ingest.stats.IngestStatsCalculator
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import java.time.ZoneId

data class ImportPlan(
    val chat: Chat,
    val members: List<ChatMember>,
    val personas: List<Persona>,
    val messages: List<Message>,
    val stats: ImportStats,
    val report: ImportReport,
    val job: ImportJob,
)

data class PlannedImport(
    val plan: ImportPlan,
    val warnings: List<String>,
)

/**
 * Pure mapping from a normalized conversation to database rows. All identifiers are deterministic
 * so importing the same export again only adds missing rows.
 */
object ImportPlanner {
    fun plan(
        conversation: NormalizedConversation,
        selfId: String?,
        aliveSourceIds: Set<String> = emptySet(),
        mediaBySourcePath: Map<String, String> = emptyMap(),
        now: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): PlannedImport {
        val chosenSelf = selfId ?: conversation.selfId
        require(!chosenSelf.isNullOrBlank()) { "这份导出无法确认「我」是谁，请先点选你自己。" }
        require(conversation.messages.isNotEmpty()) { "没有可导入的消息。" }
        val participants = linkedMapOf<String, NormalizedParticipant>()
        conversation.participants.forEach { participants[it.id] = it }
        conversation.messages.forEach { message ->
            if (message.senderId.isNotBlank() && participants[message.senderId] == null) {
                participants[message.senderId] =
                    NormalizedParticipant(
                        id = message.senderId,
                        name = message.senderName.ifBlank { message.senderId },
                    )
            }
        }
        if (participants[chosenSelf] == null) {
            val inferredName =
                conversation.messages.firstOrNull { it.senderId == chosenSelf && it.senderName.isNotBlank() }?.senderName
                    ?: "我"
            participants[chosenSelf] = NormalizedParticipant(chosenSelf, inferredName)
        }

        val nonSelf = participants.values.filter { it.id != chosenSelf }
        val selfParticipant = participants.getValue(chosenSelf)
        val chatId = Ids.importedChatId(conversation.sourceTool, conversation.stableKey)
        val ordered = conversation.messages.sortedWith(compareBy({ it.timeMs }, { it.sourceId.orEmpty() }))
        val personaBySource = nonSelf.associate { it.id to Ids.importedPersonaId(chatId, it.id) }

        // Group members may all start silent (isAlive = false) and be revived later in group settings.
        val alive =
            if (conversation.kind ==
                app.rujiu.android.core.model.ChatKind.DIRECT
            ) {
                nonSelf.map { it.id }.toSet()
            } else {
                aliveSourceIds.intersect(nonSelf.map { it.id }.toSet())
            }

        val personas =
            nonSelf.map { participant ->
                Persona(
                    id = personaBySource.getValue(participant.id),
                    name = participant.remark?.takeIf { it.isNotBlank() } ?: participant.name.ifBlank { participant.id },
                    aliases = listOfNotNull(participant.name.takeIf { it.isNotBlank() && it != participant.remark }).distinct(),
                    relation = "",
                    avatarUri = participant.avatarPath?.let { mediaBySourcePath[it] },
                    profileJson = "{}",
                    systemPrompt = "",
                    sourceChatId = chatId,
                    createdAt = now,
                    updatedAt = now,
                )
            }

        val members =
            nonSelf.map { participant ->
                ChatMember(
                    chatId = chatId,
                    personaId = personaBySource.getValue(participant.id),
                    displayName = participant.remark?.takeIf { it.isNotBlank() } ?: participant.name.ifBlank { participant.id },
                    joinedAt = now,
                    isAlive = participant.id in alive,
                )
            }

        val sourceIdToId =
            ordered
                .filter { !it.sourceId.isNullOrBlank() }
                .associate { it.sourceId!! to stableMessageId(chatId, it) }
        val seenIds = mutableSetOf<String>()
        val warnings = conversation.warnings.toMutableList()
        val skippedRows = mutableListOf<String>()
        val messages =
            ordered.mapNotNull { message ->
                val id = stableMessageId(chatId, message)
                if (!seenIds.add(id)) {
                    skippedRows.add("跳过重复消息：${message.sourceId ?: id}")
                    return@mapNotNull null
                }
                val isSelf = message.senderId == chosenSelf
                val senderName =
                    when {
                        isSelf -> selfParticipant.name.ifBlank { "我" }
                        else -> message.senderName.ifBlank { participants[message.senderId]?.name ?: message.senderId }
                    }
                Message(
                    id = id,
                    chatId = chatId,
                    senderType = if (isSelf) SenderType.SELF else SenderType.PERSONA,
                    personaId = if (isSelf) null else personaBySource[message.senderId],
                    kind = message.kind,
                    text = message.text,
                    mediaUri = message.mediaPath?.let { mediaBySourcePath[it] },
                    payloadJson = payloadWithQuote(message.payloadJson, message.quoteText, message.rawType),
                    source = MessageSource.IMPORTED,
                    state = MessageState.SENT,
                    createdAt = message.timeMs,
                    replyToId = message.replyToSourceId?.let { sourceIdToId[it] },
                    proactive = false,
                    senderName = senderName,
                    senderId = message.senderId,
                )
            }

        val conversationWithSelf = conversation.copy(selfId = chosenSelf)
        val missing = conversationWithSelf.mediaPaths.filter { it !in mediaBySourcePath }
        val stats = IngestStatsCalculator.compute(chatId, conversationWithSelf.messages, zone)
        val report =
            IngestStatsCalculator.report(
                conversationWithSelf.copy(warnings = warnings),
                missingMedia = missing,
                skipped = skippedRows,
                zone = zone,
            )
        val lastAt = messages.maxOfOrNull { it.createdAt } ?: now
        val firstAt = messages.minOfOrNull { it.createdAt } ?: now
        val chat =
            Chat(
                id = chatId,
                kind = conversation.kind,
                title = conversation.title.ifBlank { "未命名聊天" },
                createdAt = firstAt,
                lastActivityAt = lastAt,
                unreadCount = 0,
                sourceTool = conversation.sourceTool,
                sourceKey = conversation.stableKey,
                selfId = chosenSelf,
                participantsJson = Json.encodeToString(participants.values.toList()),
            )
        val job =
            ImportJob(
                id = Ids.newId("job"),
                chatId = chatId,
                sourceTool = conversation.sourceTool,
                fileName = conversation.stableKey,
                importedAt = now,
                messageCount = messages.size,
                dateFrom = conversation.dateFrom,
                dateTo = conversation.dateTo,
                warningsJson = Json.encodeToString(warnings),
                status = "done",
                reportJson = Json.encodeToString(report),
            )
        return PlannedImport(
            ImportPlan(chat, members, personas, messages, stats, report, job),
            warnings,
        )
    }

    fun mediaPaths(conversation: NormalizedConversation): List<String> =
        (conversation.messages.mapNotNull { it.mediaPath } + conversation.participants.mapNotNull { it.avatarPath }).distinct()

    private fun stableMessageId(
        chatId: String,
        message: app.rujiu.android.ingest.model.NormalizedMessage,
    ): String =
        Ids.importedMessageId(
            chatId = chatId,
            sourceId = message.sourceId,
            timeMs = message.timeMs,
            senderKey = message.senderId,
            kind = message.kind.name,
            text = message.text,
            mediaToken = message.mediaPath.orEmpty(),
        )

    private fun payloadWithQuote(
        original: String?,
        quote: String?,
        rawType: String?,
    ): String? {
        if (quote == null && rawType == null) return original
        val base: JsonObject =
            runCatching { original?.let { Json.parseToJsonElement(it) as JsonObject } }.getOrNull() ?: JsonObject(emptyMap())
        val merged =
            buildJsonObject {
                base.forEach { (key, value) -> put(key, value) }
                if (quote != null) put("quoteText", JsonPrimitive(quote))
                if (rawType != null) put("rawType", JsonPrimitive(rawType))
            }
        return merged.toString()
    }
}
