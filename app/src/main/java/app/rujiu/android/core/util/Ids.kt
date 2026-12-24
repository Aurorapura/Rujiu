package app.rujiu.android.core.util

import java.security.MessageDigest
import java.util.UUID

/** Deterministic IDs for imported records; random UUIDs for generated messages. */
object Ids {
    fun newId(prefix: String = ""): String =
        if (prefix.isEmpty()) {
            UUID.randomUUID().toString()
        } else {
            "$prefix-${UUID.randomUUID()}"
        }

    fun newMessageId(): String = "msg-${UUID.randomUUID()}"

    fun sha256Bytes(input: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(input).joinToString("") { "%02x".format(it) }

    fun sha256(input: String): String = sha256Bytes(input.toByteArray(Charsets.UTF_8))

    /**
     * A source id is kept when available. Otherwise identity is derived from the canonical
     * message fields, so re-importing the same export is idempotent.
     */
    fun importedMessageId(
        chatId: String,
        sourceId: String?,
        timeMs: Long,
        senderKey: String,
        kind: String,
        text: String,
        mediaToken: String = "",
    ): String {
        val source = sourceId?.trim().orEmpty()
        if (source.isNotEmpty()) {
            return "imp-" + sha256("$chatId|$source").take(32)
        }
        return "imp-" + sha256("$chatId|$timeMs|$senderKey|$kind|$text|$mediaToken").take(32)
    }

    fun importedChatId(
        sourceTool: String,
        stableSource: String,
    ): String = "chat-" + sha256("$sourceTool|$stableSource").take(24)

    fun importedPersonaId(
        chatId: String,
        sourceId: String,
    ): String = "persona-" + sha256("$chatId|$sourceId").take(24)
}
