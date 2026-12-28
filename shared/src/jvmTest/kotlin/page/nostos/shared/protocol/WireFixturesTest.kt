package page.nostos.shared.protocol

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Fixtures written from the C# wire types and endpoint tests in
 * `Nostos.Product` and `Nostos.Backend.Tests`, with unknown fields added.
 */
class WireFixturesTest {
    private fun fixture(name: String): String =
        requireNotNull(javaClass.getResource("/fixtures/$name")) { "missing fixture $name" }.readText()

    @Test
    fun capabilitiesFixtureHasUnknownFieldsIgnored() {
        val capabilities = NostosJson.decodeFromString(CapabilitiesResponse.serializer(), fixture("capabilities.json"))
        assertEquals("1", capabilities.protocol)
        assertEquals("1.4.2", capabilities.serverVersion)
        assertTrue("library" in capabilities.features)
        assertTrue("collections" in capabilities.features)
    }

    @Test
    fun pairingFixturesMatchTheWire() {
        val started = NostosJson.decodeFromString(PairStartResponse.serializer(), fixture("pair_start.json"))
        assertEquals("019b6f3e-7c2a-7b1e-8a4d-2f6c9e1b5a70", started.pairId)
        assertEquals("K7M2QP", started.code)
        assertEquals("2026-12-22T12:30:00Z", started.expiresAt)

        val pending = NostosJson.decodeFromString(PairPollResponse.serializer(), fixture("pair_poll_pending.json"))
        assertEquals("pending", pending.status)
        assertNull(pending.token)
        assertNull(pending.serverCertSha256)

        val approved = NostosJson.decodeFromString(PairPollResponse.serializer(), fixture("pair_poll_approved.json"))
        assertEquals("approved", approved.status)
        assertEquals("nostos_device_example_token_value", approved.token)
        assertEquals("3f786850e387550fdab836ed7e6dc881de23001b", approved.serverCertSha256)
    }

    @Test
    fun topicsSyncFixtureDecodesKindsTopicsRemapAndTombstone() {
        val response = NostosJson.decodeFromString(TopicsSyncResponse.serializer(), fixture("topics_sync_response.json"))
        assertEquals(6, response.topicKinds.size)
        assertEquals("Person", response.topicKinds.first().name)
        assertEquals(3, response.topics.size)
        val stoicism = response.topics.first { it.topicId.endsWith("0001") }
        assertEquals("Stoicism", stoicism.name)
        assertEquals("STOICISM", stoicism.normalizedName)
        assertEquals("Hellenistic philosophy of virtue", stoicism.description)
        assertEquals("11111111-0000-0000-0000-000000000002", stoicism.kindId)
        assertEquals("reader", stoicism.kindSource)
        val deleted = response.topics.single { it.deleted }
        assertTrue(deleted.deleted)
        assertEquals(
            "019b6f3e-1111-7000-8000-000000000001",
            response.remappedIds["019b6f3e-2222-7000-8000-000000000001"],
        )
        assertEquals("2026-12-07T05:10:00Z", response.cursor)
        assertEquals(response.cursor, response.kindsCursor)
    }

    @Test
    fun annotationsSyncFixtureDecodesMergeAndTombstone() {
        val response =
            NostosJson.decodeFromString(AnnotationsSyncResponse.serializer(), fixture("annotations_sync_response.json"))
        assertEquals(3, response.annotations.size)
        val live = response.annotations[0]
        assertEquals("019b6f3e-3333-7000-8000-000000000001", live.noteId)
        assertEquals("note", live.kind)
        assertEquals("sage", live.highlightColour)
        assertEquals("epub_cfi", live.sourceAnchorKind)
        assertEquals("Chapter 1", live.passageTitle)
        assertEquals(listOf("019b6f3e-1111-7000-8000-000000000002"), live.topicIds)
        assertNull(live.deletedAt)
        assertNull(live.contextBefore)

        val merged = response.annotations[1]
        assertTrue(merged.content!!.contains("--- Merged from Ruelle (2026-12-07) ---"))
        assertEquals("pdf_page", merged.sourceAnchorKind)
        assertEquals("12", merged.sourceAnchorValue)

        val tombstone = response.annotations[2]
        assertEquals("2026-12-07T06:00:00Z", tombstone.deletedAt)
        assertNull(tombstone.selectedText)
        assertEquals("", tombstone.content)
        assertEquals("unknown", tombstone.sourceAnchorKind)
    }

    @Test
    fun progressSyncFixtureDecodesEntries() {
        val response =
            NostosJson.decodeFromString(ProgressSyncResponse.serializer(), fixture("progress_sync_response.json"))
        assertEquals(2, response.entries.size)
        assertEquals("epubcfi(/6/10!/4/4,/1:0)", response.entries[0].locator)
        assertEquals(41.0, response.entries[0].percent)
        assertEquals("reading", response.entries[0].readingStatus)
        assertEquals("finished", response.entries[1].readingStatus)
        assertEquals("2026-12-07T05:21:00Z", response.cursor)
    }

    @Test
    fun progressEntryReopenIsOptionalAndSerializesWhenTrue() {
        val dto =
            ProgressEntryDto(
                bookId = "019b6f3e-4444-7000-8000-000000000001",
                locator = "epubcfi(/6/2!/4/2,/1:0)",
                percent = 1.0,
                readingStatus = "reading",
                updatedAt = "2026-12-28T10:00:00Z",
                reopen = true,
            )
        val json = NostosJson.encodeToString(ProgressEntryDto.serializer(), dto)
        assertTrue(json.contains("\"reopen\":true"), json)
        val decoded = NostosJson.decodeFromString(ProgressEntryDto.serializer(), json)
        assertEquals(true, decoded.reopen)

        val withoutReopen = dto.copy(reopen = null)
        val plain = NostosJson.encodeToString(ProgressEntryDto.serializer(), withoutReopen)
        assertTrue(!plain.contains("\"reopen\""), plain)
        assertNull(NostosJson.decodeFromString(ProgressEntryDto.serializer(), plain).reopen)
        assertEquals(
            true,
            NostosJson
                .decodeFromString(
                    ProgressEntryDto.serializer(),
                    """{"book_id":"019b6f3e-4444-7000-8000-000000000001","updated_at":"2026-12-28T10:00:00Z","reopen":true}""",
                ).reopen,
        )
    }

    @Test
    fun libraryFixturesDecodeRevisionPagesAndCollections() {
        val revision =
            NostosJson.decodeFromString(LibraryRevisionResponse.serializer(), fixture("library_revision.json"))
        assertEquals("rev-42", revision.revision)

        val page = NostosJson.decodeFromString(LibraryPageResponse.serializer(), fixture("library_page.json"))
        assertEquals("rev-42", page.revision)
        assertEquals("019b6f3e-4444-7000-8000-000000000003", page.next)
        assertEquals(3, page.books.size)
        val ebook = page.books[0]
        assertEquals("019b6f3e-4444-7000-8000-000000000001", ebook.id)
        assertEquals("019b6f3e-5555-7000-8000-000000000001", ebook.workId)
        assertEquals("ebook", ebook.type)
        assertEquals("Enchiridion", ebook.title)
        assertEquals("Epictetus", ebook.author)
        assertEquals("A handbook for living", ebook.subtitle)
        assertEquals("Loeb Classical Library", ebook.series)
        assertEquals("2", ebook.volume)
        assertEquals("en", ebook.language)
        assertEquals("1916", ebook.published)
        assertEquals("c-abc123", ebook.coverVersion)
        assertEquals(listOf("019b6f3e-6666-7000-8000-000000000001"), ebook.collectionIds)
        assertEquals(4, ebook.rating)
        assertTrue(ebook.favourite)
        assertEquals("reading", ebook.readingStatus)
        assertEquals(41, ebook.progressPercent)
        assertEquals("epubcfi(/6/10!/4/4,/1:0)", ebook.location)
        assertNotNull(ebook.lastReadAt)
        assertNull(ebook.finishedAt)
        val audio = page.books[1]
        assertEquals("audiobook", audio.type)
        assertEquals("05:32:10", audio.duration)
        assertEquals("Narrator Name", audio.narrator)
        val physical = page.books[2]
        assertEquals("physical", physical.type)
        assertEquals(false, physical.hasFile)
        assertEquals("019b6f3e-5555-7000-8000-000000000003", physical.workId)

        val collections = NostosJson.decodeFromString(CollectionsResponse.serializer(), fixture("collections.json"))
        assertEquals("rev-42", collections.revision)
        assertEquals(2, collections.collections.size)
        assertNull(collections.collections[0].parentId)
        assertEquals("019b6f3e-6666-7000-8000-000000000001", collections.collections[1].parentId)
    }

    @Test
    fun errorFixtureDecodes() {
        val error = NostosJson.decodeFromString(ErrorResponse.serializer(), fixture("error.json"))
        assertEquals("missing or invalid token", error.error)
    }
}
