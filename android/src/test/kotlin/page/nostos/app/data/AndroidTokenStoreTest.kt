package page.nostos.app.data

import android.app.Application
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import page.nostos.app.testing.TestTokenKeyProvider
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class AndroidTokenStoreTest {
    private val context: Application = RuntimeEnvironment.getApplication()

    @Test
    fun tokenIsEncryptedInNoBackupFileAndRoundTrips(): Unit =
        runBlocking {
            val keys = TestTokenKeyProvider()
            val store = AndroidTokenStore(context, keys)
            assertNull(store.load())
            val token = "nostos-device-token-example-123"
            store.save(token)
            val file = File(context.noBackupFilesDir, "device_token.bin")
            assertTrue("token file exists in noBackupFilesDir", file.isFile)
            assertFalse(
                "plain token must not be in the file",
                file.readBytes().toString(Charsets.ISO_8859_1).contains(token),
            )
            assertTrue("ciphertext differs from plaintext", file.readBytes().size > token.length)
            assertTrue(store.hasTokenFile())
            assertArrayEquals(token.encodeToByteArray(), store.load()!!.encodeToByteArray())

            // Saving again uses a fresh IV, so the ciphertext changes.
            val firstBytes = file.readBytes()
            store.save(token)
            assertFalse(firstBytes.contentEquals(file.readBytes()))
            assertArrayEquals(token.encodeToByteArray(), store.load()!!.encodeToByteArray())

            store.clear()
            assertNull(store.load())
            assertFalse(file.exists())
            assertFalse(store.hasTokenFile())
        }

    @Test
    fun lostKeyReturnsNullAndLeavesSessionAndLocalDataUntouched(): Unit =
        runBlocking {
            val keys = TestTokenKeyProvider()
            val store = AndroidTokenStore(context, keys)
            store.save("secret-token")
            val file = File(context.noBackupFilesDir, "device_token.bin")
            assertTrue(file.exists())
            keys.deleteKey()

            // Key missing: unreadable token is dropped, load returns null.
            assertNull(store.load())
            assertFalse(file.exists())

            // Local notes (files and database) are kept.
            val note = File(context.filesDir, "local-note.txt").apply { writeText("kept") }
            assertTrue(note.isFile)
            store.deleteKey()
            assertNull(store.load())
            assertTrue(note.isFile)
        }

    @Test
    fun corruptTokenFileReturnsNullInsteadOfThrowing(): Unit =
        runBlocking {
            val store = AndroidTokenStore(context, TestTokenKeyProvider())
            store.save("secret-token")
            val file = File(context.noBackupFilesDir, "device_token.bin")
            file.writeBytes(byteArrayOf(1, 2, 3, 4))
            assertNull(store.load())
            assertFalse(file.exists())
        }
}
