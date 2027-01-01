package page.nostos.shared.support

import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.client.request.HttpRequestData
import io.ktor.http.Headers
import io.ktor.http.HttpStatusCode
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.InternalAPI
import kotlinx.io.Buffer
import kotlinx.io.IOException
import kotlinx.io.Source
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import page.nostos.shared.protocol.AccountResponse
import page.nostos.shared.protocol.AddWritingNoteRequest
import page.nostos.shared.protocol.AnnotationDto
import page.nostos.shared.protocol.AnnotationsSyncRequest
import page.nostos.shared.protocol.AnnotationsSyncResponse
import page.nostos.shared.protocol.AudioChapterDto
import page.nostos.shared.protocol.AudioTrackDto
import page.nostos.shared.protocol.BookEditRequest
import page.nostos.shared.protocol.CapabilitiesResponse
import page.nostos.shared.protocol.CollectionDto
import page.nostos.shared.protocol.CollectionsResponse
import page.nostos.shared.protocol.CreateBookRequest
import page.nostos.shared.protocol.CreateBookResponse
import page.nostos.shared.protocol.CreateCollectionRequest
import page.nostos.shared.protocol.CreateTopicKindRequest
import page.nostos.shared.protocol.CreateWritingRequest
import page.nostos.shared.protocol.DiscoverBookDto
import page.nostos.shared.protocol.DiscoverCollectionOptionDto
import page.nostos.shared.protocol.DiscoverCopiesDto
import page.nostos.shared.protocol.DiscoverCopyDto
import page.nostos.shared.protocol.DiscoverDismissRequest
import page.nostos.shared.protocol.DiscoverImportRequest
import page.nostos.shared.protocol.DiscoverPickDto
import page.nostos.shared.protocol.DiscoverPreferencesDto
import page.nostos.shared.protocol.DiscoverProgressDto
import page.nostos.shared.protocol.DiscoverResponseDto
import page.nostos.shared.protocol.DiscoverSectionDto
import page.nostos.shared.protocol.IsbnLookupResponse
import page.nostos.shared.protocol.LibraryBookDto
import page.nostos.shared.protocol.LibraryPageResponse
import page.nostos.shared.protocol.LibraryRevisionResponse
import page.nostos.shared.protocol.LinkWorkRequest
import page.nostos.shared.protocol.LocateAudioRequest
import page.nostos.shared.protocol.LocateAudioResponse
import page.nostos.shared.protocol.LocateTextRequest
import page.nostos.shared.protocol.LocateTextResponse
import page.nostos.shared.protocol.PairPollResponse
import page.nostos.shared.protocol.PairStartResponse
import page.nostos.shared.protocol.ProgressEntryDto
import page.nostos.shared.protocol.ProgressSyncRequest
import page.nostos.shared.protocol.ProgressSyncResponse
import page.nostos.shared.protocol.ReadingListAcquiredRequest
import page.nostos.shared.protocol.ReadingListEntryDto
import page.nostos.shared.protocol.ReadingListLinkRequest
import page.nostos.shared.protocol.ReadingListOrderRequest
import page.nostos.shared.protocol.ReadingListResponse
import page.nostos.shared.protocol.ReadingListSuggestedBookDto
import page.nostos.shared.protocol.ReorderTopicKindsRequest
import page.nostos.shared.protocol.SaveReadingListRequest
import page.nostos.shared.protocol.SetTopicsKindRequest
import page.nostos.shared.protocol.TopicDescriptionRequest
import page.nostos.shared.protocol.TopicDto
import page.nostos.shared.protocol.TopicKindDto
import page.nostos.shared.protocol.TopicKindsResponse
import page.nostos.shared.protocol.TopicMergeRequest
import page.nostos.shared.protocol.TopicMutationResponse
import page.nostos.shared.protocol.TopicRenameRequest
import page.nostos.shared.protocol.TopicsResponse
import page.nostos.shared.protocol.TopicsSyncRequest
import page.nostos.shared.protocol.TopicsSyncResponse
import page.nostos.shared.protocol.UpdateCollectionRequest
import page.nostos.shared.protocol.UpdateDiscoverPreferencesRequest
import page.nostos.shared.protocol.UpdateTopicKindRequest
import page.nostos.shared.protocol.UploadCompleteResponse
import page.nostos.shared.protocol.UploadCreateRequest
import page.nostos.shared.protocol.UploadStatusResponse
import page.nostos.shared.protocol.WorkSuggestionsResponse
import page.nostos.shared.protocol.WritingContentDto
import page.nostos.shared.protocol.WritingDto
import page.nostos.shared.protocol.WritingNoteDto
import page.nostos.shared.protocol.WritingsResponse
import page.nostos.shared.util.IsoTime
import page.nostos.shared.util.LocalClock
import page.nostos.shared.util.UuidV7
import page.nostos.shared.util.isbn13FromIsbn10
import page.nostos.shared.util.normalizeIsbn
import java.io.ByteArrayOutputStream
import java.util.Locale
import kotlin.math.roundToInt

/** One connection failure the fake server transport can inject. */
enum class CutKind {
    BeforeRequest,
    AfterSave,
    MiddleOfBody,
}

/** Where to cut a request: the zero-based request index and the kind of cut. */
data class Cut(
    val index: Int,
    val kind: CutKind,
)

data class FakeRequest(
    val method: String,
    val path: String,
    val query: Map<String, String>,
    val headers: Map<String, String>,
    val body: ByteArray,
) {
    fun header(name: String): String? = headers[name.lowercase()]
}

data class FakeResponse(
    val status: Int,
    val headers: Map<String, String> = emptyMap(),
    val body: ByteArray = ByteArray(0),
)

/** A book as the fake server stores it. Progress lives in a separate map. */
data class FakeBook(
    val id: String,
    var workId: String? = null,
    var type: String = "ebook",
    var title: String,
    var author: String? = null,
    var isbn: String? = null,
    var subtitle: String? = null,
    var series: String? = null,
    var volume: String? = null,
    var language: String? = null,
    var published: String? = null,
    var description: String? = null,
    var format: String? = null,
    var hasFile: Boolean = false,
    var coverVersion: String? = null,
    var collectionIds: List<String> = emptyList(),
    var rating: Int = 0,
    var favourite: Boolean = false,
    var duration: String? = null,
    var narrator: String? = null,
    var mediaType: String? = null,
    var durationSeconds: Double? = null,
    var tracks: List<AudioTrackDto> = emptyList(),
    var chapters: List<AudioChapterDto> = emptyList(),
    var pageCount: Int? = null,
    var personalReview: String? = null,
    var editionRating: Int = 0,
    var editionReview: String? = null,
    var publisher: String? = null,
    var placeOfPublication: String? = null,
    var asin: String? = null,
    var edition: String? = null,
    var editor: String? = null,
    var translator: String? = null,
    var categories: String? = null,
    var firstPublished: String? = null,
    var editionDescription: String? = null,
    var editionSubtitle: String? = null,
)

data class FakeProgress(
    var locator: String? = null,
    var percent: Int = 0,
    var lastReadAt: Long? = null,
    var finishedAt: Long? = null,
    var positionSeconds: Double? = null,
    var playbackRate: Double? = null,
)

data class FakeTopic(
    val id: String,
    var name: String,
    var normalizedName: String,
    var description: String? = null,
    var kindId: String? = null,
    var kindSource: String? = null,
)

data class FakeTopicTombstone(
    val id: String,
    var name: String?,
    val deletedAt: Long,
)

data class FakeTopicKind(
    val id: String,
    var name: String,
    var colorKey: String,
    var sortOrder: Int,
)

data class FakeNote(
    val id: String,
    val bookId: String,
    var kind: String = "note",
    var selectedText: String? = null,
    var content: String = "",
    var highlightColour: String? = null,
    var cfiRange: String? = null,
    var sourceAnchorKind: String = "unknown",
    var sourceAnchorValue: String? = null,
    var passageTitle: String? = null,
    var passageEnd: String? = null,
    var topicIds: MutableSet<String> = mutableSetOf(),
    var createdAt: Long = 0,
    var updatedAt: Long = 0,
    var anchorVerified: Boolean = false,
    var clipStartSeconds: Double? = null,
    var clipEndSeconds: Double? = null,
    var captureSource: String? = null,
)

data class FakeNoteTombstone(
    val noteId: String,
    var bookId: String?,
    val deletedAt: Long,
)

data class FakeCollection(
    val id: String,
    var name: String,
    var parentId: String? = null,
)

data class FakeFile(
    val bytes: ByteArray,
    val version: String,
    val contentType: String,
) {
    val etag: String
        get() = "\"$version\""
}

/**
 * In-memory implementation of the `/mobile/v1` routes with the merge rules of
 * `RuelleSyncService.cs`. It sits behind a Ktor [MockEngine] and can cut the
 * connection before the request, after the handler saved its state, or in the
 * middle of the response body.
 */
data class FakeReadAlongPrepare(
    val textBookId: String,
    val audioBookId: String,
    val request: page.nostos.shared.protocol.PrepareBookSyncRequest,
)

data class FakeReadAlongLocateAudio(
    val textBookId: String,
    val request: LocateAudioRequest,
)

data class FakeReadAlongLocateText(
    val audioBookId: String,
    val request: LocateTextRequest,
)

data class FakeReadingListEntry(
    val id: String,
    var title: String,
    var author: String? = null,
    var isbn: String? = null,
    var notes: String? = null,
    var recommendedBy: String? = null,
    var publishedDate: String? = null,
    var nextPosition: Int? = null,
    var createdAt: Long = 0L,
    var bookId: String? = null,
    var linkedBookId: String? = null,
    var autoLinkSuppressed: Boolean = false,
    var suggestedBooks: List<ReadingListSuggestedBookDto> = emptyList(),
)

data class FakeUploadSession(
    val uploadId: String,
    val bookId: String,
    val fileName: String,
    val totalBytes: Long,
    val sha256: String?,
    val data: ByteArrayOutputStream = ByteArrayOutputStream(),
)

data class FakeWriting(
    val id: String,
    var name: String,
    var type: String = "Document",
    var parentId: String? = null,
    var content: String = "",
    var updatedAt: Long = 0L,
)

class FakeNostosServer(
    private val clock: LocalClock,
) {
    private val serverJson =
        Json {
            ignoreUnknownKeys = true
            explicitNulls = false
            encodeDefaults = true
        }

    private val books = linkedMapOf<String, FakeBook>()
    private val files = mutableMapOf<String, FakeFile>()
    private val trackFiles = mutableMapOf<Pair<String, Int>, ByteArray>()
    private val covers = mutableMapOf<String, ByteArray>()
    private val progress = mutableMapOf<String, FakeProgress>()
    private val collections = linkedMapOf<String, FakeCollection>()
    private val topics = linkedMapOf<String, FakeTopic>()
    private val topicTombstones = linkedMapOf<String, FakeTopicTombstone>()
    private val notes = linkedMapOf<String, FakeNote>()
    private val noteTombstones = linkedMapOf<String, FakeNoteTombstone>()
    private val pairings = mutableMapOf<String, FakePairing>()
    private val tokens = mutableSetOf<String>()
    private val readingList = linkedMapOf<String, FakeReadingListEntry>()
    private val writings = linkedMapOf<String, FakeWriting>()
    private val writingNotes = linkedMapOf<String, MutableMap<String, Long>>()
    private val uploads = mutableMapOf<String, FakeUploadSession>()
    private val isbnMetadata = mutableMapOf<String, IsbnLookupResponse>()

    private val topicKinds = defaultTopicKinds()

    private fun defaultTopicKinds(): MutableList<FakeTopicKind> =
        mutableListOf(
            FakeTopicKind("11111111-0000-0000-0000-000000000001", "Person", "kind-1", 1),
            FakeTopicKind("11111111-0000-0000-0000-000000000002", "Idea", "kind-2", 2),
            FakeTopicKind("11111111-0000-0000-0000-000000000003", "Place", "kind-3", 3),
            FakeTopicKind("11111111-0000-0000-0000-000000000004", "Work", "kind-4", 4),
            FakeTopicKind("11111111-0000-0000-0000-000000000005", "Event", "kind-5", 5),
            FakeTopicKind("11111111-0000-0000-0000-000000000006", "Field", "kind-6", 6),
        )

    private var libraryVersion = 0L
    private var fileVersionCounter = 0L
    private var tokenCounter = 0L

    /** If set, replaces the feature list the capabilities route returns. */
    var capabilitiesFeatures: List<String> =
        listOf(
            "pairing",
            "topics",
            "annotations",
            "progress",
            "files",
            "thumbnails",
            "library",
            "collections",
            "account",
            "book_edit",
            "book_delete",
            "cover_write",
            "collections_write",
            "editions_write",
            "topics_write",
            "topic_kinds_write",
            "reading_list_link",
            "assistant_voice",
            "writings",
            "isbn_lookup",
            "read_aloud",
            "read_along",
            "discover",
        )

    /** The version `GET /mobile/v1/capabilities` advertises. */
    var capabilitiesServerVersion: String = "1.0.0"

    /** Discover preferences the server stores and returns. */
    var discoverPreferences: DiscoverPreferencesDto = DiscoverPreferencesDto()

    /** Discover pick keys the server has dismissed. */
    val discoverDismissedKeys: MutableList<String> = mutableListOf()

    /** Optional complete answer override for `GET /mobile/v1/discover`. */
    var discoverOverride: ((Int) -> DiscoverResponseDto?)? = null

    /** The Discover pick the next `GET /mobile/v1/discover` returns as spotlight. */
    var discoverSpotlight: DiscoverPickDto? = null

    /** The Discover picks the next `GET /mobile/v1/discover` returns in its table. */
    var discoverTable: List<DiscoverPickDto> = emptyList()

    /** The sections and progress of the next answer; a null progress is a server from before them. */
    var discoverSections: List<DiscoverSectionDto> = emptyList()
    var discoverProgress: DiscoverProgressDto? = null

    /** Suggested book pages by title; any other title answers 404. */
    val discoverBooks: MutableMap<String, DiscoverBookDto> = mutableMapOf()

    /** The free editions every book has. */
    var discoverCopies: List<DiscoverCopyDto> = emptyList()

    /** The free editions a phone asked the server to import. */
    val discoverImports: MutableList<DiscoverImportRequest> = mutableListOf()

    /** The collection options the next `GET /mobile/v1/discover` returns. */
    var discoverCollections: List<DiscoverCollectionOptionDto> = emptyList()

    /** Book count reported by `GET /mobile/v1/discover`. */
    var discoverLibraryBookCount: Int = 0

    /** Whether `GET /mobile/v1/discover` reports using library signals. */
    var discoverUsingLibrarySignals: Boolean = true

    /** The status `GET /mobile/v1/read-aloud/status` answers. */
    var readAloudStatus: page.nostos.shared.protocol.ReadAloudStatusDto =
        page.nostos.shared.protocol.ReadAloudStatusDto(
            available = true,
            managed = false,
            defaultVoice = "bf_emma",
            voices =
                listOf(
                    page.nostos.shared.protocol
                        .ReadAloudVoiceDto("bf_emma", "Emma", "en-GB"),
                ),
            maxCharacters = 1200,
            reason = null,
        )

    /** The bytes `POST /mobile/v1/read-aloud/speech` returns. */
    var readAloudSpeech: ByteArray = byteArrayOf(0x49, 0x44, 0x33, 0x04, 0x00)

    /** Content type of a successful speech answer. */
    var readAloudSpeechContentType: String = "audio/mpeg"

    /** When set, answers the next speech requests with this failure instead of audio. */
    var readAloudSpeechFailure: ((page.nostos.shared.protocol.ReadAloudSpeechRequest) -> FakeResponse?)? = null

    /** The speech bodies received, in order. */
    val readAloudSpeechRequests: MutableList<page.nostos.shared.protocol.ReadAloudSpeechRequest> = mutableListOf()

    /** The status `GET /mobile/v1/books/{text}/sync/{audio}/status` answers. */
    var readAlongStatus: page.nostos.shared.protocol.BookSyncStatusDto =
        page.nostos.shared.protocol.BookSyncStatusDto(
            status = page.nostos.shared.protocol.BookSyncStatus.NOT_STARTED,
            sttAvailable = true,
        )

    /** The status `POST .../prepare` answers when it succeeds. */
    var readAlongPreparedStatus: page.nostos.shared.protocol.BookSyncStatusDto =
        page.nostos.shared.protocol.BookSyncStatusDto(
            status = page.nostos.shared.protocol.BookSyncStatus.QUEUED,
            sttAvailable = true,
            totalChunks = 4,
        )

    /** HTTP status of a successful prepare answer (202 accepted, 200 already ready). */
    var readAlongPrepareStatus: Int = 202

    /** The map `GET .../map` answers, or null for 404. */
    var readAlongMap: page.nostos.shared.protocol.SyncMapDocumentDto? = null

    /** The strong ETag of [readAlongMap], quoted on the wire. */
    var readAlongMapEtag: String = "sync-map-etag-1"

    /** When set, answers status requests with this failure instead. */
    var readAlongStatusFailure: (() -> FakeResponse?)? = null

    /** When set, answers prepare requests with this failure instead. */
    var readAlongPrepareFailure: ((page.nostos.shared.protocol.PrepareBookSyncRequest) -> FakeResponse?)? = null

    /** When set, answers map requests with this failure instead. */
    var readAlongMapFailure: (() -> FakeResponse?)? = null

    /** The prepare bodies received, in order. */
    val readAlongPrepareRequests: MutableList<FakeReadAlongPrepare> = mutableListOf()

    /** The answer `POST .../alignment/locate-audio` returns. */
    var readAlongLocateAudio: LocateAudioResponse = LocateAudioResponse(located = true)

    /** The answer `POST .../alignment/locate-text` returns. */
    var readAlongLocateText: LocateTextResponse = LocateTextResponse(located = false)

    /** When set, answers locate-audio requests with this failure instead. */
    var readAlongLocateAudioFailure: ((LocateAudioRequest) -> FakeResponse?)? = null

    /** When set, answers locate-text requests with this failure instead. */
    var readAlongLocateTextFailure: ((LocateTextRequest) -> FakeResponse?)? = null

    /** The locate-audio bodies received, in order. */
    val readAlongLocateAudioRequests: MutableList<FakeReadAlongLocateAudio> = mutableListOf()

    /** The locate-text bodies received, in order. */
    val readAlongLocateTextRequests: MutableList<FakeReadAlongLocateText> = mutableListOf()

    /** When true, the ISBN lookup route answers 503 as when the upstream services fail. */
    var isbnLookupUnavailable: Boolean = false

    /** The opaque account id `/mobile/v1/account` answers for this server. */
    var accountId: String = "account-1"

    /** The profile parts a server with accounts sends beside the id. */
    var accountName: String? = null
    var accountEmail: String? = null
    var accountPlan: String? = null

    /** The next connection cut to inject, if any. */
    var cut: Cut? = null

    /** Number of times the transport was called. */
    var requestCount: Int = 0
        private set

    /** Requests in order, for assertions. */
    val requestLog = mutableListOf<FakeRequest>()

    /** Responses in the same order as [requestLog], for status assertions. */
    val responseLog = mutableListOf<FakeResponse>()

    /** Optional hook run before a request is handled; it may suspend (for concurrency tests). */
    var beforeHandle: (suspend (FakeRequest) -> Unit)? = null

    /** Optional hook run after a request changed state, before the answer is returned. */
    var afterHandle: ((FakeRequest) -> Unit)? = null

    /** Optional hook that answers a request with an error instead of the normal route. */
    var forcedError: ((FakeRequest) -> FakeResponse?)? = null

    private data class FakePairing(
        val deviceName: String,
        val publicKey: String,
        val code: String,
        val expiresAt: Long,
        var approved: Boolean = false,
        var token: String? = null,
    )

    init {
        reset()
    }

    fun reset() {
        books.clear()
        files.clear()
        trackFiles.clear()
        covers.clear()
        progress.clear()
        collections.clear()
        topics.clear()
        topicTombstones.clear()
        topicKinds.clear()
        topicKinds.addAll(defaultTopicKinds())
        notes.clear()
        noteTombstones.clear()
        pairings.clear()
        tokens.clear()
        readingList.clear()
        writings.clear()
        writingNotes.clear()
        uploads.clear()
        isbnMetadata.clear()
        discoverPreferences = DiscoverPreferencesDto()
        discoverDismissedKeys.clear()
        discoverOverride = null
        discoverSpotlight = null
        discoverTable = emptyList()
        discoverSections = emptyList()
        discoverProgress = null
        discoverBooks.clear()
        discoverCopies = emptyList()
        discoverImports.clear()
        discoverCollections = emptyList()
        discoverLibraryBookCount = 0
        discoverUsingLibrarySignals = true
        isbnLookupUnavailable = false
        libraryVersion = 0
        fileVersionCounter = 0
        tokenCounter = 0
        requestCount = 0
        requestLog.clear()
        responseLog.clear()
        readAloudSpeechRequests.clear()
        readAlongPrepareRequests.clear()
        readAlongLocateAudioRequests.clear()
        readAlongLocateTextRequests.clear()
        readAlongStatusFailure = null
        readAlongPrepareFailure = null
        readAlongMapFailure = null
        readAlongLocateAudioFailure = null
        readAlongLocateTextFailure = null
    }

    fun resetRequestLog() {
        requestCount = 0
        requestLog.clear()
        responseLog.clear()
        cut = null
        beforeHandle = null
        afterHandle = null
        forcedError = null
    }

    fun libraryRevision(): String = "rev-$libraryVersion"

    private fun touchLibrary() {
        libraryVersion += 1
    }

    private fun now(): Long = (clock.nowMillis() / 1000L) * 1000L

    // ---- seed helpers -------------------------------------------------------

    fun addBook(book: FakeBook): FakeBook {
        books[book.id] = book
        touchLibrary()
        return book
    }

    fun addCollection(collection: FakeCollection): FakeCollection {
        collections[collection.id] = collection
        touchLibrary()
        return collection
    }

    fun addTopic(topic: FakeTopic): FakeTopic {
        topics[topic.id] = topic
        return topic
    }

    fun addNote(note: FakeNote): FakeNote {
        notes[note.id] = note
        return note
    }

    fun setBookFile(
        bookId: String,
        bytes: ByteArray,
        fileName: String = "book.epub",
    ) {
        val book = books.getValue(bookId)
        fileVersionCounter += 1
        val version = "f$fileVersionCounter"
        book.hasFile = true
        book.format = if (fileName.endsWith(".pdf", ignoreCase = true)) "pdf" else "epub"
        files[bookId] = FakeFile(bytes, version, if (book.format == "pdf") "application/pdf" else "application/epub+zip")
        touchLibrary()
    }

    fun setTrack(
        bookId: String,
        index: Int,
        bytes: ByteArray,
    ) {
        trackFiles[bookId to index] = bytes
        touchLibrary()
    }

    fun setCover(
        bookId: String,
        bytes: ByteArray,
    ) {
        val book = books.getValue(bookId)
        covers[bookId] = bytes
        book.coverVersion = "c-${bytes.size}-${bytes.contentHashCode().toUInt()}"
        touchLibrary()
    }

    fun setServerProgress(
        bookId: String,
        locator: String,
        percent: Int,
        lastReadAt: Long,
        readingStatus: String = "reading",
        positionSeconds: Double? = null,
        playbackRate: Double? = null,
    ) {
        val record =
            progress.getOrPut(bookId) { FakeProgress() }.also {
                it.locator = if (readingStatus == "unread") null else locator.ifEmpty { null }
                it.percent = if (readingStatus == "unread") 0 else percent.coerceIn(0, 100)
                it.lastReadAt = if (readingStatus == "unread") null else lastReadAt
                it.positionSeconds = if (readingStatus == "unread") null else positionSeconds
                it.playbackRate = if (readingStatus == "unread") null else playbackRate
                it.finishedAt =
                    when (readingStatus) {
                        "finished" -> lastReadAt
                        "reading" -> null
                        else -> null
                    }
            }
        if (record.lastReadAt == null) progress.remove(bookId)
        touchLibrary()
    }

    fun deleteBook(bookId: String) {
        books.remove(bookId)
        files.remove(bookId)
        trackFiles.keys.filter { it.first == bookId }.forEach { trackFiles.remove(it) }
        covers.remove(bookId)
        progress.remove(bookId)
        val noteIds = notes.values.filter { it.bookId == bookId }.map { it.id }
        val deletedAt = now()
        for (noteId in noteIds) {
            notes.remove(noteId)
            noteTombstones[noteId] = FakeNoteTombstone(noteId, bookId, deletedAt)
        }
        touchLibrary()
    }

    // ---- snapshots for assertions ------------------------------------------

    fun bookIds(): Set<String> = books.keys.toSet()

    fun booksSnapshot(): List<FakeBook> = books.values.toList()

    fun notesSnapshot(): List<FakeNote> = notes.values.toList()

    fun noteTombstonesSnapshot(): List<FakeNoteTombstone> = noteTombstones.values.toList()

    fun topicsSnapshot(): List<FakeTopic> = topics.values.toList()

    fun topicTombstonesSnapshot(): List<FakeTopicTombstone> = topicTombstones.values.toList()

    fun topicKindsSnapshot(): List<FakeTopicKind> = topicKinds.toList()

    fun collectionsSnapshot(): List<FakeCollection> = collections.values.toList()

    fun progressOf(bookId: String): FakeProgress? = progress[bookId]

    fun fileOf(bookId: String): FakeFile? = files[bookId]

    fun coverOf(bookId: String): ByteArray? = covers[bookId]

    fun readingListSnapshot(): List<FakeReadingListEntry> = readingList.values.toList()

    fun uploadSnapshot(uploadId: String): FakeUploadSession? = uploads[uploadId]

    fun addIsbnMetadata(
        isbn: String,
        metadata: IsbnLookupResponse,
    ) {
        val key = isbnLookupKey(isbn) ?: error("Invalid ISBN: $isbn")
        isbnMetadata[key] = metadata
    }

    fun addReadingListEntry(entry: FakeReadingListEntry): FakeReadingListEntry {
        readingList[entry.id] = entry
        return entry
    }

    fun addWriting(writing: FakeWriting): FakeWriting {
        writings[writing.id] = writing
        return writing
    }

    fun writingsSnapshot(): List<FakeWriting> = writings.values.toList()

    fun removeWriting(id: String): Boolean {
        writingNotes.remove(id)
        return writings.remove(id) != null
    }

    fun keptNotesSnapshot(writingId: String): Map<String, Long> = writingNotes[writingId].orEmpty().toMap()

    fun addKeptNote(
        writingId: String,
        noteId: String,
        addedAt: Long = now(),
    ) {
        writingNotes.getOrPut(writingId) { linkedMapOf() }[noteId] = addedAt
    }

    fun revision(): String = libraryRevision()

    // ---- pairing helpers ---------------------------------------------------

    fun approvePairing(pairId: String): String {
        val pairing = pairings.getValue(pairId)
        val token = issueToken()
        pairing.approved = true
        pairing.token = token
        return token
    }

    /** Makes an issued token invalid, like revoking the device in Nostos. */
    fun revokeToken(token: String) {
        tokens.remove(token)
    }

    /** Issues a valid mobile device token directly, for tests that skip pairing. */
    fun issueToken(): String {
        val token = "fake-token-${++tokenCounter}"
        tokens += token
        return token
    }

    // ---- Ktor mock transport ----------------------------------------------

    fun createEngine(): HttpClientEngine =
        MockEngine { request ->
            handleMock(this, request)
        }

    private suspend fun handleMock(
        scope: MockRequestHandleScope,
        request: HttpRequestData,
    ): io.ktor.client.request.HttpResponseData {
        val index = nextRequestIndex()
        val activeCut = cut
        val cutKind =
            if (activeCut != null && activeCut.index == index) {
                cut = null
                activeCut.kind
            } else {
                null
            }
        if (cutKind == CutKind.BeforeRequest) {
            throw IOException("cut before request $index")
        }
        val headerMap = request.headers.entries().associate { it.key.lowercase() to it.value.first() }
        val bodyContentType =
            request.body.contentType
                ?.toString()
                ?.substringBefore(';')
                ?.trim()
        val fakeRequest =
            FakeRequest(
                method = request.method.value,
                path = request.url.encodedPath,
                query =
                    request.url.parameters
                        .entries()
                        .associate { it.key to it.value.first() },
                headers =
                    if (bodyContentType != null && "content-type" !in headerMap) {
                        headerMap + ("content-type" to bodyContentType)
                    } else {
                        headerMap
                    },
                body = request.body.toByteArray(),
            )
        beforeHandle?.invoke(fakeRequest)
        val forced = forcedError?.invoke(fakeRequest)
        val response = forced ?: handle(fakeRequest)
        requestLog += fakeRequest
        responseLog += response
        afterHandle?.invoke(fakeRequest)
        if (cutKind == CutKind.AfterSave) {
            throw IOException("cut after save $index")
        }
        val status = HttpStatusCode.fromValue(response.status)
        val headers =
            Headers.build {
                response.headers.forEach { (name, value) -> append(name, value) }
            }
        if (cutKind == CutKind.MiddleOfBody && response.body.isNotEmpty()) {
            val half = response.body.copyOfRange(0, maxOf(1, response.body.size / 2))
            val channel = CutBodyChannel(half, IOException("cut in the middle of body $index"))
            return scope.respond(channel, status, headers)
        }
        return scope.respond(response.body, status, headers)
    }

    private fun nextRequestIndex(): Int = requestCount++

    // ---- routing -----------------------------------------------------------

    fun handle(request: FakeRequest): FakeResponse {
        val path = request.path
        val method = request.method
        if (method == "GET" && path == "/mobile/v1/capabilities") {
            return json(
                200,
                CapabilitiesResponse(
                    protocol = "1",
                    serverVersion = capabilitiesServerVersion,
                    features = capabilitiesFeatures,
                ),
                CapabilitiesResponse.serializer(),
            )
        }
        if (method == "POST" && path == "/mobile/v1/pair/start") {
            return pairStart(request)
        }
        if (method == "GET" && path.startsWith("/mobile/v1/pair/")) {
            return pairPoll(path.substringAfterLast('/'))
        }
        if (!isKnownRoute(method, path)) return FakeResponse(404)
        if (!isAuthorized(request)) {
            return errorJson(401, "missing or invalid token")
        }
        return when {
            method == "GET" && path == "/mobile/v1/account" -> {
                json(200, AccountResponse(accountId, accountName, accountEmail, accountPlan), AccountResponse.serializer())
            }

            method == "GET" && path == "/mobile/v1/library/revision" -> {
                json(200, LibraryRevisionResponse(libraryRevision()), LibraryRevisionResponse.serializer())
            }

            method == "GET" && path == "/mobile/v1/library" -> {
                libraryPage(request)
            }

            method == "GET" && path == "/mobile/v1/collections" -> {
                collectionsResponse(request)
            }

            method == "POST" && path == "/mobile/v1/topics/sync" -> {
                topicsSync(request)
            }

            method == "PUT" && path == "/mobile/v1/topics/kind" -> {
                setTopicsKindRoute(request)
            }

            method == "PUT" && path.matches(Regex("/mobile/v1/topics/[^/]+/description")) -> {
                setTopicDescriptionRoute(request, path.removePrefix("/mobile/v1/topics/").substringBefore("/description"))
            }

            method == "PUT" && path.matches(Regex("/mobile/v1/topics/[^/]+")) -> {
                renameTopicRoute(request, path.removePrefix("/mobile/v1/topics/"))
            }

            method == "POST" && path.matches(Regex("/mobile/v1/topics/[^/]+/merge")) -> {
                mergeTopicRoute(request, path.removePrefix("/mobile/v1/topics/").substringBefore("/merge"))
            }

            method == "DELETE" && path.matches(Regex("/mobile/v1/topics/[^/]+")) -> {
                deleteTopicRoute(path.removePrefix("/mobile/v1/topics/"))
            }

            method == "POST" && path == "/mobile/v1/topic-kinds" -> {
                createTopicKindRoute(request)
            }

            method == "PUT" && path == "/mobile/v1/topic-kinds/order" -> {
                reorderTopicKindsRoute(request)
            }

            method == "PUT" && path.matches(Regex("/mobile/v1/topic-kinds/[^/]+")) -> {
                updateTopicKindRoute(request, path.removePrefix("/mobile/v1/topic-kinds/"))
            }

            method == "DELETE" && path.matches(Regex("/mobile/v1/topic-kinds/[^/]+")) -> {
                deleteTopicKindRoute(path.removePrefix("/mobile/v1/topic-kinds/"))
            }

            method == "POST" && path == "/mobile/v1/annotations/sync" -> {
                annotationsSync(request)
            }

            method == "POST" && path == "/mobile/v1/progress/sync" -> {
                progressSync(request)
            }

            method == "GET" && path == "/mobile/v1/writings" -> {
                writingList()
            }

            method == "POST" && path == "/mobile/v1/writings" -> {
                writingCreate(request)
            }

            method == "GET" && path.matches(Regex("/mobile/v1/writings/[^/]+/notes")) -> {
                writingNotesList(writingIdFromNotesPath(path))
            }

            method == "POST" && path.matches(Regex("/mobile/v1/writings/[^/]+/notes")) -> {
                writingAttachNote(request, writingIdFromNotesPath(path))
            }

            method == "DELETE" && path.matches(Regex("/mobile/v1/writings/[^/]+/notes/[^/]+")) -> {
                writingDetachNote(path)
            }

            method == "GET" && path.matches(Regex("/mobile/v1/writings/[^/]+")) -> {
                writingGet(path.substringAfterLast('/'))
            }

            method == "GET" && path == "/mobile/v1/read-aloud/status" -> {
                json(
                    200,
                    readAloudStatus,
                    page.nostos.shared.protocol.ReadAloudStatusDto
                        .serializer(),
                )
            }

            method == "POST" && path == "/mobile/v1/read-aloud/speech" -> {
                readAloudSpeechRoute(request)
            }

            method == "GET" && path.matches(Regex("/mobile/v1/books/[^/]+/sync/[^/]+/status")) -> {
                readAlongStatusRoute(path)
            }

            method == "POST" && path.matches(Regex("/mobile/v1/books/[^/]+/sync/[^/]+/prepare")) -> {
                readAlongPrepareRoute(request, path)
            }

            method == "GET" && path.matches(Regex("/mobile/v1/books/[^/]+/sync/[^/]+/map")) -> {
                readAlongMapRoute(request, path)
            }

            method == "POST" && path.matches(Regex("/mobile/v1/books/[^/]+/alignment/locate-audio")) -> {
                readAlongLocateAudioRoute(request, path)
            }

            method == "POST" && path.matches(Regex("/mobile/v1/books/[^/]+/alignment/locate-text")) -> {
                readAlongLocateTextRoute(request, path)
            }

            method == "GET" && path == "/mobile/v1/discover" -> {
                discoverGet(request)
            }

            method == "GET" && path == "/mobile/v1/discover/book" -> {
                discoverBooks[request.query["title"]]
                    ?.let { json(200, it, DiscoverBookDto.serializer()) }
                    ?: FakeResponse(404)
            }

            method == "GET" && path == "/mobile/v1/discover/copies" -> {
                json(200, DiscoverCopiesDto(discoverCopies), DiscoverCopiesDto.serializer())
            }

            method == "POST" && path == "/mobile/v1/discover/copies/import" -> {
                decode(request, DiscoverImportRequest.serializer())?.let { discoverImports += it }
                FakeResponse(202)
            }

            method == "POST" && path == "/mobile/v1/discover/restore" -> {
                decode(request, DiscoverDismissRequest.serializer())?.let { discoverDismissedKeys -= it.key }
                FakeResponse(204)
            }

            method == "PUT" && path == "/mobile/v1/discover/preferences" -> {
                discoverUpdatePreferences(request)
            }

            method == "POST" && path == "/mobile/v1/discover/dismiss" -> {
                discoverDismiss(request)
            }

            method == "POST" && path == "/mobile/v1/discover/reset" -> {
                discoverReset()
            }

            method == "GET" && path == "/mobile/v1/reading-list" -> {
                readingListGet()
            }

            method == "POST" && path == "/mobile/v1/reading-list" -> {
                readingListCreate(request)
            }

            method == "PUT" && path == "/mobile/v1/reading-list/order" -> {
                readingListOrder(request)
            }

            method == "PUT" && path.matches(Regex("/mobile/v1/reading-list/[^/]+/link")) -> {
                readingListLinkRoute(request, path.removePrefix("/mobile/v1/reading-list/").substringBefore("/link"))
            }

            method == "POST" && path.matches(Regex("/mobile/v1/reading-list/[^/]+/acquired")) -> {
                readingListAcquiredRoute(request, path.removePrefix("/mobile/v1/reading-list/").substringBefore("/acquired"))
            }

            method == "PATCH" && path.matches(Regex("/mobile/v1/reading-list/[^/]+")) -> {
                readingListPatch(request, path.substringAfterLast('/'))
            }

            method == "DELETE" && path.matches(Regex("/mobile/v1/reading-list/[^/]+")) -> {
                readingListDelete(path.substringAfterLast('/'))
            }

            method == "GET" && path.matches(Regex("/mobile/v1/books/lookup/[^/]+")) -> {
                isbnLookupRoute(path.substringAfterLast('/'))
            }

            method == "POST" && path == "/mobile/v1/books" -> {
                createBook(request)
            }

            method == "POST" && path.matches(Regex("/mobile/v1/books/[^/]+/file/uploads")) -> {
                uploadCreate(request, path)
            }

            method == "GET" && path.matches(Regex("/mobile/v1/books/[^/]+/file/uploads/[^/]+")) -> {
                uploadStatus(path)
            }

            method == "PATCH" && path.matches(Regex("/mobile/v1/books/[^/]+/file/uploads/[^/]+")) -> {
                uploadAppend(request, path)
            }

            method == "POST" && path.matches(Regex("/mobile/v1/books/[^/]+/file/uploads/[^/]+/complete")) -> {
                uploadComplete(path)
            }

            method == "DELETE" && path.matches(Regex("/mobile/v1/books/[^/]+/file/uploads/[^/]+")) -> {
                uploadDelete(path)
            }

            method == "GET" && path.matches(Regex("/mobile/v1/books/[^/]+/file")) -> {
                bookFile(request, path)
            }

            method == "GET" && path.matches(Regex("/mobile/v1/books/[^/]+/tracks/\\d+")) -> {
                audioTrack(request, path)
            }

            method == "GET" && path.matches(Regex("/mobile/v1/books/[^/]+/cover")) -> {
                bookCover(path)
            }

            method == "PATCH" && path.matches(Regex("/mobile/v1/books/[^/]+")) -> {
                editBookRoute(request, path)
            }

            method == "DELETE" && path.matches(Regex("/mobile/v1/books/[^/]+")) -> {
                deleteBookRoute(path)
            }

            method == "PUT" && path.matches(Regex("/mobile/v1/books/[^/]+/cover")) -> {
                putCoverRoute(request, path)
            }

            method == "DELETE" && path.matches(Regex("/mobile/v1/books/[^/]+/cover")) -> {
                deleteCoverRoute(path)
            }

            method == "POST" && path == "/mobile/v1/collections" -> {
                createCollectionRoute(request)
            }

            method == "PUT" && path.matches(Regex("/mobile/v1/collections/[^/]+")) -> {
                updateCollectionRoute(request, path.substringAfterLast('/'))
            }

            method == "DELETE" && path.matches(Regex("/mobile/v1/collections/[^/]+")) -> {
                deleteCollectionRoute(path.substringAfterLast('/'))
            }

            method == "POST" && path.matches(Regex("/mobile/v1/books/[^/]+/work/link")) -> {
                linkWorkRoute(request, bookIdFromPath(path))
            }

            method == "POST" && path.matches(Regex("/mobile/v1/books/[^/]+/work/unlink")) -> {
                unlinkWorkRoute(bookIdFromPath(path))
            }

            method == "GET" && path.matches(Regex("/mobile/v1/books/[^/]+/work/suggestions")) -> {
                workSuggestionsRoute(bookIdFromPath(path))
            }

            else -> {
                FakeResponse(404)
            }
        }
    }

    // ---- discover ----------------------------------------------------------

    private fun discoverGet(request: FakeRequest): FakeResponse {
        val seed = request.query["seed"]?.toIntOrNull() ?: 0
        val override = discoverOverride?.invoke(seed)
        if (override != null) {
            return json(200, override, DiscoverResponseDto.serializer())
        }
        val dismissed = discoverDismissedKeys.toSet()
        val spotlight = discoverSpotlight?.takeIf { it.key !in dismissed }
        val table = discoverTable.filter { it.key !in dismissed }
        val response =
            DiscoverResponseDto(
                preferences = discoverPreferences,
                mood = "all",
                libraryBookCount = discoverLibraryBookCount,
                usingLibrarySignals = discoverUsingLibrarySignals,
                spotlight = spotlight,
                table = table,
                collections = discoverCollections,
                sections =
                    discoverSections.map { section ->
                        section.copy(picks = section.picks.filter { it.key !in dismissed })
                    },
                progress = discoverProgress,
            )
        return json(200, response, DiscoverResponseDto.serializer())
    }

    private fun discoverUpdatePreferences(request: FakeRequest): FakeResponse {
        val body =
            decode(request, UpdateDiscoverPreferencesRequest.serializer())
                ?: return errorJson(400, "request body is required")
        val current = discoverPreferences
        discoverPreferences =
            current.copy(
                useLibrary = body.useLibrary ?: current.useLibrary,
                useNotes = body.useNotes ?: current.useNotes,
                includeShelves = body.includeShelves ?: current.includeShelves,
                instantOnly = body.instantOnly ?: current.instantOnly,
                includeAudio = body.includeAudio ?: current.includeAudio,
                excludedCollectionIds =
                    body.excludedCollectionIds ?: current.excludedCollectionIds,
            )
        return json(200, discoverPreferences, DiscoverPreferencesDto.serializer())
    }

    private fun discoverDismiss(request: FakeRequest): FakeResponse {
        val body =
            decode(request, DiscoverDismissRequest.serializer())
                ?: return errorJson(400, "request body is required")
        val key = body.key.trim()
        if (key.isEmpty()) return errorJson(400, "key is required")
        if (key !in discoverDismissedKeys) {
            discoverDismissedKeys += key
            discoverPreferences =
                discoverPreferences.copy(dismissedCount = discoverPreferences.dismissedCount + 1)
        }
        return FakeResponse(204)
    }

    private fun discoverReset(): FakeResponse {
        discoverDismissedKeys.clear()
        discoverPreferences = DiscoverPreferencesDto()
        return json(200, discoverPreferences, DiscoverPreferencesDto.serializer())
    }

    // ---- writings ----------------------------------------------------------

    private fun writingIdFromNotesPath(path: String): String = path.removePrefix("/mobile/v1/writings/").substringBefore("/notes")

    private fun writingDto(writing: FakeWriting): WritingDto =
        WritingDto(
            id = writing.id,
            name = writing.name,
            type = writing.type,
            parentId = writing.parentId,
            updatedAt = IsoTime.formatUtc(writing.updatedAt),
        )

    private fun writingContentDto(writing: FakeWriting): WritingContentDto =
        WritingContentDto(
            id = writing.id,
            name = writing.name,
            type = writing.type,
            parentId = writing.parentId,
            content = writing.content,
            updatedAt = IsoTime.formatUtc(writing.updatedAt),
        )

    private fun writingNoteDto(
        noteId: String,
        addedAt: Long,
    ): WritingNoteDto? {
        val note = notes[noteId] ?: return null
        val book = books[note.bookId]
        return WritingNoteDto(
            id = note.id,
            bookId = note.bookId,
            bookTitle = book?.title,
            content = note.content,
            selectedText = note.selectedText,
            cfiRange = note.cfiRange,
            createdAt = IsoTime.formatUtc(note.createdAt),
            addedAt = IsoTime.formatUtc(addedAt),
            sourceAnchorKind = note.sourceAnchorKind,
            sourceAnchorValue = note.sourceAnchorValue,
            anchorVerified = note.anchorVerified,
            kind = note.kind,
            passageTitle = note.passageTitle,
            passageEnd = note.passageEnd,
            passageWordCount = null,
            bookAuthor = book?.author,
            anchorNeedsRepin = false,
        )
    }

    private fun writingList(): FakeResponse =
        json(
            200,
            WritingsResponse(writings.values.map(::writingDto)),
            WritingsResponse.serializer(),
        )

    private fun writingGet(id: String): FakeResponse {
        val writing = writings[id] ?: return errorJson(404, "writing not found")
        return json(200, writingContentDto(writing), WritingContentDto.serializer())
    }

    private fun writingCreate(request: FakeRequest): FakeResponse {
        val body =
            decode(request, CreateWritingRequest.serializer())
                ?: return errorJson(400, "request body is required")
        val id =
            if (body.id != null) {
                normalizeGuidOrNull(body.id) ?: return errorJson(400, "invalid writing id")
            } else {
                java.util.UUID
                    .randomUUID()
                    .toString()
                    .lowercase(Locale.ROOT)
            }
        writings[id]?.let { existing ->
            return json(200, writingDto(existing), WritingDto.serializer())
        }
        val name = body.name.trim()
        if (name.isEmpty()) return errorJson(400, "name is required")
        val type = body.type.trim()
        if (type != "Folder" && type != "Document") return errorJson(400, "Invalid type")
        val parentId =
            body.parentId?.let { raw ->
                val parent = normalizeGuidOrNull(raw) ?: return errorJson(400, "invalid parent")
                if (writings[parent]?.type != "Folder") return errorJson(400, "parent folder not found")
                parent
            }
        val writing =
            FakeWriting(
                id = id,
                name = name,
                type = type,
                parentId = parentId,
                updatedAt = now(),
            )
        writings[id] = writing
        touchLibrary()
        return json(201, writingDto(writing), WritingDto.serializer())
    }

    private fun writingNotesList(writingId: String): FakeResponse {
        if (!writings.containsKey(writingId)) return errorJson(404, "writing not found")
        val links = writingNotes[writingId].orEmpty()
        val list =
            links.entries
                .sortedWith(compareBy<Map.Entry<String, Long>> { it.value }.thenBy { it.key })
                .mapNotNull { (noteId, addedAt) -> writingNoteDto(noteId, addedAt) }
        return json(200, list, ListSerializer(WritingNoteDto.serializer()))
    }

    private fun writingAttachNote(
        request: FakeRequest,
        writingId: String,
    ): FakeResponse {
        val body = decode(request, AddWritingNoteRequest.serializer())
        val noteId = body?.noteId?.trim().orEmpty()
        if (noteId.isEmpty()) return errorJson(400, "note_id is required")
        val writing = writings[writingId] ?: return errorJson(404, "writing not found")
        if (writing.type == "Folder") return errorJson(400, "Cannot keep notes on a folder.")
        if (!notes.containsKey(noteId)) return errorJson(404, "note not found")
        val links = writingNotes.getOrPut(writingId) { linkedMapOf() }
        val existing = links[noteId]
        if (existing != null) {
            val dto = writingNoteDto(noteId, existing) ?: return errorJson(404, "note not found")
            return json(200, dto, WritingNoteDto.serializer())
        }
        val addedAt = now()
        links[noteId] = addedAt
        touchLibrary()
        val dto = writingNoteDto(noteId, addedAt) ?: return errorJson(404, "note not found")
        return json(201, dto, WritingNoteDto.serializer())
    }

    private fun writingDetachNote(path: String): FakeResponse {
        val rest = path.removePrefix("/mobile/v1/writings/")
        val rawWriting = rest.substringBefore("/notes/")
        val rawNote = rest.substringAfter("/notes/")
        val writingId = normalizeGuidOrNull(rawWriting) ?: return errorJson(400, "invalid writing id")
        val noteId = normalizeGuidOrNull(rawNote) ?: return errorJson(400, "invalid note id")
        if (!writings.containsKey(writingId)) return errorJson(404, "writing not found")
        val links = writingNotes[writingId]
        if (links != null && links.remove(noteId) != null) touchLibrary()
        return FakeResponse(204)
    }

    private fun isKnownRoute(
        method: String,
        path: String,
    ): Boolean =
        (
            method == "GET" &&
                (
                    path == "/mobile/v1/account" ||
                        path == "/mobile/v1/library/revision" ||
                        path == "/mobile/v1/library" ||
                        path == "/mobile/v1/collections" ||
                        path == "/mobile/v1/reading-list" ||
                        path == "/mobile/v1/discover" ||
                        path == "/mobile/v1/discover/book" ||
                        path == "/mobile/v1/discover/copies" ||
                        path == "/mobile/v1/writings" ||
                        path.matches(Regex("/mobile/v1/writings/[^/]+")) ||
                        path.matches(Regex("/mobile/v1/writings/[^/]+/notes")) ||
                        path == "/mobile/v1/read-aloud/status" ||
                        path.matches(Regex("/mobile/v1/books/[^/]+/sync/[^/]+/status")) ||
                        path.matches(Regex("/mobile/v1/books/[^/]+/sync/[^/]+/map")) ||
                        path.matches(Regex("/mobile/v1/books/lookup/[^/]+")) ||
                        path.matches(Regex("/mobile/v1/books/[^/]+/file")) ||
                        path.matches(Regex("/mobile/v1/books/[^/]+/tracks/\\d+")) ||
                        path.matches(Regex("/mobile/v1/books/[^/]+/file/uploads/[^/]+")) ||
                        path.matches(Regex("/mobile/v1/books/[^/]+/cover")) ||
                        path.matches(Regex("/mobile/v1/books/[^/]+/work/suggestions"))
                )
        ) ||
            (
                method == "POST" &&
                    (
                        path == "/mobile/v1/topics/sync" ||
                            path == "/mobile/v1/writings" ||
                            path.matches(Regex("/mobile/v1/writings/[^/]+/notes")) ||
                            path.matches(Regex("/mobile/v1/topics/[^/]+/merge")) ||
                            path.matches(Regex("/mobile/v1/reading-list/[^/]+/acquired")) ||
                            path == "/mobile/v1/topic-kinds" ||
                            path == "/mobile/v1/annotations/sync" ||
                            path == "/mobile/v1/progress/sync" ||
                            path == "/mobile/v1/read-aloud/speech" ||
                            path.matches(Regex("/mobile/v1/books/[^/]+/sync/[^/]+/prepare")) ||
                            path.matches(Regex("/mobile/v1/books/[^/]+/alignment/locate-audio")) ||
                            path.matches(Regex("/mobile/v1/books/[^/]+/alignment/locate-text")) ||
                            path == "/mobile/v1/reading-list" ||
                            path == "/mobile/v1/discover/dismiss" ||
                            path == "/mobile/v1/discover/restore" ||
                            path == "/mobile/v1/discover/copies/import" ||
                            path == "/mobile/v1/discover/reset" ||
                            path == "/mobile/v1/books" ||
                            path == "/mobile/v1/collections" ||
                            path.matches(Regex("/mobile/v1/books/[^/]+/file/uploads")) ||
                            path.matches(Regex("/mobile/v1/books/[^/]+/file/uploads/[^/]+/complete")) ||
                            path.matches(Regex("/mobile/v1/books/[^/]+/work/link")) ||
                            path.matches(Regex("/mobile/v1/books/[^/]+/work/unlink"))
                    )
            ) ||
            (
                method == "PUT" &&
                    (
                        path == "/mobile/v1/reading-list/order" ||
                            path == "/mobile/v1/discover/preferences" ||
                            path.matches(Regex("/mobile/v1/reading-list/[^/]+/link")) ||
                            path == "/mobile/v1/topics/kind" ||
                            path.matches(Regex("/mobile/v1/topics/[^/]+/description")) ||
                            path.matches(Regex("/mobile/v1/topics/[^/]+")) ||
                            path == "/mobile/v1/topic-kinds/order" ||
                            path.matches(Regex("/mobile/v1/topic-kinds/[^/]+")) ||
                            path.matches(Regex("/mobile/v1/books/[^/]+/cover")) ||
                            path.matches(Regex("/mobile/v1/collections/[^/]+"))
                    )
            ) ||
            (
                method == "PATCH" &&
                    (
                        path.matches(Regex("/mobile/v1/reading-list/[^/]+")) ||
                            path.matches(Regex("/mobile/v1/books/[^/]+/file/uploads/[^/]+")) ||
                            path.matches(Regex("/mobile/v1/books/[^/]+"))
                    )
            ) ||
            (
                method == "DELETE" &&
                    (
                        path.matches(Regex("/mobile/v1/reading-list/[^/]+")) ||
                            path.matches(Regex("/mobile/v1/writings/[^/]+/notes/[^/]+")) ||
                            path.matches(Regex("/mobile/v1/books/[^/]+/file/uploads/[^/]+")) ||
                            path.matches(Regex("/mobile/v1/books/[^/]+/cover")) ||
                            path.matches(Regex("/mobile/v1/books/[^/]+")) ||
                            path.matches(Regex("/mobile/v1/collections/[^/]+")) ||
                            path.matches(Regex("/mobile/v1/topics/[^/]+")) ||
                            path.matches(Regex("/mobile/v1/topic-kinds/[^/]+"))
                    )
            )

    private fun isAuthorized(request: FakeRequest): Boolean {
        val header = request.header("authorization") ?: return false
        if (!header.startsWith("Bearer ")) return false
        return header.removePrefix("Bearer ") in tokens
    }

    private fun pairStart(request: FakeRequest): FakeResponse {
        val body =
            decode(
                request,
                page.nostos.shared.protocol.PairStartRequest
                    .serializer(),
            ) ?: return errorJson(400, "invalid body")
        val deviceName = body.deviceName.trim()
        if (deviceName.isEmpty() || deviceName.length > 80) {
            return errorJson(400, "device_name must be 1-80 characters")
        }
        val publicKey = body.devicePublicKey.trim()
        if (publicKey.isEmpty() || publicKey.contains(':')) {
            return errorJson(400, "device_pubkey must not contain ':'")
        }
        val pairId = UuidV7.newId(now())
        val code = "CODE${pairings.size + 1}"
        val expiresAt = now() + 600_000L
        pairings[pairId] = FakePairing(deviceName, publicKey, code, expiresAt)
        return json(
            200,
            PairStartResponse(pairId, code, IsoTime.formatUtc(expiresAt)),
            PairStartResponse.serializer(),
        )
    }

    private fun pairPoll(pairId: String): FakeResponse {
        val pairing = pairings[pairId] ?: return errorJson(404, "unknown pairing")
        val response =
            when {
                pairing.approved && pairing.token != null -> {
                    PairPollResponse(status = "approved", token = pairing.token)
                }

                now() >= pairing.expiresAt -> {
                    PairPollResponse(status = "expired")
                }

                else -> {
                    PairPollResponse(status = "pending")
                }
            }
        return json(200, response, PairPollResponse.serializer())
    }

    // ---- library -----------------------------------------------------------

    private fun libraryBookDto(book: FakeBook): LibraryBookDto {
        val record = progress[book.id]
        val status = readingStatusFor(record)
        val file = files[book.id]
        return LibraryBookDto(
            id = book.id,
            workId = book.workId ?: book.id,
            type = book.type,
            title = book.title,
            author = book.author,
            subtitle = book.subtitle,
            series = book.series,
            volume = book.volume,
            language = book.language,
            published = book.published,
            description = book.description,
            format = book.format ?: file?.let { if (it.contentType == "application/pdf") "pdf" else "epub" },
            hasFile = book.hasFile && file != null,
            coverVersion = if (covers.containsKey(book.id)) book.coverVersion else null,
            collectionIds = book.collectionIds,
            rating = book.rating,
            favourite = book.favourite,
            readingStatus = status,
            progressPercent = record?.percent ?: 0,
            location = record?.locator,
            lastReadAt = record?.lastReadAt?.let { IsoTime.formatUtc(it) },
            finishedAt = record?.finishedAt?.let { IsoTime.formatUtc(it) },
            duration = book.duration,
            narrator = book.narrator,
            fileEtag = file?.etag,
            fileSize = file?.bytes?.size?.toLong(),
            fileHash = file?.let { sha256Hex(it.bytes) },
            fileUpdatedAt = file?.version,
            mediaType = book.mediaType ?: "audiobook".takeIf { book.type == "audiobook" },
            durationSeconds = book.durationSeconds,
            tracks = book.tracks.ifEmpty { null },
            chapters = book.chapters.ifEmpty { null },
            pageCount = book.pageCount,
            personalReview = book.personalReview,
            editionRating = book.editionRating,
            editionReview = book.editionReview,
            publisher = book.publisher,
            placeOfPublication = book.placeOfPublication,
            isbn = book.isbn,
            asin = book.asin,
            edition = book.edition,
            editor = book.editor,
            translator = book.translator,
            categories = book.categories,
            firstPublished = book.firstPublished,
            editionDescription = book.editionDescription,
            editionSubtitle = book.editionSubtitle,
        )
    }

    private fun readingStatusFor(record: FakeProgress?): String {
        if (record == null || record.lastReadAt == null) return "unread"
        if (record.finishedAt != null || record.percent >= 100) return "finished"
        if (record.percent > 0 || !record.locator.isNullOrBlank()) return "reading"
        return "unread"
    }

    private fun libraryPage(request: FakeRequest): FakeResponse {
        val limitText = request.query["limit"]
        val limit = limitText?.toIntOrNull() ?: 100
        if (limitText != null && (limit < 1 || limit > 200)) {
            return errorJson(400, "limit must be between 1 and 200")
        }
        val after = request.query["after"]
        val ordered = books.values.sortedBy { it.id }
        val remaining = if (after == null) ordered else ordered.filter { it.id > after }
        val page = remaining.take(limit)
        val next = if (remaining.size > limit) page.last().id else null
        val books = page.map { libraryBookDto(it) }
        val revision = libraryRevision()
        val etag =
            contentEtag(
                serverJson.encodeToString(
                    LibraryPageResponse.serializer(),
                    LibraryPageResponse(revision = "", books = books, next = next),
                ),
            )
        val headers = mapOf("ETag" to etag, "X-Nostos-Revision" to revision)
        if (matchesIfNoneMatch(request.header("if-none-match"), etag)) {
            return FakeResponse(
                status = 304,
                headers = headers + mapOf("Cache-Control" to "no-store"),
            )
        }
        val response = LibraryPageResponse(revision = revision, books = books, next = next)
        return json(200, response, LibraryPageResponse.serializer(), headers)
    }

    private fun collectionsResponse(request: FakeRequest): FakeResponse {
        val list = collections.values.map { CollectionDto(it.id, it.name, it.parentId) }
        val revision = libraryRevision()
        val etag =
            contentEtag(
                serverJson.encodeToString(
                    CollectionsResponse.serializer(),
                    CollectionsResponse(revision = "", collections = list),
                ),
            )
        val headers = mapOf("ETag" to etag, "X-Nostos-Revision" to revision)
        if (matchesIfNoneMatch(request.header("if-none-match"), etag)) {
            return FakeResponse(
                status = 304,
                headers = headers + mapOf("Cache-Control" to "no-store"),
            )
        }
        val response = CollectionsResponse(revision = revision, collections = list)
        return json(200, response, CollectionsResponse.serializer(), headers)
    }

    private fun sha256Hex(bytes: ByteArray): String =
        java.security.MessageDigest
            .getInstance("SHA-256")
            .digest(bytes)
            .joinToString("") { "%02x".format(it) }

    private fun contentEtag(content: String): String {
        val digest =
            java.security.MessageDigest
                .getInstance("SHA-256")
                .digest(content.toByteArray())
        val tag =
            java.util.Base64
                .getUrlEncoder()
                .withoutPadding()
                .encodeToString(digest)
        return "\"$tag\""
    }

    private fun matchesIfNoneMatch(
        header: String?,
        etag: String,
    ): Boolean {
        if (header.isNullOrBlank()) return false
        return header.split(',').any { candidate ->
            val value = candidate.trim()
            value == "*" || value == etag
        }
    }

    // ---- topics ------------------------------------------------------------

    private fun topicsSync(request: FakeRequest): FakeResponse {
        val body = decode(request, TopicsSyncRequest.serializer()) ?: return errorJson(400, "invalid body")
        val now = now()
        val remapped = linkedMapOf<String, String>()
        val kindsById = topicKinds.associateBy { it.id }

        for (incoming in body.topicsUpserted.orEmpty()) {
            val incomingGuid = normalizeGuidOrNull(incoming.topicId)
            if (incoming.deleted) {
                var match: FakeTopic? = null
                if (incomingGuid != null) match = topics[incomingGuid]
                if (match == null) {
                    val deletedName = incoming.name.trim()
                    if (deletedName.isNotEmpty()) {
                        val normalized = normalizeTopic(deletedName)
                        match = topics.values.firstOrNull { it.normalizedName == normalized }
                    }
                }
                val deletedId = match?.id ?: incomingGuid
                if (deletedId != null) {
                    val deletedName = match?.name ?: incoming.name.trim().takeIf { it.isNotEmpty() }
                    if (match != null) {
                        topics.remove(match.id)
                        removeTopicFromNotes(match)
                    }
                    topicTombstones[deletedId] = FakeTopicTombstone(deletedId, deletedName, now)
                }
                continue
            }
            val trimmedName = incoming.name.trim()
            if (!isValidTopicName(trimmedName)) continue
            if (incomingGuid != null && topicTombstones.containsKey(incomingGuid)) continue
            val normalized = normalizeTopic(trimmedName)
            val validatedKindId = incoming.kindId?.let { normalizeGuidOrNull(it) }?.takeIf { kindsById.containsKey(it) }
            val kindSource = incoming.kindSource?.takeIf { it in VALID_KIND_SOURCES } ?: "reader"
            val match =
                topics.values.firstOrNull { it.normalizedName == normalized }
                    ?: incomingGuid?.let { topics[it] }
            if (match != null) {
                val canonicalId = match.id
                if (!incoming.topicId.equals(canonicalId, ignoreCase = true)) remapped[incoming.topicId] = canonicalId
                if (match.description.isNullOrBlank() && !incoming.description.isNullOrBlank()) {
                    match.description = incoming.description.trim()
                }
                if (match.kindId == null && validatedKindId != null) {
                    match.kindId = validatedKindId
                    match.kindSource = kindSource
                }
            } else {
                val newId = incomingGuid ?: UuidV7.newId(now)
                val created =
                    FakeTopic(
                        id = newId,
                        name = trimmedName,
                        normalizedName = normalized,
                        description = incoming.description?.trim()?.takeIf { it.isNotEmpty() },
                        kindId = validatedKindId,
                        kindSource = if (validatedKindId != null) kindSource else null,
                    )
                topics[created.id] = created
                if (!incoming.topicId.equals(created.id, ignoreCase = true)) remapped[incoming.topicId] = created.id
            }
        }

        val liveIds = topics.keys.toSet()
        val topicDtos = mutableListOf<TopicDto>()
        topics.values.sortedBy { it.name }.forEach { topic ->
            topicDtos +=
                TopicDto(
                    topicId = topic.id,
                    name = topic.name,
                    normalizedName = topic.normalizedName,
                    description = topic.description,
                    kindId = topic.kindId,
                    kindSource = topic.kindSource,
                    updatedAt = IsoTime.formatUtc(now),
                    deleted = false,
                )
        }
        topicTombstones.values
            .filter { it.id !in liveIds }
            .sortedWith(compareBy({ it.deletedAt }, { it.id }))
            .forEach { tombstone ->
                val name = tombstone.name.orEmpty()
                topicDtos +=
                    TopicDto(
                        topicId = tombstone.id,
                        name = name,
                        normalizedName = normalizeTopic(name),
                        description = null,
                        kindId = null,
                        kindSource = null,
                        updatedAt = IsoTime.formatUtc(tombstone.deletedAt),
                        deleted = true,
                    )
            }
        val kinds =
            topicKinds
                .sortedWith(compareBy({ it.sortOrder }, { it.name }, { it.id }))
                .map {
                    TopicKindDto(
                        kindId = it.id,
                        name = it.name,
                        normalizedName = normalizeTopic(it.name),
                        colorKey = it.colorKey,
                        sortOrder = it.sortOrder,
                    )
                }
        val cursor = IsoTime.formatUtc(now)
        val response = TopicsSyncResponse(kinds, topicDtos, remapped, cursor, cursor)
        return json(200, response, TopicsSyncResponse.serializer())
    }

    private fun topicDto(topic: FakeTopic): TopicDto =
        TopicDto(
            topicId = topic.id,
            name = topic.name,
            normalizedName = topic.normalizedName,
            description = topic.description,
            kindId = topic.kindId,
            kindSource = topic.kindSource,
            updatedAt = IsoTime.formatUtc(now()),
            deleted = false,
        )

    private fun topicKindDto(kind: FakeTopicKind): TopicKindDto =
        TopicKindDto(
            kindId = kind.id,
            name = kind.name,
            normalizedName = normalizeTopic(kind.name),
            colorKey = kind.colorKey,
            sortOrder = kind.sortOrder,
        )

    private fun rewriteNotesLinked(
        topicId: String,
        transform: (String) -> String,
    ) {
        for (note in notes.values) {
            if (topicId !in note.topicIds) continue
            val updated = transform(note.content)
            if (updated != note.content) {
                note.content = updated
                note.updatedAt = now()
            }
        }
    }

    private fun mergeDescriptionsForFake(
        target: String?,
        source: String?,
    ): String? {
        val kept = target?.trim()?.takeIf { it.isNotEmpty() }
        val added = source?.trim()?.takeIf { it.isNotEmpty() }
        val merged =
            when {
                kept == null -> added
                added == null -> kept
                else -> "$kept\n\n$added"
            } ?: return null
        if (merged.length <= 4000) return merged
        var length = 4000
        if (merged[length - 1].isHighSurrogate()) length--
        return merged.substring(0, length).trimEnd()
    }

    private fun mergeTopicInto(
        source: FakeTopic,
        target: FakeTopic,
    ) {
        val sourceName = source.name
        rewriteNotesLinked(source.id) { content ->
            page.nostos.shared.store.TopicReferences
                .rename(content, sourceName, target.name)
        }
        for (note in notes.values) {
            if (source.id in note.topicIds) {
                note.topicIds.remove(source.id)
                note.topicIds.add(target.id)
            }
        }
        target.description = mergeDescriptionsForFake(target.description, source.description)
        if (target.kindId == null && source.kindId != null) {
            target.kindId = source.kindId
            target.kindSource = source.kindSource
        }
        topics.remove(source.id)
        topicTombstones[source.id] = FakeTopicTombstone(source.id, source.name, now())
    }

    private fun renameTopicRoute(
        request: FakeRequest,
        id: String,
    ): FakeResponse {
        if (normalizeGuidOrNull(id) == null) return errorJson(400, "invalid topic id")
        val body = decode(request, TopicRenameRequest.serializer()) ?: return errorJson(400, "invalid body")
        val trimmed = body.name?.trim().orEmpty()
        if (trimmed.isEmpty()) return errorJson(400, "Topic name cannot be empty.")
        if (!isValidTopicName(trimmed)) return errorJson(400, "Invalid topic name.")
        val source = topics[id] ?: return errorJson(404, "topic not found")
        val normalized = normalizeTopic(trimmed)
        val target = topics.values.firstOrNull { it.id != id && it.normalizedName == normalized }
        if (target != null) {
            mergeTopicInto(source, target)
            return json(
                200,
                TopicMutationResponse(topicDto(target), mergedInto = target.id),
                TopicMutationResponse.serializer(),
            )
        }
        val oldName = source.name
        source.name = trimmed
        source.normalizedName = normalized
        rewriteNotesLinked(id) { content ->
            page.nostos.shared.store.TopicReferences
                .rename(content, oldName, trimmed)
        }
        return json(200, TopicMutationResponse(topicDto(source), mergedInto = null), TopicMutationResponse.serializer())
    }

    private fun mergeTopicRoute(
        request: FakeRequest,
        id: String,
    ): FakeResponse {
        if (normalizeGuidOrNull(id) == null) return errorJson(400, "invalid topic id")
        val body = decode(request, TopicMergeRequest.serializer()) ?: return errorJson(400, "invalid body")
        val targetId = normalizeGuidOrNull(body.targetId) ?: return errorJson(400, "target_id is required")
        if (targetId == id) return errorJson(400, "A topic cannot be merged into itself.")
        val source = topics[id] ?: return errorJson(404, "topic not found")
        val target = topics[targetId] ?: return errorJson(404, "topic not found")
        mergeTopicInto(source, target)
        return json(
            200,
            TopicMutationResponse(topicDto(target), mergedInto = target.id),
            TopicMutationResponse.serializer(),
        )
    }

    private fun setTopicDescriptionRoute(
        request: FakeRequest,
        id: String,
    ): FakeResponse {
        if (normalizeGuidOrNull(id) == null) return errorJson(400, "invalid topic id")
        val body = decode(request, TopicDescriptionRequest.serializer()) ?: return errorJson(400, "invalid body")
        val description = body.description?.trim()?.takeIf { it.isNotEmpty() }
        if (description != null && description.length > 4000) {
            return errorJson(400, "A topic's description is at most 4000 characters.")
        }
        val topic = topics[id] ?: return errorJson(404, "topic not found")
        topic.description = description
        return json(200, TopicMutationResponse(topicDto(topic), mergedInto = null), TopicMutationResponse.serializer())
    }

    private fun setTopicsKindRoute(request: FakeRequest): FakeResponse {
        val body = decode(request, SetTopicsKindRequest.serializer()) ?: return errorJson(400, "invalid body")
        val ids = body.topicIds.distinct()
        if (ids.isEmpty()) return errorJson(400, "At least one topic id is required.")
        if (ids.size > 500) return errorJson(400, "At most 500 topics can be updated in a single request.")
        val kindId = body.kindId?.trim()?.takeIf { it.isNotEmpty() }
        if (kindId != null && topicKinds.none { it.id == kindId }) {
            return errorJson(404, "Topic kind not found.")
        }
        val found = ids.mapNotNull { topics[it] }
        if (found.size != ids.size) return errorJson(404, "One or more topics were not found.")
        for (topic in found) {
            topic.kindId = kindId
            topic.kindSource = if (kindId != null) "reader" else null
        }
        return json(
            200,
            TopicsResponse(found.map(::topicDto)),
            TopicsResponse.serializer(),
        )
    }

    private fun deleteTopicRoute(id: String): FakeResponse {
        if (normalizeGuidOrNull(id) == null) return errorJson(400, "invalid topic id")
        val topic = topics[id]
        if (topic != null) {
            val name = topic.name
            rewriteNotesLinked(id) { content ->
                page.nostos.shared.store.TopicReferences
                    .remove(content, name)
            }
            for (note in notes.values) note.topicIds.remove(id)
            topics.remove(id)
            topicTombstones[id] = FakeTopicTombstone(id, name, now())
        }
        return FakeResponse(204)
    }

    private fun isValidKindColor(colorKey: String): Boolean = colorKey.matches(Regex("kind-(?:[1-9]|1[0-2])"))

    private fun createTopicKindRoute(request: FakeRequest): FakeResponse {
        val body = decode(request, CreateTopicKindRequest.serializer()) ?: return errorJson(400, "invalid body")
        val name = body.name.trim()
        if (name.isEmpty()) return errorJson(400, "Topic kind name cannot be empty.")
        if (name.length > 100) return errorJson(400, "Topic kind name is at most 100 characters.")
        val color = body.colorKey.trim()
        if (!isValidKindColor(color)) return errorJson(400, "ColorKey must be one of kind-1 through kind-12.")
        if (topicKinds.size >= 12) return errorJson(422, "At most 12 topic kinds are allowed.")
        val normalized = normalizeTopic(name)
        if (topicKinds.any { normalizeTopic(it.name) == normalized }) {
            return errorJson(409, "A topic kind with this name already exists.")
        }
        if (topicKinds.any { it.colorKey == color }) {
            return errorJson(409, "This color is already used by another topic kind.")
        }
        val kind =
            FakeTopicKind(
                id = UuidV7.newId(now()),
                name = name,
                colorKey = color,
                sortOrder = (topicKinds.maxOfOrNull { it.sortOrder } ?: 0) + 1,
            )
        topicKinds.add(kind)
        return json(201, topicKindDto(kind), TopicKindDto.serializer())
    }

    private fun sortedTopicKindDtos(): List<TopicKindDto> =
        topicKinds
            .sortedWith(compareBy({ it.sortOrder }, { it.name }, { it.id }))
            .map(::topicKindDto)

    private fun updateTopicKindRoute(
        request: FakeRequest,
        id: String,
    ): FakeResponse {
        if (normalizeGuidOrNull(id) == null) return errorJson(400, "invalid topic kind id")
        val body = decode(request, UpdateTopicKindRequest.serializer()) ?: return errorJson(400, "invalid body")
        val kind = topicKinds.firstOrNull { it.id == id } ?: return errorJson(404, "topic kind not found")
        val nextName =
            body.name?.let { raw ->
                val trimmed = raw.trim()
                if (trimmed.isEmpty()) return errorJson(400, "Topic kind name cannot be empty.")
                if (trimmed.length > 100) return errorJson(400, "Topic kind name is at most 100 characters.")
                val normalized = normalizeTopic(trimmed)
                if (topicKinds.any { it.id != id && normalizeTopic(it.name) == normalized }) {
                    return errorJson(409, "A topic kind with this name already exists.")
                }
                trimmed
            }
        val nextColor =
            body.colorKey?.let { raw ->
                val trimmed = raw.trim()
                if (!isValidKindColor(trimmed)) {
                    return errorJson(400, "ColorKey must be one of kind-1 through kind-12.")
                }
                trimmed
            }
        if (nextColor != null && nextColor != kind.colorKey) {
            val other = topicKinds.firstOrNull { it.id != id && it.colorKey == nextColor }
            if (other != null) {
                if (!body.swapColor) {
                    return errorJson(409, "This color is already used by another topic kind.")
                }
                val oldColor = kind.colorKey
                other.colorKey = oldColor
                kind.colorKey = nextColor
            } else {
                kind.colorKey = nextColor
            }
        }
        if (nextName != null) kind.name = nextName
        body.sortOrder?.let { kind.sortOrder = it }
        return json(
            200,
            TopicKindsResponse(sortedTopicKindDtos()),
            TopicKindsResponse.serializer(),
        )
    }

    private fun reorderTopicKindsRoute(request: FakeRequest): FakeResponse {
        val body = decode(request, ReorderTopicKindsRequest.serializer()) ?: return errorJson(400, "invalid body")
        val ids = body.ids
        val existingIds = topicKinds.map { it.id }.toSet()
        val valid =
            ids.size == ids.distinct().size &&
                ids.size == existingIds.size &&
                ids.all { it in existingIds }
        if (!valid) return errorJson(409, "The order must list every topic kind exactly once.")
        ids.forEachIndexed { index, id ->
            topicKinds.first { it.id == id }.sortOrder = index + 1
        }
        val ordered = ids.map { id -> topicKindDto(topicKinds.first { it.id == id }) }
        return json(200, TopicKindsResponse(ordered), TopicKindsResponse.serializer())
    }

    private fun deleteTopicKindRoute(id: String): FakeResponse {
        if (normalizeGuidOrNull(id) == null) return errorJson(400, "invalid topic kind id")
        topicKinds.removeAll { it.id == id }
        for (topic in topics.values) {
            if (topic.kindId == id) {
                topic.kindId = null
                topic.kindSource = null
            }
        }
        return FakeResponse(204)
    }

    private fun removeTopicFromNotes(topic: FakeTopic) {
        val pattern = Regex("\\[\\[((?:(?!\\[\\[|\\]\\])[^\\r\\n|])*)\\]\\]")
        for (note in notes.values) {
            if (!note.content.contains(topic.name)) continue
            val lines = note.content.split('\n')
            val kept =
                lines.mapNotNull { line ->
                    var changed = false
                    val replaced =
                        pattern.replace(line) { match ->
                            if (match.groupValues[1].trim().equals(topic.name, ignoreCase = true)) {
                                changed = true
                                ""
                            } else {
                                match.value
                            }
                        }
                    if (changed && replaced.isBlank()) null else replaced
                }
            note.content = kept.joinToString("\n")
            note.topicIds.remove(topic.id)
        }
    }

    // ---- annotations -------------------------------------------------------

    private fun annotationsSync(request: FakeRequest): FakeResponse {
        val body = decode(request, AnnotationsSyncRequest.serializer()) ?: return errorJson(400, "invalid body")
        val since = IsoTime.parseOrNull(body.since)
        val now = now()
        val rejected = mutableSetOf<String>()

        if (!body.annotations.isNullOrEmpty()) {
            val incomingList = body.annotations
            for (incoming in incomingList) {
                val noteGuid = parseOrDeterministicGuid(incoming.noteId)
                val existing = notes[noteGuid]
                if (!incoming.deletedAt.isNullOrBlank()) {
                    val deletedBookId =
                        existing?.bookId
                            ?: normalizeGuidOrNull(incoming.bookId)
                    noteTombstones[noteGuid] = FakeNoteTombstone(noteGuid, deletedBookId, now)
                    notes.remove(noteGuid)
                    continue
                }
                val carriesBaseVersion = !incoming.baseUpdatedAt.isNullOrBlank()
                if (existing == null && (noteTombstones.containsKey(noteGuid) || carriesBaseVersion)) {
                    if (!noteTombstones.containsKey(noteGuid)) {
                        val bookId = normalizeGuidOrNull(incoming.bookId)
                        noteTombstones[noteGuid] = FakeNoteTombstone(noteGuid, bookId, now)
                    }
                    rejected += noteGuid
                    continue
                }
                val bookGuid = normalizeGuidOrNull(incoming.bookId)
                if (bookGuid == null || !books.containsKey(bookGuid)) continue

                val incomingContent = incoming.content ?: ""
                val resolvedTopics = resolveTopicsForAnnotation(incoming.topicIds, incomingContent, now)
                var normalizedKind = normalizeKind(incoming.kind) ?: "note"
                val normalizedColour =
                    normalizeColour(incoming.highlightColour)
                        ?: (if (incoming.selectedText.isNullOrBlank()) null else "amber")
                val anchorKind = normalizeAnchorKind(incoming.sourceAnchorKind)
                val clipStart = incoming.clipStartSeconds ?: incoming.startSeconds
                val clipEnd = incoming.clipEndSeconds ?: incoming.endSeconds
                val incomingAnchorValue =
                    clipStart?.let { formatSeconds(it) } ?: incoming.sourceAnchorValue
                val incomingPassageEnd =
                    clipEnd?.let { formatSeconds(it) } ?: incoming.passageEnd
                if (clipStart != null && clipEnd != null && clipEnd > clipStart) {
                    normalizedKind = "passage"
                }
                val audioClipTitle =
                    if (anchorKind == "audio_timestamp" &&
                        normalizedKind == "passage" &&
                        incoming.passageTitle.isNullOrBlank() &&
                        clipStart != null &&
                        clipEnd != null
                    ) {
                        "Clip at ${formatClock(clipStart)}–${formatClock(clipEnd)}"
                    } else {
                        incoming.passageTitle
                    }
                val incomingUpdatedAt = IsoTime.parseOrNull(incoming.updatedAt) ?: now

                if (existing != null) {
                    val serverVersion = existing.updatedAt
                    val baseUpdatedAt = IsoTime.parseOrNull(incoming.baseUpdatedAt)
                    for (topicId in existing.topicIds) {
                        topics[topicId]?.let { resolvedTopics[it.id] = it }
                    }
                    var finalContent =
                        if (baseUpdatedAt != null &&
                            serverVersion > baseUpdatedAt + 1000L &&
                            existing.content.trim() != incomingContent.trim()
                        ) {
                            mergeConflictContent(existing.content, incomingContent, now)
                        } else {
                            incomingContent
                        }
                    finalContent = ensureTopicsInContent(finalContent, resolvedTopics.values)
                    existing.content = finalContent
                    val sameWords =
                        incoming.selectedText.isNullOrBlank() ||
                            visibleText(incoming.selectedText) == visibleText(existing.selectedText)
                    if (!existing.anchorVerified || !sameWords) {
                        existing.cfiRange = incoming.cfiRange ?: existing.cfiRange
                        existing.sourceAnchorKind =
                            if (anchorKind != "unknown") anchorKind else existing.sourceAnchorKind
                        existing.sourceAnchorValue = incomingAnchorValue ?: existing.sourceAnchorValue
                        existing.passageEnd = incomingPassageEnd ?: existing.passageEnd
                        existing.anchorVerified =
                            !sameWords && isExactDevicePage(anchorKind, incomingAnchorValue)
                    }
                    if (clipStart != null) existing.clipStartSeconds = clipStart
                    if (clipEnd != null) existing.clipEndSeconds = clipEnd
                    existing.selectedText = incoming.selectedText ?: existing.selectedText
                    existing.highlightColour = normalizedColour ?: existing.highlightColour
                    existing.kind = if (clipStart != null && clipEnd != null) "passage" else normalizedKind
                    existing.passageTitle = audioClipTitle ?: existing.passageTitle
                    existing.updatedAt = if (incomingUpdatedAt > now) incomingUpdatedAt else now
                    existing.captureSource = incoming.captureSource?.trim()?.takeIf { it.isNotEmpty() } ?: existing.captureSource
                    existing.topicIds.clear()
                    existing.topicIds.addAll(resolvedTopics.keys)
                } else {
                    val finalContent = ensureTopicsInContent(incomingContent, resolvedTopics.values)
                    val createdAt = IsoTime.parseOrNull(incoming.createdAt) ?: now
                    val incomingUpdatedAt = IsoTime.parseOrNull(incoming.updatedAt) ?: now
                    // Same rule as the existing-note branch: a note is never
                    // stored with an UpdatedAt before the time the server
                    // received it, so devices with an older cursor see it.
                    val updatedAt = if (incomingUpdatedAt > now) incomingUpdatedAt else now
                    val note =
                        FakeNote(
                            id = noteGuid,
                            bookId = bookGuid,
                            kind = normalizedKind,
                            selectedText = incoming.selectedText,
                            content = finalContent,
                            highlightColour = normalizedColour,
                            cfiRange = incoming.cfiRange,
                            sourceAnchorKind = anchorKind,
                            sourceAnchorValue = incomingAnchorValue,
                            passageTitle = audioClipTitle,
                            passageEnd = incomingPassageEnd,
                            topicIds = resolvedTopics.keys.toMutableSet(),
                            createdAt = createdAt,
                            updatedAt = updatedAt,
                            anchorVerified = isExactDevicePage(anchorKind, incomingAnchorValue),
                            clipStartSeconds = clipStart,
                            clipEndSeconds = clipEnd,
                            captureSource = incoming.captureSource?.trim()?.takeIf { it.isNotEmpty() },
                        )
                    notes[noteGuid] = note
                }
            }
        }

        val responseNotes = mutableListOf<AnnotationDto>()
        notes.values.sortedBy { it.createdAt }.forEach { note ->
            val effectiveUpdated = note.updatedAt
            if (since != null && effectiveUpdated < since) return@forEach
            responseNotes +=
                AnnotationDto(
                    noteId = note.id,
                    bookId = note.bookId,
                    kind = normalizeKind(note.kind) ?: "note",
                    selectedText = note.selectedText,
                    content = note.content,
                    highlightColour = normalizeColour(note.highlightColour),
                    cfiRange = note.cfiRange,
                    sourceAnchorKind = normalizeAnchorKind(note.sourceAnchorKind),
                    sourceAnchorValue = note.sourceAnchorValue,
                    contextBefore = null,
                    contextAfter = null,
                    passageTitle = note.passageTitle,
                    passageEnd = note.passageEnd,
                    clipStartSeconds = note.clipStartSeconds,
                    clipEndSeconds = note.clipEndSeconds,
                    startSeconds = note.clipStartSeconds,
                    endSeconds = note.clipEndSeconds,
                    topicIds = note.topicIds.sorted(),
                    createdAt = IsoTime.formatUtc(note.createdAt),
                    updatedAt = IsoTime.formatUtc(effectiveUpdated),
                    baseUpdatedAt = IsoTime.formatUtc(effectiveUpdated),
                    deletedAt = null,
                    captureSource = note.captureSource,
                )
        }
        val liveIds = notes.keys.toSet()
        noteTombstones.values
            .filter { it.noteId !in liveIds }
            .filter { tombstone ->
                since == null || tombstone.deletedAt >= since || rejected.contains(tombstone.noteId)
            }.sortedWith(compareBy({ it.deletedAt }, { it.noteId }))
            .forEach { tombstone ->
                val deletedAt = IsoTime.formatUtc(tombstone.deletedAt)
                responseNotes +=
                    AnnotationDto(
                        noteId = tombstone.noteId,
                        bookId = tombstone.bookId.orEmpty(),
                        kind = "note",
                        selectedText = null,
                        content = "",
                        highlightColour = null,
                        cfiRange = null,
                        sourceAnchorKind = "unknown",
                        sourceAnchorValue = null,
                        contextBefore = null,
                        contextAfter = null,
                        passageTitle = null,
                        passageEnd = null,
                        topicIds = emptyList(),
                        createdAt = deletedAt,
                        updatedAt = deletedAt,
                        baseUpdatedAt = null,
                        deletedAt = deletedAt,
                    )
            }
        val response = AnnotationsSyncResponse(responseNotes, IsoTime.formatUtc(now))
        return json(200, response, AnnotationsSyncResponse.serializer())
    }

    private fun resolveTopicsForAnnotation(
        topicIds: List<String>?,
        content: String,
        now: Long,
    ): LinkedHashMap<String, FakeTopic> {
        val resolved = linkedMapOf<String, FakeTopic>()
        topicIds.orEmpty().forEach { raw ->
            normalizeGuidOrNull(raw)?.let { id -> topics[id]?.let { resolved[it.id] = it } }
        }
        for (name in topicNames(content)) {
            val normalized = normalizeTopic(name)
            val existing = topics.values.firstOrNull { it.normalizedName == normalized }
            if (existing != null) {
                resolved[existing.id] = existing
            } else if (isValidTopicName(name)) {
                val created =
                    FakeTopic(
                        id = UuidV7.newId(now),
                        name = name.trim(),
                        normalizedName = normalized,
                    )
                topics[created.id] = created
                resolved[created.id] = created
            }
        }
        return resolved
    }

    private fun topicNames(content: String): List<String> =
        topicReferenceRegex
            .findAll(content)
            .map { it.groupValues[1].trim() }
            .filter { it.isNotEmpty() && isValidTopicName(it) }
            .distinctBy { it.lowercase() }
            .toList()

    private fun ensureTopicsInContent(
        content: String,
        topics: Collection<FakeTopic>,
    ): String {
        val declared = topicNames(content).map { it.lowercase() }.toSet()
        val missing =
            topics
                .map { it.name }
                .filter { it.lowercase() !in declared }
                .distinctBy { it.lowercase() }
                .sortedWith(compareBy { it.lowercase() })
        var body = content
        for (name in missing) {
            body = body.trimEnd()
            body = if (body.isEmpty()) "[[$name]]" else "$body\n\n[[$name]]"
        }
        return body
    }

    private fun mergeConflictContent(
        remoteContent: String,
        localContent: String,
        mergedAt: Long,
    ): String {
        val remoteTrim = remoteContent.trim()
        val localTrim = localContent.trim()
        if (localTrim.isEmpty() || remoteTrim == localTrim) return remoteTrim
        if (remoteTrim.isEmpty()) return localTrim
        val day = IsoTime.formatDayUtc(mergedAt)
        return "$remoteTrim\n\n--- Merged from Ruelle ($day) ---\n$localTrim"
    }

    private fun visibleText(text: String?): String =
        text
            .orEmpty()
            .replace("\u00AD", "")
            .replace(Regex("\\s+"), " ")
            .trim()

    private fun isExactDevicePage(
        anchorKind: String,
        value: String?,
    ): Boolean = anchorKind == "pdf_page" && (value?.toIntOrNull() ?: 0) > 0

    // ---- progress ----------------------------------------------------------

    private fun progressSync(request: FakeRequest): FakeResponse {
        val body = decode(request, ProgressSyncRequest.serializer()) ?: return errorJson(400, "invalid body")
        val since = IsoTime.parseOrNull(body.since)
        val now = now()

        if (!body.entries.isNullOrEmpty()) {
            for (entry in body.entries) {
                val bookId = normalizeGuidOrNull(entry.bookId)
                if (bookId == null || !books.containsKey(bookId)) continue
                val incomingUpdatedAt = IsoTime.parseOrNull(entry.updatedAt) ?: now
                val record = progress.getOrPut(bookId) { FakeProgress() }
                if (record.lastReadAt == null || incomingUpdatedAt >= record.lastReadAt!!) {
                    if (entry.readingStatus.equals("unread", ignoreCase = true)) {
                        record.locator = null
                        record.percent = 0
                        record.finishedAt = null
                        record.lastReadAt = null
                        record.positionSeconds = null
                        progress.remove(bookId)
                        touchLibrary()
                        continue
                    }
                    val clamped = entry.percent.roundToInt().coerceIn(0, 100)
                    val seconds = entry.positionSeconds ?: entry.audioSeconds
                    record.locator = seconds?.let { formatSeconds(it) } ?: entry.locator.ifEmpty { null }
                    record.percent = clamped
                    record.lastReadAt = incomingUpdatedAt
                    if (seconds != null) record.positionSeconds = seconds
                    if (entry.playbackRate != null) record.playbackRate = entry.playbackRate
                    val isFinished =
                        entry.readingStatus.equals("finished", ignoreCase = true) || clamped >= 100
                    if (isFinished) {
                        record.finishedAt = record.finishedAt ?: incomingUpdatedAt
                    } else if (entry.readingStatus.equals("reading", ignoreCase = true)) {
                        record.finishedAt = null
                    }
                    touchLibrary()
                }
            }
        }

        val entries =
            progress.entries
                .filter { it.value.lastReadAt != null }
                .filter { since == null || it.value.lastReadAt!! >= since }
                .sortedByDescending { it.value.lastReadAt }
                .map { (bookId, record) ->
                    ProgressEntryDto(
                        bookId = bookId,
                        locator = record.locator.orEmpty(),
                        percent = record.percent.toDouble(),
                        readingStatus = readingStatusFor(record),
                        updatedAt = IsoTime.formatUtc(record.lastReadAt!!),
                        positionSeconds = record.positionSeconds,
                        audioSeconds = record.positionSeconds,
                        playbackRate = record.playbackRate,
                    )
                }
        val response = ProgressSyncResponse(entries, IsoTime.formatUtc(now))
        return json(200, response, ProgressSyncResponse.serializer())
    }

    // ---- files and covers --------------------------------------------------

    private fun bookFile(
        request: FakeRequest,
        path: String,
    ): FakeResponse {
        val bookId = path.removePrefix("/mobile/v1/books/").substringBefore("/file")
        val file = files[bookId]
        if (file == null || !books.containsKey(bookId)) return FakeResponse(404)
        val total = file.bytes.size.toLong()
        val ifRange = request.header("if-range")
        val rangeHeader = request.header("range")
        val honorRange = ifRange == null || ifRange == file.etag
        if (rangeHeader != null && honorRange) {
            if (!rangeHeader.startsWith("bytes=")) {
                return FakeResponse(416, mapOf("Content-Range" to "bytes */$total"))
            }
            val spec = rangeHeader.removePrefix("bytes=").trim()
            if (spec.contains(',')) return FakeResponse(416, mapOf("Content-Range" to "bytes */$total"))
            val dash = spec.indexOf('-')
            if (dash < 0) return FakeResponse(416, mapOf("Content-Range" to "bytes */$total"))
            val left = spec.substring(0, dash).trim()
            val right = spec.substring(dash + 1).trim()
            val start: Long
            val endExclusive: Long
            if (left.isEmpty()) {
                val suffix = right.toLongOrNull() ?: return FakeResponse(416)
                if (suffix <= 0) return FakeResponse(416)
                val take = minOf(suffix, total)
                start = total - take
                endExclusive = total
            } else {
                val parsedStart = left.toLongOrNull() ?: return FakeResponse(416)
                if (parsedStart < 0 || parsedStart >= total) {
                    return FakeResponse(416, mapOf("Content-Range" to "bytes */$total"))
                }
                val parsedEnd = if (right.isEmpty()) total - 1 else right.toLongOrNull() ?: return FakeResponse(416)
                if (parsedEnd < parsedStart) return FakeResponse(416)
                start = parsedStart
                endExclusive = minOf(parsedEnd, total - 1) + 1
            }
            val slice = file.bytes.copyOfRange(start.toInt(), endExclusive.toInt())
            return FakeResponse(
                status = 206,
                headers =
                    mapOf(
                        "Content-Type" to file.contentType,
                        "ETag" to file.etag,
                        "Accept-Ranges" to "bytes",
                        "Content-Range" to "bytes $start-${endExclusive - 1}/$total",
                        "Content-Length" to slice.size.toString(),
                        "Cache-Control" to "no-store",
                    ),
                body = slice,
            )
        }
        return FakeResponse(
            status = 200,
            headers =
                mapOf(
                    "Content-Type" to file.contentType,
                    "ETag" to file.etag,
                    "Accept-Ranges" to "bytes",
                    "Content-Length" to total.toString(),
                    "Cache-Control" to "no-store",
                ),
            body = file.bytes,
        )
    }

    private fun audioTrack(
        request: FakeRequest,
        path: String,
    ): FakeResponse {
        val rest = path.removePrefix("/mobile/v1/books/")
        val bookId = rest.substringBefore("/tracks/")
        val index = rest.substringAfter("/tracks/").toIntOrNull() ?: return FakeResponse(404)
        val bytes = trackFiles[bookId to index] ?: return FakeResponse(404)
        if (!books.containsKey(bookId)) return FakeResponse(404)
        val etag = "\"track-$bookId-$index\""
        val total = bytes.size.toLong()
        val rangeHeader = request.header("range")
        if (rangeHeader != null && rangeHeader.startsWith("bytes=")) {
            val spec = rangeHeader.removePrefix("bytes=").trim()
            val dash = spec.indexOf('-')
            if (dash < 0) return FakeResponse(416, mapOf("Content-Range" to "bytes */$total"))
            val left = spec.substring(0, dash).trim()
            val right = spec.substring(dash + 1).trim()
            val start = left.toLongOrNull()
            if (start == null || start < 0 || start >= total) {
                return FakeResponse(416, mapOf("Content-Range" to "bytes */$total"))
            }
            val endExclusive = if (right.isEmpty()) total else minOf(right.toLongOrNull() ?: total, total)
            val slice = bytes.copyOfRange(start.toInt(), endExclusive.toInt())
            return FakeResponse(
                status = 206,
                headers =
                    mapOf(
                        "Content-Type" to "audio/mpeg",
                        "ETag" to etag,
                        "Accept-Ranges" to "bytes",
                        "Content-Range" to "bytes $start-${endExclusive - 1}/$total",
                        "Content-Length" to slice.size.toString(),
                        "Cache-Control" to "no-store",
                    ),
                body = slice,
            )
        }
        return FakeResponse(
            status = 200,
            headers =
                mapOf(
                    "Content-Type" to "audio/mpeg",
                    "ETag" to etag,
                    "Accept-Ranges" to "bytes",
                    "Content-Length" to total.toString(),
                    "Cache-Control" to "no-store",
                ),
            body = bytes,
        )
    }

    private fun bookCover(path: String): FakeResponse {
        val bookId = path.removePrefix("/mobile/v1/books/").substringBefore("/cover")
        val cover = covers[bookId]
        if (cover == null || !books.containsKey(bookId)) return FakeResponse(404)
        return FakeResponse(
            status = 200,
            headers =
                mapOf(
                    "Content-Type" to "image/png",
                    "Content-Length" to cover.size.toString(),
                    "Cache-Control" to "no-store",
                ),
            body = cover,
        )
    }

    // ---- book, cover, collection and work writes ---------------------------

    private fun bookIdFromPath(path: String): String = path.removePrefix("/mobile/v1/books/").substringBefore("/")

    private fun emptyToNull(value: String?): String? = value?.takeIf { it.isNotEmpty() }

    private fun workIdOf(book: FakeBook): String = book.workId ?: book.id

    private fun workBooksOf(book: FakeBook): List<FakeBook> {
        val workId = workIdOf(book)
        return books.values.filter { workIdOf(it) == workId }
    }

    private fun editBookRoute(
        request: FakeRequest,
        path: String,
    ): FakeResponse {
        val bookId = bookIdFromPath(path)
        val book = books[bookId] ?: return errorJson(404, "Book not found.")
        val body = decode(request, BookEditRequest.serializer()) ?: return errorJson(400, "invalid body")
        if (body.title != null && body.title.isBlank()) return errorJson(400, "Title cannot be blank.")
        val now = now()
        val work = workBooksOf(book)
        val oldTitle = book.title
        body.title?.let { value ->
            for (edition in work) {
                if (edition.id == book.id || edition.title.trim() == oldTitle.trim()) edition.title = value
            }
        }
        body.author?.let { value ->
            val author = emptyToNull(value)
            for (edition in work) edition.author = author
        }
        body.subtitle?.let { value ->
            for (edition in work) edition.subtitle = emptyToNull(value)
        }
        body.description?.let { value ->
            for (edition in work) edition.description = emptyToNull(value)
        }
        body.categories?.let { value ->
            for (edition in work) edition.categories = emptyToNull(value)
        }
        body.series?.let { value ->
            for (edition in work) edition.series = emptyToNull(value)
        }
        body.volume?.let { value ->
            for (edition in work) edition.volume = emptyToNull(value)
        }
        body.firstPublished?.let { value ->
            for (edition in work) edition.firstPublished = emptyToNull(value)
        }
        body.rating?.let { value ->
            val clamped = value.coerceIn(0, 5)
            for (edition in work) edition.rating = clamped
        }
        body.favourite?.let { value ->
            for (edition in work) edition.favourite = value
        }
        body.personalReview?.let { value ->
            val review = emptyToNull(value)
            for (edition in work) edition.personalReview = review
        }
        body.editor?.let { book.editor = emptyToNull(it) }
        body.translator?.let { book.translator = emptyToNull(it) }
        body.narrator?.let { book.narrator = emptyToNull(it) }
        body.isbn?.let { book.isbn = emptyToNull(it) }
        body.asin?.let { book.asin = emptyToNull(it) }
        body.publisher?.let { book.publisher = emptyToNull(it) }
        body.placeOfPublication?.let { book.placeOfPublication = emptyToNull(it) }
        body.publishedDate?.let { book.published = emptyToNull(it) }
        body.edition?.let { book.edition = emptyToNull(it) }
        body.language?.let { book.language = emptyToNull(it) }
        body.pageCount?.let { book.pageCount = it }
        body.editionDescription?.let { book.editionDescription = emptyToNull(it) }
        body.editionSubtitle?.let { book.editionSubtitle = emptyToNull(it) }
        body.editionRating?.let { book.editionRating = it.coerceIn(0, 5) }
        body.editionReview?.let { book.editionReview = emptyToNull(it) }
        val collectionIds = body.collectionIds
        if (collectionIds != null) {
            if (collectionIds.any { !collections.containsKey(it) }) {
                return errorJson(400, "Collection not found.")
            }
            book.collectionIds = collectionIds.distinct()
        }
        val finishedAtText = body.finishedAt
        if (finishedAtText != null) {
            val finishedAt = IsoTime.parseOrNull(finishedAtText) ?: return errorJson(400, "Invalid finished_at.")
            val record = progress.getOrPut(book.id) { FakeProgress() }
            record.finishedAt = finishedAt
        }
        body.isFinished?.let { finished ->
            val record = progress.getOrPut(book.id) { FakeProgress() }
            if (finished) {
                record.finishedAt = record.finishedAt ?: now
                record.percent = 100
                record.lastReadAt = record.lastReadAt ?: record.finishedAt
            } else {
                record.finishedAt = null
            }
        }
        touchLibrary()
        return json(200, libraryBookDto(book), LibraryBookDto.serializer())
    }

    private fun deleteBookRoute(path: String): FakeResponse {
        val bookId = bookIdFromPath(path)
        deleteBook(bookId)
        return FakeResponse(204)
    }

    private fun putCoverRoute(
        request: FakeRequest,
        path: String,
    ): FakeResponse {
        val bookId = bookIdFromPath(path)
        val book = books[bookId] ?: return errorJson(404, "Book not found.")
        val contentType =
            request
                .header("content-type")
                ?.substringBefore(';')
                ?.trim()
                ?.lowercase()
        if (contentType !in setOf("image/jpeg", "image/png", "image/webp")) {
            return errorJson(400, "Unsupported cover image type.")
        }
        if (request.body.isEmpty()) return errorJson(400, "Cover image is empty.")
        covers[bookId] = request.body
        book.coverVersion = "c-${request.body.size}-${request.body.contentHashCode().toUInt()}"
        touchLibrary()
        return json(200, libraryBookDto(book), LibraryBookDto.serializer())
    }

    private fun deleteCoverRoute(path: String): FakeResponse {
        val bookId = bookIdFromPath(path)
        val book = books[bookId] ?: return errorJson(404, "Book not found.")
        covers.remove(bookId)
        book.coverVersion = null
        touchLibrary()
        return json(200, libraryBookDto(book), LibraryBookDto.serializer())
    }

    private fun createCollectionRoute(request: FakeRequest): FakeResponse {
        val body = decode(request, CreateCollectionRequest.serializer()) ?: return errorJson(400, "invalid body")
        val name = body.name.trim()
        if (name.isEmpty()) return errorJson(400, "A collection needs a name.")
        val id = body.id?.trim()?.takeIf { it.isNotEmpty() } ?: UuidV7.newId(now())
        collections[id]?.let { existing ->
            return json(200, CollectionDto(existing.id, existing.name, existing.parentId), CollectionDto.serializer())
        }
        val parentId = body.parentId?.trim()?.takeIf { it.isNotEmpty() }
        if (parentId != null && !collections.containsKey(parentId)) {
            return errorJson(400, "Parent collection not found.")
        }
        val collection = FakeCollection(id = id, name = name, parentId = parentId)
        collections[id] = collection
        touchLibrary()
        return json(201, CollectionDto(collection.id, collection.name, collection.parentId), CollectionDto.serializer())
    }

    private fun updateCollectionRoute(
        request: FakeRequest,
        id: String,
    ): FakeResponse {
        val collection = collections[id] ?: return errorJson(404, "Collection not found.")
        val body = decode(request, UpdateCollectionRequest.serializer()) ?: return errorJson(400, "invalid body")
        val name = body.name.trim()
        if (name.isEmpty()) return errorJson(400, "A collection needs a name.")
        val parentId = body.parentId?.trim()?.takeIf { it.isNotEmpty() }
        if (parentId != null) {
            if (!collections.containsKey(parentId)) return errorJson(400, "Parent collection not found.")
            var cursor: String? = parentId
            var steps = 0
            while (cursor != null && steps < 10_000) {
                steps++
                if (cursor == id) return errorJson(409, "A collection cannot move under its own descendant.")
                cursor = collections[cursor]?.parentId
            }
        }
        collection.name = name
        collection.parentId = parentId
        touchLibrary()
        return json(200, CollectionDto(collection.id, collection.name, collection.parentId), CollectionDto.serializer())
    }

    private fun deleteCollectionRoute(id: String): FakeResponse {
        val collection = collections[id] ?: return FakeResponse(204)
        if (collections.values.any { it.parentId == id }) {
            return errorJson(409, "Collection has children.")
        }
        collections.remove(id)
        for (book in books.values) book.collectionIds = book.collectionIds.filter { it != id }
        touchLibrary()
        return FakeResponse(204)
    }

    private fun linkWorkRoute(
        request: FakeRequest,
        bookId: String,
    ): FakeResponse {
        val book = books[bookId] ?: return errorJson(404, "Book not found.")
        val body = decode(request, LinkWorkRequest.serializer()) ?: return errorJson(400, "invalid body")
        val target = books[body.targetBookId] ?: return errorJson(404, "Target book not found.")
        if (book.id == target.id) return errorJson(400, "A book cannot be linked to itself.")
        val sourceWork = workIdOf(book)
        val survivorWork = workIdOf(target)
        if (sourceWork != survivorWork) {
            for (member in books.values) {
                if (workIdOf(member) == sourceWork) member.workId = survivorWork
            }
            if (target.workId == null) target.workId = survivorWork
            touchLibrary()
        }
        return json(200, libraryBookDto(book), LibraryBookDto.serializer())
    }

    private fun unlinkWorkRoute(bookId: String): FakeResponse {
        val book = books[bookId] ?: return errorJson(404, "Book not found.")
        val oldWork = workIdOf(book)
        val siblings = books.values.filter { it.id != book.id && workIdOf(it) == oldWork }
        if (siblings.isNotEmpty() || book.workId != null) {
            book.workId = UuidV7.newId(now())
            touchLibrary()
        }
        return json(200, libraryBookDto(book), LibraryBookDto.serializer())
    }

    private fun workSuggestionsRoute(bookId: String): FakeResponse {
        val book = books[bookId] ?: return errorJson(404, "Book not found.")
        val workId = workIdOf(book)
        val suggestions =
            books.values
                .filter { it.id != book.id && workIdOf(it) != workId }
                .filter { candidate -> candidate.title.trim().equals(book.title.trim(), ignoreCase = true) }
                .groupBy { workIdOf(it) }
                .values
                .map { it.first() }
                .take(5)
        return json(
            200,
            WorkSuggestionsResponse(suggestions.map { libraryBookDto(it) }),
            WorkSuggestionsResponse.serializer(),
        )
    }

    // ---- helpers -----------------------------------------------------------

    // ---- reading list, book creation and resumable uploads -----------------

    private fun readingListDto(entry: FakeReadingListEntry): ReadingListEntryDto =
        ReadingListEntryDto(
            id = entry.id,
            title = entry.title,
            author = entry.author,
            isbn = entry.isbn,
            notes = entry.notes,
            why = entry.notes,
            recommendedBy = entry.recommendedBy,
            publishedDate = entry.publishedDate,
            nextPosition = entry.nextPosition,
            isNextUp = entry.nextPosition != null,
            createdAt = IsoTime.formatUtc(entry.createdAt),
            bookId = entry.bookId ?: entry.linkedBookId,
            linkedBookId = entry.linkedBookId,
            suggestedBooks = entry.suggestedBooks,
        )

    private fun readingListSorted(): List<FakeReadingListEntry> =
        readingList.values
            .sortedWith(
                compareBy<FakeReadingListEntry> { it.nextPosition == null }
                    .thenBy { it.nextPosition ?: Int.MAX_VALUE }
                    .thenByDescending { it.createdAt }
                    .thenBy { it.id },
            )

    private fun readingListGet(): FakeResponse =
        json(200, ReadingListResponse(readingListSorted().map(::readingListDto)), ReadingListResponse.serializer())

    private fun readAloudSpeechRoute(request: FakeRequest): FakeResponse {
        val body =
            decode(
                request,
                page.nostos.shared.protocol.ReadAloudSpeechRequest
                    .serializer(),
            )
                ?: return errorJson(400, "invalid body")
        readAloudSpeechRequests += body
        readAloudSpeechFailure?.invoke(body)?.let { return it }
        if (body.text.isBlank()) {
            return json(
                400,
                page.nostos.shared.protocol
                    .ErrorResponse(error = "A non-empty 'text' is required.", code = "read_aloud_invalid_request"),
                page.nostos.shared.protocol.ErrorResponse
                    .serializer(),
            )
        }
        return FakeResponse(
            status = 200,
            headers = mapOf("Content-Type" to readAloudSpeechContentType),
            body = readAloudSpeech,
        )
    }

    private fun readAlongIds(path: String): Pair<String, String> {
        val match = Regex("/mobile/v1/books/([^/]+)/sync/([^/]+)/").find(path)
        return if (match != null) {
            match.groupValues[1] to match.groupValues[2]
        } else {
            "" to ""
        }
    }

    private fun readAlongStatusRoute(path: String): FakeResponse {
        readAlongIds(path)
        readAlongStatusFailure?.invoke()?.let { return it }
        return json(
            200,
            readAlongStatus,
            page.nostos.shared.protocol.BookSyncStatusDto
                .serializer(),
        )
    }

    private fun readAlongPrepareRoute(
        request: FakeRequest,
        path: String,
    ): FakeResponse {
        val body =
            if (request.body.isEmpty()) {
                page.nostos.shared.protocol
                    .PrepareBookSyncRequest()
            } else {
                decode(
                    request,
                    page.nostos.shared.protocol.PrepareBookSyncRequest
                        .serializer(),
                ) ?: return errorJson(400, "invalid body")
            }
        val (textId, audioId) = readAlongIds(path)
        readAlongPrepareRequests += FakeReadAlongPrepare(textId, audioId, body)
        readAlongPrepareFailure?.invoke(body)?.let { return it }
        return json(
            readAlongPrepareStatus,
            readAlongPreparedStatus,
            page.nostos.shared.protocol.BookSyncStatusDto
                .serializer(),
        )
    }

    private fun readAlongLocateAudioRoute(
        request: FakeRequest,
        path: String,
    ): FakeResponse {
        val textId = path.removePrefix("/mobile/v1/books/").substringBefore("/alignment/locate-audio")
        val body =
            decode(request, LocateAudioRequest.serializer())
                ?: return errorJson(400, "invalid body")
        readAlongLocateAudioRequests += FakeReadAlongLocateAudio(textId, body)
        readAlongLocateAudioFailure?.invoke(body)?.let { return it }
        return json(200, readAlongLocateAudio, LocateAudioResponse.serializer())
    }

    private fun readAlongLocateTextRoute(
        request: FakeRequest,
        path: String,
    ): FakeResponse {
        val audioId = path.removePrefix("/mobile/v1/books/").substringBefore("/alignment/locate-text")
        val body =
            decode(request, LocateTextRequest.serializer())
                ?: return errorJson(400, "invalid body")
        readAlongLocateTextRequests += FakeReadAlongLocateText(audioId, body)
        readAlongLocateTextFailure?.invoke(body)?.let { return it }
        return json(200, readAlongLocateText, LocateTextResponse.serializer())
    }

    private fun readAlongMapRoute(
        request: FakeRequest,
        path: String,
    ): FakeResponse {
        readAlongIds(path)
        readAlongMapFailure?.invoke()?.let { return it }
        val map = readAlongMap ?: return errorJson(404, "No sync map is available for this edition pair.")
        val quoted = "\"$readAlongMapEtag\""
        val ifNoneMatch = request.header("if-none-match")?.trim()
        if (ifNoneMatch == quoted || ifNoneMatch == "W/$quoted" || ifNoneMatch == "*") {
            return FakeResponse(
                status = 304,
                headers = mapOf("ETag" to quoted, "Cache-Control" to "private, no-cache"),
            )
        }
        return json(
            200,
            map,
            page.nostos.shared.protocol.SyncMapDocumentDto
                .serializer(),
            extraHeaders = mapOf("ETag" to quoted, "Cache-Control" to "private, no-cache"),
        )
    }

    private fun readingListCreate(request: FakeRequest): FakeResponse {
        val body = decode(request, SaveReadingListRequest.serializer()) ?: return errorJson(400, "invalid body")
        val title = body.title?.trim().orEmpty()
        if (title.isEmpty()) return errorJson(400, "A book needs a title.")
        val isbn =
            body.isbn
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?.let { normalizeIsbn(it) ?: return errorJson(400, "Invalid ISBN") }
        val linked = body.bookId?.takeIf { it.isNotBlank() }
        if (linked != null && !books.containsKey(linked)) return errorJson(404, "Book not found.")
        val id = UuidV7.newId(now())
        val next =
            if (body.isNextUp == true || body.readNext == true) {
                (readingList.values.mapNotNull { it.nextPosition }.maxOrNull() ?: -1) + 1
            } else {
                null
            }
        val entry =
            FakeReadingListEntry(
                id = id,
                title = title,
                author = body.author?.trim()?.takeIf { it.isNotEmpty() },
                isbn = isbn,
                notes = (body.notes ?: body.why)?.trim()?.takeIf { it.isNotEmpty() },
                recommendedBy = body.recommendedBy?.trim()?.takeIf { it.isNotEmpty() },
                publishedDate = body.publishedDate?.trim()?.takeIf { it.isNotEmpty() },
                nextPosition = next,
                createdAt = now(),
                bookId = linked,
                linkedBookId = linked,
            )
        readingList[id] = entry
        return json(201, readingListDto(entry), ReadingListEntryDto.serializer())
    }

    private fun readingListPatch(
        request: FakeRequest,
        id: String,
    ): FakeResponse {
        val entry = readingList[id] ?: return errorJson(404, "Reading list entry not found.")
        val body = decode(request, SaveReadingListRequest.serializer()) ?: return errorJson(400, "invalid body")
        val title = body.title?.trim().orEmpty()
        if (title.isEmpty()) return errorJson(400, "A book needs a title.")
        body.isbn?.trim()?.takeIf { it.isNotEmpty() }?.let {
            normalizeIsbn(it) ?: return errorJson(400, "Invalid ISBN")
        }
        body.bookId?.takeIf { it.isNotBlank() }?.let {
            if (!books.containsKey(it)) return errorJson(404, "Book not found.")
            entry.bookId = it
            entry.linkedBookId = it
            entry.autoLinkSuppressed = false
        }
        entry.title = title
        entry.author = body.author?.trim()?.takeIf { it.isNotEmpty() }
        entry.isbn =
            body.isbn
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?.let { normalizeIsbn(it) }
        entry.notes = (body.notes ?: body.why)?.trim()?.takeIf { it.isNotEmpty() }
        entry.recommendedBy = body.recommendedBy?.trim()?.takeIf { it.isNotEmpty() }
        entry.publishedDate = body.publishedDate?.trim()?.takeIf { it.isNotEmpty() }
        if (body.isNextUp != null) {
            val shelf =
                readingList.values
                    .filter { it.nextPosition != null }
                    .sortedBy { it.nextPosition }
                    .map { it.id }
                    .toMutableList()
            if (body.isNextUp) {
                if (id !in shelf) shelf.add(id)
            } else {
                shelf.remove(id)
            }
            applyReadingListOrder(shelf)
        }
        return json(200, readingListDto(entry), ReadingListEntryDto.serializer())
    }

    private fun readingListOrder(request: FakeRequest): FakeResponse {
        val body = decode(request, ReadingListOrderRequest.serializer()) ?: return errorJson(400, "invalid body")
        val ids = body.ids.ifEmpty { body.order }
        if (ids.any { !readingList.containsKey(it) }) return errorJson(404, "Reading list entry not found.")
        applyReadingListOrder(ids)
        return readingListGet()
    }

    private fun applyReadingListOrder(ids: List<String>) {
        for (entry in readingList.values) entry.nextPosition = null
        ids.forEachIndexed { index, id -> readingList[id]?.nextPosition = index }
    }

    private fun readingListDelete(id: String): FakeResponse {
        if (readingList.remove(id) == null) return errorJson(404, "Reading list entry not found.")
        return FakeResponse(204)
    }

    private fun readingListLinkRoute(
        request: FakeRequest,
        id: String,
    ): FakeResponse {
        val body = decode(request, ReadingListLinkRequest.serializer()) ?: return errorJson(400, "invalid body")
        val entry = readingList[id] ?: return errorJson(404, "Reading list entry not found.")
        val bookId = body.bookId?.trim()?.takeIf { it.isNotEmpty() }
        if (bookId == null) {
            entry.bookId = null
            entry.linkedBookId = null
            entry.autoLinkSuppressed = true
        } else {
            if (!books.containsKey(bookId)) return errorJson(404, "Book not found.")
            entry.bookId = bookId
            entry.linkedBookId = bookId
            entry.autoLinkSuppressed = false
        }
        return json(200, readingListDto(entry), ReadingListEntryDto.serializer())
    }

    private fun readingListAcquiredRoute(
        request: FakeRequest,
        id: String,
    ): FakeResponse {
        val body = decode(request, ReadingListAcquiredRequest.serializer()) ?: return errorJson(400, "invalid body")
        val bookId = body.bookId.trim()
        if (bookId.isEmpty()) return errorJson(400, "book_id is required")
        val entry = readingList[id] ?: return FakeResponse(204)
        if (!books.containsKey(bookId)) return errorJson(404, "Book not found.")
        val why = entry.notes?.trim().orEmpty()
        val from = entry.recommendedBy?.trim().orEmpty()
        val parts = mutableListOf<String>()
        if (why.isNotEmpty()) parts += "Why I wanted to read this: $why"
        if (from.isNotEmpty()) parts += "Recommended by: $from"
        if (parts.isNotEmpty()) {
            val noteId = UuidV7.newId(now())
            notes[noteId] =
                FakeNote(
                    id = noteId,
                    bookId = bookId,
                    content = parts.joinToString("\n\n"),
                    createdAt = now(),
                    updatedAt = now(),
                )
        }
        readingList.remove(id)
        return FakeResponse(204)
    }

    private fun isbnLookupKey(raw: String): String? {
        val normalized = normalizeIsbn(raw) ?: return null
        return if (normalized.length == 10) isbn13FromIsbn10(normalized) ?: normalized else normalized
    }

    private fun isbnLookupRoute(rawIsbn: String): FakeResponse {
        val key =
            isbnLookupKey(rawIsbn)
                ?: return errorJson(400, "Enter a valid ISBN-10 or ISBN-13.")
        if (isbnLookupUnavailable) {
            return errorJson(503, "Book metadata services are temporarily unavailable. Please try again.")
        }
        val metadata =
            isbnMetadata[key]
                ?: return errorJson(404, "No book metadata found for this ISBN.")
        return json(200, metadata, IsbnLookupResponse.serializer())
    }

    private fun createBook(request: FakeRequest): FakeResponse {
        val body = decode(request, CreateBookRequest.serializer()) ?: return errorJson(400, "invalid body")
        val title = body.title?.trim().orEmpty()
        if (title.isEmpty()) return errorJson(400, "Title is required.")
        val isbn =
            body.isbn?.trim()?.takeIf { it.isNotEmpty() }?.let {
                normalizeIsbn(it) ?: return errorJson(400, "Enter a valid ISBN-10 or ISBN-13.")
            }
        val author = body.author?.trim()?.takeIf { it.isNotEmpty() }
        val target =
            body.editionOf?.let { books[it] ?: return errorJson(404, "Book not found.") }
        val type = resolveBookType(body)
        val existing =
            books.values.firstOrNull { book ->
                if (target != null || body.fileAttached == true) return@firstOrNull false
                (isbn != null && normalizeIsbn(book.isbn) == isbn) ||
                    (author != null && book.title.equals(title, ignoreCase = true) && book.author.equals(author, ignoreCase = true))
            }
        val book =
            existing ?: FakeBook(
                id = UuidV7.newId(now()),
                workId = target?.workId ?: UuidV7.newId(now()),
                type = type,
                title = title,
                author = author,
                isbn = isbn,
                subtitle = body.subtitle,
                series = body.series,
                volume = body.volume,
                language = body.language,
                published = body.publishedDate,
                description = body.description,
                format = body.format?.takeIf { it in listOf("epub", "pdf") },
                hasFile = false,
                narrator = body.narrator,
            ).also {
                books[it.id] = it
                touchLibrary()
            }
        return json(
            if (existing != null) 200 else 201,
            CreateBookResponse(matched = existing != null, id = book.id, book = libraryBookDto(book)),
            CreateBookResponse.serializer(),
        )
    }

    private fun resolveBookType(request: CreateBookRequest): String {
        for (value in listOf(request.mediaType, request.format, request.type)) {
            val token = value?.trim()?.lowercase() ?: continue
            if (token in listOf("audiobook", "audio", "m4b", "m4a", "mp3")) return "audiobook"
            if (token in listOf("physical", "paper", "paperback", "hardcover", "print")) return "physical"
            if (token in listOf("ebook", "epub", "pdf", "digital")) return "ebook"
        }
        return "ebook"
    }

    private fun uploadBookId(path: String): String = path.removePrefix("/mobile/v1/books/").substringBefore("/")

    private fun uploadIdOf(path: String): String = path.substringAfter("/file/uploads/").substringBefore("/complete")

    private fun uploadStatusDto(session: FakeUploadSession): UploadStatusResponse =
        UploadStatusResponse(
            uploadId = session.uploadId,
            bookId = session.bookId,
            fileName = session.fileName,
            totalBytes = session.totalBytes,
            offset = session.data.size().toLong(),
            complete = session.data.size().toLong() >= session.totalBytes,
            sha256 = session.sha256,
        )

    private fun uploadCreate(
        request: FakeRequest,
        path: String,
    ): FakeResponse {
        val bookId = uploadBookId(path)
        if (!books.containsKey(bookId)) return errorJson(404, "Book not found.")
        val body = decode(request, UploadCreateRequest.serializer()) ?: return errorJson(400, "invalid body")
        if (body.totalBytes <= 0) return errorJson(400, "This file is empty.")
        val id = UuidV7.newId(now())
        val session = FakeUploadSession(id, bookId, body.fileName, body.totalBytes, body.sha256)
        uploads[id] = session
        return json(
            201,
            uploadStatusDto(session),
            UploadStatusResponse.serializer(),
            extraHeaders = mapOf("Upload-Offset" to "0"),
        )
    }

    private fun uploadStatus(path: String): FakeResponse {
        val bookId = uploadBookId(path)
        val uploadId = uploadIdOf(path)
        val session = uploads[uploadId]?.takeIf { it.bookId == bookId } ?: return errorJson(404, "Upload not found.")
        return json(
            200,
            uploadStatusDto(session),
            UploadStatusResponse.serializer(),
            extraHeaders = mapOf("Upload-Offset" to session.data.size().toString()),
        )
    }

    private fun uploadAppend(
        request: FakeRequest,
        path: String,
    ): FakeResponse {
        val bookId = uploadBookId(path)
        val uploadId = uploadIdOf(path)
        val session = uploads[uploadId]?.takeIf { it.bookId == bookId } ?: return errorJson(404, "Upload not found.")
        val rawOffset = request.header("upload-offset") ?: request.query["offset"]
        val offset = rawOffset?.toLongOrNull() ?: return errorJson(400, "Upload-Offset header is required")
        val current = session.data.size().toLong()
        if (offset != current) {
            return errorJson(409, "Upload-Offset must equal the current offset.").copy(
                headers = mapOf("Upload-Offset" to current.toString()),
            )
        }
        if (current + request.body.size > session.totalBytes) return errorJson(413, "Chunk too large")
        session.data.write(request.body)
        return json(
            200,
            uploadStatusDto(session),
            UploadStatusResponse.serializer(),
            extraHeaders = mapOf("Upload-Offset" to session.data.size().toString()),
        )
    }

    private fun uploadComplete(path: String): FakeResponse {
        val bookId = uploadBookId(path)
        val uploadId = uploadIdOf(path)
        val session = uploads[uploadId]?.takeIf { it.bookId == bookId } ?: return errorJson(404, "Upload not found.")
        if (session.data.size().toLong() != session.totalBytes) return errorJson(409, "Upload incomplete")
        val bytes = session.data.toByteArray()
        val sha = sha256Hex(bytes)
        if (session.sha256 != null && !session.sha256.equals(sha, ignoreCase = true)) {
            uploads.remove(uploadId)
            return errorJson(422, "Checksum mismatch")
        }
        val book = books.getValue(bookId)
        book.hasFile = true
        book.format = if (session.fileName.endsWith(".pdf", ignoreCase = true)) "pdf" else "epub"
        fileVersionCounter += 1
        files[bookId] =
            FakeFile(
                bytes,
                "f$fileVersionCounter",
                if (book.format == "pdf") "application/pdf" else "application/epub+zip",
            )
        touchLibrary()
        uploads.remove(uploadId)
        return json(
            200,
            UploadCompleteResponse(
                uploadId = session.uploadId,
                bookId = bookId,
                fileName = session.fileName,
                bytes = bytes.size.toLong(),
                sha256 = sha,
                completed = true,
            ),
            UploadCompleteResponse.serializer(),
        )
    }

    private fun uploadDelete(path: String): FakeResponse {
        val bookId = uploadBookId(path)
        val uploadId = uploadIdOf(path)
        val session = uploads[uploadId] ?: return errorJson(404, "Upload not found.")
        if (session.bookId != bookId) return errorJson(404, "Upload not found.")
        uploads.remove(uploadId)
        return FakeResponse(204)
    }

    private fun <T> decode(
        request: FakeRequest,
        serializer: kotlinx.serialization.KSerializer<T>,
    ): T? =
        try {
            serverJson.decodeFromString(serializer, request.body.decodeToString())
        } catch (failure: Throwable) {
            null
        }

    private fun <T> json(
        status: Int,
        value: T,
        serializer: kotlinx.serialization.KSerializer<T>,
        extraHeaders: Map<String, String> = emptyMap(),
    ): FakeResponse =
        FakeResponse(
            status = status,
            headers =
                mapOf(
                    "Content-Type" to "application/json",
                    "Cache-Control" to "no-store",
                ) + extraHeaders,
            body = serverJson.encodeToString(serializer, value).encodeToByteArray(),
        )

    private fun errorJson(
        status: Int,
        message: String,
    ): FakeResponse =
        FakeResponse(
            status = status,
            headers = mapOf("Content-Type" to "application/json", "Cache-Control" to "no-store"),
            body =
                serverJson
                    .encodeToString(
                        page.nostos.shared.protocol.ErrorResponse
                            .serializer(),
                        page.nostos.shared.protocol
                            .ErrorResponse(message),
                    ).encodeToByteArray(),
        )

    private fun normalizeGuidOrNull(raw: String?): String? {
        val text = raw?.trim()?.lowercase(Locale.ROOT) ?: return null
        if (!guidRegex.matches(text)) return null
        if (text.all { it == '0' || it == '-' }) return null
        return text
    }

    private fun parseOrDeterministicGuid(raw: String?): String {
        normalizeGuidOrNull(raw)?.let { return it }
        val text = raw.orEmpty()
        val digest =
            java.security.MessageDigest
                .getInstance("SHA-256")
                .digest("ruelle-note:$text".toByteArray())
        val bytes = digest.copyOfRange(0, 16)
        bytes[6] = ((bytes[6].toInt() and 0x0F) or 0x50).toByte()
        bytes[8] = ((bytes[8].toInt() and 0x3F) or 0x80).toByte()
        return java.util.UUID
            .nameUUIDFromBytes(bytes)
            .toString()
    }

    private fun normalizeTopic(name: String): String =
        java.text.Normalizer
            .normalize(name.trim(), java.text.Normalizer.Form.NFC)
            .uppercase(Locale.ROOT)

    private fun isValidTopicName(name: String): Boolean {
        val text = name.trim()
        return text.length in 1..200 &&
            !text.contains("[[") &&
            !text.contains("]]") &&
            !text.startsWith("[") &&
            !text.endsWith("]") &&
            !text.contains('|') &&
            !text.contains('\n') &&
            !text.contains('\r')
    }

    private fun normalizeKind(value: String?): String? {
        val name = value?.trim()?.lowercase(Locale.ROOT).orEmpty()
        if (name.isEmpty()) return "note"
        return if (name == "note" || name == "passage") name else null
    }

    private fun normalizeColour(value: String?): String? {
        val name = value?.trim()?.lowercase(Locale.ROOT) ?: return null
        return name.takeIf { it in VALID_COLOURS }
    }

    private fun normalizeAnchorKind(value: String?): String {
        val name = value?.trim()?.lowercase(Locale.ROOT)
        return when {
            name == "audio_clip" || name == "audio" -> "audio_timestamp"
            name != null && name in VALID_ANCHOR_KINDS -> name
            else -> "unknown"
        }
    }

    private fun formatSeconds(seconds: Double): String {
        val rounded = (seconds.coerceAtLeast(0.0) * 1000.0).toLong() / 1000.0
        val text = rounded.toString()
        return if (text.endsWith(".0")) text.dropLast(2) else text
    }

    private fun formatClock(seconds: Double): String {
        val total = seconds.coerceAtLeast(0.0).toLong()
        val hours = total / 3600
        val minutes = (total % 3600) / 60
        val secs = total % 60
        return if (hours > 0) {
            "$hours:${minutes.toString().padStart(2, '0')}:${secs.toString().padStart(2, '0')}"
        } else {
            "$minutes:${secs.toString().padStart(2, '0')}"
        }
    }

    companion object {
        private val VALID_COLOURS = setOf("sage", "amber", "blue", "rose")
        private val VALID_KIND_SOURCES = setOf("reader", "assistant", "connected-app")
        private val VALID_ANCHOR_KINDS =
            setOf(
                "epub_cfi",
                "pdf_page",
                "audio_timestamp",
                "physical_page",
                "external_audio_timestamp",
                "unknown",
            )
        private val guidRegex = Regex("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")
        private val topicReferenceRegex = Regex("\\[\\[((?:(?!\\[\\[|\\]\\])[^\\r\\n|])*)\\]\\]")
    }
}

/**
 * A response body that delivers [partial] bytes and then throws [failure] on
 * the next read, deterministically simulating a connection cut mid-body.
 */
@OptIn(InternalAPI::class)
private class CutBodyChannel(
    partial: ByteArray,
    private val failure: IOException,
) : ByteReadChannel {
    private val buffer = Buffer().apply { write(partial) }

    override val closedCause: Throwable? = null

    override val isClosedForRead: Boolean = false

    override val readBuffer: Source
        get() = buffer

    override suspend fun awaitContent(min: Int): Boolean = throw failure

    override fun cancel(cause: Throwable?) {
        // Nothing to release.
    }
}
