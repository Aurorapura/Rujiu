package app.rujiu.android.privacy

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class SecretStoreTest {
    private class MemorySecretStore : SecretStore {
        val values = mutableMapOf<String, String>()

        override fun put(
            name: String,
            value: String,
        ) {
            values[name] = value
        }

        override fun read(name: String): String? = values[name]

        override fun has(name: String): Boolean = values.containsKey(name)

        override fun remove(name: String) {
            values.remove(name)
        }

        override fun masked(name: String): String? = read(name)?.let(KeystoreSecretStore::maskForDisplay)
    }

    @Test
    fun maskShowsOnlyFourSuffixCharacters() {
        assertEquals("••••cdef", KeystoreSecretStore.maskForDisplay("sk-1234567890abcdef"))
        assertEquals("••••", KeystoreSecretStore.maskForDisplay("short"))
        assertFalse(KeystoreSecretStore.maskForDisplay("sk-1234567890abcdef").contains("1234567890"))
    }

    @Test
    fun databaseKeyIsGeneratedOnceAndReused() {
        val secrets = MemorySecretStore()
        val manager = DatabaseKeyManager(secrets) { ByteArray(32) { 7 } }
        assertFalse(manager.hasKey())
        val first = manager.getOrCreatePassphrase()
        val second = manager.getOrCreatePassphrase()
        assertEquals(32, first.size)
        assertArrayEquals(first, second)
        assertTrue(manager.hasKey())
        assertNotNull(secrets.values["database_passphrase_v1"])
    }

    @Test
    fun clearingDatabaseKeyDoesNotTouchOtherSecrets() {
        val secrets = MemorySecretStore()
        secrets.put("api_key", "value")
        val manager = DatabaseKeyManager(secrets) { ByteArray(32) { 3 } }
        manager.getOrCreatePassphrase()
        manager.clearKey()
        assertFalse(manager.hasKey())
        assertEquals("value", secrets.read("api_key"))
    }

    @Test
    fun corruptedDatabaseKeyFailsWithReadableError() {
        val secrets = MemorySecretStore()
        secrets.put("database_passphrase_v1", "not-base64!!")
        val manager = DatabaseKeyManager(secrets)
        assertThrows(SecretStoreException::class.java) { manager.getOrCreatePassphrase() }
        assertNull(secrets.read("missing"))
    }
}
