package page.nostos.shared.chaos

import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import page.nostos.shared.protocol.NostosApi
import page.nostos.shared.repository.AnnotationDraft
import page.nostos.shared.repository.AnnotationKind
import page.nostos.shared.repository.AudioChapter
import page.nostos.shared.repository.AudioPlaybackMath
import page.nostos.shared.repository.AudioTrack
import page.nostos.shared.repository.BookPatch
import page.nostos.shared.repository.ReadingStatus
import page.nostos.shared.repository.TopicDraft
import page.nostos.shared.repository.WritingCitations
import page.nostos.shared.server.ServerAddressParser
import page.nostos.shared.server.ServerAddressResult
import page.nostos.shared.store.CaptureDatabase
import page.nostos.shared.store.TopicReferences
import page.nostos.shared.store.configureCaptureDatabase
import page.nostos.shared.support.Cut
import page.nostos.shared.support.CutKind
import page.nostos.shared.support.FakeBook
import page.nostos.shared.support.FakeNostosServer
import page.nostos.shared.support.FakeResponse
import page.nostos.shared.support.MutableClock
import page.nostos.shared.support.SkewedClock
import page.nostos.shared.support.assertDeviceMatchesServer
import page.nostos.shared.support.assertDevicesEqual
import page.nostos.shared.support.createTestDevice
import page.nostos.shared.sync.CaptureSyncEngine
import page.nostos.shared.sync.SyncResult
import page.nostos.shared.util.IsoTime
import page.nostos.shared.util.isValidIsbn10
import page.nostos.shared.util.isValidIsbn13
import page.nostos.shared.util.isbn13FromIsbn10
import page.nostos.shared.util.isbnFromBarcode
import page.nostos.shared.util.normalizeIsbn
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Seeded chaotic alpha-user simulation for the KMP shared core.
 *
 * Uses a deterministic default seed so CI is reproducible. Run with a fresh
 * seed anytime to explore new chaotic trajectories:
 *   ./gradlew :shared:jvmTest --tests "*AlphaChaosFuzzTest*" -Dnostos.chaos.seed=20261226
 */
class AlphaChaosFuzzTest {
    private val seed: Long = System.getProperty("nostos.chaos.seed")?.toLongOrNull() ?: DEFAULT_SEED

    @Test
    fun persona2_searchSurvivesFts5OperatorsUnicodeAndRandomFuzz(): Unit =
        runBlocking {
            val clock = MutableClock()
            val server = FakeNostosServer(clock)
            server.addBook(
                FakeBook(
                    id = "019b6f3e-4444-7000-8000-000000000001",
                    title = "War and Peace",
                    author = "Leo Tolstoy",
                    description = "To be or not to be near Moscow",
                ),
            )
            server.addBook(
                FakeBook(
                    id = "019b6f3e-4444-7000-8000-000000000002",
                    title = "Sverige och Ångermanland",
                    author = "Åsa Öberg",
                    description = "Straße Æther Œuvre Þorn",
                ),
            )
            val device = createTestDevice(server, clock)
            try {
                assertIs<SyncResult.Success>(device.engine.syncNow())
                device.topics.save(TopicDraft(name = "NOT a keyword", description = "OR maybe AND NEAR"))
                device.annotations.save(
                    AnnotationDraft(
                        bookId = "019b6f3e-4444-7000-8000-000000000001",
                        selectedText = "Do not go gentle into that good night",
                        content = "WAR AND PEACE or NOT near ßßßßßßßßßßßßßßßßßßßßßßßßßßßßßßßßßßßßßßßß",
                    ),
                )

                // Exact FTS5 operator queries in uppercase/mixed case must never crash SQLite FTS5
                val adversarialQueries =
                    listOf(
                        "AND",
                        "OR",
                        "NOT",
                        "NEAR",
                        "WAR AND PEACE",
                        "TO BE OR NOT TO BE",
                        "NOT A KEYWORD",
                        "NEAR/3",
                        "NEAR(a b, 2)",
                        "title:War",
                        "\"unterminated quote",
                        "***",
                        "a* b* c*",
                        "---",
                        "()()()",
                        "foo OR NOT bar AND NEAR baz",
                        "a\u0000b",
                        "\u0301\u0302\u0303",
                        "e\u0301",
                        "ß".repeat(120),
                        "a".repeat(2_000),
                        "📚🔍✨",
                        "مرحبا بالعالم",
                        "日本語テスト",
                        "NOTTYPO",
                        "ANDERSONXYZ",
                        "ORBITALXYZ",
                        "NEARBYXYZ",
                    )
                for (q in adversarialQueries) {
                    val result = device.search.search(q, limit = 20)
                    assertNotNull(result, "seed=$seed failed on query=$q")
                }

                // Functional check: uppercase "WAR AND PEACE" must actually find "War and Peace"
                val warAndPeace = device.search.search("WAR AND PEACE")
                assertTrue(
                    warAndPeace.books.any { it.title == "War and Peace" },
                    "seed=$seed expected WAR AND PEACE to match War and Peace",
                )
                val notSearch = device.search.search("NOT")
                assertTrue(
                    notSearch.topics.any { it.name == "NOT a keyword" } || notSearch.annotations.isNotEmpty(),
                    "seed=$seed expected NOT to match topic/annotation",
                )

                // Random seeded query fuzz (200 messy alpha queries)
                val rng = Random(seed)
                val alphabet =
                    "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789" +
                        "\"'*:-()^~?!@#\$%&/\\[]{} \t\nåäöÅÄÖßæœþ\u0301📚"
                repeat(200) { i ->
                    val len = rng.nextInt(0, 80)
                    val query = buildString(len) { repeat(len) { append(alphabet[rng.nextInt(alphabet.length)]) } }
                    val limit = listOf(-5, 0, 1, 20, 500)[rng.nextInt(5)]
                    device.search.search(query, limit = limit)
                }
            } finally {
                device.close()
            }
        }

    @Test
    fun persona2_serverAddressParserSurvivesChaosAndRejectsSignedIpv6() {
        val rng = Random(seed + 1)
        // Signed hex groups in IPv6 must be rejected, never formatted as "::1:-1"
        val badIpv6 =
            listOf(
                "[::1:-1]",
                "http://[::1:-1]/",
                "https://[::1:+2]:8080",
                "[::ffff:-1]",
                "[1.2.3.4::1]",
                "http://1.2.3.4::1/",
                "[::1]:999999999999",
                "[::1]:0",
                "[::1]:-80",
                "http://user:pass@localhost:8080",
                "javascript:alert(1)",
                "ftp://example.com",
                "",
                "   ",
                "://",
                "http://",
                "https://[",
                "https://]",
                "https://[:::]",
                "http://192.168.1.999",
                "http://01.02.03.04",
            )
        for (input in badIpv6) {
            val result = ServerAddressParser.parse(input)
            assertIs<ServerAddressResult.Invalid>(
                result,
                "seed=$seed expected Invalid for '$input', got $result",
            )
        }

        // Random fuzz must never throw
        val chars = "abcdefghijklmnopqrstuvwxyz0123456789.:/[]@-+?%#\t \u0000"
        repeat(300) {
            val len = rng.nextInt(0, 100)
            val s = buildString(len) { repeat(len) { append(chars[rng.nextInt(chars.length)]) } }
            val result = ServerAddressParser.parse(s)
            if (result is ServerAddressResult.Candidates) {
                for (origin in result.origins) {
                    assertFalse(origin.host.contains('-') && origin.host.contains(':'), "Invalid IPv6 host ${origin.host} from $s")
                }
            }
            ServerAddressParser.isPrivateHost(s)
        }
    }

    @Test
    fun persona2_isbnHandlesTrailingXAndRejectsNonAsciiDigits() {
        // ISBN-10 ending in X must work through barcode scanning too!
        assertEquals("080442957X", normalizeIsbn("0-8044-2957-x"))
        assertEquals("080442957X", isbnFromBarcode("080442957X"))
        assertEquals("080442957X", isbnFromBarcode("0-8044-2957-x"))
        assertNotNull(isbn13FromIsbn10("080442957X"))

        // Non-ASCII Unicode digits (fullwidth / Arabic-Indic) must not break checksum math
        assertFalse(isValidIsbn10("０８０４４２９５７X"))
        assertFalse(isValidIsbn13("９７８０１４０４４９１３６"))
        assertNull(normalizeIsbn("９７８０１４０４４９１３６"))
        assertNull(normalizeIsbn("٠١٢٣٤٥٦٧٨٩"))

        // Random fuzz must never throw
        val rng = Random(seed + 2)
        val chars = "0123456789xX- ٠١٢٣٤٥٦٧٨٩０１２３４５６７８９abc!@#"
        repeat(200) {
            val len = rng.nextInt(0, 30)
            val s = buildString(len) { repeat(len) { append(chars[rng.nextInt(chars.length)]) } }
            normalizeIsbn(s)
            isValidIsbn10(s)
            isValidIsbn13(s)
            isbnFromBarcode(s)
            isbn13FromIsbn10(s)
        }
    }

    @Test
    fun persona2_audioPlaybackMathHandlesNaNInfinityAndOffsets() {
        val tracks =
            listOf(
                AudioTrack(index = 0, durationSeconds = 100.0, startOffsetSeconds = 10.0),
                AudioTrack(index = 1, durationSeconds = 200.0, startOffsetSeconds = 110.0),
            )
        // Seeking before the first track's startOffsetSeconds should clamp local position to 0.0, NOT startOffsetSeconds!
        val beforeFirst = AudioPlaybackMath.locate(tracks, 0.0)
        assertNotNull(beforeFirst)
        assertEquals(0, beforeFirst.listIndex)
        assertEquals(0.0, beforeFirst.positionInTrackSeconds)
        assertEquals(10.0, beforeFirst.absoluteSeconds)

        // NaN / Infinity / negative inputs must always produce finite, non-negative numbers
        for (weird in listOf(Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, -50.0, Double.MAX_VALUE)) {
            val loc = AudioPlaybackMath.locate(tracks, weird)
            assertNotNull(loc)
            assertTrue(loc.positionInTrackSeconds.isFinite() && loc.positionInTrackSeconds >= 0.0, "locate($weird)=$loc")
            assertTrue(loc.absoluteSeconds.isFinite() && loc.absoluteSeconds >= 0.0, "locate($weird)=$loc")

            val abs = AudioPlaybackMath.absoluteSeconds(tracks, 0, weird)
            assertTrue(abs.isFinite() && abs >= 0.0, "absoluteSeconds($weird)=$abs")

            val chIdx = AudioPlaybackMath.chapterIndexAt(listOf(AudioChapter(title = "Ch1", startSeconds = 0.0, endSeconds = 60.0)), weird)
            assertTrue(chIdx >= 0, "chapterIndexAt($weird)=$chIdx")

            val (s, e) = AudioPlaybackMath.clipBounds(weird, weird)
            assertTrue(s.isFinite() && e.isFinite() && e >= s)

            val formatted = AudioPlaybackMath.formatTime(weird)
            assertTrue(formatted.isNotEmpty())
        }
        for (weirdSpeed in listOf(Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY, -1f, 0f, 99f)) {
            val clamped = AudioPlaybackMath.clampSpeed(weirdSpeed)
            assertTrue(clamped.isFinite() && clamped > 0f)
            assertTrue(AudioPlaybackMath.formatSpeed(weirdSpeed).isNotEmpty())
        }
    }

    @Test
    fun persona2_isoTimeTopicReferencesAndCitationsSurviveFuzz() {
        val rng = Random(seed + 3)
        val weirdDates =
            listOf(
                "",
                "   ",
                "2026-01-01T00:00:00Z",
                "2026-01-01T00:00:00",
                "-001-01-01T00:00:00Z",
                "2026-99-99T99:99:99Z",
                "2026-01-01T00:00:00+99:99",
                "2026-01-01T00:00:00.",
                "99999999999999999999",
                "Sun, 06 Nov 1994 08:49:37 GMT",
                "Wed, 99 Foo 9999 99:99:99 GMT",
            )
        for (s in weirdDates) {
            IsoTime.parseOrNull(s)
            IsoTime.parseRetryAfterSeconds(s, 1_790_000_000_000L)
        }

        val weirdContent =
            listOf(
                "",
                "[[Alpha]]",
                "[[[[Nested]]]]",
                "[[Alpha]] [[Beta]] [[Alpha]]",
                "[link](nostos:cite/book-1?p=9999999999999999999999&as=quote&src=not-a-uuid)",
                "<a href=\"nostos:cite/book-1?p=-5&amp;src=%ZZ%FF\">x</a>",
                "```kotlin\n[x](nostos:cite/book-1)\n```",
                "&#x110000; &#999999999; &amp; &unknown;",
            )
        for (text in weirdContent) {
            TopicReferences.rename(text, "Alpha", "Gamma")
            TopicReferences.remove(text, "Alpha")
            TopicReferences.declares(text, "Alpha")
            WritingCitations.citations(text)
            WritingCitations.citedNoteIds(text)
            WritingCitations.parseHref(text)
        }

        val chars = "[]()<>aAbB019-:?&=%#; \n\t/`'\"\\"
        repeat(200) {
            val len = rng.nextInt(0, 120)
            val text = buildString(len) { repeat(len) { append(chars[rng.nextInt(chars.length)]) } }
            TopicReferences.rename(text, "a", "b")
            TopicReferences.remove(text, "a")
            WritingCitations.citations(text)
            IsoTime.parseOrNull(text)
            IsoTime.parseRetryAfterSeconds(text, 1_790_000_000_000L)
        }
    }

    @Test
    fun persona1_flakyCommuterMultiDeviceChaosConvergesWithoutDataLoss(): Unit =
        runBlocking {
            val rng = Random(seed + 10)
            val serverClock = MutableClock(1_790_000_000_000L)
            val server = FakeNostosServer(serverClock)
            val bookIds =
                (1..4).map { idx ->
                    val id = "019b6f3e-4444-7000-8000-00000000000$idx"
                    server.addBook(
                        FakeBook(
                            id = id,
                            title = "Chaos Book $idx",
                            author = "Author $idx",
                        ),
                    )
                    id
                }
            val phone = createTestDevice(server, serverClock, name = "phone")
            val tablet = createTestDevice(server, SkewedClock(serverClock, skewMillis = 45_000L), name = "tablet")
            try {
                assertIs<SyncResult.Success>(phone.engine.syncNow())
                assertIs<SyncResult.Success>(tablet.engine.syncNow())

                val devices = listOf(phone, tablet)
                val createdNotes = mutableListOf<String>()
                val createdTopics = mutableListOf<String>()

                repeat(100) { step ->
                    serverClock.advance(rng.nextLong(500L, 15_000L))
                    val dev = devices[rng.nextInt(devices.size)]
                    when (rng.nextInt(12)) {
                        0, 1 -> {
                            // Create a messy note or passage
                            val bookId = bookIds[rng.nextInt(bookIds.size)]
                            val topicSample = createdTopics.shuffled(rng).take(rng.nextInt(0, 3))
                            val id =
                                dev.annotations.save(
                                    AnnotationDraft(
                                        bookId = bookId,
                                        kind = if (rng.nextBoolean()) AnnotationKind.Passage else AnnotationKind.Note,
                                        selectedText = if (rng.nextBoolean()) "Quote #$step — åäö \"AND\" NOT" else null,
                                        content = "Chaos note $step with ${if (rng.nextBoolean()) "[[ChaosTopic]]" else "plain text"}",
                                        topicIds = topicSample,
                                    ),
                                )
                            createdNotes += id
                        }

                        2 -> {
                            // Edit an existing note
                            val noteId = createdNotes.randomOrNull(rng)
                            if (noteId != null) {
                                val existing = dev.annotations.get(noteId)
                                if (existing != null) {
                                    dev.annotations.save(
                                        AnnotationDraft(
                                            id = existing.id,
                                            bookId = existing.bookId,
                                            kind = existing.kind,
                                            selectedText = existing.selectedText,
                                            content = "Edited at step $step (${rng.nextInt(999)})",
                                        ),
                                    )
                                }
                            }
                        }

                        3 -> {
                            // Delete a note
                            val noteId = createdNotes.randomOrNull(rng)
                            if (noteId != null) {
                                dev.annotations.delete(noteId)
                            }
                        }

                        4 -> {
                            // Create a topic
                            val name = "Topic_${step}_${rng.nextInt(100)}"
                            val id = dev.topics.save(TopicDraft(name = name, description = "Desc $step"))
                            createdTopics += id
                        }

                        5 -> {
                            // Rename or update description of a topic
                            val tid = createdTopics.randomOrNull(rng)
                            if (tid != null) {
                                if (rng.nextBoolean()) {
                                    dev.topics.rename(tid, "Renamed_${step}_${rng.nextInt(50)}")
                                } else {
                                    dev.topics.setDescription(tid, if (rng.nextBoolean()) "Updated desc $step" else "   ")
                                }
                            }
                        }

                        6 -> {
                            // Merge two topics
                            if (createdTopics.size >= 2) {
                                val a = createdTopics[rng.nextInt(createdTopics.size)]
                                val b = createdTopics[rng.nextInt(createdTopics.size)]
                                dev.topics.merge(a, b) // intentionally includes a == b!
                            }
                        }

                        7 -> {
                            // Update reading progress including boundary values
                            val bookId = bookIds[rng.nextInt(bookIds.size)]
                            val pct = listOf(-10.0, 0.0, 33.3, 100.0, 150.0)[rng.nextInt(5)]
                            dev.progress.save(bookId, locator = "epubcfi(/6/${step + 2})", percent = pct)
                        }

                        8 -> {
                            // Edit book metadata / rating / favourite
                            val bookId = bookIds[rng.nextInt(bookIds.size)]
                            dev.bookEdit.editBook(
                                bookId,
                                BookPatch(
                                    rating = rng.nextInt(0, 6),
                                    favourite = rng.nextBoolean(),
                                    isFinished = rng.nextBoolean(),
                                ),
                            )
                        }

                        9 -> {
                            // Run search mid-chaos (with FTS5 tricky words!)
                            val q = listOf("Chaos", "AND", "NOT", "OR", "Quote", "Renamed", "åäö")[rng.nextInt(7)]
                            dev.search.search(q)
                        }

                        10 -> {
                            // Flaky sync: inject random cut OR 429 OR 503 OR truncated JSON
                            when (rng.nextInt(5)) {
                                0 -> {
                                    server.cut = Cut(index = 0, kind = CutKind.BeforeRequest)
                                }

                                1 -> {
                                    server.cut = Cut(index = 0, kind = CutKind.AfterSave)
                                }

                                2 -> {
                                    server.cut = Cut(index = 0, kind = CutKind.MiddleOfBody)
                                }

                                3 -> {
                                    var fired = false
                                    server.forcedError = {
                                        if (!fired) {
                                            fired = true
                                            FakeResponse(
                                                status = 429,
                                                headers = mapOf("Retry-After" to "999999999999"),
                                                body = """{"error":"slow down"}""".encodeToByteArray(),
                                            )
                                        } else {
                                            null
                                        }
                                    }
                                }

                                else -> {
                                    var fired = false
                                    server.forcedError = {
                                        if (!fired) {
                                            fired = true
                                            FakeResponse(
                                                status = 503,
                                                body = """not-valid-json{{{""".encodeToByteArray(),
                                            )
                                        } else {
                                            null
                                        }
                                    }
                                }
                            }
                            dev.engine.syncNow()
                            server.cut = null
                            server.forcedError = null
                        }

                        else -> {
                            // Clean sync
                            dev.engine.syncNow()
                        }
                    }
                }

                // Network recovers: both devices sync twice to full convergence
                server.cut = null
                server.forcedError = null
                assertIs<SyncResult.Success>(phone.engine.syncNow(), "seed=$seed phone sync 1")
                assertIs<SyncResult.Success>(tablet.engine.syncNow(), "seed=$seed tablet sync 1")
                assertIs<SyncResult.Success>(phone.engine.syncNow(), "seed=$seed phone sync 2")
                assertIs<SyncResult.Success>(tablet.engine.syncNow(), "seed=$seed tablet sync 2")

                assertDeviceMatchesServer(phone, server)
                assertDeviceMatchesServer(tablet, server)
                assertDevicesEqual(phone, tablet)
            } finally {
                phone.close()
                tablet.close()
            }
        }

    @Test
    fun persona1_captureSyncReadingListPropagatesCancellation() =
        runBlocking {
            val clock = MutableClock()
            val server = FakeNostosServer(clock)
            val device = createTestDevice(server, clock)
            val captureDb =
                Room
                    .inMemoryDatabaseBuilder<CaptureDatabase>()
                    .setDriver(BundledSQLiteDriver())
                    .configureCaptureDatabase()
                    .build()
            try {
                val sync = CaptureSyncEngine(device.database, captureDb, clock)
                val cancellingApi =
                    NostosApi(
                        baseUrl = "https://chaos.nostos.test",
                        engine = server.createEngine(),
                        tokenProvider = { throw CancellationException("user navigated away") },
                        clock = clock,
                    )
                var cancelled = false
                try {
                    sync.syncReadingList(cancellingApi)
                } catch (_: CancellationException) {
                    cancelled = true
                }
                assertTrue(cancelled, "CaptureSyncEngine.syncReadingList must propagate CancellationException")
            } finally {
                captureDb.close()
                device.close()
            }
        }

    companion object {
        const val DEFAULT_SEED = 0x4E05705L
    }
}
