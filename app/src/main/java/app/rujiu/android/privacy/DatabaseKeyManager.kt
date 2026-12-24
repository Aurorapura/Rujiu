package app.rujiu.android.privacy

import java.security.SecureRandom
import java.util.Base64

/**
 * Generates the random SQLCipher passphrase and stores it only wrapped by [SecretStore].
 * Removing the key never deletes the database by itself; the caller decides when to wipe data.
 */
class DatabaseKeyManager(
    private val secrets: SecretStore,
    private val randomBytes: () -> ByteArray = { ByteArray(PASSPHRASE_BYTES).also(SecureRandom()::nextBytes) },
) {
    fun hasKey(): Boolean = secrets.has(SECRET_NAME)

    fun getOrCreatePassphrase(): ByteArray {
        val stored = secrets.read(SECRET_NAME)
        if (stored != null) {
            return try {
                Base64.getDecoder().decode(stored)
            } catch (e: IllegalArgumentException) {
                throw SecretStoreException("数据库凭证格式无效，请重新设置。", e)
            }
        }
        val fresh = randomBytes()
        require(fresh.size == PASSPHRASE_BYTES) { "passphrase must be 32 bytes" }
        secrets.put(SECRET_NAME, Base64.getEncoder().encodeToString(fresh))
        return fresh.copyOf()
    }

    fun clearKey() {
        secrets.remove(SECRET_NAME)
    }

    companion object {
        const val PASSPHRASE_BYTES = 32
        private const val SECRET_NAME = "database_passphrase_v1"
    }
}
