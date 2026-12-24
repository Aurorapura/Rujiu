package app.rujiu.android.chat.data

import app.rujiu.android.core.db.RujiuDao
import app.rujiu.android.core.model.Chat
import app.rujiu.android.core.model.ChatKind
import app.rujiu.android.core.model.ChatMember
import app.rujiu.android.core.model.Message
import app.rujiu.android.core.model.MessageSource
import app.rujiu.android.core.model.MessageState
import app.rujiu.android.core.model.SenderType
import app.rujiu.android.core.time.Clock
import app.rujiu.android.core.time.SystemClock
import app.rujiu.android.core.util.Ids
import kotlinx.coroutines.flow.Flow

/** Persistence for direct chats and their messages. */
class ChatRepository(
    private val dao: RujiuDao,
    private val clock: Clock = SystemClock,
    private val idFactory: () -> String = { Ids.newMessageId() },
) {
    fun observeChats(): Flow<List<Chat>> = dao.observeChats()

    fun observeMessages(chatId: String): Flow<List<Message>> = dao.observeMessages(chatId)

    suspend fun getChat(chatId: String): Chat? = dao.getChat(chatId)

    suspend fun messages(chatId: String): List<Message> = dao.messages(chatId)

    suspend fun members(chatId: String): List<ChatMember> = dao.members(chatId)

    suspend fun getPersona(chatId: String): app.rujiu.android.core.model.Persona? = dao.getPersona(chatId)

    /**
     * Finds an existing direct chat for a persona, including the original imported 1:1 chat.
     * Only creates rows after the persona exists.
     */
    suspend fun ensureDirectChat(personaId: String): Chat? {
        val persona = dao.getPersona(personaId) ?: return null
        val imported = persona.sourceChatId?.let { dao.getChat(it) }
        if (imported?.kind == ChatKind.DIRECT && imported.title.isNotBlank()) return imported
        val existing =
            dao.listChats().firstOrNull { chat ->
                chat.kind == ChatKind.DIRECT && dao.members(chat.id).any { it.personaId == personaId }
            }
        if (existing != null) return existing
        val now = clock.nowMs()
        val chat =
            Chat(
                id = Ids.importedChatId("rujiu-direct", personaId),
                kind = ChatKind.DIRECT,
                title = persona.name,
                createdAt = now,
                lastActivityAt = now,
            )
        dao.upsertChat(chat)
        dao.insertMembersIgnore(listOf(ChatMember(chat.id, personaId, persona.name, joinedAt = now, isAlive = true)))
        return chat
    }

    suspend fun saveUserMessage(
        chatId: String,
        text: String,
        replyToId: String? = null,
    ): Message {
        val now = clock.nowMs()
        val message =
            Message(
                id = idFactory(),
                chatId = chatId,
                senderType = SenderType.SELF,
                kind = app.rujiu.android.core.model.MessageKind.TEXT,
                text = text,
                source = MessageSource.GENERATED,
                state = MessageState.SENT,
                createdAt = now,
                replyToId = replyToId,
                senderName = "我",
            )
        dao.upsertMessage(message)
        dao.touchChat(chatId, now)
        return message
    }

    suspend fun savePersonaMessage(
        chatId: String,
        personaId: String?,
        text: String,
        senderName: String,
        proactive: Boolean = false,
    ): Message {
        val now = clock.nowMs()
        val message =
            Message(
                id = idFactory(),
                chatId = chatId,
                senderType = if (personaId != null) SenderType.PERSONA else SenderType.SYSTEM,
                personaId = personaId,
                text = text,
                source = MessageSource.GENERATED,
                state = MessageState.SENT,
                createdAt = now,
                senderName = senderName,
                proactive = proactive,
            )
        dao.upsertMessage(message)
        dao.touchChat(chatId, now)
        return message
    }

    suspend fun updateMessage(message: Message) = dao.upsertMessage(message)

    suspend fun updateChat(chat: Chat) = dao.upsertChat(chat)

    suspend fun deleteMessage(
        chatId: String,
        messageId: String,
    ) {
        val list = dao.messages(chatId)
        if (list.any { it.id == messageId }) dao.deleteMessage(messageId)
    }
}
