package page.nostos.app.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.core.content.edit
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PublicKey
import java.security.spec.ECGenParameterSpec

/** Supplies the device's pairing public key as base64url. */
fun interface PairingKeySource {
    fun publicKeyBase64Url(): String
}

/**
 * Makes a real P-256 key pair in the Android Keystore and gives its public
 * key as unpadded base64url (X.509 SubjectPublicKeyInfo). The private key
 * never leaves the Keystore. The public part is cached in private preferences
 * so repeated pairing attempts and process restarts send the same key.
 */
class AndroidPairingKeyManager(
    context: Context,
) : PairingKeySource {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val keyStore: KeyStore by lazy {
        KeyStore.getInstance(KEYSTORE).apply { load(null) }
    }

    /** The public key as base64url, creating the P-256 key on first use. */
    override fun publicKeyBase64Url(): String {
        val hasKey = runCatching { keyStore.containsAlias(ALIAS) }.getOrDefault(false)
        val stored = prefs.getString(KEY_PUBLIC, null)
        if (hasKey && !stored.isNullOrBlank()) return stored
        if (hasKey) {
            // A key exists without a cached public part: recover it if possible,
            // otherwise replace the unusable entry once.
            existingPublicKey()?.let { publicKey ->
                val encoded = encode(publicKey)
                prefs.edit { putString(KEY_PUBLIC, encoded) }
                return encoded
            }
            runCatching { keyStore.deleteEntry(ALIAS) }
        }
        val encoded = encode(createKey())
        prefs.edit { putString(KEY_PUBLIC, encoded) }
        return encoded
    }

    fun deleteKey() {
        runCatching { keyStore.deleteEntry(ALIAS) }
        prefs.edit { remove(KEY_PUBLIC) }
    }

    private fun existingPublicKey(): PublicKey? {
        val entry = runCatching { keyStore.getEntry(ALIAS, null) }.getOrNull()
        if (entry is KeyStore.PrivateKeyEntry) {
            return entry.certificate?.publicKey
        }
        return runCatching { keyStore.getCertificate(ALIAS)?.publicKey }.getOrNull()
    }

    private fun createKey(): PublicKey {
        val generator = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, KEYSTORE)
        generator.initialize(
            KeyGenParameterSpec
                .Builder(
                    ALIAS,
                    KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY,
                ).setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
                .setDigests(KeyProperties.DIGEST_SHA256)
                .build(),
        )
        return generator.generateKeyPair().public
    }

    private fun encode(publicKey: PublicKey): String =
        Base64.encodeToString(
            publicKey.encoded,
            Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING,
        )

    companion object {
        const val KEYSTORE = "AndroidKeyStore"
        const val ALIAS = "nostos.pairing.p256"
        private const val PREFS_NAME = "nostos_pairing_key"
        private const val KEY_PUBLIC = "public_base64url"
    }
}
