package app.rujiu.android.privacy

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.core.content.edit
import java.security.GeneralSecurityException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** User-facing secret access failure; never includes the secret value. */
class SecretStoreException(
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause)

interface SecretStore {
    fun put(
        name: String,
        value: String,
    )

    fun read(name: String): String?

    fun has(name: String): Boolean

    fun remove(name: String)

    fun masked(name: String): String?
}

/**
 * Small secret store backed by Android Keystore AES-GCM and app-private SharedPreferences.
 * Values are stored only as ciphertext; the key never leaves the Keystore.
 */
class KeystoreSecretStore(
    context: Context,
) : SecretStore {
    private val prefs =
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun keyStore(): KeyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }

    private fun getOrCreateKey(): SecretKey {
        try {
            val store = keyStore()
            val existing = store.getKey(KEY_ALIAS, null) as? SecretKey
            if (existing != null) return existing
            val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
            generator.init(
                KeyGenParameterSpec
                    .Builder(
                        KEY_ALIAS,
                        KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
                    ).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setRandomizedEncryptionRequired(true)
                    .setUserAuthenticationRequired(false)
                    .build(),
            )
            return generator.generateKey()
        } catch (e: GeneralSecurityException) {
            throw SecretStoreException("这台设备当前无法创建安全凭证存储。", e)
        } catch (e: IllegalStateException) {
            throw SecretStoreException("这台设备当前无法使用安全凭证存储。", e)
        }
    }

    private fun encrypt(plain: String): String =
        try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
            val iv = Base64.encodeToString(cipher.iv, Base64.NO_WRAP)
            val ciphertext = Base64.encodeToString(cipher.doFinal(plain.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)
            "v1:$iv:$ciphertext"
        } catch (e: GeneralSecurityException) {
            throw SecretStoreException("无法保存凭证，请稍后重试。", e)
        }

    private fun decrypt(encoded: String): String {
        val pieces = encoded.split(':')
        if (pieces.size != 3 || pieces[0] != "v1") {
            throw SecretStoreException("已保存的凭证格式无效，请重新保存。")
        }
        return try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            val iv = Base64.decode(pieces[1], Base64.NO_WRAP)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
            String(cipher.doFinal(Base64.decode(pieces[2], Base64.NO_WRAP)), Charsets.UTF_8)
        } catch (e: GeneralSecurityException) {
            throw SecretStoreException("凭证无法读取，请重新保存 API Key。", e)
        } catch (e: IllegalArgumentException) {
            throw SecretStoreException("已保存的凭证格式无效，请重新保存。")
        }
    }

    override fun put(
        name: String,
        value: String,
    ) {
        prefs.edit { putString(name, encrypt(value)) }
    }

    override fun read(name: String): String? {
        val stored = prefs.getString(name, null) ?: return null
        return decrypt(stored)
    }

    override fun has(name: String): Boolean = prefs.contains(name)

    override fun remove(name: String) {
        prefs.edit { remove(name) }
    }

    override fun masked(name: String): String? = read(name)?.let(::maskForDisplay)

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "rujiu_master_key_v1"
        private const val PREFS_NAME = "rujiu_secret_store"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"

        /** Shows only a short suffix. Very short secrets are fully hidden. */
        fun maskForDisplay(value: String): String {
            if (value.length < 8) return "••••"
            return "••••" + value.takeLast(4)
        }
    }
}
