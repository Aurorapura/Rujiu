package app.rujiu.android.core.db

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.Upsert
import app.rujiu.android.core.model.Chat
import app.rujiu.android.core.model.ChatKind
import app.rujiu.android.core.model.ChatMember
import app.rujiu.android.core.model.ImportJob
import app.rujiu.android.core.model.ImportStats
import app.rujiu.android.core.model.MemoryItem
import app.rujiu.android.core.model.Message
import app.rujiu.android.core.model.Persona
import app.rujiu.android.core.model.Summary
import app.rujiu.android.core.model.UsageRecord
import app.rujiu.android.privacy.EncryptedDatabaseFactory
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class RujiuConverters {
    @TypeConverter
    fun aliasesToString(value: List<String>): String = Json.encodeToString(value)

    @TypeConverter
    fun stringToAliases(value: String): List<String> = runCatching { Json.decodeFromString<List<String>>(value) }.getOrDefault(emptyList())
}

@Dao
interface RujiuDao {
    @Query("SELECT * FROM personas ORDER BY updatedAt DESC")
    fun observePersonas(): Flow<List<Persona>>

    @Query("SELECT * FROM personas ORDER BY updatedAt DESC")
    suspend fun listPersonas(): List<Persona>

    @Query("SELECT * FROM personas WHERE id = :id")
    suspend fun getPersona(id: String): Persona?

    @Upsert
    suspend fun upsertPersona(persona: Persona)

    @Upsert
    suspend fun upsertPersonas(personas: List<Persona>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertPersonasIgnore(personas: List<Persona>): List<Long>

    @Query("DELETE FROM personas WHERE id = :id")
    suspend fun deletePersona(id: String)

    @Query("SELECT * FROM chats ORDER BY lastActivityAt DESC")
    fun observeChats(): Flow<List<Chat>>

    @Query("SELECT * FROM chats WHERE id = :id")
    fun observeChat(id: String): Flow<Chat?>

    @Query("SELECT * FROM chats ORDER BY lastActivityAt DESC")
    suspend fun listChats(): List<Chat>

    @Query("SELECT * FROM chats WHERE id = :id")
    suspend fun getChat(id: String): Chat?

    @Upsert
    suspend fun upsertChat(chat: Chat)

    @Query("UPDATE chats SET lastActivityAt = :lastActivityAt WHERE id = :id AND lastActivityAt < :lastActivityAt")
    suspend fun touchChat(
        id: String,
        lastActivityAt: Long,
    )

    @Query("DELETE FROM chats WHERE id = :id")
    suspend fun deleteChat(id: String)

    @Query("SELECT * FROM chat_members WHERE chatId = :chatId ORDER BY displayName")
    suspend fun members(chatId: String): List<ChatMember>

    @Query("SELECT * FROM chat_members WHERE chatId = :chatId ORDER BY displayName")
    fun observeMembers(chatId: String): Flow<List<ChatMember>>

    @Upsert
    suspend fun upsertMembers(members: List<ChatMember>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertMembersIgnore(members: List<ChatMember>): List<Long>

    @Query("DELETE FROM chat_members WHERE chatId = :chatId")
    suspend fun deleteMembers(chatId: String)

    @Query("SELECT * FROM messages WHERE chatId = :chatId ORDER BY createdAt ASC, id ASC")
    suspend fun messages(chatId: String): List<Message>

    @Query("SELECT * FROM messages WHERE chatId = :chatId ORDER BY createdAt ASC, id ASC")
    fun observeMessages(chatId: String): Flow<List<Message>>

    @Query(
        "SELECT * FROM messages WHERE chatId = :chatId AND state = 'SENT' AND kind = 'TEXT' " +
            "AND text LIKE '%' || :term || '%' ORDER BY createdAt DESC, id DESC LIMIT :limit",
    )
    suspend fun searchTextMessages(
        chatId: String,
        term: String,
        limit: Int = 20,
    ): List<Message>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertMessagesIgnore(messages: List<Message>): List<Long>

    @Upsert
    suspend fun upsertMessage(message: Message)

    @Query("SELECT COUNT(*) FROM messages WHERE chatId = :chatId")
    suspend fun messageCount(chatId: String): Int

    @Query("SELECT MAX(createdAt) FROM messages WHERE chatId = :chatId")
    suspend fun latestMessageAt(chatId: String): Long?

    @Query("DELETE FROM messages WHERE chatId = :chatId")
    suspend fun deleteMessages(chatId: String)

    @Query("DELETE FROM messages WHERE id = :messageId")
    suspend fun deleteMessage(messageId: String)

    @Query("SELECT * FROM memories ORDER BY updatedAt DESC")
    fun observeMemories(): Flow<List<MemoryItem>>

    @Query("SELECT * FROM memories ORDER BY updatedAt DESC")
    suspend fun listMemories(): List<MemoryItem>

    @Query("SELECT * FROM memories WHERE personaId = :personaId ORDER BY updatedAt DESC")
    suspend fun memoriesFor(personaId: String): List<MemoryItem>

    @Upsert
    suspend fun upsertMemory(memory: MemoryItem)

    @Query("DELETE FROM memories WHERE id = :id")
    suspend fun deleteMemory(id: String)

    @Query("SELECT * FROM summaries WHERE chatId = :chatId")
    suspend fun getSummary(chatId: String): Summary?

    @Upsert
    suspend fun upsertSummary(summary: Summary)

    @Query("SELECT * FROM usage_records ORDER BY createdAt DESC")
    fun observeUsageRecords(): Flow<List<UsageRecord>>

    @Query("SELECT * FROM usage_records ORDER BY createdAt DESC")
    suspend fun usageRecords(): List<UsageRecord>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertUsageRecord(record: UsageRecord)

    @Upsert
    suspend fun upsertImportJob(job: ImportJob)

    @Query("SELECT * FROM import_jobs ORDER BY importedAt DESC")
    fun observeImportJobs(): Flow<List<ImportJob>>

    @Query("SELECT * FROM import_jobs ORDER BY importedAt DESC LIMIT :limit")
    suspend fun recentImportJobs(limit: Int = 50): List<ImportJob>

    @Upsert
    suspend fun upsertImportStats(stats: ImportStats)

    @Query("SELECT * FROM import_stats WHERE chatId = :chatId")
    suspend fun importStatsFor(chatId: String): ImportStats?

    @Query("DELETE FROM memories WHERE chatId = :chatId")
    suspend fun deleteMemoriesForChat(chatId: String)

    @Query("DELETE FROM memories WHERE personaId = :personaId")
    suspend fun deleteMemoriesForPersona(personaId: String)

    @Query("DELETE FROM summaries WHERE chatId = :chatId")
    suspend fun deleteSummary(chatId: String)

    @Query("DELETE FROM usage_records WHERE chatId = :chatId")
    suspend fun deleteUsageForChat(chatId: String)

    @Query("DELETE FROM import_jobs WHERE chatId = :chatId")
    suspend fun deleteImportJobsForChat(chatId: String)

    @Query("DELETE FROM import_stats WHERE chatId = :chatId")
    suspend fun deleteImportStats(chatId: String)

    @Query("DELETE FROM chat_members WHERE personaId = :personaId")
    suspend fun deleteMembershipsForPersona(personaId: String)

    @Query("UPDATE personas SET sourceChatId = NULL, updatedAt = :now WHERE sourceChatId = :chatId")
    suspend fun detachPersonaSource(
        chatId: String,
        now: Long,
    )

    @Query("SELECT * FROM chats WHERE id IN (SELECT chatId FROM chat_members WHERE personaId = :personaId)")
    suspend fun chatsForPersona(personaId: String): List<Chat>

    @Query("SELECT COUNT(*) FROM messages WHERE mediaUri = :uri")
    suspend fun countMessagesUsingMedia(uri: String): Int

    @Query("SELECT COUNT(*) FROM personas WHERE avatarUri = :uri")
    suspend fun countPersonasUsingAvatar(uri: String): Int

    @Query("SELECT DISTINCT mediaUri FROM messages WHERE personaId = :personaId AND mediaUri IS NOT NULL")
    suspend fun mediaUrisForPersona(personaId: String): List<String>

    @Transaction
    suspend fun deleteMessageCascade(
        chatId: String,
        messageId: String,
    ) {
        deleteMessage(messageId)
        deleteSummary(chatId)
        deleteMemoriesForChat(chatId)
    }

    @Transaction
    suspend fun deleteChatCascade(
        chatId: String,
        now: Long,
    ) {
        deleteMessages(chatId)
        deleteMembers(chatId)
        deleteSummary(chatId)
        deleteMemoriesForChat(chatId)
        deleteUsageForChat(chatId)
        deleteImportJobsForChat(chatId)
        deleteImportStats(chatId)
        detachPersonaSource(chatId, now)
        deleteChat(chatId)
    }

    /**
     * Deletes the persona, its memberships/memories and every chat the cascade removes: all
     * direct chats it is in, plus group chats where it was the only remaining member. Returns the
     * ids of those deleted chats so callers can clear derived plaintext state (chat drafts) in
     * lockstep with the rows that just disappeared.
     */
    @Transaction
    suspend fun deletePersonaCascade(
        personaId: String,
        now: Long,
    ): List<String> {
        val deletedChatIds = mutableListOf<String>()
        for (chat in chatsForPersona(personaId)) {
            val remaining = members(chat.id).filterNot { it.personaId == personaId }
            if (chat.kind == ChatKind.DIRECT || remaining.isEmpty()) {
                deleteChatCascade(chat.id, now)
                deletedChatIds += chat.id
            }
        }
        deleteMembershipsForPersona(personaId)
        deleteMemoriesForPersona(personaId)
        deletePersona(personaId)
        return deletedChatIds
    }

    @Transaction
    suspend fun clearAllData() {
        deleteAllMessages()
        deleteAllMembers()
        deleteAllChats()
        deleteAllPersonas()
        deleteAllMemories()
        deleteAllSummaries()
        deleteAllUsage()
        deleteAllJobs()
        deleteAllStats()
    }

    @Query("DELETE FROM messages")
    suspend fun deleteAllMessages()

    @Query("DELETE FROM chat_members")
    suspend fun deleteAllMembers()

    @Query("DELETE FROM chats")
    suspend fun deleteAllChats()

    @Query("DELETE FROM personas")
    suspend fun deleteAllPersonas()

    @Query("DELETE FROM memories")
    suspend fun deleteAllMemories()

    @Query("DELETE FROM summaries")
    suspend fun deleteAllSummaries()

    @Query("DELETE FROM usage_records")
    suspend fun deleteAllUsage()

    @Query("DELETE FROM import_jobs")
    suspend fun deleteAllJobs()

    @Query("DELETE FROM import_stats")
    suspend fun deleteAllStats()
}

@Database(
    entities = [
        Persona::class,
        Chat::class,
        ChatMember::class,
        Message::class,
        MemoryItem::class,
        Summary::class,
        UsageRecord::class,
        ImportJob::class,
        ImportStats::class,
    ],
    version = 1,
    exportSchema = true,
)
@TypeConverters(RujiuConverters::class)
abstract class RujiuDatabase : RoomDatabase() {
    abstract fun rujiuDao(): RujiuDao

    companion object {
        const val DATABASE_NAME = "rujiu.db"

        /** Opens the SQLCipher-encrypted Room database. Never call on the main thread for I/O. */
        fun open(
            context: Context,
            passphrase: ByteArray,
        ): RujiuDatabase {
            // The sqlcipher-android AAR ships libsqlcipher.so; it must be loaded before opening a connection.
            System.loadLibrary("sqlcipher")
            return Room
                .databaseBuilder(context.applicationContext, RujiuDatabase::class.java, DATABASE_NAME)
                .openHelperFactory(EncryptedDatabaseFactory.factory(passphrase))
                .build()
        }
    }
}
