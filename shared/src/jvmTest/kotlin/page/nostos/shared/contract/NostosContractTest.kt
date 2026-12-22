package page.nostos.shared.contract

import io.ktor.client.engine.cio.CIO
import io.ktor.utils.io.readAvailable
import kotlinx.coroutines.runBlocking
import page.nostos.shared.protocol.AnnotationsSyncRequest
import page.nostos.shared.protocol.NostosApi
import page.nostos.shared.protocol.ProgressSyncRequest
import page.nostos.shared.protocol.TopicsSyncRequest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Read-only contract round against a real Nostos server. It runs only when
 * `NOSTOS_CONTRACT_URL` and `NOSTOS_CONTRACT_TOKEN` are set.
 */
class NostosContractTest {
    @Test
    fun fullRoundAgainstARealServer(): Unit =
        runBlocking {
            val url = System.getenv("NOSTOS_CONTRACT_URL")?.trim().orEmpty()
            val token = System.getenv("NOSTOS_CONTRACT_TOKEN")?.trim().orEmpty()
            if (url.isEmpty() || token.isEmpty()) {
                println("Nostos contract test skipped: set NOSTOS_CONTRACT_URL and NOSTOS_CONTRACT_TOKEN")
                return@runBlocking
            }
            val api =
                NostosApi(
                    baseUrl = url,
                    engine = CIO.create {},
                    tokenProvider = { token },
                )
            try {
                val capabilities = api.capabilities()
                assertEquals("1", capabilities.protocol)
                assertTrue("library" in capabilities.features)
                assertTrue("collections" in capabilities.features)
                if ("account" in capabilities.features) {
                    assertTrue(api.account().isNotBlank(), "account id is present")
                    println("Contract account id present")
                }
                println("Contract server version ${capabilities.serverVersion}")

                val revision = api.libraryRevision()
                val books = mutableListOf<page.nostos.shared.protocol.LibraryBookDto>()
                var after: String? = null
                do {
                    val page =
                        api.libraryPage(
                            after = after,
                            limit = NostosApi.DEFAULT_LIBRARY_PAGE_LIMIT,
                        ) as? page.nostos.shared.protocol.LibraryPageResult.Modified
                            ?: error("first library page must be 200")
                    assertTrue(page.revision.isNotBlank())
                    books += page.books
                    after = page.next
                } while (!after.isNullOrEmpty())
                val collections =
                    api.collections() as? page.nostos.shared.protocol.CollectionsResult.Modified
                        ?: error("first collections answer must be 200")
                println(
                    "Contract library revision $revision: ${books.size} books, " +
                        "${collections.collections.size} collections",
                )

                val topics = api.syncTopics(TopicsSyncRequest())
                assertTrue(topics.cursor.isNotBlank())
                assertTrue(topics.topicKinds.isNotEmpty())
                val annotations = api.syncAnnotations(AnnotationsSyncRequest())
                assertTrue(annotations.cursor.isNotBlank())
                val progress = api.syncProgress(ProgressSyncRequest())
                assertTrue(progress.cursor.isNotBlank())

                val bookWithFile = books.firstOrNull { it.hasFile }
                if (bookWithFile != null) {
                    val firstChunk = ByteArray(128)
                    var read = 0
                    var etag: String? = null
                    api.streamBookFile(bookWithFile.id) { response ->
                        assertEquals(200, response.status)
                        etag = response.etag
                        val buffer = ByteArray(128)
                        val got = response.body.readAvailable(buffer, 0, buffer.size)
                        if (got > 0) {
                            got.coerceAtMost(firstChunk.size).let { count ->
                                buffer.copyInto(firstChunk, 0, 0, count)
                                read = count
                            }
                        }
                    }
                    assertTrue(read > 0)
                    if (read > 80 && etag != null) {
                        val tail = ByteArray(64)
                        var tailRead = 0
                        var rangedStatus = 0
                        api.streamBookFile(bookWithFile.id, rangeStart = 16, ifRange = etag) { response ->
                            rangedStatus = response.status
                            val buffer = ByteArray(64)
                            val got = response.body.readAvailable(buffer, 0, buffer.size)
                            if (got > 0) {
                                got.coerceAtMost(tail.size).let { count ->
                                    buffer.copyInto(tail, 0, 0, count)
                                    tailRead = count
                                }
                            }
                        }
                        assertEquals(206, rangedStatus)
                        assertTrue(tailRead > 0)
                        for (index in 0 until minOf(tailRead, read - 16)) {
                            assertEquals(firstChunk[16 + index], tail[index], "range byte $index")
                        }
                    }
                }
                val bookWithCover = books.firstOrNull { !it.coverVersion.isNullOrEmpty() }
                if (bookWithCover != null) {
                    val cover = api.fetchCover(bookWithCover.id, width = 200)
                    assertTrue(cover.isNotEmpty())
                }
            } finally {
                api.close()
            }
        }
}
