package page.nostos.app.testing

import page.nostos.app.data.TokenKeyProvider
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

/** A JVM AES key for Robolectric tests; production uses AndroidKeystoreTokenKeyProvider. */
class TestTokenKeyProvider : TokenKeyProvider {
    private var storedKey: SecretKey? = null
    var deleted: Boolean = false
        private set

    override fun getKey(): SecretKey? = storedKey

    override fun createKey(): SecretKey {
        val generated = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        storedKey = generated
        deleted = false
        return generated
    }

    override fun deleteKey() {
        storedKey = null
        deleted = true
    }
}
