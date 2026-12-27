package page.nostos.shared.protocol

import kotlinx.coroutines.runBlocking
import page.nostos.shared.repository.ServerFeatures
import page.nostos.shared.support.FakeNostosServer
import page.nostos.shared.support.MutableClock
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DiscoverApiTest {
    private val clock = MutableClock()

    private fun api(
        server: FakeNostosServer,
        token: String = server.issueToken(),
    ): NostosApi =
        NostosApi(
            baseUrl = "https://nostos.test",
            engine = server.createEngine(),
            tokenProvider = { token },
            clock = clock,
        )

    private val pick =
        DiscoverPickDto(
            key = "editorial:room",
            title = "A Room of One's Own",
            author = "Virginia Woolf",
            isbn = "9780141018980",
            publishedDate = "1929",
            lengthLabel = "~4h · 172 pages",
            formatLabel = "Ebook",
            mediaKind = "ebook",
            sourceLabel = "Editorial shelf",
            why = "A sharp essay on what a woman needs to write.",
            signal = "Beside The Rings of Saturn on your shelf",
            recommendedBy = "Nostos editors",
            isInstantDownload = true,
            providerId = "gutenberg",
            externalId = "books/room",
            coverUrl = "/mobile/v1/discover/providers/gutenberg/items/books%2Froom/cover",
            readingListEntryId = null,
            readingListTier = null,
            ownedBookId = null,
        )

    private val shelfPick =
        DiscoverShelfPickDto(
            kind = "library",
            title = "Middlemarch",
            author = "George Eliot",
            why = "Unread on your shelf",
            originLabel = "Unread",
            readingListEntryId = null,
            bookId = "book-1",
            coverUrl = "/mobile/v1/books/book-1/cover",
            coverVersion = "c-1",
            format = "ebook",
        )

    @Test
    fun discoverReadsSnakeCasePayloadQueryAndPreferences(): Unit =
        runBlocking {
            val server = FakeNostosServer(clock)
            server.discoverPreferences =
                DiscoverPreferencesDto(
                    useLibrary = true,
                    useNotes = false,
                    includeShelves = true,
                    instantOnly = true,
                    includeAudio = false,
                    excludedCollectionIds = listOf("collection-1"),
                    dismissedCount = 2,
                )
            server.discoverSpotlight = pick
            server.discoverTable = listOf(pick.copy(key = "editorial:table", title = "The Table Pick"))
            server.discoverWaitingOnShelves = listOf(shelfPick)
            server.discoverCollections =
                listOf(DiscoverCollectionOptionDto(id = "collection-1", name = "Classics", bookCount = 9))
            server.discoverLibraryBookCount = 24
            server.discoverUsingLibrarySignals = true
            val api = api(server)

            val response = api.discover("atmospheric", 3)

            assertEquals("atmospheric", response.mood)
            assertEquals(24, response.libraryBookCount)
            assertTrue(response.usingLibrarySignals)
            assertEquals(false, response.preferences.useNotes)
            assertEquals(true, response.preferences.instantOnly)
            assertEquals(false, response.preferences.includeAudio)
            assertEquals(listOf("collection-1"), response.preferences.excludedCollectionIds)
            assertEquals(2, response.preferences.dismissedCount)
            val spotlight = response.spotlight ?: error("missing spotlight")
            assertEquals("editorial:room", spotlight.key)
            assertEquals("A Room of One's Own", spotlight.title)
            assertEquals("Virginia Woolf", spotlight.author)
            assertEquals("9780141018980", spotlight.isbn)
            assertEquals("~4h · 172 pages", spotlight.lengthLabel)
            assertEquals("Ebook", spotlight.formatLabel)
            assertEquals("ebook", spotlight.mediaKind)
            assertEquals("Editorial shelf", spotlight.sourceLabel)
            assertEquals("Beside The Rings of Saturn on your shelf", spotlight.signal)
            assertEquals("Nostos editors", spotlight.recommendedBy)
            assertTrue(spotlight.isInstantDownload)
            assertEquals("gutenberg", spotlight.providerId)
            assertEquals("books/room", spotlight.externalId)
            assertEquals("/mobile/v1/discover/providers/gutenberg/items/books%2Froom/cover", spotlight.coverUrl)
            assertNull(spotlight.ownedBookId)
            assertEquals(1, response.table.size)
            assertEquals("The Table Pick", response.table.single().title)
            val shelf = response.waitingOnShelves.single()
            assertEquals("library", shelf.kind)
            assertEquals("Middlemarch", shelf.title)
            assertEquals("George Eliot", shelf.author)
            assertEquals("Unread", shelf.originLabel)
            assertEquals("book-1", shelf.bookId)
            assertEquals("c-1", shelf.coverVersion)
            assertEquals("ebook", shelf.format)
            assertEquals("collection-1", response.collections.single().id)
            assertEquals(9, response.collections.single().bookCount)

            val request = server.requestLog.single()
            assertEquals("GET", request.method)
            assertEquals("/mobile/v1/discover", request.path)
            assertEquals("atmospheric", request.query["mood"])
            assertEquals("3", request.query["seed"])
        }

    @Test
    fun discoverDefaultsAndUnknownFieldsStayReadable(): Unit =
        runBlocking {
            val server = FakeNostosServer(clock)
            server.discoverOverride = { mood, seed ->
                DiscoverResponseDto(
                    mood = mood,
                    libraryBookCount = seed,
                    spotlight =
                        DiscoverPickDto(
                            key = "k",
                            title = "Minimal",
                            author = "Author",
                        ),
                )
            }
            val api = api(server)

            val response = api.discover("all", 0)

            assertEquals("Minimal", response.spotlight?.title)
            assertFalse(response.spotlight?.isInstantDownload ?: true)
            assertTrue(response.preferences.useLibrary)
            assertTrue(response.table.isEmpty())
            assertTrue(response.waitingOnShelves.isEmpty())
        }

    @Test
    fun updatePreferencesSendsOnlyGivenSnakeCaseFields(): Unit =
        runBlocking {
            val server = FakeNostosServer(clock)
            val api = api(server)

            val updated =
                api.updateDiscoverPreferences(
                    UpdateDiscoverPreferencesRequest(
                        useNotes = false,
                        excludedCollectionIds = listOf("collection-1", "collection-2"),
                    ),
                )

            assertFalse(updated.useNotes)
            assertTrue(updated.useLibrary)
            assertEquals(listOf("collection-1", "collection-2"), updated.excludedCollectionIds)
            val request = server.requestLog.single()
            assertEquals("PUT", request.method)
            assertEquals("/mobile/v1/discover/preferences", request.path)
            val body = request.body.decodeToString()
            assertTrue(body.contains("\"use_notes\":false"))
            assertTrue(body.contains("\"excluded_collection_ids\":[\"collection-1\",\"collection-2\"]"))
            assertFalse(body.contains("use_library"))
            assertFalse(body.contains("instant_only"))
        }

    @Test
    fun dismissPostsKeyAndAcceptsNoContent(): Unit =
        runBlocking {
            val server = FakeNostosServer(clock)
            val api = api(server)

            api.dismissDiscover("editorial:room")

            assertTrue("editorial:room" in server.discoverDismissedKeys)
            val request = server.requestLog.single()
            assertEquals("POST", request.method)
            assertEquals("/mobile/v1/discover/dismiss", request.path)
            assertTrue(request.body.decodeToString().contains("\"key\":\"editorial:room\""))
        }

    @Test
    fun resetPostsEmptyBodyAndReturnsDefaults(): Unit =
        runBlocking {
            val server = FakeNostosServer(clock)
            server.discoverPreferences =
                DiscoverPreferencesDto(useLibrary = false, instantOnly = true, dismissedCount = 4)
            server.discoverDismissedKeys += "old"
            val api = api(server)

            val reset = api.resetDiscover()

            assertTrue(reset.useLibrary)
            assertFalse(reset.instantOnly)
            assertEquals(0, reset.dismissedCount)
            assertTrue(server.discoverDismissedKeys.isEmpty())
            val request = server.requestLog.single()
            assertEquals("POST", request.method)
            assertEquals("/mobile/v1/discover/reset", request.path)
            assertTrue(request.body.isEmpty())
        }

    @Test
    fun discoverRequiresAuthAndDoesNotRequireTheFeatureForPairing(): Unit =
        runBlocking {
            val server = FakeNostosServer(clock)
            val missingToken =
                NostosApi(
                    baseUrl = "https://nostos.test",
                    engine = server.createEngine(),
                    tokenProvider = { null },
                    clock = clock,
                )
            assertIs<NostosError.Unauthorised>(
                assertFailsWith<NostosError> { missingToken.discover("all", 0) },
            )
            val badToken =
                NostosApi(
                    baseUrl = "https://nostos.test",
                    engine = server.createEngine(),
                    tokenProvider = { "not-a-token" },
                    clock = clock,
                )
            assertIs<NostosError.Unauthorised>(
                assertFailsWith<NostosError> { badToken.discover("all", 0) },
            )
            val api = api(server)
            val capabilities = api.capabilities()
            assertTrue(ServerFeatures.DISCOVER in capabilities.features)
            assertFalse(ServerFeatures.DISCOVER in NostosApi.REQUIRED_FEATURES)
        }
}
