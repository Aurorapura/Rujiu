package app.rujiu.android.core.model

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

/** The fourteen normalized message kinds required by ING-07. */
@Serializable
enum class MessageKind {
    TEXT,
    IMAGE,
    STICKER,
    VOICE,
    VIDEO,
    FILE,
    LINK,
    LOCATION,
    TRANSFER,
    RED_PACKET,
    CALL,
    SYSTEM,
    MERGED_FORWARD,
    UNKNOWN,
}

@Serializable
enum class ChatKind { DIRECT, GROUP }

@Serializable
enum class SenderType { SELF, PERSONA, SYSTEM }

@Serializable
enum class MessageSource { IMPORTED, GENERATED }

@Serializable
enum class MessageState { SENT, SENDING, FAILED, CANCELLED }

@Serializable
enum class MemoryScope { GLOBAL, PERSONA, CHAT }

@Serializable
enum class UsageKind { CHAT, PERSONA_ANALYSIS, SUMMARY, MEMORY, SCHEDULING, PROACTIVE, TEST, TRANSCRIBE }

@Serializable
@Entity(tableName = "personas")
data class Persona(
    @PrimaryKey val id: String,
    val name: String,
    val aliases: List<String> = emptyList(),
    val relation: String = "",
    val avatarUri: String? = null,
    val profileJson: String = "{}",
    val systemPrompt: String = "",
    val sourceChatId: String? = null,
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L,
)

@Serializable
@Entity(tableName = "chats")
data class Chat(
    @PrimaryKey val id: String,
    val kind: ChatKind,
    val title: String,
    val sceneText: String? = null,
    val createdAt: Long = 0L,
    val lastActivityAt: Long = 0L,
    val unreadCount: Int = 0,
    val proactiveEnabled: Boolean? = null,
    val proactiveWindowStart: String? = null,
    val proactiveWindowEnd: String? = null,
    val proactiveFrequency: String? = null,
    val sourceTool: String? = null,
    val sourceKey: String? = null,
    val selfId: String? = null,
    val participantsJson: String = "[]",
)

@Serializable
@Entity(tableName = "chat_members", primaryKeys = ["chatId", "personaId"], indices = [Index("personaId")])
data class ChatMember(
    val chatId: String,
    val personaId: String,
    val displayName: String,
    val joinedAt: Long = 0L,
    val isAlive: Boolean = true,
)

@Serializable
@Entity(
    tableName = "messages",
    indices = [Index("chatId"), Index("createdAt")],
)
data class Message(
    @PrimaryKey val id: String,
    val chatId: String,
    val senderType: SenderType,
    val personaId: String? = null,
    val kind: MessageKind = MessageKind.TEXT,
    val text: String = "",
    val mediaUri: String? = null,
    val payloadJson: String? = null,
    val source: MessageSource = MessageSource.GENERATED,
    val state: MessageState = MessageState.SENT,
    val createdAt: Long = 0L,
    val replyToId: String? = null,
    val proactive: Boolean = false,
    val senderName: String = "",
    val senderId: String? = null,
)

@Serializable
@Entity(tableName = "memories", indices = [Index("personaId"), Index("chatId")])
data class MemoryItem(
    @PrimaryKey val id: String,
    val personaId: String? = null,
    val chatId: String? = null,
    val scope: MemoryScope = MemoryScope.PERSONA,
    val category: String = "general",
    val text: String,
    val enabled: Boolean = true,
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L,
)

@Serializable
@Entity(tableName = "summaries")
data class Summary(
    @PrimaryKey val chatId: String,
    val throughMessageId: String,
    val text: String,
    val updatedAt: Long,
)

@Serializable
@Entity(tableName = "usage_records", indices = [Index("chatId"), Index("createdAt")])
data class UsageRecord(
    @PrimaryKey val id: String,
    val chatId: String? = null,
    val kind: UsageKind = UsageKind.CHAT,
    val model: String = "",
    val promptTokens: Int = 0,
    val completionTokens: Int = 0,
    val totalTokens: Int = 0,
    val createdAt: Long = 0L,
)

@Serializable
@Entity(tableName = "import_jobs", indices = [Index("chatId")])
data class ImportJob(
    @PrimaryKey val id: String,
    val chatId: String? = null,
    val sourceTool: String = "unknown",
    val fileName: String = "",
    val importedAt: Long = 0L,
    val messageCount: Int = 0,
    val dateFrom: Long? = null,
    val dateTo: Long? = null,
    val warningsJson: String = "[]",
    val status: String = "done",
    val reportJson: String = "{}",
)

@Serializable
@Entity(tableName = "import_stats")
data class ImportStats(
    @PrimaryKey val chatId: String,
    val hourHistogramJson: String = "{}",
    val weekdayHistogramJson: String = "{}",
    val replyLatencyMedianMs: Long? = null,
    val avgMessageLength: Double = 0.0,
    val burstLength: Double = 0.0,
    val topEmojisJson: String = "[]",
    val topWordsJson: String = "[]",
)
