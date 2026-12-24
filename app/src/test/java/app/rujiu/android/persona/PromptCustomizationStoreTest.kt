package app.rujiu.android.persona

import app.rujiu.android.core.db.RujiuDao
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Proxy

class PromptCustomizationStoreTest {
    @Test
    fun `in-memory store clears a single flag or every flag`() {
        val store = InMemoryPromptCustomizationStore()
        store.setCustomized("p1", true)
        store.setCustomized("p2", true)

        store.clear("p1")
        assertFalse(store.isCustomized("p1"))
        assertTrue(store.isCustomized("p2"))

        store.setCustomized("p1", true)
        store.clearAll()
        assertFalse(store.isCustomized("p1"))
        assertFalse(store.isCustomized("p2"))
        assertFalse(store.isCustomized("never-set"))
    }

    @Test
    fun `repository clearAll drops every prompt flag without touching the database`() {
        // clearAllPromptCustomizations is a preferences-only wipe; any DAO call is a bug.
        val dao =
            Proxy.newProxyInstance(
                RujiuDao::class.java.classLoader,
                arrayOf(RujiuDao::class.java),
            ) { _, method, _ ->
                error("clearAllPromptCustomizations must not touch the database: ${method.name}")
            } as RujiuDao
        val flags = InMemoryPromptCustomizationStore()
        val repo = PersonaRepository(dao = dao, promptStore = flags)
        repo.markPromptCustomized("p1", true)
        repo.markPromptCustomized("p2", true)
        repo.markPromptCustomized("p3", false)

        repo.clearAllPromptCustomizations()

        assertFalse(repo.isPromptCustomized("p1"))
        assertFalse(repo.isPromptCustomized("p2"))
        assertFalse(repo.isPromptCustomized("p3"))
        // The store remains usable afterwards (the wipe is not a one-way latch).
        repo.markPromptCustomized("p1", true)
        assertTrue(repo.isPromptCustomized("p1"))
    }
}
