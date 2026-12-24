package app.rujiu.android.group.data

import app.rujiu.android.core.db.RujiuDao
import app.rujiu.android.core.model.Chat
import app.rujiu.android.core.model.ChatKind
import app.rujiu.android.core.model.ChatMember
import app.rujiu.android.core.model.Message
import app.rujiu.android.core.time.Clock
import app.rujiu.android.core.time.SystemClock
import app.rujiu.android.core.util.Ids
import kotlinx.coroutines.flow.Flow

/** Group setup and membership. Group messages reuse the ordinary chat message table. */
class GroupRepository(
    private val dao: RujiuDao,
    private val clock: Clock = SystemClock,
    private val idFactory: () -> String = { Ids.newId("grp") },
) {
    fun observeChat(chatId: String): Flow<Chat?> = dao.observeChat(chatId)

    fun observeMembers(chatId: String): Flow<List<ChatMember>> = dao.observeMembers(chatId)

    fun observeMessages(chatId: String): Flow<List<Message>> = dao.observeMessages(chatId)

    suspend fun getChat(chatId: String): Chat? = dao.getChat(chatId)

    suspend fun members(chatId: String): List<ChatMember> = dao.members(chatId)

    /**
     * Creates a self-built group from at least two existing personas. The user is always a
     * participant and does not need a persona row.
     */
    suspend fun createGroup(
        title: String,
        scene: String?,
        memberIds: List<String>,
    ): Chat {
        val ids = memberIds.distinct()
        require(ids.size >= 2) { "建群至少需要选择两位人物。" }
        val personas = dao.listPersonas().associateBy { it.id }
        val chosen = ids.mapNotNull { personas[it] }
        require(chosen.size == ids.size) { "有成员已经被删除，请重新选择。" }
        val now = clock.nowMs()
        val chat =
            Chat(
                id = idFactory(),
                kind = ChatKind.GROUP,
                title = title.trim().ifBlank { "我们的小群" },
                sceneText = scene?.trim()?.takeIf { it.isNotBlank() },
                createdAt = now,
                lastActivityAt = now,
            )
        dao.upsertChat(chat)
        dao.upsertMembers(
            chosen.map {
                ChatMember(chatId = chat.id, personaId = it.id, displayName = it.name, joinedAt = now, isAlive = true)
            },
        )
        return chat
    }

    /** Updates title/scene and the members allowed to speak; existing messages are untouched. */
    suspend fun updateGroup(
        chatId: String,
        title: String,
        scene: String?,
        aliveIds: Set<String>,
    ): Chat {
        val chat = dao.getChat(chatId) ?: error("找不到这个群聊。")
        require(chat.kind == ChatKind.GROUP) { "这不是群聊。" }
        require(aliveIds.isNotEmpty()) { "至少保留一位可以发言的成员。" }
        val personas = dao.listPersonas().associateBy { it.id }
        val existing = dao.members(chatId)
        val now = clock.nowMs()
        val nextMembers =
            existing
                .map { member ->
                    member.copy(isAlive = member.personaId in aliveIds)
                }.toMutableList()
        val known = existing.map { it.personaId }.toSet()
        aliveIds.filter { it !in known }.forEach { id ->
            val persona = personas[id] ?: return@forEach
            nextMembers += ChatMember(chatId, id, persona.name, joinedAt = now, isAlive = true)
        }
        dao.upsertChat(chat.copy(title = title.trim().ifBlank { chat.title }, sceneText = scene?.trim()?.takeIf { it.isNotBlank() }))
        dao.upsertMembers(nextMembers)
        return chat.copy(title = title.trim().ifBlank { chat.title }, sceneText = scene?.trim()?.takeIf { it.isNotBlank() })
    }
}
