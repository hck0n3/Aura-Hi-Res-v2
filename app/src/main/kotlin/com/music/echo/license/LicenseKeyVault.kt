package iad1tya.echo.music.license

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Owner order 2026-12-18 («A. Cifrar la clave en el teléfono»): the license key is kept at rest sealed with AES/GCM under a
 * non-exportable key generated in the Android Keystore. Nothing here ever throws: every failure returns null and leaves only
 * the exception class in [lastFailure], so [LicenseManager] can keep using the plain copy instead of locking a paying user out.
 * The key itself is never logged.
 */
internal object LicenseKeyVault {
    private const val KEYSTORE = "AndroidKeyStore"
    private const val ALIAS = "aura_license_key_v1"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val PREFIX = "v1:"
    private const val IV_BYTES = 12
    private const val TAG_BITS = 128

    /** Class name of the last failure (no message: it is never user data), for a privacy-safe log line. */
    @Volatile
    var lastFailure: String? = null
        private set

    private fun secretKey(create: Boolean): SecretKey? {
        val store = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        if (!create) return null
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return generator.generateKey()
    }

    /** The sealed form of [plain], returned only when it opens back to exactly [plain]; null when the Keystore cannot do it. */
    fun seal(plain: String): String? {
        val sealed = runCatching {
            val key = secretKey(create = true) ?: return null
            val cipher = Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.ENCRYPT_MODE, key) }
            val body = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
            PREFIX + Base64.getEncoder().encodeToString(cipher.iv + body)
        }.onFailure { lastFailure = it.javaClass.simpleName }.getOrNull() ?: return null
        return sealed.takeIf { open(it) == plain }
    }

    /** The key inside [sealed], or null when it cannot be opened (Keystore missing or reset, damaged value). */
    fun open(sealed: String): String? {
        return runCatching {
            if (!sealed.startsWith(PREFIX)) run { lastFailure = "BadFormat"; return null }
            val bytes = Base64.getDecoder().decode(sealed.removePrefix(PREFIX))
            if (bytes.size <= IV_BYTES) run { lastFailure = "BadFormat"; return null }
            val key = secretKey(create = false) ?: run { lastFailure = "NoKeystoreKey"; return null }
            val cipher = Cipher.getInstance(TRANSFORMATION)
                .apply { init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, bytes, 0, IV_BYTES)) }
            String(cipher.doFinal(bytes, IV_BYTES, bytes.size - IV_BYTES), Charsets.UTF_8)
        }.onFailure { lastFailure = it.javaClass.simpleName }.getOrNull()
    }
}
