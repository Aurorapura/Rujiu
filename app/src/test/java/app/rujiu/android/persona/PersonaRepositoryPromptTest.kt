package app.rujiu.android.persona

import app.rujiu.android.core.db.RujiuDao
import app.rujiu.android.core.model.Persona
import app.rujiu.android.core.time.Clock
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Proxy

class PersonaRepositoryPromptTest {
    private class FakePersonaStore(
        initial: Persona,
    ) {
        @Volatile var row: Persona? = initial
        var now: Long = 1_000L

        val dao: RujiuDao =
            Proxy.newProxyInstance(
                RujiuDao::class.java.classLoader,
                arrayOf(RujiuDao::class.java),
            ) { _, method, args ->
                when (method.name) {
                    "getPersona" -> {
                        row?.takeIf { it.id == args?.get(0) }
                    }

                    "upsertPersona" -> {
                        @Suppress("UNCHECKED_CAST")
                        row = args?.get(0) as Persona
                        Unit
                    }

                    "deletePersona" -> {
                        if (row?.id == args?.get(0)) row = null
                        Unit
                    }

                    "hashCode" -> {
                        System.identityHashCode(this@FakePersonaStore)
                    }

                    "equals" -> {
                        row != null && row === args?.getOrNull(0)
                    }

                    "toString" -> {
                        "FakePersonaStore($row)"
                    }

                    else -> {
                        error("Unexpected DAO call in test: ${method.name}")
                    }
                }
            } as RujiuDao
    }

    private fun repositoryFor(initial: Persona): Pair<PersonaRepository, FakePersonaStore> {
        val store = FakePersonaStore(initial)
        val repo =
            PersonaRepository(
                dao = store.dao,
                clock = Clock { store.now },
                promptStore = InMemoryPromptCustomizationStore(),
            )
        return repo to store
    }

    @Test
    fun saveEditsRebuildsDefaultPromptWhenPromptWasNeverCustomized() =
        runBlocking {
            val profile = PersonaProfile(name = "阿梨", personality = "安静")
            val initial =
                Persona(
                    id = "p1",
                    name = "阿梨",
                    profileJson = PersonaProfileCodec.encode(profile),
                    systemPrompt = SystemPromptBuilder.build(profile, "阿梨"),
                )
            val (repo, store) = repositoryFor(initial)

            val newProfile = profile.copy(personality = "外向、爱讲冷笑话", aliases = listOf("梨子"))
            val updated = repo.saveEdits("p1", "阿梨", "大学同学", newProfile)!!

            assertFalse(repo.isPromptCustomized("p1"))
            assertEquals(SystemPromptBuilder.build(repo.profileOf(updated), updated.name), updated.systemPrompt)
            assertTrue(updated.systemPrompt.contains("外向、爱讲冷笑话"))
            assertEquals(listOf("梨子"), updated.aliases)
            assertEquals("大学同学", updated.relation)
            assertEquals(updated, store.row)
        }

    @Test
    fun saveEditsPreservesHandWrittenPromptUntilExplicitRebuild() =
        runBlocking {
            val profile = PersonaProfile(name = "阿梨", personality = "安静")
            val initial =
                Persona(
                    id = "p1",
                    name = "阿梨",
                    profileJson = PersonaProfileCodec.encode(profile),
                    systemPrompt = SystemPromptBuilder.build(profile, "阿梨"),
                )
            val (repo, _) = repositoryFor(initial)

            val handWritten = "这是我手写的规则：多用语气词，别讲道理。"
            repo.savePrompt("p1", handWritten)!!
            assertTrue(repo.isPromptCustomized("p1"))

            // Saving dossier afterwards must NOT clobber the hand-written prompt.
            val editedProfile = profile.copy(personality = "变得非常健谈")
            val afterDossierSave = repo.saveEdits("p1", "阿梨", "闺蜜", editedProfile)!!
            assertEquals(handWritten, afterDossierSave.systemPrompt)
            assertTrue(repo.isPromptCustomized("p1"))
            assertTrue(afterDossierSave.profileJson.contains("变得非常健谈"))

            // Explicit rebuild restores deterministic prompt and clears the customized flag.
            val rebuilt = repo.restoreBuiltPrompt("p1")!!
            assertFalse(repo.isPromptCustomized("p1"))
            assertEquals(SystemPromptBuilder.build(repo.profileOf(rebuilt), rebuilt.name), rebuilt.systemPrompt)
            assertTrue(rebuilt.systemPrompt.contains("变得非常健谈"))

            // After rebuild, dossier edits drive the prompt again.
            val editedAgain = repo.saveEdits("p1", "阿梨", "闺蜜", editedProfile.copy(speakingStyle = "句尾带喵"))!!
            assertTrue(editedAgain.systemPrompt.contains("句尾带喵"))
        }

    @Test
    fun restoreBuiltPromptWithDraftProfileBuildsPromptAndClearsFlag() =
        runBlocking {
            val profile = PersonaProfile(name = "阿梨", personality = "安静")
            val initial =
                Persona(
                    id = "p1",
                    name = "阿梨",
                    profileJson = PersonaProfileCodec.encode(profile),
                    systemPrompt = SystemPromptBuilder.build(profile, "阿梨"),
                )
            val (repo, store) = repositoryFor(initial)
            val draftProfile = profile.copy(speakingStyle = "只写五个字")

            val rebuilt = repo.restoreBuiltPrompt("p1", baseProfile = draftProfile, baseName = "阿梨")!!
            assertTrue(rebuilt.systemPrompt.contains("只写五个字"))
            assertFalse(repo.isPromptCustomized("p1"))
            assertEquals(rebuilt, store.row)
        }

    @Test
    fun missingPersonaReturnsNullAndDeleteClearsCustomizationFlag() =
        runBlocking {
            val initial = Persona(id = "p1", name = "阿梨", systemPrompt = "custom")
            val (repo, store) = repositoryFor(initial)
            assertNull(repo.getPersona("does-not-exist"))
            assertNull(repo.savePrompt("does-not-exist", "x"))
            assertNull(repo.saveEdits("does-not-exist", "x", "", PersonaProfile()))

            repo.markPromptCustomized("p1", true)
            repo.delete("p1")
            assertNull(store.row)
            assertFalse(repo.isPromptCustomized("p1"))
        }
}
