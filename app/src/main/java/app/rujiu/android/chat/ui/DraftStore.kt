package app.rujiu.android.chat.ui

import android.content.Context
import androidx.core.content.edit
import java.util.concurrent.ConcurrentHashMap

/**
 * Per-chat draft storage. Kept behind a pure-JVM interface so ViewModels stay unit-testable
 * without an Android Context on the classpath in local JVM tests.
 */
interface DraftStore {
    fun read(chatId: String): String

    fun write(
        chatId: String,
        draft: String,
    )

    fun clear(chatId: String)

    /** Removes every draft; used by "clear all data" so no plaintext draft outlives a wipe. */
    fun clearAll()
}

class InMemoryDraftStore : DraftStore {
    private val drafts = ConcurrentHashMap<String, String>()

    override fun read(chatId: String): String = drafts[chatId].orEmpty()

    override fun write(
        chatId: String,
        draft: String,
    ) {
        if (draft.isEmpty()) drafts.remove(chatId) else drafts[chatId] = draft
    }

    override fun clear(chatId: String) {
        drafts.remove(chatId)
    }

    override fun clearAll() {
        drafts.clear()
    }
}

/** Persists drafts in app-private SharedPreferences; survives leaving and re-entering a chat. */
class SharedPreferencesDraftStore(
    context: Context,
) : DraftStore {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun read(chatId: String): String = prefs.getString(chatId, "").orEmpty()

    override fun write(
        chatId: String,
        draft: String,
    ) {
        prefs.edit {
            if (draft.isEmpty()) remove(chatId) else putString(chatId, draft)
        }
    }

    override fun clear(chatId: String) {
        prefs.edit { remove(chatId) }
    }

    override fun clearAll() {
        prefs.edit { clear() }
    }

    private companion object {
        const val PREFS_NAME = "rujiu_chat_drafts"
    }
}
