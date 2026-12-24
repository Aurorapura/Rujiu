package app.rujiu.android.persona

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import app.rujiu.android.core.db.RujiuDao
import app.rujiu.android.core.model.Persona
import app.rujiu.android.core.time.Clock
import app.rujiu.android.core.time.SystemClock
import kotlinx.coroutines.flow.Flow

/**
 * Persistence boundary for readable dossiers and their editable raw system prompt.
 * Keeps the user's hand-written prompt across dossier edits via a SharedPreferences flag
 * (no database schema change; schema stays v1).
 */
class PersonaRepository(
    private val dao: RujiuDao,
    private val clock: Clock = SystemClock,
    private val promptStore: PromptCustomizationStore? = null,
    context: Context? = null,
) {
    private val inMemoryFallback = InMemoryPromptCustomizationStore()
    private val lock = Any()

    @Volatile
    private var appContext: Context? = context?.applicationContext

    @Volatile
    private var prefsCache: SharedPreferences? = null

    fun attachContext(context: Context) {
        if (promptStore != null) return
        appContext = context.applicationContext
    }

    private fun store(): PromptCustomizationStore {
        promptStore?.let { return it }
        val prefs =
            prefsCache
                ?: appContext?.let { ctx ->
                    synchronized(lock) {
                        prefsCache
                            ?: ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).also { prefsCache = it }
                    }
                }
        if (prefs != null) return SharedPrefsPromptStore(prefs)
        return inMemoryFallback
    }

    fun isPromptCustomized(personaId: String): Boolean = store().isCustomized(personaId)

    fun markPromptCustomized(
        personaId: String,
        customized: Boolean = true,
    ) {
        store().setCustomized(personaId, customized)
    }

    fun clearPromptCustomization(personaId: String) {
        store().clear(personaId)
    }

    /** Drops every "prompt was hand-written" flag; called by "clear all data". */
    fun clearAllPromptCustomizations() {
        store().clearAll()
    }

    fun observePersonas(): Flow<List<Persona>> = dao.observePersonas()

    suspend fun getPersona(id: String): Persona? = dao.getPersona(id)

    suspend fun listPersonas(): List<Persona> = dao.listPersonas()

    /** Count of stored messages in this person's source chat (kept for API compatibility). */
    suspend fun messageCount(persona: Persona): Int = persona.sourceChatId?.let { dao.messageCount(it) } ?: 0

    suspend fun latestMessageAt(persona: Persona): Long? = persona.sourceChatId?.let { dao.latestMessageAt(it) }

    /** A few real lines this person sent in their source chat, for read-only quote display. */
    suspend fun sourceQuoteSamples(
        personaId: String,
        limit: Int = 8,
    ): List<String> {
        val sourceChatId = dao.getPersona(personaId)?.sourceChatId ?: return emptyList()
        val messages = runCatching { dao.messages(sourceChatId) }.getOrDefault(emptyList())
        return selectQuoteSamples(messages, limit)
    }

    fun profileOf(persona: Persona): PersonaProfile {
        PersonaProfileCodec.decode(persona.profileJson)?.let { return it }
        val unknowns =
            if (persona.profileJson.isNotBlank() && persona.profileJson != "{}") {
                listOf("现有档案格式暂时没能读懂，可以修改后保存或重新整理。")
            } else {
                emptyList()
            }
        return PersonaProfile(name = persona.name, unknowns = unknowns)
    }

    /** Called only after the user has confirmed replacing an existing dossier. */
    suspend fun saveGenerated(
        personaId: String,
        generated: PersonaProfile,
    ): Persona? {
        val current = dao.getPersona(personaId) ?: return null
        val name = generated.name.ifBlank { current.name }
        val profile = generated.copy(name = name)
        val updated =
            current.copy(
                name = name,
                aliases = profile.aliases,
                relation = profile.relationship.ifBlank { current.relation },
                profileJson = PersonaProfileCodec.encode(profile),
                systemPrompt = SystemPromptBuilder.build(profile, name),
                updatedAt = clock.nowMs(),
            )
        dao.upsertPersona(updated)
        store().clear(personaId)
        return updated
    }

    /**
     * Saves profile edits. When the prompt was customized by hand, the hand-written prompt is
     * kept verbatim; otherwise the deterministic default prompt follows the updated dossier.
     */
    suspend fun saveEdits(
        personaId: String,
        name: String,
        relation: String,
        profile: PersonaProfile,
    ): Persona? {
        val current = dao.getPersona(personaId) ?: return null
        val finalName = name.trim().ifBlank { current.name }
        val finalProfile = profile.copy(name = finalName)
        val customized = store().isCustomized(personaId)
        val prompt =
            if (customized) {
                current.systemPrompt
            } else {
                SystemPromptBuilder.build(finalProfile, finalName)
            }
        val updated =
            current.copy(
                name = finalName,
                aliases = finalProfile.aliases,
                relation = relation.trim(),
                profileJson = PersonaProfileCodec.encode(finalProfile),
                systemPrompt = prompt,
                updatedAt = clock.nowMs(),
            )
        dao.upsertPersona(updated)
        return updated
    }

    /** Persists the user's hand-edited prompt verbatim and marks it as hand-written. */
    suspend fun savePrompt(
        personaId: String,
        prompt: String,
    ): Persona? {
        val current = dao.getPersona(personaId) ?: return null
        val updated = current.copy(systemPrompt = prompt, updatedAt = clock.nowMs())
        dao.upsertPersona(updated)
        if (prompt.isNotBlank()) {
            store().setCustomized(personaId, true)
        } else {
            store().clear(personaId)
        }
        return updated
    }

    /** Rebuilds the prompt from the current dossier (or an explicit [baseProfile] if given) and clears the customized flag. */
    suspend fun restoreBuiltPrompt(
        personaId: String,
        baseProfile: PersonaProfile? = null,
        baseName: String? = null,
    ): Persona? {
        val current = dao.getPersona(personaId) ?: return null
        val profile =
            (baseProfile ?: profileOf(current)).let {
                it.copy(name = baseName?.trim()?.ifBlank { current.name } ?: current.name)
            }
        val name = baseName?.trim()?.ifBlank { current.name } ?: current.name
        val updated =
            current.copy(
                profileJson = PersonaProfileCodec.encode(profile),
                systemPrompt = SystemPromptBuilder.build(profile, name),
                updatedAt = clock.nowMs(),
            )
        dao.upsertPersona(updated)
        store().clear(personaId)
        return updated
    }

    suspend fun delete(personaId: String) {
        dao.deletePersona(personaId)
        store().clear(personaId)
    }

    private class SharedPrefsPromptStore(
        private val prefs: SharedPreferences,
    ) : PromptCustomizationStore {
        override fun isCustomized(personaId: String): Boolean = prefs.getBoolean(KEY_PREFIX + personaId, false)

        override fun setCustomized(
            personaId: String,
            customized: Boolean,
        ) {
            prefs.edit { putBoolean(KEY_PREFIX + personaId, customized) }
        }

        override fun clear(personaId: String) {
            prefs.edit { remove(KEY_PREFIX + personaId) }
        }

        override fun clearAll() {
            prefs.edit { clear() }
        }

        companion object {
            private const val KEY_PREFIX = "prompt_customized_"
        }
    }

    private companion object {
        const val PREFS_NAME = "persona_prompt_flags"
    }
}
