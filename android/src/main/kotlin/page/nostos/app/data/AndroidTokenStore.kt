package page.nostos.app.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import page.nostos.shared.auth.TokenStore
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Supplies the AES-256 key used for the encrypted device token. */
interface TokenKeyProvider {
    /** The existing key, or null when it is lost or was never created. */
    fun getKey(): SecretKey?

    /** Creates and stores a new key. */
    fun createKey(): SecretKey

    /** Deletes the key from its store. */
    fun deleteKey()
}

/** The production provider: one AES-256-GCM key in the Android Keystore. */
class AndroidKeystoreTokenKeyProvider : TokenKeyProvider {
    private val keyStore: KeyStore by lazy {
        KeyStore.getInstance(KEYSTORE).apply { load(null) }
    }

    override fun getKey(): SecretKey? = runCatching { keyStore.getKey(KEY_ALIAS, null) as? SecretKey }.getOrNull()

    override fun createKey(): SecretKey {
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        generator.init(
            KeyGenParameterSpec
                .Builder(
                    KEY_ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
                ).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(KEY_SIZE_BITS)
                .setRandomizedEncryptionRequired(true)
                .build(),
        )
        return generator.generateKey()
    }

    override fun deleteKey() {
        runCatching { keyStore.deleteEntry(KEY_ALIAS) }
    }

    private companion object {
        const val KEYSTORE = "AndroidKeyStore"
        const val KEY_ALIAS = "nostos.device.token"
        const val KEY_SIZE_BITS = 256
    }
}

/**
 * Stores the device token encrypted with AES-256-GCM under a key in the
 * Android Keystore. The ciphertext sits in `noBackupFilesDir`, so neither the
 * token nor a restored copy can leave the phone.
 *
 * When the key is gone or unreadable (restore, Keystore error), [load] deletes
 * the unreadable token file and returns null. The session and local database
 * are left intact, so notes and the outbox survive and the app asks to connect
 * again. This deliberately uses the platform Keystore, not the deprecated
 * security-crypto library.
 */
class AndroidTokenStore(
    context: Context,
    private val keyProvider: TokenKeyProvider = AndroidKeystoreTokenKeyProvider(),
) : TokenStore {
    private val file = File(context.applicationContext.noBackupFilesDir, FILE_NAME)

    override suspend fun load(): String? =
        withContext(Dispatchers.IO) {
            readToken()
        }

    override suspend fun save(token: String) {
        withContext(Dispatchers.IO) {
            writeToken(token)
        }
    }

    override suspend fun clear() {
        withContext(Dispatchers.IO) {
            if (file.exists()) file.delete()
            val temporary = File(file.parentFile, "$FILE_NAME.tmp")
            if (temporary.exists()) temporary.delete()
        }
    }

    /** Deletes the AES key from the Keystore; used when unpairing. */
    fun deleteKey() {
        keyProvider.deleteKey()
    }

    /** Whether the encrypted token file is present; cheap synchronous probe. */
    fun hasTokenFile(): Boolean = file.isFile && file.length() > 0

    private fun readToken(): String? {
        if (!file.isFile) return null
        return try {
            val bytes = file.readBytes()
            if (bytes.size <= HEADER_SIZE) {
                file.delete()
                return null
            }
            val version = bytes[0].toInt()
            val ivLength = bytes[1].toInt() and 0xFF
            if (version != FORMAT_VERSION || ivLength !in 1..MAX_IV_LENGTH || bytes.size <= HEADER_SIZE + ivLength) {
                file.delete()
                return null
            }
            val iv = bytes.copyOfRange(HEADER_SIZE, HEADER_SIZE + ivLength)
            val ciphertext = bytes.copyOfRange(HEADER_SIZE + ivLength, bytes.size)
            val key = keyProvider.getKey()
            if (key == null) {
                // Key lost: keep the session and local data, drop the unreadable token.
                file.delete()
                return null
            }
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
            cipher.doFinal(ciphertext).decodeToString()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Throwable) {
            // Keystore invalidated, authentication tag failed or corrupt file:
            // treat as not paired and leave notes and outbox untouched.
            runCatching { file.delete() }
            null
        }
    }

    private fun writeToken(token: String) {
        val key = keyProvider.getKey() ?: keyProvider.createKey()
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val iv = cipher.iv
        check(iv.size <= MAX_IV_LENGTH) { "unexpected GCM IV length" }
        val ciphertext = cipher.doFinal(token.encodeToByteArray())
        val bytes = ByteArray(HEADER_SIZE + iv.size + ciphertext.size)
        bytes[0] = FORMAT_VERSION.toByte()
        bytes[1] = iv.size.toByte()
        iv.copyInto(bytes, HEADER_SIZE)
        ciphertext.copyInto(bytes, HEADER_SIZE + iv.size)
        file.parentFile?.let { if (!it.exists()) it.mkdirs() }
        val temporary = File(file.parentFile, "$FILE_NAME.tmp")
        temporary.writeBytes(bytes)
        if (!temporary.renameTo(file)) {
            file.writeBytes(bytes)
            temporary.delete()
        }
    }

    private companion object {
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val TAG_BITS = 128
        const val FORMAT_VERSION = 1
        const val HEADER_SIZE = 2
        const val MAX_IV_LENGTH = 32
        const val FILE_NAME = "device_token.bin"
    }
}
