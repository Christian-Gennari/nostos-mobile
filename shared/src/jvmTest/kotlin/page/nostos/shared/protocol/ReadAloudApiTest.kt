package page.nostos.shared.protocol

import kotlinx.coroutines.runBlocking
import page.nostos.shared.repository.ServerFeatures
import page.nostos.shared.support.FakeNostosServer
import page.nostos.shared.support.FakeResponse
import page.nostos.shared.support.MutableClock
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Read-aloud status and speech against the fake paired server. */
class ReadAloudApiTest {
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

    @Test
    fun statusReadsTheServersSnakeCaseFieldsForTheBooksLanguage() =
        runBlocking {
            val server = FakeNostosServer(MutableClock())
            server.readAloudStatus =
                ReadAloudStatusDto(
                    available = true,
                    managed = true,
                    defaultVoice = "bf_emma",
                    voices = listOf(ReadAloudVoiceDto("bf_emma", "Emma", "en-GB"), ReadAloudVoiceDto("af_heart", "Heart", "en-US")),
                    maxCharacters = 1200,
                    reason = "read_aloud_language_unknown",
                )
            val api = api(server)

            val status = api.readAloudStatus("en-GB")

            assertTrue(status.available)
            assertTrue(status.managed)
            assertEquals("bf_emma", status.defaultVoice)
            assertEquals(listOf("bf_emma", "af_heart"), status.voices.map { it.id })
            assertEquals("Emma", status.voices.first().name)
            assertEquals("en-GB", status.voices.first().language)
            assertEquals(1200, status.maxCharacters)
            assertEquals("read_aloud_language_unknown", status.reason)
            val request = server.requestLog.single()
            assertEquals("GET", request.method)
            assertEquals("/mobile/v1/read-aloud/status", request.path)
            assertEquals("en-GB", request.query["language"])
        }

    @Test
    fun statusWithoutALanguageLeavesTheLanguageOutAndReadsUnavailable() =
        runBlocking {
            val server = FakeNostosServer(MutableClock())
            server.readAloudStatus =
                ReadAloudStatusDto(available = false, reason = "read_aloud_disabled")
            val api = api(server)

            val status = api.readAloudStatus(null)

            assertFalse(status.available)
            assertFalse(status.managed)
            assertNull(status.defaultVoice)
            assertTrue(status.voices.isEmpty())
            assertEquals("read_aloud_disabled", status.reason)
            assertNull(server.requestLog.single().query["language"])
        }

    @Test
    fun statusRequiresAToken() {
        runBlocking {
            val server = FakeNostosServer(MutableClock())
            val token = server.issueToken()
            server.revokeToken(token)
            val api = api(server, token)
            assertFailsWith<NostosError.Unauthorised> { api.readAloudStatus("en") }
        }
    }

    @Test
    fun speechSendsTheTextVoiceAndLanguageAndReturnsTheAudioBytes() =
        runBlocking {
            val server = FakeNostosServer(MutableClock())
            server.readAloudSpeech = byteArrayOf(1, 2, 3, 4)
            val api = api(server)

            val audio = api.readAloudSpeech("It is a truth universally acknowledged.", voice = "bf_emma", language = "en-GB")

            assertContentEquals(byteArrayOf(1, 2, 3, 4), audio)
            val request = server.requestLog.single()
            assertEquals("POST", request.method)
            assertEquals("/mobile/v1/read-aloud/speech", request.path)
            val body = server.readAloudSpeechRequests.single()
            assertEquals("It is a truth universally acknowledged.", body.text)
            assertEquals("bf_emma", body.voice)
            assertEquals("en-GB", body.language)
            // The text travels only in the request body.
            assertFalse(request.path.contains("truth"))
        }

    @Test
    fun speechRefusalKeepsTheServersErrorAndCode() =
        runBlocking {
            val server = FakeNostosServer(MutableClock())
            server.readAloudSpeechFailure = {
                FakeResponse(
                    status = 429,
                    headers = mapOf("Content-Type" to "application/json"),
                    body =
                        """{"error":"The AI allowance is used up.","code":"ai_usage_limit_reached"}"""
                            .toByteArray(),
                )
            }
            val api = api(server)

            val failure = assertFailsWith<NostosError.ServerError> { api.readAloudSpeech("Hello.") }

            assertEquals(429, failure.status)
            assertEquals("The AI allowance is used up.", failure.detail)
            assertEquals("ai_usage_limit_reached", failure.code)
        }

    @Test
    fun speechFailureWithoutAnEnvelopeStillCarriesTheStatus() =
        runBlocking {
            val server = FakeNostosServer(MutableClock())
            server.readAloudSpeechFailure = { FakeResponse(status = 503, body = "upstream down".toByteArray()) }
            val api = api(server)

            val failure = assertFailsWith<NostosError.ServerError> { api.readAloudSpeech("Hello.") }

            assertEquals(503, failure.status)
            assertNull(failure.code)
        }

    @Test
    fun theReadAloudFeatureNameIsAdvertisedByTheServer() =
        runBlocking {
            val server = FakeNostosServer(MutableClock())
            val api = api(server)
            assertTrue(api.capabilities().features.contains(ServerFeatures.READ_ALOUD))
            assertEquals("read_aloud", ServerFeatures.READ_ALOUD)
        }
}
