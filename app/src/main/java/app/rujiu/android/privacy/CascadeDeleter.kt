package app.rujiu.android.privacy

import app.rujiu.android.chat.ui.DraftStore
import app.rujiu.android.chat.ui.InMemoryDraftStore
import app.rujiu.android.core.db.RujiuDao
import app.rujiu.android.core.time.Clock
import app.rujiu.android.core.time.SystemClock
import app.rujiu.android.gateway.UsageRepository
import java.io.File

/**
 * Single owner of destructive message/chat/persona cascades. It removes rows and their derived
 * summaries/memories in one Room transaction, then deletes private media only when nothing else
 * still references the same content-addressed file.
 */
class CascadeDeleter(
    private val dao: RujiuDao,
    private val storage: PrivateStorage,
    private val usageRepository: UsageRepository,
    private val clock: Clock = SystemClock,
    private val draftStore: DraftStore = InMemoryDraftStore(),
) {
    suspend fun deleteMessage(
        chatId: String,
        messageId: String,
    ) {
        val message = dao.messages(chatId).firstOrNull { it.id == messageId } ?: return
        dao.deleteMessageCascade(chatId, messageId)
        deleteMediaIfUnused(message.mediaUri)
    }

    suspend fun deleteChat(chatId: String) {
        val chat = dao.getChat(chatId) ?: return
        val mediaUris = dao.messages(chatId).mapNotNull { it.mediaUri }.distinct()
        dao.deleteChatCascade(chatId, clock.nowMs())
        // Only clear the plaintext draft once the chat rows are actually gone.
        draftStore.clear(chatId)
        usageRepository.clearChat(chatId)
        mediaUris.forEach { deleteMediaIfUnused(it) }
        // A direct chat may have been the source of a persona avatar; keep shared avatars.
        dao
            .listPersonas()
            .mapNotNull { it.avatarUri }
            .distinct()
            .forEach { deleteMediaIfUnused(it) }
    }

    suspend fun deletePersona(personaId: String) {
        dao.getPersona(personaId) ?: return
        val mediaUris = dao.mediaUrisForPersona(personaId)
        // The DAO cascade returns exactly the chats it removed (direct chats + groups left empty),
        // so drafts of surviving group chats are left alone.
        val deletedChatIds = dao.deletePersonaCascade(personaId, clock.nowMs())
        deletedChatIds.forEach { draftStore.clear(it) }
        mediaUris.forEach { deleteMediaIfUnused(it) }
        cleanupUnusedMedia()
    }

    private suspend fun deleteMediaIfUnused(uri: String?) {
        if (uri.isNullOrBlank()) return
        val file = File(uri)
        if (!isMediaFile(file)) return
        if (dao.countMessagesUsingMedia(uri) > 0) return
        if (dao.countPersonasUsingAvatar(uri) > 0) return
        runCatching { file.delete() }
    }

    private fun isMediaFile(file: File): Boolean =
        try {
            val root = storage.mediaDirectory
            val candidate = file.canonicalFile
            val base = root.canonicalFile
            candidate.path.startsWith(base.path + File.separator)
        } catch (e: Exception) {
            false
        }

    private suspend fun cleanupUnusedMedia() {
        val directory = storage.mediaDirectory
        val files = directory.listFiles() ?: return
        for (file in files) {
            if (!file.isFile) continue
            if (file.name.endsWith(".tmp")) {
                runCatching { file.delete() }
                continue
            }
            deleteMediaIfUnused(file.absolutePath)
        }
    }
}
