package page.nostos.app.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import page.nostos.shared.auth.TokenStore
import java.io.File
import java.security.KeyStore
import java.security.UnrecoverableKeyException
import javax.crypto.AEADBadTagException
import javax.crypto.BadPaddingException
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

    override fun getKey(): SecretKey? = keyStore.getKey(KEY_ALIAS, null) as? SecretKey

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
 * [load] deletes the token file only when the key is really gone, permanently
 * invalidated, or decryption fails its GCM tag check. A temporary Keystore
 * error keeps the file and returns null: the session and local database are
 * left intact, the app reports "key unavailable", and the next start tries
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
        val bytes =
            try {
                file.readBytes()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Throwable) {
                // A temporary file read problem: keep the file and retry later.
                return null
            }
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
        val key =
            try {
                keyProvider.getKey()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Throwable) {
                if (error.isPermanentKeyLoss()) file.delete()
                // Key unavailable for now: keep the token file and try again next start.
                return null
            }
        if (key == null) {
            // Key gone: keep the session and local data, drop the unreadable token.
            file.delete()
            return null
        }
        return try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
            cipher.doFinal(ciphertext).decodeToString()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Throwable) {
            // Delete only for a permanent key loss or a failed GCM tag check.
            // Every other error keeps the file so the next start can try again.
            if (error.isPermanentKeyLoss() || error.hasTagFailure()) file.delete()
            null
        }
    }

    private fun Throwable.isPermanentKeyLoss(): Boolean =
        causes().any { it is KeyPermanentlyInvalidatedException || it is UnrecoverableKeyException }

    private fun Throwable.hasTagFailure(): Boolean = causes().any { it is AEADBadTagException || it is BadPaddingException }

    private fun Throwable.causes(): Sequence<Throwable> = generateSequence(this) { it.cause }.take(8)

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
