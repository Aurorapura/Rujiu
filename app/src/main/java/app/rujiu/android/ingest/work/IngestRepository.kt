package app.rujiu.android.ingest.work

import androidx.room.withTransaction
import app.rujiu.android.core.db.RujiuDatabase
import app.rujiu.android.core.model.ChatMember
import app.rujiu.android.core.model.ImportJob
import app.rujiu.android.core.model.ImportStats
import app.rujiu.android.core.model.Message
import app.rujiu.android.core.model.Persona

/** Atomic persistence boundary for import. Nothing is written until the whole plan is ready. */
class IngestRepository(
    private val database: RujiuDatabase,
) {
    private val dao = database.rujiuDao()

    suspend fun commit(plan: ImportPlan) {
        database.withTransaction {
            val existing = dao.getChat(plan.chat.id)
            if (existing == null) {
                dao.upsertChat(plan.chat)
            } else {
                dao.touchChat(plan.chat.id, plan.chat.lastActivityAt)
            }
            // INSERT + IGNORE keeps generated persona profiles and previous edited chats intact.
            dao.insertPersonasIgnore(plan.personas)
            if (plan.members.isNotEmpty()) dao.insertMembersIgnore(plan.members)
            dao.insertMessagesIgnore(plan.messages)
            dao.upsertImportStats(plan.stats)
            dao.upsertImportJob(plan.job)
        }
    }

    suspend fun recentJobs(limit: Int = 50): List<ImportJob> = dao.recentImportJobs(limit)

    suspend fun chats(): List<app.rujiu.android.core.model.Chat> = dao.listChats()

    suspend fun messages(chatId: String): List<Message> = dao.messages(chatId)

    suspend fun personas(chatId: String): List<Persona> = dao.listPersonas().filter { it.sourceChatId == chatId }

    suspend fun members(chatId: String): List<ChatMember> = dao.members(chatId)

    suspend fun stats(chatId: String): ImportStats? = dao.importStatsFor(chatId)
}
