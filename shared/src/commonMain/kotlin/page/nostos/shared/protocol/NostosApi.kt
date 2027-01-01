package page.nostos.shared.protocol

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.plugins.HttpRedirect
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.HttpTimeoutConfig
import io.ktor.client.plugins.api.Send
import io.ktor.client.plugins.api.createClientPlugin
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.timeout
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.accept
import io.ktor.client.request.delete
import io.ktor.client.request.forms.MultiPartFormDataContent
import io.ktor.client.request.forms.formData
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.patch
import io.ktor.client.request.post
import io.ktor.client.request.prepareGet
import io.ktor.client.request.preparePost
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.ContentType
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.URLBuilder
import io.ktor.http.content.ByteArrayContent
import io.ktor.http.content.TextContent
import io.ktor.http.contentType
import io.ktor.http.encodeURLPathPart
import io.ktor.serialization.kotlinx.json.json
import io.ktor.utils.io.ByteChannel
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.readAvailable
import io.ktor.utils.io.readLine
import io.ktor.utils.io.toByteArray
import io.ktor.utils.io.writeFully
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.io.IOException
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import page.nostos.shared.server.ServerAddressParser
import page.nostos.shared.util.IsoTime
import page.nostos.shared.util.LocalClock

/** A streamed book file answer, open while [NostosApi.streamBookFile] runs. */
data class BookFileResponse(
    /** 200 for the whole file, 206 for the requested range. */
    val status: Int,
    /** The entity tag to send back in the next `If-Range` header. */
    val etag: String?,
    /** The full file length when the server reported it. */
    val totalLength: Long?,
    /** The bytes in this answer. */
    val contentLength: Long?,
    val contentRange: String?,
    /** The body channel; valid until the consume block returns. */
    val body: ByteReadChannel,
)

/** The answer to one page of the library feed, with its entity tag. */
sealed interface LibraryPageResult {
    /** The server's current library revision from `X-Nostos-Revision`. */
    val revision: String

    /** The strong entity tag over this page's books and next cursor. */
    val etag: String?

    /** 200: the page body. */
    data class Modified(
        override val revision: String,
        override val etag: String?,
        val books: List<LibraryBookDto>,
        val next: String?,
    ) : LibraryPageResult

    /** 304: the page is unchanged since the tag we sent. */
    data class NotModified(
        override val revision: String,
        override val etag: String?,
    ) : LibraryPageResult
}

/** The answer to the collections feed, with its entity tag. */
sealed interface CollectionsResult {
    /** The server's current library revision from `X-Nostos-Revision`. */
    val revision: String

    /** The strong entity tag over the collections list. */
    val etag: String?

    /** 200: the collections body. */
    data class Modified(
        override val revision: String,
        override val etag: String?,
        val collections: List<CollectionDto>,
    ) : CollectionsResult

    /** 304: the collections are unchanged since the tag we sent. */
    data class NotModified(
        override val revision: String,
        override val etag: String?,
    ) : CollectionsResult
}

/**
 * Client for the paired phone protocol (`/mobile/v1`).
 *
 * The HTTP engine is injected: OkHttp on Android and a fake engine in tests.
 * The bearer token comes from [tokenProvider] and is never logged. Every
 * failure is a [NostosError].
 */
class NostosApi(
    baseUrl: String,
    engine: HttpClientEngine,
    private val tokenProvider: suspend () -> String? = { null },
    private val clock: LocalClock = LocalClock.System,
    requestTimeoutMillis: Long = 30_000,
    connectTimeoutMillis: Long = 10_000,
    socketTimeoutMillis: Long = 30_000,
) {
    private val base = baseUrl.trimEnd('/')

    /** The normalised server origin, without a trailing slash. */
    internal val baseUrl: String
        get() = base

    private val client =
        HttpClient(engine) {
            expectSuccess = false
            followRedirects = false
            install(ContentNegotiation) {
                json(NostosJson)
            }
            install(HttpTimeout) {
                this.requestTimeoutMillis = requestTimeoutMillis
                this.connectTimeoutMillis = connectTimeoutMillis
                this.socketTimeoutMillis = socketTimeoutMillis
            }
            install(HttpRedirect) {
                allowHttpsDowngrade = true
            }
            install(
                createClientPlugin("CleartextPolicy") {
                    on(Send) { request ->
                        validateUrl(request.url)
                        proceed(request)
                    }
                },
            )
        }

    /** Closes the HTTP client and its engine. */
    fun close() {
        client.close()
    }

    /**
     * Reads the server capabilities and checks that the server speaks
     * protocol 1 with every feature this app needs.
     *
     * @throws NostosError.NotANostosServer when the answer is not a Nostos capabilities body.
     * @throws NostosError.ServerTooOld when the protocol or a required feature is missing.
     */
    suspend fun capabilities(): CapabilitiesResponse =
        call {
            val response = client.get(url("/mobile/v1/capabilities"))
            val status = response.status.value
            if (status == 404 || status == 405) {
                if (looksLikeNostosWithoutMobileRoutes()) {
                    throw NostosError.ServerTooOld(protocol = null)
                }
                throw NostosError.NotANostosServer
            }
            checkStatus(response)
            val text =
                try {
                    response.bodyAsChannel().toByteArray().decodeToString()
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (failure: Throwable) {
                    throw NostosError.MalformedAnswer(failure)
                }
            val parsed =
                try {
                    NostosJson.decodeFromString(CapabilitiesResponse.serializer(), text)
                } catch (failure: Throwable) {
                    throw NostosError.NotANostosServer
                }
            if (parsed.protocol.isBlank()) throw NostosError.NotANostosServer
            if (parsed.protocol != PROTOCOL_VERSION) {
                throw NostosError.ServerTooOld(protocol = parsed.protocol)
            }
            val missing = REQUIRED_FEATURES - parsed.features.toSet()
            if (missing.isNotEmpty()) {
                throw NostosError.ServerTooOld(protocol = parsed.protocol, missingFeatures = missing)
            }
            parsed
        }

    /** Starts pairing and returns the pair id, code and expiry. */
    suspend fun startPairing(
        deviceName: String,
        devicePublicKey: String,
    ): PairStartResponse =
        call {
            val response =
                client.post(url("/mobile/v1/pair/start")) {
                    contentType(ContentType.Application.Json)
                    accept(ContentType.Application.Json)
                    setBody(PairStartRequest(deviceName, devicePublicKey))
                }
            checkStatus(response)
            readJson(response)
        }

    /** Polls a pairing for its status and, once approved, its token. */
    suspend fun pollPairing(pairId: String): PairPollResponse =
        call {
            val response = client.get(url("/mobile/v1/pair/${pairId.encodeURLPathPart()}"))
            checkStatus(response)
            readJson(response)
        }

    /** Reads the opaque id of the account this device token belongs to. */
    suspend fun account(): String = accountProfile().account

    /** Reads the opaque account id and the profile parts the server knows. */
    suspend fun accountProfile(): AccountResponse =
        call {
            val response = authenticatedGet("/mobile/v1/account")
            checkStatus(response)
            val parsed = readJson<AccountResponse>(response)
            val id = parsed.account.trim()
            if (id.isEmpty()) throw NostosError.MalformedAnswer()
            parsed.copy(account = id)
        }

    /** Reads the current library snapshot revision. */
    suspend fun libraryRevision(): String =
        call {
            val response = authenticatedGet("/mobile/v1/library/revision")
            checkStatus(response)
            readJson<LibraryRevisionResponse>(response).revision
        }

    /**
     * Reads one page of the library snapshot, ordered by book id. When
     * [ifNoneMatch] is the tag of the same page, the server answers 304 and
     * returns no body: the page's books are unchanged and still exist.
     */
    suspend fun libraryPage(
        after: String? = null,
        limit: Int = DEFAULT_LIBRARY_PAGE_LIMIT,
        ifNoneMatch: String? = null,
    ): LibraryPageResult =
        call {
            val response =
                authenticatedGet("/mobile/v1/library") {
                    if (after != null) parameter("after", after)
                    parameter("limit", limit)
                    if (!ifNoneMatch.isNullOrBlank()) header(HttpHeaders.IfNoneMatch, ifNoneMatch)
                }
            val status = response.status.value
            val headerRevision = response.headers[REVISION_HEADER].orEmpty()
            val etag = response.headers[HttpHeaders.ETag]
            when (status) {
                304 -> {
                    if (headerRevision.isBlank()) throw NostosError.MalformedAnswer()
                    LibraryPageResult.NotModified(revision = headerRevision, etag = etag)
                }

                200 -> {
                    val body = readJson<LibraryPageResponse>(response)
                    LibraryPageResult.Modified(
                        revision = headerRevision.ifBlank { body.revision },
                        etag = etag,
                        books = body.books,
                        next = body.next?.takeIf { it.isNotBlank() },
                    )
                }

                else -> {
                    checkStatus(response)
                    throw NostosError.MalformedAnswer()
                }
            }
        }

    /**
     * Reads the complete collection list with its revision. When
     * [ifNoneMatch] is the tag of the last list, the server answers 304 and
     * returns no body: the collections are unchanged.
     */
    suspend fun collections(ifNoneMatch: String? = null): CollectionsResult =
        call {
            val response =
                authenticatedGet("/mobile/v1/collections") {
                    if (!ifNoneMatch.isNullOrBlank()) header(HttpHeaders.IfNoneMatch, ifNoneMatch)
                }
            val status = response.status.value
            val headerRevision = response.headers[REVISION_HEADER].orEmpty()
            val etag = response.headers[HttpHeaders.ETag]
            when (status) {
                304 -> {
                    if (headerRevision.isBlank()) throw NostosError.MalformedAnswer()
                    CollectionsResult.NotModified(revision = headerRevision, etag = etag)
                }

                200 -> {
                    val body = readJson<CollectionsResponse>(response)
                    CollectionsResult.Modified(
                        revision = headerRevision.ifBlank { body.revision },
                        etag = etag,
                        collections = body.collections,
                    )
                }

                else -> {
                    checkStatus(response)
                    throw NostosError.MalformedAnswer()
                }
            }
        }

    /** Pushes local topic changes and pulls the full topic list. */
    suspend fun syncTopics(request: TopicsSyncRequest): TopicsSyncResponse =
        call {
            val response =
                authenticatedPost("/mobile/v1/topics/sync") {
                    setBody(request)
                }
            checkStatus(response)
            readJson(response)
        }

    /** Renames a topic; the server may merge it into an existing topic with the same folded name. */
    suspend fun renameTopic(
        id: String,
        name: String,
    ): TopicMutationResponse =
        call {
            val response =
                authenticatedJson("PUT", "/mobile/v1/topics/${id.encodeURLPathPart()}") {
                    setBody(TopicRenameRequest(name = name))
                }
            checkStatus(response)
            readJson(response)
        }

    /** Merges topic [id] into [targetId]. */
    suspend fun mergeTopic(
        id: String,
        targetId: String,
    ): TopicMutationResponse =
        call {
            val response =
                authenticatedPost("/mobile/v1/topics/${id.encodeURLPathPart()}/merge") {
                    setBody(TopicMergeRequest(targetId = targetId))
                }
            checkStatus(response)
            readJson(response)
        }

    /** Sets or clears one topic's description; an empty string clears it. */
    suspend fun setTopicDescription(
        id: String,
        description: String,
    ): TopicMutationResponse =
        call {
            val response =
                authenticatedJson("PUT", "/mobile/v1/topics/${id.encodeURLPathPart()}/description") {
                    setBody(TopicDescriptionRequest(description = description))
                }
            checkStatus(response)
            readJson(response)
        }

    /** Sets or clears the kind of the given topics. */
    suspend fun setTopicsKind(
        topicIds: List<String>,
        kindId: String?,
    ): TopicsResponse =
        call {
            val body =
                NostosExplicitNullsJson.encodeToString(
                    SetTopicsKindRequest.serializer(),
                    SetTopicsKindRequest(topicIds = topicIds, kindId = kindId),
                )
            val response =
                authenticatedJson("PUT", "/mobile/v1/topics/kind") {
                    setBody(TextContent(body, ContentType.Application.Json))
                }
            checkStatus(response)
            readJson(response)
        }

    /** Deletes a topic; the server also answers 204 when it is already gone. */
    suspend fun deleteTopic(id: String) {
        call {
            val response = authenticatedJson("DELETE", "/mobile/v1/topics/${id.encodeURLPathPart()}") {}
            checkStatus(response)
        }
    }

    /** Creates a topic kind; the server chooses its id. */
    suspend fun createTopicKind(
        name: String,
        colorKey: String,
    ): TopicKindDto =
        call {
            val response =
                authenticatedPost("/mobile/v1/topic-kinds") {
                    setBody(CreateTopicKindRequest(name = name, colorKey = colorKey))
                }
            checkStatus(response)
            readJson(response)
        }

    /** Updates a topic kind's name, colour (optionally swapping with the current holder) or order. */
    suspend fun updateTopicKind(
        id: String,
        request: UpdateTopicKindRequest,
    ): List<TopicKindDto> =
        call {
            val response =
                authenticatedJson("PUT", "/mobile/v1/topic-kinds/${id.encodeURLPathPart()}") {
                    setBody(request)
                }
            checkStatus(response)
            readJson<TopicKindsResponse>(response).topicKinds
        }

    /** Replaces the topic kind order; [ids] must list every kind exactly once. */
    suspend fun reorderTopicKinds(ids: List<String>): List<TopicKindDto> =
        call {
            val response =
                authenticatedJson("PUT", "/mobile/v1/topic-kinds/order") {
                    setBody(ReorderTopicKindsRequest(ids = ids))
                }
            checkStatus(response)
            readJson<TopicKindsResponse>(response).topicKinds
        }

    /** Deletes a topic kind; the server also answers 204 when it is already gone. */
    suspend fun deleteTopicKind(id: String) {
        call {
            val response =
                authenticatedJson("DELETE", "/mobile/v1/topic-kinds/${id.encodeURLPathPart()}") {}
            checkStatus(response)
        }
    }

    /** Pushes local annotation changes and pulls changes since the cursor. */
    suspend fun syncAnnotations(request: AnnotationsSyncRequest): AnnotationsSyncResponse =
        call {
            val response =
                authenticatedPost("/mobile/v1/annotations/sync") {
                    setBody(request)
                }
            checkStatus(response)
            readJson(response)
        }

    /** Pushes local progress entries and pulls progress since the cursor. */
    suspend fun syncProgress(request: ProgressSyncRequest): ProgressSyncResponse =
        call {
            val response =
                authenticatedPost("/mobile/v1/progress/sync") {
                    setBody(request)
                }
            checkStatus(response)
            readJson(response)
        }

    /**
     * Opens a book file stream, optionally resuming at [rangeStart] bytes. When
     * [ifRange] is the entity tag from the saved part and the file changed on the
     * server, the server answers 200 with the whole file instead of 206; the
     * caller must then restart from byte zero.
     */
    suspend fun streamBookFile(
        bookId: String,
        rangeStart: Long? = null,
        ifRange: String? = null,
        consume: suspend (BookFileResponse) -> Unit,
    ) {
        call {
            val token = tokenOrFail()
            client
                .prepareGet(url("/mobile/v1/books/${bookId.encodeURLPathPart()}/file")) {
                    header(HttpHeaders.Authorization, "Bearer $token")
                    accept(ContentType.Application.OctetStream)
                    if (rangeStart != null) header(HttpHeaders.Range, "bytes=$rangeStart-")
                    if (ifRange != null) header(HttpHeaders.IfRange, ifRange)
                    timeout {
                        requestTimeoutMillis = HttpTimeoutConfig.INFINITE_TIMEOUT_MS
                    }
                }.execute { response ->
                    val status = response.status.value
                    checkStatus(response)
                    if (status != 200 && status != 206) throw NostosError.ServerError(status)
                    val contentRange = response.headers[HttpHeaders.ContentRange]
                    val headerLength = response.headers[HttpHeaders.ContentLength]?.toLongOrNull()
                    val rangeLength = if (status == 206) parseRangeLength(contentRange) else null
                    val total =
                        if (status == 206) {
                            parseTotalLength(contentRange)
                                ?: (rangeStart?.let { start -> rangeLength?.let { start + it } })
                                ?: headerLength
                        } else {
                            headerLength ?: parseTotalLength(contentRange)
                        }
                    val contentLength =
                        if (status == 200) {
                            headerLength
                        } else {
                            rangeLength ?: headerLength
                        }
                    val rawBody = response.bodyAsChannel()
                    val bodyResponse =
                        BookFileResponse(
                            status = status,
                            etag = response.headers[HttpHeaders.ETag],
                            totalLength = total,
                            contentLength = contentLength,
                            contentRange = contentRange,
                            body = rawBody,
                        )
                    if (contentLength != null && response.headers[HttpHeaders.ContentEncoding] == null) {
                        streamExactLengthBody(rawBody, contentLength) { wrapped ->
                            consume(bodyResponse.copy(body = wrapped))
                        }
                    } else {
                        consume(bodyResponse)
                    }
                }
        }
    }

    /**
     * Opens a multi-track audiobook track stream, optionally resuming at
     * [rangeStart] bytes. Follows the same range and etag rules as
     * [streamBookFile].
     */
    suspend fun streamAudioTrack(
        bookId: String,
        trackIndex: Int,
        rangeStart: Long? = null,
        ifRange: String? = null,
        consume: suspend (BookFileResponse) -> Unit,
    ) {
        call {
            val token = tokenOrFail()
            client
                .prepareGet(
                    url("/mobile/v1/books/${bookId.encodeURLPathPart()}/tracks/$trackIndex"),
                ) {
                    header(HttpHeaders.Authorization, "Bearer $token")
                    accept(ContentType.Any)
                    if (rangeStart != null) header(HttpHeaders.Range, "bytes=$rangeStart-")
                    if (ifRange != null) header(HttpHeaders.IfRange, ifRange)
                    timeout {
                        requestTimeoutMillis = HttpTimeoutConfig.INFINITE_TIMEOUT_MS
                    }
                }.execute { response ->
                    val status = response.status.value
                    checkStatus(response)
                    if (status != 200 && status != 206) throw NostosError.ServerError(status)
                    val contentRange = response.headers[HttpHeaders.ContentRange]
                    val headerLength = response.headers[HttpHeaders.ContentLength]?.toLongOrNull()
                    val rangeLength = if (status == 206) parseRangeLength(contentRange) else null
                    val total =
                        if (status == 206) {
                            parseTotalLength(contentRange)
                                ?: (rangeStart?.let { start -> rangeLength?.let { start + it } })
                                ?: headerLength
                        } else {
                            headerLength ?: parseTotalLength(contentRange)
                        }
                    val contentLength = if (status == 200) headerLength else rangeLength ?: headerLength
                    val rawBody = response.bodyAsChannel()
                    val bodyResponse =
                        BookFileResponse(
                            status = status,
                            etag = response.headers[HttpHeaders.ETag],
                            totalLength = total,
                            contentLength = contentLength,
                            contentRange = contentRange,
                            body = rawBody,
                        )
                    if (contentLength != null && response.headers[HttpHeaders.ContentEncoding] == null) {
                        streamExactLengthBody(rawBody, contentLength) { wrapped ->
                            consume(bodyResponse.copy(body = wrapped))
                        }
                    } else {
                        consume(bodyResponse)
                    }
                }
        }
    }

    /** Downloads a cover, optionally as a thumbnail of [width] pixels. */
    suspend fun fetchCover(
        bookId: String,
        width: Int? = null,
    ): ByteArray =
        call {
            val token = tokenOrFail()
            val response =
                client.get(url("/mobile/v1/books/${bookId.encodeURLPathPart()}/cover")) {
                    header(HttpHeaders.Authorization, "Bearer $token")
                    if (width != null) parameter("width", width)
                }
            checkStatus(response)
            try {
                response.body<ByteArray>()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (failure: Throwable) {
                throw NostosError.MalformedAnswer(failure)
            }
        }

    /**
     * Reads which natural voices the paired server offers for [language].
     * A host without a server voice answers `available = false` with a reason.
     */
    suspend fun readAloudStatus(language: String?): ReadAloudStatusDto =
        call {
            val response =
                authenticatedGet("/mobile/v1/read-aloud/status") {
                    if (!language.isNullOrBlank()) parameter("language", language)
                }
            checkStatus(response)
            readJson(response)
        }

    /**
     * Renders [text] as one sentence of audio and returns the bytes as the
     * server sent them. The text is never logged. A refusal keeps the server's
     * stable code on [NostosError.ServerError.code], which the reader uses to
     * choose its fallback notice.
     */
    suspend fun readAloudSpeech(
        text: String,
        voice: String? = null,
        language: String? = null,
    ): ByteArray =
        call {
            val token = tokenOrFail()
            val body =
                NostosJson.encodeToString(
                    ReadAloudSpeechRequest.serializer(),
                    ReadAloudSpeechRequest(text = text, voice = voice, language = language),
                )
            val response =
                client.post(url("/mobile/v1/read-aloud/speech")) {
                    header(HttpHeaders.Authorization, "Bearer $token")
                    contentType(ContentType.Application.Json)
                    accept(ContentType.Any)
                    setBody(TextContent(body, ContentType.Application.Json))
                }
            val status = response.status.value
            if (status in 200..299) {
                try {
                    response.body<ByteArray>()
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (failure: Throwable) {
                    if (isMalformed(failure)) throw NostosError.MalformedAnswer(failure)
                    throw wrapFailure(failure)
                }
            } else {
                val detail =
                    try {
                        val text = response.bodyAsChannel().toByteArray().decodeToString()
                        runCatching { NostosJson.decodeFromString(ErrorResponse.serializer(), text) }.getOrNull()
                    } catch (cancellation: CancellationException) {
                        throw cancellation
                    } catch (_: Throwable) {
                        null
                    }
                throw NostosError.ServerError(
                    status = status,
                    detail = detail?.error?.takeIf { it.isNotBlank() },
                    code = detail?.code?.takeIf { it.isNotBlank() },
                )
            }
        }

    /**
     * Reads the read-along sync status for a `(textBookId, audioBookId)` pair.
     * Unavailable or not started pairs answer [BookSyncStatus.NOT_STARTED].
     */
    suspend fun readAlongStatus(
        textBookId: String,
        audioBookId: String,
    ): BookSyncStatusDto =
        call {
            val response =
                authenticatedGet(
                    "/mobile/v1/books/${textBookId.encodeURLPathPart()}/sync/${audioBookId.encodeURLPathPart()}/status",
                )
            checkStatus(response)
            readJson(response)
        }

    /**
     * Opts in to preparing (or re-preparing) the dense read-along sync map for
     * a pair. The server answers 202 when queued or 200 when the current map
     * already answers. A refusal keeps its status and safe message.
     */
    suspend fun prepareReadAlong(
        textBookId: String,
        audioBookId: String,
        request: PrepareBookSyncRequest = PrepareBookSyncRequest(),
    ): BookSyncStatusDto =
        call {
            val response =
                authenticatedPost(
                    "/mobile/v1/books/${textBookId.encodeURLPathPart()}/sync/${audioBookId.encodeURLPathPart()}/prepare",
                ) {
                    setBody(request)
                }
            checkStatus(response)
            readJson(response)
        }

    /**
     * Finds the audio moment for the visible text [excerpt] of [textBookId]
     * inside [targetBookId]. A refusal keeps its status and safe message.
     */
    suspend fun locateAudio(
        textBookId: String,
        targetBookId: String,
        excerpt: String,
    ): LocateAudioResponse =
        call {
            val response =
                authenticatedPost(
                    "/mobile/v1/books/${textBookId.encodeURLPathPart()}/alignment/locate-audio",
                ) {
                    setBody(LocateAudioRequest(targetBookId = targetBookId, excerpt = excerpt))
                }
            checkStatus(response)
            readJson(response)
        }

    /**
     * Finds the ebook place in [targetBookId] for [positionSeconds] of
     * [audioBookId]. A refusal keeps its status and safe message.
     */
    suspend fun locateText(
        audioBookId: String,
        targetBookId: String,
        positionSeconds: Double,
    ): LocateTextResponse =
        call {
            val response =
                authenticatedPost(
                    "/mobile/v1/books/${audioBookId.encodeURLPathPart()}/alignment/locate-text",
                ) {
                    setBody(
                        LocateTextRequest(
                            targetBookId = targetBookId,
                            positionSeconds = positionSeconds,
                        ),
                    )
                }
            checkStatus(response)
            readJson(response)
        }

    /**
     * Fetches the dense read-along sync map for a pair. Sends [ifNoneMatch]
     * as `If-None-Match`, so an unchanged map answers [SyncMapFetchResult.NotModified].
     */
    suspend fun readAlongMap(
        textBookId: String,
        audioBookId: String,
        ifNoneMatch: String? = null,
    ): SyncMapFetchResult =
        call {
            val token = tokenOrFail()
            val response =
                client.get(
                    url("/mobile/v1/books/${textBookId.encodeURLPathPart()}/sync/${audioBookId.encodeURLPathPart()}/map"),
                ) {
                    header(HttpHeaders.Authorization, "Bearer $token")
                    accept(ContentType.Application.Json)
                    if (!ifNoneMatch.isNullOrBlank()) {
                        header(HttpHeaders.IfNoneMatch, quoteEtag(ifNoneMatch))
                    }
                }
            val status = response.status.value
            when {
                status == 304 -> {
                    SyncMapFetchResult.NotModified
                }

                status in 200..299 -> {
                    val map = readJson<SyncMapDocumentDto>(response)
                    SyncMapFetchResult.Modified(
                        map = map,
                        etag = normalizeEtag(response.headers[HttpHeaders.ETag]),
                    )
                }

                else -> {
                    checkStatus(response)
                    throw NostosError.MalformedAnswer()
                }
            }
        }

    private fun quoteEtag(raw: String): String {
        val trimmed = raw.trim().removePrefix("W/")
        return if (trimmed.startsWith("\"") && trimmed.endsWith("\"")) trimmed else "\"$trimmed\""
    }

    private fun normalizeEtag(raw: String?): String? {
        val trimmed = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val unquoted = trimmed.removePrefix("W/").trim().trim('"')
        return unquoted.takeIf { it.isNotEmpty() }
    }

    /** Reads the whole To read list. */
    suspend fun readingList(): ReadingListResponse =
        call {
            val response = authenticatedGet("/mobile/v1/reading-list")
            checkStatus(response)
            readJson(response)
        }

    /** Creates a To read list entry and returns it with its server id. */
    suspend fun createReadingListEntry(request: SaveReadingListRequest): ReadingListEntryDto =
        call {
            val response =
                authenticatedPost("/mobile/v1/reading-list") {
                    setBody(request)
                }
            checkStatus(response)
            readJson(response)
        }

    /** Edits a To read list entry and returns the saved row. */
    suspend fun updateReadingListEntry(
        id: String,
        request: SaveReadingListRequest,
    ): ReadingListEntryDto =
        call {
            val response =
                authenticatedJson("PATCH", "/mobile/v1/reading-list/${id.encodeURLPathPart()}") {
                    setBody(request)
                }
            checkStatus(response)
            readJson(response)
        }

    /** Replaces the Next up shelf order and returns the full list. */
    suspend fun reorderReadingList(ids: List<String>): ReadingListResponse =
        call {
            val response =
                authenticatedJson("PUT", "/mobile/v1/reading-list/order") {
                    setBody(ReadingListOrderRequest(ids = ids, order = ids))
                }
            checkStatus(response)
            readJson(response)
        }

    /** Deletes one To read list entry. */
    suspend fun deleteReadingListEntry(id: String) {
        call {
            val response =
                authenticatedJson("DELETE", "/mobile/v1/reading-list/${id.encodeURLPathPart()}") {}
            checkStatus(response)
        }
    }

    /** Links a To read entry to a library book, or unlinks it when [bookId] is null. */
    suspend fun linkReadingListEntry(
        id: String,
        bookId: String?,
    ): ReadingListEntryDto =
        call {
            val body =
                NostosExplicitNullsJson.encodeToString(
                    ReadingListLinkRequest.serializer(),
                    ReadingListLinkRequest(bookId = bookId),
                )
            val response =
                authenticatedJson("PUT", "/mobile/v1/reading-list/${id.encodeURLPathPart()}/link") {
                    setBody(TextContent(body, ContentType.Application.Json))
                }
            checkStatus(response)
            readJson(response)
        }

    /** Marks a To read entry as acquired: the server writes its reason note on [bookId] and removes the entry. */
    suspend fun markReadingListAcquired(
        id: String,
        bookId: String,
    ) {
        call {
            val response =
                authenticatedPost("/mobile/v1/reading-list/${id.encodeURLPathPart()}/acquired") {
                    setBody(ReadingListAcquiredRequest(bookId = bookId))
                }
            checkStatus(response)
        }
    }

    /** Reads the Writing Studio tree metadata (folders and documents, without content). */
    suspend fun writings(): WritingsResponse =
        call {
            val response = authenticatedGet("/mobile/v1/writings")
            checkStatus(response)
            readJson(response)
        }

    /** Reads one document or folder with its content. */
    suspend fun writing(id: String): WritingContentDto =
        call {
            val response = authenticatedGet("/mobile/v1/writings/${id.encodeURLPathPart()}")
            checkStatus(response)
            readJson(response)
        }

    /** Creates a folder or document. A client-made [CreateWritingRequest.id] makes a retry idempotent. */
    suspend fun createWriting(request: CreateWritingRequest): WritingDto =
        call {
            val response =
                authenticatedPost("/mobile/v1/writings") {
                    setBody(request)
                }
            checkStatus(response)
            readJson(response)
        }

    /** Reads the notes kept in one document. */
    suspend fun writingNotes(id: String): List<WritingNoteDto> =
        call {
            val response = authenticatedGet("/mobile/v1/writings/${id.encodeURLPathPart()}/notes")
            checkStatus(response)
            readJson(response)
        }

    /** Keeps one note in a document. A repeat answers 200 with the same kept note. */
    suspend fun attachWritingNote(
        writingId: String,
        noteId: String,
    ): WritingNoteDto =
        call {
            val response =
                authenticatedPost("/mobile/v1/writings/${writingId.encodeURLPathPart()}/notes") {
                    setBody(AddWritingNoteRequest(noteId = noteId))
                }
            checkStatus(response)
            readJson(response)
        }

    /** Removes one kept note from a document. A repeat answers 204. */
    suspend fun detachWritingNote(
        writingId: String,
        noteId: String,
    ) {
        call {
            val response =
                authenticatedJson(
                    "DELETE",
                    "/mobile/v1/writings/${writingId.encodeURLPathPart()}/notes/${noteId.encodeURLPathPart()}",
                ) {}
            checkStatus(response)
        }
    }

    /** Edits one book's metadata and reading fields and returns the full book. */
    suspend fun editBook(
        bookId: String,
        request: BookEditRequest,
    ): LibraryBookDto =
        call {
            val response =
                authenticatedJson("PATCH", "/mobile/v1/books/${bookId.encodeURLPathPart()}") {
                    setBody(request)
                }
            checkStatus(response)
            readJson(response)
        }

    /** Deletes one book. The server also answers 204 when it is already gone. */
    suspend fun deleteBook(bookId: String) {
        call {
            val response =
                authenticatedJson("DELETE", "/mobile/v1/books/${bookId.encodeURLPathPart()}") {}
            checkStatus(response)
        }
    }

    /** Uploads a cover image as raw bytes and returns the updated book. */
    suspend fun uploadCover(
        bookId: String,
        bytes: ByteArray,
        contentType: String,
    ): LibraryBookDto =
        call {
            val token = tokenOrFail()
            val mediaType = ContentType.parse(contentType)
            val response =
                client.put(url("/mobile/v1/books/${bookId.encodeURLPathPart()}/cover")) {
                    header(HttpHeaders.Authorization, "Bearer $token")
                    accept(ContentType.Application.Json)
                    setBody(ByteArrayContent(bytes, mediaType, HttpStatusCode.OK))
                }
            checkStatus(response)
            readJson(response)
        }

    /** Removes a cover and returns the updated book. */
    suspend fun deleteCover(bookId: String): LibraryBookDto =
        call {
            val response =
                authenticatedJson("DELETE", "/mobile/v1/books/${bookId.encodeURLPathPart()}/cover") {}
            checkStatus(response)
            readJson(response)
        }

    /** Creates a collection; a known client-made [CreateCollectionRequest.id] is retry safe. */
    suspend fun createCollection(request: CreateCollectionRequest): CollectionDto =
        call {
            val response =
                authenticatedPost("/mobile/v1/collections") {
                    setBody(request)
                }
            checkStatus(response)
            readJson(response)
        }

    /** Updates a collection's name and parent; a null parent is always sent. */
    suspend fun updateCollection(
        id: String,
        request: UpdateCollectionRequest,
    ): CollectionDto =
        call {
            val body = NostosExplicitNullsJson.encodeToString(UpdateCollectionRequest.serializer(), request)
            val response =
                authenticatedJson("PUT", "/mobile/v1/collections/${id.encodeURLPathPart()}") {
                    setBody(TextContent(body, ContentType.Application.Json))
                }
            checkStatus(response)
            readJson(response)
        }

    /** Deletes a collection. The server also answers 204 when it is already gone. */
    suspend fun deleteCollection(id: String) {
        call {
            val response =
                authenticatedJson("DELETE", "/mobile/v1/collections/${id.encodeURLPathPart()}") {}
            checkStatus(response)
        }
    }

    /** Links [bookId] into the work of [targetBookId]. */
    suspend fun linkWork(
        bookId: String,
        targetBookId: String,
    ): LibraryBookDto =
        call {
            val response =
                authenticatedPost("/mobile/v1/books/${bookId.encodeURLPathPart()}/work/link") {
                    setBody(LinkWorkRequest(targetBookId = targetBookId))
                }
            checkStatus(response)
            readJson(response)
        }

    /** Splits [bookId] out of its work into its own work. */
    suspend fun unlinkWork(bookId: String): LibraryBookDto =
        call {
            val response =
                authenticatedPost("/mobile/v1/books/${bookId.encodeURLPathPart()}/work/unlink") {}
            checkStatus(response)
            readJson(response)
        }

    /** Reads suggested other works that look like editions of [bookId]. */
    suspend fun workSuggestions(bookId: String): List<LibraryBookDto> =
        call {
            val response =
                authenticatedGet("/mobile/v1/books/${bookId.encodeURLPathPart()}/work/suggestions")
            checkStatus(response)
            readJson<WorkSuggestionsResponse>(response).books
        }

    /** Reads one page of Discover suggestions; another [seed] gives other books. */
    suspend fun discover(seed: Int): DiscoverResponseDto =
        call {
            val response =
                authenticatedGet("/mobile/v1/discover") {
                    parameter("seed", seed)
                }
            checkStatus(response)
            readJson(response)
        }

    /** Reads one suggested book: what the reader and their books say about it, and a description. */
    suspend fun discoverBook(
        title: String,
        author: String,
    ): DiscoverBookDto =
        call {
            val response =
                authenticatedGet("/mobile/v1/discover/book") {
                    parameter("title", title)
                    parameter("author", author)
                }
            checkStatus(response)
            readJson(response)
        }

    /** Free editions of exactly this book in the server's enabled catalogues. */
    suspend fun discoverCopies(
        title: String,
        author: String,
    ): List<DiscoverCopyDto> =
        call {
            val response =
                authenticatedGet("/mobile/v1/discover/copies") {
                    parameter("title", title)
                    parameter("author", author)
                }
            checkStatus(response)
            readJson<DiscoverCopiesDto>(response).copies
        }

    /** Queues the import of one free edition; the book arrives with a later library sync. */
    suspend fun importDiscoverCopy(
        providerId: String,
        externalId: String,
    ) {
        call {
            val response =
                authenticatedPost("/mobile/v1/discover/copies/import") {
                    setBody(DiscoverImportRequest(providerId = providerId, externalId = externalId))
                }
            checkStatus(response)
        }
    }

    /** Updates only the given Discover tuning fields and returns the saved preferences. */
    suspend fun updateDiscoverPreferences(request: UpdateDiscoverPreferencesRequest): DiscoverPreferencesDto =
        call {
            val response =
                authenticatedJson("PUT", "/mobile/v1/discover/preferences") {
                    setBody(request)
                }
            checkStatus(response)
            readJson(response)
        }

    /** Dismisses one Discover pick; the server answers 204. */
    suspend fun dismissDiscover(key: String) {
        call {
            val response =
                authenticatedPost("/mobile/v1/discover/dismiss") {
                    setBody(DiscoverDismissRequest(key = key))
                }
            checkStatus(response)
        }
    }

    /** Lets one dismissed Discover pick be suggested again; the server answers 204. */
    suspend fun restoreDiscover(key: String) {
        call {
            val response =
                authenticatedPost("/mobile/v1/discover/restore") {
                    setBody(DiscoverDismissRequest(key = key))
                }
            checkStatus(response)
        }
    }

    /** Resets Discover preferences and dismissed picks, returning the defaults. */
    suspend fun resetDiscover(): DiscoverPreferencesDto =
        call {
            val response = authenticatedPost("/mobile/v1/discover/reset") {}
            checkStatus(response)
            readJson(response)
        }

    /** Looks up book metadata for [isbn] on the paired server. */
    suspend fun lookupIsbn(isbn: String): IsbnLookupResponse =
        call {
            val response = authenticatedGet("/mobile/v1/books/lookup/${isbn.encodeURLPathPart()}")
            checkStatus(response)
            readJson(response)
        }

    /** Creates or matches a server book from phone metadata. */
    suspend fun createBook(request: CreateBookRequest): CreateBookResponse =
        call {
            val response =
                authenticatedPost("/mobile/v1/books") {
                    setBody(request)
                }
            checkStatus(response)
            readJson(response)
        }

    /** Starts a resumable file upload for a book; [replace] replaces an existing file. */
    suspend fun createBookUpload(
        bookId: String,
        request: UploadCreateRequest,
        replace: Boolean = false,
    ): UploadStatusResponse =
        call {
            val suffix = if (replace) "?replace=true" else ""
            val response =
                authenticatedPost("/mobile/v1/books/${bookId.encodeURLPathPart()}/file/uploads$suffix") {
                    setBody(request)
                }
            checkStatus(response)
            readJson(response)
        }

    /** Reads the current state and offset of a resumable upload. */
    suspend fun bookUploadStatus(
        bookId: String,
        uploadId: String,
    ): UploadStatusResponse =
        call {
            val response =
                authenticatedGet(
                    "/mobile/v1/books/${bookId.encodeURLPathPart()}/file/uploads/${uploadId.encodeURLPathPart()}",
                )
            checkStatus(response)
            readJson(response)
        }

    /** Appends one raw chunk at [offset] of a resumable upload. */
    suspend fun appendBookUploadChunk(
        bookId: String,
        uploadId: String,
        offset: Long,
        chunk: ByteArray,
    ): UploadStatusResponse =
        call {
            val token = tokenOrFail()
            val response =
                client.patch(
                    url("/mobile/v1/books/${bookId.encodeURLPathPart()}/file/uploads/${uploadId.encodeURLPathPart()}"),
                ) {
                    header(HttpHeaders.Authorization, "Bearer $token")
                    header("Upload-Offset", offset.toString())
                    header(HttpHeaders.ContentType, "application/octet-stream")
                    accept(ContentType.Application.Json)
                    setBody(chunk)
                }
            checkStatus(response)
            readJson(response)
        }

    /** Completes a resumable upload after every byte was sent. */
    suspend fun completeBookUpload(
        bookId: String,
        uploadId: String,
    ): UploadCompleteResponse =
        call {
            val response =
                authenticatedPost(
                    "/mobile/v1/books/${bookId.encodeURLPathPart()}/file/uploads/${uploadId.encodeURLPathPart()}/complete",
                ) {
                    // The server checks and stores the whole file before it answers.
                    timeout {
                        requestTimeoutMillis = COMPLETE_UPLOAD_TIMEOUT_MILLIS
                        socketTimeoutMillis = COMPLETE_UPLOAD_TIMEOUT_MILLIS
                    }
                }
            checkStatus(response)
            readJson(response)
        }

    /** Deletes an unfinished resumable upload on the server. */
    suspend fun deleteBookUpload(
        bookId: String,
        uploadId: String,
    ) {
        call {
            val response =
                authenticatedJson(
                    "DELETE",
                    "/mobile/v1/books/${bookId.encodeURLPathPart()}/file/uploads/${uploadId.encodeURLPathPart()}",
                ) {}
            checkStatus(response)
        }
    }

    /** Asks whether the paired server can run the assistant. */
    suspend fun assistantStatus(): AssistantStatusWire =
        call {
            val response = authenticatedGet("/mobile/v1/assistant/status")
            checkStatus(response)
            readAssistantJson(response, AssistantStatusWire.serializer())
        }

    /**
     * Uploads one recorded voice clip to the paired server's transcription
     * route. The audio is sent as multipart `file` with its recording filename
     * and content type; the server answers with the trimmed text.
     */
    suspend fun transcribeAssistantAudio(
        audio: ByteArray,
        fileName: String,
        contentType: String,
        language: String? = null,
    ): AssistantTranscriptionResponseWire =
        call {
            val token = tokenOrFail()
            val response =
                client.post(url("/mobile/v1/assistant/transcribe")) {
                    header(HttpHeaders.Authorization, "Bearer $token")
                    accept(ContentType.Application.Json)
                    setBody(
                        MultiPartFormDataContent(
                            formData {
                                append(
                                    key = "file",
                                    value = audio,
                                    headers =
                                        Headers.build {
                                            append(HttpHeaders.ContentType, contentType)
                                            append(HttpHeaders.ContentDisposition, "filename=\"$fileName\"")
                                        },
                                )
                                if (!language.isNullOrBlank()) {
                                    append("language", language)
                                }
                            },
                        ),
                    )
                }
            checkStatus(response)
            readAssistantJson(response, AssistantTranscriptionResponseWire.serializer())
        }

    /** Turns a photographed page and the reader's words into a saved highlight with a note. */
    suspend fun capturePage(
        bookId: String,
        request: PageCaptureRequestWire,
    ): PageCaptureResponseWire =
        call {
            val token = tokenOrFail()
            val body = AssistantJson.encodeToString(PageCaptureRequestWire.serializer(), request)
            val response =
                client.post(url("/mobile/v1/books/${bookId.encodeURLPathPart()}/page-captures")) {
                    header(HttpHeaders.Authorization, "Bearer $token")
                    accept(ContentType.Application.Json)
                    setBody(TextContent(body, ContentType.Application.Json))
                    // A model reads the page: slower than an ordinary request.
                    timeout {
                        requestTimeoutMillis = PAGE_CAPTURE_TIMEOUT_MILLIS
                        socketTimeoutMillis = PAGE_CAPTURE_TIMEOUT_MILLIS
                    }
                }
            checkStatus(response)
            readAssistantJson(response, PageCaptureResponseWire.serializer())
        }

    /**
     * Sends one assistant turn and returns the ordered NDJSON events as they
     * arrive. The stream is finite: the server ends it after a terminal event.
     */
    fun streamAssistantTurn(request: AssistantTurnRequestWire): Flow<AssistantTurnEventWire> =
        flow {
            val token = tokenOrFail()
            val body = AssistantJson.encodeToString(AssistantTurnRequestWire.serializer(), request)
            try {
                client
                    .preparePost(url("/mobile/v1/assistant/turn/stream")) {
                        header(HttpHeaders.Authorization, "Bearer $token")
                        accept(ContentType.parse("application/x-ndjson"))
                        setBody(TextContent(body, ContentType.Application.Json))
                        timeout {
                            requestTimeoutMillis = HttpTimeoutConfig.INFINITE_TIMEOUT_MS
                            socketTimeoutMillis = HttpTimeoutConfig.INFINITE_TIMEOUT_MS
                        }
                    }.execute { response ->
                        checkStatus(response)
                        val channel = response.bodyAsChannel()
                        while (true) {
                            val line = channel.readLine() ?: break
                            val trimmed = line.trim()
                            if (trimmed.isEmpty()) continue
                            val event =
                                try {
                                    AssistantJson.decodeFromString(AssistantTurnEventWire.serializer(), trimmed)
                                } catch (cancellation: CancellationException) {
                                    throw cancellation
                                } catch (failure: Throwable) {
                                    throw NostosError.MalformedAnswer(failure)
                                }
                            this@flow.emit(event)
                        }
                    }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: NostosError) {
                throw error
            } catch (failure: Throwable) {
                if (isMalformed(failure)) throw NostosError.MalformedAnswer(failure)
                throw wrapFailure(failure)
            }
        }

    /** Non-streaming fallback that returns the terminal response directly. */
    suspend fun assistantTurn(request: AssistantTurnRequestWire): AssistantTurnResponseWire =
        call {
            val body = AssistantJson.encodeToString(AssistantTurnRequestWire.serializer(), request)
            val response = authenticatedAssistantPost("/mobile/v1/assistant/turn", body)
            checkStatus(response)
            readAssistantJson(response, AssistantTurnResponseWire.serializer())
        }

    /** Stops one in-flight logical turn and its server-side work. */
    suspend fun cancelAssistantTurn(
        conversationId: String,
        turnId: String,
    ): AssistantTurnCancelWire =
        call {
            val body =
                AssistantJson.encodeToString(
                    AssistantTurnCancelRequestWire.serializer(),
                    AssistantTurnCancelRequestWire(conversationId = conversationId, turnId = turnId),
                )
            val response = authenticatedAssistantPost("/mobile/v1/assistant/turn/cancel", body)
            checkStatus(response)
            readAssistantJson(response, AssistantTurnCancelWire.serializer())
        }

    /** Applies a reviewed changeset, leaving out any excluded step indexes. */
    suspend fun applyAssistantChangeset(
        changesetId: String,
        request: AssistantChangesetApplyRequestWire,
    ): AssistantChangesetActionResponseWire =
        call {
            val body = AssistantJson.encodeToString(AssistantChangesetApplyRequestWire.serializer(), request)
            val response =
                authenticatedAssistantPost(
                    "/mobile/v1/assistant/changesets/${changesetId.encodeURLPathPart()}/apply",
                    body,
                )
            checkStatus(response)
            readAssistantJson(response, AssistantChangesetActionResponseWire.serializer())
        }

    /** Sets a review changeset aside without applying anything. */
    suspend fun discardAssistantChangeset(
        changesetId: String,
        actionToken: String,
    ): AssistantChangesetActionResponseWire =
        call {
            val body =
                AssistantJson.encodeToString(
                    AssistantChangesetTokenRequestWire.serializer(),
                    AssistantChangesetTokenRequestWire(actionToken = actionToken),
                )
            val response =
                authenticatedAssistantPost(
                    "/mobile/v1/assistant/changesets/${changesetId.encodeURLPathPart()}/discard",
                    body,
                )
            checkStatus(response)
            readAssistantJson(response, AssistantChangesetActionResponseWire.serializer())
        }

    /** Reverts the parts of an applied changeset that still match apply time. */
    suspend fun undoAssistantChangeset(
        changesetId: String,
        actionToken: String,
    ): AssistantChangesetActionResponseWire =
        call {
            val body =
                AssistantJson.encodeToString(
                    AssistantChangesetTokenRequestWire.serializer(),
                    AssistantChangesetTokenRequestWire(actionToken = actionToken),
                )
            val response =
                authenticatedAssistantPost(
                    "/mobile/v1/assistant/changesets/${changesetId.encodeURLPathPart()}/undo",
                    body,
                )
            checkStatus(response)
            readAssistantJson(response, AssistantChangesetActionResponseWire.serializer())
        }

    private suspend fun authenticatedAssistantPost(
        path: String,
        jsonBody: String,
    ): HttpResponse {
        val token = tokenOrFail()
        return client.post(url(path)) {
            header(HttpHeaders.Authorization, "Bearer $token")
            accept(ContentType.Application.Json)
            setBody(TextContent(jsonBody, ContentType.Application.Json))
        }
    }

    private suspend fun <T> readAssistantJson(
        response: HttpResponse,
        serializer: KSerializer<T>,
    ): T {
        val text =
            try {
                response.bodyAsChannel().toByteArray().decodeToString()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (failure: Throwable) {
                if (isMalformed(failure)) throw NostosError.MalformedAnswer(failure)
                throw wrapFailure(failure)
            }
        return try {
            AssistantJson.decodeFromString(serializer, text)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (failure: Throwable) {
            throw NostosError.MalformedAnswer(failure)
        }
    }

    /**
     * Sends an authenticated JSON request with an arbitrary method, for the
     * PATCH, PUT and DELETE routes that have no dedicated Ktor shortcut here.
     */
    private suspend fun authenticatedJson(
        method: String,
        path: String,
        configure: HttpRequestBuilder.() -> Unit,
    ): HttpResponse {
        val token = tokenOrFail()
        val builder: HttpRequestBuilder.() -> Unit = {
            header(HttpHeaders.Authorization, "Bearer $token")
            contentType(ContentType.Application.Json)
            accept(ContentType.Application.Json)
            configure()
        }
        return when (method) {
            "PATCH" -> client.patch(url(path), builder)
            "PUT" -> client.put(url(path), builder)
            "DELETE" -> client.delete(url(path), builder)
            else -> error("Unsupported method: $method")
        }
    }

    private suspend fun authenticatedGet(
        path: String,
        configure: HttpRequestBuilder.() -> Unit = {},
    ): HttpResponse {
        val token = tokenOrFail()
        return client.get(url(path)) {
            header(HttpHeaders.Authorization, "Bearer $token")
            accept(ContentType.Application.Json)
            configure()
        }
    }

    private suspend fun authenticatedPost(
        path: String,
        configure: HttpRequestBuilder.() -> Unit,
    ): HttpResponse {
        val token = tokenOrFail()
        return client.post(url(path)) {
            header(HttpHeaders.Authorization, "Bearer $token")
            contentType(ContentType.Application.Json)
            accept(ContentType.Application.Json)
            configure()
        }
    }

    private suspend fun tokenOrFail(): String = tokenProvider() ?: throw NostosError.Unauthorised

    private fun url(path: String): String = base + path

    /**
     * A 404 or 405 on `/mobile/v1/capabilities` may be an older Nostos server
     * that has no mobile routes yet, or a different site. Prove which by asking
     * the anonymous runtime capabilities route that every supported Nostos
     * ships. A non-Nostos server fails this probe.
     */
    private suspend fun looksLikeNostosWithoutMobileRoutes(): Boolean =
        try {
            val response = client.get(url("/api/runtime/capabilities"))
            if (response.status.value != 200) {
                false
            } else {
                val text = response.bodyAsChannel().toByteArray().decodeToString()
                val probe = NostosJson.decodeFromString(RuntimeCapabilitiesProbe.serializer(), text)
                probe.deploymentMode == "Cloud" || probe.deploymentMode == "SelfHosted"
            }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Throwable) {
            false
        }

    private fun validateUrl(url: URLBuilder) {
        val scheme = url.protocol.name.lowercase()
        if (scheme != "http" && scheme != "https") {
            throw NostosError.InsecureAddress(url.host)
        }
        if (scheme == "http" && !ServerAddressParser.isPrivateHost(url.host)) {
            throw NostosError.InsecureAddress(url.host)
        }
    }

    private suspend fun checkStatus(response: HttpResponse) {
        val status = response.status.value
        if (status in 200..299) return
        if (status == 401) throw NostosError.Unauthorised
        if (status == 403) throw NostosError.Forbidden
        if (status == 429) {
            val retryAfter =
                IsoTime.parseRetryAfterSeconds(
                    response.headers[HttpHeaders.RetryAfter],
                    clock.nowMillis(),
                )
            throw NostosError.RateLimited(retryAfterSeconds = retryAfter)
        }
        val detail =
            try {
                val text = response.bodyAsChannel().toByteArray().decodeToString()
                runCatching {
                    NostosJson.decodeFromString(ErrorResponse.serializer(), text).error
                }.getOrNull()?.takeIf { it.isNotBlank() }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Throwable) {
                null
            }
        throw NostosError.ServerError(status, detail)
    }

    private suspend inline fun <reified T> readJson(response: HttpResponse): T =
        try {
            response.body<T>()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: NostosError) {
            throw error
        } catch (failure: Throwable) {
            if (failure is IOException) throw wrapFailure(failure)
            if (isMalformed(failure)) throw NostosError.MalformedAnswer(failure)
            throw wrapFailure(failure)
        }

    private suspend fun <T> call(block: suspend () -> T): T =
        try {
            block()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: NostosError) {
            throw error
        } catch (failure: Throwable) {
            if (isMalformed(failure)) throw NostosError.MalformedAnswer(failure)
            throw wrapFailure(failure)
        }

    private fun isMalformed(failure: Throwable): Boolean =
        failure is SerializationException ||
            generateSequence(failure) { it.cause }
                .take(6)
                .any {
                    val name = it::class.simpleName.orEmpty()
                    name.contains("Json") || name.contains("Transformation")
                }

    private fun parseTotalLength(contentRange: String?): Long? {
        val text = contentRange ?: return null
        val slash = text.lastIndexOf('/')
        if (slash < 0 || slash == text.lastIndex) return null
        return text.substring(slash + 1).trim().toLongOrNull()
    }

    private fun parseRangeLength(contentRange: String?): Long? {
        val text = contentRange ?: return null
        if (!text.startsWith("bytes ")) return null
        val range = text.substring(6).substringBefore('/')
        val dash = range.indexOf('-')
        if (dash <= 0) return null
        val start = range.substring(0, dash).trim().toLongOrNull() ?: return null
        val end = range.substring(dash + 1).trim().toLongOrNull() ?: return null
        return if (end >= start) end - start + 1 else null
    }

    companion object {
        /** The only protocol version this app speaks. */
        const val PROTOCOL_VERSION = "1"

        /** Response header with the server's library revision on 200 and 304. */
        const val REVISION_HEADER = "X-Nostos-Revision"

        /** The largest page the library route accepts. */
        const val MAX_LIBRARY_PAGE_LIMIT = 200

        /** The page size the app asks for. */
        const val DEFAULT_LIBRARY_PAGE_LIMIT = 200

        /** How long the server may take to check and store an uploaded file. */
        private const val COMPLETE_UPLOAD_TIMEOUT_MILLIS = 5 * 60 * 1000L

        /** How long a model may take to read a photographed page. */
        private const val PAGE_CAPTURE_TIMEOUT_MILLIS = 2 * 60 * 1000L

        /** Features a server must list before the app can sync with it. */
        val REQUIRED_FEATURES: Set<String> =
            setOf(
                "pairing",
                "topics",
                "annotations",
                "progress",
                "files",
                "library",
                "collections",
            )
    }
}

@Serializable
private data class RuntimeCapabilitiesProbe(
    val deploymentMode: String? = null,
)

/**
 * Streams [raw] to [consume] through a [ByteChannel] and fails with an
 * [IOException] when the body ends before its declared `Content-Length`.
 * This also turns a cut connection into a failure instead of a short body
 * that looks like a complete download.
 */
private suspend fun streamExactLengthBody(
    raw: ByteReadChannel,
    expectedBytes: Long,
    consume: suspend (ByteReadChannel) -> Unit,
) {
    val channel = ByteChannel(autoFlush = true)
    coroutineScope {
        val pump =
            launch {
                val buffer = ByteArray(8192)
                var total = 0L
                try {
                    while (true) {
                        val read = raw.readAvailable(buffer, 0, buffer.size)
                        if (read < 0) break
                        if (read == 0) continue
                        channel.writeFully(buffer, 0, read)
                        total += read
                    }
                    if (total < expectedBytes) {
                        throw IOException("response body ended after $total of $expectedBytes bytes")
                    }
                    channel.flushAndClose()
                } catch (cancellation: CancellationException) {
                    if (!currentCoroutineContext().isActive) throw cancellation
                    val failure = IOException("response body read failed", cancellation)
                    channel.cancel(failure)
                    throw failure
                } catch (failure: Throwable) {
                    channel.cancel(failure)
                    throw failure
                }
            }
        try {
            consume(channel)
        } finally {
            pump.cancel()
        }
    }
}
