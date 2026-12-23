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
import kotlinx.serialization.json.Json
import page.nostos.shared.protocol.AccountResponse
import page.nostos.shared.protocol.AnnotationDto
import page.nostos.shared.protocol.AnnotationsSyncRequest
import page.nostos.shared.protocol.AnnotationsSyncResponse
import page.nostos.shared.protocol.AudioChapterDto
import page.nostos.shared.protocol.AudioTrackDto
import page.nostos.shared.protocol.CapabilitiesResponse
import page.nostos.shared.protocol.CollectionDto
import page.nostos.shared.protocol.CollectionsResponse
import page.nostos.shared.protocol.LibraryBookDto
import page.nostos.shared.protocol.LibraryPageResponse
import page.nostos.shared.protocol.LibraryRevisionResponse
import page.nostos.shared.protocol.PairPollResponse
import page.nostos.shared.protocol.PairStartResponse
import page.nostos.shared.protocol.ProgressEntryDto
import page.nostos.shared.protocol.ProgressSyncRequest
import page.nostos.shared.protocol.ProgressSyncResponse
import page.nostos.shared.protocol.TopicDto
import page.nostos.shared.protocol.TopicKindDto
import page.nostos.shared.protocol.TopicsSyncRequest
import page.nostos.shared.protocol.TopicsSyncResponse
import page.nostos.shared.util.IsoTime
import page.nostos.shared.util.LocalClock
import page.nostos.shared.util.UuidV7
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
    val name: String,
    val colorKey: String,
    val sortOrder: Int,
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

    private val topicKinds =
        listOf(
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
        listOf("pairing", "topics", "annotations", "progress", "files", "thumbnails", "library", "collections", "account")

    /** The opaque account id `/mobile/v1/account` answers for this server. */
    var accountId: String = "account-1"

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
        notes.clear()
        noteTombstones.clear()
        pairings.clear()
        tokens.clear()
        libraryVersion = 0
        fileVersionCounter = 0
        tokenCounter = 0
        requestCount = 0
        requestLog.clear()
        responseLog.clear()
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
                it.locator = if (readingStatus == "unread") null else locator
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

    fun collectionsSnapshot(): List<FakeCollection> = collections.values.toList()

    fun progressOf(bookId: String): FakeProgress? = progress[bookId]

    fun fileOf(bookId: String): FakeFile? = files[bookId]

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
        val fakeRequest =
            FakeRequest(
                method = request.method.value,
                path = request.url.encodedPath,
                query =
                    request.url.parameters
                        .entries()
                        .associate { it.key to it.value.first() },
                headers = request.headers.entries().associate { it.key.lowercase() to it.value.first() },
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
                    serverVersion = "1.0.0",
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
                json(200, AccountResponse(accountId), AccountResponse.serializer())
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

            method == "POST" && path == "/mobile/v1/annotations/sync" -> {
                annotationsSync(request)
            }

            method == "POST" && path == "/mobile/v1/progress/sync" -> {
                progressSync(request)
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

            else -> {
                FakeResponse(404)
            }
        }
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
                        path.matches(Regex("/mobile/v1/books/[^/]+/file")) ||
                        path.matches(Regex("/mobile/v1/books/[^/]+/tracks/\\d+")) ||
                        path.matches(Regex("/mobile/v1/books/[^/]+/cover"))
                )
        ) ||
            (
                method == "POST" &&
                    (
                        path == "/mobile/v1/topics/sync" ||
                            path == "/mobile/v1/annotations/sync" ||
                            path == "/mobile/v1/progress/sync"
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
            topicKinds.map {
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
                    record.locator = seconds?.let { formatSeconds(it) } ?: entry.locator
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

    // ---- helpers -----------------------------------------------------------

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
