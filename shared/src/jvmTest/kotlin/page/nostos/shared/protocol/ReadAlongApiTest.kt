package page.nostos.shared.protocol

import kotlinx.coroutines.runBlocking
import page.nostos.shared.repository.ServerFeatures
import page.nostos.shared.support.FakeNostosServer
import page.nostos.shared.support.FakeResponse
import page.nostos.shared.support.MutableClock
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Read-along status, prepare and map against the fake paired server. */
class ReadAlongApiTest {
    private fun api(
        server: FakeNostosServer,
        token: String = server.issueToken(),
    ): NostosApi =
        NostosApi(
            baseUrl = "https://nostos.test",
            engine = server.createEngine(),
            tokenProvider = { token },
            clock = MutableClock(),
        )

    private val textId = "01980000-0000-7000-8000-000000000001"
    private val audioId = "01980000-0000-7000-8000-000000000002"

    @Test
    fun statusReadsTheWebPayloadFieldsAndPath() =
        runBlocking {
            val server = FakeNostosServer(MutableClock())
            server.readAlongStatus =
                BookSyncStatusDto(
                    status = BookSyncStatus.READY,
                    stale = false,
                    sttAvailable = true,
                    completedChunks = 2,
                    totalChunks = 2,
                    cueCount = 17,
                    coverageRatio = 0.96,
                    etag = "etag-ready",
                    errorCode = null,
                    errorMessage = null,
                    updatedAtUtc = "2026-12-01T00:00:00Z",
                    completedAtUtc = "2026-12-01T00:00:00Z",
                )
            val api = api(server)

            val status = api.readAlongStatus(textId, audioId)

            assertEquals(BookSyncStatus.READY, status.status)
            assertFalse(status.stale)
            assertTrue(status.sttAvailable)
            assertEquals(2, status.completedChunks)
            assertEquals(2, status.totalChunks)
            assertEquals(17, status.cueCount)
            assertEquals(0.96, status.coverageRatio)
            assertEquals("etag-ready", status.etag)
            assertEquals("2026-12-01T00:00:00Z", status.completedAtUtc)
            assertFalse(status.inProgress)
            val request = server.requestLog.single()
            assertEquals("GET", request.method)
            assertEquals("/mobile/v1/books/$textId/sync/$audioId/status", request.path)
        }

    @Test
    fun prepareSendsTheSnakeCaseBodyAndAcceptsQueued() =
        runBlocking {
            val server = FakeNostosServer(MutableClock())
            server.readAlongPreparedStatus =
                BookSyncStatusDto(
                    status = BookSyncStatus.QUEUED,
                    sttAvailable = true,
                    totalChunks = 4,
                )
            val api = api(server)

            val status =
                api.prepareReadAlong(
                    textId,
                    audioId,
                    PrepareBookSyncRequest(
                        priorityAudioSeconds = 12.5,
                        prioritySpineIndex = 1,
                        force = false,
                    ),
                )

            assertEquals(BookSyncStatus.QUEUED, status.status)
            assertEquals(4, status.totalChunks)
            val request = server.requestLog.single()
            assertEquals("POST", request.method)
            assertEquals("/mobile/v1/books/$textId/sync/$audioId/prepare", request.path)
            val rawBody = request.body.decodeToString()
            assertTrue(rawBody.contains("\"priority_audio_seconds\":12.5"), rawBody)
            assertTrue(rawBody.contains("\"priority_spine_index\":1"), rawBody)
            assertFalse(rawBody.contains("priorityAudioSeconds"))
            val sent = server.readAlongPrepareRequests.single()
            assertEquals(textId, sent.textBookId)
            assertEquals(audioId, sent.audioBookId)
            assertEquals(12.5, sent.request.priorityAudioSeconds)
            assertEquals(1, sent.request.prioritySpineIndex)
            assertFalse(sent.request.force)
        }

    @Test
    fun prepareAcceptsAReadyAnswerWith200AndAnEmptyBody() =
        runBlocking {
            val server = FakeNostosServer(MutableClock())
            server.readAlongPrepareStatus = 200
            server.readAlongPreparedStatus =
                BookSyncStatusDto(status = BookSyncStatus.READY, sttAvailable = true, cueCount = 2)
            val api = api(server)

            val status = api.prepareReadAlong(textId, audioId)

            assertEquals(BookSyncStatus.READY, status.status)
            val sent = server.readAlongPrepareRequests.single()
            assertNull(sent.request.priorityAudioSeconds)
            assertNull(sent.request.prioritySpineIndex)
            assertFalse(sent.request.force)
        }

    @Test
    fun prepareReportsAConflictWithTheServersMessage() =
        runBlocking {
            val server = FakeNostosServer(MutableClock())
            server.readAlongPrepareFailure = {
                FakeResponse(
                    status = 409,
                    headers = mapOf("Content-Type" to "application/json"),
                    body = """{"error":"The sync map changed. Try again."}""".toByteArray(),
                )
            }
            val api = api(server)

            val failure =
                assertFailsWith<NostosError.ServerError> {
                    api.prepareReadAlong(textId, audioId, PrepareBookSyncRequest(force = true))
                }

            assertEquals(409, failure.status)
            assertEquals("The sync map changed. Try again.", failure.detail)
            assertTrue(
                server.readAlongPrepareRequests
                    .single()
                    .request.force,
            )
        }

    @Test
    fun prepareReportsUnavailableSpeechToTextWith503() =
        runBlocking {
            val server = FakeNostosServer(MutableClock())
            server.readAlongPrepareFailure = {
                FakeResponse(
                    status = 503,
                    headers = mapOf("Content-Type" to "application/json"),
                    body =
                        """{"error":"Speech-to-text is not configured for read-along sync."}"""
                            .toByteArray(),
                )
            }
            val api = api(server)

            val failure =
                assertFailsWith<NostosError.ServerError> {
                    api.prepareReadAlong(textId, audioId)
                }

            assertEquals(503, failure.status)
            assertEquals("Speech-to-text is not configured for read-along sync.", failure.detail)
        }

    @Test
    fun mapReturnsTheDocumentWithItsEtagAndAnswersNotModified() =
        runBlocking {
            val server = FakeNostosServer(MutableClock())
            server.readAlongMapEtag = "map-etag-1"
            server.readAlongMap =
                SyncMapDocumentDto(
                    version = 1,
                    textBookId = textId,
                    audioBookId = audioId,
                    textRevision = "t1",
                    audioRevision = "a1",
                    generatorVersion = "nostos-sync-v1",
                    isPartial = false,
                    totalAudioSeconds = 600.0,
                    coverageRatio = 0.96,
                    cues =
                        listOf(
                            SyncMapCueDto(
                                startMs = 1000,
                                endMs = 4000,
                                spineIndex = 0,
                                resourceHref = "ch1.xhtml",
                                startOffset = 0,
                                endOffset = 16,
                                globalStartOffset = 0,
                                globalEndOffset = 16,
                                confidence = 0.97,
                            ),
                            SyncMapCueDto(
                                startMs = 4400,
                                endMs = 8000,
                                spineIndex = 0,
                                resourceHref = "ch1.xhtml",
                                startOffset = 17,
                                endOffset = 42,
                                globalStartOffset = 17,
                                globalEndOffset = 42,
                                confidence = 0.96,
                            ),
                        ),
                )
            val api = api(server)

            val first = api.readAlongMap(textId, audioId)

            val modified = assertIs<SyncMapFetchResult.Modified>(first)
            assertEquals("map-etag-1", modified.etag)
            assertEquals(2, modified.map.cues.size)
            assertEquals(
                1000,
                modified.map.cues
                    .first()
                    .startMs,
            )
            assertEquals(
                42,
                modified.map.cues
                    .last()
                    .endOffset,
            )
            val firstRequest = server.requestLog.single()
            assertEquals("/mobile/v1/books/$textId/sync/$audioId/map", firstRequest.path)
            assertNull(firstRequest.header("if-none-match"))

            val second = api.readAlongMap(textId, audioId, modified.etag)

            assertIs<SyncMapFetchResult.NotModified>(second)
            val secondRequest = server.requestLog.last()
            assertEquals("\"map-etag-1\"", secondRequest.header("if-none-match"))
        }

    @Test
    fun mapAnswers404WhenNoMapExists() =
        runBlocking {
            val server = FakeNostosServer(MutableClock())
            val api = api(server)

            val failure =
                assertFailsWith<NostosError.ServerError> {
                    api.readAlongMap(textId, audioId)
                }

            assertEquals(404, failure.status)
            assertEquals("No sync map is available for this edition pair.", failure.detail)
        }

    @Test
    fun statusAndPrepareReport404ForAMissingPair() =
        runBlocking {
            val server = FakeNostosServer(MutableClock())
            server.readAlongStatusFailure = {
                FakeResponse(
                    status = 404,
                    headers = mapOf("Content-Type" to "application/json"),
                    body = """{"error":"The text edition was not found or is not accessible."}""".toByteArray(),
                )
            }
            server.readAlongPrepareFailure = {
                FakeResponse(
                    status = 404,
                    headers = mapOf("Content-Type" to "application/json"),
                    body = """{"error":"The text edition was not found or is not accessible."}""".toByteArray(),
                )
            }
            val api = api(server)

            val statusFailure =
                assertFailsWith<NostosError.ServerError> { api.readAlongStatus(textId, audioId) }
            val prepareFailure =
                assertFailsWith<NostosError.ServerError> { api.prepareReadAlong(textId, audioId) }

            assertEquals(404, statusFailure.status)
            assertEquals(404, prepareFailure.status)
        }

    @Test
    fun readAlongCallsRequireAToken() {
        runBlocking {
            val server = FakeNostosServer(MutableClock())
            val token = server.issueToken()
            server.revokeToken(token)
            val api = api(server, token)

            assertFailsWith<NostosError.Unauthorised> { api.readAlongStatus(textId, audioId) }
            assertFailsWith<NostosError.Unauthorised> { api.prepareReadAlong(textId, audioId) }
            assertFailsWith<NostosError.Unauthorised> { api.readAlongMap(textId, audioId) }
        }
    }

    @Test
    fun locateAudioSendsTheSnakeCaseBodyAndReadsTheCamelCaseAnswer() =
        runBlocking {
            val server = FakeNostosServer(MutableClock())
            server.readAlongLocateAudio =
                LocateAudioResponse(
                    located = true,
                    reason = null,
                    positionSeconds = 42.5,
                    approximatePositionSeconds = 40.0,
                    probes = 3,
                    score = 0.91,
                    anchorStored = true,
                )
            val api = api(server)

            val answer = api.locateAudio(textId, audioId, "Call me Ishmael.")

            assertTrue(answer.located)
            assertEquals(42.5, answer.positionSeconds, 0.001)
            assertEquals(40.0, answer.approximatePositionSeconds ?: 0.0, 0.001)
            assertEquals(3, answer.probes)
            assertEquals(0.91, answer.score, 0.001)
            assertTrue(answer.anchorStored)
            val request = server.requestLog.single()
            assertEquals("POST", request.method)
            assertEquals("/mobile/v1/books/$textId/alignment/locate-audio", request.path)
            val rawBody = request.body.decodeToString()
            assertTrue(rawBody.contains("\"target_book_id\":\"$audioId\""), rawBody)
            assertTrue(rawBody.contains("\"excerpt\":\"Call me Ishmael.\""), rawBody)
            assertFalse(rawBody.contains("targetBookId"))
            val sent = server.readAlongLocateAudioRequests.single()
            assertEquals(textId, sent.textBookId)
            assertEquals(audioId, sent.request.targetBookId)
            assertEquals("Call me Ishmael.", sent.request.excerpt)
        }

    @Test
    fun locateTextSendsPositionInSecondsAndReadsEpubAndPdfLocators() =
        runBlocking {
            val server = FakeNostosServer(MutableClock())
            server.readAlongLocateText =
                LocateTextResponse(
                    located = true,
                    reason = null,
                    score = 0.92,
                    excerpt = "Call me Ishmael.",
                    locator =
                        AlignmentLocatorDto(
                            spineIndex = 2,
                            resourceHref = "ch3.xhtml",
                            cfi = "epubcfi(/6/6!/4/2,/1:0,/1:16)",
                            textOffset = 12,
                        ),
                    sourceText = "Call me Ishmael.",
                    anchorStored = true,
                )
            val api = api(server)

            val answer = api.locateText(audioId, textId, 12.5)

            assertTrue(answer.located)
            assertEquals(2, answer.locator?.spineIndex)
            assertEquals("epubcfi(/6/6!/4/2,/1:0,/1:16)", answer.locator?.cfi)
            assertEquals(12, answer.locator?.textOffset)
            assertEquals("Call me Ishmael.", answer.sourceText)
            assertTrue(answer.anchorStored)
            val request = server.requestLog.single()
            assertEquals("POST", request.method)
            assertEquals("/mobile/v1/books/$audioId/alignment/locate-text", request.path)
            val rawBody = request.body.decodeToString()
            assertTrue(rawBody.contains("\"target_book_id\":\"$textId\""), rawBody)
            assertTrue(rawBody.contains("\"position_seconds\":12.5"), rawBody)
            assertFalse(rawBody.contains("positionSeconds"))
            val sent = server.readAlongLocateTextRequests.single()
            assertEquals(audioId, sent.audioBookId)
            assertEquals(textId, sent.request.targetBookId)
            assertEquals(12.5, sent.request.positionSeconds, 0.001)

            server.readAlongLocateText =
                LocateTextResponse(
                    located = true,
                    pdf =
                        AlignmentPdfLocatorDto(
                            pageIndex = 4,
                            pageNumber = 5,
                            pageLabel = "iv",
                            normalizedOffset = 18,
                        ),
                )
            val pdf = api.locateText(audioId, textId, 20.0)
            assertEquals(4, pdf.pdf?.pageIndex)
            assertEquals(5, pdf.pdf?.pageNumber)
            assertEquals("iv", pdf.pdf?.pageLabel)
            assertEquals(18, pdf.pdf?.normalizedOffset)
        }

    @Test
    fun locateRoutesReport404And503AndRequireAToken() {
        runBlocking {
            val server = FakeNostosServer(MutableClock())
            val api = api(server)
            server.readAlongLocateAudioFailure = {
                FakeResponse(
                    status = 404,
                    headers = mapOf("Content-Type" to "application/json"),
                    body = """{"error":"Alignment is not available."}""".toByteArray(),
                )
            }
            server.readAlongLocateTextFailure = {
                FakeResponse(
                    status = 503,
                    headers = mapOf("Content-Type" to "application/json"),
                    body = """{"error":"Speech-to-text is not configured."}""".toByteArray(),
                )
            }
            val audioFailure =
                assertFailsWith<NostosError.ServerError> {
                    api.locateAudio(textId, audioId, "Excerpt")
                }
            val textFailure =
                assertFailsWith<NostosError.ServerError> {
                    api.locateText(audioId, textId, 1.0)
                }
            assertEquals(404, audioFailure.status)
            assertEquals(503, textFailure.status)

            val token = server.issueToken()
            server.revokeToken(token)
            val unauthorized = api(server, token)
            assertFailsWith<NostosError.Unauthorised> { unauthorized.locateAudio(textId, audioId, "Excerpt") }
            assertFailsWith<NostosError.Unauthorised> { unauthorized.locateText(audioId, textId, 1.0) }
        }
    }

    @Test
    fun theReadAlongFeatureNameIsAdvertisedByTheServer() =
        runBlocking {
            val server = FakeNostosServer(MutableClock())
            val api = api(server)
            assertTrue(api.capabilities().features.contains(ServerFeatures.READ_ALONG))
            assertEquals("read_along", ServerFeatures.READ_ALONG)
            assertFalse(ServerFeatures.READ_ALONG == ServerFeatures.READ_ALOUD)
        }
}
