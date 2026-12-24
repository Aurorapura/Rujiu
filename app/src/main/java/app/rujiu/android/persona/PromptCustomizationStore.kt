package app.rujiu.android.persona

import java.util.concurrent.ConcurrentHashMap

/**
 * Tracks whether a persona's speaking prompt was hand-written by the user.
 * Kept outside Room so the database schema stays at v1.
 */
interface PromptCustomizationStore {
    fun isCustomized(personaId: String): Boolean

    fun setCustomized(
        personaId: String,
        customized: Boolean,
    )

    fun clear(personaId: String)

    /** Removes every customization flag; used by "clear all data". */
    fun clearAll()
}

/** Simple in-memory store for unit tests and non-Android callers. */
class InMemoryPromptCustomizationStore : PromptCustomizationStore {
    private val flags = ConcurrentHashMap<String, Boolean>()

    override fun isCustomized(personaId: String): Boolean = flags[personaId] ?: false

    override fun setCustomized(
        personaId: String,
        customized: Boolean,
    ) {
        flags[personaId] = customized
    }

    override fun clear(personaId: String) {
        flags.remove(personaId)
    }

    override fun clearAll() {
        flags.clear()
    }
}
